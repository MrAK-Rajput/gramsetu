package com.gramsetu.core.domain.media

object MediaLimits {
    const val MAX_IMAGE_DIMENSION_PX = 1280
    const val TARGET_IMAGE_MAX_BYTES = 512 * 1024
    const val MAX_AUDIO_BYTES = 5 * 1024 * 1024
    const val WIFI_DEFERRAL_THRESHOLD_BYTES = 1_048_576
}

class CompressedMedia(
    val bytes: ByteArray,
    val mimeType: String,
    val sizeBytes: Int,
    val sha256Hex: String,
)

data class MediaUploadRequest(
    val clientUuid: String,
    val localFilePath: String,
    val mimeType: String,
    val isWifiConnected: Boolean,
    val deferLargeMediaToWifi: Boolean = true,
)

sealed interface MediaUploadResult {
    data class Uploaded(val mediaAssetId: String, val objectKey: String) : MediaUploadResult

    data class DeferredForWifi(val reason: String) : MediaUploadResult

    data class Failed(val reason: String) : MediaUploadResult
}
