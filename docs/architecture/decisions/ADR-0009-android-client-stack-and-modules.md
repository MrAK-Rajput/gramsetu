# ADR-0009: Android Client Tech Stack, Module Structure, and MapLibre Tiles
- **Status:** Proposed
- **Date:** 2026-12-09
- **Deciders:** `@anujp125` (options selected in T-002; awaiting PR `Accepted` sign-off)

## Context
`TECH_STACK.md` and `FOLDER_STRUCTURE.md` left several Android client choices marked *(proposed)* or "to be decided by ADR": Room encryption library, dependency injection, JSON serialization for Retrofit, Gradle module layout, and MapLibre tile strategy, as well as backend/web tooling (`Alembic`, `uv`, `pnpm`).

## Options considered
1. **Android stack A:** `SQLCipher` + `Hilt` + `kotlinx-serialization` + `MapLibre` online OSM tiles with local disk/HTTP cache; Gradle modules `app/`, `core/`, `feature-*`.
2. **Android stack B:** `Moshi` + pre-bundled/custom offline `MBTiles` server (larger APK/download footprint).

## Decision
Confirm all *(proposed)* stack choices and lock in the following defaults:
- **Android persistence & DI:** Room encrypted via **SQLCipher** (key wrapped in Android Keystore) + **Hilt** for dependency injection.
- **Networking & serialization:** Retrofit + OkHttp + **`kotlinx-serialization`** (reflection-free, smaller APK/method count than Moshi/Gson).
- **Maps:** **MapLibre / OpenStreetMap** using **online OSM tiles with local caching** (gracefully degrading to coordinate/ward text + cached tiles when offline) to avoid bundling heavy map packs in the <30 MB base APK.
- **Gradle modules:** Clean modular split: `:app` (shell, navigation, DI graph), `:core:ui`, `:core:data` (Room, outbox, WorkManager, Retrofit), `:core:domain`, `:core:ai` (hardware-tiered speech/intent), plus feature modules (`:feature:onboarding`, `:feature:hub`, `:feature:grievance`, `:feature:assistant`, `:feature:field`).
- **Backend / Web tooling confirmed:** `Alembic` + `uv` (`backend`, `ai-service`) and `pnpm` (`web-admin`).

## Consequences
- **Positive:** Reflection-free `kotlinx-serialization` and online-cached MapLibre tiles help keep the base APK well under 30 MB and reduce cold-start overhead on 2 GB devices; clean Gradle boundaries prevent AI/UI coupling.
- **Negative / Risks:** SQLCipher native `.so` libraries add ~4–6 MB per ABI, requiring ABI splits (`arm64-v8a` / `armeabi-v7a`) or App Bundle verification in `T-020` to stay under the 30 MB base APK cap. Online OSM tiles require fair-use User-Agent compliance and graceful offline UI when uncached.
- **Offline / Privacy impact:** Room/outbox remains encrypted at rest with SQLCipher; MapLibre avoids proprietary telemetry SDKs.
