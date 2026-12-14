"""Resilient HTTP client for communicating with the isolated ai-service boundary."""

import asyncio
import json
import logging
from dataclasses import dataclass
from typing import Any
from urllib.error import URLError
from urllib.request import Request, urlopen

from app.core.config import Settings

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class AiClassificationPrediction:
    """ML prediction returned by ai-service POST /v1/classify."""

    category: str
    confidence: float
    department_name: str
    classifier_version: str


@dataclass(frozen=True)
class AiTriageResult:
    """Structured triage assessment returned by ai-service POST /v1/ai/triage-grievance."""

    category: str
    secondary_categories: list[str]
    department_name: str
    priority: str
    urgency_score: int
    recommended_sla_hours: int
    detected_language: str
    confidence: float
    sub_issue: str
    safety_flags: list[str]
    bilingual_summary_en: str
    bilingual_summary_hi: str
    suggested_checklist: list[str]
    rationale: str
    triage_provider: str
    pii_redacted_count: int
    matched_rules: list[str]


@dataclass(frozen=True)
class AiTranscriptionResult:
    """ASR result returned by ai-service POST /v1/speech/transcribe."""

    text: str
    language: str
    confidence: float
    provider: str


@dataclass(frozen=True)
class AiRagCitation:
    """Verified document citation returned by ai-service POST /v1/rag/query."""

    doc_id: str
    title: str
    url: str
    published_at: str | None
    verified_at: str
    passage_ref: str


@dataclass(frozen=True)
class AiRagEscalation:
    """Escalation metadata when ai-service refuses/cannot ground a query."""

    needed: bool
    reason: str | None
    contact: str | None


@dataclass(frozen=True)
class AiRagQueryResult:
    """Grounded RAG response from ai-service."""

    answer: str | None
    language: str
    citations: list[AiRagCitation]
    confidence: float
    escalation: AiRagEscalation


@dataclass(frozen=True)
class AiExtractedChunk:
    """Normalized document chunk returned by ai-service POST /v1/rag/extract-document."""

    chunk_index: int
    passage_ref: str
    heading: str | None
    content_text: str
    content_sha256: str


@dataclass(frozen=True)
class AiRagSyncResult:
    """Result summary returned by ai-service POST /v1/rag/ingest."""

    indexed_documents: int
    skipped_unverified_documents: int
    indexed_chunks: int
    embedding_model: str


class AiServiceClient:
    """Best-effort async adapter calling ai-service; callers always keep deterministic fallback."""

    def __init__(self, settings: Settings) -> None:
        self._base_url = settings.ai_service_url.rstrip("/")
        self._api_key = settings.ai_service_api_key

    async def classify_grievance(self, description: str) -> AiClassificationPrediction | None:
        """Request ML category prediction from ai-service, returning None on outage."""
        data = await self._post_json("/v1/classify", {"description": description[:4000]})
        if data is None:
            return None
        try:
            return AiClassificationPrediction(
                category=str(data["category"]),
                confidence=float(data["confidence"]),
                department_name=str(data["department_name"]),
                classifier_version=str(data.get("classifier_version", "ml-tfidf-v1")),
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/classify response from ai-service: %s", exc)
            return None

    async def triage_grievance(
        self,
        description: str,
        *,
        channel: str = "app",
        deep_triage: bool = False,
    ) -> AiTriageResult | None:
        """Request structured triage analysis (priority, SLA, safety, checklist) or None."""
        data = await self._post_json(
            "/v1/ai/triage-grievance",
            {
                "description": description[:4000],
                "channel": channel[:32],
                "deep_triage": deep_triage,
            },
            timeout_seconds=8.0,
        )
        if data is None:
            return None
        try:
            return AiTriageResult(
                category=str(data["category"]),
                secondary_categories=[str(x) for x in data.get("secondary_categories", [])],
                department_name=str(data["department_name"]),
                priority=str(data["priority"]),
                urgency_score=int(data["urgency_score"]),
                recommended_sla_hours=int(data["recommended_sla_hours"]),
                detected_language=str(data.get("detected_language", "en")),
                confidence=float(data["confidence"]),
                sub_issue=str(data.get("sub_issue", "general_request")),
                safety_flags=[str(x) for x in data.get("safety_flags", [])],
                bilingual_summary_en=str(data.get("bilingual_summary_en", ""))[:240],
                bilingual_summary_hi=str(data.get("bilingual_summary_hi", ""))[:240],
                suggested_checklist=[str(x) for x in data.get("suggested_checklist", [])],
                rationale=str(data.get("rationale", ""))[:240],
                triage_provider=str(data.get("triage_provider", "ml-tfidf-v1")),
                pii_redacted_count=int(data.get("pii_redacted_count", 0)),
                matched_rules=[str(x) for x in data.get("matched_rules", [])],
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/ai/triage-grievance response from ai-service: %s", exc)
            return None

    async def embed_text(self, text: str) -> list[float] | None:
        """Request a 768-dim normalized embedding vector from ai-service, or None on outage."""
        res = await self.embed_text_with_model(text)
        return res[0] if res is not None else None

    async def embed_text_with_model(self, text: str) -> tuple[list[float], str] | None:
        """Request `(vector, model_name)` from ai-service, preserving subclass `embed_text`."""
        if type(self).embed_text is not AiServiceClient.embed_text:
            vec = await self.embed_text(text)
            if vec is None:
                return None
            return vec, "local-bilingual-h768"

        data = await self._post_json("/v1/embeddings", {"texts": [text[:4000]]})
        if data is None:
            return None
        try:
            vectors = data["vectors"]
            if not isinstance(vectors, list) or not vectors:
                return None
            first = vectors[0]
            if not isinstance(first, list) or len(first) != 768:
                return None
            model_name = str(data.get("model", "local-bilingual-h768"))[:64]
            return [float(v) for v in first], model_name
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/embeddings response from ai-service: %s", exc)
            return None

    async def extract_document(
        self,
        *,
        doc_id: str,
        pdf_base64: str | None = None,
        raw_text: str | None = None,
    ) -> list[AiExtractedChunk] | None:
        """Extract & chunk PDF bytes or raw text via ai-service PyMuPDF pipeline."""
        data = await self._post_json(
            "/v1/rag/extract-document",
            {
                "doc_id": doc_id,
                "pdf_base64": pdf_base64,
                "raw_text": raw_text,
            },
            timeout_seconds=15.0,
        )
        if data is None:
            return None
        try:
            return [
                AiExtractedChunk(
                    chunk_index=int(item["chunk_index"]),
                    passage_ref=str(item["passage_ref"]),
                    heading=str(item["heading"]) if item.get("heading") else None,
                    content_text=str(item["content_text"]),
                    content_sha256=str(item["content_sha256"]),
                )
                for item in data.get("chunks", [])
            ]
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/rag/extract-document response: %s", exc)
            return None

    async def sync_rag_corpus(
        self,
        *,
        verified_chunks: list[dict[str, Any]],
        skipped_unverified_documents: int = 0,
    ) -> AiRagSyncResult | None:
        """Push all verified Postgres chunks to ai-service FAISS+BM25 index."""
        data = await self._post_json(
            "/v1/rag/ingest",
            {
                "verified_chunks": verified_chunks,
                "skipped_unverified_documents": skipped_unverified_documents,
            },
            timeout_seconds=20.0,
        )
        if data is None:
            return None
        try:
            return AiRagSyncResult(
                indexed_documents=int(data["indexed_documents"]),
                skipped_unverified_documents=int(data["skipped_unverified_documents"]),
                indexed_chunks=int(data["indexed_chunks"]),
                embedding_model=str(data["embedding_model"]),
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/rag/ingest response: %s", exc)
            return None

    async def transcribe_audio(
        self,
        *,
        audio_base64: str,
        language: str,
        mime: str = "audio/wav",
    ) -> AiTranscriptionResult | None:
        """Forward recorded audio to ai-service ASR, returning None if unreachable."""
        data = await self._post_json(
            "/v1/speech/transcribe",
            {"audio_base64": audio_base64, "language": language, "mime": mime},
            timeout_seconds=10.0,
        )
        if data is None:
            return None
        try:
            return AiTranscriptionResult(
                text=str(data["text"]),
                language=str(data["language"]),
                confidence=float(data["confidence"]),
                provider=str(data["provider"]),
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/speech/transcribe response from ai-service: %s", exc)
            return None

    async def query_assistant(
        self,
        *,
        query: str,
        language: str,
        top_k: int = 3,
    ) -> AiRagQueryResult | None:
        """Forward grounded RAG query to ai-service, returning None cleanly on outage."""
        data = await self._post_json(
            "/v1/rag/query",
            {"query": query[:2000], "language": language, "top_k": top_k},
            timeout_seconds=12.0,
        )
        if data is None:
            return None
        try:
            raw_citations = data.get("citations", [])
            citations = [
                AiRagCitation(
                    doc_id=str(c["doc_id"]),
                    title=str(c["title"]),
                    url=str(c["url"]),
                    published_at=str(c["published_at"]) if c.get("published_at") else None,
                    verified_at=str(c["verified_at"]),
                    passage_ref=str(c["passage_ref"]),
                )
                for c in raw_citations
            ]
            raw_esc = data.get("escalation", {})
            escalation = AiRagEscalation(
                needed=bool(raw_esc.get("needed", False)),
                reason=str(raw_esc["reason"]) if raw_esc.get("reason") else None,
                contact=str(raw_esc["contact"]) if raw_esc.get("contact") else None,
            )
            return AiRagQueryResult(
                answer=str(data["answer"]) if data.get("answer") is not None else None,
                language=str(data.get("language", language)),
                citations=citations,
                confidence=float(data.get("confidence", 0.0)),
                escalation=escalation,
            )
        except (KeyError, TypeError, ValueError) as exc:
            logger.warning("Malformed /v1/rag/query response from ai-service: %s", exc)
            return None

    async def _post_json(
        self,
        path: str,
        payload: dict[str, Any],
        *,
        timeout_seconds: float = 4.0,
    ) -> dict[str, Any] | None:
        url = f"{self._base_url}{path}"
        body = json.dumps(payload).encode("utf-8")
        req = Request(
            url,
            data=body,
            headers={
                "Content-Type": "application/json",
                "X-API-Key": self._api_key,
            },
            method="POST",
        )

        def _invoke() -> dict[str, Any]:
            with urlopen(req, timeout=timeout_seconds) as resp:  # noqa: S310
                if resp.status < 200 or resp.status >= 300:
                    raise OSError(f"ai-service returned HTTP {resp.status}")
                parsed = json.loads(resp.read().decode("utf-8"))
                if not isinstance(parsed, dict):
                    raise ValueError("Expected JSON object from ai-service")
                return parsed

        try:
            return await asyncio.to_thread(_invoke)
        except (OSError, URLError, ValueError, TimeoutError) as exc:
            logger.debug("ai-service call %s unavailable (%s); using local fallback", path, exc)
            return None
