"""Embedding provider generating 768-dim L2-normalized vectors for pgvector and FAISS."""

import hashlib
import logging
import re

import httpx
import numpy as np

from app.core.config import AiSettings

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
    """Calls Gemini embedding API when LLM_API_KEY is configured, else local 768-d fallback."""

    def __init__(self, settings: AiSettings) -> None:
        self._settings = settings

    async def embed_texts(self, texts: list[str]) -> tuple[list[list[float]], str]:
        """Return `(vectors, model_name)` of 768-dim normalized vectors."""
        dims = self._settings.embedding_dimensions
        api_key = self._settings.llm_api_key.strip()
        if api_key:
            try:
                vectors = await self._embed_via_gemini(texts, api_key=api_key, dims=dims)
                return vectors, self._settings.embedding_model
            except (httpx.HTTPError, ValueError, KeyError) as exc:
                logger.warning("Gemini embeddings unavailable; falling back locally: %s", exc)

        return [_local_hashed_embedding(text, dims=dims) for text in texts], "local-bilingual-h768"

    async def _embed_via_gemini(
        self,
        texts: list[str],
        *,
        api_key: str,
        dims: int,
    ) -> list[list[float]]:
        url = (
            "https://generativelanguage.googleapis.com/v1beta/models/"
            f"{self._settings.embedding_model}:batchEmbedContents"
        )
        requests_body = [
            {
                "model": f"models/{self._settings.embedding_model}",
                "content": {"parts": [{"text": text[:4000]}]},
                "outputDimensionality": dims,
            }
            for text in texts
        ]
        async with httpx.AsyncClient(timeout=10.0) as client:
            resp = await client.post(
                url,
                params={"key": api_key},
                json={"requests": requests_body},
            )
            resp.raise_for_status()
            data = resp.json()
        raw_embeddings = data["embeddings"]
        normalized: list[list[float]] = []
        for item in raw_embeddings:
            arr = np.asarray(item["values"], dtype=np.float32)
            norm = float(np.linalg.norm(arr))
            if norm > 0.0:
                arr = arr / norm
            normalized.append([round(float(v), 6) for v in arr.tolist()])
        return normalized
