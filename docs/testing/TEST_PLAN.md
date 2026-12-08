# Test Plan (traceability)
Maps requirements to tests. Fill the "Test IDs" column as tests are written.

| User story | Key scenarios | Level | Test IDs |
|---|---|---|---|
| US-1.1–1.5 | Language-first; PIN switch; wrong PIN backoff; assisted consent log | unit/UI | |
| US-2.1 | Browse cached content in airplane mode | instrumented | |
| US-2.2–2.3 | Offline submit; sync once; replay idempotent; kill mid-sync | instrumented/integration | |
| US-2.4 | Media compression limits | unit | |
| US-3.1–3.4 | Notice expiry; TTS; role-based publish | integration/UI | |
| US-4.1–4.6 | Submit with read-back; classifier fallback; duplicate warning; timeline; reopen | integration/e2e | |
| US-5.1–5.4 | Citations present; refusal on no source; golden faithfulness | AI eval | |
| US-6.1–6.4 | Offline inspection; RBAC; cross-tenant denial; corpus approval | integration/e2e | |

## Device matrix (to fill)
| Device | RAM | Android | Role |
|---|---|---|---|
| (low-end reference) | 2 GB | | cold-start, APK, memory |
| (mid-range) | 4 GB | | on-device ASR/TTS |
