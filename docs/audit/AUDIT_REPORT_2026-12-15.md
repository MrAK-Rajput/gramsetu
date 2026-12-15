# Pre-Merge Audit Report (`feature/full-stack-stabilisation` -> `main`)

**Date:** 2026-12-15 · **Auditor:** Antigravity (`.agents/workflows/audit.md`) · **Branch:** `feature/full-stack-stabilisation`

---

## 1. Dependency Audit (`docs/audit/DEPENDENCY_AUDIT.md`)
- **`backend` (`uv.lock`, `85` packages):** Added `fastapi[standard]` (`uv lock --check` clean).
- **`ai-service` (`uv.lock`, `92` packages):** Recorded `google-genai`, `pymupdf` (`AGPL-3.0`, isolated inside `ai-service` container boundary only), `rank-bm25`, and `fastapi[standard]` in `DEPENDENCY_AUDIT.md`.
- **`web-admin` (`pnpm audit`):** `No known vulnerabilities found` (`0` advisories).
- **`android` (`gradle/libs.versions.toml`):** Matches `DEPENDENCY_AUDIT.md`; release `arm64-v8a` APK `7.84 MB` (`< 30.00 MB` budget).

## 2. Security, Secret Scan & Infrastructure Audit (`THREAT_MODEL.md`)
- **Secrets Scan (`git ls-files`):** Zero `.env`, `.env.local`, `.pem`, `.key`, `.jks`, or `.keystore` files tracked (`only .env.example`).
- **Auth & Release Guards:** Non-dev validation enforces `JWT_SECRET` (`>= 32` chars), `AI_SERVICE_API_KEY` (`>= 16` chars), and `OBJECT_STORAGE_SECRET_KEY` (`>= 16` chars). Android release builds enforce `https://` (`build.gradle.kts` & `network_security_config.xml`).
- **Test Isolation Finding Fixed:** `backend/tests/conftest.py` (`test_settings`) previously inherited live `IMD_WEATHER_FEED_URL` / `AGMARKNET_MANDI_FEED_URL` / `ENABLE_BACKGROUND_WORKERS` from host `.env`, causing `test_fallback_weather_and_mandi_feeds_mark_stale_true` to hit live Open-Meteo instead of testing fallback behavior. Fixed `test_settings` to pin feed URLs to `None` and disable background worker loops during pytest.

## 3. Privacy & Docs Consistency (`PRIVACY_AND_DATA.md`, `ci.yml`)
- **DPDP & Media TTL:** `DELETE /v1/me` anonymization, `POST /v1/consent/{id}/withdraw`, and `POST /v1/admin/media/cleanup-orphans` (plus periodic `maintenance_worker.py` cleanup) verified.
- **CI Structure:** All required docs checked by `ci.yml` (`docs-structure` + `secrets-scan`) exist cleanly.

## 4. AI Golden-Set Re-Evaluation (`docs/testing/AI_EVALUATION.md`)
- `uv run python -m app.eval.run_eval` (`offline_deterministic`): `36/36` complaint intent (`1.0`), `12/12` priority (`1.0`), `12/12` positive citation presence (`1.0`), `1.0` faithfulness, `16/16` negative refusal correctness (`1.0`), `failures: []`.

## 5. T-091 Free-Cloud Deployment Change Review

**Reviewer:** Copilot SDK · **Change scope:** Supabase S3 endpoint-prefix signing, backend/AI test isolation, and the synthetic-only Render + Supabase guide.

- **Dependencies:** No manifests or lockfiles changed for T-091.
- **Database safety:** Backend pytest rejects non-local database hosts before application import and prefers `TEST_DATABASE_URL`; full backend tests passed against disposable local Postgres/PostGIS/pgvector and MinIO services.
- **Storage signing:** A focused SigV4 test recomputes and verifies the canonical request signature with the Supabase `/storage/v1/s3` endpoint prefix. Live provider signing remains unverified.
- **AI test isolation:** AI tests replace host credentials and index/corpus paths; no external model key is needed for the offline test/evaluation run.
- **API/schema/sync:** No API, schema, auth/RBAC, or sync contract changes were made. No contract-documentation drift was introduced.
- **Privacy and publishing:** The deployment guide restricts hosted demo use to synthetic records. Separate untracked report artifacts containing personal identifiers and generated build output were excluded from this push; sanitize and review before publishing.
- **Secret scan:** No common credential formats were found in added tracked lines. This pattern scan is not a substitute for provider-side secret scanning.
- **Open deployment risk:** Render/Supabase provisioning, PostGIS/vector search-path behavior, database connectivity, and live S3 upload/read/delete are not provider-validated. R12 remains open; hosted smoke tests are a release gate.

### T-091 validation

- Backend: `uv run pytest -v` — **67 passed**; `uv run ruff check .` and `uv run mypy .` — **passed**.
- AI service: `uv run pytest -v` — **12 passed**; `uv run ruff check .` and `uv run mypy .` — **passed**.
- AI evaluation: `uv run python -m app.eval.run_eval` — **passed** (intent `36/36`, priority `12/12`, QA gates `28/28`).
- Web-admin: `pnpm lint`, `pnpm test` (**5 passed**), and `pnpm build` — **passed**.
- Production Compose: `docker compose --env-file .env.example -f infra/docker-compose.prod.yml config --quiet` — **passed**.
- `git diff --check` — **passed**.
