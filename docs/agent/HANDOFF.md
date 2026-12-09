# Handoff (overwrite at the end of every session)
- **Date:** 2026-12-09
- **Agent/tool:** Antigravity
- **Task:** T-061 (Speech adapter BHASHINI + local fallback, PII scrubber & backend `/v1/assistant/transcribe`)
- **Branch:** feature/T-061-speech-and-pii (stacked on feature/T-060-ai-service-scaffold)
- **Done:** Implemented `ai-service/app/pii/scrubber.py` (phone/Aadhaar/PAN/email/name/address redaction), `ai-service/app/asr_tts/provider.py` (BHASHINI Dhruva + 16-kHz WAV synthesis & offline ASR/NMT fallback), `/v1/speech/{synthesize,transcribe,translate}`, and backend `POST /v1/assistant/transcribe` (guest 403, AI-down 503 degradation).
- **Files changed:** `ai-service/app/{pii,asr_tts}/**`, `ai-service/app/{schemas/ai,api/v1/speech,api/v1/router,main}.py`, `ai-service/tests/test_pii_and_speech.py`, `backend/app/{services/ai_client,schemas/assistant,services/assistant_service,api/v1/assistant,api/v1/router}.py`, `backend/tests/test_assistant_transcribe.py`, `docs/**`, `CHANGELOG.md`.
- **Tests run:** `cd ai-service; uv run ruff check .; uv run mypy .; uv run pytest -v` (`4 passed in 3.18s`, 0 mypy errors in 26 files); `cd backend; uv run ruff check .; uv run mypy .; uv run pytest -v` (`40 passed in 92.00s`, 0 mypy errors in 70 files).
- **Next:** Start `T-062` (`feature/T-062-rag-corpus-faiss-gemini`): Water & Sanitation RAG corpus in `data/rag-corpus/`, FAISS index ingest, Gemini grounded summarisation with PII scrubbing & strict citation/refusal checks.
- **Open questions:** Confirm PR merges and whether `.github/workflows/ci.yml` should enable `ai-service` CI job per `D-012`.
- **Known issues:** None.
## Template for next handoff
Date · Agent · Task ID · Branch/PR · Done · Files · Tests + results · Next · Open questions · Known issues
