"""Shared pytest fixtures using real PostgreSQL container connectivity."""

import os
from collections.abc import AsyncIterator
from uuid import UUID

import pytest
from fastapi import FastAPI
from httpx import ASGITransport, AsyncClient

from app.core.config import Settings
from app.main import create_app
from app.repositories.auth_repo import (
    InMemoryAuthUserRepository,
    InMemoryTenantRepository,
    TenantRecord,
)

GP_ALPHA_ID = UUID("0193a8f0-0000-7000-8000-000000000001")
GP_BETA_ID = UUID("0193a8f0-0000-7000-8000-000000000002")


@pytest.fixture
def test_settings() -> Settings:
    """Build test settings pointing at the running PostgreSQL container."""
    database_url = os.getenv(
        "DATABASE_URL",
        "postgresql+asyncpg://gramsetu:change-me@localhost:5432/gramsetu",
    )
    return Settings(
        app_env="development",
        database_url=database_url,
        jwt_secret="test-only-32-byte-signing-key-for-ci!!",
    )


@pytest.fixture
def tenant_repo() -> InMemoryTenantRepository:
    """Provide two synthetic Gram Panchayat tenants for isolation tests."""
    return InMemoryTenantRepository(
        initial_tenants=[
            TenantRecord(
                id=GP_ALPHA_ID,
                name="Rampur GP",
                district="Sitapur",
                state="Uttar Pradesh",
                languages=["hi", "en"],
            ),
            TenantRecord(
                id=GP_BETA_ID,
                name="Kishanpur GP",
                district="Sitapur",
                state="Uttar Pradesh",
                languages=["hi", "en"],
            ),
        ]
    )


@pytest.fixture
def user_repo() -> InMemoryAuthUserRepository:
    """Provide an isolated user repository per test."""
    return InMemoryAuthUserRepository()


@pytest.fixture
async def app(
    test_settings: Settings,
    tenant_repo: InMemoryTenantRepository,
    user_repo: InMemoryAuthUserRepository,
) -> AsyncIterator[FastAPI]:
    """Create a FastAPI instance and dispose DB resources after each test."""
    application = create_app(
        test_settings,
        tenant_repo=tenant_repo,
        user_repo=user_repo,
    )
    try:
        yield application
    finally:
        await application.state.db_manager.dispose()


@pytest.fixture
async def client(app: FastAPI) -> AsyncIterator[AsyncClient]:
    """Provide an async HTTP client wired to the FastAPI app."""
    async with AsyncClient(
        transport=ASGITransport(app=app),
        base_url="http://test",
    ) as async_client:
        yield async_client
