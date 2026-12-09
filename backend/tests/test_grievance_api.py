"""Real PostgreSQL+PostGIS tests for grievance lifecycle, tracking, assign, reopen & feedback."""

from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import AuditLog, Department, ResidentProfile, User
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def _create_and_login(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    tenant_id: UUID,
    username: str,
    role: Role,
    pin: str = "4321",
) -> tuple[str, UUID]:
    user_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=user_id,
                tenant_id=tenant_id,
                username=username,
                pin_hash=hash_pin(pin),
                role=role.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=user_id,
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
    return str(resp.json()["access_token"]), user_id


async def test_grievance_lifecycle_list_events_public_track_assign_reopen_feedback(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Exercise full grievance flow: create -> list/get -> public track -> assign -> reopen/fb."""
    res_token, _ = await _create_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="sita_g", role=Role.RESIDENT
    )
    other_res_token, _ = await _create_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="other_g", role=Role.RESIDENT
    )
    off_token, official_id = await _create_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="pradhan_g", role=Role.OFFICIAL
    )

    dept_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            Department(
                id=dept_id,
                tenant_id=GP_ALPHA_ID,
                name="Drinking Water & Sanitation",
                contact="+91-90000-00101",
            )
        )
        await session.commit()

    client_uuid = uuid4()
    create_resp = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(client_uuid),
            "channel": "app",
            "category": "water",
            "description": "Handpump handle broken near Ward 2 well.",
            "latitude": 27.5701,
            "longitude": 80.6802,
        },
        headers={
            "Authorization": f"Bearer {res_token}",
            "Idempotency-Key": str(client_uuid),
        },
    )
    assert create_resp.status_code == 201
    created = create_resp.json()
    grievance_id = created["id"]
    tracking_id = created["tracking_id"]

    # Owner lists & views grievance with extracted PostGIS coordinates; other resident gets 403/0
    my_list = await client.get("/v1/grievances", headers={"Authorization": f"Bearer {res_token}"})
    assert my_list.status_code == 200
    assert len(my_list.json()["items"]) == 1
    assert abs(my_list.json()["items"][0]["latitude"] - 27.5701) < 0.001

    other_list = await client.get(
        "/v1/grievances", headers={"Authorization": f"Bearer {other_res_token}"}
    )
    assert other_list.status_code == 200
    assert other_list.json()["items"] == []

    other_detail = await client.get(
        f"/v1/grievances/{grievance_id}",
        headers={"Authorization": f"Bearer {other_res_token}"},
    )
    assert other_detail.status_code == 403

    # Official lists, assigns department + priority -> status ASSIGNED
    off_list = await client.get("/v1/grievances", headers={"Authorization": f"Bearer {off_token}"})
    assert len(off_list.json()["items"]) == 1

    assign_resp = await client.post(
        f"/v1/admin/grievances/{grievance_id}/assign",
        json={"department_id": str(dept_id), "priority": "high", "note": "Dispatch jal team"},
        headers={"Authorization": f"Bearer {off_token}"},
    )
    assert assign_resp.status_code == 200
    assert assign_resp.json()["department_id"] == str(dept_id)
    assert assign_resp.json()["priority"] == "high"
    assert assign_resp.json()["status"] == "ASSIGNED"

    # Official resolves ticket
    resolve_resp = await client.post(
        f"/v1/admin/grievances/{grievance_id}/status",
        json={"to_status": "RESOLVED", "note": "Handle replaced and tested"},
        headers={"Authorization": f"Bearer {off_token}"},
    )
    assert resolve_resp.status_code == 200
    assert resolve_resp.json()["status"] == "RESOLVED"

    # Resident submits idempotent feedback (must keep status RESOLVED)
    fb_key = uuid4()
    fb_resp = await client.post(
        f"/v1/grievances/{grievance_id}/feedback",
        json={"rating": 2, "comment": "Still leaking after repair"},
        headers={"Authorization": f"Bearer {res_token}", "Idempotency-Key": str(fb_key)},
    )
    assert fb_resp.status_code == 201
    assert fb_resp.json()["to_status"] == "RESOLVED"
    fb_replay = await client.post(
        f"/v1/grievances/{grievance_id}/feedback",
        json={"rating": 2, "comment": "Still leaking after repair"},
        headers={"Authorization": f"Bearer {res_token}", "Idempotency-Key": str(fb_key)},
    )
    assert fb_replay.status_code == 200
    assert fb_replay.json() == fb_resp.json()

    # Resident reopens idempotently -> status becomes REOPENED
    reopen_key = uuid4()
    reopen_resp = await client.post(
        f"/v1/grievances/{grievance_id}/reopen",
        json={"reason": "Water leakage started again"},
        headers={"Authorization": f"Bearer {res_token}", "Idempotency-Key": str(reopen_key)},
    )
    assert reopen_resp.status_code == 200
    assert reopen_resp.json()["status"] == "REOPENED"

    reopen_replay = await client.post(
        f"/v1/grievances/{grievance_id}/reopen",
        json={"reason": "Water leakage started again"},
        headers={"Authorization": f"Bearer {res_token}", "Idempotency-Key": str(reopen_key)},
    )
    assert reopen_replay.status_code == 200
    assert reopen_replay.json() == reopen_resp.json()

    # Timeline events endpoint shows full ordered sequence
    events_resp = await client.get(
        f"/v1/grievances/{grievance_id}/events",
        headers={"Authorization": f"Bearer {res_token}"},
    )
    assert events_resp.status_code == 200
    assert [e["to_status"] for e in events_resp.json()["events"]] == [
        "SUBMITTED",
        "ASSIGNED",
        "RESOLVED",
        "RESOLVED",
        "REOPENED",
    ]

    # Public /track/{tracking_id} works without auth and exposes ZERO PII
    track_resp = await client.get(f"/v1/grievances/track/{tracking_id.lower()}")
    assert track_resp.status_code == 200
    track_body = track_resp.json()
    assert track_body["tracking_id"] == tracking_id
    assert track_body["status"] == "REOPENED"
    for pii_field in ("reporter_id", "operator_id", "description", "latitude", "longitude"):
        assert pii_field not in track_body
    assert len(track_body["events"]) == 5

    # Verify AuditLog captured both admin assignment and status transition
    async with db_session_factory() as session:
        audits = (
            (
                await session.execute(
                    select(AuditLog).where(
                        AuditLog.tenant_id == GP_ALPHA_ID,
                        AuditLog.actor_id == official_id,
                    )
                )
            )
            .scalars()
            .all()
        )
        assert {a.action for a in audits} == {"grievance.assign", "grievance.status"}


async def test_grievance_rbac_and_cross_tenant_denial(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Enforce guest denial, citizen denial on admin ops, and cross-tenant isolation."""
    alpha_res, _ = await _create_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="a_res", role=Role.RESIDENT
    )
    beta_off, _ = await _create_and_login(
        client, db_session_factory, tenant_id=GP_BETA_ID, username="b_off", role=Role.OFFICIAL
    )
    guest_tok = (
        await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    ).json()["access_token"]

    cid = uuid4()
    created = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(cid),
            "channel": "app",
            "category": "water",
            "description": "Cross-tenant guard test complaint.",
        },
        headers={"Authorization": f"Bearer {alpha_res}", "Idempotency-Key": str(cid)},
    )
    gid = created.json()["id"]

    # Guest denied on list/detail/events
    assert (
        await client.get("/v1/grievances", headers={"Authorization": f"Bearer {guest_tok}"})
    ).status_code == 403
    assert (
        await client.get(
            f"/v1/grievances/{gid}", headers={"Authorization": f"Bearer {guest_tok}"}
        )
    ).status_code == 403

    # Resident denied on admin assign/status
    assert (
        await client.post(
            f"/v1/admin/grievances/{gid}/status",
            json={"to_status": "RESOLVED"},
            headers={"Authorization": f"Bearer {alpha_res}"},
        )
    ).status_code == 403

    # Beta official cannot inspect or mutate Alpha grievance
    assert (
        await client.get(
            f"/v1/grievances/{gid}", headers={"Authorization": f"Bearer {beta_off}"}
        )
    ).status_code == 404
    assert (
        await client.post(
            f"/v1/admin/grievances/{gid}/status",
            json={"to_status": "IN_PROGRESS"},
            headers={"Authorization": f"Bearer {beta_off}"},
        )
    ).status_code == 404

    # Reopening an un-resolved SUBMITTED grievance fails with 422
    rk = uuid4()
    assert (
        await client.post(
            f"/v1/grievances/{gid}/reopen",
            json={"reason": "Invalid reopen before resolution"},
            headers={"Authorization": f"Bearer {alpha_res}", "Idempotency-Key": str(rk)},
        )
    ).status_code == 422
