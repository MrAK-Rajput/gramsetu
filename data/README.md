# data
- `rag-corpus/` — curated, **verified** official documents for RAG (PDFs/text) with a `manifest.json` per source (title, publisher, url, published_at, verified_at, verified_by, language, sector). Do not add unverified material. Large binaries: keep out of git if big; document the source instead.
- `golden-sets/` — evaluation JSONL files (see `docs/testing/AI_EVALUATION.md`).
- `seed/` — **synthetic** seed data for development/demo. Never real citizen data.
