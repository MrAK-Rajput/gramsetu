# Project State
_Last updated: 2026-12-13 by Antigravity (T-086 complete)_

**Phase:** Phase 8 & audit follow-ups (`T-083`–`T-086`) complete; next Phase 9 (`T-090`)
**Code status:** `infra/`, `backend/` (Phases 1–7 & DPDP audit follow-ups), `ai-service/` (Phase 6; `8 passed`, 100% golden eval), `data/{seed,rag-corpus,golden-sets}/`, `android/` (Phases 2–8 incl. Room v7 `cached_scheme` & Keystore-encrypted tokens; `7.63 MB` arm64 release / `18.09 MB` debug APK), and `web-admin/` (Phase 7 + dep audit fix; `5 passed`, 0 advisories) implemented.
**Docs status:** v0.2 reconciled (`T-001`), `D-001`…`D-013` & `ADR-0007`…`ADR-0010` (`T-002`), and Phases 1–7 documented.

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
- T-030 Android offline outbox (`OutboxEntity`, `GrievanceLocalEntity`, Room v3 `MIGRATION_2_3`), `UuidV7` generator, `BackoffCalculator` exponential backoff, `RoomOutboxRepository`, Hilt `OutboxSyncWorker` + `WorkManagerOutboxScheduler` (`17.31 MB` arm64 APK)
- T-031 Server idempotent `POST /v1/grievances` and `POST /v1/sync/batch` backed by transactional `sync_receipt`, authoritative server timestamps, PostGIS location persistence, real-Postgres replay integration tests (`24 passed`), and Android `RetrofitOutboxTransport`
- T-032 Cursor-based `GET /v1/sync/changes` delta endpoint with expiry tombstones and RBAC scoping (`26 passed`), Room v4 `sync_cursor` & `cached_notice` (`MIGRATION_3_4`), offline-preserving `RoomDeltaSyncRepository`, `FreshnessTimestampLabel`, and sync badges UI (`17.40 MB` arm64 APK)
- T-033 S3/MinIO AWS SigV4 presigned media upload endpoint (`POST /v1/media/upload-url`), MIME/size caps & real-MinIO integration tests (`28 passed`), Android `AndroidMediaCompressor` (<= 512 KB JPEG / <= 5 MB audio, SHA-256) & `MediaUploadManager` with Room `media_asset_id` persistence & Wi-Fi deferral (`17.49 MB` arm64 APK)
- T-040 Panchayat hub backend: notices CRUD/expiry sweep/archival with `AuditLog`, non-blocking `NoticeTtsSynthesizer` hook into object storage, PostGIS `/directory` & `/works`, `/charter`, and `/feeds/{weather,mandi,portals}` adapters (`31 passed`)
- T-041 Android `:feature:hub` & Room v5 cache (`MIGRATION_4_5`, `cached_directory`, `cached_work`, `cached_feed`): categorised notice board, automatic offline expiry filtering, cached audio playback + offline TTS fallback, weather/mandi/directory/works/charter & statutory portal deep-link cards (`17.64 MB` arm64 APK)
- T-042 Synthetic Hindi+English seed pack (`data/seed/`: Rampur GP & Kishanpur GP panchayats, departments, role users, active/expired notices, directory, works, feeds/charter, grievances/tasks) + idempotent `seed_loader.py` / `scripts.seed_dev` + real-Postgres integration test (`32 passed`)
- T-050 Grievance API: list/detail/events, public PII-free `GET /v1/grievances/track/{tracking_id}`, idempotent `reopen` & `feedback`, audit-logged `assign` & `status` (`34 passed`)
- T-051 Android `:feature:grievance` module: offline category/channel/media/GPS complaint capture, mandatory audio+text read-back confirmation before Room outbox queuing, guest browse-only guard, Sahayak operator/consent propagation, and public `/track/{tracking_id}` timeline (`17.70 MB` arm64 APK)
- T-052 Deterministic bilingual Hindi+English rule-based grievance classifier (`classifier_service.py`, >= 90% accuracy on 32 bilingual prompts), `POST /v1/grievances/classify` preview, and automatic tenant `Department` routing (`36 passed`)
- T-053 Duplicate grievance detection (`POST /v1/grievances/duplicate-check` with PostGIS `ST_DWithin` spatial radius + time window + Unicode token similarity, GPS-omitted `text_only` fallback, real-PostGIS tests `37 passed`, and non-blocking Android warning banner `17.77 MB` arm64 APK)
- T-054 Status workflow matrix enforcement (`ALLOWED_STATUS_TRANSITIONS` rejecting invalid transitions with RFC 9457 `422`), `GrievanceEvent` + `AuditLog` persistence, idempotent citizen verification `POST /v1/grievances/{id}/verify` (`RESOLVED -> VERIFIED_CLOSED`, `38 passed`), and Android Verify Resolution UI action
- T-060 Isolated `ai-service/` FastAPI scaffold (`uv`, `ruff`, `mypy --strict`), `X-API-Key` internal auth, bilingual TF-IDF+LogisticRegression `/v1/classify`, 768-dim Gemini/local `/v1/embeddings`, backend `AiServiceClient` async boundary with offline failover, transactional `GrievanceEmbedding` storage, and `pgvector` cosine similarity integration in `/v1/grievances/duplicate-check` (`39 passed` backend + `2 passed` ai-service)
- T-061 Speech adapter (`Bhashini` Dhruva ASR/TTS/NMT + local 16-kHz WAV synthesis & offline fallback matching `NoticeTtsSynthesizer`), regex+structural Indian PII scrubber (`scrub_pii`), and RBAC-protected backend `POST /v1/assistant/transcribe` (`4 passed` ai-service + `40 passed` backend)
- T-062 Curated Water & Sanitation RAG corpus (`data/rag-corpus/water_sanitation_corpus.json`), verified-only `FAISS IndexFlatIP` ingest (`app/rag/ingest.py`), PII-scrubbed Gemini grounded LLM adapter with extractive fallback, and strict citation/refusal pipeline (`6 passed` ai-service)
- T-065 Android `:core:ai` module: `DeviceTierClassifier` (`>= 2_700 MB` threshold for >=3 GB devices with on-demand pack check vs `< 3 GB` 2 GB recorded-audio cloud `/v1/assistant/transcribe` fallback), `TieredSpeechCoordinator`, and Robolectric memory-tier tests (`17.92 MB` arm64 APK)
- T-063 Backend `POST /v1/assistant/query` (`ALL_ROLES` incl. guest, safe offline escalation), Android `RemoteAssistantRepository`, and `:feature:assistant` push-to-talk UI with verified citation badges, TTS listen action, and escalation fallback (`17.79 MB` arm64 APK)
- T-064 Bilingual JSONL golden sets (`data/golden-sets/{complaints_labeled,scheme_qa_golden,pilot_sector_qa_golden}.jsonl`) + automated evaluation harness (`ai-service/app/eval/run_eval.py`, `test_golden_eval.py`: `100%` intent accuracy, `100%` faithfulness, `100%` citations, `100%` refusal correctness logged in `AI_EVALUATION.md`)
- T-070 `web-admin/` Next.js (TypeScript strict) scaffold with multi-tenant `username + PIN` JWT login, `official`/`verifier`/`admin` RBAC tab guards, Vitest unit tests (`2 passed`), production build, and `web-admin` GitHub Actions CI job
- T-071 Backend `GET /v1/admin/metrics` analytics endpoint (`42 passed`) + Web admin KPI Overview bar charts, filterable Grievance Dashboard, event timeline modal, Department/Priority assignment, and status workflow transitions (`3 passed` Vitest)
- T-072 Backend scheme metadata & RAG corpus moderation API (`GET /v1/schemes`, `/v1/schemes/{id}`, `GET/POST /v1/admin/documents`, verifier-only `/v1/admin/documents/{id}/verify`, `43 passed` pytest) + Web admin Notice publishing/expiry console and Verifier-only Corpus approval UI (`5 passed` Vitest)
- T-073 Backend field inspection endpoints (`GET /v1/inspections/tasks`, `POST /v1/admin/inspection-tasks`, idempotent `POST /v1/inspections/reports`, plus `POST /v1/sync/batch` `inspection_report` support; `44 passed` pytest), Room v6 `MIGRATION_5_6` (`inspection_task_local`, `inspection_report_local`), `MediaUploadManager` + `RetrofitOutboxTransport` evidence/sync pipeline, and Android `:feature:field` offline inspection UI (`17.74 MB` arm64 APK)
- T-080 2 GB device performance hardening & APK budget verification: deferred SQLCipher/Keystore DB init off `MainActivity.onCreate()` via `dagger.Lazy`, enabled SQLCipher WAL mode, added `checkReleaseApkSize` (`7.62 MB` `arm64-v8a` / `5.94 MB` `armeabi-v7a` / `8.16 MB` `x86_64` release APKs vs `< 30 MB` budget), added `WorkManagerOutboxSchedulerTest` verifying connected non-polling background sync, and logged `docs/testing/PERFORMANCE_2GB_REPORT.md` (interactive `am start -W` / `dumpsys meminfo` pending ADB-authorized 2 GB AVD & physical 4 GB run)
- T-081 Usability & low-literacy accessibility hardening: audited Hindi/English string parity across all 6 Android resource pairs, localized remaining `FieldScreen` literals, enforced `>= 48.dp` touch targets across onboarding & field action controls (`FieldScreenTest` Hindi & `assertHeightIsAtLeast(48.dp)` assertions), and documented ethical zero-PII task protocol in `docs/testing/USABILITY_STUDY_PROTOCOL.md` (supervised participant trials pending)
- T-082 Executed full security, privacy, dependency, docs-drift, and AI golden-set audit (`.agents/workflows/audit.md`), recorded findings in `docs/audit/AUDIT_REPORT_2026-12-13.md`, updated `docs/audit/RISK_REGISTER.md` (`R1`–`R11`), re-verified AI golden sets (`100.0%` across all gates), and opened follow-up remediation tasks `T-083`–`T-086`
- T-083 Encrypted `EncryptedTokenStore` per-profile JWT tokens using shared `KeystoreAesGcmCipher` (Android Keystore AES-256-GCM), eliminated cipher duplication with `DatabaseKeyManager`, enforced fail-closed `SecurityException` on non-debug builds without Keystore, and added `KeystoreSecurityTest`
- T-084 Enforced non-dev validation of `AI_SERVICE_API_KEY` & `OBJECT_STORAGE_SECRET_KEY` (`backend` & `ai-service`), added TLS-only Android release `network_security_config.xml` + HTTPS `API_BASE_URL` build guard (`checkReleaseApkSize` `7.62 MB`), and upgraded `web-admin` `vitest` (`4.1.12`) + `postcss` override (`0` `pnpm audit` advisories)
- T-085 Implemented DPDP account erasure (`DELETE /v1/me`), consent withdrawal (`POST /v1/consent/{id}/withdraw`), SigV4 `ObjectStorageService.delete_object`, and orphaned media TTL cleanup (`POST /v1/admin/media/cleanup-orphans`) with `AuditLog` tracking and `test_dpdp_and_media_ttl.py` (`ruff` + `mypy --strict` clean across 83 source files; Postgres execution pending Docker engine)
- T-086 Aligned `API_SPEC.md`/`DATA_MODEL.md` doc drift (`GET /admin/documents` & `Role` enum note), implemented Android Room v7 `cached_scheme` (`MIGRATION_6_7`, `CachedSchemeEntity`, `syncSchemes` + `Migration6To7Test` + scheme delta tombstone test), and added the dedicated `ai-service` GitHub Actions CI job

## In progress
- (none)

## Next up
- `T-090`: Demo script, project report assets (Phase 9)

## Blockers
- `ADR-0007`…`ADR-0010` await human PR `Accepted` sign-off; `T-020` requires CI gate + Android dependency approval.

## Environment / commands established
- `infra`: `docker compose --env-file .env -f infra/docker-compose.yml up -d` | `docker compose --env-file .env.example -f infra/docker-compose.yml config` | `docker compose --env-file .env -f infra/docker-compose.yml ps`
- `backend`: `cd backend && uv run fastapi dev` | `cd backend && uv run pytest -v` | `cd backend && uv run ruff check . && uv run mypy .`

## Metrics snapshot (fill during Phase 8)
APK size: 7.63 MB arm64 R8 release (18.09 MB debug; <30 MB budget) · Cold start: SQLCipher/Keystore deferred lazily (`am start -W` pending ADB-authorized 2 GB device) · Offline flows: Room+Outbox verified (unit/integration) · Sync reconciliation: idempotent `sync_receipt` verified · Intent accuracy: 100.0% (`24/24`) · Faithfulness: 100.0% (`12/12`)
