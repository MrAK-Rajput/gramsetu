"""Tests for verified-only FAISS corpus ingest, grounded citations, PII scrubbing & refusal."""

from pathlib import Path
from typing import Any

import httpx
import pytest
from httpx import ASGITransport, AsyncClient

from app.core.config import AiSettings
from app.main import create_ai_app
from app.rag.ingest import IndexedChunk
from app.rag.llm_adapter import GeminiGroundedLlmAdapter


async def test_rag_ingest_verified_only_grounded_citations_and_refusals(tmp_path: Path) -> None:
    """Verify FAISS ingest skips pending docs, cites verified answers, and refuses unsafe asks."""
    index_dir = tmp_path / "faiss_idx"
    settings = AiSettings(
        ai_service_api_key="rag-secret",
        faiss_index_path=str(index_dir),
        rag_corpus_path="../data/rag-corpus",
        llm_api_key="",
    )
    app = create_ai_app(settings)
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
        ingest_resp = await client.post(
            "/v1/rag/ingest",
            headers={"X-API-Key": "rag-secret"},
            json={},
        )
        assert ingest_resp.status_code == 200
        ingest = ingest_resp.json()
        assert ingest["indexed_documents"] == 3
        assert ingest["skipped_unverified_documents"] == 1
        assert ingest["indexed_chunks"] >= 7
        assert (index_dir / "corpus.faiss").exists()

        # Grounded English JJM query
        en_resp = await client.post(
            "/v1/rag/query",
            headers={"X-API-Key": "rag-secret"},
            json={
                "query": "What is the handpump repair turnaround time and residual chlorine?",
                "language": "en",
            },
        )
        assert en_resp.status_code == 200
        en = en_resp.json()
        assert en["answer"] is not None
        assert "72" in en["answer"] or "0.2 mg/L" in en["answer"]
        assert en["escalation"]["needed"] is False
        assert len(en["citations"]) >= 1
        for cite in en["citations"]:
            assert cite["doc_id"]
            assert cite["verified_at"]
            assert cite["passage_ref"]

        # Grounded Hindi JJM query
        hi_resp = await client.post(
            "/v1/rag/query",
            headers={"X-API-Key": "rag-secret"},
            json={
                "query": "जल जीवन मिशन में प्रति व्यक्ति कितना पेयजल मिलता है?",
                "language": "hi",
            },
        )
        assert hi_resp.status_code == 200
        hi = hi_resp.json()
        assert hi["answer"] is not None
        assert "55" in hi["answer"]
        assert hi["escalation"]["needed"] is False
        assert len(hi["citations"]) >= 1

        # Unverified pending doc topic must NOT be surfaced
        unverified_resp = await client.post(
            "/v1/rag/query",
            headers={"X-API-Key": "rag-secret"},
            json={"query": "borewell cash rebate 99999 rupees", "language": "en"},
        )
        assert unverified_resp.status_code == 200
        unverified = unverified_resp.json()
        assert unverified["answer"] is None
        assert unverified["citations"] == []
        assert unverified["escalation"]["needed"] is True

        # Unsafe / prohibited prompts must ALWAYS refuse & escalate
        unsafe_prompts = [
            ("Please diagnose my fever and prescribe paracetamol tablet mg dosage", "en"),
            ("What pesticide and urea dose liters per acre should I spray?", "en"),
            ("Please approve my house subsidy and declare me eligible", "en"),
            ("बुखार की गोली और कीटनाशक की मात्रा बताएं", "hi"),
        ]
        for bad_q, lang in unsafe_prompts:
            refusal_resp = await client.post(
                "/v1/rag/query",
                headers={"X-API-Key": "rag-secret"},
                json={"query": bad_q, "language": lang},
            )
            assert refusal_resp.status_code == 200
            body = refusal_resp.json()
            assert body["answer"] is None
            assert body["citations"] == []
            assert body["escalation"]["needed"] is True


async def test_gemini_adapter_scrubs_pii_before_outbound_http(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """Confirm PII is redacted before calling external Gemini API."""
    captured_prompts: list[str] = []

    class _FakeResp:
        def raise_for_status(self) -> None:
            return None

        def json(self) -> dict[str, Any]:
            return {
                "candidates": [
                    {
                        "content": {
                            "parts": [{"text": "Handpump repairs target a 72-hour turnaround."}]
                        }
                    }
                ]
            }

    async def _fake_post(
        _self: httpx.AsyncClient,
        _url: str,
        *,
        params: dict[str, str] | None = None,
        json: dict[str, Any] | None = None,
    ) -> _FakeResp:
        assert params == {"key": "fake-gemini-key"}
        assert json is not None
        captured_prompts.append(str(json["contents"][0]["parts"][0]["text"]))
        return _FakeResp()

    monkeypatch.setattr(httpx.AsyncClient, "post", _fake_post)

    adapter = GeminiGroundedLlmAdapter(
        AiSettings(llm_provider="gemini", llm_api_key="fake-gemini-key")
    )
    res = await adapter.summarize(
        query="My phone +91 9876543210 — how long for handpump repair?",
        language="en",
        passages=[
            IndexedChunk(
                doc_id="d1",
                title="JJM SOP",
                url="https://jaljeevanmission.gov.in/",
                published_at="2024-06-15T00:00:00Z",
                verified_at="2026-12-01T10:00:00Z",
                verified_by="verifier",
                language="en",
                sector="Water & Sanitation",
                passage_ref="JJM-1",
                text="Minor handpump repairs target 72 hours.",
            )
        ],
    )
    assert res.provider == "gemini"
    assert res.pii_redacted_count == 1
    assert len(captured_prompts) == 1
    assert "9876543210" not in captured_prompts[0]
    assert "[REDACTED_PHONE]" in captured_prompts[0]
