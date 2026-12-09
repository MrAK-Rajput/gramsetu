# Handoff (overwrite at the end of every session)
- **Date:** 2026-12-09
- **Agent/tool:** Antigravity
- **Task:** T-063 (Assistant endpoint & Android push-to-talk / escalation UI)
- **Branch:** feature/T-063-assistant-endpoint-and-ui (stacked on feature/T-065-android-speech-tiering)
- **Done:** Implemented `POST /v1/assistant/query` on `backend/` (guest+resident, safe AI-outage escalation), `AssistantRepository`/`RemoteAssistantRepository` in `:core:domain`/`:core:ai`, and `:feature:assistant` Compose UI with hardware tier badge, push-to-talk capture, cited answer cards, TTS playback, and escalation UX.
- **Files changed:** `backend/app/{services/ai_client,schemas/assistant,services/assistant_service,api/v1/assistant}.py`, `backend/tests/test_assistant_query.py`, `android/core/{domain,ai}/**`, `android/feature/assistant/**`, `android/feature/onboarding/...`, `android/app/{build.gradle.kts,MainActivity.kt}`, `android/settings.gradle.kts`, `docs/**`, `CHANGELOG.md`.
- **Tests run:** `cd backend; uv run ruff check .; uv run mypy .; uv run pytest -v tests/test_assistant_*.py` (`2 passed in 1.11s`); `cd android; ./gradlew.bat ktlintCheck detekt testDebugUnitTest checkDebugApkSize --no-daemon --max-workers=2` (`BUILD SUCCESSFUL`; `app-arm64-v8a-debug.apk`: 17.79 MB).
- **Next:** Start `T-064` (`feature/T-064-golden-sets-eval`): Golden datasets in `data/golden-sets/`, automated evaluation harness (`>=90%` intent accuracy, `>=95%` faithfulness, `100%` citation & negative refusal), and log results in `docs/testing/AI_EVALUATION.md`.
- **Open questions:** Confirm PR merges for completed branches.
- **Known issues:** None.
## Template for next handoff
Date · Agent · Task ID · Branch/PR · Done · Files · Tests + results · Next · Open questions · Known issues
