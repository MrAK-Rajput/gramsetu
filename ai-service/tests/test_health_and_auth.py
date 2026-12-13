"""Unit and API tests for ai-service health probes and X-API-Key authentication."""

import pytest
from httpx import ASGITransport, AsyncClient

from app.core.config import AiSettings
from app.main import create_ai_app


async def test_health_readyz_and_internal_api_key_auth() -> None:
    """Health endpoints stay public while internal AI endpoints require X-API-Key."""
    app = create_ai_app(AiSettings(ai_service_api_key="test-ai-secret"))
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
        h = await client.get("/v1/healthz")
        assert h.status_code == 200
        assert h.json()["status"] == "ok"

        r = await client.get("/v1/readyz")
        assert r.status_code == 200
        assert r.json()["status"] == "ready"

        unauth = await client.post("/v1/classify", json={"description": "Handpump broken"})
        assert unauth.status_code == 401

        wrong = await client.post(
            "/v1/classify",
            headers={"X-API-Key": "wrong"},
            json={"description": "Handpump broken"},
        )
        assert wrong.status_code == 401

        ok = await client.post(
            "/v1/classify",
            headers={"X-API-Key": "test-ai-secret"},
            json={"description": "Handpump broken"},
        )
        assert ok.status_code == 200
        assert ok.json()["category"] == "water"


def test_non_dev_rejects_placeholder_ai_api_key() -> None:
    """Staging/production AI config rejects placeholder or short AI_SERVICE_API_KEY."""
    with pytest.raises(ValueError, match="AI_SERVICE_API_KEY"):
        AiSettings(app_env="production", ai_service_api_key="change-me")
    valid = AiSettings(app_env="production", ai_service_api_key="strong-prod-internal-key")
    assert valid.app_env == "production"
