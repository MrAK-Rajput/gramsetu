# ADR-0011: Grievance `media_asset_ids`, Live Android Auth/Consent Wiring & Room v8

- **Status:** Approved (human review 2026-12-14)
- **Date:** 2026-12-14

## Context
During live-readiness auditing against physical Android hardware (`RMX2156`), three schema and protocol gaps blocked real end-to-end flows:
1. Server `grievance` only exposed `audio_asset_id` (triggering speech transcription on any attached ID), leaving uploaded photos with no dedicated relational reference protected from orphaned-media TTL cleanup.
2. Android `RoomProfileRepository` operated purely locally without calling `/v1/tenants`, `/v1/auth/{register,login,refresh}`, `/v1/me`, or persisting server role/tenant/token pairs in `EncryptedTokenStore`.
3. Android `RoomConsentRepository` saved to `consent_local` without queueing `CONSENT` items to the outbox or reconciling the server-generated `consent_id` (`ConsentCreateResponse.id`) prior to dependent grievance upload.

## Decision
1. Add `grievance.media_asset_ids` (`JSONB` array, max 5 asset UUIDs per request) via Alembic migration `0002_grievance_media_assets`, validate tenant ownership in `SyncRepository`, return it in `GrievanceCreateResponse` / `GrievanceSummaryResponse` / delta changes, and exempt referenced asset IDs in `MediaRepository.cleanup_orphans`. Keep `audio_asset_id` strictly for voice recordings.
2. Wire Android live auth (`AuthApi` + OkHttp `401` refresh `Authenticator` + RFC 9457 `ProblemDetail` parser), `GET /v1/tenants` GP selection, Guest token fallback for `/v1/assistant/*`, and DPDP actions (`DELETE /v1/me`, `POST /v1/consent/{id}/withdraw`).
3. Bump Android Room database to `version = 8` (`MIGRATION_7_8`), adding `tenant_name` on `profiles` and `server_consent_id` / `withdrawn_at_epoch_ms` on `consent_local`, plus `SYNCING` startup recovery and distinct `FAILED_PERMANENT` handling in `outbox`.

## Consequences
- Existing offline-first Room tables migrate non-destructively from `v7` to `v8`.
- Alembic upgrades cleanly from `0001_core_schema` to `0002_grievance_media_assets` with empty array default `[]`.
