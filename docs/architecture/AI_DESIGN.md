# AI Design

## Scope of AI (strict)
1. Speech: ASR/TTS and translation (BHASHINI and/or quantised on-device Indic models).
2. Grievance categorisation and duplicate detection.
3. Retrieval-augmented Q&A over **curated, verified** documents with citations.
Not allowed: medical diagnosis, chemical/pesticide prescriptions, statutory approvals/eligibility decisions as final, any answer without a source.

## RAG pipeline (proposed)
1. Ingest official PDFs/pages from `data/rag-corpus/` with metadata (publisher, publication date, verified_at, language, sector).
2. Chunk, embed (model chosen by ADR), store in pgvector or FAISS.
3. Query: ASR → (translate if needed) → retrieve top-k → threshold check → grounded summarisation constrained to retrieved passages → translate back → TTS.
4. Output: answer + citations + verification timestamps + confidence. If retrieval confidence is below threshold or no source: refuse and show escalation (human official/helpline).
5. PII scrubbing before any external API call.

## Grievance classifier
Text classifier maps complaint text to department/category; deterministic keyword/rule fallback when the AI service is unavailable or confidence is low. Duplicate detection: embedding cosine similarity against nearby open grievances (PostGIS radius + time window).

## Hardware tiering
See `OVERVIEW.md`. Voice input is push-to-talk with voice activity detection; critical inputs use constrained vocabularies; mandatory audio/text read-back before submission.

## Evaluation
Targets: ≥90% intent/category accuracy on complaint test set; ≥95% factual faithfulness (zero unsupported claims) on golden Q&A. Methods and results in `docs/testing/AI_EVALUATION.md`.

## Open decisions
Embedding model, LLM provider (cost/privacy), pgvector vs FAISS, classifier type, thresholds, pilot sector, MVP language list — see `docs/agent/DECISIONS_PENDING.md`.
