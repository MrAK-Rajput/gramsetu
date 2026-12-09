# Handoff (overwrite at the end of every session)
- **Date:** 2026-12-09
- **Agent/tool:** Antigravity
- **Task:** T-065 (Android hardware-tiered speech routing `:core:ai`)
- **Branch:** feature/T-065-android-speech-tiering (stacked on feature/T-062-rag-corpus-faiss-gemini)
- **Done:** Created Android `:core:ai` module (`DeviceTierClassifier`, `PackManifestOnDeviceSpeechEngine`, `AssistantTranscribeApi`, `TieredSpeechCoordinator`, Hilt `CoreAiModule`), `:core:domain` `SpeechCoordinator`/`ActiveBearerTokenProvider`, and `:core:data` `RoomActiveBearerTokenProvider`, keeping base arm64 APK at `17.92 MB` (< 30 MB).
- **Files changed:** `android/settings.gradle.kts`, `android/app/build.gradle.kts`, `android/core/domain/.../{DeviceSpeechCapabilities,SpeechCoordinator,ActiveBearerTokenProvider}.kt`, `android/core/data/.../{RoomActiveBearerTokenProvider,DataModule}.kt`, `android/core/ai/**`, `docs/**`, `CHANGELOG.md`.
- **Tests run:** `./gradlew.bat ktlintCheck detekt testDebugUnitTest checkDebugApkSize --no-daemon --max-workers=2` (`BUILD SUCCESSFUL`; `app-arm64-v8a-debug.apk`: 17.92 MB, `app-armeabi-v7a-debug.apk`: 16.24 MB, `app-x86_64-debug.apk`: 18.47 MB).
- **Next:** Start `T-063` (`feature/T-063-assistant-endpoint-and-ui`): Backend `POST /v1/assistant/query` (+ `/v1/schemes`, `/v1/admin/documents`) and Android `:feature:assistant` push-to-talk + cited answer + escalation UX.
- **Open questions:** Confirm PR merges for completed branches.
- **Known issues:** None.
## Template for next handoff
Date · Agent · Task ID · Branch/PR · Done · Files · Tests + results · Next · Open questions · Known issues
