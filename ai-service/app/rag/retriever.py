"""Hybrid Dense (FAISS) + Lexical (BM25) RRF RAG retriever with safety & TTL cache."""

import time
from collections import OrderedDict
from typing import TYPE_CHECKING

import numpy as np

from app.core.config import AiSettings
from app.embeddings.provider import EmbeddingProvider
from app.pii.scrubber import scrub_pii
from app.rag.ingest import (
    IndexedChunk,
    IngestedStore,
    build_and_persist_faiss_index,
    tokenize_for_bm25,
    try_load_persisted_store,
)
from app.rag.llm_adapter import GeminiGroundedLlmAdapter
from app.rag.safety import DEFAULT_ESCALATION_CONTACT, check_query_safety
from app.schemas.ai import CitationItem, EscalationInfo, RagQueryResponse

if TYPE_CHECKING:
    from app.asr_tts.provider import SpeechProvider

_STOPWORDS = frozenset(
    {
        "the",
        "is",
        "are",
        "am",
        "was",
        "were",
        "what",
        "which",
        "who",
        "how",
        "when",
        "where",
        "why",
        "can",
        "should",
        "under",
        "for",
        "with",
        "and",
        "per",
        "many",
        "does",
        "from",
        "into",
        "that",
        "this",
        "क्या",
        "कहाँ",
        "कब",
        "कौन",
        "कितना",
        "कितने",
        "कैसे",
        "के",
        "की",
        "का",
        "में",
        "से",
        "को",
        "है",
        "हैं",
        "होता",
        "मिलता",
        "और",
        "तहत",
        "अंतर्गत",
        "प्रत्येक",
    }
)


class RagRetrieverService:
    """Retrieves verified corpus chunks via Dense+BM25 RRF fusion and generates cited answers."""

    _MAX_QUERY_CACHE = 128

    def __init__(
        self,
        *,
        settings: AiSettings,
        embedding_provider: EmbeddingProvider,
        llm_adapter: GeminiGroundedLlmAdapter,
        speech_provider: "SpeechProvider | None" = None,
    ) -> None:
        self._settings = settings
        self._embedding_provider = embedding_provider
        self._llm_adapter = llm_adapter
        self._speech_provider = speech_provider
        self._store: IngestedStore | None = None
        self._query_cache: OrderedDict[str, tuple[float, RagQueryResponse]] = OrderedDict()

    async def ingest(
        self,
        *,
        corpus_dir: str | None = None,
        verified_chunks: list[IndexedChunk] | None = None,
        skipped_unverified_documents: int = 0,
        persist: bool = True,
    ) -> IngestedStore:
        """Rebuild FAISS + BM25 index strictly from verified corpus documents/chunks."""
        self._store = await build_and_persist_faiss_index(
            settings=self._settings,
            embedding_provider=self._embedding_provider,
            corpus_dir=corpus_dir,
            verified_chunks=verified_chunks,
            skipped_unverified_documents=skipped_unverified_documents,
            persist=persist,
        )
        self._query_cache.clear()
        return self._store

    async def ensure_loaded(self) -> IngestedStore:
        """Load persisted `corpus.faiss` + `chunks.json` if valid, else ingest from corpus dir."""
        if self._store is not None:
            return self._store
        persisted = try_load_persisted_store(self._settings)
        if persisted is not None and persisted.chunks:
            self._store = persisted
            return self._store
        return await self.ingest(persist=True)

    async def query(
        self,
        *,
        query: str,
        language: str = "hi",
        top_k: int = 3,
    ) -> RagQueryResponse:
        """Answer verified civic questions via Hybrid RRF or refuse & escalate cleanly."""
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
        if not store.chunks or store.index.ntotal == 0:
            return self._refusal(
                language=language,
                reason="No verified corpus documents are currently indexed.",
            )

        scrubbed = scrub_pii(query).scrubbed_text
        cache_key = f"{language}:{top_k}:{scrubbed.lower()}"
        now = time.monotonic()
        cached = self._query_cache.get(cache_key)
        if (
            self._settings.rag_cache_ttl_seconds > 0
            and cached is not None
            and (now - cached[0]) < self._settings.rag_cache_ttl_seconds
        ):
            self._query_cache.move_to_end(cache_key)
            return cached[1]

        # Optional cross-lingual query enrichment when Gemini speech/translation is active
        search_queries = [scrubbed]
        if (
            self._speech_provider is not None
            and self._settings.speech_provider == "gemini"
            and self._settings.effective_llm_api_key
        ):
            target_alt = "en" if language.lower().startswith("hi") else "hi"
            translated = await self._speech_provider.translate(
                text=scrubbed,
                source_language=language[:2].lower(),
                target_language=target_alt,
            )
            if translated.provider == "gemini" and translated.translated_text.strip():
                search_queries.append(translated.translated_text.strip())

        q_vecs, q_model = await self._embedding_provider.embed_texts(
            search_queries,
            task_type="RETRIEVAL_QUERY",
        )
        # Only use dense vectors if query and index share the exact same embedding space
        same_space = q_model == store.embedding_model and len(q_vecs) > 0

        n_chunks = len(store.chunks)
        dense_scores = np.zeros(n_chunks, dtype=np.float32)
        if same_space:
            q_mat = np.asarray(q_vecs, dtype=np.float32)
            sims, idxs = store.index.search(q_mat, n_chunks)
            for row_sims, row_idxs in zip(sims, idxs, strict=True):
                for sim, idx in zip(row_sims, row_idxs, strict=True):
                    if 0 <= idx < n_chunks:
                        dense_scores[idx] = max(float(dense_scores[idx]), max(0.0, float(sim)))

        bm25_scores = np.zeros(n_chunks, dtype=np.float32)
        chunk_token_sets = [
            set(tokenize_for_bm25(f"{c.title} {c.sector} {c.text}")) for c in store.chunks
        ]
        best_coverage = np.zeros(n_chunks, dtype=np.float32)
        if store.bm25 is not None:
            for sq in search_queries:
                tokens = [t for t in tokenize_for_bm25(sq) if len(t) >= 2 and t not in _STOPWORDS]
                if tokens:
                    raw_bm25 = np.asarray(store.bm25.get_scores(tokens), dtype=np.float32)
                    max_b = float(np.max(raw_bm25)) if raw_bm25.size else 0.0
                    if max_b > 0.0:
                        bm25_scores = np.maximum(bm25_scores, raw_bm25 / max_b)
                    q_set = set(tokens)
                    for idx, c_tokens in enumerate(chunk_token_sets):
                        cov = len(q_set & c_tokens) / max(1, len(q_set))
                        if cov > best_coverage[idx]:
                            best_coverage[idx] = float(cov)

        # Reciprocal Rank Fusion (k=60) + gentle same-language tie-break
        rrf_k = 60.0
        dense_order = np.argsort(-dense_scores)
        bm25_order = np.argsort(-bm25_scores)
        dense_rank = {int(idx): rank for rank, idx in enumerate(dense_order, start=1)}
        bm25_rank = {int(idx): rank for rank, idx in enumerate(bm25_order, start=1)}

        scored: list[tuple[float, float, float, IndexedChunk]] = []
        norm_lang = language.lower()[:2]
        is_semantic_model = store.embedding_model != "local-bilingual-h768"
        for idx, chunk in enumerate(store.chunks):
            d_sim = float(dense_scores[idx])
            b_norm = float(bm25_scores[idx])
            coverage = float(best_coverage[idx])
            rrf = (1.0 / (rrf_k + dense_rank[idx])) + (1.0 / (rrf_k + bm25_rank[idx]))
            # Relevance gate avoids single-word BM25 false positives (e.g. "hours", "ticket")
            if is_semantic_model and same_space:
                has_signal = (d_sim >= 0.56) or (
                    coverage >= 0.25 and b_norm >= 0.45 and d_sim >= 0.25
                )
            else:
                has_signal = (coverage >= 0.26 and b_norm >= 0.40 and d_sim >= 0.14) or (
                    d_sim >= 0.52 and coverage >= 0.15
                )
            if not has_signal:
                continue

            lang_bonus = 0.06 if chunk.language.lower().startswith(norm_lang) else 0.0
            blended_conf = min(
                0.98,
                round(
                    0.48 * d_sim
                    + 0.30 * b_norm
                    + 0.16 * coverage
                    + 0.08 * (rrf * 20.0)
                    + lang_bonus,
                    4,
                ),
            )
            if blended_conf >= 0.30 or (is_semantic_model and same_space and d_sim >= 0.56):
                scored.append((blended_conf, d_sim, b_norm, chunk))

        scored.sort(key=lambda item: item[0], reverse=True)
        if not scored:
            return self._refusal(
                language=language,
                reason="No verified Panchayat/scheme document matched your query confidently.",
            )

        selected_chunks = [item[3] for item in scored[:top_k]]
        top_confidence = round(min(0.98, scored[0][0]), 3)

        synthesized = await self._llm_adapter.summarize(
            query=query,
            language=language,
            passages=selected_chunks,
        )
        if not synthesized.answer:
            return self._refusal(
                language=language,
                reason="Retrieved passages did not contain sufficient verified detail.",
            )

        cited_chunks = synthesized.cited_chunks or selected_chunks[:2]
        citations = [
            CitationItem(
                doc_id=chunk.doc_id,
                title=chunk.title,
                url=chunk.url,
                published_at=chunk.published_at,
                verified_at=chunk.verified_at,
                passage_ref=chunk.passage_ref,
            )
            for chunk in cited_chunks
        ]
        response = RagQueryResponse(
            answer=synthesized.answer,
            language=language,
            citations=citations,
            confidence=top_confidence,
            escalation=EscalationInfo(needed=False),
        )
        if self._settings.rag_cache_ttl_seconds > 0:
            self._query_cache[cache_key] = (now, response)
            if len(self._query_cache) > self._MAX_QUERY_CACHE:
                self._query_cache.popitem(last=False)
        return response

    @staticmethod
    def _refusal(*, language: str, reason: str) -> RagQueryResponse:
        return RagQueryResponse(
            answer=None,
            language=language,
            citations=[],
            confidence=0.0,
            escalation=EscalationInfo(
                needed=True,
                reason=reason,
                contact=DEFAULT_ESCALATION_CONTACT,
            ),
        )
