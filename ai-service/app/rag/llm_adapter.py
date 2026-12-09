"""Grounded LLM adapter (Gemini API with PII scrubbing + deterministic extractive fallback)."""

import logging
from dataclasses import dataclass

import httpx

from app.core.config import AiSettings
from app.pii.scrubber import scrub_pii
from app.rag.ingest import IndexedChunk

logger = logging.getLogger(__name__)


@dataclass(frozen=True)
class GroundedAnswerResult:
    """Grounded answer or explicit ungrounded signal."""

    answer: str | None
    provider: str
    pii_redacted_count: int


class GeminiGroundedLlmAdapter:
    """Synthesizes answers strictly constrained to retrieved passages after PII scrubbing."""

    def __init__(self, settings: AiSettings) -> None:
        self._settings = settings

    async def summarize(
        self,
        *,
        query: str,
        language: str,
        passages: list[IndexedChunk],
    ) -> GroundedAnswerResult:
        """Produce a strictly grounded response from verified passages only."""
        scrubbed_query = scrub_pii(query)
        if not passages:
            return GroundedAnswerResult(
                answer=None,
                provider="none",
                pii_redacted_count=scrubbed_query.redacted_count,
            )

        api_key = self._settings.llm_api_key.strip()
        if self._settings.llm_provider == "gemini" and api_key:
            try:
                gemini_answer = await self._call_gemini(
                    query=scrubbed_query.scrubbed_text,
                    language=language,
                    passages=passages,
                    api_key=api_key,
                )
                if gemini_answer:
                    return GroundedAnswerResult(
                        answer=gemini_answer,
                        provider="gemini",
                        pii_redacted_count=scrubbed_query.redacted_count,
                    )
            except (httpx.HTTPError, KeyError, IndexError, ValueError) as exc:
                logger.warning("Gemini generateContent failed; using extractive fallback: %s", exc)

        # Deterministic strictly-extractive summary: 100% grounded verbatim in retrieved chunks
        lead_passages = passages[:2]
        answer_text = " ".join(p.text for p in lead_passages).strip()
        return GroundedAnswerResult(
            answer=answer_text,
            provider="extractive_fallback",
            pii_redacted_count=scrubbed_query.redacted_count,
        )

    async def _call_gemini(
        self,
        *,
        query: str,
        language: str,
        passages: list[IndexedChunk],
        api_key: str,
    ) -> str | None:
        context_block = "\n\n".join(
            f"[{c.passage_ref}] {c.title}: {c.text}" for c in passages
        )
        lang_hint = "Hindi" if language.lower().startswith("hi") else "English"
        prompt = (
            "You are GramSetu Assistant. Answer the user's question ONLY using facts explicitly "
            f"stated in the verified passages below. Reply concisely in {lang_hint}. "
            "Do not invent facts or offer medical diagnoses, pesticide prescriptions, or statutory "
            "approvals. If the passages do not contain the answer, respond with exactly: "
            "UNGROUNDED\n\n"
            f"Verified Passages:\n{context_block}\n\nUser Question: {query}"
        )
        url = (
            "https://generativelanguage.googleapis.com/v1beta/models/"
            f"{self._settings.llm_model_name}:generateContent"
        )
        async with httpx.AsyncClient(timeout=12.0) as client:
            resp = await client.post(
                url,
                params={"key": api_key},
                json={
                    "contents": [{"parts": [{"text": prompt}]}],
                    "generationConfig": {"temperature": 0.0, "maxOutputTokens": 350},
                },
            )
            resp.raise_for_status()
            data = resp.json()
        candidate_text = str(
            data["candidates"][0]["content"]["parts"][0]["text"]
        ).strip()
        if not candidate_text or "UNGROUNDED" in candidate_text.upper():
            return None
        return candidate_text
