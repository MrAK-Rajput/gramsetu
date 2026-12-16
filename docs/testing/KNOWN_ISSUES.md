# Known Issues
| ID | Module | Description | Severity | Workaround | Task |
|---|---|---|---|---|---|
| KI-001 | android | Android SDK is not installed/configured in the current environment; Gradle build and Robolectric tests cannot run. | Medium | Run `:core:ui:testDebugUnitTest :app:assembleDebug` after configuring `ANDROID_HOME` or `android/local.properties`. | T-092 |
| KI-002 | workflow | Remote push of T-092 was not confirmed because terminal commands stopped returning output after the local commit. | Medium | Run `git push --set-upstream origin feature/T-092-android-shared-ui` from the repository once terminal output is restored. | T-092 |
| T-091 | Free-cloud demo | Render/Supabase service provisioning and live database/storage smoke tests have not been performed; provider-specific setup remains unverified against a hosted project. | Medium | Follow `docs/dev/DEPLOYMENT.md` using synthetic data only, then complete every hosted smoke test before sharing the demo. | T-091 |
| None | — | No confirmed blocking known issues; remaining validation boundaries are recorded in the T-093 toolchain audit. | — | — | T-093 |
