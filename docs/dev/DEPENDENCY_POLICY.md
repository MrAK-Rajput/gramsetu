# Dependency Policy
1. Prefer the standard library / already-approved stack in `TECH_STACK.md`.
2. New dependency requires: justification, license check (permissive/compatible), maintenance status, size impact (Android APK <30 MB), security check, and an entry in `docs/audit/DEPENDENCY_AUDIT.md`. Human approval required.
3. Pin versions; commit lockfiles.
4. No dependency that phones home, tracks users or monetises data.
5. ML models/weights are not committed; document source, license and checksum, and download via script.
