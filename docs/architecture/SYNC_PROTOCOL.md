# Sync Protocol (v0.1, proposed)

Goal: zero data loss and zero duplicates (>99.5% eventual reconciliation accuracy), working through intermittent connectivity.

## Client write path
1. User saves a grievance/inspection. In **one Room transaction**: insert domain row with `client_uuid` (UUIDv7) and `sync_status = SAVED_ON_DEVICE`; insert an outbox row (append-only).
2. UI shows "Saved on Device (Waiting to Sync)".
3. WorkManager runs when constraints allow (network available), processing outbox in order.
4. Request carries `Idempotency-Key = client_uuid`. Media is compressed, uploaded via presigned URL, then referenced in the entity payload.
5. On success: store `server_tracking_id`, set `SERVER_ACKNOWLEDGED`, mark outbox row done.
6. On failure: increment attempts, set `FAILED_RETRY`, schedule exponential backoff with jitter; surface persistent failures to the user.

## Server behaviour
- On create, look up `(tenant_id, client_uuid)` in `sync_receipt`; if found return the stored result, else create entity + receipt in one transaction.
- Never trust client timestamps for ordering decisions beyond display; the server assigns authoritative `created_at`.

## Client read path (delta sync)
Per resource (notices, directory, works, schemes, grievance status): request changes since `sync_cursor`; apply upserts and deletions/expiry to Room; update `fetched_at` shown as freshness. UI reads only Room.

## Conflict policy
Citizen-created records are append-only from the client. Server-owned fields (status, assignment) always win and are read-only on the client. Edits after submission are modelled as new events (e.g., feedback/reopen), not overwrites.

## Battery/data rules
Batch telemetry on Wi-Fi; no continuous polling; large media may be deferred to Wi-Fi.

## Testing
Airplane-mode scenarios; kill-app-mid-sync; duplicate replay; server timeout after commit; clock skew; large backlog. Any change here requires an ADR.
