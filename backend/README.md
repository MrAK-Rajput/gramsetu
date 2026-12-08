# backend
FastAPI modular monolith: auth, RBAC, tenant isolation, notices, grievances, sync, media, assistant proxy.

**Status:** not scaffolded yet (see `docs/agent/TASKS.md`, T-011).
**Rules:** follow `AGENTS.md` and `.agents/rules/`. Do not create code here before the scaffolding task is started. When scaffolded, update `AGENTS.md` commands, `docs/dev/SETUP.md`, `docs/architecture/FOLDER_STRUCTURE.md` and CI.
**Planned stack:** FastAPI, async SQLAlchemy, Pydantic, PostgreSQL + PostGIS, S3-compatible storage.
