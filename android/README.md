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

The pinned toolchain is Gradle 8.12.1, AGP 8.7.2, Kotlin 2.1.20, KSP1 2.1.20-1.0.32, Hilt 2.57.2, Room 2.7.2, and Detekt 1.23.8. JDK 17 is used in CI; JDK 21 (Android Studio JBR) is supported locally. JDK 25 is not compatible with this Gradle wrapper. See [Toolchain Matrix](../docs/dev/TOOLCHAIN_MATRIX.md).

Set Android Studio's Gradle JDK to JDK 17 or 21. Gradle reads the SDK path from the machine-generated `local.properties`; do not commit that file. On Windows, run `.\gradlew.bat` from this directory.
