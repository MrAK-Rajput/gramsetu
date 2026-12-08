# ADR-0004: Outbox + UUIDv7 idempotency for sync
- **Status:** Accepted (from project synopsis)
- **Date:** 2026-12-09

## Context
Network drops cause retries and potential duplicate tickets.

## Decision
Append-only outbox written transactionally with domain rows; client-generated UUIDv7 used as Idempotency-Key; server records receipts.

## Consequences
No duplicates and no data loss; requires server receipt table and careful retry/backoff logic.
