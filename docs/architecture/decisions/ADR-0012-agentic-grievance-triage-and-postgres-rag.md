# ADR-0012: Agentic Grievance Triage, SLA Auto-Forwarding, Free-Tier Gemini SDK & Postgres-Synced RAG
- **Status:** Accepted (human approved in plan review on 2026-12-14)
- **Date:** 2026-12-14
- **Deciders:** `@anujp125`

## Context
Baseline Phase 5/6 AI components left critical production gaps:
1. `BilingualNlpClassifier` trained in-memory on 46 static examples, emitted only a single category (no urgency, SLA, Hinglish, or safety triage), and was skipped whenever Android submitted explicit non-`auto` categories.
2. `Grievance` lacked `assignee_id`, `sla_due_at`, `urgency_score`, `cluster_id`, and `triage_metadata_json` — causing `priority="normal"` everywhere and `assign_with_audit` to validate `assignee_id` without saving it on `grievance`. Pending voice grievances (`transcript_status="PENDING"`) had no async transcription worker.
3. `SchemeDocument` verification in Web Admin wrote only metadata rows in PostgreSQL while `ai-service` indexed static JSON files from `data/rag-corpus/`, causing split-brain between Admin moderation and RAG retrieval; there was no PDF ingestion, cross-lingual hybrid retrieval, or post-generation citation check.
4. `llm_adapter.py` and `embeddings/provider.py` used raw `httpx` REST payloads targeting `gemini-2.0-flash` with deprecated `"temperature": 0.0`, while `GrievanceEmbedding` mixed `local-bilingual-h768` and `gemini-embedding-001` vectors without model tracking.

## Options considered
1. Keep raw REST + suggest-only routing + static JSON corpus.
2. Upgrade to official **`google-genai`** SDK with **strictly free-tier** Gemini models (`gemini-3.5-flash-lite` / `gemini-3.8-flash` + `gemini-embedding-001`), add **`pymupdf`** + **`rank-bm25`** for Postgres-synced PDF/doc RAG, and implement Option A auto-forwarding with full official/admin edit override and closed-loop feedback capture.

## Decision
- **Dependencies (`ai-service`):** Add `google-genai`, `pymupdf`, and `rank-bm25`.
- **Gemini SDK & Free-Tier Models:** Standardize `ai-service` on official `google-genai` (`client.aio.models.generate_content` with `GenerateContentConfig(response_mime_type="application/json", response_json_schema=..., system_instruction=...)`, omitting deprecated `temperature`/`top_p`/`top_k` sampling params) using strictly free-tier models (`gemini-3.5-flash-lite` default for structured triage & grounded RAG synthesis; `gemini-embedding-001` at `768` dimensions with manual L2 normalization to preserve `pgvector(768)` compatibility). Local TF-IDF/hashed/extractive fallbacks remain intact when keys/network are unavailable.
- **Database Schema (`0003_ai_triage_and_rag_chunks`):**
  - Add `assignee_id`, `sla_due_at`, `urgency_score`, `cluster_id`, and `triage_metadata_json` to `grievance`.
  - Add `embedding_model` to `grievance_embedding` so vector cosine similarity only compares matched vector spaces.
  - Add `scheme_document_chunk` (Postgres single source of truth for verified chunks synced into `ai-service` FAISS+BM25) and `ai_feedback_event` (anonymized official override telemetry).
- **Auto-Forwarding Policy (Option A with Admin Override):** When AI triage confidence is `>= 0.80` and safety checks pass, backend automatically routes (`SUBMITTED -> ASSIGNED`) to the mapped department, selects the least-loaded `FIELD_WORKER` in that tenant/department, computes `priority` + `sla_due_at`, and creates an `InspectionTask` for urgent/clustered issues. Admins/officials retain full control in Web Admin to edit `status`, `department_id`, `assignee_id`, and `priority`, logging an `AuditLog` + `ai_feedback_event`.
- **RAG Corpus Scope:** Keep **Water & Sanitation** (`data/rag-corpus/water_sanitation_corpus.json`) as the default seeded pilot knowledge base, while empowering Admin/Verifier roles to create Panchayat departments and upload/approve verified PDFs/circulars across any civic sector through Web Admin, automatically updating `scheme_document_chunk` and triggering `ai-service /v1/rag/ingest`.

## Consequences
- **Positive:** End-to-end production triage, SLA-first official queue, automated voice-to-triage flow, zero split-brain between Web Admin Corpus Verification and live RAG, and strictly zero licensing cost via free-tier Gemini + open-source fallbacks.
- **Negative / Risks:** Free-tier Gemini RPM/RPD limits require TTL caching, local ML pre-classification so high-confidence clear cases do not burn LLM quota, and deterministic fallbacks when rate-limited; `pymupdf` adds native wheel size to the backend/AI container (zero Android APK impact).
- **Privacy & Low-RAM Impact:** Mandatory bilingual PII scrubbing (`aadhaar`, phone, PAN, voter/ration IDs, tagged names/addresses) runs before any external Google Gemini API call (LLM, embeddings, speech, or translation). Android stays lightweight (<30 MB APK budget) while backend/AI handle heavy triage and transcription.
- **Unified Google Speech Stack:** Speech synthesis (`gemini-3.8-flash-lite-tts`), audio transcription (`gemini-3.5-flash-lite`), and bilingual translation use the same free-tier `google-genai` client (`LLM_API_KEY` / `GEMINI_API_KEY`) with local WAV/offline fallbacks.
