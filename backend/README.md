# Backend
FastAPI modular monolith: authentication, RBAC, tenant isolation, notices, grievances, sync, media, and assistant proxy.

## Local commands
```bash
cd backend
uv sync --locked
uv run alembic upgrade head
uv run fastapi dev
uv run pytest -v
uv run ruff check . && uv run mypy .
```

Use CPython 3.12 and uv 0.12.5 as pinned in `.python-version` and the [toolchain matrix](../docs/dev/TOOLCHAIN_MATRIX.md). Keep dependency installation locked with `uv sync --locked`.

Integration tests use a local PostgreSQL/PostGIS/pgvector database and truncate its tables. They refuse non-local database hosts; use `TEST_DATABASE_URL` for a disposable local test database and never use a hosted URL for pytest.

For the hosted demo environment variables, Supabase connection configuration, Render start command, and smoke-test steps, see [Deployment Guide](../docs/dev/DEPLOYMENT.md).

Health endpoints: `/v1/healthz` (liveness) and `/v1/readyz` (database readiness). API contract: [`API_SPEC.md`](../docs/architecture/API_SPEC.md).
