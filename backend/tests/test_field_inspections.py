"""Real PostgreSQL + PostGIS integration tests for field inspection tasks and reports."""

from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import AuditLog, InspectionReport, MediaAsset, ResidentProfile, User
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def _login_role(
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
                language="en",
            )
        )
        await session.commit()
    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(tenant_id), "username": username, "pin": pin},
    )
    assert resp.status_code == 200
    return str(resp.json()["access_token"]), uid


async def test_field_inspection_tasks_rbac_idempotent_reports_and_batch_sync(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify official assignment, field_worker filtering, idempotent report & batch sync."""
    off_alpha, _ = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="f_off_a", role=Role.OFFICIAL
    )
    fw_1, fw_1_uid = await _login_role(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="fw_alpha_1",
        role=Role.FIELD_WORKER,
    )
    fw_2, fw_2_uid = await _login_role(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="fw_alpha_2",
        role=Role.FIELD_WORKER,
    )
    res_alpha, _ = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="f_res_a", role=Role.RESIDENT
    )
    off_beta, fw_beta_uid = await _login_role(
        client,
        db_session_factory,
        tenant_id=GP_BETA_ID,
        username="f_off_b",
        role=Role.OFFICIAL,
    )

    # 1. Resident denied inspection routes
    assert (
        await client.get(
            "/v1/inspections/tasks",
            headers={"Authorization": f"Bearer {res_alpha}"},
        )
    ).status_code == 403

    # 2. Cross-tenant assignment rejected cleanly with 404
    cross_tenant = await client.post(
        "/v1/admin/inspection-tasks",
        headers={"Authorization": f"Bearer {off_beta}"},
        json={
            "assignee_id": str(fw_1_uid),
            "title": "Cross-tenant probe",
            "checklist_items": ["Check valve"],
        },
    )
    assert cross_tenant.status_code == 404

    # 3. Official assigns task to fw_1 with PostGIS coordinates & task 2 to fw_2
    t1_resp = await client.post(
        "/v1/admin/inspection-tasks",
        headers={"Authorization": f"Bearer {off_alpha}"},
        json={
            "assignee_id": str(fw_1_uid),
            "title": "Inspect Ward 2 Handpump",
            "checklist_items": ["Check water flow", "Capture photo evidence"],
            "latitude": 25.3176,
            "longitude": 82.9739,
        },
    )
    assert t1_resp.status_code == 201
    t1 = t1_resp.json()
    t1_id = t1["id"]
    assert abs(t1["latitude"] - 25.3176) < 0.001

    t2_resp = await client.post(
        "/v1/admin/inspection-tasks",
        headers={"Authorization": f"Bearer {off_alpha}"},
        json={
            "assignee_id": str(fw_2_uid),
            "title": "Inspect Ward 5 Culvert",
            "checklist_items": ["Check masonry"],
        },
    )
    assert t2_resp.status_code == 201
    t2_id = t2_resp.json()["id"]

    # 4. fw_1 sees ONLY task 1, fw_2 sees ONLY task 2, off_alpha sees both
    list_fw1 = await client.get(
        "/v1/inspections/tasks",
        headers={"Authorization": f"Bearer {fw_1}"},
    )
    assert [row["id"] for row in list_fw1.json()["items"]] == [t1_id]

    list_fw2 = await client.get(
        "/v1/inspections/tasks",
        headers={"Authorization": f"Bearer {fw_2}"},
    )
    assert [row["id"] for row in list_fw2.json()["items"]] == [t2_id]

    list_off = await client.get(
        "/v1/inspections/tasks",
        headers={"Authorization": f"Bearer {off_alpha}"},
    )
    assert len(list_off.json()["items"]) >= 2

    # 5. fw_2 cannot submit a report against fw_1's task (403)
    bad_report_uuid = str(uuid4())
    deny_fw2 = await client.post(
        "/v1/inspections/reports",
        headers={"Authorization": f"Bearer {fw_2}", "Idempotency-Key": bad_report_uuid},
        json={
            "client_uuid": bad_report_uuid,
            "task_id": t1_id,
            "notes": "Not my task",
        },
    )
    assert deny_fw2.status_code == 403

    # 6. fw_1 submits direct idempotent report & retries -> 201 then 200 identical id
    report_uuid = str(uuid4())
    evidence_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            MediaAsset(
                id=evidence_id,
                tenant_id=GP_ALPHA_ID,
                owner_id=fw_1_uid,
                object_key=f"{GP_ALPHA_ID}/{fw_1_uid}/{evidence_id}.jpg",
                mime="image/jpeg",
                size_bytes=2048,
                checksum="b" * 64,
            )
        )
        await session.commit()
    evidence_uuid = str(evidence_id)
    rep_1 = await client.post(
        "/v1/inspections/reports",
        headers={"Authorization": f"Bearer {fw_1}", "Idempotency-Key": report_uuid},
        json={
            "client_uuid": report_uuid,
            "task_id": t1_id,
            "notes": "Handpump platform repaired and tested cleanly.",
            "evidence_asset_ids": [evidence_uuid],
            "checklist_completed": ["Check water flow", "Capture photo evidence"],
            "latitude": 25.3177,
            "longitude": 82.9740,
            "mark_completed": True,
        },
    )
    assert rep_1.status_code == 201
    assert rep_1.json()["task_status"] == "completed"

    rep_1_replay = await client.post(
        "/v1/inspections/reports",
        headers={"Authorization": f"Bearer {fw_1}", "Idempotency-Key": report_uuid},
        json={
            "client_uuid": report_uuid,
            "task_id": t1_id,
            "notes": "Handpump platform repaired and tested cleanly.",
            "evidence_asset_ids": [evidence_uuid],
            "checklist_completed": ["Check water flow", "Capture photo evidence"],
            "latitude": 25.3177,
            "longitude": 82.9740,
            "mark_completed": True,
        },
    )
    assert rep_1_replay.status_code == 200
    assert rep_1_replay.json()["id"] == rep_1.json()["id"]

    # 7. fw_2 syncs report via POST /v1/sync/batch outbox item
    batch_key = str(uuid4())
    item_key = str(uuid4())
    batch_resp = await client.post(
        "/v1/sync/batch",
        headers={"Authorization": f"Bearer {fw_2}", "Idempotency-Key": batch_key},
        json={
            "items": [
                {
                    "entity_type": "inspection_report",
                    "client_uuid": item_key,
                    "payload": {
                        "task_id": t2_id,
                        "notes": "Culvert inspected in offline mode and queued.",
                        "checklist_completed": ["Check masonry"],
                        "mark_completed": True,
                    },
                }
            ]
        },
    )
    assert batch_resp.status_code == 201
    assert batch_resp.json()["results"][0]["entity_type"] == "inspection_report"
    assert batch_resp.json()["results"][0]["server_tracking_id"] == "completed"

    async with db_session_factory() as session:
        reports = (await session.scalars(select(InspectionReport))).all()
        assert len(reports) == 2
        audits = (
            await session.scalars(
                select(AuditLog).where(AuditLog.entity_id.in_([UUID(t1_id), UUID(t2_id)]))
            )
        ).all()
        assert len(audits) == 4
        assert fw_beta_uid is not None
