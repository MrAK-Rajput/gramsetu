# Handoff (overwrite at the end of every session)
- **Date:** 2026-12-09
- **Agent/tool:** Antigravity
- **Task:** T-021
- **Branch:** feature/T-021-language-onboarding (stacked on feature/T-020-android-scaffold)
- **Done:** Implemented `T-021` language-first onboarding (`LanguageOnboardingScreen` + `LanguageOnboardingViewModel`), `DataStoreOnboardingRepository`, Hindi/English `strings.xml`, `AppCompatDelegate.setApplicationLocales`, `AndroidTextToSpeechPlayer` audio cues, 178 KB OFL subsetted `NotoSansDevanagari` font (`noto_sans_devanagari_subset.ttf`), and Robolectric DataStore + Compose UI tests.
- **Files changed:** `android/gradle/libs.versions.toml`, `android/core/{domain,data,ui}/...`, `android/feature/onboarding/...`, `android/app/...`, `docs/audit/DEPENDENCY_AUDIT.md`, `docs/agent/{TASKS,PROJECT_STATE,HANDOFF}.md`, `docs/audit/AGENT_ACTIVITY_LOG.md`, `CHANGELOG.md`.
- **Tests run:** `./gradlew ktlintCheck detekt testDebugUnitTest checkDebugApkSize --no-daemon` (all passed; debug APK `11.23 MB < 30.00 MB`).
- **Next:** `T-022` (Encrypted Room + DataStore + multi-profile PIN switching) on `feature/T-022-encrypted-room-profiles`.
- **Open questions:** `ADR-0007`…`ADR-0010` await formal `Accepted` status on PR merge.
- **Known issues:** Stacked branches await PR merge into `main`.
## Template for next handoff
Date · Agent · Task ID · Branch/PR · Done · Files · Tests + results · Next · Open questions · Known issues
