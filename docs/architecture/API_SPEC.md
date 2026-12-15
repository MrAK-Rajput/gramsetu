# API Specification (v0.2 outline)

Base path `/v1`. JSON over HTTPS. Auth: OAuth2/JWT bearer (including browse-only anonymous guest tokens scoped to a selected `tenant_id`). All endpoints are tenant-scoped via the token; roles enforced server-side. Errors use a consistent RFC 9457 / problem-detail shape. When endpoints are implemented, keep this file and the generated OpenAPI in sync. Note: Auth/RBAC design requires human approval before T-012 implementation.

## Conventions
- `Idempotency-Key: <UUIDv7>` header required on all client create/retryable mutation operations (`POST /grievances`, `/inspections/reports`, `/grievances/{id}/reopen`, `/grievances/{id}/feedback`, `/sync/batch`); repeats return the original result (HTTP 200/201 with same body).
- Consistent RFC 9457 problem-detail errors include structured `error_code` tokens mapped client-side to localized EN/HI messages; timestamps are ISO-8601 UTC (`formatted cleanly for users in UI`), IDs UUID + human-readable `tracking_id`.
- Pagination: list endpoints (`GET /v1/grievances`) support `limit` + `offset` returning `{ items, total, limit, offset, has_more, next_offset }` in addition to cursor-based delta sync (`GET /v1/sync/changes?resource=...&cursor=...`) for `notices`, `directory`, `works`, `schemes`, `feeds`, `grievances`, `inspection_tasks`.

## Endpoints
| Area | Method + path | Roles | Notes |
|---|---|---|---|
| Auth | POST `/auth/register`, `/auth/login`, `/auth/refresh`, `/auth/guest` | public | `username + PIN` (phone optional, no Aadhaar/SMS OTP); `/auth/guest` issues read-only tenant-scoped token for selected GP |
| Tenants | GET `/tenants` | public | Lists seeded/available Gram Panchayats for offline/first-run GP selection |
| Profile | GET/PATCH/DELETE `/me` | resident+ | Exclude `guest`; `DELETE /me` anonymizes PII, revokes credentials, and purges unreferenced user `MediaAsset` DB rows & object-storage blobs (DPDP erasure) |
| Consent | POST `/consent/{id}/withdraw` | owner, operator, admin | Audit-logged DPDP consent withdrawal |
| Notices | GET `/notices`, GET `/notices/{id}` | any (incl. guest) | Excludes expired; accepts optional `?lang=hi|en` returning matching localized `title`/`body` plus `title_en`, `title_hi`, `body_en`, `body_hi`; returns `audio_asset_id` & presigned `audio_url` if present |
| Notices (admin) | POST/PATCH/DELETE `/admin/notices`, POST `/admin/notices/expire-stale` | official, admin | Audit-logged; optional uploaded audio or non-blocking server TTS generation via AI adapter |
| Directory & Feeds | GET `/directory`, `/works`, `/charter`, `/feeds/weather`, `/feeds/mandi`, `/feeds/portals`; POST `/admin/feeds/refresh` | any (incl. guest); refresh official+ | Cached public datasets (IMD, Agmarknet) + official read-only portal deep-links; unconfigured/failed weather & mandi adapters return honest `is_fallback: true` / `stale: true` with empty data (`temperature_c: null`, `commodities: []`) instead of fabricated numbers |
| Schemes | GET `/schemes`, `/schemes/{id}` | any (incl. guest) | Verified metadata + document links |
| Grievances | POST `/grievances` | resident, sahayak | Idempotent; returns UUID + human-readable `tracking_id`; accepts optional `operator_id`, `consent_log_id`, `audio_asset_id`, and `media_asset_ids` (up to 5 uploaded photos/files) |
| | GET `/grievances`, `/grievances/{id}`, `/grievances/{id}/events` | owner, sahayak (own assisted), official, admin | Supports `sort=priority_sla|newest`; plus public `GET /grievances/track/{tracking_id}` returning status timeline without PII *(for assisted beneficiaries)* |
| | POST `/grievances/{id}/reopen`, `/feedback`, `/verify` | owner, sahayak (with consent) | Idempotent; `reopen` returns ticket to queue; `verify` closes `RESOLVED` → `VERIFIED_CLOSED` |
| | POST `/admin/grievances/{id}/assign`, `/status`, `/retriage` | official, admin | Audit-logged workflow & manual override (`assignee_id`, `department_id`, `priority`, `sla_due_at`) capturing `ai_feedback_event`, plus on-demand AI re-triage |
| | POST `/admin/sla/check-breaches` | official, admin | Evaluates overdue active grievances (`sla_due_at < now()`), logs `SLA_BREACHED` timeline event, escalates priority |
| | GET `/admin/departments`, POST `/admin/departments`, GET `/admin/users/assignable` | official, admin | Manage tenant routing departments and list active `FIELD_WORKER`/`official` assignees with open ticket load |
| | POST `/grievances/duplicate-check` | resident, sahayak, official, admin | PostGIS `ST_DWithin` radius + time window + text similarity (`text_only` fallback without GPS; `pgvector` wired in Phase 6) |
| | POST `/grievances/classify` | resident, sahayak, field_worker, official, admin | Deterministic Phase 5 Hindi/English category & department routing preview |
| Media | POST `/media/upload-url`, POST `/admin/media/cleanup-orphans` | resident, sahayak, field_worker, official, admin (cleanup: official, admin) | Presigned upload with MIME/size caps; TTL cleanup of unreferenced uploads |
| Sync | POST `/sync/batch`, GET `/sync/changes` | resident+ (GET changes also guest for public resources) | See SYNC_PROTOCOL.md |
| Inspections | GET `/inspections/tasks`, POST `/inspections/reports` | field_worker | Idempotent report submission |
| | POST `/admin/inspection-tasks` | official, admin | Create/assign field inspection tasks |
| Assistant | POST `/assistant/query` | any (incl. guest) | Proxies to AI service; returns answer + citations or escalation |
| Voice | POST `/assistant/transcribe` | resident+ | Audio → text (2 GB device fallback) |
| Admin | GET `/admin/metrics`, GET `/admin/documents`, POST `/admin/documents`, POST `/admin/documents/upload`, POST `/admin/documents/{id}/verify`, POST `/admin/rag/sync` | official, verifier, admin | `GET /admin/documents` lists corpus docs + chunk counts; PDF upload chunks into `scheme_document_chunk`; `verify` (`verifier`/`admin`) updates status and syncs `ai-service` RAG index |
| Health | GET `/healthz`, `/readyz` | public | |

## RBAC Role Matrix (summary)
- `guest`: read-only public GP hub (`notices`, `directory`, `works`, `charter`, `schemes`, `feeds`) + RAG `/assistant/query`. No writes, no media upload, no grievances.
- `resident`: `guest` permissions + file/track/reopen/feedback own grievances + voice transcription.
- `sahayak`: `resident` permissions + file/view assisted grievances with logged beneficiary consent (`operator_id` + `consent_log_id`).
- `field_worker`: view assigned `inspection_tasks`, submit offline `inspection_reports` + media, plus `resident` read access.
- `official`: manage GP notices, works, grievances (assign/status), inspection tasks, view GP metrics.
- `verifier`: approve/retire `scheme_document` entries for the RAG corpus.
- `admin`: GP-scoped administrative control (user role assignment, all `official` + `verifier` actions). Cross-tenant access is denied for all roles.

## Assistant response shape
`{ answer, language, citations: [{doc_id, title, url, published_at, verified_at, passage_ref}], confidence, escalation: {needed, contact} }` — if no grounded source exists: `answer = null`, `escalation.needed = true`.
