"""Real PostgreSQL + MinIO integration tests for presigned media uploads."""

import hashlib
from uuid import UUID

import httpx
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.config import Settings
from app.models.core import MediaAsset
from app.services.storage_service import ObjectStorageService
from tests.conftest import GP_ALPHA_ID


async def _register_resident(client: AsyncClient, username: str) -> str:
    resp = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": username,
            "pin": "4321",
            "display_name": username.title(),
            "language": "hi",
        },
    )
    assert resp.status_code == 201
    return str(resp.json()["access_token"])


async def test_presigned_media_upload_puts_and_reads_from_minio(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    test_settings: Settings,
) -> None:
    """Resident obtains presigned PUT URL, uploads bytes to real MinIO, and persists metadata."""
    token = await _register_resident(client, "meera_media")
    payload_bytes = b"\xff\xd8\xff\xe0" + b"gramsetu-compressed-jpeg" * 64
    checksum = hashlib.sha256(payload_bytes).hexdigest()

    presign_resp = await client.post(
        "/v1/media/upload-url",
        json={
            "mime": "image/jpeg",
            "size_bytes": len(payload_bytes),
            "checksum": checksum,
        },
        headers={"Authorization": f"Bearer {token}"},
    )
    assert presign_resp.status_code == 201
    body = presign_resp.json()
    asset_id = UUID(body["media_asset_id"])
    object_key = body["object_key"]
    assert object_key.startswith(f"{GP_ALPHA_ID}/")
    assert body["method"] == "PUT"
    assert body["headers"] == {"Content-Type": "image/jpeg"}

    async with httpx.AsyncClient(timeout=10.0) as storage_client:
        put_resp = await storage_client.put(
            body["upload_url"],
            content=payload_bytes,
            headers=body["headers"],
        )
        assert put_resp.status_code == 200

        signer = ObjectStorageService(test_settings)
        get_url = signer.presign_get(object_key=object_key)
        get_resp = await storage_client.get(get_url)
        assert get_resp.status_code == 200
        assert get_resp.content == payload_bytes

    async with db_session_factory() as session:
        stored = (
            await session.execute(select(MediaAsset).where(MediaAsset.id == asset_id))
        ).scalar_one()
        assert stored.tenant_id == GP_ALPHA_ID
        assert stored.object_key == object_key
        assert stored.size_bytes == len(payload_bytes)
        assert stored.checksum == checksum


async def test_media_upload_enforces_guest_denial_mime_and_size_caps(
    client: AsyncClient,
) -> None:
    """Reject guests with 403 and reject unsupported MIME types or oversized media with 422."""
    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    guest_token = guest_resp.json()["access_token"]
    dummy_sha = "a" * 64

    guest_upload = await client.post(
        "/v1/media/upload-url",
        json={"mime": "image/jpeg", "size_bytes": 1024, "checksum": dummy_sha},
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert guest_upload.status_code == 403

    token = await _register_resident(client, "kavita_media")
    bad_mime = await client.post(
        "/v1/media/upload-url",
        json={"mime": "application/x-msdownload", "size_bytes": 1024, "checksum": dummy_sha},
        headers={"Authorization": f"Bearer {token}"},
    )
    assert bad_mime.status_code == 422

    too_big = await client.post(
        "/v1/media/upload-url",
        json={
            "mime": "audio/aac",
            "size_bytes": 6 * 1024 * 1024,
            "checksum": dummy_sha,
        },
        headers={"Authorization": f"Bearer {token}"},
    )
    assert too_big.status_code == 422
