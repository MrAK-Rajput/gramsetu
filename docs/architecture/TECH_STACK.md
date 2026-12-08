# Approved Tech Stack

Adding anything not listed here requires an ADR and human approval (see `docs/dev/DEPENDENCY_POLICY.md`). Exact versions are pinned when each module is scaffolded and recorded in `docs/audit/DEPENDENCY_AUDIT.md`.

## Android client
Kotlin; Jetpack Compose (large tap targets, high contrast, icon + audio cues); MVVM + Clean Architecture; repository pattern over local DB; Room (SQLite, encrypted) *(SQLCipher or equivalent, proposed)*; DataStore; WorkManager (exponential backoff); Retrofit (+ OkHttp, serialization library to be chosen by ADR); MapLibre / OpenStreetMap; on-device speech via sherpa-onnx / AI4Bharat quantised models; Android TTS fallback; local font subsetting. Dependency injection: Hilt *(proposed)*.

## Backend
Python (FastAPI), async SQLAlchemy, Pydantic, Alembic *(proposed)*, PostgreSQL + PostGIS, S3-compatible object storage, OAuth2/JWT, RBAC, audit logging. Package/venv management: `uv` *(proposed)*. Lint/type: ruff, mypy. Tests: pytest.

## AI service
Separate Python service (FastAPI); BHASHINI APIs (ASR/TTS/NMT); vector embeddings with pgvector or FAISS (choose via ADR); grounded LLM summarisation (provider chosen via ADR) with PII scrubbing; text classifier for grievance routing (classical or small transformer, via ADR); cosine-similarity duplicate detection.

## Web admin
React / Next.js (TypeScript strict), role-based UI, charts for village analytics. Package manager: pnpm *(proposed)*.

## Infra / tooling
Docker + docker compose; TLS; GitHub Actions CI; Conventional Commits; Keep a Changelog; semantic versioning.

## Constraints
Base APK <30 MB; cold start <3 s; avoid continuous background GPS/mic; load ML/language packs on demand; zero licensing cost (open-source and free/research-tier endpoints).
