# Data Model (v0.2)

Entities derived from the synopsis and confirmed in T-001/T-002; column-level details are finalised when migrations are written (update this file in the same PR). All tenant-owned tables carry `tenant_id` (Gram Panchayat). IDs are UUIDs; client-created records use client-generated UUIDv7. Note: Postgres schema/migrations remain subject to human approval before T-013.

## Server (PostgreSQL + PostGIS)
| Entity | Purpose | Key fields |
|---|---|---|
| gram_panchayat | Tenant | id, name, district, state, languages[], geo boundary + optional bounding box (`min_lat`, `max_lat`, `min_lon`, `max_lon`) |
| user | Account (resident, sahayak, field_worker, official, verifier, admin) | id, tenant_id, username, pin_hash (slow KDF), role, phone (optional), status |
| role / permission | RBAC (implemented via `Role` enum in `user.role` + endpoint permission matrix, not separate SQL tables) | role, permissions |
| resident_profile | Lightweight registration | user_id, display_name, language, village/ward |
| consent_log | Granular consent | user_id, beneficiary_id, purpose, mode (voice/visual/text), timestamp, operator_id |
| notice | Notices with expiry | id, tenant_id, category, title, title_en, title_hi, body, body_en, body_hi, audio_asset_id (upload or server TTS), publish_at, expires_at, status, updated_at |
| directory_entry | Representatives/facilities | id, tenant_id, name, role/type, contact, location, updated_at |
| public_work | Works status | id, tenant_id, title, status, budget_text, location, updated_at |
| public_feed_cache | Cached IMD weather / Agmarknet / portal links | id, tenant_id, source_type (weather/mandi/portal), payload_json, fetched_at, expires_at |
| scheme_document | RAG source metadata | id, title, source_url, publisher, published_at, verified_at, verified_by, language, sector, status, updated_at |
| scheme_document_chunk | Verified RAG text chunks synced to `ai-service` | id, doc_id, chunk_index, passage_ref, heading, content_text, content_sha256, language, sector, created_at |
| grievance | Complaint | id, tracking_id (human-readable), client_uuid (idempotency), tenant_id, reporter_id, operator_id (nullable, Sahayak), consent_log_id (nullable), channel, category, department_id, assignee_id (nullable FK user), description, audio_asset_id (nullable), media_asset_ids (JSONB UUID array), transcript_status, location (geography, nullable), location_label (nullable Ward/landmark), status, priority, urgency_score (nullable), sla_due_at (nullable), cluster_id (nullable FK grievance), triage_metadata_json (nullable JSONB), created_at, updated_at |
| grievance_event | Timeline | id, grievance_id, from_status, to_status, actor_id, note, created_at |
| grievance_embedding | Duplicate detection (`pgvector`) | grievance_id, tenant_id, embedding_model, vector (`Vector(768)`) |
| ai_feedback_event | Official override telemetry for ML retraining | id, tenant_id, grievance_id, actor_id, entity_type, predicted_json, corrected_json, redacted_text, created_at |
| media_asset | Compressed photo/audio | id, owner, object_key, mime, size, checksum |
| department | Routing target | id, tenant_id, name, contact |
| inspection_task / inspection_report | Field mode | assignee, location, checklist, evidence assets, status |
| sync_receipt | Idempotency record | tenant_id, client_uuid, entity_type, server_id, created_at |
| audit_log | Admin/status actions | actor, action, entity, before/after, timestamp |

## Client (Room, encrypted)
| Entity | Notes |
|---|---|
| profile | Per-member, username, PIN hash (slow KDF), server `user_id` & `tenant_name`, per-profile encrypted access/refresh token, language, role |
| cached_notice / cached_directory / cached_work / cached_scheme / cached_feed | Room v11 (`MIGRATION_10_11`): per-language `title`, `title_hi`, `body`, `body_hi`, `fetched_at` freshness timestamp |
| grievance_local | `client_uuid`, content, media refs, `location_label` (Room v10), `sync_status`, `server_tracking_id` |
| inspection_task_local / inspection_local | Cached assigned tasks + offline evidence capture |
| outbox | Append-only: id, entity_type, entity_uuid, payload, attempts, next_retry_at, state (`FAILED_PERMANENT` isolated from pending sync queue) |
| sync_cursor | Last delta sync token per resource |
| consent_local | Pending/synced consent records (`server_consent_id`, `withdrawn_at_epoch_ms`) |

## sync_status values
DRAFT · SAVED_ON_DEVICE ("Saved on Device (Waiting to Sync)") · SYNCING · SERVER_ACKNOWLEDGED · FAILED_RETRY

## Grievance statuses
SUBMITTED → ASSIGNED → IN_PROGRESS → RESOLVED → VERIFIED_CLOSED; REOPENED (from RESOLVED/VERIFIED_CLOSED with reason). Citizen feedback is recorded as an event/note without altering state unless reopening.

## Rules
Never destructive Room migrations; every migration has a test. Postgres migrations require approval (see AGENTS.md). Indexes: GIST on geography, pgvector HNSW/IVFFlat on `grievance_embedding.vector`, unique `(tenant_id, client_uuid)` on grievances and `sync_receipt`, unique `(tenant_id, tracking_id)` on grievances.
