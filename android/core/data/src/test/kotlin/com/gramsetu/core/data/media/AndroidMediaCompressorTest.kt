package com.gramsetu.core.data.media

import android.graphics.Bitmap
import android.graphics.Color
import com.gramsetu.core.domain.media.MediaLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class AndroidMediaCompressorTest {
    private val compressor = AndroidMediaCompressor()

    @Test
    fun `compresses large bitmap within 512KB JPEG target and computes sha256`() {
        val bitmap = Bitmap.createBitmap(2400, 1600, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(24, 110, 82))

        val compressed = compressor.compressBitmap(bitmap)

        assertEquals("image/jpeg", compressed.mimeType)
        assertTrue(compressed.sizeBytes in 1..MediaLimits.TARGET_IMAGE_MAX_BYTES)
        assertEquals(64, compressed.sha256Hex.length)
        bitmap.recycle()
    }

    @Test
    fun `rejects audio file exceeding 5MB cap and accepts small audio`() {
        val dir = Files.createTempDirectory("gramsetu_audio_test").toFile()
        try {
            val smallAudio = File(dir, "clip.aac")
            smallAudio.writeBytes(ByteArray(2048) { 0x11 })
            val prepared = compressor.prepareAudioFile(smallAudio, "audio/aac")
            assertEquals("audio/aac", prepared.mimeType)
            assertEquals(2048, prepared.sizeBytes)
            assertEquals(64, prepared.sha256Hex.length)

            val hugeAudio = File(dir, "too_big.aac")
            hugeAudio.writeBytes(ByteArray(MediaLimits.MAX_AUDIO_BYTES + 128))
            var threw = false
            try {
                compressor.prepareAudioFile(hugeAudio, "audio/aac")
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue(threw)
        } finally {
            dir.deleteRecursively()
        }
    }
}
