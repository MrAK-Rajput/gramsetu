"""Verified corpus ingest and FAISS IndexFlatIP builder."""

import json
from dataclasses import asdict, dataclass
from pathlib import Path
from typing import Any

import faiss
import numpy as np

from app.core.config import AiSettings
from app.embeddings.provider import EmbeddingProvider


@dataclass(frozen=True)
class IndexedChunk:
    """Verified corpus passage indexed into FAISS."""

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
class LoadedFaissStore:
    """In-memory FAISS IndexFlatIP index paired with verified passage metadata."""

    index: Any
    chunks: list[IndexedChunk]
    embedding_model: str
    indexed_documents: int
    skipped_unverified_documents: int
    index_path: str


async def build_faiss_store(
    *,
    settings: AiSettings,
    embedding_provider: EmbeddingProvider,
    corpus_dir: str | None = None,
    persist: bool = True,
) -> LoadedFaissStore:
    """Ingest verified corpus documents only, embed chunks, and build FAISS IndexFlatIP."""
    resolved_corpus = Path(corpus_dir or settings.rag_corpus_path)
    chunks: list[IndexedChunk] = []
    verified_doc_count = 0
    skipped_count = 0

    if resolved_corpus.exists():
        for json_file in sorted(resolved_corpus.glob("*.json")):
            raw_docs = json.loads(json_file.read_text(encoding="utf-8"))
            if not isinstance(raw_docs, list):
                continue
            for doc in raw_docs:
                if not isinstance(doc, dict):
                    continue
                status = str(doc.get("status", "")).strip().lower()
                verified_at = doc.get("verified_at")
                if status != "verified" or not verified_at:
                    skipped_count += 1
                    continue
                verified_doc_count += 1
                passages = doc.get("passages", [])
                if not isinstance(passages, list):
                    continue
                for idx, passage in enumerate(passages, start=1):
                    if not isinstance(passage, dict):
                        continue
                    text = str(passage.get("text", "")).strip()
                    if not text:
                        continue
                    chunks.append(
                        IndexedChunk(
                            doc_id=str(doc["doc_id"]),
                            title=str(doc["title"]),
                            url=str(doc["url"]),
                            published_at=(
                                str(doc["published_at"]) if doc.get("published_at") else None
                            ),
                            verified_at=str(verified_at),
                            verified_by=str(doc.get("verified_by", "verifier")),
                            language=str(doc.get("language", "en")),
                            sector=str(doc.get("sector", "Water & Sanitation")),
                            passage_ref=str(passage.get("passage_ref") or f"chunk-{idx}"),
                            text=text,
                        )
                    )

    dims = settings.embedding_dimensions
    index = faiss.IndexFlatIP(dims)
    model_name = "local-bilingual-h768"

    if chunks:
        texts = [f"{c.title}. {c.text}" for c in chunks]
        vectors, model_name = await embedding_provider.embed_texts(texts)
        matrix = np.asarray(vectors, dtype=np.float32)
        faiss.normalize_L2(matrix)
        index.add(matrix)

    index_dir = Path(settings.faiss_index_path)
    if persist:
        index_dir.mkdir(parents=True, exist_ok=True)
        faiss.write_index(index, str(index_dir / "corpus.faiss"))
        meta_path = index_dir / "chunks.json"
        meta_path.write_text(
            json.dumps([asdict(c) for c in chunks], ensure_ascii=False, indent=2),
            encoding="utf-8",
        )

    return LoadedFaissStore(
        index=index,
        chunks=chunks,
        embedding_model=model_name,
        indexed_documents=verified_doc_count,
        skipped_unverified_documents=skipped_count,
        index_path=str(index_dir),
    )
