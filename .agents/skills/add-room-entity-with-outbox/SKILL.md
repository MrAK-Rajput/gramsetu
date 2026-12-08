---
name: add-room-entity-with-outbox
description: Add an Android Room entity that syncs to the server through the append-only outbox with idempotency keys.
---
1. Check `docs/architecture/DATA_MODEL.md` and `SYNC_PROTOCOL.md`; update them first if the entity is new.
2. Add entity + DAO with `sync_status` (DRAFT, SAVED_ON_DEVICE, SYNCING, SERVER_ACKNOWLEDGED, FAILED_RETRY) and `client_uuid` (UUIDv7).
3. Write entity row and outbox row in one Room transaction.
4. Add a Room migration with a migration test; never use destructive migration.
5. Surface the status badge in the UI using the shared component.
6. Add tests: offline create, retry after failure, duplicate-safe replay, migration.
