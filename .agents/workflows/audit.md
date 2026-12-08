---
description: Periodic audit of code, deps, security, docs drift
---
1. Dependencies: list added/changed packages; verify each has an entry in `docs/audit/DEPENDENCY_AUDIT.md`; check licenses and known vulnerabilities.
2. Security: walk `docs/audit/THREAT_MODEL.md`; verify RBAC, tenant isolation, logging hygiene, secret scanning.
3. Privacy: verify consent logging, data minimisation, retention vs `PRIVACY_AND_DATA.md`.
4. Docs drift: compare `API_SPEC.md`, `DATA_MODEL.md`, `SYNC_PROTOCOL.md` against code; list mismatches.
5. AI: re-run golden sets; compare to thresholds in `docs/testing/AI_EVALUATION.md`.
6. Write findings to `docs/audit/AUDIT_REPORT_<YYYY-MM-DD>.md` and update `RISK_REGISTER.md`. Do not fix silently; open tasks.
