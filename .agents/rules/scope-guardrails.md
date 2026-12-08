# Scope guardrails
- MVP modules M1–M6 only (`docs/product/SCOPE.md`). M7 (health triage, DigiLocker wallet, SHG ledger, FPO marketplace, LoRaWAN, mesh alerts) is deferred: do not build, scaffold or stub it.
- Do not integrate with state portal write APIs. Use adapters with official deep-links and public datasets (IMD weather, Agmarknet prices) only.
- Pilot sector for RAG: exactly one (agriculture weather/crop FAQ **or** water/sanitation), selected via ADR before T-062 (RAG work).
- Do not touch: secrets, production config, migrations without approval, `.github/`, `.agents/`, or `docs/product/source/`.
