# Known Issues
| ID | Module | Description | Severity | Workaround | Task |
|---|---|---|---|---|---|
| KI-001 | android | Android SDK is not installed/configured in the current environment; Gradle build and Robolectric tests cannot run. | Medium | Run `:core:ui:testDebugUnitTest :app:assembleDebug` after configuring `ANDROID_HOME` or `android/local.properties`. | T-092 |
| KI-002 | workflow | Remote push of T-092 was not confirmed because terminal commands stopped returning output after the local commit. | Medium | Run `git push --set-upstream origin feature/T-092-android-shared-ui` from the repository once terminal output is restored. | T-092 |
