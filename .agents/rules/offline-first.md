# Offline-first rules (Android + sync)
- Room (encrypted) is the single source of truth on device. UI reads from Room only, never directly from network responses.
- Every user-created record (grievance, inspection, feedback) is written to Room and an append-only outbox in one transaction, with a client-generated UUIDv7 idempotency key.
- Sync is performed by WorkManager with exponential backoff; the server must treat repeated submissions with the same key as one.
- UI must always distinguish "Saved on Device (Waiting to Sync)" from "Server Acknowledged", and show data freshness timestamps for cached content.
- Browsing cached notices/schemes/directory and drafting grievances must work in airplane mode (a testable acceptance criterion).
- No continuous background GPS/mic polling. Compress media before upload; defer large uploads to Wi-Fi when possible.
- Changes to the sync protocol require an ADR and an update to `docs/architecture/SYNC_PROTOCOL.md`.
