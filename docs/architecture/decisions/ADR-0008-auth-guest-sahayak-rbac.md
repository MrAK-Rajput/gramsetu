# ADR-0008: Resident Authentication, Shared-Device PINs, Guest Mode, and RBAC
- **Status:** Proposed
- **Date:** 2026-12-09
- **Deciders:** `@anujp125` (options selected in T-002; awaiting PR `Accepted` sign-off)

## Context
GramSetu serves low-literacy residents on shared household phones without mandatory Aadhaar (`US-1.2`), supports optional phone numbers (`DATA_MODEL.md`), includes a Guest browse mode (`US-1.5`), and supports Sahayak assisted filing (`US-1.4`) alongside official, field worker, content verifier, and admin roles (`US-6.x`). `API_SPEC.md` requires every endpoint to be tenant-scoped via JWT, creating a gap for phone-optional registration, shared-device switching, and unauthenticated guests.

## Options considered
1. **Username + PIN (phone optional, no SMS OTP in MVP)** with per-profile encrypted JWT refresh tokens and a browse-only tenant-scoped Guest token endpoint (`POST /v1/auth/guest`).
2. **Phone OTP when phone is provided** + username/PIN fallback (requires SMS gateway configuration and cost).

## Decision
- **Resident auth:** Adopt **Username + PIN** (4–6 digit PIN hashed with a slow KDF on server and locally; phone number optional; **no SMS OTP** in MVP).
- **Shared-device profiles:** Each local Room profile stores its own encrypted OAuth2/JWT access/refresh token pair in Android encrypted storage (`EncryptedSharedPreferences` / Keystore-backed DataStore) so profile switching (`US-1.3`) isolates both local data and server identity.
- **Guest mode:** `POST /v1/auth/guest` (with chosen `tenant_id` from `GET /v1/tenants`) issues a short-lived, read-only, tenant-scoped Guest JWT allowing access to `notices`, `directory`, `works`, `charter`, `schemes`, `feeds`, and `/assistant/query`, while denying grievance creation, media upload (`/media/upload-url`), and profile endpoints.
- **Sahayak attribution & RBAC:** Grievances filed in Assisted Mode record `operator_id` and `consent_log_id`; `GET /v1/grievances/track/{tracking_id}` returns non-PII status timelines for human-readable `tracking_id` lookups. Canonical roles: `guest`, `resident`, `sahayak`, `field_worker`, `official`, `verifier`, `admin` (all strictly tenant-isolated).

## Consequences
- **Positive:** Zero SMS gateway dependency/cost, works cleanly for residents without personal phone numbers, preserves strict per-tenant JWT scoping even for guests, and cleanly separates Sahayak attribution.
- **Negative / Risks:** Username+PIN without phone recovery requires GP `admin`/`official` PIN-reset assistance if a resident forgets their PIN; local PIN brute-force protection (exponential lockout) must be strictly enforced (`US-1.3`).
- **Low-RAM / Offline / Privacy impact:** PIN switching and cached guest browsing work 100% offline once synced; no Aadhaar or mandatory phone number collected (DPDP Act 2023 data minimisation).
