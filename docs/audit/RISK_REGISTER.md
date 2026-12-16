# Risk Register
_Last reviewed: 2026-12-15 (Pre-merge audit before merging `feature/full-stack-stabilisation` to `main`)_

| ID | Risk | Likelihood | Impact | Mitigation (from synopsis) | Owner | Status |
|---|---|---|---|---|---|---|
| R1 | Network dropouts and duplicate submissions | High | High | Room persistence + WorkManager retry + UUIDv7 `sync_receipt` idempotency keys | Engineering | Mitigated in code (`T-030`–`T-031`, `T-073`) |
| R2 | ASR errors in dialects/noise | High | Medium | Push-to-talk + VAD, constrained vocabularies, icon alternatives, mandatory read-back confirmation | Engineering | Mitigated in code (`T-051`, `T-061`, `T-063`); human trial pending (`T-081`) |
| R3 | AI hallucination or stale scheme rules | Medium | High | Strict RAG grounding (`verified` only), source links, timestamps, confidence thresholds, safety refusal & escalation (`100%` eval) | Verifier + AI | Mitigated (`T-062`, `T-064`, `T-072`) |
| R4 | High RAM/battery drain on budget phones | High | Medium | R8 APK (`7.84 MB` arm64 release), lazy SQLCipher init (`T-080`), `<2700 MiB` 2 GB cloud speech fallback, non-polling WorkManager, Wi-Fi media deferral | Engineering | Mitigated (`T-080`, `T-087` `RMX2156` verified `1453–1778 ms` cold start, `154 MB` PSS; 2 GB AVD `90.6 MB` PSS) |
| R5 | Privacy exposure on shared devices | Medium | High | Multi-profile switching, PINs/lockout, neutral notification previews, explicit Sahayak banner, AES-GCM Keystore token wrapping (`T-083`) | Engineering | Mitigated (`T-083`) |
| R6 | Portal integration needs MoUs | High | Medium | Read-only adapters (`weather`, `mandi`, `portals`), official deep-links, standalone dashboard (`ADR-0006`) | Product / Admin | Mitigated (`T-040`–`T-041`) |
| R7 | Scope creep (M7, many languages/sectors) | High | Medium | `SCOPE.md` change control; Water & Sanitation pilot sector + Hindi/English only | Maintainers | Controlled |
| R8 | External Gemini API access, free-tier quotas or cost | Medium | Medium | Deterministic TF-IDF+LogReg + rule classifier, local WAV/transcript speech fallback & extractive RAG when Gemini offline | Engineering | Mitigated (`T-052`, `T-060`–`T-063`) |
| R9 | Agent errors (hallucinated code, drift) | Medium | Medium | Rules, review checklist, CI, human gates, handoff docs (`T-082` audit report opened `T-083`–`T-086`) | Maintainers | Controlled (`T-086`–`T-088` verified; zero open drift) |
| R10 | Unwrapped local JWT token store & release config defaults | Medium | High | Encrypted `EncryptedTokenStore` with Keystore AES-GCM (`T-083`), disallowed non-dev `"change-me"` secrets, enforced HTTPS release config & patched `web-admin` advisories (`T-084`) | Engineering | Mitigated (`T-083`, `T-084`) |
| R11 | DPDP deletion/erasure & orphaned media retention gaps | Low | Medium | Added `DELETE /v1/me` anonymization, `POST /v1/consent/{id}/withdraw`, and `POST /v1/admin/media/cleanup-orphans` TTL cleanup (`T-085`) | Engineering | Mitigated (`T-085`; CI Postgres integration test added) |
| R12 | Free-tier demo provider pause, quota, ephemeral-storage, or configuration failure | Medium | High | Restrict demo data to synthetic records; document provider limits, backup/rollback constraints, and hosted smoke checks; require explicit production hosting review before real data | Engineering | Open pending hosted Render/Supabase validation (`T-091`) |
