# Tasks
Statuses: TODO · IN PROGRESS · BLOCKED · REVIEW · DONE. Take the top unblocked TODO unless a human assigns one. Update this file in every PR. IDs are referenced in branches and commits.

## Phase 0 — Bootstrap
- [x] T-000 Repo bootstrap — DONE
- [ ] T-001 Human review of all docs; confirm *(proposed)* items — TODO (human)
- [ ] T-002 Resolve D-001…D-008 in `DECISIONS_PENDING.md`; write resulting ADRs — TODO (human + agent)

## Phase 1 — Backend foundation (US-6.3, FR-6.4/6.5)
- [ ] T-010 `infra/docker-compose.yml` (Postgres+PostGIS, MinIO) + `.env` wiring; update SETUP.md — TODO
- [ ] T-011 Backend scaffold (FastAPI, uv, ruff, mypy, pytest, health endpoints); add backend CI job — TODO (depends T-010)
- [ ] T-012 Auth (OAuth2/JWT), RBAC, tenant isolation dependency + tests — TODO (needs approval: auth)
- [ ] T-013 Core schema + Alembic migrations (tenant, user, notice, grievance, audit, sync_receipt) — TODO (needs approval: schema)

## Phase 2 — Android foundation (US-1.x)
- [ ] T-020 Android scaffold (Compose, MVVM/Clean, Hilt, ktlint/detekt), size budget check; add CI job — TODO
- [ ] T-021 Language-first onboarding + localisation + font subsetting — TODO
- [ ] T-022 Encrypted Room + DataStore + multi-profile PIN switching — TODO
- [ ] T-023 Guest and Sahayak assisted mode + consent capture/log — TODO

## Phase 3 — Sync and outbox (US-2.x)
- [ ] T-030 Outbox entity + WorkManager worker with exponential backoff — TODO
- [ ] T-031 Server idempotent create + `sync_receipt`; replay tests — TODO
- [ ] T-032 Delta sync + freshness timestamps + sync badges UI — TODO
- [ ] T-033 Media compression + presigned upload flow — TODO

## Phase 4 — Panchayat hub (US-3.x)
- [ ] T-040 Notices/directory/charter/works backend + expiry — TODO
- [ ] T-041 Android notice board + audio notices/TTS read-aloud — TODO
- [ ] T-042 Seed data (synthetic) in `data/seed/` — TODO

## Phase 5 — Grievance system (US-4.x)
- [ ] T-050 Grievance API (create idempotent, list, events, assign, reopen, feedback) — TODO
- [ ] T-051 Android grievance flow: voice/text/photo/location, read-back, tracking timeline — TODO
- [ ] T-052 Classifier + deterministic rule fallback — TODO
- [ ] T-053 Duplicate detection (PostGIS radius + cosine) — TODO
- [ ] T-054 Status workflow, audit events, citizen verification — TODO

## Phase 6 — AI service and RAG (US-5.x)
- [ ] T-060 AI service scaffold + contract with backend — TODO
- [ ] T-061 BHASHINI ASR/TTS/NMT adapter with PII scrubbing — TODO
- [ ] T-062 Corpus ingest, embeddings, retrieval, grounded answers with citations (pilot sector) — TODO (needs ADRs: embedding, vector store, LLM, pilot sector)
- [ ] T-063 Assistant endpoint + Android push-to-talk UI + escalation UX — TODO
- [ ] T-064 Golden sets + evaluation harness; log results — TODO
- [ ] T-065 Hardware-tiered on-device ASR/TTS (mid-range) + fallback for 2 GB — TODO

## Phase 7 — Web console and field mode (US-6.x)
- [ ] T-070 Web admin scaffold + auth; add CI job — TODO
- [ ] T-071 Grievance dashboard, assignment, metrics — TODO
- [ ] T-072 Notice publishing + corpus verification workflow — TODO
- [ ] T-073 Field worker offline inspection tasks/evidence — TODO

## Phase 8 — Evaluation and hardening
- [ ] T-080 Performance on 2 GB device (APK, cold start, memory/battery) — TODO
- [ ] T-081 Usability study with first-time/low-literacy users — TODO
- [ ] T-082 Security/privacy audit (`.agents/workflows/audit.md`) — TODO

## Phase 9 — Demo and release
- [ ] T-090 Demo script, project report assets — TODO
- [ ] T-091 Release candidate v0.x — TODO

## Ideas / Parking lot
(Agents: add out-of-scope ideas here; do not implement.)
