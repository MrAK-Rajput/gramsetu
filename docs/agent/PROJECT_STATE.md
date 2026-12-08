# Project State
_Last updated: 2026-12-09 by Antigravity (T-023 / Phase 2 complete)_

**Phase:** 2 — Android foundation (complete; ready for Phase 3 `T-030`)
**Code status:** `infra/`, `backend/` (`T-010`–`T-013`), and `android/` (`T-020`–`T-023`: language-first onboarding, encrypted Room v2 + non-destructive migration, PIN profiles, Guest & Sahayak consent mode; `17.08 MB` arm64 APK) implemented; `ai-service/`, `web-admin/` remain README placeholders.
**Docs status:** v0.2 reconciled (`T-001`), `D-001`…`D-013` & `ADR-0007`…`ADR-0010` (`T-002`), Phase 1 (`T-010`–`T-013`) and Phase 2 (`T-020`–`T-023`) documented.

## Done
- T-000 Repository bootstrap (docs, rules, workflows, skills, templates)
- T-001 Human review of all docs; resolved audit contradictions/gaps and confirmed *(proposed)* items
- T-002 Resolved `D-001`…`D-013` in `DECISIONS_PENDING.md` and drafted `ADR-0007`…`ADR-0010`
- T-010 `infra/docker-compose.yml` (Postgres+PostGIS+pgvector, MinIO) + `.env` wiring + `SETUP.md`
- T-011 Backend scaffold (`backend/`, `uv`, `ruff`, `mypy`, `pytest`, `/v1/healthz`, `/v1/readyz`, backend CI job)
- T-012 Auth (`username + PIN` Argon2id, OAuth2/JWT, `/auth/guest`, `/tenants`, `/me`, 7-role RBAC, tenant isolation + tests)
- T-013 Core SQLAlchemy schema (18 tables), Alembic migration `0001_core_schema`, SQLAlchemy auth repos, and real Postgres/PostGIS/pgvector integration tests
- T-020 Android multi-module scaffold (`:app`, `:core:domain`, `:core:ui`, `:core:data`, `:feature:onboarding`), ktlint/detekt, `<30 MB` APK size check (`10.64 MB`), and Android CI job
- T-021 Language-first onboarding (`DataStore`, Hindi + English localisation, Android TTS audio cues, 178 KB subsetted `NotoSansDevanagari` font, Robolectric UI & DataStore tests)
- T-022 Encrypted Room (`SQLCipher` + Keystore-wrapped passphrase), `PBKDF2` PIN hashing & 5-attempt lockout, lightweight registration (no Aadhaar), multi-profile switching, per-profile token store, neutral notification preview formatter, and ABI splits (`16.93 MB` arm64 APK)
- T-023 Guest browse-only mode, Sahayak assisted mode (`SahayakSessionBanner`, voice/visual consent capture), `ConsentLocalEntity` in Room v2 (`MIGRATION_1_2` + migration/UI tests; `17.08 MB` arm64 APK)

## In progress
- (none)

## Next up
- Phase 3: `T-030` Outbox entity + WorkManager worker with exponential backoff (after human review/merge of Phase 0–2 branches & sync approval if needed)

## Blockers
- `ADR-0007`…`ADR-0010` await human PR `Accepted` sign-off; `T-020` requires CI gate + Android dependency approval.

## Environment / commands established
- `infra`: `docker compose --env-file .env -f infra/docker-compose.yml up -d` | `docker compose --env-file .env.example -f infra/docker-compose.yml config` | `docker compose --env-file .env -f infra/docker-compose.yml ps`
- `backend`: `cd backend && uv run fastapi dev` | `cd backend && uv run pytest -v` | `cd backend && uv run ruff check . && uv run mypy .`

## Metrics snapshot (fill during Phase 8)
APK size: – · Cold start: – · Offline flows: – · Sync reconciliation: – · Intent accuracy: – · Faithfulness: –
