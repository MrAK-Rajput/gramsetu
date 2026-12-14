"""Real PostgreSQL integration tests for idempotent grievance creation, sync_receipt, and replay."""

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import func, select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import (
    ConsentLog,
    Grievance,
    GrievanceEvent,
    MediaAsset,
    ResidentProfile,
    SyncReceipt,
    User,
)
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def _register_resident(
    client: AsyncClient,
    *,
    tenant_id: UUID,
    username: str,
    pin: str = "4321",
) -> tuple[str, UUID]:
    resp = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(tenant_id),
            "username": username,
            "pin": pin,
            "display_name": username.title(),
            "language": "hi",
        },
    )
    assert resp.status_code == 201
    token = resp.json()["access_token"]
    me_resp = await client.get("/v1/me", headers={"Authorization": f"Bearer {token}"})
    assert me_resp.status_code == 200
    return token, UUID(me_resp.json()["user_id"])


async def _create_and_login_role_user(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    tenant_id: UUID,
    username: str,
    role: Role,
    pin: str = "5678",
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

    login_resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(tenant_id), "username": username, "pin": pin},
    )
    assert login_resp.status_code == 200
    return login_resp.json()["access_token"], user_id


async def test_grievance_idempotent_create_replay_and_clock_skew(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Submitting with Idempotency-Key creates once and replays identically with zero duplicates."""
    token, resident_id = await _register_resident(
        client, tenant_id=GP_ALPHA_ID, username="asha_resident"
    )
    client_uuid = uuid4()
    forged_past = (datetime.now(UTC) - timedelta(days=365)).isoformat()
    payload = {
        "client_uuid": str(client_uuid),
        "channel": "app",
        "category": "water",
        "description": "Handpump near ward 3 school is leaking continuously.",
        "latitude": 27.5678,
        "longitude": 80.6789,
        "client_created_at": forged_past,
    }
    headers = {
        "Authorization": f"Bearer {token}",
        "Idempotency-Key": str(client_uuid),
    }

    first_before = datetime.now(UTC)
    first_resp = await client.post("/v1/grievances", json=payload, headers=headers)
    assert first_resp.status_code == 201
    first_body = first_resp.json()
    assert first_body["client_uuid"] == str(client_uuid)
    assert first_body["tenant_id"] == str(GP_ALPHA_ID)
    assert first_body["reporter_id"] == str(resident_id)
    assert first_body["tracking_id"].startswith("GS-")
    assert first_body["status"] == "SUBMITTED"
    assert first_body["transcript_status"] == "not_applicable"
    server_created = datetime.fromisoformat(first_body["created_at"])
    assert server_created >= first_before - timedelta(seconds=5)

    # Replay must return HTTP 200 with exact identical canonical JSON body
    replay_resp = await client.post("/v1/grievances", json=payload, headers=headers)
    assert replay_resp.status_code == 200
    assert replay_resp.headers.get("X-Idempotent-Replay") == "true"
    assert replay_resp.json() == first_body

    async with db_session_factory() as session:
        g_count = await session.scalar(
            select(func.count()).select_from(Grievance).where(Grievance.client_uuid == client_uuid)
        )
        e_count = await session.scalar(
            select(func.count())
            .select_from(GrievanceEvent)
            .where(GrievanceEvent.grievance_id == UUID(first_body["id"]))
        )
        r_count = await session.scalar(
            select(func.count())
            .select_from(SyncReceipt)
            .where(SyncReceipt.client_uuid == client_uuid)
        )
        assert g_count == 1
        assert e_count == 1
        assert r_count == 1


async def test_idempotency_validation_and_rbac_boundaries(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Enforce missing/mismatched Idempotency-Key, guest write denial, and role scoping."""
    token, _ = await _register_resident(client, tenant_id=GP_ALPHA_ID, username="ramesh")
    cid = uuid4()
    valid_payload = {
        "client_uuid": str(cid),
        "channel": "app",
        "category": "sanitation",
        "description": "Drainage blocked outside primary health centre.",
    }

    missing_hdr = await client.post(
        "/v1/grievances",
        json=valid_payload,
        headers={"Authorization": f"Bearer {token}"},
    )
    assert missing_hdr.status_code == 400
    assert missing_hdr.headers["content-type"].startswith("application/problem+json")

    mismatch_hdr = await client.post(
        "/v1/grievances",
        json=valid_payload,
        headers={
            "Authorization": f"Bearer {token}",
            "Idempotency-Key": str(uuid4()),
        },
    )
    assert mismatch_hdr.status_code == 422

    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    guest_token = guest_resp.json()["access_token"]
    guest_post = await client.post(
        "/v1/grievances",
        json=valid_payload,
        headers={
            "Authorization": f"Bearer {guest_token}",
            "Idempotency-Key": str(cid),
        },
    )
    assert guest_post.status_code == 403

    official_token, _ = await _create_and_login_role_user(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="pradhan_official",
        role=Role.OFFICIAL,
    )
    official_post = await client.post(
        "/v1/grievances",
        json=valid_payload,
        headers={
            "Authorization": f"Bearer {official_token}",
            "Idempotency-Key": str(cid),
        },
    )
    assert official_post.status_code == 403


async def test_cross_tenant_idempotency_isolation_and_sahayak_consent(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Same client_uuid works per tenant while cross-tenant consent references are rejected."""
    shared_uuid = uuid4()
    sahayak_alpha_token, sahayak_alpha_id = await _create_and_login_role_user(
        client,
        db_session_factory,
        tenant_id=GP_ALPHA_ID,
        username="sahayak_alpha",
        role=Role.SAHAYAK,
    )
    beta_token, _ = await _register_resident(
        client, tenant_id=GP_BETA_ID, username="resident_beta"
    )

    consent_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            ConsentLog(
                id=consent_id,
                tenant_id=GP_ALPHA_ID,
                user_id=sahayak_alpha_id,
                purpose="Assisted grievance filing",
                mode="voice",
                operator_id=sahayak_alpha_id,
            )
        )
        await session.commit()

    alpha_resp = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(shared_uuid),
            "channel": "assisted",
            "category": "water",
            "description": "Assisted filing for overhead tank valve repair.",
            "consent_log_id": str(consent_id),
        },
        headers={
            "Authorization": f"Bearer {sahayak_alpha_token}",
            "Idempotency-Key": str(shared_uuid),
        },
    )
    assert alpha_resp.status_code == 201
    assert alpha_resp.json()["operator_id"] == str(sahayak_alpha_id)
    assert alpha_resp.json()["consent_log_id"] == str(consent_id)

    # Cross-tenant reference to GP Alpha consent_log must be rejected on GP Beta
    cross_tenant_ref = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(uuid4()),
            "channel": "app",
            "category": "water",
            "description": "Trying cross-tenant consent log reference.",
            "consent_log_id": str(consent_id),
        },
        headers={
            "Authorization": f"Bearer {beta_token}",
            "Idempotency-Key": str(uuid4()),
        },
    )
    assert cross_tenant_ref.status_code in (404, 422)

    # Identical client_uuid in GP Beta produces an isolated server record without colliding
    beta_resp = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(shared_uuid),
            "channel": "app",
            "category": "sanitation",
            "description": "Beta GP complaint using same client UUID.",
        },
        headers={
            "Authorization": f"Bearer {beta_token}",
            "Idempotency-Key": str(shared_uuid),
        },
    )
    assert beta_resp.status_code == 201
    assert beta_resp.json()["id"] != alpha_resp.json()["id"]
    assert beta_resp.json()["tenant_id"] == str(GP_BETA_ID)


async def test_batch_sync_mixed_new_and_replay_items(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Batch sync handles mixed new and already-synced items without duplicate rows."""
    token, _ = await _register_resident(client, tenant_id=GP_ALPHA_ID, username="batch_user")
    existing_uuid = uuid4()
    await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(existing_uuid),
            "channel": "app",
            "category": "water",
            "description": "Already synced water complaint before batch retry.",
        },
        headers={
            "Authorization": f"Bearer {token}",
            "Idempotency-Key": str(existing_uuid),
        },
    )

    consent_uuid = uuid4()
    new_grievance_uuid = uuid4()
    batch_uuid = uuid4()
    batch_payload = {
        "items": [
            {
                "entity_type": "consent",
                "client_uuid": str(consent_uuid),
                "payload": {"purpose": "Assisted grievance", "mode": "visual"},
            },
            {
                "entity_type": "grievance",
                "client_uuid": str(existing_uuid),
                "payload": {
                    "channel": "app",
                    "category": "water",
                    "description": "Already synced water complaint before batch retry.",
                },
            },
            {
                "entity_type": "grievance",
                "client_uuid": str(new_grievance_uuid),
                "payload": {
                    "channel": "app",
                    "category": "sanitation",
                    "description": "New offline grievance sent inside batch sync.",
                },
            },
        ]
    }
    headers = {
        "Authorization": f"Bearer {token}",
        "Idempotency-Key": str(batch_uuid),
    }

    first = await client.post("/v1/sync/batch", json=batch_payload, headers=headers)
    assert first.status_code == 201
    results = first.json()["results"]
    assert len(results) == 3
    assert results[0]["entity_type"] == "consent"
    assert results[0]["replayed"] is False
    assert results[1]["client_uuid"] == str(existing_uuid)
    assert results[1]["replayed"] is True
    assert results[2]["client_uuid"] == str(new_grievance_uuid)
    assert results[2]["replayed"] is False
    assert results[2]["server_tracking_id"].startswith("GS-")

    replay = await client.post("/v1/sync/batch", json=batch_payload, headers=headers)
    assert replay.status_code == 200
    assert replay.json() == first.json()

    async with db_session_factory() as session:
        g_count = await session.scalar(
            select(func.count()).select_from(Grievance).where(Grievance.tenant_id == GP_ALPHA_ID)
        )
        c_count = await session.scalar(
            select(func.count()).select_from(ConsentLog).where(ConsentLog.tenant_id == GP_ALPHA_ID)
        )
        assert g_count == 2
        assert c_count == 1


async def test_grievance_persists_media_asset_ids_and_rejects_cross_tenant_assets(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Grievances store tenant-owned photo media_asset_ids cleanly and reject cross-tenant refs."""
    token, user_id = await _register_resident(
        client, tenant_id=GP_ALPHA_ID, username="photo_reporter"
    )
    alpha_photo_id = uuid4()
    beta_photo_id = uuid4()
    async with db_session_factory() as session:
        session.add_all(
            [
                MediaAsset(
                    id=alpha_photo_id,
                    tenant_id=GP_ALPHA_ID,
                    owner_id=user_id,
                    object_key=f"{GP_ALPHA_ID}/{user_id}/photo.jpg",
                    mime="image/jpeg",
                    size_bytes=2048,
                    checksum="a" * 64,
                ),
                MediaAsset(
                    id=beta_photo_id,
                    tenant_id=GP_BETA_ID,
                    owner_id=user_id,
                    object_key=f"{GP_BETA_ID}/{user_id}/other.jpg",
                    mime="image/jpeg",
                    size_bytes=2048,
                    checksum="b" * 64,
                ),
            ]
        )
        await session.commit()

    valid_uuid = uuid4()
    resp = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(valid_uuid),
            "channel": "app",
            "category": "roads",
            "description": "Broken culvert near pond",
            "media_asset_ids": [str(alpha_photo_id)],
        },
        headers={"Authorization": f"Bearer {token}", "Idempotency-Key": str(valid_uuid)},
    )
    assert resp.status_code == 201
    assert resp.json()["media_asset_ids"] == [str(alpha_photo_id)]
    assert resp.json()["transcript_status"] == "not_applicable"

    bad_uuid = uuid4()
    cross_resp = await client.post(
        "/v1/grievances",
        json={
            "client_uuid": str(bad_uuid),
            "channel": "app",
            "category": "roads",
            "description": "Cross tenant asset should fail",
            "media_asset_ids": [str(beta_photo_id)],
        },
        headers={"Authorization": f"Bearer {token}", "Idempotency-Key": str(bad_uuid)},
    )
    assert cross_resp.status_code == 404
