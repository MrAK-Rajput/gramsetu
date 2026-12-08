# Architecture Overview

Style: **modular monolith backend** (core transactional APIs) plus a **separately deployed AI inference service**, so model latency never blocks civic workflows, and a **hardware-tiered native Android client**. Items marked *(proposed)* are bootstrap defaults pending confirmation.

## Components
| Component | Responsibility |
|---|---|
| Android client | UI, voice push-to-talk, encrypted Room (source of truth), outbox, WorkManager sync, on-device AI tier |
| FastAPI gateway/backend | Auth, RBAC, tenant isolation, REST APIs, grievance workflow, notices, sync endpoints, media handling |
| PostgreSQL + PostGIS | Transactional data, spatial queries (grievances/assets), audit logs |
| Object storage (S3-compatible) | Compressed images/audio (MinIO in dev) |
| AI service | BHASHINI ASR/TTS/NMT, vector RAG over curated corpus, grievance classifier, PII scrubbing |
| Web admin (Next.js) | Panchayat staff console: assign, broadcast, verify content, metrics |

## Data and sync flow
```
[Android UI / Push-to-Talk] <-> [Encrypted Room DB + Outbox]
        | (when online: WorkManager, Retrofit, Idempotency-Key)
        v
[FastAPI: Auth, RBAC, Tenant isolation] --> [PostgreSQL/PostGIS + Object storage]
        | (isolated async / inference boundary)
        v
[AI service: BHASHINI + vector RAG + classifier] --> [Cited response / routing suggestion]
```

## Key design rules
1. Room is the single source of truth on device; the UI never renders raw network responses.
2. The AI boundary is asynchronous and optional: if it is down, grievance routing falls back to deterministic rules and RAG answers degrade to "escalate to official/helpline".
3. Every backend query is tenant-scoped (Gram Panchayat) and role-checked.
4. External portals are reached via adapters/deep-links; no write integrations in MVP.

## Hardware tiers (client AI)
| Tier | Device | Strategy |
|---|---|---|
| Low | ~2 GB RAM | No heavy on-device models; recorded audio / cloud fallback; cached TTS where possible |
| Mid | 3–4+ GB RAM | Quantised on-device ASR/TTS and lightweight intent classification (e.g. sherpa-onnx / AI4Bharat models); load language packs on demand |
| Optional high | 4–6 GB RAM | Same as mid with more packs; still no continuous background inference |

## Deployment
Docker containers (backend, ai-service, web-admin, Postgres/PostGIS, MinIO) behind TLS; see `docs/ops/DEPLOYMENT.md`.

## Related
`TECH_STACK.md`, `DATA_MODEL.md`, `API_SPEC.md`, `SYNC_PROTOCOL.md`, `AI_DESIGN.md`, `FOLDER_STRUCTURE.md`, `decisions/`.
