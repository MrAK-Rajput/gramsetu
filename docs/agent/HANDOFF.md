# Handoff (overwrite at the end of every session)
- **Date:** 2026-12-16
- **Agent/tool:** GitHub Copilot
- **Task:** T-092 Shared Android Material 3 theme and reusable UI components
- **Branch:** `feature/T-092-android-shared-ui`
- **Done:** Added shared theme tokens, reusable component APIs, category/launcher vector resources, navigation transitions, app-bar styling, and Hindi/English strings. Verified the feature branch is pushed and synchronized with `origin`.
- **Files changed:** Android app manifest and `MainActivity.kt`; `android/core/ui` theme, components, strings, build configuration, drawable resources, and Robolectric showcase test; this handoff and task/changelog/activity/known-issue documentation.
- **Tests run + results:** `git diff --check origin/main...HEAD` passed; `git fetch origin` succeeded and `git rev-list --left-right --count "@{upstream}...HEAD"` returned `0 0`; Android `ktlintCheck detekt` passed in the prior session; editor diagnostics reported no issues. `:core:ui:testDebugUnitTest :app:assembleDebug` could not run because no Android SDK is installed/configured (`ANDROID_HOME` and `sdk.dir` unset).
- **Next:** Install/configure Android SDK; run the focused Robolectric test and app build; open a PR using `.github/PULL_REQUEST_TEMPLATE.md`; complete human review and PR merge.
- **Open questions:** None.
- **Known issues:** Android build/test validation remains pending in an environment with an SDK. No PR exists for this branch yet; this session's available GitHub tools did not expose PR creation and GitHub CLI is unavailable.

## Template for next handoff
Date · Agent · Task ID · Branch/PR · Done · Files · Tests + results · Next · Open questions · Known issues
# Handoff
- **Date:** 2026-12-15
- **Agent/tool:** Copilot SDK
- **Task:** T-091 - free-cloud deployment readiness
- **Branch:** `feature/full-stack-stabilisation`
- **Done:**
  - Prepared a synthetic-data demo deployment path using Render Free for the backend, AI service, and web-admin, with Supabase Free for Postgres/PostGIS/pgvector and private S3-compatible media storage.
  - Updated the SigV4 signer to include endpoint path prefixes, with a regression test for Supabase's `/storage/v1/s3` endpoint.
  - Hardened backend test setup to refuse non-local databases before app startup; pinned test storage/AI endpoints to localhost.
  - Isolated AI tests from deployment `.env` values, disabled live Gemini credentials in tests, and moved generated FAISS indexes into a temporary directory.
  - Wrote the detailed setup, free-tier constraints, environment configuration, bootstrap, smoke-test, Android URL, and rollback instructions; updated related setup/operations docs and service READMEs.
  - Preserved synthetic-only and no-card guardrails. No schema, auth/RBAC, sync protocol, CI, or dependency changes were made.
  - Updated task/state/activity/known-issue documentation. T-091 remains in progress pending hosted provider smoke validation.
- **Files changed:** `.env.example`; `backend/app/core/config.py`; `backend/app/services/storage_service.py`; backend test fixtures and tests; `ai-service/tests/conftest.py`; service READMEs; `docs/dev/*`; `docs/ops/*`; `docs/architecture/OVERVIEW.md`; `docs/architecture/TECH_STACK.md`; `docs/architecture/decisions/ADR-0007-mvp-scope-pilot-languages-hosting.md`; `docs/testing/TEST_STRATEGY.md`; `docs/testing/KNOWN_ISSUES.md`; `docs/agent/*`; `docs/audit/AGENT_ACTIVITY_LOG.md`; `CHANGELOG.md`; root and infra READMEs.
- **Tests run:**
  - Backend `uv run pytest -v`: **67 passed** against disposable local Postgres/PostGIS/pgvector and MinIO containers; both test containers were stopped and removed.
  - Backend `uv run ruff check .` and `uv run mypy .`: passed.
  - AI service `uv run pytest -v`: **12 passed**; `uv run ruff check .` and `uv run mypy .`: passed.
  - AI `uv run python -m app.eval.run_eval`: passed; intent `36/36`, priority `12/12`, citations/faithfulness/refusals `28/28`.
  - Web-admin `pnpm lint`, `pnpm test` (**5 passed**), and `pnpm build`: passed.
  - `docker compose --env-file .env.example -f infra/docker-compose.prod.yml config --quiet`: passed.
- **Next:** With a human-owned provider project, confirm Free signup does not request payment details, deploy synthetic data by following `docs/dev/DEPLOYMENT.md`, and complete the hosted health, auth, upload, and offline-sync smoke tests.
- **Open questions:** None for implementation. Live provider validation requires human-managed Render/Supabase accounts; if either provider requires a payment method, stop and use the local Docker/tunnel demo.
- **Known issues:** The cloud path has not been deployed or live-validated; provider extension/search-path configuration and S3 signing against Supabase remain unverified. Render Free sleeps and has ephemeral storage; this is not suitable for real civic personal data or production. Separate local report files are excluded from this push pending privacy review.
