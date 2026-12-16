# ADR-0007: MVP Pilot Sector, Languages, Hosting, Seed Scope, and CI Governance
- **Status:** Proposed
- **Date:** 2026-12-09
- **Deciders:** `@anujp125` (options selected in T-002; awaiting PR `Accepted` sign-off)

## Context
Before scaffolding infrastructure (`T-010`) and modules (`T-011`+), several product, operational, and governance choices (`D-001`–`D-004`, `D-008`, `D-009`, `D-012`, `D-013`) were open in `docs/agent/DECISIONS_PENDING.md`: pilot RAG sector, MVP language set, pilot Gram Panchayat data, deployment hosting, test device matrix, code reviewers, CI gating, and whether IMD weather / Agmarknet price adapters belong in MVP.

## Options considered
1. **Pilot sector (`D-001`):** Agriculture (weather/crop FAQ) vs. Water & Sanitation (JJM/SBM-G/handpump advisories).
2. **Languages (`D-002`):** Hindi + English only vs. Hindi + English + a 3rd state language.
3. **Seed GP (`D-003`):** Synthetic multi-tenant GP data vs. real partner GP data.
4. **Hosting (`D-004`):** Local Docker Compose + LAN/tunnel vs. college VM vs. free-tier cloud PaaS.
5. **Public datasets (`D-013`):** Include IMD weather, Agmarknet prices, and portal deep-links in MVP vs. defer.

## Decision
- **Pilot RAG sector:** **Water & Sanitation** (JJM, SBM-G, drinking-water and sanitation advisories).
- **MVP languages:** **Hindi + English** (`hi`, `en`), with resource/config-driven localisation so additional Indic languages can be added later without code forks.
- **Pilot/demo data:** **Synthetic Gram Panchayats** (at least 2 synthetic GPs in `data/seed/`) to eliminate real citizen PII risk while enabling full cross-tenant isolation testing.
- **Hosting:** **Local Docker Compose + LAN / Cloudflare Tunnel (or ngrok)** remains the self-hosted demo path. Per the explicit T-091 deployment request, **Render Free + Supabase Free** is also documented as an optional cloud demo target, strictly for synthetic data and only while providers' free tiers remain available; it is not production hosting.
- **Public datasets:** **Yes** — include read-only cached **IMD weather**, **Agmarknet mandi prices**, and official portal deep-links (`ADR-0006`) in M3 (`T-040`/`T-041`).
- **Device matrix:** One physical **4 GB RAM Android phone** + **Android Emulators** (including a 2 GB RAM AVD `hw.ramSize=2048` and 4–6 GB AVD).
- **Governance & CI:** `@anujp125` remains the sole reviewer in `.github/CODEOWNERS`, and adding CI jobs (`T-011`, `T-020`, `T-070`) requires a **separate human CI approval gate**.

## Consequences
- **Positive:** Tightly bounds MVP scope, eliminates PII exposure in seed data, keeps hosting cost at zero, and directly aligns the pilot RAG sector with high-frequency GP water/sanitation grievances.
- **Negative / Risks:** Physical 2 GB eMMC I/O and thermal behavior are approximated by a 2 GB emulator unless a physical 2 GB phone is borrowed in Phase 8 (`T-080`); local tunnel demos require the host machine to be running during evaluation. Free cloud demo services can sleep, pause, restart, lose ephemeral files, and exceed quotas; Supabase Free does not provide production backup/SLA guarantees.
- **Low-RAM / Offline / Privacy impact:** Only 2 language packs/fonts (Hindi + English) need subsetting and caching in MVP, helping stay under the 30 MB base APK budget; synthetic seed data prevents accidental PII leaks.
