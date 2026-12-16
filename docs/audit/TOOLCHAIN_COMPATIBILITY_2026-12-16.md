# Toolchain Compatibility Audit — 2026-12-16

## Scope

Reviewed and aligned the Android build, CI runner, Python services, web-admin, and Docker image references. No database schema, API, authentication, RBAC, or sync-protocol behavior was changed. The Sahayak consent checkbox now has a single accessible toggle action; the explicit consent requirement is unchanged.

## Findings and remediation

| Area | Finding | Change |
|---|---|---|
| Android local runtime | Gradle 8.11.1 was invoked with system Java 25.0.3 and failed. The first Gradle 8.12.1 download timed out with the wrapper's 10-second network timeout. Android Studio's JDK 21 and the configured API 35 SDK are available. | Documented JDK 17 as the CI baseline and JDK 21 for local use, added the official Gradle distribution checksum, and raised the wrapper download timeout to 120 seconds. A clean-cache Gradle 8.12.1 wrapper download and build completed successfully with Android Studio JDK 21. |
| Android plugins | AGP 8.7.3 / Kotlin 2.0.21 / Gradle 8.11.1 did not form a fully supported Kotlin Gradle Plugin matrix. Kotlin 2.1.21 + KSP2 failed Hilt processing; Kotlin 2.1.20 + KSP1 processed symbols but Hilt 2.52 could not read Kotlin 2.1 metadata. | Aligned AGP 8.7.2, Gradle 8.12.1, Kotlin 2.1.20, KSP1 2.1.20-1.0.32, Hilt 2.57.2, and Detekt 1.23.8. The Kotlin 2.1.20 compatibility table includes the selected Gradle and AGP versions; AGP 8.7.2 requires JDK 17 and Gradle 8.9 or later. |
| Android annotation processors | Room 2.6.1 failed with `unexpected jvm signature V` under the selected Kotlin/KSP compiler; Hilt aggregation also could not resolve external types in public provider signatures. | Updated the existing Room artifacts consistently to 2.7.2 and exposed Retrofit, kotlinx-serialization JSON, and OkHttp as API dependencies where public Hilt modules use those types. |
| Android UI validation | Full Robolectric checks exposed a consent checkbox with overlapping click semantics and viewport-sensitive assertions/interactions in the showcase tests. | Made the consent row a single accessible toggle and updated the Compose tests to scroll both tab controls and off-screen content into view before interacting or asserting; the existing consent gate remains required. |
| Python services | Both lockfiles support Python 3.12; backend had a `.python-version`, but AI service did not. CI left Python and uv implicit; Docker used uv 0.6.14 while local uv was 0.12.5. | Pinned both services to Python 3.12 and uv 0.12.5 in CI and container builds. Both lockfiles were checked with uv 0.12.5 before building images. |
| Web admin | CI and Docker used Node 22 + pnpm 9.15.4. The package declared pnpm but did not express the Node baseline; local global Node/pnpm differed. | Added Node 22 metadata and `.nvmrc`; documented Corepack use. CI/Docker continue using Node 22 and pnpm 9.15.4. |
| CI runner | `ubuntu-latest` allowed the runner OS image to drift. | Pinned CI jobs to `ubuntu-24.04`. Python and uv are explicit in both Python jobs. |
| Docker images | Runtime tags included mutable `latest`, floating major/minor tags, and uv 0.6.14. | Pinned Python, uv, Node, PostgreSQL, MinIO, MinIO client, and Caddy references to the multi-platform manifest digests recorded in the [toolchain matrix](../dev/TOOLCHAIN_MATRIX.md). |
| Android source validation | The first full build exposed a missing Material 3 `Icon` import in `Headers.kt`; it was independent of the toolchain versions but blocked build validation. | Added the missing import; no UI behavior changed. |

## Version compatibility evidence

- Gradle 8.12.1 supports running on Java 17 and 21. Java 25 requires Gradle 9.1 or later.
- AGP 8.7.2 requires JDK 17 and Gradle 8.9 or later.
- Kotlin Gradle Plugin 2.1.20's documented full-support range includes Gradle 8.12.1 and AGP 8.7.2.
- KSP1 2.1.20-1.0.32 matches the Kotlin 2.1.20 compiler line. Hilt 2.57.2 supersedes the prior 2.52 plugin/compiler pair to read Kotlin 2.1 metadata.
- Room 2.7.2 replaces Room 2.6.1, whose KSP processor failed on the existing DAO definitions during the compatibility build.
- Python 3.12 and uv 0.12.5 accept both existing lockfiles with `uv sync --locked --dry-run`.
- The package metadata, CI, Dockerfiles, and image digests are summarized in [TOOLCHAIN_MATRIX.md](../dev/TOOLCHAIN_MATRIX.md).

## Validation results

| Command/check | Result |
|---|---|
| `uv sync --locked --dry-run` in `backend/` | Passed; checked 82 packages with no lockfile changes |
| `uv sync --locked --dry-run` in `ai-service/` | Passed; checked 89 packages with no lockfile changes |
| Backend `uv run --locked ruff check .` and `uv run --locked mypy .` | Passed |
| Backend `uv run --locked pytest -v` with disposable Postgres/PostGIS/pgvector, MinIO, and AI-service fixtures | Passed; 67 tests |
| AI-service `uv run --locked ruff check .`, `uv run --locked mypy .`, `uv run --locked pytest -v`, and `uv run --locked python -m app.eval.run_eval` | Passed; 12 tests and offline golden evaluation quality gates |
| `corepack pnpm --version` in `web-admin/` | Passed; selected pnpm 9.15.4 |
| Web-admin `corepack pnpm lint`, `corepack pnpm test`, and `corepack pnpm build` | Passed; 5 tests and production build (local Node 24); the Node 22 Docker build also passed |
| Gradle wrapper `help`, `:app:kspDebugKotlin`, and `:app:assembleDebug` using Android Studio JDK 21 and isolated Gradle user home | Passed on Gradle 8.12.1; Hilt aggregation and debug APK assembly completed |
| Android `.\gradlew.bat ktlintCheck detekt testDebugUnitTest checkDebugApkSize assembleRelease checkReleaseApkSize --no-daemon` using Android Studio JDK 21 | Passed; tests, lint, Detekt, debug/release builds and APK budgets all passed |
| Debug APK size gate | Passed: arm64-v8a 18.59 MB, armeabi-v7a 16.91 MB, x86_64 19.14 MB (each below 30 MB) |
| Release APK size gate | Passed: arm64-v8a 7.88 MB, armeabi-v7a 6.20 MB, x86_64 8.43 MB (each below 30 MB) |
| `docker compose --env-file .env.example -f infra/docker-compose.yml config --quiet` and production Compose config check | Passed |
| Docker builds for backend, AI service, web-admin, and PostgreSQL images | Passed |
| Remote GitHub Actions for PR #8 | Initial docs-structure, secrets-scan, and Android-change checks passed; backend, web-admin, AI-service, and Android checks had not yet reported at the time of this update |
| Vulnerability scan of updated dependency versions | Not assessed in T-093 |

## Remaining boundaries

- JDK 17 is configured for CI but is not installed on this workstation; local Android validation used Android Studio JDK 21. Remote GitHub Actions results are not represented by the local checks above.
- Debian PostGIS/pgvector package patch versions are resolved from the PostgreSQL 16-compatible distro repository during image builds; the PostgreSQL base image itself is digest-pinned.
- Compatibility review is not a vulnerability scan. Updated dependency rows are marked as not assessed in the dependency audit.
