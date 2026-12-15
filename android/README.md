# android
Native Android client for residents, Sahayak operators and field workers.

**Status:** Scaffolded (`T-020`, multi-module: `:app`, `:core:domain`, `:core:ui`, `:core:data`, `:feature:onboarding`).

## Commands
```bash
cd android
./gradlew ktlintCheck detekt
./gradlew testDebugUnitTest
./gradlew checkDebugApkSize   # builds debug APK and asserts < 30 MB
```
Set `JAVA_HOME` to JDK 17/21 (e.g., Android Studio JBR) and `ANDROID_HOME` to your Android SDK path.
