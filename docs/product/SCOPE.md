# Scope

## In scope — MVP core (must be demonstrable end to end)
| ID | Module | Key deliverables |
|---|---|---|
| M1 | Multi-profile & multilingual onboarding | Language-first onboarding; lightweight registration (no mandatory Aadhaar); PIN profile switching; guest and Sahayak mode; voice/visual consent; DataStore + encrypted Room; font subsetting |
| M2 | Offline sync & outbox engine | Local caching; append-only outbox; sync badges and freshness timestamps; Room/SQLite + WorkManager delta sync; UUIDv7 idempotency; compressed media upload |
| M3 | Panchayat hub & notice board | Representative directory; citizen charter; public works status; text + audio notices with expiry; REST + local cache; TTS; role-based publishing |
| M4 | Grievance redressal | Voice/text/photo/location complaints; auto department categorisation; duplicate detection; tracking timeline; assignment; reopen/feedback; FastAPI + PostgreSQL/PostGIS; NLP classifier; cosine duplicate check |
| M5 | Grounded voice & scheme RAG | Push-to-talk local-language assistant; scheme discovery; document checklists; pilot sector; Google Gemini / quantised Indic ASR-TTS; vector RAG over curated official PDFs with citations |
| M6 | Field mode & Panchayat web console | Offline inspection mode for field staff; Next.js console to manage grievances, notices, analytics; RBAC; OAuth2/JWT; multi-tenant model |

## Deferred — future scope (M7), do NOT build in MVP
eSanjeevani/ABDM health triage · DigiLocker document wallet · SHG micro-savings ledger · FPO marketplace · LoRaWAN community IoT sensors · peer-to-peer mesh alerts. Deferred to maintain academic focus, regulatory safety and low-RAM performance.

## Explicit boundaries
- No write integrations with state portals (these typically require MoUs). Use adapters, official deep-links and public datasets (IMD weather, Agmarknet prices) — included in MVP as read-only cached cards/deep-links (ADR-0006, D-013).
- AI is limited to RAG over verified documents, speech-to-text/translation, and complaint categorisation. No autonomous medical diagnosis, chemical prescriptions or statutory approvals.
- Default pre-seeded pilot RAG corpus: **water and sanitation** (Jal Jeevan Mission, Swachh Bharat Mission-Gramin, handpump/water-quality advisories) (`D-001`), while Admins and Verifiers may add Panchayat departments and ingest verified documents/PDFs for additional civic sectors via Web Admin moderation (`ADR-0012`).
- Minimum viable language set: **Hindi + English** (`D-002`); additional Indic languages added through config, not code forks.

## Change control
Scope changes need human approval and must update this file, `PRD.md` and `ROADMAP.md`.
