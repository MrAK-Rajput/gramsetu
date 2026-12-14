# Physical Device Verification Report (`RMX2156`) — `T-087`

- **Device:** `RMX2156` (`LJRGEUX8BQ6PKRLN`, `product:RMX2156`, `arm64-v8a`)
- **OS / Hardware:** Android 12 (API 31), `1080x2400` @ `480 dpi` (`3.0x`), `3.54 GiB` RAM
- **Test Harness:** Debug APK pointed at `http://localhost:8000/` via `-PGRAMSETU_DEBUG_API_BASE_URL=http://localhost:8000/` over `adb reverse tcp:8000 tcp:8000` and `adb reverse tcp:9000 tcp:9000`; Docker Compose (`gramsetu-postgres` + `gramsetu-minio`), `ai-service` (`:8001` with 3 verified RAG docs / 8 FAISS chunks), and `backend` (`:8000`, seeded via `scripts.seed_dev`).

## 1. Measured Performance & APK Budgets
- **APK Sizes (`:app:checkReleaseApkSize` / `:app:checkDebugApkSize`):**
  - Release `arm64-v8a`: **7.70 MB** (`< 30.00 MB`)
  - Release `armeabi-v7a`: **6.02 MB** (`< 30.00 MB`)
  - Release `x86_64`: **8.25 MB** (`< 30.00 MB`)
  - Debug `arm64-v8a`: **18.09 MB** (`< 30.00 MB`)
- **Cold-Start Time (`adb shell am start -W -n com.gramsetu.app/.MainActivity`):**
  - Normal cold launches (post force-stop): **`1453 ms`**, **`1481 ms`**, **`1778 ms`** (all `< 3000 ms` target even on unminified Debug APK).
  - First launch immediately after fresh APK install (ART + initial Keystore AES-256 key creation): `3693–4130 ms`.
- **Memory Footprint (`adb shell dumpsys meminfo com.gramsetu.app`):**
  - `TOTAL PSS`: `157,529 KB` (`153.8 MB`) after cold start; `157,746 KB` (`154.0 MB`) after navigation + DB unlock.
  - `Dalvik Heap`: `6,472 KB`–`11,632 KB`; `Native Heap`: `12,948 KB`–`17,920 KB`; `Activities`: `1`.
- **Crash Check:** Zero `FATAL EXCEPTION` / `AndroidRuntime` errors in `adb logcat`.

## 2. Verified Functional Flows on `RMX2156`
| Flow | Conditions | Result | Observed Evidence |
|---|---|---|---|
| Language onboarding (`en` / `hi`) | Offline | Pass | Switched between English & Hindi (`हिन्दी`); full localized Home, Hub, Grievance, Ask AI & Field UI verified |
| Guest browse-only guard | Offline | Pass | Guest mode allowed Hub/AI browsing and blocked complaint filing with "Switch to Resident Profile" action |
| Offline Resident profile + Consent | Offline | Pass | Registered `@sita_device` locally in Room v8 without Aadhaar or backend |
| Offline grievance + read-back | Offline | Pass | Created `WATER` ticket with mandatory Read-Back Confirmation; queued encrypted in Room + `OutboxDao` |
| Force-stop persistence | Offline | Pass | Killed process (`am force-stop`); relaunched cleanly (`1778 ms`), Keystore/SQLCipher unlocked active profile + saved complaint |
| Invalid PIN error (`401`) | Live backend | Pass | Wrong PIN (`9999`) returned `401 Unauthorized` and displayed `"Invalid username or PIN for this Gram Panchayat."` |
| Live Sign-In & Tenant selector (`/v1/tenants`, `/v1/auth/login`, `/v1/me`) | Live backend | Pass | `"Change GP"` appeared dynamically; `sita_devi` (`1234`) signed in (`200 OK`) and hydrated `सीता देवी (Sita Devi)` |
| Panchayat Hub live sync & feeds | Live backend | Pass | Fetched Rampur GP notices, IMD Weather (`26.4 °C`), Agmarknet Mandi (`Wheat ₹2350`, `Paddy ₹2215`, `Mustard ₹5650`), Directory & Works; ticking `"Last synced: Just now"` -> `"2 min ago"` |
| Offline-queued -> Online sync | Live backend | Pass | Both `@sita_device` offline ticket and online complaint synced via `OutboxSyncWorker` (`POST /v1/grievances 201 Created`) to `GS-2026-741571D5` and `GS-2026-F5469ADE` (`✓ Server Acknowledged`) |
| Live tracking timeline | Live backend | Pass | `GET /v1/grievances/track/GS-2026-F5469ADE` (`200 OK`) displayed `SUBMITTED` timestamp & feedback form |
| Ask AI RAG + citations + offline/safety | Live AI + Offline | Pass | Handpump query returned 72-hour SLA with JJM citation; `"pesticide"` query triggered `chemical_pesticide` safety refusal + Helpline `1916`; offline returned human-desk escalation card |
| Field Worker RBAC (`sunita_field`) | Live backend | Pass | Signing in as `sunita_field` (`3456`) dynamically revealed the 5th `Field` bottom tab and synced `Ward 2 Handpump Chlorine Check` (`GET /v1/inspections/tasks 200 OK`) |

## 3. Defects Discovered & Fixed During Device Testing
1. **Debug vs Release Gradle API URL conflict (`android/app/build.gradle.kts`):** Separated `-PGRAMSETU_DEBUG_API_BASE_URL` for `debug` so USB localhost builds do not violate `release` HTTPS `require(...)`.
2. **Offline profile Ask AI token gap (`RoomActiveBearerTokenProvider.kt`):** Active offline-registered profiles without stored JWTs now fall back to `/v1/auth/guest` so Ask AI works online before full login.
3. **Raw socket errors leaked to UI (`ProblemDetailDto.kt` & `core/data`):** Added `ProblemDetailParser.formatNetworkError` to show `"Server unreachable — showing device data."` instead of `"unexpected end of stream on http://localhost:8000/..."`.
4. **UI clipping/clutter fixes:** `Panchayat Hub` title wrapped cleanly (`titleLarge`, `maxLines = 2`), grievance tracking tab shortened to `"Track & History"`, raw `(3625 MB)` RAM count removed from villager-facing speech status, and deprecated `Icons.Filled.List` updated to `Icons.AutoMirrored.Filled.List`.
5. **Backend integration bugs fixed & verified (`52/52` pytest):** Fixed `AuditLog.entity_id=None` `IntegrityError` in `backend/app/repositories/media_repo.py` and `MediaAsset.checksum` field name in `backend/tests/test_idempotency_and_sync.py`.

## 4. Remaining Non-Blocking Observations
- Realme ColorOS restricts non-root `adb shell pm clear` (`SecurityException: CLEAR_APP_USER_DATA`), which is OS-enforced on stock devices.
- Launcher uses the default Android vector mipmap icon (branded launcher icon deferred to Phase 9 release polish `T-091`).
- `FieldViewModel.refreshTasks()` status banner `"Synced 1 field task(s)."` is still hardcoded English when the device locale is switched to Hindi.
