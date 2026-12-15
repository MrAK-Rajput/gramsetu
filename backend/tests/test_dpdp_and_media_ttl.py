"""Real PostgreSQL + MinIO integration tests for DPDP erasure, consent withdrawal, & media TTL."""

from datetime import UTC, datetime, timedelta
from hashlib import sha256
from urllib.request import Request, urlopen
from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import (
    AuditLog,
    ConsentLog,
    Grievance,
    MediaAsset,
    ResidentProfile,
    User,
)
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def _login_role(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    tenant_id: UUID,
    username: str,
    role: Role,
    pin: str = "4321",
) -> tuple[str, str, UUID]:
    uid = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=tenant_id,
                username=username,
                pin_hash=hash_pin(pin),
                role=role.value,
                phone="+919999900001",
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid,
                tenant_id=tenant_id,
                display_name=username.title(),
                language="hi",
                ward="Ward 3",
            )
        )
        await session.commit()
    resp = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(tenant_id), "username": username, "pin": pin},
    )
    assert resp.status_code == 200
    body = resp.json()
    return str(body["access_token"]), str(body["refresh_token"]), uid


async def test_dpdp_account_erasure_and_consent_withdrawal(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify DELETE /v1/me anonymizes PII & blocks future auth, and consent withdrawal logs."""
    res_token, res_refresh, res_uid = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="dpdp_res", role=Role.RESIDENT
    )
    other_token, _, _ = await _login_role(
        client, db_session_factory, tenant_id=GP_BETA_ID, username="dpdp_beta", role=Role.RESIDENT
    )

    consent_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            ConsentLog(
                id=consent_id,
                tenant_id=GP_ALPHA_ID,
                user_id=res_uid,
                beneficiary_id=res_uid,
                purpose="grievance_submission",
                mode="voice",
            )
        )
        await session.commit()

    # Cross-tenant resident cannot withdraw Alpha consent -> 404
    cross_withdraw = await client.post(
        f"/v1/consent/{consent_id}/withdraw",
        headers={"Authorization": f"Bearer {other_token}"},
        json={"reason": "cross tenant probe"},
    )
    assert cross_withdraw.status_code == 404

    # Owner withdraws consent cleanly
    withdraw_resp = await client.post(
        f"/v1/consent/{consent_id}/withdraw",
        headers={"Authorization": f"Bearer {res_token}"},
        json={"reason": "No longer wish to keep consent active"},
    )
    assert withdraw_resp.status_code == 201
    w = withdraw_resp.json()
    assert w["status"] == "withdrawn"
    assert w["original_purpose"] == "grievance_submission"

    # Owner requests DPDP erasure
    erase_resp = await client.delete(
        "/v1/me",
        headers={"Authorization": f"Bearer {res_token}"},
    )
    assert erase_resp.status_code == 200
    assert erase_resp.json()["status"] == "deleted"

    # Login, refresh, and /me now fail for the erased account
    assert (
        await client.post(
            "/v1/auth/login",
            json={"tenant_id": str(GP_ALPHA_ID), "username": "dpdp_res", "pin": "4321"},
        )
    ).status_code == 401
    assert (
        await client.post("/v1/auth/refresh", json={"refresh_token": res_refresh})
    ).status_code == 401
    assert (
        await client.get("/v1/me", headers={"Authorization": f"Bearer {res_token}"})
    ).status_code == 401

    async with db_session_factory() as session:
        user_row = await session.scalar(select(User).where(User.id == res_uid))
        assert user_row is not None
        assert user_row.status == "deleted"
        assert user_row.phone is None
        assert user_row.username.startswith("deleted-")
        profile_row = await session.scalar(
            select(ResidentProfile).where(ResidentProfile.user_id == res_uid)
        )
        assert profile_row is not None
        assert profile_row.display_name == "Deleted User"
        assert profile_row.ward is None
        audits = (
            await session.scalars(
                select(AuditLog).where(AuditLog.entity_id.in_([res_uid, consent_id]))
            )
        ).all()
        assert {a.action for a in audits} == {"dpdp_consent_withdrawn", "dpdp_account_erased"}


async def test_orphaned_media_ttl_cleanup_deletes_unreferenced_only(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify TTL cleanup purges unreferenced old MinIO uploads while preserving linked media."""
    off_token, _, off_uid = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="media_off", role=Role.OFFICIAL
    )
    res_token, _, res_uid = await _login_role(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="media_res", role=Role.RESIDENT
    )

    orphan_bytes = b"\xff\xd8\xff\xe0" + b"orphan-data"
    linked_bytes = b"\xff\xd8\xff\xe0" + b"linked-data"

    orphan_presign = await client.post(
        "/v1/media/upload-url",
        headers={"Authorization": f"Bearer {res_token}"},
        json={
            "mime": "image/jpeg",
            "size_bytes": len(orphan_bytes),
            "checksum": sha256(orphan_bytes).hexdigest(),
        },
    )
    assert orphan_presign.status_code == 201
    orphan_id = UUID(orphan_presign.json()["media_asset_id"])
    put_req = Request(
        orphan_presign.json()["upload_url"],
        data=orphan_bytes,
        headers={"Content-Type": "image/jpeg"},
        method="PUT",
    )
    with urlopen(put_req, timeout=5.0) as resp:  # noqa: S310
        assert resp.status in (200, 204)

    linked_presign = await client.post(
        "/v1/media/upload-url",
        headers={"Authorization": f"Bearer {res_token}"},
        json={
            "mime": "image/jpeg",
            "size_bytes": len(linked_bytes),
            "checksum": sha256(linked_bytes).hexdigest(),
        },
    )
    assert linked_presign.status_code == 201
    linked_id = UUID(linked_presign.json()["media_asset_id"])

    # Age both MediaAssets beyond 24 hours and link the second to a grievance
    old_ts = datetime.now(UTC) - timedelta(hours=48)
    async with db_session_factory() as session:
        for asset_id in (orphan_id, linked_id):
            row = await session.scalar(select(MediaAsset).where(MediaAsset.id == asset_id))
            assert row is not None
            row.created_at = old_ts
        session.add(
            Grievance(
                tracking_id="GS-TTL-1",
                client_uuid=uuid4(),
                tenant_id=GP_ALPHA_ID,
                reporter_id=res_uid,
                channel="app",
                category="water",
                description="Linked audio/photo grievance",
                audio_asset_id=linked_id,
                status="SUBMITTED",
            )
        )
        await session.commit()

    # Citizen denied admin cleanup -> 403
    assert (
        await client.post(
            "/v1/admin/media/cleanup-orphans",
            headers={"Authorization": f"Bearer {res_token}"},
        )
    ).status_code == 403

    # Official cleans orphans -> deletes orphan_id only and keeps linked_id
    cleanup = await client.post(
        "/v1/admin/media/cleanup-orphans?ttl_hours=24",
        headers={"Authorization": f"Bearer {off_token}"},
    )
    assert cleanup.status_code == 200
    c_body = cleanup.json()
    assert c_body["deleted_count"] == 1
    assert c_body["deleted_ids"] == [str(orphan_id)]

    async with db_session_factory() as session:
        assert await session.scalar(select(MediaAsset).where(MediaAsset.id == orphan_id)) is None
        assert (
            await session.scalar(select(MediaAsset).where(MediaAsset.id == linked_id)) is not None
        )
        assert off_uid is not None
