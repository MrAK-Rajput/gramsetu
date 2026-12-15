# Sync Protocol (v0.2)

Goal: zero data loss and zero duplicates (>99.5% eventual reconciliation accuracy), working through intermittent connectivity. Confirmed in T-001/T-002; implementation subject to ADR-0004 and human approval.

## Client write path
1. User saves a grievance/inspection. In **one Room transaction**: insert domain row with `client_uuid` (UUIDv7) and `sync_status = SAVED_ON_DEVICE`; insert an outbox row (append-only).
2. UI shows "Saved on Device (Waiting to Sync)".
3. WorkManager runs when constraints allow (network available), processing outbox in order.
4. Request carries `Idempotency-Key = client_uuid`. Photos are downsampled (`<= 1280 px`), EXIF-stripped, and compressed (`<= 512 KB` target JPEG / `<= 5 MB` audio), uploaded via presigned URL, and their `media_asset_id`s are persisted in the local Room row before creating the entity so retries do not re-upload already-stored media (unreferenced uploads are swept by a server TTL job).
5. On success: store `server_tracking_id`, set `SERVER_ACKNOWLEDGED`, mark outbox row done. Offline tracking lookups fall back to cached local draft timeline with explicit `"Saved status on phone (as of ...)"` freshness.
6. On 2 GB offline voice fallback: if a grievance is submitted with an audio asset and no local transcript, the server acknowledges the ticket immediately (`transcript_status = PENDING`) and triggers asynchronous transcription + categorisation without blocking ticket creation.
7. On failure: increment attempts, set `FAILED_RETRY`, schedule exponential backoff with jitter; surface persistent failures to the user.

## Server behaviour
- On create, look up `(tenant_id, client_uuid)` in `sync_receipt`; if found return the stored result, else create entity + receipt in one transaction.
- Never trust client timestamps for ordering decisions beyond display; the server assigns authoritative `created_at`.

## Client read path (delta sync)
Per resource (`notices`, `directory`, `works`, `schemes`, `feeds`, `grievances`, `inspection_tasks`): request changes since `sync_cursor` (opaque server-issued `(updated_at, id)` cursor); apply upserts and tombstones/deletions/expiry to Room; update `fetched_at` shown as freshness. UI reads only Room.

## Conflict policy
Citizen-created records are append-only from the client. Server-owned fields (status, assignment) always win and are read-only on the client. Edits after submission are modelled as new events (e.g., feedback/reopen), not overwrites.

## Battery/data rules
Batch telemetry on Wi-Fi; no continuous polling; large media may be deferred to Wi-Fi.

## Testing
Airplane-mode scenarios; kill-app-mid-sync; duplicate replay; server timeout after commit; clock skew; large backlog. Any change here requires an ADR.
