"""Real PostgreSQL+PostGIS+MinIO tests for Panchayat hub, expiry, audit, adapters & TTS."""

import base64
import json
from collections.abc import Iterator
from contextlib import contextmanager
from datetime import UTC, datetime, timedelta
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from threading import Thread
from uuid import UUID, uuid4

import httpx
from httpx import ASGITransport, AsyncClient
from sqlalchemy import select
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.core.config import Settings
from app.main import create_app
from app.models.core import (
    AuditLog,
    DirectoryEntry,
    MediaAsset,
    Notice,
    PublicFeedCache,
    PublicWork,
    ResidentProfile,
    User,
)
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


@contextmanager
def _loopback_mock_services() -> Iterator[str]:
    """Start a real loopback HTTP server simulating AI TTS, IMD weather, and Agmarknet feeds."""

    class _Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: object) -> None:
            return

        def do_POST(self) -> None:
            length = int(self.headers.get("Content-Length", "0"))
            _ = self.rfile.read(length)
            if self.path.startswith("/v1/speech/synthesize"):
                wav_stub = b"RIFF\x24\x00\x00\x00WAVEfmt " + b"\x00" * 32
                payload = json.dumps(
                    {
                        "audio_base64": base64.b64encode(wav_stub).decode("ascii"),
                        "mime": "audio/wav",
                    }
                ).encode("utf-8")
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(payload)))
                self.end_headers()
                self.wfile.write(payload)
            else:
                self.send_response(404)
                self.end_headers()

        def do_GET(self) -> None:
            if self.path.startswith("/imd"):
                payload = json.dumps({"temperature_c": 29.1, "humidity_pct": 58}).encode("utf-8")
            elif self.path.startswith("/mandi"):
                payload = json.dumps(
                    {
                        "market": "Sitapur Mandi",
                        "commodities": [{"name": "Wheat", "modal_price": 2360}],
                    }
                ).encode("utf-8")
            else:
                self.send_response(404)
                self.end_headers()
                return
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(payload)))
            self.end_headers()
            self.wfile.write(payload)

    server = ThreadingHTTPServer(("127.0.0.1", 0), _Handler)
    thread = Thread(target=server.serve_forever, daemon=True)
    thread.start()
    try:
        yield f"http://127.0.0.1:{server.server_port}"
    finally:
        server.shutdown()
        server.server_close()


async def _create_user_and_login(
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


async def test_notices_rbac_audit_expiry_and_archive_tombstones(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Officials publish/update/expire/archive notices with audit logs; guests see non-expired."""
    official_token, official_id = await _create_user_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="pradhan", role=Role.OFFICIAL
    )
    resident_token, _ = await _create_user_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="villager", role=Role.RESIDENT
    )
    beta_official_token, _ = await _create_user_and_login(
        client,
        db_session_factory,
        tenant_id=GP_BETA_ID,
        username="beta_official",
        role=Role.OFFICIAL,
    )
    guest_token = (
        await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    ).json()["access_token"]

    # Non-officials rejected on admin notice routes
    for forbidden_tok in (guest_token, resident_token):
        denied = await client.post(
            "/v1/admin/notices",
            json={"category": "water", "title": "Unauthorized", "body": "Denied notice"},
            headers={"Authorization": f"Bearer {forbidden_tok}"},
        )
        assert denied.status_code == 403

    future_expiry = (datetime.now(UTC) + timedelta(days=3)).isoformat()
    create_resp = await client.post(
        "/v1/admin/notices",
        json={
            "category": "Water",
            "title": "Chlorination schedule",
            "body": "Overhead tank chlorination on Wednesday 7 AM.",
            "expires_at": future_expiry,
        },
        headers={"Authorization": f"Bearer {official_token}"},
    )
    assert create_resp.status_code == 201
    notice_id = UUID(create_resp.json()["id"])
    assert create_resp.json()["category"] == "water"
    assert create_resp.json()["status"] == "published"

    # Insert one already-expired notice in Alpha and one active notice in Beta
    past = datetime.now(UTC) - timedelta(hours=2)
    expired_id = uuid4()
    beta_notice_id = uuid4()
    async with db_session_factory() as session:
        session.add_all(
            [
                Notice(
                    id=expired_id,
                    tenant_id=GP_ALPHA_ID,
                    category="sanitation",
                    title="Old sanitation camp",
                    body="Ended two hours ago",
                    publish_at=past - timedelta(days=1),
                    expires_at=past,
                    status="published",
                ),
                Notice(
                    id=beta_notice_id,
                    tenant_id=GP_BETA_ID,
                    category="water",
                    title="Beta Tank Notice",
                    body="Visible only in Beta GP",
                    publish_at=past,
                    status="published",
                ),
            ]
        )
        await session.commit()

    # Guest lists only non-expired Alpha notice
    list_resp = await client.get(
        "/v1/notices", headers={"Authorization": f"Bearer {guest_token}"}
    )
    assert list_resp.status_code == 200
    assert [n["id"] for n in list_resp.json()["items"]] == [str(notice_id)]

    expired_detail = await client.get(
        f"/v1/notices/{expired_id}", headers={"Authorization": f"Bearer {guest_token}"}
    )
    assert expired_detail.status_code == 404

    # Cross-tenant PATCH denied cleanly as 404
    cross_patch = await client.patch(
        f"/v1/admin/notices/{notice_id}",
        json={"title": "Tampered"},
        headers={"Authorization": f"Bearer {beta_official_token}"},
    )
    assert cross_patch.status_code == 404

    # Update notice and expire stale notices
    patch_resp = await client.patch(
        f"/v1/admin/notices/{notice_id}",
        json={"title": "Updated Chlorination Schedule"},
        headers={"Authorization": f"Bearer {official_token}"},
    )
    assert patch_resp.status_code == 200
    assert patch_resp.json()["title"] == "Updated Chlorination Schedule"

    sweep_resp = await client.post(
        "/v1/admin/notices/expire-stale",
        headers={"Authorization": f"Bearer {official_token}"},
    )
    assert sweep_resp.status_code == 200
    assert sweep_resp.json()["expired_count"] == 1
    assert sweep_resp.json()["expired_ids"] == [str(expired_id)]

    # Archive active notice and verify delta tombstone + audit trail
    del_resp = await client.delete(
        f"/v1/admin/notices/{notice_id}",
        headers={"Authorization": f"Bearer {official_token}"},
    )
    assert del_resp.status_code == 200
    assert del_resp.json()["status"] == "archived"

    delta = await client.get(
        "/v1/sync/changes?resource=notices",
        headers={"Authorization": f"Bearer {guest_token}"},
    )
    assert delta.status_code == 200
    assert all(item["tombstone"] is True for item in delta.json()["items"])

    async with db_session_factory() as session:
        audits = list(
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
        assert {a.action for a in audits} == {
            "notice.create",
            "notice.update",
            "notice.expire_sweep",
            "notice.archive",
        }


async def test_server_tts_hook_synthesizes_to_minio_and_degrades_gracefully(
    db_session_factory: async_sessionmaker[AsyncSession],
    test_settings: Settings,
) -> None:
    """Server TTS hook uploads synthesized audio to MinIO and never blocks if AI is down."""
    with _loopback_mock_services() as mock_base:
        live_settings = Settings(
            app_env="development",
            database_url=test_settings.database_url,
            jwt_secret=test_settings.jwt_secret,
            ai_service_url=mock_base,
            imd_weather_feed_url=f"{mock_base}/imd",
            agmarknet_mandi_feed_url=f"{mock_base}/mandi",
        )
        custom_app = create_app(live_settings)
        try:
            async with AsyncClient(
                transport=ASGITransport(app=custom_app), base_url="http://test"
            ) as custom_client:
                official_token, _ = await _create_user_and_login(
                    custom_client,
                    db_session_factory,
                    tenant_id=GP_ALPHA_ID,
                    username="tts_official",
                    role=Role.OFFICIAL,
                )
                pub = await custom_client.post(
                    "/v1/admin/notices",
                    json={
                        "category": "water",
                        "title": "पानी की टंकी सफाई",
                        "body": "रविवार सुबह 8 बजे से सफाई होगी।",
                        "generate_tts": True,
                        "tts_language": "hi",
                    },
                    headers={"Authorization": f"Bearer {official_token}"},
                )
                assert pub.status_code == 201
                body = pub.json()
                assert body["tts_status"] == "generated"
                assert body["audio_asset_id"] is not None
                assert body["audio_url"] is not None

                # Verify audio bytes exist in real MinIO via returned presigned GET URL
                async with httpx.AsyncClient(timeout=5.0) as media_client:
                    audio_resp = await media_client.get(body["audio_url"])
                    assert audio_resp.status_code == 200
                    assert audio_resp.content.startswith(b"RIFF")

                async with db_session_factory() as session:
                    asset = (
                        await session.execute(
                            select(MediaAsset).where(
                                MediaAsset.id == UUID(body["audio_asset_id"])
                            )
                        )
                    ).scalar_one()
                    assert asset.mime == "audio/wav"

                # Live IMD & Agmarknet adapters cache results and read back from cache
                weather = await custom_client.get(
                    "/v1/feeds/weather",
                    headers={"Authorization": f"Bearer {official_token}"},
                )
                assert weather.status_code == 200
                assert weather.json()["payload"]["source"] == "imd_live"
                assert weather.json()["from_cache"] is False

                weather_cached = await custom_client.get(
                    "/v1/feeds/weather",
                    headers={"Authorization": f"Bearer {official_token}"},
                )
                assert weather_cached.json()["from_cache"] is True
                assert weather_cached.json()["payload"]["temperature_c"] == 29.1

                mandi = await custom_client.get(
                    "/v1/feeds/mandi",
                    headers={"Authorization": f"Bearer {official_token}"},
                )
                assert mandi.status_code == 200
                assert mandi.json()["payload"]["source"] == "agmarknet_live"
        finally:
            await custom_app.state.db_manager.dispose()

    # Unreachable AI service MUST NOT block notice publishing
    offline_settings = Settings(
        app_env="development",
        database_url=test_settings.database_url,
        jwt_secret=test_settings.jwt_secret,
        ai_service_url="http://127.0.0.1:59999",
    )
    offline_app = create_app(offline_settings)
    try:
        async with AsyncClient(
            transport=ASGITransport(app=offline_app), base_url="http://test"
        ) as offline_client:
            guest_or_off, _ = await _create_user_and_login(
                offline_client,
                db_session_factory,
                tenant_id=GP_ALPHA_ID,
                username="tts_offline_off",
                role=Role.OFFICIAL,
            )
            res = await offline_client.post(
                "/v1/admin/notices",
                json={
                    "category": "water",
                    "title": "Non-blocking Notice",
                    "body": "Must succeed even when AI TTS is offline.",
                    "generate_tts": True,
                },
                headers={"Authorization": f"Bearer {guest_or_off}"},
            )
            assert res.status_code == 201
            assert res.json()["tts_status"] == "deferred_ai_unavailable"
            assert res.json()["audio_asset_id"] is None
    finally:
        await offline_app.state.db_manager.dispose()


async def test_directory_works_charter_portals_and_admin_feed_refresh(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Serve PostGIS directory/works, charter, portal deep-links & feed fallbacks per tenant."""
    async with db_session_factory() as session:
        session.add_all(
            [
                DirectoryEntry(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    name="Dr. Asha Verma",
                    role_type="anm",
                    contact="9900112233",
                    location="SRID=4326;POINT(80.6800 27.5700)",
                ),
                DirectoryEntry(
                    id=uuid4(),
                    tenant_id=GP_BETA_ID,
                    name="Beta Secretary",
                    role_type="secretary",
                    contact="8800112233",
                ),
                PublicWork(
                    id=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    title="Ward 1 Drain Desilting",
                    status="completed",
                    budget_text="INR 1,20,000",
                    location="SRID=4326;POINT(80.6810 27.5715)",
                ),
            ]
        )
        await session.commit()

    guest_token = (
        await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    ).json()["access_token"]
    guest_headers = {"Authorization": f"Bearer {guest_token}"}

    dir_resp = await client.get("/v1/directory", headers=guest_headers)
    assert dir_resp.status_code == 200
    assert len(dir_resp.json()["items"]) == 1
    item = dir_resp.json()["items"][0]
    assert item["name"] == "Dr. Asha Verma"
    assert abs(item["latitude"] - 27.57) < 0.001
    assert abs(item["longitude"] - 80.68) < 0.001

    works_resp = await client.get("/v1/works", headers=guest_headers)
    assert works_resp.status_code == 200
    assert len(works_resp.json()["items"]) == 1
    assert works_resp.json()["items"][0]["status"] == "completed"

    charter_resp = await client.get("/v1/charter", headers=guest_headers)
    assert charter_resp.status_code == 200
    assert len(charter_resp.json()["services"]) >= 3

    portals_resp = await client.get("/v1/feeds/portals", headers=guest_headers)
    assert portals_resp.status_code == 200
    links = portals_resp.json()["payload"]["links"]
    assert len(links) >= 3
    assert all(link["read_only"] is True for link in links)

    # Refresh feeds via admin endpoint and verify PublicFeedCache + AuditLog
    off_token, _ = await _create_user_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="feed_off", role=Role.OFFICIAL
    )
    refresh_resp = await client.post(
        "/v1/admin/feeds/refresh",
        json={"source_types": ["weather", "mandi", "portal"]},
        headers={"Authorization": f"Bearer {off_token}"},
    )
    assert refresh_resp.status_code == 200
    assert {r["source_type"] for r in refresh_resp.json()} == {"weather", "mandi", "portal"}

    async with db_session_factory() as session:
        cached_count = len(
            (
                await session.execute(
                    select(PublicFeedCache).where(PublicFeedCache.tenant_id == GP_ALPHA_ID)
                )
            )
            .scalars()
            .all()
        )
        assert cached_count >= 3
