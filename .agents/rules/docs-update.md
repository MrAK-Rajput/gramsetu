# Docs must change with code
| If you change | Update in the same PR |
|---|---|
| REST endpoint, request/response | `docs/architecture/API_SPEC.md` (+ `backend/openapi` when it exists) |
| DB schema / Room entities | `docs/architecture/DATA_MODEL.md` + migration notes |
| Sync / outbox behaviour | `docs/architecture/SYNC_PROTOCOL.md` (+ ADR) |
| AI prompts, thresholds, models | `docs/architecture/AI_DESIGN.md` + `docs/testing/AI_EVALUATION.md` |
| Dependencies | `docs/architecture/TECH_STACK.md` + `docs/audit/DEPENDENCY_AUDIT.md` |
| Env vars | `.env.example` + `docs/dev/ENV_VARS.md` |
| Run/test/lint commands | `AGENTS.md` commands table + `docs/dev/SETUP.md` |
| Scope or priorities | `docs/product/SCOPE.md` / `ROADMAP.md` (human approval required) |
| Any task progress | `docs/agent/PROJECT_STATE.md` + `TASKS.md` |
| User-visible change | `CHANGELOG.md` under Unreleased |
