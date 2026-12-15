"""Shared pytest fixtures backed by the real PostgreSQL+PostGIS+pgvector container."""

import os
from collections.abc import AsyncIterator
from pathlib import Path
from uuid import UUID

import pytest
from alembic import command
from alembic.config import Config
from fastapi import FastAPI
from httpx import ASGITransport, AsyncClient
from sqlalchemy import text
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.core.config import Settings
from app.core.db import DatabaseManager
from app.main import create_app
from app.models.core import GramPanchayat

GP_ALPHA_ID = UUID("0193a8f0-0000-7000-8000-000000000001")
GP_BETA_ID = UUID("0193a8f0-0000-7000-8000-000000000002")

_BACKEND_DIR = Path(__file__).resolve().parent.parent


def _resolve_database_url() -> str:
    return os.getenv(
        "DATABASE_URL",
        "postgresql+asyncpg://gramsetu:change-me@localhost:5432/gramsetu",
    )


@pytest.fixture(scope="session", autouse=True)
def apply_migrations() -> None:
    """Ensure the test database has the latest Alembic schema applied."""
    alembic_cfg = Config(str(_BACKEND_DIR / "alembic.ini"))
    alembic_cfg.set_main_option("script_location", str(_BACKEND_DIR / "migrations"))
    command.upgrade(alembic_cfg, "head")


@pytest.fixture
def test_settings() -> Settings:
    """Build test settings pointing at the running PostgreSQL container."""
    return Settings(
        app_env="development",
        database_url=_resolve_database_url(),
        jwt_secret="test-only-32-byte-signing-key-for-ci!!",
        enable_background_workers=False,
        imd_weather_feed_url=None,
        imd_weather_api_key=None,
        agmarknet_mandi_feed_url=None,
        agmarknet_api_key=None,
    )


@pytest.fixture
async def db_session_factory(
    test_settings: Settings,
) -> AsyncIterator[async_sessionmaker[AsyncSession]]:
    """Provide a clean migrated database with two seeded Gram Panchayat tenants per test."""
    manager = DatabaseManager(test_settings.database_url)
    try:
        async with manager.session_factory() as session:
            await session.execute(
                text(
                    "TRUNCATE TABLE audit_log, ai_feedback_event, sync_receipt, "
                    "inspection_report, inspection_task, grievance_embedding, grievance_event, "
                    "grievance, department, scheme_document_chunk, scheme_document, "
                    "public_feed_cache, public_work, directory_entry, "
                    'notice, media_asset, consent_log, resident_profile, "user", '
                    "gram_panchayat CASCADE"
                )
            )
            session.add_all(
                [
                    GramPanchayat(
                        id=GP_ALPHA_ID,
                        name="Rampur GP",
                        district="Sitapur",
                        state="Uttar Pradesh",
                        languages=["hi", "en"],
                    ),
                    GramPanchayat(
                        id=GP_BETA_ID,
                        name="Kishanpur GP",
                        district="Sitapur",
                        state="Uttar Pradesh",
                        languages=["hi", "en"],
                    ),
                ]
            )
            await session.commit()

        yield manager.session_factory
    finally:
        await manager.dispose()


@pytest.fixture
async def app(
    test_settings: Settings,
    db_session_factory: async_sessionmaker[AsyncSession],
) -> AsyncIterator[FastAPI]:
    """Create a FastAPI instance backed by real PostgreSQL repositories."""
    _ = db_session_factory
    application = create_app(test_settings)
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
