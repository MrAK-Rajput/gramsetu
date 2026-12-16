# Changelog
All notable changes to this project are documented here. Format: [Keep a Changelog](https://keepachangelog.com/en/1.1.0/). Versioning: see `docs/git/VERSIONING.md`.

## [Unreleased]
### Added
- Shared Android Material 3 theme tokens and reusable accessible components for buttons, cards, badges, headers, inputs, timelines, and voice actions; added category/launcher vector resources and navigation transitions (`T-092`).
- T-091 Render Free + Supabase Free synthetic-demo deployment guide covering backend, AI service, web-admin, PostGIS/pgvector, private S3 media, Android API URL, setup, limits, and smoke tests.
- Supabase-compatible SigV4 URL signing for endpoint path prefixes and backend test database host guard to prevent destructive pytest fixtures from reaching hosted databases.
- Initial repository bootstrap: planning docs, agent rules, workflows, skills, templates.
- Local development Docker Compose stack (`infra/docker-compose.yml`) with PostgreSQL 16 + PostGIS + `pgvector` and MinIO (`T-010`).
- FastAPI backend scaffold (`backend/`) with `uv`, `ruff`, `mypy`, `pytest`, `/v1/healthz`, `/v1/readyz`, RFC 9457 problem-detail error handling, and backend CI job (`T-011`).
- Tenant-scoped OAuth2/JWT auth (`username + PIN` with Argon2id, PIN lockout, refresh rotation, browse-only `/v1/auth/guest`, `/v1/tenants`, `/v1/me`, 7-role RBAC, cross-tenant denial) (`T-012`).
- Core 18-table PostgreSQL + PostGIS + `pgvector` SQLAlchemy schema, Alembic migration `0001_core_schema`, PostgreSQL auth repositories, and real-DB integration tests (`T-013`).
- Multi-module Android scaffold (`:app`, `:core:domain`, `:core:ui`, `:core:data`, `:feature:onboarding`) with Compose, Hilt, `kotlinx-serialization`, ktlint, detekt, `<30 MB` APK size check, and Android CI job (`T-020`).
- Language-first Android onboarding with `DataStore` persistence, Hindi/English localisation, Android TTS audio cues, and 178 KB subsetted Devanagari font (`T-021`).
- Encrypted Android Room DB (`SQLCipher` + Keystore passphrase), `PBKDF2` PIN hashing & lockout, multi-profile switching UI without Aadhaar, neutral notification previews, and ABI splits (`T-022`).
- Guest browse-only session mode, Sahayak assisted mode with explicit voice/visual consent capture & persistent banner, and non-destructive Room v1→v2 migration (`T-023`).
- Offline Android outbox queue (`outbox` & `grievance_local`, Room v2→v3 migration), `UuidV7` generator, `BackoffCalculator`, and Hilt-managed `OutboxSyncWorker` with exponential backoff (`T-030`).
- Idempotent `POST /v1/grievances` and `POST /v1/sync/batch` backed by transactional `sync_receipt`, real-Postgres replay integration tests, and Android `RetrofitOutboxTransport` (`T-031`).
- Cursor-based delta sync (`GET /v1/sync/changes`), Room v3→v4 cache/cursor migration, offline-preserving `RoomDeltaSyncRepository`, localized `FreshnessTimestampLabel`, and sync status badges UI (`T-032`).
- S3/MinIO presigned media upload flow (`POST /v1/media/upload-url`), Android image/audio compression (`AndroidMediaCompressor`), Room `media_asset_id` persistence & Wi-Fi deferral (`MediaUploadManager`) (`T-033`).
- Panchayat hub backend (`GET /v1/notices`, `/directory`, `/works`, `/charter`, `/feeds/{weather,mandi,portals}`), official/admin notice lifecycle & expiry sweep with `AuditLog`, and non-blocking `NoticeTtsSynthesizer` audio synthesis hook (`T-040`).
- Android `:feature:hub` notice board, Room v4→v5 offline cache & expiry filtering (`cached_directory`, `cached_work`, `cached_feed`), cached audio playback + offline TTS fallback, and IMD weather / Agmarknet mandi / statutory portal deep-link cards (`T-041`).
- Synthetic Hindi + English seed pack (`data/seed/`) for two demo Gram Panchayats (`Rampur GP` and `Kishanpur GP`) with an idempotent PostgreSQL+PostGIS loader (`scripts.seed_dev`) and cross-tenant integration tests (`T-042`).
- Grievance lifecycle REST API (`GET /v1/grievances`, detail, `/events`, public PII-free `/track/{tracking_id}`, idempotent `/reopen` & `/feedback`, audit-logged `/admin/grievances/{id}/{assign,status}`) (`T-050`).
- Android `:feature:grievance` offline complaint submission flow with audio+text read-back confirmation, media/location attachment, guest filing restriction, `GrievanceTrackingApi` public timeline lookup, and Robolectric unit/UI tests (`T-051`).
- Deterministic Hindi + English rule-based grievance classifier (`classifier_service.py`), `POST /v1/grievances/classify` preview, and automatic tenant `Department` routing (`T-052`).
- Duplicate grievance detection (`POST /v1/grievances/duplicate-check`) using PostGIS `ST_DWithin` radius + time window + bilingual token similarity with GPS-omitted `text_only` fallback and non-blocking Android warning banner (`T-053`).
- Grievance workflow transition matrix validation with `AuditLog`/`GrievanceEvent` recording, idempotent citizen resolution verification (`POST /v1/grievances/{id}/verify`), and Android resolution verification UI (`T-054`).
- Isolated `ai-service/` FastAPI scaffold (`X-API-Key` auth, bilingual TF-IDF+LogReg classifier, 768-dim Gemini/local embeddings) wired to `backend/` with offline failover, `GrievanceEmbedding` storage, and `pgvector` cosine duplicate detection (`T-060`).
- Speech adapter (Google Gemini free-tier ASR/TTS/translation + valid PCM WAV & offline transcript fallback), Indian PII scrubber (`app/pii/scrubber.py`), and RBAC-protected `POST /v1/assistant/transcribe` (`T-061`).
- Water & Sanitation curated RAG corpus (`data/rag-corpus/`), verified-only `FAISS` vector ingestion, PII-scrubbed Gemini grounded summarisation with deterministic extractive fallback, and strict citation/refusal safety pipeline (`T-062`).
- Hardware-tiered Android `:core:ai` speech coordinator routing `>= 3 GB` devices to on-demand local packs and `2 GB` phones to `/v1/assistant/transcribe` recorded-audio cloud fallback without bloating the base APK (`T-065`).
- Grounded RAG assistant endpoint (`POST /v1/assistant/query` for guest & resident roles) and Android `:feature:assistant` push-to-talk UI with verified citation cards, TTS playback, and human escalation fallback (`T-063`).
- Bilingual golden evaluation JSONL datasets (`data/golden-sets/`) and automated `pytest`/CLI quality evaluation harness logging 100% accuracy, faithfulness, citation presence, and negative refusal correctness (`T-064`).
- `web-admin/` Next.js (TypeScript strict) Panchayat console scaffold with multi-tenant staff JWT authentication, RBAC navigation guards, Vitest test suite, and CI job (`T-070`).
- Tenant-isolated `GET /v1/admin/metrics` analytics API and `web-admin` Grievance Dashboard with filterable queue, event timeline modal, department/priority assignment, workflow status transitions, and KPI charts (`T-071`).
- Scheme corpus moderation API (`GET /v1/schemes`, `GET/POST /v1/admin/documents`, verifier-only `/v1/admin/documents/{id}/verify`) and `web-admin` Notice publishing/expiry + Corpus Verification console (`T-072`).
- Field worker offline inspection mode across backend (`/v1/inspections/tasks`, `/v1/inspections/reports`, `/v1/admin/inspection-tasks`, `POST /v1/sync/batch` `inspection_report` support), Room v6 migration (`MIGRATION_5_6`), outbox/media evidence pipeline, and Android `:feature:field` (`17.74 MB` arm64 APK) (`T-073`).
- 2 GB device performance hardening (`dagger.Lazy` SQLCipher cold-start deferral in `MainActivity`, WAL journal mode in `DatabaseModule`, `:app:checkReleaseApkSize` enforcing `< 30.00 MB` with `7.62 MB` arm64 R8 release APK, `WorkManagerOutboxSchedulerTest`, and `docs/testing/PERFORMANCE_2GB_REPORT.md`) (`T-080`).
- Low-literacy usability & accessibility hardening (`48.dp` min button heights in onboarding/field screens, complete Hindi localization in `FieldScreen`, `FieldScreenTest` Devanagari & height assertions, and zero-PII `docs/testing/USABILITY_STUDY_PROTOCOL.md`) (`T-081`).
- Repository-wide security, privacy (DPDP), dependency (`pnpm audit`), docs-drift, and AI golden-set re-evaluation audit logged in `docs/audit/AUDIT_REPORT_2026-12-13.md`, updated `docs/audit/RISK_REGISTER.md`, and opened remediation tasks `T-083`–`T-086` (`T-082`).
- Encrypted `EncryptedTokenStore` per-profile JWT storage using shared `KeystoreAesGcmCipher` (AES-256-GCM) and failed closed when Keystore is unavailable in non-debug builds (`T-083`).
- Non-development validation for `AI_SERVICE_API_KEY` and `OBJECT_STORAGE_SECRET_KEY`, Android release TLS-only `network_security_config.xml`, and `web-admin` `vitest@4.1.12` + `postcss` security override resolving all 9 `pnpm audit` advisories (`T-084`).
- DPDP Act self-service account erasure (`DELETE /v1/me`), consent withdrawal (`POST /v1/consent/{id}/withdraw`), and orphaned MinIO media TTL cleanup (`POST /v1/admin/media/cleanup-orphans`) with audit logging (`T-085`).
- Dedicated `ai-service` GitHub Actions CI job (`uv sync --locked`, `ruff`, `mypy`, `pytest`, golden eval harness) and Android Room v7 `cached_scheme` (`MIGRATION_6_7`) offline delta sync (`T-086`).
- End-to-end live-data readiness, UI/UX Material 3 `NavigationBar` overhaul, and physical device verification on `RMX2156` (`T-087`): wired live `/v1/tenants`, `/v1/auth/{register,login,refresh}`, `/v1/me`, `/v1/consent/{id}/withdraw`, OkHttp 401 refresh `Authenticator`, Consent outbox sync, Room v8 `MIGRATION_7_8`, grievance `media_asset_ids` + Alembic `0002` (`ADR-0011`), real Camera/Gallery/WAV/GPS capture, sanitized network/ProblemDetail banners, fixed `media_repo.py` `AuditLog` null `entity_id` & offline-profile Ask AI guest token fallback, and logged `docs/testing/PHYSICAL_DEVICE_TEST_RMX2156.md`.
- Production/demo container deployment stack (`backend/Dockerfile`, `ai-service/Dockerfile`, `web-admin/Dockerfile`, `infra/docker-compose.prod.yml`, `infra/Caddyfile` single-origin routing), Open-Meteo weather & `data.gov.in` Agmarknet mandi JSON normalization (`hub_adapters.py`), periodic notice-expiry/feed-refresh/media-TTL background worker (`maintenance_worker.py`), `bootstrap_prod` CLI, and `docs/dev/DEPLOYMENT.md`.

### Changed
- Aligned Android Gradle/Kotlin/KSP/Hilt/Room/Detekt versions, pinned CI and Python/Node toolchains, and locked container image references to manifest digests (`T-093`).
- Documented the supported toolchain matrix and fixed a missing Material 3 `Icon` import that blocked Android compilation (`T-093`).
- Corrected Sahayak consent toggle semantics and made Compose viewport tests scroll before asserting visibility (`T-093`).
- Reconciled product, architecture, dev, testing, and task docs against project synopsis and confirmed *(proposed)* defaults (`T-001`).
- Recorded resolved decisions `D-001`…`D-013` in `DECISIONS_PENDING.md` and added `ADR-0007` through `ADR-0010` (`T-002`).
