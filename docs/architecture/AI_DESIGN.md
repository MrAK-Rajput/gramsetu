# AI Design

## Scope of AI (strict)
1. Speech: Google Gemini free-tier ASR (`gemini-3.5-flash-lite` audio understanding), TTS (`gemini-3.8-flash-lite-tts`), and translation (`gemini-3.5-flash-lite`), plus quantised on-device Indic speech / local WAV fallback.
2. Grievance categorisation and duplicate detection.
3. Retrieval-augmented Q&A over **curated, verified** documents with citations.
Not allowed: medical diagnosis, chemical/pesticide prescriptions, statutory approvals/eligibility decisions as final, any answer without a source.

## RAG pipeline (Water & Sanitation default corpus + expandable admin sectors; Hindi + English)
1. Ingest official PDFs (via `POST /v1/rag/extract-document` / `pymupdf`), URLs, or text circulars into PostgreSQL (`scheme_document` + `scheme_document_chunk`) with publisher, publication date, `verified_at`, `verified_by`, `language`, `sector`, and `content_sha256` checksums. Default bootstrap data remains `data/rag-corpus/water_sanitation_corpus.json`.
2. Sync verified PostgreSQL chunks into `ai-service` (`POST /v1/rag/ingest`), building a hybrid **FAISS (`IndexFlatIP`, 768d) + `rank-bm25`** index using `google-genai` `gemini-embedding-001` (`RETRIEVAL_DOCUMENT`) or deterministic local fallback (`local-bilingual-h768`), reloading persisted `corpus.faiss` cleanly at startup.
3. Query: ASR (Google Gemini audio adapter or local fallback) → prompt-injection & safety guard (`safety.py`) + bilingual PII scrubbing (`pii/scrubber.py`) → optional Gemini dual-language expansion → Reciprocal Rank Fusion (dense + BM25, without exact `token_hits >= 1` barriers) → threshold check → structured JSON grounded synthesis via `google-genai` (`gemini-3.5-flash-lite` free tier, omitting deprecated sampling params) → deterministic post-generation citation & numeric verifier (`grounding_verifier.py`) → translate back → Gemini TTS (`gemini-3.8-flash-lite-tts`).
4. Output: grounded claims + verified citations (`doc_id`, `verified_at`, `passage_ref`) + confidence. If grounding confidence or citation verification fails: refuse and show escalation (human official/helpline).
5. PII scrubbing (Aadhaar, mobile, PAN, voter/ration patterns, bilingual/Hinglish name & address tags) runs before **all** external Google Gemini API calls (LLM, Embeddings, Translation).

## Grievance classifier, triage agent & auto-forwarding
Phase 5 deterministic keyword/rule classification and PostGIS spatial checks remain intact so core submission never blocks on AI availability. After idempotent persistence (and asynchronous voice transcription via `voice_worker.py` for pending `audio_asset_id` complaints), `ai-service POST /v1/ai/triage-grievance` runs a bounded multi-stage agent:
1. Deterministic life-safety/hazard pre-screen (`urgent` override for live wires, water contamination outbreaks, structural collapse).
2. Expanded bilingual + Hinglish classifier (`data/classifier/complaints_train.jsonl`, scikit-learn TF-IDF + calibrated `LogisticRegression`).
3. Conditional free-tier `gemini-3.5-flash-lite` structured JSON triage (`TriageResult` via `google-genai`) when ML confidence `< 0.78` or multi-issue cues appear.
Backend `routing_service.py` pairs triage output with `grievance_embedding` (`embedding_model`-matched `pgvector` cosine >= `0.86` + PostGIS 500m clustering), assigns `department_id`, least-loaded `FIELD_WORKER` `assignee_id`, `priority`, and `sla_due_at` when confidence `>= 0.80` (`SUBMITTED -> ASSIGNED`), creates urgent/clustered `InspectionTask`s, and captures official overrides in `ai_feedback_event`.

## Hardware tiering & offline KB fallback
See `OVERVIEW.md`. Voice input is push-to-talk with voice activity detection plus automatic release on silence, timeout, navigation, or backgrounding; critical inputs use constrained vocabularies; mandatory audio/text read-back before submission. When `/v1/assistant/query` cannot reach the AI service offline, Android `:core:ai` answers verified citizen FAQs directly from a versioned bundled snapshot (`offline_verified_kb.json`) built from `data/rag-corpus/water_sanitation_corpus.json`, displaying exact source title, `passage_ref`, and `verified_at` timestamp (refusing and escalating when no verified match exists).

## Evaluation
Targets: ≥90% intent/category accuracy on complaint test set; ≥95% factual faithfulness (zero unsupported claims) on golden Q&A. Methods and results in `docs/testing/AI_EVALUATION.md`.

## Resolved baseline decisions
Pilot sector (`Water & Sanitation` default), languages (`Hindi + English`), speech & LLM adapter (`Google Gemini free-tier APIs + local fallback`), vector stores (`pgvector` for grievances + `FAISS+BM25` for RAG), embeddings (`gemini-embedding-001` + local hashed fallback) — recorded in `docs/agent/DECISIONS_PENDING.md` and `ADR-0007`–`ADR-0012`. Classifier model architecture and exact confidence/similarity thresholds are calibrated via `data/golden-sets/` (`AI_EVALUATION.md`).
