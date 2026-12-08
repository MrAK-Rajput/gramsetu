# Coding Standards
## General
Small, single-purpose functions; explicit naming; no dead/commented-out code; TODOs reference a task ID; handle errors explicitly; no PII in logs.
## Kotlin (Android)
MVVM + Clean Architecture (presentation → domain → data); repositories wrap Room and network; UI state as immutable data classes with unidirectional flow; coroutines + Flow; no business logic in Composables; strings in resources; ktlint + detekt.
## Python (backend, ai-service)
Type hints everywhere; Pydantic models at boundaries; async SQLAlchemy; routers thin, services hold logic, repositories hold queries; dependency-injected auth/tenant context; ruff + mypy; pytest.
## TypeScript (web-admin)
Strict mode; typed API client generated/validated against `API_SPEC.md`; ESLint + Prettier; accessible components.
## Database
Alembic migrations (reviewed by a human); never edit applied migrations; Room migrations never destructive.
## API
Versioned `/v1`; consistent error shape; idempotency on creates; pagination by cursor.
## Documentation
Public functions documented; update docs per `.agents/rules/docs-update.md`.
