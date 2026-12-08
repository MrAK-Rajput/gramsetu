---
name: add-api-endpoint
description: Add a FastAPI endpoint to the GramSetu backend with schema, RBAC, tenant isolation, tests and docs.
---
1. Confirm the endpoint exists in `docs/architecture/API_SPEC.md`; if not, add it there first (and get approval if it changes contracts).
2. Create Pydantic request/response models; keep routers thin, logic in services, DB in repositories.
3. Enforce auth + RBAC dependency and `tenant_id` filtering on every query.
4. For create operations accept an `Idempotency-Key` header and make repeats return the original result.
5. Write pytest tests: happy path, validation error, forbidden role, cross-tenant denial, idempotent replay.
6. Update `API_SPEC.md` and `CHANGELOG.md`.
