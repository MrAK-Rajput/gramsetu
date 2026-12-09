package com.gramsetu.core.ai

import android.app.ActivityManager
import android.content.Context
import com.gramsetu.core.domain.audio.DeviceSpeechCapabilities
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.audio.SpeechPackState
import com.gramsetu.core.domain.model.LanguageCode
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Classifies whether a device has >= 3 GB RAM for on-demand sherpa-onnx / Indic speech packs,
 * keeping 2 GB devices on recorded-audio cloud fallback to preserve RAM and < 30 MB base APK.
 */
@Singleton
class DeviceTierClassifier
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
    ) {
        fun inspect(language: LanguageCode): DeviceSpeechCapabilities {
            val totalRamMb = readTotalRamMb()
            val tier =
                if (totalRamMb >= THREE_GB_CARVEOUT_THRESHOLD_MB) {
                    HardwareSpeechTier.ON_DEVICE_ELIGIBLE
                } else {
                    HardwareSpeechTier.CLOUD_RECORDED_AUDIO_FALLBACK
                }
            val packReady = isPackInstalled(language)
            return DeviceSpeechCapabilities(
                totalRamMb = totalRamMb,
                tier = tier,
                packState = if (packReady) SpeechPackState.READY else SpeechPackState.NOT_INSTALLED,
                supportsOnDeviceAsr = tier == HardwareSpeechTier.ON_DEVICE_ELIGIBLE && packReady,
            )
        }

        fun packDirectoryFor(language: LanguageCode): File {
            return File(context.filesDir, "speech-packs/${language.tag}")
        }

        private fun isPackInstalled(language: LanguageCode): Boolean {
            val marker = File(packDirectoryFor(language), "model.manifest")
            return marker.exists() && marker.length() > 0L
        }

        private fun readTotalRamMb(): Long {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            manager?.getMemoryInfo(memInfo)
            return memInfo.totalMem / BYTES_PER_MIB
        }

        companion object {
            // 3 GB physical devices typically expose ~2,750–3,000 MiB after kernel/DMA carveouts.
            const val THREE_GB_CARVEOUT_THRESHOLD_MB = 2_700L
            private const val BYTES_PER_MIB = 1024L * 1024L
        }
    }
