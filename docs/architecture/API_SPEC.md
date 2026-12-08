# API Specification (v0.1 outline, proposed)

Base path `/v1`. JSON over HTTPS. Auth: OAuth2/JWT bearer. All endpoints are tenant-scoped via the token; roles enforced server-side. Errors use a consistent problem-detail shape. When endpoints are implemented, keep this file and the generated OpenAPI in sync.

## Conventions
- `Idempotency-Key: <UUIDv7>` header required on all create operations from clients; repeats return the original result (HTTP 200/201 with same body).
- Pagination: cursor-based. Delta sync: `GET /v1/sync/changes?resource=...&cursor=...`.
- Timestamps ISO-8601 UTC. IDs UUID.

## Endpoints
| Area | Method + path | Roles | Notes |
|---|---|---|---|
| Auth | POST `/auth/register`, `/auth/login`, `/auth/refresh` | public/any | Lightweight registration; no mandatory Aadhaar |
| Profile | GET/PATCH `/me` | any | |
| Notices | GET `/notices`, GET `/notices/{id}` | any | Excludes expired; supports delta |
| Notices (admin) | POST/PATCH/DELETE `/admin/notices` | official | Audit-logged |
| Directory | GET `/directory`, `/works`, `/charter` | any | |
| Schemes | GET `/schemes`, `/schemes/{id}` | any | Metadata + document links |
| Grievances | POST `/grievances` | resident, sahayak | Idempotent; returns tracking ID |
| | GET `/grievances`, `/grievances/{id}`, `/grievances/{id}/events` | owner/official | |
| | POST `/grievances/{id}/reopen`, `/feedback` | owner | |
| | POST `/admin/grievances/{id}/assign`, `/status` | official | Audit-logged |
| | POST `/grievances/duplicate-check` | resident | Returns likely duplicates |
| Media | POST `/media/upload-url` | any | Presigned upload to object storage |
| Sync | POST `/sync/batch` (optional), GET `/sync/changes` | any | See SYNC_PROTOCOL.md |
| Inspections | GET `/inspections/tasks`, POST `/inspections/reports` | field worker | Idempotent |
| Assistant | POST `/assistant/query` | any | Proxies to AI service; returns answer + citations or escalation |
| Voice | POST `/assistant/transcribe` | any | Audio → text (fallback tier) |
| Admin | GET `/admin/metrics`, POST `/admin/documents` (+ verify) | official/verifier | RAG corpus approval |
| Health | GET `/healthz`, `/readyz` | public | |

## Assistant response shape (proposed)
`{ answer, language, citations: [{doc_id, title, url, published_at, verified_at, passage_ref}], confidence, escalation: {needed, contact} }` — if no grounded source exists: `answer = null`, `escalation.needed = true`.
