"""Real PostgreSQL integration tests for cursor-based delta sync, tombstones, and RBAC."""

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import (
    DirectoryEntry,
    InspectionTask,
    Notice,
    PublicFeedCache,
    PublicWork,
    ResidentProfile,
    SchemeDocument,
    User,
)
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def _create_and_login_user(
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
    return resp.json()["access_token"], user_id


async def test_delta_sync_notices_pagination_tombstones_and_tenant_isolation(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Cursor pagination splits pages cleanly, surfaces expired tombstones, and isolates GPs."""
    base_ts = datetime(2026, 12, 1, 10, 0, tzinfo=UTC)
    expired_id = uuid4()
    n1_id = uuid4()
    n2_id = uuid4()
    beta_id = uuid4()

    async with db_session_factory() as session:
        session.add_all(
            [
                Notice(
                    id=n1_id,
                    tenant_id=GP_ALPHA_ID,
                    category="water",
                    title="Overhead tank cleaning",
                    body="Tank cleaning scheduled Sunday 8 AM.",
                    publish_at=base_ts,
                    expires_at=datetime.now(UTC) + timedelta(days=7),
                    status="published",
                    created_at=base_ts,
                    updated_at=base_ts,
                ),
                Notice(
                    id=n2_id,
                    tenant_id=GP_ALPHA_ID,
                    category="gram_sabha",
                    title="Gram Sabha meeting",
                    body="Quarterly Gram Sabha at Panchayat Bhawan.",
                    publish_at=base_ts,
                    expires_at=datetime.now(UTC) + timedelta(days=5),
                    status="published",
                    created_at=base_ts + timedelta(minutes=1),
                    updated_at=base_ts + timedelta(minutes=1),
                ),
                Notice(
                    id=expired_id,
                    tenant_id=GP_ALPHA_ID,
                    category="sanitation",
                    title="Past fogging drive",
                    body="Completed last month.",
                    publish_at=base_ts,
                    expires_at=datetime.now(UTC) - timedelta(hours=1),
                    status="published",
                    created_at=base_ts + timedelta(minutes=2),
                    updated_at=base_ts + timedelta(minutes=2),
                ),
                Notice(
                    id=beta_id,
                    tenant_id=GP_BETA_ID,
                    category="water",
                    title="Beta GP Notice",
                    body="Should never appear in Alpha sync.",
                    publish_at=base_ts,
                    status="published",
                    created_at=base_ts,
                    updated_at=base_ts,
                ),
            ]
        )
        await session.commit()

    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    assert guest_resp.status_code == 200
    guest_headers = {"Authorization": f"Bearer {guest_resp.json()['access_token']}"}

    page1 = await client.get(
        "/v1/sync/changes?resource=notices&limit=2",
        headers=guest_headers,
    )
    assert page1.status_code == 200
    b1 = page1.json()
    assert b1["has_more"] is True
    assert len(b1["items"]) == 2
    assert b1["items"][0]["id"] == str(n1_id)
    assert b1["items"][0]["tombstone"] is False
    assert b1["items"][1]["id"] == str(n2_id)
    assert b1["cursor"] is not None

    page2 = await client.get(
        f"/v1/sync/changes?resource=notices&limit=2&cursor={b1['cursor']}",
        headers=guest_headers,
    )
    assert page2.status_code == 200
    b2 = page2.json()
    assert b2["has_more"] is False
    assert len(b2["items"]) == 1
    assert b2["items"][0]["id"] == str(expired_id)
    assert b2["items"][0]["tombstone"] is True

    # Polling with latest cursor returns empty items and preserves cursor
    page3 = await client.get(
        f"/v1/sync/changes?resource=notices&cursor={b2['cursor']}",
        headers=guest_headers,
    )
    assert page3.status_code == 200
    assert page3.json()["items"] == []
    assert page3.json()["cursor"] == b2["cursor"]

    # Bad cursor rejected
    bad_cursor = await client.get(
        "/v1/sync/changes?resource=notices&cursor=not-valid-base64!",
        headers=guest_headers,
    )
    assert bad_cursor.status_code == 422


async def test_delta_sync_public_resources_and_rbac_scoping(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Guests read public datasets only; residents/field_workers/officials are scoped by RBAC."""
    now = datetime.now(UTC)
    resident_a_token, _ = await _create_and_login_user(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="res_a", role=Role.RESIDENT
    )
    resident_b_token, _ = await _create_and_login_user(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="res_b", role=Role.RESIDENT
    )
    field_token, field_id = await _create_and_login_user(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="fw_alpha",
        role=Role.FIELD_WORKER,
    )
    official_token, _ = await _create_and_login_user(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="off_alpha",
        role=Role.OFFICIAL,
    )

    async with db_session_factory() as session:
        session.add_all(
            [
                DirectoryEntry(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    name="PHC Rampur",
                    role_type="health_centre",
                    contact="0522-220011",
                    updated_at=now,
                ),
                PublicWork(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    title="Ward 2 Handpump Repair",
                    status="in_progress",
                    budget_text="INR 45,000",
                    updated_at=now,
                ),
                PublicFeedCache(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    source_type="weather",
                    payload_json={"temp_c": 26},
                    fetched_at=now,
                ),
                SchemeDocument(
                    id=uuid4(),
                    title="JJM Rural Water Guidelines",
                    source_url="https://jaljeevanmission.gov.in/guidelines",
                    publisher="Ministry of Jal Shakti",
                    verified_at=now,
                    language="en",
                    sector="water_sanitation",
                    status="approved",
                    updated_at=now,
                ),
                InspectionTask(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    assignee_id=field_id,
                    title="Inspect Ward 4 drain culvert",
                    checklist_json={"items": ["photo", "flow_check"]},
                    status="assigned",
                    updated_at=now,
                ),
            ]
        )
        await session.commit()

    # Resident A creates one grievance
    g_uuid = uuid4()
    create_resp = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(g_uuid),
            "channel": "app",
            "category": "water",
            "description": "Tap pressure low in mohalla.",
        },
        headers={
            "Authorization": f"Bearer {resident_a_token}",
            "Idempotency-Key": str(g_uuid),
        },
    )
    assert create_resp.status_code == 201

    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    guest_headers = {"Authorization": f"Bearer {guest_resp.json()['access_token']}"}
    for res_name in ("directory", "works", "feeds", "schemes"):
        ok = await client.get(f"/v1/sync/changes?resource={res_name}", headers=guest_headers)
        assert ok.status_code == 200
        assert len(ok.json()["items"]) == 1

    for forbidden_res in ("grievances", "inspection_tasks"):
        denied = await client.get(
            f"/v1/sync/changes?resource={forbidden_res}", headers=guest_headers
        )
        assert denied.status_code == 403

    # Resident A sees own grievance; Resident B sees 0; Official sees 1
    res_a_g = await client.get(
        "/v1/sync/changes?resource=grievances",
        headers={"Authorization": f"Bearer {resident_a_token}"},
    )
    assert len(res_a_g.json()["items"]) == 1

    res_b_g = await client.get(
        "/v1/sync/changes?resource=grievances",
        headers={"Authorization": f"Bearer {resident_b_token}"},
    )
    assert len(res_b_g.json()["items"]) == 0

    off_g = await client.get(
        "/v1/sync/changes?resource=grievances",
        headers={"Authorization": f"Bearer {official_token}"},
    )
    assert len(off_g.json()["items"]) == 1

    # Resident cannot read inspection_tasks; Field Worker can
    res_tasks = await client.get(
        "/v1/sync/changes?resource=inspection_tasks",
        headers={"Authorization": f"Bearer {resident_a_token}"},
    )
    assert res_tasks.status_code == 403

    fw_tasks = await client.get(
        "/v1/sync/changes?resource=inspection_tasks",
        headers={"Authorization": f"Bearer {field_token}"},
    )
    assert fw_tasks.status_code == 200
    assert len(fw_tasks.json()["items"]) == 1
