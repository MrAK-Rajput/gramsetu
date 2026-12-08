# Approved Tech Stack

Adding anything not listed here requires an ADR and human approval (see `docs/dev/DEPENDENCY_POLICY.md`). Exact versions are pinned when each module is scaffolded and recorded in `docs/audit/DEPENDENCY_AUDIT.md`.

## Android client
Kotlin; Jetpack Compose (large tap targets, high contrast, icon + audio cues); MVVM + Clean Architecture; repository pattern over local DB; Room (SQLite, encrypted via SQLCipher); DataStore; WorkManager (exponential backoff); Retrofit + OkHttp + `kotlinx-serialization`; MapLibre / OpenStreetMap (online OSM tiles with local cache); on-device speech via sherpa-onnx / AI4Bharat quantised models (on ≥3 GB RAM); Android TTS fallback; local font subsetting (Hindi + English MVP). Dependency injection: Hilt.

## Backend
Python (FastAPI), async SQLAlchemy, Pydantic, Alembic, PostgreSQL + PostGIS, S3-compatible object storage (MinIO in dev), OAuth2/JWT, RBAC, audit logging. Package/venv management: `uv`. Lint/type: ruff, mypy. Tests: pytest.

## AI service
Separate Python service (FastAPI); BHASHINI APIs behind a speech adapter with interim open-source ASR/TTS fallback (`sherpa-onnx` / Faster-Whisper / Android TTS or Piper); vector stores: `pgvector` (grievances) + `FAISS` (RAG corpus); embeddings: Gemini API embeddings with TF-IDF / `MiniLM` fallback; grounded LLM summarisation via Gemini API (free tier) behind an LLM adapter with PII scrubbing; grievance routing via deterministic rule fallback + NLP classifier; cosine-similarity duplicate detection.

## Web admin
React / Next.js (TypeScript strict), role-based UI, charts for village analytics. Package manager: pnpm.

## Infra / tooling
Docker + docker compose; TLS; GitHub Actions CI; Conventional Commits; Keep a Changelog; semantic versioning.

## Constraints
Base APK <30 MB; cold start <3 s; avoid continuous background GPS/mic; load ML/language packs on demand; zero licensing cost (open-source and free/research-tier endpoints).
