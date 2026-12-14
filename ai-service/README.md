# ai-service
Isolated inference service: Google Gemini speech/ASR/TTS/translation, vector RAG with citations, grievance classifier, PII scrubbing.

**Status:** not scaffolded yet (see `docs/agent/TASKS.md`, T-060).
**Rules:** follow `AGENTS.md` and `.agents/rules/`. Do not create code here before the scaffolding task is started. When scaffolded, update `AGENTS.md` commands, `docs/dev/SETUP.md`, `docs/architecture/FOLDER_STRUCTURE.md` and CI.
**Stack:** Python, FastAPI, Google Gemini API (`google-genai` free tier for LLM, TTS, ASR, embeddings), pgvector/FAISS + BM25 RAG, classifier (see `AI_DESIGN.md`).
