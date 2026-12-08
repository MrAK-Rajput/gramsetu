"""Shared pytest fixtures using real PostgreSQL container connectivity."""

import os
from collections.abc import AsyncIterator

import pytest
from fastapi import FastAPI
from httpx import ASGITransport, AsyncClient

from app.core.config import Settings
from app.main import create_app


@pytest.fixture
def test_settings() -> Settings:
    """Build test settings pointing at the running PostgreSQL container."""
    database_url = os.getenv(
        "DATABASE_URL",
        "postgresql+asyncpg://gramsetu:change-me@localhost:5432/gramsetu",
    )
    return Settings(app_env="development", database_url=database_url)


@pytest.fixture
async def app(test_settings: Settings) -> AsyncIterator[FastAPI]:
    """Create a FastAPI instance and dispose DB resources after each test."""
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
