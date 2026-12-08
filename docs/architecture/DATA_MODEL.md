# Data Model (v0.1, proposed)

Entities derived from the synopsis; column-level details are finalised when migrations are written (update this file in the same PR). All tenant-owned tables carry `tenant_id` (Gram Panchayat). IDs are UUIDs; client-created records use client-generated UUIDv7.

## Server (PostgreSQL + PostGIS)
| Entity | Purpose | Key fields |
|---|---|---|
| gram_panchayat | Tenant | id, name, district, state, languages[], geo boundary |
| user | Account (resident, staff, admin) | id, tenant_id, role, phone (optional), status |
| role / permission | RBAC | role, permissions |
| resident_profile | Lightweight registration | user_id, display_name, language, village/ward |
| consent_log | Granular consent | user_id, beneficiary_id, purpose, mode (voice/visual/text), timestamp, operator_id |
| notice | Notices with expiry | id, tenant_id, category, title, body, audio_asset_id, publish_at, expires_at, status |
| directory_entry | Representatives/facilities | name, role/type, contact, location |
| public_work | Works status | title, status, budget_text, location |
| scheme_document | RAG source metadata | id, title, source_url, publisher, published_at, verified_at, verified_by, language, sector |
| grievance | Complaint | id, client_uuid (idempotency), tenant_id, reporter_id, channel, category, department_id, description, location (geography), status, priority, created_at |
| grievance_event | Timeline | grievance_id, from_status, to_status, actor_id, note, created_at |
| grievance_embedding | Duplicate detection | grievance_id, vector |
| media_asset | Compressed photo/audio | id, owner, object_key, mime, size, checksum |
| department | Routing target | id, tenant_id, name, contact |
| inspection_task / inspection_report | Field mode | assignee, location, checklist, evidence assets, status |
| sync_receipt | Idempotency record | tenant_id, client_uuid, entity_type, server_id, created_at |
| audit_log | Admin/status actions | actor, action, entity, before/after, timestamp |

## Client (Room, encrypted)
| Entity | Notes |
|---|---|
| profile | Per-member, PIN hash (slow KDF), language, role mode |
| cached_notice / cached_directory / cached_work / cached_scheme | With `fetched_at` freshness timestamp |
| grievance_local | `client_uuid`, content, media refs, `sync_status`, `server_tracking_id` |
| inspection_local | Offline evidence capture |
| outbox | Append-only: id, entity_type, entity_uuid, payload, attempts, next_retry_at, state |
| sync_cursor | Last delta sync token per resource |
| consent_local | Pending consent records |

## sync_status values
DRAFT · SAVED_ON_DEVICE ("Saved on Device (Waiting to Sync)") · SYNCING · SERVER_ACKNOWLEDGED · FAILED_RETRY

## Grievance statuses (proposed)
SUBMITTED → ASSIGNED → IN_PROGRESS → RESOLVED → VERIFIED_CLOSED; REOPENED (from RESOLVED/VERIFIED_CLOSED with reason).

## Rules
Never destructive Room migrations; every migration has a test. Postgres migrations require approval (see AGENTS.md). Indexes: GIST on geography, unique `(tenant_id, client_uuid)` on grievances and `sync_receipt`.
