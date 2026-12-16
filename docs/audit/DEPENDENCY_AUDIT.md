# Dependency Audit
| Package | Module | Version | License | Purpose | Added in | Approved by | Vulnerability check date |
|---|---|---|---|---|---|---|---|
| fastapi | backend | 0.165.2 (`fastapi[standard]`) | MIT | REST API framework + CLI extras | T-011 / T-091 | @anujp125 (Phase 1 / deploy approval) | 2026-12-15 |
| uvicorn | backend | 0.56.0 | BSD-3-Clause | ASGI server | T-011 | @anujp125 | 2026-12-15 |
| pydantic-settings | backend | 2.16.4 | MIT | Typed env settings | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| sqlalchemy | backend | 2.1.10 | MIT | Async ORM & SQL builder | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| asyncpg | backend | 0.32.0 | Apache-2.0 | Async PostgreSQL driver | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| httpx | backend (dev) | 0.29.0 | BSD-3-Clause | Async test client | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| pytest | backend (dev) | 8.4.2 | MIT | Test runner | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| pytest-asyncio | backend (dev) | 0.26.0 | Apache-2.0 | Async pytest support | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| ruff | backend (dev) | 0.17.6 | MIT | Linter & formatter | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| mypy | backend (dev) | 1.20.2 | MIT | Static type checker | T-011 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| pyjwt | backend | 2.15.1 | MIT | JWT signing and verification | T-012 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| pwdlib | backend | 0.4.2 | MIT | Argon2id PIN hashing (`pwdlib[argon2]`) | T-012 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| alembic | backend | 1.20.1 | MIT | Database schema migrations | T-013 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| geoalchemy2 | backend | 0.21.0 | MIT | PostGIS Geography column support | T-013 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| pgvector | backend | 0.5.1 | MIT | pgvector SQLAlchemy column/cosine support | T-013 | @anujp125 (Phase 1 goal) | 2026-12-09 |
| com.android.application / library (AGP) | android | 8.7.2 | Apache-2.0 | Android Gradle Plugin | T-020 / T-093 | @anujp125 (Phase 2 goal / explicit T-093 approval) | Not assessed in T-093 |
| org.jetbrains.kotlin.* | android | 2.1.20 | Apache-2.0 | Kotlin compiler, Compose & serialization plugins | T-020 / T-093 | @anujp125 (Phase 2 goal / explicit T-093 approval) | Not assessed in T-093 |
| com.google.devtools.ksp | android (build) | 2.1.20-1.0.32 | Apache-2.0 | KSP1 symbol processing, aligned with Kotlin 2.1.20 and Hilt 2.57.2 | T-020 / T-093 | @anujp125 (explicit T-093 approval) | Not assessed in T-093 |
| io.gitlab.arturbosch.detekt | android (dev) | 1.23.8 | Apache-2.0 | Kotlin static analysis | T-020 / T-093 | @anujp125 (explicit T-093 approval) | Not assessed in T-093 |
| Gradle wrapper | android (build) | 8.12.1 | Apache-2.0 | Reproducible Android build runtime; distribution SHA-256 pinned | T-020 / T-093 | @anujp125 (explicit T-093 approval) | Not assessed in T-093 |
| uv | backend + ai-service (build) | 0.12.5 | MIT OR Apache-2.0 | Locked Python dependency installation and execution | T-011 / T-060 / T-093 | @anujp125 (explicit T-093 approval) | Not assessed in T-093 |
| Node.js / pnpm | web-admin (runtime/build) | 22 / 9.15.4 | MIT | Pinned JavaScript runtime and package manager | T-070 / T-093 | @anujp125 (explicit T-093 approval) | Not assessed in T-093 |
| androidx.compose:compose-bom | android | 2024.10.01 | Apache-2.0 | Jetpack Compose Material3 BOM | T-020 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| com.google.dagger:hilt-android | android | 2.57.2 | Apache-2.0 | Dependency injection (KSP) | T-020 / T-093 | @anujp125 (Phase 2 goal / explicit T-093 approval) | Not assessed in T-093 |
| org.jetbrains.kotlinx:kotlinx-serialization-json | android | 1.7.3 | Apache-2.0 | Reflection-free JSON serialization | T-020 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| com.squareup.retrofit2:retrofit | android | 2.11.0 | Apache-2.0 | REST client + kotlinx-serialization converter | T-020 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| com.squareup.okhttp3:okhttp | android | 4.12.0 | Apache-2.0 | HTTP client | T-020 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| org.jlleitschuh.gradle.ktlint | android (dev) | 12.1.2 | MIT | Kotlin formatting/linting | T-020 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| androidx.datastore:datastore-preferences | android | 1.1.1 | Apache-2.0 | Language & onboarding preference persistence | T-021 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| org.robolectric:robolectric | android (test) | 4.13 | MIT | Local Android framework & Compose UI test runner | T-021 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| androidx.test:core-ktx | android (test) | 1.6.1 | Apache-2.0 | Test ApplicationProvider utilities | T-021 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| Noto Sans Devanagari (subset) | android (asset) | 2.004 | SIL OFL 1.1 | 178 KB Devanagari+Latin subsetted font | T-021 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| androidx.room:room-* | android | 2.7.2 | Apache-2.0 | Local SQLite ORM + migrations (KSP) | T-022 / T-093 | @anujp125 (Phase 2 goal / explicit T-093 approval) | Not assessed in T-093 |
| net.zetetic:sqlcipher-android | android | 4.6.1 | BSD-style | Encrypted Room SQLite database | T-022 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| androidx.sqlite:sqlite-ktx | android | 2.4.0 | Apache-2.0 | SQLite SupportSQLiteOpenHelper API | T-022 | @anujp125 (Phase 2 goal) | 2026-12-09 |
| androidx.work:work-runtime-ktx | android | 2.9.1 | Apache-2.0 | Background outbox sync with backoff | T-030 | @anujp125 (Phase 3 goal) | 2026-12-09 |
| androidx.hilt:hilt-work | android | 1.2.0 | Apache-2.0 | Hilt WorkerFactory DI for WorkManager | T-030 | @anujp125 (Phase 3 goal) | 2026-12-09 |
| fastapi / uvicorn / httpx / pydantic-settings | ai-service | 0.166.0 (`fastapi[standard]`) / 0.56.0 / 0.29.0 / 2.16.4 | MIT / BSD-3-Clause | Isolated AI REST API, ASGI server & async provider client | T-060 / T-091 | @anujp125 (Phase 6 / deploy approval) | 2026-12-15 |
| faiss-cpu / numpy | ai-service | 1.16.1 / 2.5.5 | MIT / BSD-3-Clause | Local FAISS vector store & 768-d embedding math (`TECH_STACK.md`, `ADR-0010`) | T-060 | @anujp125 (Phase 6 goal) | 2026-12-15 |
| scikit-learn / scipy | ai-service | 1.9.1 / 1.18.1 | BSD-3-Clause | Bilingual TF-IDF + LogisticRegression NLP grievance classifier (`TECH_STACK.md`) | T-060 | @anujp125 (Phase 6 goal) | 2026-12-15 |
| google-genai | ai-service | >=1.10.0,<2.0.0 | Apache-2.0 | Official Google GenAI SDK (`gemini-3.5-flash-lite`, `gemini-3.8-flash-lite-tts`, `gemini-embedding-001`) | T-088 | @anujp125 | 2026-12-15 |
| pymupdf | ai-service | >=1.25.0,<2.0.0 | AGPL-3.0 (isolated `ai-service` boundary) | PDF text extraction for scheme corpus ingest | T-088 | @anujp125 | 2026-12-15 |
| rank-bm25 | ai-service | >=0.2.2,<1.0.0 | Apache-2.0 | Hybrid BM25 + FAISS lexical+semantic RAG retrieval (`ADR-0012`) | T-088 | @anujp125 | 2026-12-15 |
| next / react / react-dom | web-admin | 15.5.29 / 19.3.1 / 19.3.1 | MIT | Panchayat web admin console framework (`TECH_STACK.md`) | T-070 | @anujp125 (Phase 7 goal) | 2026-12-09 |
| typescript / eslint / eslint-config-next | web-admin (dev) | 5.9.3 / 9.39.5 / 15.5.29 | Apache-2.0 / MIT | Strict TypeScript & Next.js linting (`T-070`) | T-070 | @anujp125 (Phase 7 goal) | 2026-12-09 |
| vitest / @testing-library/react / jsdom | web-admin (test) | 4.1.12 / 16.3.3 / 26.1.0 | MIT | Component/RBAC test suite (`T-070`, upgraded in `T-084` to resolve Vite/Tinypool advisories) | T-070 / T-084 | @anujp125 (Phase 7/8 goal) | 2026-12-13 |
| postcss (pnpm override) | web-admin | >=8.5.34 | MIT | Transitive CSS parser override resolving Next.js `postcss@8.4.31` advisories (`T-084`) | T-084 | @anujp125 (Phase 8 audit follow-ups) | 2026-12-13 |
