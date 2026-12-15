# GramSetu — AI-Enabled Smart Village Platform

> *Gram* (village) + *Setu* (bridge). An offline-first, multilingual, voice-assisted mobile and web system for rural service discovery, grievance redressal and grounded advisory, anchored at the Gram Panchayat level.

**Status:** MVP implementation and local Docker stack complete; the free-cloud synthetic demo deployment path is documented, with hosted-provider verification pending (see `docs/agent/PROJECT_STATE.md`).
**Context:** B.Tech (AI & Data Science) Semester V Minor Project — MVP scope. Post-MVP phases continue as a larger project (see `docs/product/ROADMAP.md`).
**Source of truth for scope:** `docs/product/source/Smart_Village_Minor_Project_Synopsis.pdf`, distilled into `docs/product/`.

## What it is
A unified front door and workflow-coordination layer. It does **not** replace government portals (eGramSwaraj, UMANG, DigiLocker, etc.); it simplifies discovery, enables offline complaint/inspection logging with deterministic sync, offers grounded retrieval-based local-language Q&A, and connects residents to accountable village responders.

## Components
| Folder | What | Stack |
|---|---|---|
| `android/` | Native citizen + field-worker app | Kotlin, Jetpack Compose, MVVM + Clean Arch, encrypted Room, WorkManager |
| `backend/` | Transactional API (modular monolith) | FastAPI, async SQLAlchemy, Pydantic, PostgreSQL + PostGIS |
| `ai-service/` | Isolated inference service | Python, Google Gemini APIs (LLM, TTS, ASR, embeddings), pgvector/FAISS RAG, classifier |
| `web-admin/` | Panchayat admin console | React / Next.js |
| `infra/` | Docker, compose, CI helpers | Docker, S3-compatible storage (MinIO in dev) |
| `data/` | RAG corpus, golden eval sets, seed data | PDFs, JSONL |
| `docs/` | All planning, architecture, testing, audit, ops docs | Markdown |

## Start here
- Humans: `docs/product/PRD.md` → `docs/architecture/OVERVIEW.md` → `docs/dev/SETUP.md`
- AI agents: `AGENTS.md` first, then `docs/agent/PROJECT_STATE.md` and `docs/agent/TASKS.md`
- Demo deployment: [Render Free + Supabase Free guide](docs/dev/DEPLOYMENT.md) (synthetic data only; not production hosting)

## Core principles (non-negotiable)
1. Offline-first: local Room DB is the single source of truth on device.
2. AI is assistive and grounded: RAG with citations, never autonomous medical/chemical/statutory decisions.
3. Core civic workflows (grievances) must work with AI inference offline.
4. Privacy by design (DPDP Act 2023): data minimisation, consent logs, no mandatory Aadhaar.
5. Built for 2–4 GB RAM Android phones, shared devices and low-literacy users.

## License
See `LICENSE`.
