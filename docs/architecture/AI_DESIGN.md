# AI Design

## Scope of AI (strict)
1. Speech: ASR/TTS and translation (BHASHINI and/or quantised on-device Indic models).
2. Grievance categorisation and duplicate detection.
3. Retrieval-augmented Q&A over **curated, verified** documents with citations.
Not allowed: medical diagnosis, chemical/pesticide prescriptions, statutory approvals/eligibility decisions as final, any answer without a source.

## RAG pipeline (pilot sector: Water & Sanitation; MVP languages: Hindi + English)
1. Ingest official PDFs/pages from `data/rag-corpus/` with metadata (publisher, publication date, verified_at, verified_by, language, sector).
2. Chunk, embed (Gemini API embeddings with local TF-IDF/`MiniLM` fallback), and store in `FAISS` inside `ai-service` (with verified metadata in PostgreSQL).
3. Query: ASR (BHASHINI adapter or interim open-source fallback) → (translate if needed) → retrieve top-k from `FAISS` → threshold check → grounded summarisation via Gemini API (free tier) constrained strictly to retrieved passages → translate back → TTS.
4. Output: answer + citations + verification timestamps + confidence. If retrieval confidence is below threshold or no source: refuse and show escalation (human official/helpline).
5. PII scrubbing (regex + NER for Indian phone numbers, Aadhaar-like digits, names/addresses) before any external API call (BHASHINI / Gemini).

## Grievance classifier & duplicate detection
Phase 5 starts with deterministic keyword/rule classification and PostGIS radius + time-window candidate filtering so core grievances never depend on AI availability. Phase 6 wires the NLP text classifier and `pgvector` cosine-similarity embeddings (`grievance_embedding`) for duplicate detection against nearby open grievances (falling back to text-only cosine similarity when optional GPS is omitted).

## Hardware tiering
See `OVERVIEW.md`. Voice input is push-to-talk with voice activity detection; critical inputs use constrained vocabularies; mandatory audio/text read-back before submission.

## Evaluation
Targets: ≥90% intent/category accuracy on complaint test set; ≥95% factual faithfulness (zero unsupported claims) on golden Q&A. Methods and results in `docs/testing/AI_EVALUATION.md`.

## Resolved baseline decisions
Pilot sector (`Water & Sanitation`), languages (`Hindi + English`), speech adapter (`BHASHINI + interim open-source fallback`), LLM (`Gemini API free tier`), vector stores (`pgvector` for grievances + `FAISS` for RAG), embeddings (`Gemini embeddings + TF-IDF/MiniLM fallback`) — recorded in `docs/agent/DECISIONS_PENDING.md` and `ADR-0007`–`ADR-0010`. Classifier model architecture and exact confidence/similarity thresholds will be calibrated during Phase 6 (`T-062`, `T-064`).
