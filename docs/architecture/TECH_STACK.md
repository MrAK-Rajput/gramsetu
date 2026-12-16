# Approved Tech Stack

Adding anything not listed here requires an ADR and human approval (see `docs/dev/DEPENDENCY_POLICY.md`). Exact versions are pinned when each module is scaffolded and recorded in `docs/audit/DEPENDENCY_AUDIT.md`.

## Android client
Kotlin; Jetpack Compose (large tap targets, high contrast, icon + audio cues); MVVM + Clean Architecture; repository pattern over local DB; Room (SQLite, encrypted via SQLCipher); DataStore; WorkManager (exponential backoff); Retrofit + OkHttp + `kotlinx-serialization`; MapLibre / OpenStreetMap (online OSM tiles with local cache); on-device speech via sherpa-onnx / AI4Bharat quantised models (on ≥3 GB RAM); Android TTS fallback; local font subsetting (Hindi + English MVP). Dependency injection: Hilt.

## Backend
Python (FastAPI), async SQLAlchemy, Pydantic, Alembic, PostgreSQL + PostGIS, S3-compatible object storage (MinIO in dev), OAuth2/JWT, RBAC, audit logging. Package/venv management: `uv`. Lint/type: ruff, mypy. Tests: pytest.

## AI service
Separate Python service (FastAPI); `google-genai` SDK strictly using free-tier models (`gemini-3.5-flash-lite` for triage/RAG/ASR/translation, `gemini-3.8-flash-lite-tts` for TTS, `gemini-embedding-001` 768d for embeddings) with local TF-IDF/hashed/WAV fallbacks; vector & lexical stores: `pgvector` (grievances, model-tagged) + `FAISS` & `rank-bm25` (RAG hybrid RRF); `pymupdf` PDF ingestion; bounded multi-stage grievance triage agent (safety pre-screen + expanded bilingual classifier + structured Gemini triage) + SLA/workload routing; cosine-similarity duplicate clustering.

## Web admin
React / Next.js (TypeScript strict), role-based UI, charts for village analytics. Package manager: pnpm.

## Infra / tooling
Docker + docker compose; TLS; GitHub Actions CI; Conventional Commits; Keep a Changelog; semantic versioning.

Optional no-card cloud demo hosting: Render Free web services with Supabase Free PostgreSQL/PostGIS/pgvector and private S3-compatible storage, as documented for T-091. This is a synthetic-data demo configuration, not an approved production hosting tier; local Docker Compose remains the self-hosted development/demo stack.

## Constraints
Base APK <30 MB; cold start <3 s; avoid continuous background GPS/mic; load ML/language packs on demand; zero licensing cost (open-source and free/research-tier endpoints).

## Supported toolchain versions
The supported CI, local-development, Android, Python, Node.js, and container-image baselines are maintained in [`docs/dev/TOOLCHAIN_MATRIX.md`](../dev/TOOLCHAIN_MATRIX.md). Runtime and build-tool version changes must keep that matrix, the lockfiles, CI, and the relevant Dockerfiles aligned.
