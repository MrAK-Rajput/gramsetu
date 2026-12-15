package com.gramsetu.core.ai

import android.app.ActivityManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.domain.audio.HardwareSpeechTier
import com.gramsetu.core.domain.audio.SpeechPackState
import com.gramsetu.core.domain.model.LanguageCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DeviceTierClassifierTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `2 GB device classifies as cloud recorded audio fallback`() {
        setTotalRamMb(1_950L)
        val classifier = DeviceTierClassifier(context)
        val caps = classifier.inspect(LanguageCode.HINDI)

        assertEquals(HardwareSpeechTier.CLOUD_RECORDED_AUDIO_FALLBACK, caps.tier)
        assertFalse(caps.supportsOnDeviceAsr)
    }

    @Test
    fun `4 GB device requires installed speech pack before enabling on-device ASR`() {
        setTotalRamMb(3_850L)
        val classifier = DeviceTierClassifier(context)
        val dir = classifier.packDirectoryFor(LanguageCode.HINDI)
        dir.deleteRecursively()

        val withoutPack = classifier.inspect(LanguageCode.HINDI)
        assertEquals(HardwareSpeechTier.ON_DEVICE_ELIGIBLE, withoutPack.tier)
        assertEquals(SpeechPackState.NOT_INSTALLED, withoutPack.packState)
        assertFalse(withoutPack.supportsOnDeviceAsr)

        dir.mkdirs()
        File(dir, "model.manifest").writeText("sherpa-onnx-hi-v1")
        val withPack = classifier.inspect(LanguageCode.HINDI)
        assertEquals(SpeechPackState.READY, withPack.packState)
        assertTrue(withPack.supportsOnDeviceAsr)
        dir.deleteRecursively()
    }

    private fun setTotalRamMb(megabytes: Long) {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        info.totalMem = megabytes * 1024L * 1024L
        shadowOf(am).setMemoryInfo(info)
    }
}
