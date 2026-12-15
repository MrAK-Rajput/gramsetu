# ADR-0010: AI Service Architecture, RAG Stores, Embeddings, Speech Adapters, and Phase Ordering
- **Status:** Proposed
- **Date:** 2026-12-09
- **Deciders:** `@anujp125` (options selected in T-002; awaiting PR `Accepted` sign-off)

## Context
`AI_DESIGN.md`, `TECH_STACK.md`, and `TASKS.md` left open: (1) cloud speech API provider (`D-005`), (2) grounded LLM provider (`D-006`), (3) vector store and embedding model (`D-007`), (4) notice audio TTS handling (`D-013`), and (5) a task dependency mismatch where Phase 5 (`T-052`, `T-053`) referenced ML/embeddings before Phase 6 (`T-060`) and `T-065` sat after `T-063` (`D-012`).

## Options considered
1. **RAG & Vector Store:** `pgvector` for all vectors vs. `FAISS` only vs. hybrid (`pgvector` for grievances + `FAISS` for RAG).
2. **LLM & Embeddings:** Extractive-only vs. Gemini API (free tier) + Gemini embeddings (with local fallback) vs. local self-hosted LLM.
3. **Speech:** External vendor speech gateway vs. unified Google Gemini free-tier speech/audio/translation (`SpeechProvider` adapter) with local WAV/transcript fallback.

## Decision
- **Speech (`D-005`):** Implement a **SpeechProvider adapter** supporting **Google Gemini APIs** (`gemini-3.8-flash-lite-tts` TTS, `gemini-3.5-flash-lite` audio ASR & translation on the free tier) as primary cloud speech provider and a **local offline fallback** (16-kHz WAV + offline transcript/passthrough) so core workflows never block on connectivity.
- **LLM (`D-006`):** Use **Gemini API (free tier)** behind an `LLMProvider` adapter, strictly constrained to retrieved verified passages and preceded by mandatory PII scrubbing (`regex` + NER for phone/Aadhaar-like numbers/names/addresses). Refuse and escalate when confidence is below threshold (`ADR-0003`).
- **Vector Stores & Embeddings (`D-007`):**
  - Use **`pgvector`** in PostgreSQL+PostGIS for `grievance_embedding` (combining spatial radius + time window + cosine similarity in SQL).
  - Use **`FAISS`** inside `ai-service` for the curated RAG document index (preserving `ADR-0002` isolation for RAG).
  - Use **Gemini API embeddings** as primary embedding model, with a **local TF-IDF / `MiniLM` fallback** when offline or rate-limited.
- **Notice Audio & 2 GB Voice Fallback (`D-013`):** Notices support optional official audio uploads, **server-side TTS generation via the speech adapter** on publish (stored as `audio_asset_id`), and client TTS fallback. On `<3 GB` (2 GB) phones offline, recorded voice grievances upload via outbox and are transcribed asynchronously on the server (`transcript_status = PENDING`).
- **Phase 5/6 Task Ordering (`D-012`):** Phase 5 implements deterministic rule-based classification (`T-052`) and PostGIS radius + time-window candidate filtering (`T-053`) so core grievances work with zero AI dependency; Phase 6 (`T-060`) scaffolds `ai-service` and wires ML classification + `pgvector` embeddings, and builds `T-065` (hardware tiering) before/with `T-063` (push-to-talk UI).

## Consequences
- **Positive:** Unifies LLM, embeddings, ASR, TTS, and translation under one free-tier Google AI Studio API key, keeps core grievance submission resilient when AI/internet is offline, leverages PostGIS + `pgvector` cleanly for spatial duplicate detection, and keeps RAG index fast in-memory via `FAISS`.
- **Negative / Risks:** Using external Gemini cloud APIs introduces free-tier RPM/RPD limits and requires rigorous PII scrubber unit tests (`T-061`, `T-064`) before any text leaves the server; maintaining both `pgvector` and `FAISS` requires clear index rebuild scripts for `FAISS` on container startup.
- **Low-RAM / Offline / Privacy impact:** 2 GB Android devices avoid heavy local speech/embedding models (`T-065`), while PII scrubbing protects citizen privacy before external LLM/embedding calls.
