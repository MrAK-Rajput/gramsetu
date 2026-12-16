package com.gramsetu.core.domain.audio

enum class HardwareSpeechTier {
    ON_DEVICE_ELIGIBLE,
    CLOUD_RECORDED_AUDIO_FALLBACK,
}

enum class SpeechPackState {
    NOT_INSTALLED,
    READY,
}

data class DeviceSpeechCapabilities(
    val totalRamMb: Long,
    val tier: HardwareSpeechTier,
    val packState: SpeechPackState,
    val supportsOnDeviceAsr: Boolean,
)
