# AGENTS.md — GramSetu

Read this fully before any task. Keep changes small, tested and documented. When docs and your assumptions conflict, **the docs win**; if the docs are wrong or silent, stop and log a question in `docs/agent/DECISIONS_PENDING.md`.

## Project in one paragraph
GramSetu is an offline-first, multilingual, voice-assisted civic platform for Gram Panchayats: Android client (Kotlin/Compose, encrypted Room, WorkManager outbox), FastAPI + PostgreSQL/PostGIS backend, isolated Python AI service (Google Gemini speech/LLM/embeddings + RAG + classifier), and a Next.js admin console. Target: entry-level Android (2–4 GB RAM). See `README.md` and `docs/product/PRD.md`.

## Read order for every session
1. `docs/agent/PROJECT_STATE.md` — where we are
2. `docs/agent/TASKS.md` — pick the top unblocked task (or the one assigned to you)
3. `docs/agent/HANDOFF.md` — what the previous session left
4. Docs relevant to the task (see "Doc map")
5. `docs/dev/LESSONS.md` — recurring mistakes to avoid

## Doc map
| Need | File |
|---|---|
| Scope / what is MVP | `docs/product/SCOPE.md`, `PRD.md`, `USER_STORIES.md` |
| System design | `docs/architecture/OVERVIEW.md`, `DATA_MODEL.md`, `API_SPEC.md`, `SYNC_PROTOCOL.md`, `AI_DESIGN.md` |
| Allowed tech | `docs/architecture/TECH_STACK.md` |
| Toolchain versions | `docs/dev/TOOLCHAIN_MATRIX.md` |
| Past decisions | `docs/architecture/decisions/` (ADRs) |
| Code standards | `docs/dev/CODING_STANDARDS.md`, `.agents/rules/` |
| Git rules | `docs/git/`, `.agents/rules/git-workflow.md` |
| Testing / done | `docs/testing/TEST_STRATEGY.md`, `DEFINITION_OF_DONE.md` |
| Security / privacy | `docs/audit/THREAT_MODEL.md`, `PRIVACY_AND_DATA.md`, `SECURITY.md` |

## Hard guardrails
- Never commit to `main`. Work on `feature/*`, `fix/*`, `docs/*`, `chore/*` branches; open a PR.
- Never commit secrets, real personal data, `.env`, keystores or model weights. Use `.env.example` and `docs/dev/ENV_VARS.md`.
- Never add a dependency, change `TECH_STACK.md`, alter DB schema/migrations, auth/RBAC, CI, or the sync protocol without an approved ADR or an explicit human instruction.
- Never expand scope beyond `docs/product/SCOPE.md`. Future-scope modules (M7) are out of bounds.
- Never let the AI assistant produce medical diagnoses, chemical/pesticide prescriptions or statutory approvals. RAG answers must carry source citations and verification timestamps, or refuse and escalate.
- Never make a core civic workflow (browse, draft, submit, track grievances) depend on AI availability or live internet.
- Never use destructive commands (force push, `rm -rf` outside build dirs, dropping databases) without explicit approval.
- Do not invent APIs, library functions, endpoints or portal integrations. If unsure, check official docs and cite them in the PR.

## Working agreements
- One logical change per commit, Conventional Commits (`docs/git/COMMIT_CONVENTION.md`).
- Tests with code. A task is done only per `docs/testing/DEFINITION_OF_DONE.md`.
- If behaviour, API, schema or sync changes, update the matching doc **in the same PR** (`.agents/rules/docs-update.md`).
- Record significant decisions as ADRs; record session results in `docs/agent/HANDOFF.md`; log significant agent changes in `docs/audit/AGENT_ACTIVITY_LOG.md`.
- Prefer boring, mature solutions. Optimise for low RAM, small APK (<30 MB base), cold start <3 s.
- Ask when uncertain; do not guess on privacy, safety or scope questions.

## Commands (fill in as modules are scaffolded)
Use the pinned versions in [`docs/dev/TOOLCHAIN_MATRIX.md`](docs/dev/TOOLCHAIN_MATRIX.md); Python syncs must use `uv sync --locked`, and web-admin package commands should run through Corepack.

| Module | Run | Test | Lint |
|---|---|---|---|
| infra | `docker compose --env-file .env -f infra/docker-compose.yml up -d` | `docker compose --env-file .env.example -f infra/docker-compose.yml config` | `docker compose --env-file .env -f infra/docker-compose.yml ps` |
| backend | `uv run fastapi dev` | `uv run pytest` | `uv run ruff check . && uv run mypy .` |
| ai-service | `uv run fastapi dev --port 8001` | `uv run pytest -v` | `uv run ruff check . && uv run mypy .` |
| android | `./gradlew assembleDebug` | `./gradlew test` | `./gradlew ktlintCheck detekt` |
| web-admin | `corepack pnpm dev` | `corepack pnpm test` | `corepack pnpm lint && corepack pnpm build` |
Update this table when a module's real commands are established.

## Workflows
Use `.agents/workflows/`: `start-task`, `finalize-task`, `sync-main`, `handoff`, `new-adr`, `audit`, `release`.
