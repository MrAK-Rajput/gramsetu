package com.gramsetu.core.ai

import android.app.ActivityManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.repository.ActiveBearerTokenProvider
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File

@RunWith(RobolectricTestRunner::class)
class TieredSpeechCoordinatorTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    @Test
    fun `4 GB with pack runs on-device while 2 GB falls back to cloud transcribe API`() =
        runTest {
            var cloudCalls = 0
            val api =
                buildFakeApi {
                    cloudCalls++
                    """{"text":"हैंडपंप खराब है","language":"hi","confidence":0.92,"provider":"local_fallback"}"""
                }
            val tokenProvider = FakeBearerProvider("Bearer jwt-tok")
            val classifier = DeviceTierClassifier(context)
            val fakeLocalEngine =
                object : OnDeviceSpeechEngine {
                    override suspend fun transcribeLocalPack(
                        packDir: java.io.File,
                        audioBytes: ByteArray,
                        language: LanguageCode,
                    ): String? = if (audioBytes.isNotEmpty()) "हैंडपंप तीन दिन से खराब है" else null
                }
            val coordinator =
                TieredSpeechCoordinator(
                    classifier = classifier,
                    onDeviceEngine = fakeLocalEngine,
                    transcribeApi = api,
                    tokenProvider = tokenProvider,
                    audioPromptPlayer = NoopAudioPlayer(),
                )

            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val sampleAudio = byteArrayOf(1, 2, 3, 4)

            // Case 0: PackManifestOnDeviceSpeechEngine never returns canned fake text
            val stubPackDir = classifier.packDirectoryFor(LanguageCode.HINDI).apply { mkdirs() }
            File(stubPackDir, "model.manifest").writeText("sherpa-onnx-hi")
            assertNull(
                PackManifestOnDeviceSpeechEngine().transcribeLocalPack(
                    stubPackDir,
                    sampleAudio,
                    LanguageCode.HINDI,
                ),
            )

            // Case 1: >= 3 GB + installed pack + real decoder runs on-device without hitting cloud
            setRam(am, 3_900L)
            val onDeviceResult = coordinator.transcribeRecordedAudio(sampleAudio, LanguageCode.HINDI)
            assertEquals("हैंडपंप तीन दिन से खराब है", onDeviceResult)
            assertEquals(0, cloudCalls)
            stubPackDir.deleteRecursively()

            // Case 2: 2 GB phone uses recorded-audio cloud fallback endpoint
            setRam(am, 1_950L)
            val cloudResult = coordinator.transcribeRecordedAudio(sampleAudio, LanguageCode.HINDI)
            assertEquals("हैंडपंप खराब है", cloudResult)
            assertEquals(1, cloudCalls)

            // Case 3: Guest / unauthenticated returns null gracefully so offline save proceeds
            tokenProvider.token = null
            assertNull(coordinator.transcribeRecordedAudio(sampleAudio, LanguageCode.HINDI))
        }

    private fun setRam(
        am: ActivityManager,
        megabytes: Long,
    ) {
        val info = ActivityManager.MemoryInfo()
        info.totalMem = megabytes * 1024L * 1024L
        shadowOf(am).setMemoryInfo(info)
    }

    private fun buildFakeApi(jsonProvider: () -> String): AssistantTranscribeApi {
        val json = Json { ignoreUnknownKeys = true }
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(jsonProvider().toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()
        return Retrofit.Builder()
            .baseUrl("https://api.gramsetu.local/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AssistantTranscribeApi::class.java)
    }
}

private class FakeBearerProvider(var token: String?) : ActiveBearerTokenProvider {
    override suspend fun getActiveBearerToken(): String? = token
}

private class NoopAudioPlayer : AudioPromptPlayer {
    override fun speak(
        text: String,
        language: LanguageCode,
    ) = Unit

    override fun stop() = Unit
}
