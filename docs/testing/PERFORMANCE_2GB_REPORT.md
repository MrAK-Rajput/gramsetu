# 2 GB Device Performance Report (`T-080`)

**Date:** 2026-12-13 · **Task:** `T-080` (`TEST_STRATEGY.md` Benchmark #2 · `D-008`)

## 1. Base APK Size Budget (`< 30.00 MB`)
Measured from `android/app/build/outputs/apk/` via `:app:checkDebugApkSize` and `:app:checkReleaseApkSize` (with `abi` splits, R8 `isMinifyEnabled = true`, `isShrinkResources = true`, `resourceConfigurations += listOf("en", "hi")`, and 178 KB subsetted Devanagari font):

| Variant | ABI | Measured Size | Budget | Status |
|---|---|---|---|---|
| Release (R8 minified, resource-shrunk) | `arm64-v8a` | **7.62 MB** | `< 30.00 MB` | Pass (-74.6%) |
| Release (R8 minified, resource-shrunk) | `armeabi-v7a` | **5.94 MB** | `< 30.00 MB` | Pass (-80.2%) |
| Release (R8 minified, resource-shrunk) | `x86_64` | **8.16 MB** | `< 30.00 MB` | Pass (-72.8%) |
| Debug | `arm64-v8a` | **17.77 MB** | `< 30.00 MB` | Pass |
| Debug | `armeabi-v7a` | **16.09 MB** | `< 30.00 MB` | Pass |
| Debug | `x86_64` | **18.32 MB** | `< 30.00 MB` | Pass |

## 2. Cold-Start, Memory & Battery Hardening Implemented
- **Lazy SQLCipher & Keystore deferral off cold start (`MainActivity.kt`):** Converted `outboxRepository`, `outboxScheduler`, and `deltaSyncRepository` to `dagger.Lazy<...>` so `Activity.onCreate()` only reads lightweight `DataStore` preferences (`OnboardingRepository`, `SessionRepository`) before composing the first frame and does not load `libsqlcipher.so` or run Keystore AES-GCM unwrap on the critical startup path.
- **SQLCipher WAL journal mode (`DatabaseModule.kt`):** Enabled `RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING` to reduce blocking `fsync` stalls during offline grievance/outbox writes on entry-level eMMC flash.
- **Custom lazy WorkManager init (`AndroidManifest.xml`, `GramSetuApplication.kt`):** Removed default `WorkManagerInitializer` provider and exposed `Configuration.Provider` lazily.
- **No continuous background polling (`WorkManagerOutboxScheduler.kt`):** Enqueues unique `OneTimeWorkRequest` (`ExistingWorkPolicy.KEEP`) constrained to `NetworkType.CONNECTED` with 10 s exponential backoff (`WorkManagerOutboxSchedulerTest`).
- **2 GB RAM speech tier (`DeviceTierClassifier.kt`):** Threshold `THREE_GB_CARVEOUT_THRESHOLD_MB = 2_700L` routes `< 2,700 MiB` (`2048 MiB`) devices to `CLOUD_RECORDED_AUDIO_FALLBACK`, preventing large local ASR/TTS pack allocation on 2 GB RAM devices (`DeviceTierClassifierTest`).
- **Media & storage caps (`AndroidMediaCompressor.kt`, `MediaUploadManager.kt`):** JPEGs capped at `<= 512 KB`, audio capped at `<= 5 MB`, and `> 1 MB` uploads deferred when off Wi-Fi (`MediaLimits.WIFI_DEFERRAL_THRESHOLD_BYTES`).

## 3. Interactive Emulator / Physical Device Benchmark Status (`D-008`)
- **Automated JVM/Robolectric + Gradle verification:** Executed cleanly (`ktlintCheck`, `detekt`, `testDebugUnitTest`, `checkDebugApkSize`, `checkReleaseApkSize` — `BUILD SUCCESSFUL`).
- **Interactive `RMX2156` Physical Device Run (`LJRGEUX8BQ6PKRLN`, Android 12 API 31, `3.54 GiB` RAM, `arm64-v8a`):** Verified live on-device: normal cold launch after force-stop **`1453–1778 ms`** (`< 3000 ms` budget even on unminified Debug APK), `TOTAL PSS` **`157,529–157,746 KB`** (`~154 MB`), and Release `arm64-v8a` APK **`7.70 MB`**. Full log in `docs/testing/PHYSICAL_DEVICE_TEST_RMX2156.md`. (Headless 2 GB AVD `-memory 2048` still requires Play Store image ADB pairing for emulator-specific TTID).

### Exact Commands for Interactive Device Verification (`D-008`)
```powershell
adb -s <serial> install -r android/app/build/outputs/apk/debug/app-x86_64-debug.apk
adb -s <serial> shell am force-stop com.gramsetu.app
adb -s <serial> shell am start -W -n com.gramsetu.app/.MainActivity
adb -s <serial> shell dumpsys meminfo com.gramsetu.app
```
