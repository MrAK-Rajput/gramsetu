# Security and privacy rules
- Follow `SECURITY.md` and `docs/audit/PRIVACY_AND_DATA.md` (DPDP Act 2023 alignment).
- No mandatory Aadhaar for public information. Collect the minimum personal data; record granular consent in the consent log.
- No child behavioural profiling. No ads. No monetisation of personal data.
- Shared-device safety: per-profile PINs, neutral notification previews (no sensitive text), explicit logout/session end.
- Enforce RBAC and tenant (Gram Panchayat) isolation on every backend query; tests must cover cross-tenant access denial.
- Audit-log all admin actions and status transitions.
- Never log PII, tokens, PINs, voice or exact coordinates.
