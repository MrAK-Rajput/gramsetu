package com.gramsetu.core.data.media

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.gramsetu.core.domain.media.CompressedMedia
import com.gramsetu.core.domain.media.MediaLimits
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Downscales and compresses image attachments and validates audio payload limits with SHA-256 checksums.
 */
@Singleton
class AndroidMediaCompressor
    @Inject
    constructor() {
        fun compressImageFile(file: File): CompressedMedia {
            require(file.exists() && file.isFile) { "Image file does not exist: ${file.name}" }
            val decoded =
                BitmapFactory.decodeFile(file.absolutePath)
                    ?: throw IllegalArgumentException("Could not decode image: ${file.name}")
            return compressBitmap(decoded)
        }

        fun compressBitmap(bitmap: Bitmap): CompressedMedia {
            val maxDim = max(bitmap.width, bitmap.height)
            val scaled =
                if (maxDim > MediaLimits.MAX_IMAGE_DIMENSION_PX) {
                    val scale = MediaLimits.MAX_IMAGE_DIMENSION_PX.toFloat() / maxDim.toFloat()
                    val targetWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
                    val targetHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
                    Bitmap.createScaledBitmap(bitmap, targetWidth, targetHeight, true)
                } else {
                    bitmap
                }

            var encodedBytes = ByteArray(0)
            for (quality in JPEG_QUALITY_STEPS) {
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
                encodedBytes = out.toByteArray()
                if (encodedBytes.size <= MediaLimits.TARGET_IMAGE_MAX_BYTES) {
                    break
                }
            }
            if (scaled !== bitmap) {
                scaled.recycle()
            }
            return CompressedMedia(
                bytes = encodedBytes,
                mimeType = "image/jpeg",
                sizeBytes = encodedBytes.size,
                sha256Hex = sha256Hex(encodedBytes),
            )
        }

        fun prepareAudioFile(
            file: File,
            mimeType: String,
        ): CompressedMedia {
            require(file.exists() && file.isFile) { "Audio file does not exist: ${file.name}" }
            val fileLength = file.length()
            require(fileLength in 1L..MediaLimits.MAX_AUDIO_BYTES.toLong()) {
                "Audio file size ($fileLength bytes) exceeds ${MediaLimits.MAX_AUDIO_BYTES} byte cap."
            }
            val bytes = file.readBytes()
            return CompressedMedia(
                bytes = bytes,
                mimeType = mimeType,
                sizeBytes = bytes.size,
                sha256Hex = sha256Hex(bytes),
            )
        }

        private fun sha256Hex(bytes: ByteArray): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return digest.joinToString(separator = "") { "%02x".format(it) }
        }

        private companion object {
            val JPEG_QUALITY_STEPS = listOf(85, 70, 55, 40, 25)
        }
    }
