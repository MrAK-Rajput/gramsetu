"""Tests for `/v1/healthz` and `/v1/readyz` endpoints."""

from httpx import ASGITransport, AsyncClient

from app.core.config import Settings
from app.main import create_app


async def test_healthz_returns_ok(client: AsyncClient) -> None:
    """Liveness check returns 200 OK."""
    response = await client.get("/v1/healthz")
    assert response.status_code == 200
    assert response.json() == {"status": "ok"}


async def test_readyz_returns_ready_against_real_postgres(client: AsyncClient) -> None:
    """Readiness check succeeds against the real PostgreSQL container."""
    response = await client.get("/v1/readyz")
    assert response.status_code == 200
    assert response.json() == {"status": "ready", "database": "ok"}


async def test_readyz_returns_503_problem_detail_when_db_unreachable() -> None:
    """Readiness check returns RFC 9457 problem+json when PostgreSQL is unreachable."""
    broken_settings = Settings(
        app_env="development",
        database_url="postgresql+asyncpg://gramsetu:change-me@127.0.0.1:59999/gramsetu",
    )
    broken_app = create_app(broken_settings)
    try:
        async with AsyncClient(
            transport=ASGITransport(app=broken_app),
            base_url="http://test",
        ) as broken_client:
            response = await broken_client.get("/v1/readyz")
    finally:
        await broken_app.state.db_manager.dispose()

    assert response.status_code == 503
    assert response.headers["content-type"].startswith("application/problem+json")
    body = response.json()
    assert body["status"] == 503
    assert body["title"] == "Service Unavailable"
    assert body["instance"] == "/v1/readyz"
