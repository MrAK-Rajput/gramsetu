# Known Issues
| ID | Module | Description | Severity | Workaround | Task |
|---|---|---|---|---|---|
| KI-001 | android | Android SDK is not installed/configured in the current environment; Gradle build and Robolectric tests cannot run. | Medium | Run `:core:ui:testDebugUnitTest :app:assembleDebug` after configuring `ANDROID_HOME` or `android/local.properties`. | T-092 |
