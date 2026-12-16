# Tasks
Statuses: TODO · IN PROGRESS · BLOCKED · REVIEW · DONE. Take the top unblocked TODO unless a human assigns one. Update this file in every PR. IDs are referenced in branches and commits.

## Phase 0 — Bootstrap
- [x] T-000 Repo bootstrap — DONE
- [x] T-001 Human review of all docs; confirm *(proposed)* items — DONE
- [x] T-002 Resolve D-001…D-013 in `DECISIONS_PENDING.md`; write resulting ADRs — DONE (ADRs 0007–0010 Proposed; awaiting PR `Accepted` sign-off)

## Phase 1 — Backend foundation (US-6.3, FR-6.4/6.5)
- [x] T-010 `infra/docker-compose.yml` (Postgres+PostGIS+pgvector, MinIO) + `.env` wiring; update SETUP.md — DONE (verified live: `postgis 3.7.0`, `vector 0.8.7`, `gramsetu-media` bucket)
- [x] T-011 Backend scaffold (FastAPI, uv, ruff, mypy, pytest, health endpoints); add backend CI job — DONE
- [x] T-012 Auth (OAuth2/JWT, username+PIN, guest, RBAC), tenant isolation dependency + tests — DONE
- [x] T-013 Core schema + Alembic migrations (tenant, user, notice, grievance, audit, sync_receipt) — DONE

## Phase 2 — Android foundation (US-1.x)
- [x] T-020 Android scaffold (Compose, MVVM/Clean, Hilt, `kotlinx-serialization`, ktlint/detekt), size budget check; add CI job — DONE (debug APK 10.64 MB < 30 MB)
- [x] T-021 Language-first onboarding + localisation + font subsetting — DONE (APK 11.23 MB < 30 MB)
- [x] T-022 Encrypted Room + DataStore + multi-profile PIN switching — DONE (`arm64-v8a` 16.93 MB < 30 MB)
- [x] T-023 Guest and Sahayak assisted mode + consent capture/log — DONE (Room v1→v2 migration tested; `arm64-v8a` 17.08 MB < 30 MB)

## Phase 3 — Sync and outbox (US-2.x)
- [x] T-030 Outbox entity + WorkManager worker with exponential backoff — DONE
- [x] T-031 Server idempotent create + `sync_receipt`; replay tests — DONE
- [x] T-032 Delta sync + freshness timestamps + sync badges UI — DONE
- [x] T-033 Media compression + presigned upload flow — DONE

## Phase 4 — Panchayat hub (US-3.x)
- [x] T-040 Notices/directory/charter/works + IMD weather/Agmarknet/portal adapters backend + expiry + server TTS hook — DONE
- [x] T-041 Android notice board + audio notices/TTS read-aloud + weather/mandi/portal cards — DONE
- [x] T-042 Seed data (2 synthetic Gram Panchayats, Hindi + English) in `data/seed/` — DONE

## Phase 5 — Grievance system (US-4.x)
- [x] T-050 Grievance API (create idempotent with tracking_id, list, events, assign, reopen, feedback) — DONE
- [x] T-051 Android grievance flow: voice/text/photo/location, read-back, tracking timeline — DONE
- [x] T-052 Deterministic rule-based classifier (Phase 5 baseline; ML classifier wired in Phase 6) — DONE
- [x] T-053 Duplicate detection (Phase 5 PostGIS radius + time window; `pgvector` cosine wired in Phase 6) — DONE
- [x] T-054 Status workflow, audit events, citizen verification — DONE

## Phase 6 — AI service and RAG (US-5.x)
- [x] T-060 AI service scaffold + contract with backend; wire Phase 5 ML classifier + `pgvector` embeddings — DONE
- [x] T-061 Speech adapter (Google Gemini ASR/TTS/translation + local fallback) with PII scrubbing — DONE
- [x] T-062 Corpus ingest, Gemini embeddings (TF-IDF/MiniLM fallback), FAISS RAG, Gemini grounded answers with citations (Water & Sanitation) — DONE
- [x] T-065 Hardware-tiered on-device ASR/TTS (≥3 GB RAM) + recorded-audio cloud fallback for 2 GB — DONE
- [x] T-063 Assistant endpoint + Android push-to-talk UI + escalation UX (depends T-061, T-062, T-065) — DONE
- [x] T-064 Golden sets + evaluation harness; log results — DONE

## Phase 7 — Web console and field mode (US-6.x)
- [x] T-070 Web admin scaffold + auth; add CI job — DONE
- [x] T-071 Grievance dashboard, assignment, metrics — DONE
- [x] T-072 Notice publishing + corpus verification workflow — DONE
- [x] T-073 Field worker offline inspection tasks/evidence — DONE

## Phase 8 — Evaluation and hardening
- [x] T-080 Performance on 2 GB device (APK, cold start, memory/battery) — DONE
- [x] T-081 Usability study with first-time/low-literacy users — DONE
- [x] T-082 Security/privacy audit (`.agents/workflows/audit.md`) — DONE

### Audit follow-ups (opened by T-082; pre-release gate)
- [x] T-083 Encrypt `EncryptedTokenStore` with Keystore AES-GCM & fail closed on non-debug missing Keystore — DONE
- [x] T-084 Enforce non-dev AI/MinIO secret validation, Android release HTTPS `network_security_config`, and `web-admin` `postcss`/`vitest` upgrades — DONE
- [x] T-085 Implement DPDP account erasure/consent withdrawal endpoints & orphaned media TTL cleanup job — DONE
- [x] T-086 Align minor `API_SPEC.md`/`DATA_MODEL.md` doc drift (`role` enum note, `GET /admin/documents`, `cached_scheme`) & add `ai-service` CI job — DONE
- [x] T-087 Live-data auth/refresh/Room v8/grievance media wiring, Material 3 `NavigationBar` UI/UX overhaul & `RMX2156` physical device verification — DONE
- [x] T-088 Full-stack stabilisation, P0/P1/P2 logic & Material 3 UI/UX overhaul across Phases 1–5 (`AUDIT.md`) — DONE
- [ ] T-093 Align and verify Python/uv, Android JDK/Gradle, Node/pnpm, CI, and container toolchains — REVIEW (PR #8 open; local and remote CI checks passed; human review pending)

## Phase 9 — Demo and release
- [ ] T-090 Demo script, project report assets — TODO
- [ ] T-091 Release candidate v0.x — TODO
- [ ] T-092 Shared Android Material 3 theme and reusable UI components — REVIEW (Android SDK unavailable for build/tests)
- [x] T-090 Demo script, project report assets — DONE (2026-12-15: report draft and 42-page PDF prepared locally; remote publication is deferred pending privacy review)
- [ ] T-091 Release candidate v0.x — IN PROGRESS
  - Plan: support Supabase Storage's S3 endpoint prefix in the existing SigV4 signer; isolate destructive backend tests and AI tests from deployment environment settings; document a no-card Render + Supabase synthetic-data deployment and step-by-step validation; run backend, AI, web-admin, and Compose checks.
  - Planned files: `.env.example`; backend settings, storage signer, and tests; AI test environment; deployment/setup/environment/operations/testing docs and service READMEs; architecture ADR/state, activity log, handoff, and changelog.
  - Guardrails: no schema/migration, auth/RBAC, sync, CI, or dependency changes; hosted provider configuration and live S3 smoke tests remain unverified until a human-owned demo project is available.
- [ ] T-092 Shared Android Material 3 theme and reusable UI components — REVIEW (SDK-dependent validation completed in T-093; PR review pending)

## Ideas / Parking lot
(Agents: add out-of-scope ideas here; do not implement.)
