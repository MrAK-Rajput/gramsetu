# Security Policy

## Reporting a vulnerability
Email the maintainers privately (add contact here before publishing). Do not open a public issue. Expect acknowledgement within 3 working days.

## Rules for contributors and AI agents
- Never hardcode or commit secrets, API keys (including Gemini / cloud keys), keystores, `.env` files or real citizen data.
- Never disable authentication, RBAC, tenant isolation, TLS verification or audit logging, even temporarily.
- Never log PII, voice recordings, PINs, tokens or precise location in plaintext logs.
- Validate all input with Pydantic/typed models; use parameterised queries only.
- Scrub PII before sending text to any external LLM/NMT service (`docs/architecture/AI_DESIGN.md`).
- Encrypt local data on device (encrypted Room); keep per-profile PINs hashed with a slow KDF.
- New dependencies require an entry in `docs/audit/DEPENDENCY_AUDIT.md`.

See `docs/audit/THREAT_MODEL.md` and `docs/audit/PRIVACY_AND_DATA.md`.
