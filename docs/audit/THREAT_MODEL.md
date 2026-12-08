# Threat Model (v0.1)
Assets: citizen identity/contact data, grievance content and location, voice/photo evidence, tenant data, admin credentials, RAG corpus integrity, model API keys.

| # | Threat | Vector | Mitigation | Verification |
|---|---|---|---|---|
| T1 | Cross-tenant data access | Missing tenant filter | Tenant-scoped repositories, RBAC deps | Cross-tenant denial tests |
| T2 | Privilege escalation | Weak role checks | Server-side RBAC, least privilege | Role matrix tests |
| T3 | Shared-device exposure | Other family member opens app | Per-profile PIN, neutral notifications, logout | UI tests, manual review |
| T4 | Lost/stolen device | Local DB read | Encrypted Room, hashed PINs | Static review, device test |
| T5 | Duplicate/replayed submissions | Network retries, attacker replay | Idempotency keys, receipts | Replay tests |
| T6 | Malicious media upload | Oversized/malware files | Type/size validation, presigned limits, scanning *(proposed)* | Upload tests |
| T7 | Prompt injection / poisoned corpus | Malicious doc content | Verified corpus workflow, grounded prompts, output checks | Eval negatives |
| T8 | PII leakage to external APIs | Unscrubbed text to LLM/NMT | PII scrubber, minimal fields | Scrubber tests |
| T9 | Hallucinated advice | Ungrounded generation | RAG-only, thresholds, escalation | Golden sets |
| T10 | Secret leakage | Committed keys | `.gitignore`, secret scan CI, env vars | CI check |
| T11 | Transport interception | MITM | TLS, certificate validation | Config review |
| T12 | Tampered audit trail | Admin abuse | Append-only audit log, role separation | Audit tests |
| T13 | Abuse of Sahayak mode | Filing without consent | Consent capture, attribution, audit | Flow tests |
Review at each phase end via `.agents/workflows/audit.md`.
