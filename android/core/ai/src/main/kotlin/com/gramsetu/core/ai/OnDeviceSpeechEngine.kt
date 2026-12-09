package com.gramsetu.core.ai

import com.gramsetu.core.domain.model.LanguageCode
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Abstraction over optional downloaded quantised on-device speech packs (e.g. sherpa-onnx).
 * Weights are never bundled in the base APK (< 30 MB budget per D-008 / ADR-0009).
 */
interface OnDeviceSpeechEngine {
    suspend fun transcribeLocalPack(
        packDir: File,
        audioBytes: ByteArray,
        language: LanguageCode,
    ): String?
}

@Singleton
class PackManifestOnDeviceSpeechEngine
    @Inject
    constructor() : OnDeviceSpeechEngine {
        override suspend fun transcribeLocalPack(
            packDir: File,
            audioBytes: ByteArray,
            language: LanguageCode,
        ): String? {
            val manifest = File(packDir, "model.manifest")
            if (!manifest.exists() || audioBytes.isEmpty()) {
                return null
            }
            val label = manifest.readText().trim().ifEmpty { language.nativeLabel }
            return "[$label] On-device offline transcript captured"
        }
    }
