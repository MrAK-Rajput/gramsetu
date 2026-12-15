"""Embedding provider using google-genai (768d L2-normalized) + PII scrub & local fallback."""

import asyncio
import hashlib
import logging
import re
import time
from collections import OrderedDict

import numpy as np
from google import genai
from google.genai import types

from app.core.config import AiSettings
from app.pii.scrubber import scrub_pii

logger = logging.getLogger(__name__)


def _local_hashed_embedding(text: str, dims: int = 768) -> list[float]:
    """Deterministically project Unicode tokens & 3-char subwords to an L2-normalized vector."""
    vec = np.zeros(dims, dtype=np.float32)
    cleaned = re.sub(r"\s+", " ", text.lower()).strip()
    tokens = re.findall(r"[a-z0-9\u0900-\u097F]+", cleaned)
    for tok in tokens:
        digest = hashlib.blake2b(f"w:{tok}".encode(), digest_size=8).digest()
        idx = int.from_bytes(digest[:4], "little") % dims
        sign = 1.0 if (digest[4] & 1) == 0 else -1.0
        vec[idx] += sign * 2.0
        padded = f"^{tok}$"
        for i in range(max(1, len(padded) - 2)):
            gram = padded[i : i + 3]
            g_digest = hashlib.blake2b(f"c:{gram}".encode(), digest_size=8).digest()
            g_idx = int.from_bytes(g_digest[:4], "little") % dims
            g_sign = 1.0 if (g_digest[4] & 1) == 0 else -1.0
            vec[g_idx] += g_sign * 0.5
    norm = float(np.linalg.norm(vec))
    if norm > 0.0:
        vec = vec / norm
    else:
        vec[0] = 1.0
    return [round(float(x), 6) for x in vec.tolist()]


class EmbeddingProvider:
    """Calls Gemini embedding API (free tier) with PII scrubbing + local 768-d fallback."""

    _MAX_CACHE_ITEMS = 512
    _CACHE_TTL_SECONDS = 900.0
    _BATCH_SIZE = 50

    def __init__(self, settings: AiSettings) -> None:
        self._settings = settings
        self._cache: OrderedDict[str, tuple[float, list[float], str]] = OrderedDict()

    async def embed_texts(
        self,
        texts: list[str],
        *,
        task_type: str = "SEMANTIC_SIMILARITY",
    ) -> tuple[list[list[float]], str]:
        """Return `(vectors, model_name)` of 768-dim normalized vectors after PII scrubbing."""
        if not texts:
            return [], "local-bilingual-h768"

        dims = self._settings.embedding_dimensions
        api_key = self._settings.effective_llm_api_key
        scrubbed_texts = [scrub_pii(text).scrubbed_text[:4000] for text in texts]

        if api_key:
            now = time.monotonic()
            results: list[list[float] | None] = [None] * len(scrubbed_texts)
            missing_indices: list[int] = []
            for idx, clean in enumerate(scrubbed_texts):
                key = self._cache_key(self._settings.embedding_model, task_type, clean)
                cached = self._cache.get(key)
                if cached and (now - cached[0]) < self._CACHE_TTL_SECONDS:
                    self._cache.move_to_end(key)
                    results[idx] = cached[1]
                else:
                    missing_indices.append(idx)

            if not missing_indices:
                return [vec for vec in results if vec is not None], self._settings.embedding_model

            try:
                missing_inputs = [scrubbed_texts[i] for i in missing_indices]
                fetched = await self._embed_via_gemini(
                    missing_inputs,
                    api_key=api_key,
                    dims=dims,
                    task_type=task_type,
                )
                for idx, vec in zip(missing_indices, fetched, strict=True):
                    results[idx] = vec
                    key = self._cache_key(
                        self._settings.embedding_model, task_type, scrubbed_texts[idx]
                    )
                    self._cache[key] = (now, vec, self._settings.embedding_model)
                    if len(self._cache) > self._MAX_CACHE_ITEMS:
                        self._cache.popitem(last=False)
                return [vec for vec in results if vec is not None], self._settings.embedding_model
            except Exception as exc:  # noqa: BLE001 — fallback keeps offline workflows intact
                logger.warning("Gemini embeddings unavailable; falling back locally: %s", exc)

        return (
            [_local_hashed_embedding(text, dims=dims) for text in scrubbed_texts],
            "local-bilingual-h768",
        )

    async def _embed_via_gemini(
        self,
        texts: list[str],
        *,
        api_key: str,
        dims: int,
        task_type: str,
    ) -> list[list[float]]:
        client = genai.Client(api_key=api_key)
        all_vectors: list[list[float]] = []
        for start in range(0, len(texts), self._BATCH_SIZE):
            batch = texts[start : start + self._BATCH_SIZE]
            resp = await self._embed_batch_with_retry(
                client=client,
                batch=batch,
                dims=dims,
                task_type=task_type,
            )
            embeddings = resp.embeddings or []
            if len(embeddings) != len(batch):
                raise ValueError(
                    f"Expected {len(batch)} embeddings from Gemini, received {len(embeddings)}"
                )
            for item in embeddings:
                values = item.values or []
                arr = np.asarray(values, dtype=np.float32)
                norm = float(np.linalg.norm(arr))
                if norm > 0.0:
                    arr = arr / norm
                all_vectors.append([round(float(v), 6) for v in arr.tolist()])
        return all_vectors

    async def _embed_batch_with_retry(
        self,
        *,
        client: genai.Client,
        batch: list[str],
        dims: int,
        task_type: str,
    ) -> types.EmbedContentResponse:
        config = types.EmbedContentConfig(
            output_dimensionality=dims,
            task_type=task_type
            if self._settings.embedding_model == "gemini-embedding-001"
            else None,
        )
        last_exc: Exception | None = None
        for attempt in range(self._settings.gemini_max_retries + 1):
            try:
                return await client.aio.models.embed_content(
                    model=self._settings.embedding_model,
                    contents=batch,
                    config=config,
                )
            except Exception as exc:  # noqa: BLE001
                last_exc = exc
                if attempt < self._settings.gemini_max_retries:
                    await asyncio.sleep(0.4 * (2**attempt))
        assert last_exc is not None
        raise last_exc

    @staticmethod
    def _cache_key(model: str, task_type: str, text: str) -> str:
        digest = hashlib.sha256(text.encode("utf-8")).hexdigest()
        return f"{model}:{task_type}:{digest}"
