# Project State
_Last updated: 2026-12-09 by Antigravity (T-013 / Phase 1 complete)_

**Phase:** 1 — Backend foundation (complete; ready for Phase 2 `T-020`)
**Code status:** `infra/` and `backend/` implemented (`T-010`–`T-013`) with 18-table Postgres+PostGIS+pgvector schema, Alembic migrations, auth/RBAC/tenant isolation, and health endpoints; `ai-service/`, `android/`, `web-admin/` remain README placeholders.
**Docs status:** v0.2 reconciled (`T-001`), `D-001`…`D-013` & `ADR-0007`…`ADR-0010` (`T-002`), Phase 1 infra/backend/auth/schema documented (`T-010`–`T-013`).

## Done
- T-000 Repository bootstrap (docs, rules, workflows, skills, templates)
- T-001 Human review of all docs; resolved audit contradictions/gaps and confirmed *(proposed)* items
- T-002 Resolved `D-001`…`D-013` in `DECISIONS_PENDING.md` and drafted `ADR-0007`…`ADR-0010`
- T-010 `infra/docker-compose.yml` (Postgres+PostGIS+pgvector, MinIO) + `.env` wiring + `SETUP.md`
- T-011 Backend scaffold (`backend/`, `uv`, `ruff`, `mypy`, `pytest`, `/v1/healthz`, `/v1/readyz`, backend CI job)
- T-012 Auth (`username + PIN` Argon2id, OAuth2/JWT, `/auth/guest`, `/tenants`, `/me`, 7-role RBAC, tenant isolation + tests)
- T-013 Core SQLAlchemy schema (18 tables), Alembic migration `0001_core_schema`, SQLAlchemy auth repos, and real Postgres/PostGIS/pgvector integration tests

## In progress
- (none)

## Next up
- Human PR review / merge of Phase 0–1 branches to `main` (marking `ADR-0007`…`ADR-0010` `Accepted`), then Phase 2 `T-020` (Android scaffold + CI job)

## Blockers
- `ADR-0007`…`ADR-0010` await human PR `Accepted` sign-off; `T-020` requires CI gate + Android dependency approval.

## Environment / commands established
- `infra`: `docker compose --env-file .env -f infra/docker-compose.yml up -d` | `docker compose --env-file .env.example -f infra/docker-compose.yml config` | `docker compose --env-file .env -f infra/docker-compose.yml ps`
- `backend`: `cd backend && uv run fastapi dev` | `cd backend && uv run pytest -v` | `cd backend && uv run ruff check . && uv run mypy .`

## Metrics snapshot (fill during Phase 8)
APK size: – · Cold start: – · Offline flows: – · Sync reconciliation: – · Intent accuracy: – · Faithfulness: –
