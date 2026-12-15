"""Verified-only FAISS + BM25 RAG corpus ingestion from Postgres payloads or local JSON files."""

import asyncio
import json
import re
import unicodedata
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

import faiss
import numpy as np
from rank_bm25 import BM25Okapi

from app.core.config import AiSettings
from app.embeddings.provider import EmbeddingProvider

_TOKEN_RE = re.compile(r"[a-z0-9\u0900-\u097F]+")


def tokenize_for_bm25(text: str) -> list[str]:
    """Tokenize NFC-normalized bilingual Hindi/English text cleanly for BM25."""
    normalized = unicodedata.normalize("NFC", text).lower()
    return _TOKEN_RE.findall(normalized)


@dataclass(frozen=True)
class IndexedChunk:
    """Single verified chunk stored alongside its FAISS vector & BM25 entry."""

    doc_id: str
    title: str
    url: str
    published_at: str | None
    verified_at: str
    verified_by: str
    language: str
    sector: str
    passage_ref: str
    text: str


@dataclass
class IngestedStore:
    """Loaded FAISS + BM25 hybrid index and verified chunk metadata."""

    index: faiss.Index
    bm25: BM25Okapi | None
    chunks: list[IndexedChunk]
    indexed_documents: int
    skipped_unverified_documents: int
    embedding_model: str
    index_path: str


def _build_bm25(chunks: list[IndexedChunk]) -> BM25Okapi | None:
    if not chunks:
        return None
    tokenized = [tokenize_for_bm25(f"{c.title} {c.sector} {c.text}") for c in chunks]
    return BM25Okapi(tokenized)


def load_verified_chunks_from_dir(corpus_dir: Path) -> tuple[list[IndexedChunk], int, int]:
    """Load verified passages from `*.json` corpus files, rejecting unverified entries."""
    chunks: list[IndexedChunk] = []
    indexed_docs = 0
    skipped_docs = 0
    if not corpus_dir.exists():
        return chunks, indexed_docs, skipped_docs

    for json_path in sorted(corpus_dir.glob("*.json")):
        payload = json.loads(json_path.read_text(encoding="utf-8"))
        documents = payload if isinstance(payload, list) else payload.get("documents", [])
        for doc in documents:
            status = str(doc.get("status", "")).lower()
            verified_at = doc.get("verified_at")
            if status != "verified" or not verified_at:
                skipped_docs += 1
                continue
            indexed_docs += 1
            passages = doc.get("passages", [])
            for passage in passages:
                text = unicodedata.normalize("NFC", str(passage.get("text", ""))).strip()
                if not text:
                    continue
                chunks.append(
                    IndexedChunk(
                        doc_id=str(doc["doc_id"]),
                        title=str(doc["title"]),
                        url=str(doc["url"]),
                        published_at=doc.get("published_at"),
                        verified_at=str(verified_at),
                        verified_by=str(doc.get("verified_by", "verifier")),
                        language=str(doc.get("language", "en")),
                        sector=str(doc.get("sector", "Water & Sanitation")),
                        passage_ref=str(passage["passage_ref"]),
                        text=text,
                    )
                )
    return chunks, indexed_docs, skipped_docs


def try_load_persisted_store(settings: AiSettings) -> IngestedStore | None:
    """Reload persisted `corpus.faiss` + `chunks.json` if present and dimensionally valid."""
    out_dir = Path(settings.faiss_index_path)
    faiss_file = out_dir / "corpus.faiss"
    chunks_file = out_dir / "chunks.json"
    if not (faiss_file.exists() and chunks_file.exists()):
        return None
    try:
        raw_meta: dict[str, Any] = json.loads(chunks_file.read_text(encoding="utf-8"))
        raw_chunks = raw_meta.get("chunks", [])
        chunks = [IndexedChunk(**item) for item in raw_chunks]
        index = faiss.read_index(str(faiss_file))
        if index.d != settings.embedding_dimensions or index.ntotal != len(chunks):
            return None
        return IngestedStore(
            index=index,
            bm25=_build_bm25(chunks),
            chunks=chunks,
            indexed_documents=int(
                raw_meta.get("indexed_documents", len({c.doc_id for c in chunks}))
            ),
            skipped_unverified_documents=int(raw_meta.get("skipped_unverified_documents", 0)),
            embedding_model=str(raw_meta.get("embedding_model", "local-bilingual-h768")),
            index_path=str(faiss_file),
        )
    except Exception:  # noqa: BLE001 — rebuild cleanly if persisted artifacts are corrupted/stale
        return None


async def build_and_persist_faiss_index(
    *,
    settings: AiSettings,
    embedding_provider: EmbeddingProvider,
    corpus_dir: str | None = None,
    verified_chunks: list[IndexedChunk] | None = None,
    skipped_unverified_documents: int = 0,
    persist: bool = True,
) -> IngestedStore:
    """Embed verified passages (from DB payload or corpus JSON), build FAISS+BM25, and persist."""
    if verified_chunks is not None:
        chunks = [chunk for chunk in verified_chunks if chunk.verified_at and chunk.text.strip()]
        indexed_docs = len({c.doc_id for c in chunks})
        skipped_docs = skipped_unverified_documents
    else:
        resolved_corpus = Path(corpus_dir or settings.rag_corpus_path)
        chunks, indexed_docs, skipped_docs = load_verified_chunks_from_dir(resolved_corpus)

    dims = settings.embedding_dimensions
    index = faiss.IndexFlatIP(dims)
    embedding_model = "none"

    if chunks:
        texts_to_embed = [f"{c.title} | {c.sector} | {c.text}" for c in chunks]
        vectors, embedding_model = await embedding_provider.embed_texts(
            texts_to_embed,
            task_type="RETRIEVAL_DOCUMENT",
        )
        matrix = np.asarray(vectors, dtype=np.float32)
        if matrix.ndim == 2 and matrix.shape[0] > 0:
            index.add(matrix)

    out_dir = Path(settings.faiss_index_path)
    faiss_file = out_dir / "corpus.faiss"
    chunks_file = out_dir / "chunks.json"
    if persist:
        out_dir.mkdir(parents=True, exist_ok=True)
        faiss.write_index(index, str(faiss_file))
        chunks_file.write_text(
            json.dumps(
                {
                    "indexed_documents": indexed_docs,
                    "skipped_unverified_documents": skipped_docs,
                    "embedding_model": embedding_model,
                    "chunks": [asdict(chunk) for chunk in chunks],
                },
                ensure_ascii=False,
                indent=2,
            ),
            encoding="utf-8",
        )

    return IngestedStore(
        index=index,
        bm25=_build_bm25(chunks),
        chunks=chunks,
        indexed_documents=indexed_docs,
        skipped_unverified_documents=skipped_docs,
        embedding_model=embedding_model,
        index_path=str(faiss_file),
    )


async def _cli_main() -> None:
    from app.core.config import get_ai_settings

    settings = get_ai_settings()
    provider = EmbeddingProvider(settings)
    store = await build_and_persist_faiss_index(settings=settings, embedding_provider=provider)
    print(
        json.dumps(
            {
                "indexed_documents": store.indexed_documents,
                "indexed_chunks": len(store.chunks),
                "skipped_unverified_documents": store.skipped_unverified_documents,
                "embedding_model": store.embedding_model,
                "index_path": store.index_path,
            }
        )
    )


if __name__ == "__main__":
    asyncio.run(_cli_main())
