"""Integration tests for POST /v1/assistant/query (guest+resident, citations, refusal & outage)."""

from httpx import ASGITransport, AsyncClient

from app.core.config import Settings
from app.main import create_app
from app.services.ai_client import (
    AiRagCitation,
    AiRagEscalation,
    AiRagQueryResult,
    AiServiceClient,
)
from tests.conftest import GP_ALPHA_ID


class _StubRagAiClient(AiServiceClient):
    def __init__(self, *, available: bool = True) -> None:
        super().__init__(Settings())
        self.available = available

    async def query_assistant(
        self,
        *,
        query: str,
        language: str,
        top_k: int = 3,
    ) -> AiRagQueryResult | None:
        if not self.available:
            return None
        if "pesticide" in query.lower() or "diagnos" in query.lower():
            return AiRagQueryResult(
                answer=None,
                language=language,
                citations=[],
                confidence=0.0,
                escalation=AiRagEscalation(
                    needed=True,
                    reason="Prohibited topic",
                    contact="Gram Panchayat Sachiv / JJM Helpline 1916",
                ),
            )
        return AiRagQueryResult(
            answer="Handpump repairs have a 72-hour target SLA.",
            language=language,
            citations=[
                AiRagCitation(
                    doc_id="0193a8f5-0000-7000-8000-000000000001",
                    title="JJM SOP",
                    url="https://jaljeevanmission.gov.in/",
                    published_at="2024-06-15T00:00:00Z",
                    verified_at="2026-12-01T10:00:00Z",
                    passage_ref="GP-CitizenCharter Sec 3.2",
                )
            ],
            confidence=0.88,
            escalation=AiRagEscalation(needed=False, reason=None, contact=None),
        )


async def test_assistant_query_guest_citations_refusal_and_offline_escalation() -> None:
    """Verify guest access, verified citations forwarding, safety refusal & offline escalation."""
    live_app = create_app(Settings(), ai_client=_StubRagAiClient(available=True))
    async with AsyncClient(
        transport=ASGITransport(app=live_app), base_url="http://backend.local"
    ) as client:
        guest_tok = (
            await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
        ).json()["access_token"]

        ok = await client.post(
            "/v1/assistant/query",
            headers={"Authorization": f"Bearer {guest_tok}"},
            json={"query": "How long does handpump repair take?", "language": "en"},
        )
        assert ok.status_code == 200
        body = ok.json()
        assert "72-hour" in body["answer"]
        assert body["escalation"]["needed"] is False
        assert len(body["citations"]) == 1
        assert body["citations"][0]["verified_at"]

        refused = await client.post(
            "/v1/assistant/query",
            headers={"Authorization": f"Bearer {guest_tok}"},
            json={"query": "What pesticide spray dose should I use?", "language": "en"},
        )
        assert refused.status_code == 200
        assert refused.json()["answer"] is None
        assert refused.json()["escalation"]["needed"] is True

    down_app = create_app(Settings(), ai_client=_StubRagAiClient(available=False))
    async with AsyncClient(
        transport=ASGITransport(app=down_app), base_url="http://backend.local"
    ) as client:
        guest_tok = (
            await client.post("/v1/auth/guest", json={"tenant_id": str(GP_ALPHA_ID)})
        ).json()["access_token"]
        offline = await client.post(
            "/v1/assistant/query",
            headers={"Authorization": f"Bearer {guest_tok}"},
            json={"query": "How long does handpump repair take?", "language": "en"},
        )
        assert offline.status_code == 200
        assert offline.json()["answer"] is None
        assert offline.json()["escalation"]["needed"] is True
        assert offline.json()["escalation"]["contact"]
