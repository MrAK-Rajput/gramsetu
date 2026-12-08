# Decisions Pending (need a human answer)
Agents: add questions here and stop work on dependent tasks. Humans: answer inline and, if architectural, convert to an ADR.

| ID | Question | Why it matters | Needed by | Answer |
|---|---|---|---|---|
| D-001 | Which pilot RAG sector: agriculture (weather/crop FAQ) or water/sanitation? | Defines corpus and golden sets | T-062 | |
| D-002 | MVP languages (e.g., Hindi + English + which regional language)? | Voice packs, fonts, golden sets | T-021 | |
| D-003 | Target village/Gram Panchayat for the pilot and demo data? | Seed data, directory, departments | T-042 | |
| D-004 | Hosting for backend/AI service (local, college server, free cloud tier)? | Deployment, TLS, cost | T-010 | |
| D-005 | BHASHINI access status and credentials process? | ASR/TTS/NMT availability | T-061 | |
| D-006 | LLM provider for grounded summarisation, or extractive-only for MVP? | Cost, privacy, quality | T-062 | |
| D-007 | Vector store: pgvector vs FAISS? Embedding model? | Architecture, RAM, ops | T-062 | |
| D-008 | Reference test devices (a 2 GB and a 4 GB phone) available? | Performance validation | T-080 | |
| D-009 | Team roles/ownership and reviewers (for CODEOWNERS, PR review)? | Governance | T-001 | |
