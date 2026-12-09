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
6. Android (`T-020`): open `android/` in Android Studio or run from `android/` (JDK 17/21 + Android SDK):
   `./gradlew ktlintCheck detekt testDebugUnitTest checkDebugApkSize`

## Verify
Run each module's tests and lint (see `AGENTS.md` table).
