# Developer Setup
Status: bootstrap. Fill in real commands as each module is scaffolded (and mirror them in `AGENTS.md`).

## Prerequisites
Git; Docker + Docker Compose; Python 3.12+ with `uv`; Node.js LTS + pnpm; JDK 17+; Android Studio (SDK + emulator); a low-end test device or emulator profile (2 GB RAM).

## First run
1. `cp .env.example .env` and fill local values (never commit).
2. `docker compose -f infra/docker-compose.yml up -d` (Postgres/PostGIS, MinIO) — once created in T-010.
3. Backend: `cd backend && uv sync && uv run fastapi dev`.
4. AI service: `cd ai-service && uv sync && uv run fastapi dev --port 8001`.
5. Web admin: `cd web-admin && pnpm install && pnpm dev`.
6. Android: open `android/` in Android Studio; run on emulator/device.

## Verify
Run each module's tests and lint (see `AGENTS.md` table).
