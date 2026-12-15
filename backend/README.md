# backend
FastAPI modular monolith: auth, RBAC, tenant isolation, notices, grievances, sync, media, assistant proxy.

**Status:** Phase 1 complete (`T-011`–`T-013`).

## Commands
```bash
cd backend
uv sync
uv run alembic upgrade head
uv run fastapi dev
uv run pytest -v
uv run ruff check . && uv run mypy .
```
Endpoints: `/v1/healthz`, `/v1/readyz`, `/v1/tenants`, `/v1/auth/{register,login,refresh,guest}`, `/v1/me` (more endpoints added in Phase 3+ per `docs/architecture/API_SPEC.md`).
