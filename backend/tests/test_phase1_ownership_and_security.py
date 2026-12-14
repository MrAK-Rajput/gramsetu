"""Phase 1 tests: strict ownership, Guest delta isolation, JWT revocation & rate limits."""

from uuid import uuid4

from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.config import Settings
from app.main import create_app
from app.models.core import ConsentLog, MediaAsset
from tests.conftest import GP_ALPHA_ID


async def _register(
    client: AsyncClient,
    *,
    username: str,
    pin: str = "1234",
) -> tuple[str, dict[str, str]]:
    resp = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": username,
            "pin": pin,
            "display_name": username.title(),
            "language": "hi",
        },
    )
    assert resp.status_code == 201
    token = resp.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}
    me = await client.get("/v1/me", headers=headers)
    assert me.status_code == 200
    return me.json()["user_id"], headers


async def test_guest_cannot_sync_private_delta_resources(client: AsyncClient) -> None:
    """Guest tokens are blocked from grievances and inspection_tasks delta sync."""
    guest = await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
    assert guest.status_code == 200
    headers = {"Authorization": f"Bearer {guest.json()['access_token']}"}

    griev_delta = await client.get("/v1/sync/changes?resource=grievances", headers=headers)
    assert griev_delta.status_code == 403
    assert griev_delta.json()["error_code"] == "FORBIDDEN_ROLE"

    insp_delta = await client.get("/v1/sync/changes?resource=inspection_tasks", headers=headers)
    assert insp_delta.status_code == 403
    assert insp_delta.json()["error_code"] == "FORBIDDEN_ROLE"


async def test_resident_cannot_access_other_users_grievance_media_or_withdrawn_consent(
    client: AsyncClient,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Resident B cannot read Resident A's ticket, attach A's media, or reuse withdrawn consent."""
    user_a_id, headers_a = await _register(client, username="resident_a")
    user_b_id, headers_b = await _register(client, username="resident_b")
    assert user_a_id != user_b_id

    # Resident A files a grievance
    client_uuid_a = str(uuid4())
    created = await client.post(
        "/v1/grievances",
        headers={**headers_a, "Idempotency-Key": client_uuid_a},
        json={
            "client_uuid": client_uuid_a,
            "channel": "app",
            "category": "water",
            "description": "Handpump broken near primary school gate",
        },
    )
    assert created.status_code == 201
    grievance_id = created.json()["id"]

    # Resident B cannot read detail, events, or list Resident A's grievance
    assert (
        await client.get(f"/v1/grievances/{grievance_id}", headers=headers_b)
    ).status_code == 403
    assert (
        await client.get(f"/v1/grievances/{grievance_id}/events", headers=headers_b)
    ).status_code == 403
    listed_b = await client.get("/v1/grievances", headers=headers_b)
    assert listed_b.status_code == 200
    assert listed_b.json()["items"] == []

    # Resident B cannot attach Resident A's MediaAsset
    asset_a_id = uuid4()
    consent_b_id = uuid4()
    async with db_session_factory() as session:
        session.add(
            MediaAsset(
                id=asset_a_id,
                tenant_id=GP_ALPHA_ID,
                owner_id=user_a_id,
                object_key=f"{GP_ALPHA_ID}/{user_a_id}/{asset_a_id}.jpg",
                mime="image/jpeg",
                size_bytes=1024,
                checksum="a" * 64,
            )
        )
        session.add(
            ConsentLog(
                id=consent_b_id,
                tenant_id=GP_ALPHA_ID,
                user_id=user_b_id,
                purpose="assisted_filing",
                mode="voice",
                operator_id=user_b_id,
            )
        )
        await session.commit()

    client_uuid_idor = str(uuid4())
    idor_resp = await client.post(
        "/v1/grievances",
        headers={**headers_b, "Idempotency-Key": client_uuid_idor},
        json={
            "client_uuid": client_uuid_idor,
            "channel": "app",
            "category": "water",
            "description": "Trying to attach someone else photo",
            "media_asset_ids": [str(asset_a_id)],
        },
    )
    assert idor_resp.status_code == 403
    assert idor_resp.json()["error_code"] == "MEDIA_OWNERSHIP_DENIED"

    # Resident B withdraws consent, then cannot submit referencing withdrawn consent_log_id
    withdraw = await client.post(
        f"/v1/consent/{consent_b_id}/withdraw",
        headers=headers_b,
        json={"reason": "No longer wish to proceed"},
    )
    assert withdraw.status_code == 201

    client_uuid_withdrawn = str(uuid4())
    consent_blocked = await client.post(
        "/v1/grievances",
        headers={**headers_b, "Idempotency-Key": client_uuid_withdrawn},
        json={
            "client_uuid": client_uuid_withdrawn,
            "channel": "app",
            "category": "water",
            "description": "Filing with withdrawn consent",
            "consent_log_id": str(consent_b_id),
        },
    )
    assert consent_blocked.status_code == 409
    assert consent_blocked.json()["error_code"] == "CONSENT_WITHDRAWN"


async def test_erased_user_jwt_is_immediately_rejected(client: AsyncClient) -> None:
    """After DELETE /v1/me, an already-issued access JWT cannot call private endpoints."""
    _, headers = await _register(client, username="erase_me_user")
    assert (await client.get("/v1/grievances", headers=headers)).status_code == 200

    erased = await client.delete("/v1/me", headers=headers)
    assert erased.status_code == 200

    blocked = await client.get("/v1/grievances", headers=headers)
    assert blocked.status_code == 401
    assert blocked.json()["error_code"] == "INACTIVE_USER"


async def test_auth_endpoint_rate_limit_enforced(
    test_settings: Settings,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> None:
    """Repeated /v1/auth/login attempts from the same IP trigger 429 RATE_LIMITED."""
    _ = db_session_factory
    strict_settings = test_settings.model_copy(
        update={"auth_rate_limit_max_requests": 3, "auth_rate_limit_window_seconds": 60}
    )
    app = create_app(strict_settings)
    try:
        async with AsyncClient(
            transport=ASGITransport(app=app),
            base_url="http://test",
        ) as limited_client:
            for _ in range(3):
                r = await limited_client.post(
                    "/v1/auth/login",
                    json={"tenant_id": str(GP_ALPHA_ID), "username": "nobody", "pin": "1234"},
                )
                assert r.status_code == 401
            blocked = await limited_client.post(
                "/v1/auth/login",
                json={"tenant_id": str(GP_ALPHA_ID), "username": "nobody", "pin": "1234"},
            )
            assert blocked.status_code == 429
            assert blocked.json()["error_code"] == "RATE_LIMITED"
    finally:
        await app.state.db_manager.dispose()
