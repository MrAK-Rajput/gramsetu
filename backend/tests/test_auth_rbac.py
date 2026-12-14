"""Tests for OAuth2/JWT auth, username+PIN, guest mode, RBAC, and tenant isolation."""

from typing import Annotated
from uuid import UUID, uuid4

import pytest
from fastapi import Depends, FastAPI
from httpx import ASGITransport, AsyncClient
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.auth.dependencies import get_current_auth, require_roles, require_tenant_access
from app.auth.roles import ALL_ROLES, Role
from app.auth.schemas import AuthContext
from app.auth.security import create_access_token
from app.core.config import Settings
from app.models.core import User
from tests.conftest import GP_ALPHA_ID, GP_BETA_ID


async def test_list_tenants_returns_active_gps(client: AsyncClient) -> None:
    """Public tenant discovery returns seeded Gram Panchayats."""
    response = await client.get("/v1/tenants")
    assert response.status_code == 200
    names = {item["name"] for item in response.json()}
    assert names == {"Rampur GP", "Kishanpur GP"}


async def test_register_resident_and_read_update_me(client: AsyncClient) -> None:
    """Resident registers with username + PIN (no Aadhaar) and updates profile."""
    reg = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "Sita.Devi",
            "pin": "4821",
            "display_name": "Sita Devi",
            "language": "hi",
            "ward": "Ward 3",
        },
    )
    assert reg.status_code == 201
    tokens = reg.json()
    assert tokens["role"] == "resident"
    assert tokens["tenant_id"] == str(GP_ALPHA_ID)
    assert tokens["refresh_token"] is not None

    headers = {"Authorization": f"Bearer {tokens['access_token']}"}
    me = await client.get("/v1/me", headers=headers)
    assert me.status_code == 200
    assert me.json()["username"] == "sita.devi"
    assert me.json()["role"] == "resident"

    updated = await client.patch(
        "/v1/me",
        headers=headers,
        json={"language": "en", "ward": "Ward 4"},
    )
    assert updated.status_code == 200
    assert updated.json()["language"] == "en"
    assert updated.json()["ward"] == "Ward 4"


async def test_register_rejects_extra_fields_and_duplicate_username(client: AsyncClient) -> None:
    """Public register forbids privilege-escalation/Aadhaar fields and duplicate usernames."""
    forbidden_field = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "ram1",
            "pin": "1234",
            "display_name": "Ram",
            "role": "admin",
        },
    )
    assert forbidden_field.status_code == 422

    first = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "ram1",
            "pin": "1234",
            "display_name": "Ram",
        },
    )
    assert first.status_code == 201

    duplicate = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "RAM1",
            "pin": "5678",
            "display_name": "Ram Duplicate",
        },
    )
    assert duplicate.status_code == 409


async def test_same_username_isolated_across_tenants(client: AsyncClient) -> None:
    """Two different Gram Panchayats may have residents with the same username."""
    r1 = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "asha",
            "pin": "1111",
            "display_name": "Asha Alpha",
        },
    )
    r2 = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_BETA_ID),
            "username": "asha",
            "pin": "2222",
            "display_name": "Asha Beta",
        },
    )
    assert r1.status_code == 201
    assert r2.status_code == 201
    assert r1.json()["tenant_id"] != r2.json()["tenant_id"]


async def test_login_wrong_pin_lockout_and_refresh_token_rules(client: AsyncClient) -> None:
    """Repeated invalid PINs lock the account; access tokens cannot be used as refresh tokens."""
    reg = await client.post(
        "/v1/auth/register",
        json={
            "tenant_id": str(GP_ALPHA_ID),
            "username": "mohan",
            "pin": "9021",
            "display_name": "Mohan",
        },
    )
    tokens = reg.json()

    # Access token cannot refresh; refresh token cannot access /v1/me
    bad_refresh = await client.post(
        "/v1/auth/refresh",
        json={"refresh_token": tokens["access_token"]},
    )
    assert bad_refresh.status_code == 401

    bad_me = await client.get(
        "/v1/me",
        headers={"Authorization": f"Bearer {tokens['refresh_token']}"},
    )
    assert bad_me.status_code == 401

    good_refresh = await client.post(
        "/v1/auth/refresh",
        json={"refresh_token": tokens["refresh_token"]},
    )
    assert good_refresh.status_code == 200
    assert good_refresh.json()["access_token"]

    # 4 failed attempts return 401, 5th triggers 429 lockout
    for attempt in range(5):
        resp = await client.post(
            "/v1/auth/login",
            json={
                "tenant_id": str(GP_ALPHA_ID),
                "username": "mohan",
                "pin": "0000",
            },
        )
        expected = 429 if attempt == 4 else 401
        assert resp.status_code == expected

    # Even correct PIN is blocked while locked
    locked = await client.post(
        "/v1/auth/login",
        json={"tenant_id": str(GP_ALPHA_ID), "username": "mohan", "pin": "9021"},
    )
    assert locked.status_code == 429


async def test_guest_token_and_me_exclusion(client: AsyncClient) -> None:
    """Guest token works for guest-allowed scope, has no refresh token, and is denied `/v1/me`."""
    missing_tenant = await client.post(
        "/v1/auth/guest",
        json={"tenant_id": str(uuid4())},
    )
    assert missing_tenant.status_code == 404

    guest = await client.post(
        "/v1/auth/guest",
        json={"tenant_id": str(GP_ALPHA_ID)},
    )
    assert guest.status_code == 200
    body = guest.json()
    assert body["role"] == "guest"
    assert body["refresh_token"] is None

    me_denied = await client.get(
        "/v1/me",
        headers={"Authorization": f"Bearer {body['access_token']}"},
    )
    assert me_denied.status_code == 403


@pytest.mark.parametrize("role", ALL_ROLES)
async def test_rbac_and_cross_tenant_isolation_dependencies(
    app: FastAPI,
    test_settings: Settings,
    db_session_factory: async_sessionmaker[AsyncSession],
    role: Role,
) -> None:
    """Verify role matrix enforcement and strict cross-tenant denial on protected routes."""

    @app.get("/_test/official-only")
    async def official_only(
        auth: Annotated[AuthContext, Depends(require_roles(Role.OFFICIAL, Role.ADMIN))],
    ) -> dict[str, str]:
        return {"role": auth.role.value}

    @app.get("/_test/tenants/{target_tenant_id}/resource")
    async def tenant_resource(
        target_tenant_id: UUID,
        auth: Annotated[AuthContext, Depends(get_current_auth)],
    ) -> dict[str, str]:
        require_tenant_access(target_tenant_id, auth)
        return {"tenant_id": str(auth.tenant_id)}

    subject_id = None if role == Role.GUEST else uuid4()
    if subject_id is not None:
        async with db_session_factory() as session:
            session.add(
                User(
                    id=subject_id,
                    tenant_id=GP_ALPHA_ID,
                    username=f"user_{role.value}",
                    pin_hash="not-used-for-jwt-dep-test",
                    role=role.value,
                    status="active",
                )
            )
            await session.commit()

    token = create_access_token(
        user_id=subject_id,
        tenant_id=GP_ALPHA_ID,
        role=role,
        username=None if role == Role.GUEST else f"user_{role.value}",
        ttl_minutes=15,
        secret=test_settings.jwt_secret,
        algorithm=test_settings.jwt_algorithm,
    )
    headers = {"Authorization": f"Bearer {token}"}

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as c:
        rbac_resp = await c.get("/_test/official-only", headers=headers)
        if role in (Role.OFFICIAL, Role.ADMIN):
            assert rbac_resp.status_code == 200
        else:
            assert rbac_resp.status_code == 403

        same_tenant = await c.get(f"/_test/tenants/{GP_ALPHA_ID}/resource", headers=headers)
        assert same_tenant.status_code == 200

        other_tenant = await c.get(f"/_test/tenants/{GP_BETA_ID}/resource", headers=headers)
        assert other_tenant.status_code == 403


def test_non_dev_rejects_weak_jwt_secret() -> None:
    """Staging/production config rejects default or short JWT_SECRET."""
    with pytest.raises(ValueError, match="JWT_SECRET"):
        Settings(app_env="production", jwt_secret="change-me")


def test_non_dev_rejects_placeholder_ai_and_storage_secrets() -> None:
    """Staging/production config rejects default AI_SERVICE_API_KEY & OBJECT_STORAGE_SECRET_KEY."""
    with pytest.raises(ValueError, match="AI_SERVICE_API_KEY"):
        Settings(
            app_env="production",
            jwt_secret="strong-production-secret-minimum-32-bytes!!",
            ai_service_api_key="change-me",
            object_storage_secret_key="strong-minio-secret-16",
        )
    with pytest.raises(ValueError, match="OBJECT_STORAGE_SECRET_KEY"):
        Settings(
            app_env="staging",
            jwt_secret="strong-staging-secret-minimum-32-bytes!!",
            ai_service_api_key="strong-ai-secret-16",
            object_storage_secret_key="change-me",
        )
