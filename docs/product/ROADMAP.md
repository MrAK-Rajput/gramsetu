# Roadmap

| Phase | Goal | Exit criteria |
|---|---|---|
| 0 | Repo bootstrap and docs review | Docs reviewed by humans; open decisions resolved or logged; CI docs check green |
| 1 | Backend foundation | FastAPI skeleton, auth/RBAC/tenant, DB + migrations, Docker compose |
| 2 | Android foundation | Compose app shell, language-first onboarding, encrypted Room, profiles/PIN |
| 3 | Sync & outbox | Outbox + WorkManager + idempotent API; airplane-mode tests pass |
| 4 | Panchayat hub | Notices, directory, charter, works status; TTS; web publishing |
| 5 | Grievance system | Submit/track/assign/reopen; classifier + duplicate check with rule fallback |
| 6 | AI service & RAG | Google Gemini speech/LLM integration, vector RAG with citations, pilot sector corpus, golden sets |
| 7 | Web console & field mode | Admin dashboard, inspection tasks offline |
| 8 | Evaluation & hardening | All four benchmarks measured; security/privacy audit; performance on 2 GB device |
| 9 | Demo & documentation | Demo script, report, final audit report, release candidate |

## Post-MVP (continuation as a larger project)
Extended sector modules (M7) and ecosystem integrations, partnerships with Panchayats/CSCs, state portal integrations after formal agreements, broader language and device coverage. Planning for this happens after MVP evaluation; it must not leak into MVP tasks.
