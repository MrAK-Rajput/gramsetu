# Supported Toolchain Matrix

Last verified: 2026-12-16. Use this matrix for local development, CI, and container builds. Exact container image references are multi-platform manifest digests, so a rebuild resolves the same image on each supported architecture.

| Area | Pinned baseline | Configuration |
|---|---|---|
| CI runner | Ubuntu 24.04 | `.github/workflows/ci.yml` |
| Backend and AI service | CPython 3.12; uv 0.12.5 | Each service has `.python-version`; CI and Docker use uv 0.12.5 |
| Android | JDK 17 in CI; Gradle 8.12.1 (SHA-256 `8d97a97984f6cbd2b85fe4c60a743440a347544bf18818048e611f5288d46c94`); AGP 8.7.2; Kotlin 2.1.20; KSP1 2.1.20-1.0.32; Hilt 2.57.2; Detekt 1.23.8; Room 2.7.2 | `android/gradle/wrapper/gradle-wrapper.properties` and `android/gradle/libs.versions.toml` |
| Web admin | Node.js 22; pnpm 9.15.4 | `web-admin/.nvmrc` and `web-admin/package.json`; use Corepack |
| Local database | PostgreSQL 16 with PostGIS and pgvector extensions | `infra/postgres/Dockerfile` |
| Docker Compose | Docker Compose v2 | Use the `docker compose` subcommand |

## Compatibility notes

- [Gradle 8.12.1](https://docs.gradle.org/8.12.1/userguide/compatibility.html) supports running on JDK 17 and 21; JDK 17 is the CI baseline. Android Studio's JDK 21 is suitable for local builds. Do not use JDK 25 with this Gradle wrapper; Gradle 9.1 or later is required to run on Java 25.
- [AGP 8.7.2](https://developer.android.com/build/releases/past-releases/agp-8-7-0-release-notes) requires JDK 17 and Gradle 8.9 or later. Kotlin Gradle Plugin 2.1.20's documented [full-support range](https://kotlinlang.org/docs/gradle-configure-project.html#apply-the-plugin) includes Gradle 8.12.1 and AGP 8.7.2. [KSP1 2.1.20-1.0.32](https://github.com/google/ksp/releases/tag/2.1.20-1.0.32) is the Kotlin 2.1.20-compatible processor version used with Hilt 2.57.2.
- Hilt 2.57.2 is pinned consistently across the Android Gradle plugin and compiler. Its published Gradle plugin uses Kotlin 2.2 metadata support, required by the Kotlin 2.1 compiler output used by this project.
- Room 2.7.2 is used consistently for runtime, KTX, compiler, and testing; its minimum SDK is below the project's minSdk 26.
- [Detekt's compatibility table](https://detekt.dev/docs/introduction/compatibility/) records its compile-time plugin baseline; Detekt 1.23.8 and the remaining Android plugins must continue to pass the repository's lint, unit-test, and build checks when this matrix changes.
- Both Python services support Python 3.12 and use the same uv release. Use `uv sync --locked`; do not regenerate lockfiles as part of routine setup.
- Node 22 is the project baseline even though newer Node releases may satisfy Next.js's minimum. Corepack reads `packageManager` and selects pnpm 9.15.4.
- Android's generated `android/local.properties` may point Gradle at an installed SDK. Do not commit machine-specific SDK paths.

## Pinned container images

| Image | Pinned reference |
|---|---|
| Python runtime | `python:3.12-slim@sha256:5b5fe805d367f8f5a359ded6ab2652b7f9a206453ee6ee789c0045ba6ec15016` |
| uv build tool | `ghcr.io/astral-sh/uv:0.12.5@sha256:e85be844203885286c60ffad8a858d48afb6c5a5c237ca0e67f12e74b8f174b1` |
| Node runtime | `node:22-alpine@sha256:c6834eda01ece9cb38a4d7fac12d334f212bc6361196d8f2346a79ee2b8677bf` |
| PostgreSQL runtime | `postgres:16@sha256:dd87c419ad69e8562b03fd781b009f1c3c8bc23e01aa3b95621b7397385691f8` |
| MinIO | `cgr.dev/chainguard/minio:latest@sha256:28f164c066f5ed71e8735361910308da83c38782dd239e9a1218f515063a4f9c` |
| MinIO client | `cgr.dev/chainguard/minio-client:latest@sha256:22eb4134f7aeea47620be87eb369e39734a19aa4bd7914d58391e70c7b483dd0` |
| Caddy | `caddy:2-alpine@sha256:003a97808e781aa9f7e75cc2f43d34d461099031faf5e20faefb9f61126836f0` |

The human-readable tags are retained, but the digest locks the actual image. Refresh digests deliberately: inspect the top-level manifest with `docker buildx imagetools inspect <image:tag>`, update every matching reference, then validate Compose and rebuild affected services. The PostgreSQL Dockerfile installs PostGIS and pgvector from the PostgreSQL 16-compatible distro packages; those package patch releases follow the configured Debian security repository.

## Local checks

- Python: `uv --version`, `uv python find 3.12`, then run each service's documented `uv sync --locked`.
- Web admin: `node --version`, `corepack pnpm --version` (run from `web-admin/`), then use `corepack pnpm` for package commands.
- Android: use JDK 17 for CI parity or Android Studio's JDK 21 locally; confirm `java -version` before invoking the wrapper. On Windows, run `.\gradlew.bat` from `android/`.
- Containers: `docker compose --env-file .env.example -f infra/docker-compose.yml config`.

For setup steps and module commands, see [Developer Setup](./SETUP.md). For findings and validation evidence from the compatibility audit, see [Toolchain Compatibility Audit](../audit/TOOLCHAIN_COMPATIBILITY_2026-12-16.md).
