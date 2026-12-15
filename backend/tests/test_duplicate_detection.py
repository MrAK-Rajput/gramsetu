"""Real Postgres+PostGIS integration tests for duplicate grievance detection (T-053)."""

from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

from httpx import AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.roles import Role
from app.auth.security import hash_pin
from app.models.core import Grievance, ResidentProfile, User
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


async def test_duplicate_detection_spatial_window_status_tenant_and_text_fallback(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Verify PostGIS ST_DWithin radius, time window, closed exclusion, tenant scope & fallback."""
    alpha_token, alpha_user = await _create_and_login(
        client, db_session_factory, tenant_id=GP_ALPHA_ID, username="dup_alpha", role=Role.RESIDENT
    )
    _, beta_user = await _create_and_login(
        client, db_session_factory, tenant_id=GP_BETA_ID, username="dup_beta", role=Role.RESIDENT
    )
    guest_resp = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    assert guest_resp.status_code == 200
    guest_token = guest_resp.json()["access_token"]

    now = datetime.now(UTC)
    async with db_session_factory() as session:
        session.add_all(
            [
                # Should match spatial (~100 m away) + recent + open
                Grievance(
                    tracking_id="GS-DUP-NEAR",
                    client_uuid=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    reporter_id=alpha_user,
                    channel="voice",
                    category="water",
                    description="वार्ड 2 का मुख्य हैंडपंप तीन दिन से खराब है और पानी नहीं आ रहा",
                    status="SUBMITTED",
                    location="SRID=4326;POINT(80.6808 27.5705)",
                    created_at=now - timedelta(days=2),
                    updated_at=now - timedelta(days=2),
                ),
                # Excluded: > 500 m away (~25 km away)
                Grievance(
                    tracking_id="GS-DUP-FAR",
                    client_uuid=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    reporter_id=alpha_user,
                    channel="app",
                    category="water",
                    description="वार्ड 2 का मुख्य हैंडपंप तीन दिन से खराब है",
                    status="SUBMITTED",
                    location="SRID=4326;POINT(80.9000 27.8000)",
                    created_at=now - timedelta(days=1),
                    updated_at=now - timedelta(days=1),
                ),
                # Excluded: outside 30-day window
                Grievance(
                    tracking_id="GS-DUP-OLD",
                    client_uuid=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    reporter_id=alpha_user,
                    channel="app",
                    category="water",
                    description="वार्ड 2 का मुख्य हैंडपंप खराब है",
                    status="SUBMITTED",
                    location="SRID=4326;POINT(80.6802 27.5702)",
                    created_at=now - timedelta(days=45),
                    updated_at=now - timedelta(days=45),
                ),
                # Excluded: already VERIFIED_CLOSED
                Grievance(
                    tracking_id="GS-DUP-CLOSED",
                    client_uuid=uuid4(),
                    tenant_id=GP_ALPHA_ID,
                    reporter_id=alpha_user,
                    channel="app",
                    category="water",
                    description="वार्ड 2 का मुख्य हैंडपंप खराब है",
                    status="VERIFIED_CLOSED",
                    location="SRID=4326;POINT(80.6801 27.5701)",
                    created_at=now - timedelta(days=3),
                    updated_at=now - timedelta(days=1),
                ),
                # Excluded: cross-tenant GP Beta at exact coordinate
                Grievance(
                    tracking_id="GS-DUP-BETA",
                    client_uuid=uuid4(),
                    tenant_id=GP_BETA_ID,
                    reporter_id=beta_user,
                    channel="app",
                    category="water",
                    description="वार्ड 2 का मुख्य हैंडपंप खराब है",
                    status="SUBMITTED",
                    location="SRID=4326;POINT(80.6800 27.5700)",
                    created_at=now - timedelta(days=1),
                    updated_at=now - timedelta(days=1),
                ),
            ]
        )
        await session.commit()

    # 1. Guest denied 403
    guest_dup = await client.post(
        "/v1/grievances/duplicate-check",
        headers={"Authorization": f"Bearer {guest_token}"},
        json={"description": "वार्ड 2 का हैंडपंप खराब है", "latitude": 27.5700, "longitude": 80.6800},
    )
    assert guest_dup.status_code == 403

    # 2. Spatial + text check returns only GS-DUP-NEAR with distance <= 500 m
    spatial_resp = await client.post(
        "/v1/grievances/duplicate-check",
        headers={"Authorization": f"Bearer {alpha_token}"},
        json={
            "description": "वार्ड 2 मुख्य हैंडपंप खराब है पानी नहीं आ रहा",
            "category": "water",
            "latitude": 27.5700,
            "longitude": 80.6800,
            "radius_meters": 500,
            "window_days": 30,
        },
    )
    assert spatial_resp.status_code == 200
    spatial_body = spatial_resp.json()
    assert spatial_body["match_mode"] == "spatial_and_text"
    ids = [item["tracking_id"] for item in spatial_body["candidates"]]
    assert ids == ["GS-DUP-NEAR"]
    assert 0.0 < spatial_body["candidates"][0]["distance_meters"] <= 500.0
    assert spatial_body["candidates"][0]["text_similarity"] >= 0.4

    # 3. Text-only fallback when GPS omitted finds both open recent Alpha water tickets
    text_resp = await client.post(
        "/v1/grievances/duplicate-check",
        headers={"Authorization": f"Bearer {alpha_token}"},
        json={
            "description": "वार्ड 2 मुख्य हैंडपंप खराब है",
            "category": "water",
        },
    )
    assert text_resp.status_code == 200
    text_body = text_resp.json()
    assert text_body["match_mode"] == "text_only"
    text_ids = {item["tracking_id"] for item in text_body["candidates"]}
    assert text_ids == {"GS-DUP-NEAR", "GS-DUP-FAR"}
    for item in text_body["candidates"]:
        assert item["distance_meters"] is None

    # 4. Non-blocking: resident can still submit grievance after duplicate warning
    cid = str(uuid4())
    create_resp = await client.post(
        "/v1/grievances",
        headers={"Authorization": f"Bearer {alpha_token}", "Idempotency-Key": cid},
        json={
            "client_uuid": cid,
            "channel": "app",
            "category": "water",
            "description": "वार्ड 2 मुख्य हैंडपंप खराब है",
            "latitude": 27.5700,
            "longitude": 80.6800,
        },
    )
    assert create_resp.status_code == 201
