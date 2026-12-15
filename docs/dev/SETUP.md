# Developer Setup
Status: bootstrap. Fill in real commands as each module is scaffolded (and mirror them in `AGENTS.md`).

## Prerequisites
Git; Docker + Docker Compose; Python 3.12+ with `uv`; Node.js LTS + pnpm; JDK 17+; Android Studio (SDK + emulator); a low-end test device or emulator profile (2 GB RAM).

## First run
1. `cp .env.example .env` and fill local values (never commit; ensure `OBJECT_STORAGE_SECRET_KEY` is at least 8 characters for MinIO and `POSTGRES_*` matches `DATABASE_URL`).
2. Start PostgreSQL (+ PostGIS + pgvector) and MinIO:
   `docker compose --env-file .env -f infra/docker-compose.yml up -d`
   Verify health/logs:
   `docker compose --env-file .env -f infra/docker-compose.yml ps`
   `docker compose --env-file .env -f infra/docker-compose.yml exec postgres psql -U gramsetu -d gramsetu -c "SELECT extname FROM pg_extension WHERE extname IN ('postgis','vector');"`
   MinIO console is available at `http://localhost:9001` (bucket `gramsetu-media` is auto-created by `minio-init`).
3. Backend (`T-011`–`T-013`, `T-042`):
   `cd backend && uv sync && uv run alembic upgrade head && uv run python -m scripts.seed_dev && uv run fastapi dev`
   Seed details (`Rampur GP` + `Kishanpur GP`, demo accounts): `data/seed/README.md`.
   Checks: `uv run ruff check . && uv run mypy . && uv run pytest -v` (requires `postgres` from step 2).
4. AI service (`T-060`):
   `cd ai-service && uv sync && uv run fastapi dev --port 8001`
   Checks: `uv run ruff check . && uv run mypy . && uv run pytest -v`.
5. Web admin (`T-070`):
   `cd web-admin && pnpm install && pnpm dev`
   Checks: `pnpm lint && pnpm test && pnpm build` (copy `web-admin/.env.local.example` -> `.env.local` if backend isn't at `http://localhost:8000`).
6. **One-command Windows local stack:**
   Run Postgres+PostGIS+pgvector, MinIO, Alembic migrations, dev seed, AI Service (`:8001`), and Backend API (`:8000`) together via:
   `./scripts/run_local_stack.ps1` (pass `-SkipSeed` if already seeded, or `-StopOnly` to tear down containers).
7. Android (`T-020`): open `android/` in Android Studio or run from `android/` (JDK 17/21 + Android SDK):
   `./gradlew ktlintCheck detekt testDebugUnitTest :core:domain:test assembleDebug assembleRelease checkReleaseApkSize`
   Configure backend URL per build via Gradle properties: `-PGRAMSETU_DEBUG_API_BASE_URL=http://10.0.2.2:8000/` (emulator default) or `-PGRAMSETU_API_BASE_URL=https://...` (release builds require HTTPS and disable cleartext traffic via `network_security_config.xml`).

## Verify
Run each module's tests and lint (see `AGENTS.md` table).

Backend integration tests use a real local PostgreSQL/PostGIS/pgvector database and truncate its tables. Keep `DATABASE_URL` pointed at the local Compose database; if you need to override it for tests, use a local `TEST_DATABASE_URL`. The test harness rejects non-local database hosts to protect hosted environments.

For the complete free-cloud demo deployment, Supabase database/storage setup, Render service configuration, smoke tests, Android URL configuration, and free-tier limits, see [Deployment Guide](./DEPLOYMENT.md).
