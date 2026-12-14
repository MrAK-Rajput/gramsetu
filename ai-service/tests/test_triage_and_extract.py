"""Tests for agentic triage, PyMuPDF PDF chunk extraction, grounding verifier & DB chunk ingest."""

import base64
from pathlib import Path
from types import SimpleNamespace

import fitz
import pytest
from httpx import ASGITransport, AsyncClient

from app.core.config import AiSettings
from app.main import create_ai_app
from app.rag.grounding_verifier import CandidateClaim, verify_grounded_claims
from app.rag.ingest import IndexedChunk


async def test_triage_agent_hazards_hinglish_and_gemini_fallback(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """Safety hazards force urgent SLA, Hinglish routes accurately, and PII is scrubbed."""
    captured_inputs: list[str] = []

    class _FakeAsyncModels:
        async def generate_content(
            self,
            *,
            model: str,
            contents: str,
            config: object,
        ) -> SimpleNamespace:
            captured_inputs.append(contents)
            return SimpleNamespace(
                text=(
                    '{"primary_category": "roads", "secondary_categories": ["sanitation"], '
                    '"sub_issue": "waterlogged_culvert", "urgency_score": 78, "priority": "high", '
                    '"detected_language": "hi-en", '
                    '"bilingual_summary_en": "Culvert damaged and waterlogged near ward", '
                    '"bilingual_summary_hi": "वार्ड में पुलिया क्षतिग्रस्त और जलभराव है", '
                    '"suggested_checklist": ["Inspect culvert slab", "Clear drain"], '
                    '"rationale": "Road culvert failure causing drainage backup"}'
                )
            )

    class _FakeClient:
        def __init__(self, *, api_key: str) -> None:
            self.aio = SimpleNamespace(models=_FakeAsyncModels())

    monkeypatch.setattr("app.triage.agent.genai.Client", _FakeClient)

    app = create_ai_app(AiSettings(ai_service_api_key="triage-secret", llm_api_key="fake-key"))
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
        # 1. Life-safety hazard (hanging live wire in Hinglish) -> deterministic urgent 4h SLA
        wire_resp = await client.post(
            "/v1/ai/triage-grievance",
            headers={"X-API-Key": "triage-secret"},
            json={
                "description": (
                    "Name: Mohan Lal, Phone 9876543210 — khambhe se bijli ka taar toot kar "
                    "latak raha hai aur sparking ho rahi hai"
                ),
                "channel": "app",
            },
        )
        assert wire_resp.status_code == 200
        wire = wire_resp.json()
        assert wire["category"] == "electricity"
        assert wire["priority"] == "urgent"
        assert wire["urgency_score"] >= 90
        assert wire["recommended_sla_hours"] == 4
        assert "electrocution_hazard" in wire["safety_flags"]
        assert wire["pii_redacted_count"] >= 2

        # 2. Ambiguous multi-issue Hinglish complaint triggers free-tier Gemini structured triage
        multi_resp = await client.post(
            "/v1/ai/triage-grievance",
            headers={"X-API-Key": "triage-secret"},
            json={
                "description": (
                    "Phone 9811122233 — puliya toot gayi aur naali ka ganda pani sadak par hai"
                ),
                "deep_triage": True,
            },
        )
        assert multi_resp.status_code == 200
        multi = multi_resp.json()
        assert multi["category"] == "roads"
        assert "sanitation" in multi["secondary_categories"]
        assert (
            multi["recommended_sla_hours"] == 4
        )  # culvert collapse safety floor overrides to urgent
        assert any("[REDACTED_PHONE]" in inp and "9811122233" not in inp for inp in captured_inputs)


def test_grounding_verifier_rejects_fabricated_numbers_and_refs() -> None:
    """Numeric hallucination or non-existent passage_ref must be rejected deterministically."""
    chunk = IndexedChunk(
        doc_id="doc-1",
        title="JJM Guidelines",
        url="https://jaljeevanmission.gov.in/",
        published_at=None,
        verified_at="2026-12-01T00:00:00Z",
        verified_by="verifier",
        language="en",
        sector="water_sanitation",
        passage_ref="jjm-p1",
        text="Jal Jeevan Mission provides 55 litres per capita per day potable water.",
    )
    bad_num = verify_grounded_claims(
        claims=[CandidateClaim(statement="It provides 999 litres per day.", passage_ref="jjm-p1")],
        retrieved_chunks=[chunk],
    )
    assert bad_num.verified_answer is None

    good = verify_grounded_claims(
        claims=[
            CandidateClaim(
                statement="JJM provides 55 litres per capita daily.", passage_ref="jjm-p1"
            )
        ],
        retrieved_chunks=[chunk],
    )
    assert good.verified_answer is not None
    assert "[jjm-p1]" in good.verified_answer


async def test_pdf_extract_and_postgres_payload_ingest(tmp_path: Path) -> None:
    """Extract PDF bytes via PyMuPDF and ingest structured verified chunks cleanly."""
    doc = fitz.open()
    page = doc.new_page()
    page.insert_text(
        (72, 72),
        "# Streetlight Repair Charter\n"
        "LED streetlight faults on Panchayat lanes are repaired within 48 hours.",
    )
    pdf_bytes = doc.tobytes()
    doc.close()

    app = create_ai_app(
        AiSettings(
            ai_service_api_key="rag-secret",
            faiss_index_path=str(tmp_path / "idx"),
            llm_api_key="",
        )
    )
    transport = ASGITransport(app=app)
    async with AsyncClient(transport=transport, base_url="http://ai.local") as client:
        ext_resp = await client.post(
            "/v1/rag/extract-document",
            headers={"X-API-Key": "rag-secret"},
            json={
                "doc_id": "doc-led-1",
                "pdf_base64": base64.b64encode(pdf_bytes).decode("ascii"),
            },
        )
        assert ext_resp.status_code == 200
        ext = ext_resp.json()
        assert ext["extracted_chars"] > 20
        assert len(ext["chunks"]) >= 1

        ingest_resp = await client.post(
            "/v1/rag/ingest",
            headers={"X-API-Key": "rag-secret"},
            json={
                "verified_chunks": [
                    {
                        "doc_id": "doc-led-1",
                        "title": "Streetlight Repair Charter",
                        "url": "https://panchayat.gov.in/streetlight.pdf",
                        "verified_at": "2026-12-14T10:00:00Z",
                        "verified_by": "verifier",
                        "language": "en",
                        "sector": "electricity",
                        "passage_ref": ext["chunks"][0]["passage_ref"],
                        "text": ext["chunks"][0]["content_text"],
                    }
                ]
            },
        )
        assert ingest_resp.status_code == 200
        assert ingest_resp.json()["indexed_chunks"] == 1

        q_resp = await client.post(
            "/v1/rag/query",
            headers={"X-API-Key": "rag-secret"},
            json={"query": "How many hours to repair LED streetlight faults?", "language": "en"},
        )
        assert q_resp.status_code == 200
        q_body = q_resp.json()
        assert q_body["answer"] is not None
        assert "48" in q_body["answer"]
        assert q_body["citations"][0]["doc_id"] == "doc-led-1"
