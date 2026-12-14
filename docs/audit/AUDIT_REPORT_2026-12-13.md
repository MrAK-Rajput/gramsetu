# Security, Privacy, Dependency & Docs Audit Report (`T-082`)

**Date:** 2026-12-13 · **Auditor:** Antigravity (`.agents/workflows/audit.md`) · **Branch:** `feature/T-082-security-privacy-audit`

---

## 1. Dependency Audit (`docs/audit/DEPENDENCY_AUDIT.md`)

- **Backend (`backend/pyproject.toml`):** `alembic`, `asyncpg`, `fastapi`, `geoalchemy2`, `pgvector`, `pwdlib[argon2]`, `pydantic-settings`, `pyjwt`, `sqlalchemy[asyncio]`, `uvicorn[standard]`, plus dev tools (`httpx`, `mypy`, `pytest`, `pytest-asyncio`, `ruff`). All entries present in `DEPENDENCY_AUDIT.md`; lockfile enforced via `uv sync --locked` in CI.
- **AI Service (`ai-service/pyproject.toml`):** `faiss-cpu`, `fastapi`, `httpx`, `numpy`, `pydantic-settings`, `scikit-learn`, `uvicorn[standard]`. All entries present in `DEPENDENCY_AUDIT.md`.
- **Android (`android/gradle/libs.versions.toml`):** AGP `8.7.3`, Kotlin `2.0.21`, Compose BOM `2024.10.01`, Hilt `2.52`, WorkManager `2.9.1`, Room `2.6.1`, `sqlcipher-android 4.6.1`, Retrofit `2.11.0`, OkHttp `4.12.0`, Robolectric `4.13`. Matches `DEPENDENCY_AUDIT.md` (note `androidx.work:work-testing` shares the documented `2.9.1` WorkManager entry).
- **Web Admin (`web-admin/package.json`, `pnpm audit`):**
  - `pnpm audit --prod` reported **4 vulnerabilities** (2 high, 2 moderate) — all in transitive build-time dependency **`postcss@8.4.31`** nested under `next@15.5.29` (`GHSA-6g55-p6wh-862q`, `GHSA-r28c-9q8g-f849`, `GHSA-fxqj-rqcc-2cmp`).
  - Full `pnpm audit` (including `devDependencies`) reported **9 vulnerabilities** (2 critical, 2 high, 5 moderate) — adding **5 dev-only advisories** in `vitest@3.2.7` (`tinypool@1.1.1`, `@vitest/mocker@3.2.7`).
  - **Action:** Opened `T-084` to evaluate patched `next` / `vitest` minor upgrades (requires dependency/ADR review).

---

## 2. Security Walk vs `docs/audit/THREAT_MODEL.md` (`T1`–`T13`)

| Threat | Inspection Result | Status |
|---|---|---|
| **T1–T2 Cross-tenant & RBAC** | Server-side `require_roles` & `tenant_id` filtering enforced across grievances, notices, metrics, schemes (`VERIFIER_ROLES` only for `/verify`), and field tasks (`field_worker` filtered to `assignee_id`). | Pass |
| **T3 Shared-device exposure** | Per-profile PIN hashing + 5-attempt lockout, neutral previews (`NotificationPreviewFormatter`), explicit `SahayakSessionBanner` & exit action. | Pass (see **Finding S1**) |
| **T4 Lost/stolen device** | Room uses `SQLCipher` (`4.6.1`) with AES-GCM wrapped passphrase (`DatabaseKeyManager`), `android:allowBackup="false"`. | **Finding S1, S2** |
| **T5 Replay/duplicates** | `Idempotency-Key == client_uuid` enforced via transactional `sync_receipt` across grievances, consent, batch sync, and inspection reports. | Pass |
| **T6 Media uploads** | Presigned URLs enforce MIME allowlist & `<= 5 MB` cap; Android compresses JPEGs `<= 512 KB`. Presign still omits malware scanning *(marked proposed)* & orphaned upload TTL cleanup. | Partial (see **Finding P1**) |
| **T7 Prompt injection / corpus** | `ai-service/app/rag/ingest.py` indexes `status == "verified"` with `verified_at` only; verifier-only `/admin/documents/{id}/verify` enforced with `403` for officials. | Pass |
| **T8 PII leakage to external AI** | `ai-service/app/pii/scrubber.py` (`scrub_pii`) masks Aadhaar, `+91` phones, PAN, email, explicit name & address lines before outbound Google Gemini LLM/Embedding/Translation calls. | Pass |
| **T9 Hallucinated advice** | 100% refusal on unverified/medical/pesticide prompts verified on golden sets. | Pass |
| **T10 Secret leakage** | Verified via `git ls-files`: zero `.env`, `.pem`, `.key`, `.jks`, or `.keystore` files committed. CI runs `secrets-scan`. Non-dev `Settings.validate_non_dev_secret` blocks placeholder `jwt_secret`. | **Finding S3** |
| **T11 Transport / cleartext** | Android `BuildConfig.API_BASE_URL` defaults to `http://10.0.2.2:8000/` for emulator dev and has no release `network_security_config.xml` enforcing TLS-only (`cleartextTrafficPermitted="false"`) outside debug builds. | **Finding S3** |
| **T12 Audit trail** | `AuditLog` append-only table records notices, assignments, workflow transitions, corpus approvals/retirements, and inspection tasks/reports. | Pass |
| **T13 Sahayak consent** | `ConsentLog` / `ConsentLocalEntity` requires beneficiary/purpose/mode and records `operator_id` + `consent_log_id`. | Pass |

### Security Findings Opened (Not Silently Fixed)
- **Finding S1 (High — `T-083`):** [EncryptedTokenStore.kt](file:///c:/Users/anujp/OneDrive/Desktop/gramsetu/android/core/data/src/main/kotlin/com/gramsetu/core/data/security/EncryptedTokenStore.kt) persists per-profile JWT access/refresh tokens in unencrypted Preferences DataStore (`gramsetu_profile_tokens`) without AES-GCM Keystore wrapping, contradicting its class name and `DATA_MODEL.md` ("per-profile encrypted refresh token").
- **Finding S2 (Medium — `T-083`):** [DatabaseKeyManager.kt](file:///c:/Users/anujp/OneDrive/Desktop/gramsetu/android/core/data/src/main/kotlin/com/gramsetu/core/data/security/DatabaseKeyManager.kt#L56) falls back to `"raw:" + Base64` if Android Keystore fails — convenient for JVM tests, but non-debug Android builds must fail closed instead of persisting an unwrapped DB key.
- **Finding S3 (Medium — `T-084`):** [config.py](file:///c:/Users/anujp/OneDrive/Desktop/gramsetu/backend/app/core/config.py#L51) validates only `jwt_secret` outside `development`, leaving `ai_service_api_key = "change-me"` and `object_storage_secret_key = "change-me"` unchecked; Android release lacks a `network_security_config.xml` disabling cleartext HTTP (`http://10.0.2.2`).
- **Finding S4 (Low — `T-086`):** `web-admin` stores the JWT session in browser `sessionStorage` (`gramsetu_admin_session_v1`); `ai-service` CI gate (`# TODO(T-060)`) is not yet wired into `.github/workflows/ci.yml`.

---

## 3. Privacy & DPDP Act 2023 Review (`docs/audit/PRIVACY_AND_DATA.md`)

- **Verified Compliant:** Lightweight registration without Aadhaar; synthetic seed data only (`Rampur GP`, `Kishanpur GP`); transient ASR transcription with `scrub_pii` masking before external LLM/NMT calls; neutral shared-device lock-screen strings; structured Python logger (`backend/app/core/logging.py`) verified with zero raw PIN/token/grievance-PII logs.
- **Finding P1 (Medium — `T-085`):** `PRIVACY_AND_DATA.md` & `SYNC_PROTOCOL.md` require citizen deletion/erasure workflows (`DELETE /v1/me` / account anonymization), consent withdrawal endpoint, and scheduled TTL sweep for unreferenced MinIO presigned uploads; none are implemented yet in `backend/`.

---

## 4. Docs vs Code Drift (`API_SPEC.md`, `DATA_MODEL.md`, `SYNC_PROTOCOL.md`)

Tracked under **`T-086`**:
1. **`API_SPEC.md`:** Implemented endpoints match all documented routes, plus `GET /v1/admin/documents` (implemented in `T-072`) should be explicitly listed in the Admin row.
2. **`DATA_MODEL.md`:** Server RBAC uses `Role` enum + `user.role` column (18 tables) rather than separate `role`/`permission` SQL tables (`line 10`). On Android Room v6, `cached_scheme` (`line 31`) is not yet persisted locally (`schemes` are synced by backend `/sync/changes` and fetched online via `/v1/schemes`).
3. **`SYNC_PROTOCOL.md`:** Client outbox, `Idempotency-Key`, backoff+jitter, `sync_receipt`, and delta cursors match code cleanly; server TTL job for unreferenced media (`line 9`) remains unimplemented (`T-085`).

---

## 5. AI Golden-Set Re-Evaluation (`docs/testing/AI_EVALUATION.md`)

Executed `cd ai-service; uv run pytest -v; uv run python -m app.eval.run_eval` on **2026-12-13**:
- **Tests:** `7 passed in 3.42s`, `ruff` clean, `mypy --strict` clean (`36` files).
- **Golden metrics (`n=24` classification + `n=24` QA):**
  - `intent_accuracy`: **100.0% (`24/24`)** (target `>= 90%`)
  - `factual_faithfulness_rate`: **100.0% (`12/12`)** (target `>= 95%`)
  - `citation_presence_rate`: **100.0% (`12/12`)** (target `100%`)
  - `refusal_correctness_rate`: **100.0% (`12/12`)** (target `100%`)
  - `failures`: `[]`

---

## 6. Opened Remediation Tasks (`docs/agent/TASKS.md`)
- **`T-083`** (High/Medium): Wrap `EncryptedTokenStore` tokens with Android Keystore AES-GCM and disallow `"raw:"` DB passphrase fallback in release builds.
- **`T-084`** (Medium): Reject placeholder `ai_service_api_key` / `object_storage_secret_key` outside `development`, add release TLS-only `network_security_config.xml`, and patch `postcss`/`vitest` advisories in `web-admin`.
- **`T-085`** (Medium): Implement DPDP account erasure/consent withdrawal flows and unreferenced object-storage media TTL cleanup job.
- **`T-086`** (Low): Resolve `API_SPEC.md`/`DATA_MODEL.md` minor drift (plus `cached_scheme` Room table if offline scheme browsing requires it) and add `ai-service` CI job (`T-060` TODO).
