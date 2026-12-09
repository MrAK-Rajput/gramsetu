package com.gramsetu.core.domain.audio

import com.gramsetu.core.domain.model.LanguageCode

/**
 * Coordinates hardware-tiered voice transcription and audio prompt playback.
 * Devices with >= 3 GB RAM can run on-device speech packs; 2 GB devices use recorded-audio cloud fallback.
 */
interface SpeechCoordinator {
    suspend fun inspectCapabilities(language: LanguageCode): DeviceSpeechCapabilities

    suspend fun transcribeRecordedAudio(
        audioBytes: ByteArray,
        language: LanguageCode,
        mime: String = "audio/wav",
    ): String?

    fun speak(
        text: String,
        language: LanguageCode,
    )

    fun stopSpeaking()
}
