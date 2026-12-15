# Test Strategy

## Pyramid
Unit (fast, most) → integration (DB, sync, API) → end-to-end/instrumented (few, critical paths) → AI evaluation (golden sets) → usability tests.

## Per module
- **Backend:** pytest; real PostgreSQL/PostGIS container; tenant-isolation and RBAC tests; idempotent replay tests.
- **Android:** JUnit/Kotlin tests for domain/ViewModels; Room instrumented tests incl. migrations; WorkManager tests; Compose UI tests; airplane-mode scenarios.
- **AI service:** unit tests for PII scrubber, retrieval, thresholds; golden-set evaluation; refusal/escalation tests.
- **Web admin:** component tests + a few end-to-end flows (assign, publish).

## The four MVP benchmarks
1. **Offline reliability:** 100% of core browsing and grievance drafting flows in airplane mode; >99.5% eventual sync reconciliation; zero duplicates.
2. **Device performance:** base APK <30 MB; cold start <3 s on entry-level Android; stable memory/battery during voice and camera capture.
3. **AI grounding and routing:** ≥90% intent classification accuracy; ≥95% factual faithfulness on golden Q&A.
4. **Usability and accessibility:** high task-completion, low error rate for first-time and low-literacy users vs. traditional text forms.

## Devices
Maintain a device matrix in `TEST_PLAN.md` including at least one 2 GB RAM device/profile and one 4 GB device.

## CI gates
Lint + unit tests on every PR; integration tests on PRs touching backend/sync; AI golden-set run on PRs touching AI service (when corpus/eval exist).

Backend integration fixtures apply Alembic migrations and truncate test tables. They accept only local database hosts; use `TEST_DATABASE_URL` for a disposable local Postgres test database. Never run the test suite against a hosted/demo/production database. Use HTTP smoke tests for deployed services.

AI-service tests force local corpus/training paths, disable real Gemini credentials, and place generated FAISS files in a temporary directory so a developer's deployment `.env` cannot trigger external calls or write into its configured index.
