"""Real PostgreSQL tests for status transition matrix, audit events & citizen verification."""

from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import AuditLog, ResidentProfile, User
from tests.conftest import GP_ALPHA_ID


async def _create_user_login(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    tenant_id: UUID,
    username: str,
    role: Role,
    pin: str = "4321",
) -> tuple[str, UUID]:
    uid = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=tenant_id,
                username=username,
                pin_hash=hash_pin(pin),
                role=role.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=tenant_id,
                display_name=username.title(),
                language="hi",
            )
        )
        await session.commit()

    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(tenant_id), "username": username, "pin": pin},
    )
    assert resp.status_code == 200
    return str(resp.json()["access_token"]), uid


async def test_status_workflow_matrix_audit_and_citizen_verification(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Enforce transition rules, audit trail entries, and idempotent RESOLVED -> VERIFIED_CLOSED."""
    res_tok, res_id = await _create_user_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="wf_res", role=Role.RESIDENT
    )
    other_tok, _ = await _create_user_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="wf_other", role=Role.RESIDENT
    )
    off_tok, off_id = await _create_user_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="wf_off", role=Role.OFFICIAL
    )

    # 1. Citizen creates grievance (SUBMITTED)
    cid = uuid4()
    c_resp = await client.post(
        "/v1/grievances",
        headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": str(cid)},
        json={
            "client_uuid": str(cid),
            "channel": "app",
            "category": "water",
            "description": "Tap stand broken near ward 3",
        },
    )
    assert c_resp.status_code == 201
    gid = c_resp.json()["id"]

    # 2. Invalid direct jumps rejected with RFC 9457 422
    bad_jump = await client.post(
        f"/v1/admin/grievances/{gid}/status",
        headers={"Authorization": f"Bearer {off_tok}"},
        json={"to_status": "RESOLVED", "note": "Skipping workflow"},
    )
    assert bad_jump.status_code == 422

    bad_close = await client.post(
        f"/v1/admin/grievances/{gid}/status",
        headers={"Authorization": f"Bearer {off_tok}"},
        json={"to_status": "VERIFIED_CLOSED"},
    )
    assert bad_close.status_code == 422

    premature_verify = await client.post(
        f"/v1/grievances/{gid}/verify",
        headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": str(uuid4())},
        json={"rating": 5},
    )
    assert premature_verify.status_code == 422

    # 3. Valid progression: SUBMITTED -> IN_PROGRESS -> RESOLVED
    prog_resp = await client.post(
        f"/v1/admin/grievances/{gid}/status",
        headers={"Authorization": f"Bearer {off_tok}"},
        json={"to_status": "IN_PROGRESS", "note": "Plumber dispatched"},
    )
    assert prog_resp.status_code == 200
    assert prog_resp.json()["status"] == "IN_PROGRESS"

    res_resp = await client.post(
        f"/v1/admin/grievances/{gid}/status",
        headers={"Authorization": f"Bearer {off_tok}"},
        json={"to_status": "RESOLVED", "note": "Valve replaced"},
    )
    assert res_resp.status_code == 200
    assert res_resp.json()["status"] == "RESOLVED"

    # 4. Non-owner resident cannot verify another citizen's resolved ticket
    forbidden_verify = await client.post(
        f"/v1/grievances/{gid}/verify",
        headers={"Authorization": f"Bearer {other_tok}", "Idempotency-Key": str(uuid4())},
        json={"rating": 4},
    )
    assert forbidden_verify.status_code == 403

    # 5. Owner verifies resolution idempotently -> VERIFIED_CLOSED
    verify_key = uuid4()
    v_resp = await client.post(
        f"/v1/grievances/{gid}/verify",
        headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": str(verify_key)},
        json={"rating": 5, "note": "Tap working properly now"},
    )
    assert v_resp.status_code == 200
    assert v_resp.json()["status"] == "VERIFIED_CLOSED"

    v_replay = await client.post(
        f"/v1/grievances/{gid}/verify",
        headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": str(verify_key)},
        json={"rating": 5, "note": "Tap working properly now"},
    )
    assert v_replay.status_code == 200
    assert v_replay.headers.get("X-Idempotent-Replay") == "true"
    assert v_replay.json() == v_resp.json()

    # Re-verifying once already VERIFIED_CLOSED is rejected cleanly with 422
    double_verify = await client.post(
        f"/v1/grievances/{gid}/verify",
        headers={"Authorization": f"Bearer {res_tok}", "Idempotency-Key": str(uuid4())},
        json={"rating": 5},
    )
    assert double_verify.status_code == 422

    # 6. Audit logs and ordered GrievanceEvent timeline match expected transitions
    events_resp = await client.get(
        f"/v1/grievances/{gid}/events",
        headers={"Authorization": f"Bearer {res_tok}"},
    )
    assert events_resp.status_code == 200
    assert [e["to_status"] for e in events_resp.json()["events"]] == [
        "SUBMITTED",
        "IN_PROGRESS",
        "RESOLVED",
        "VERIFIED_CLOSED",
    ]

    async with db_session_factory() as session:
        audits = (
            (
                await session.execute(
                    select(AuditLog)
                    .where(AuditLog.entity_id == UUID(gid))
                    .order_by(AuditLog.created_at.asc())
                )
            )
            .scalars()
            .all()
        )
        assert [(a.action, a.actor_id) for a in audits] == [
            ("grievance.status", off_id),
            ("grievance.status", off_id),
            ("grievance.verify", res_id),
        ]
        assert audits[-1].before_json is not None
        assert audits[-1].after_json is not None
        assert audits[-1].before_json["status"] == "RESOLVED"
        assert audits[-1].after_json["status"] == "VERIFIED_CLOSED"
