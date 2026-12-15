"""Phase 3 tests: bilingual notices, feed staleness, DPDP erasure + media cleanup, pagination."""

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

import httpx
import pytest
from httpx import AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.core.config import Settings
from app.models.core import MediaAsset, ResidentProfile, User
from app.services.storage_service import ObjectStorageService
from tests.conftest import GP_ALPHA_ID


async def _register_resident(
    client: AsyncClient, *, username: str, pin: str = "1234"
) -> tuple[str, UUID]:
    resp = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": username,
            "pin": pin,
            "display_name": username.title(),
            "language": "hi",
            "ward": "Ward 1",
        },
    )
    assert resp.status_code == 201
    token = str(resp.json()["access_token"])
    me = await client.get("/v1/me", headers={"Authorization": f"Bearer {token}"})
    assert me.status_code == 200
    return token, UUID(me.json()["user_id"])


async def _create_official(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    *,
    username: str,
) -> str:
    uid = uuid4()
    async with db_session_factory() as session:
        session.add(
            User(
                id=uid,
                tenant_id=GP_ALPHA_ID,
                username=username,
                pin_hash=hash_pin("4567"),
                role=Role.OFFICIAL.value,
            )
        )
        await session.flush()
        session.add(
            ResidentProfile(
                user_id=uid, tenant_id=GP_ALPHA_ID, display_name=username, language="hi"
            )
        )
        await session.commit()
    login = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(GP_ALPHA_ID), "username": username, "pin": "4567"},
    )
    assert login.status_code == 200
    return str(login.json()["access_token"])


@pytest.mark.asyncio
async def test_bilingual_notices_lang_resolution_and_delta_payload(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Notices return separate EN and HI text without concatenating both languages."""
    off_token = await _create_official(
        client, db_session_factory, username=f"off_biling_{uuid4().hex[:6]}"
    )
    guest_token = (
        await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    ).json()["access_token"]

    create = await client.post(
        "/v1/admin/notices",
        json={
            "category": "water",
            "title": "Pump Cleaning",
            "title_en": "Pump Cleaning",
            "title_hi": "पंप की सफाई",
            "body": "Scheduled cleaning tomorrow.",
            "body_en": "Scheduled cleaning tomorrow.",
            "body_hi": "कल सुबह पंप की सफाई होगी।",
            "expires_at": (datetime.now(UTC) + timedelta(days=5)).isoformat(),
        },
        headers={"Authorization": f"Bearer {off_token}"},
    )
    assert create.status_code == 201
    notice_id = create.json()["id"]

    hi_list = await client.get(
        "/v1/notices?lang=hi", headers={"Authorization": f"Bearer {guest_token}"}
    )
    assert hi_list.status_code == 200
    hi_item = next(item for item in hi_list.json()["items"] if item["id"] == notice_id)
    assert hi_item["title"] == "पंप की सफाई"
    assert hi_item["body"] == "कल सुबह पंप की सफाई होगी।"
    assert hi_item["title_en"] == "Pump Cleaning"
    assert hi_item["title_hi"] == "पंप की सफाई"

    en_item_resp = await client.get(
        f"/v1/notices/{notice_id}?lang=en",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert en_item_resp.status_code == 200
    assert en_item_resp.json()["title"] == "Pump Cleaning"
    assert en_item_resp.json()["body"] == "Scheduled cleaning tomorrow."

    delta = await client.get(
        "/v1/sync/changes?resource=notices",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert delta.status_code == 200
    delta_item = next(item for item in delta.json()["items"] if item["id"] == notice_id)
    assert delta_item["payload"]["title_en"] == "Pump Cleaning"
    assert delta_item["payload"]["title_hi"] == "पंप की सफाई"


@pytest.mark.asyncio
async def test_fallback_weather_and_mandi_feeds_mark_stale_true(client: AsyncClient) -> None:
    """When live IMD/Agmarknet URLs are unconfigured, cached fallback must report stale=true."""
    guest_token = (
        await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    ).json()["access_token"]
    headers = {"Authorization": f"Bearer {guest_token}"}

    weather = await client.get("/v1/feeds/weather", headers=headers)
    assert weather.status_code == 200
    assert weather.json()["stale"] is True
    assert weather.json()["payload"]["is_fallback"] is True
    assert weather.json()["payload"]["temperature_c"] is None

    mandi = await client.get("/v1/feeds/mandi", headers=headers)
    assert mandi.status_code == 200
    assert mandi.json()["stale"] is True
    assert mandi.json()["payload"]["is_fallback"] is True


@pytest.mark.asyncio
async def test_delete_me_erases_unreferenced_media_and_revokes_token(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
    test_settings: Settings,
) -> None:
    """DELETE /v1/me purges unreferenced user media objects from MinIO and blocks reuse."""
    token, user_id = await _register_resident(client, username=f"dpdp_{uuid4().hex[:6]}")
    headers = {"Authorization": f"Bearer {token}"}

    # Upload an unreferenced media asset owned by this resident
    up = await client.post(
        "/v1/media/upload-url",
        json={
            "mime": "image/jpeg",
            "size_bytes": 16,
            "checksum": "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
        },
        headers=headers,
    )
    assert up.status_code == 201
    asset_id = UUID(up.json()["media_asset_id"])
    get_url = ObjectStorageService(test_settings).presign_get(
        object_key=up.json()["object_key"]
    )
    async with httpx.AsyncClient(timeout=5.0) as http_client:
        put_res = await http_client.put(
            up.json()["upload_url"],
            content=b"0123456789abcdef",
            headers={"Content-Type": "image/jpeg"},
        )
        assert put_res.status_code in (200, 204)

    delete_res = await client.delete("/v1/me", headers=headers)
    assert delete_res.status_code == 200
    assert delete_res.json()["status"] == "deleted"

    # Token must now fail immediately because user status is deleted
    me_after = await client.get("/v1/me", headers=headers)
    assert me_after.status_code == 401

    async with db_session_factory() as session:
        asset_row = (
            await session.execute(select(MediaAsset).where(MediaAsset.id == asset_id))
        ).scalar_one_or_none()
        assert asset_row is None
        user_row = (await session.execute(select(User).where(User.id == user_id))).scalar_one()
        assert user_row.status == "deleted"
        assert user_row.pin_hash == "REVOKED"
    async with httpx.AsyncClient(timeout=5.0) as http_client:
        get_after = await http_client.get(get_url)
        assert get_after.status_code == 404


@pytest.mark.asyncio
async def test_grievance_list_pagination(client: AsyncClient) -> None:
    """GET /v1/grievances paginates accurately with limit, offset, total, has_more, next_offset."""
    token, _ = await _register_resident(client, username=f"pag_{uuid4().hex[:6]}")
    headers = {"Authorization": f"Bearer {token}"}
    for idx in range(3):
        cid = str(uuid4())
        res = await client.post(
            "/v1/grievances",
            json={
                "client_uuid": cid,
                "channel": "app",
                "category": "water",
                "description": f"Pagination test complaint {idx} near ward tube well",
                "location_label": "Ward 1",
            },
            headers={**headers, "Idempotency-Key": cid},
        )
        assert res.status_code == 201, res.text

    page1 = await client.get("/v1/grievances?limit=2&offset=0", headers=headers)
    assert page1.status_code == 200
    p1 = page1.json()
    assert len(p1["items"]) == 2
    assert p1["total"] == 3
    assert p1["has_more"] is True
    assert p1["next_offset"] == 2

    page2 = await client.get("/v1/grievances?limit=2&offset=2", headers=headers)
    assert page2.status_code == 200
    p2 = page2.json()
    assert len(p2["items"]) == 1
    assert p2["total"] == 3
    assert p2["has_more"] is False
    assert p2["next_offset"] is None
