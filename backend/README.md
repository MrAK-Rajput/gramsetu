# backend
FastAPI modular monolith: auth, RBAC, tenant isolation, notices, grievances, sync, media, assistant proxy.

**Status:** Scaffolded (`T-011`).

## Commands
```bash
cd backend
uv sync
uv run fastapi dev
uv run pytest -v
uv run ruff check . && uv run mypy .
```
Endpoints: `/v1/healthz`, `/v1/readyz` (more endpoints added in `T-012`+ per `docs/architecture/API_SPEC.md`).
