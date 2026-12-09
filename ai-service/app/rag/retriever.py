"""FAISS retrieval orchestrator enforcing citations, thresholds, and safe refusal."""

import re

import faiss
import numpy as np

from app.core.config import AiSettings
from app.embeddings.provider import EmbeddingProvider
from app.rag.ingest import IndexedChunk, LoadedFaissStore, build_faiss_store
from app.rag.llm_adapter import GeminiGroundedLlmAdapter
from app.rag.safety import DEFAULT_ESCALATION_CONTACT, check_query_safety
from app.schemas.ai import CitationItem, EscalationInfo, RagQueryResponse

_RAG_STOPWORDS: frozenset[str] = frozenset(
    {
        "what",
        "is",
        "are",
        "the",
        "in",
        "for",
        "of",
        "to",
        "how",
        "can",
        "my",
        "on",
        "with",
        "under",
        "per",
        "by",
        "a",
        "an",
        "or",
        "and",
        "do",
        "does",
        "क्या",
        "है",
        "हैं",
        "कैसे",
        "के",
        "की",
        "का",
        "में",
        "से",
        "को",
        "और",
        "लिए",
        "कितना",
        "कितने",
        "कहाँ",
    }
)


def _content_tokens(text: str) -> set[str]:
    tokens = re.findall(r"[a-z0-9\u0900-\u097F]+", text.lower())
    return {t for t in tokens if len(t) >= 2 and t not in _RAG_STOPWORDS}


class RagRetrieverService:
    """Coordinates FAISS retrieval, grounding check, and citation/refusal responses."""

    def __init__(
        self,
        *,
        settings: AiSettings,
        embedding_provider: EmbeddingProvider,
        llm_adapter: GeminiGroundedLlmAdapter,
        store: LoadedFaissStore | None = None,
    ) -> None:
        self._settings = settings
        self._embedder = embedding_provider
        self._llm = llm_adapter
        self._store = store

    async def ingest(
        self, *, corpus_dir: str | None = None, persist: bool = True
    ) -> LoadedFaissStore:
        """Rebuild FAISS IndexFlatIP over verified documents cleanly."""
        self._store = await build_faiss_store(
            settings=self._settings,
            embedding_provider=self._embedder,
            corpus_dir=corpus_dir,
            persist=persist,
        )
        return self._store

    async def ensure_loaded(self) -> LoadedFaissStore:
        """Lazily build the in-memory FAISS store if not yet loaded."""
        if self._store is None:
            return await self.ingest(persist=False)
        return self._store

    async def query(self, *, query: str, language: str, top_k: int = 3) -> RagQueryResponse:
        """Run safety guardrail, FAISS vector retrieval, and grounded citation synthesis."""
        safety = check_query_safety(query)
        if not safety.allowed:
            return RagQueryResponse(
                answer=None,
                language=language,
                citations=[],
                confidence=0.0,
                escalation=EscalationInfo(
                    needed=True,
                    reason=safety.refusal_reason,
                    contact=DEFAULT_ESCALATION_CONTACT,
                ),
            )

        store = await self.ensure_loaded()
        if not store.chunks:
            return self._refusal(
                language=language,
                confidence=0.0,
                reason="No verified RAG documents are indexed yet.",
            )

        q_vecs, _ = await self._embedder.embed_texts([query])
        q_mat = np.asarray(q_vecs, dtype=np.float32)
        faiss.normalize_L2(q_mat)

        search_k = min(len(store.chunks), max(top_k * 2, len(store.chunks)))
        distances, indices = store.index.search(q_mat, search_k)
        q_tokens = _content_tokens(query)
        target_lang = language[:2].lower()

        scored: list[tuple[float, float, int, IndexedChunk]] = []
        for rank_idx, chunk_idx in enumerate(indices[0]):
            if int(chunk_idx) < 0:
                continue
            chunk = store.chunks[int(chunk_idx)]
            vec_sim = max(0.0, float(distances[0][rank_idx]))
            chunk_tokens = _content_tokens(f"{chunk.title} {chunk.text}")
            token_hits = len(q_tokens & chunk_tokens)
            overlap_ratio = token_hits / len(q_tokens) if q_tokens else 0.0
            lang_bonus = 0.08 if chunk.language.lower().startswith(target_lang) else 0.0
            combined = 0.55 * vec_sim + 0.45 * overlap_ratio + lang_bonus
            scored.append((combined, vec_sim, token_hits, chunk))

        scored.sort(key=lambda item: item[0], reverse=True)
        qualified = [
            item
            for item in scored
            if item[2] >= 1 and (item[0] >= 0.25 or item[1] >= 0.45)
        ]

        if not qualified:
            return self._refusal(
                language=language,
                confidence=round(scored[0][0], 2) if scored else 0.0,
                reason="No verified Water & Sanitation source grounded this question.",
            )

        selected_items = qualified[:top_k]
        top_chunks = [item[3] for item in selected_items]
        top_confidence = round(min(0.99, max(item[0] for item in selected_items)), 2)

        summarized = await self._llm.summarize(
            query=query,
            language=language,
            passages=top_chunks,
        )
        if not summarized.answer:
            return self._refusal(
                language=language,
                confidence=top_confidence,
                reason="Retrieved passages could not ground an explicit answer.",
            )

        citations = [
            CitationItem(
                doc_id=chunk.doc_id,
                title=chunk.title,
                url=chunk.url,
                published_at=chunk.published_at,
                verified_at=chunk.verified_at,
                passage_ref=chunk.passage_ref,
            )
            for chunk in top_chunks
        ]
        return RagQueryResponse(
            answer=summarized.answer,
            language=language,
            citations=citations,
            confidence=top_confidence,
            escalation=EscalationInfo(needed=False, reason=None, contact=None),
        )

    def _refusal(self, *, language: str, confidence: float, reason: str) -> RagQueryResponse:
        return RagQueryResponse(
            answer=None,
            language=language,
            citations=[],
            confidence=confidence,
            escalation=EscalationInfo(
                needed=True,
                reason=reason,
                contact=DEFAULT_ESCALATION_CONTACT,
            ),
        )
