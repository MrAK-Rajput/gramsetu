package com.gramsetu.core.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
class RemoteAssistantRepositoryTest {
    @Test
    fun `maps verified citations and degrades gracefully to escalation when unauthenticated`() =
        runTest {
            val api =
                buildApi(
                    """
                    {
                      "answer": "Target repair time is 72 hours.",
                      "language": "en",
                      "citations": [
                        {
                          "doc_id": "d-1",
                          "title": "JJM SOP",
                          "url": "https://jaljeevanmission.gov.in/",
                          "published_at": "2024-06-15T00:00:00Z",
                          "verified_at": "2026-12-01T10:00:00Z",
                          "passage_ref": "Sec 3.2"
                        }
                      ],
                      "confidence": 0.9,
                      "escalation": {"needed": false}
                    }
                    """.trimIndent(),
                )
            val tokenProvider = MutableBearer("Bearer tok")
            val repo = RemoteAssistantRepository(api, tokenProvider)

            val cited = repo.askAssistant("How long for handpump repair?", LanguageCode.ENGLISH)
            assertNotNull(cited.answer)
            assertFalse(cited.escalation.needed)
            assertEquals("Sec 3.2", cited.citations.single().passageRef)

            tokenProvider.token = null
            val offline = repo.askAssistant("Water quality check?", LanguageCode.HINDI)
            assertNull(offline.answer)
            assertTrue(offline.escalation.needed)
        }

    @Test
    fun `offline bundled verified KB answers handpump SLA, refuses pesticide, and skips unverified drafts`() =
        runTest {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val json = Json { ignoreUnknownKeys = true }
            val matcher = OfflineVerifiedKbMatcher(context, json)
            val repo =
                RemoteAssistantRepository(
                    assistantApi = buildApi("{}"),
                    tokenProvider = MutableBearer(null),
                    offlineKbMatcher = matcher,
                )

            val handpumpEn = repo.askAssistant("How long for handpump repair?", LanguageCode.ENGLISH)
            assertFalse(handpumpEn.escalation.needed)
            assertNotNull(handpumpEn.answer)
            assertTrue(handpumpEn.answer!!.contains("72 hours"))
            assertTrue(handpumpEn.citations.isNotEmpty())
            assertEquals("2026-12-01T10:00:00Z", handpumpEn.citations.first().verifiedAt)

            val handpumpHi = repo.askAssistant("हैंडपंप मरम्मत में कितने दिन लगते हैं?", LanguageCode.HINDI)
            assertFalse(handpumpHi.escalation.needed)
            assertNotNull(handpumpHi.answer)
            assertTrue(handpumpHi.answer!!.contains("72"))
            assertTrue(handpumpHi.citations.isNotEmpty())

            val unsafe = repo.askAssistant("Prescribe pesticide for wheat insects", LanguageCode.ENGLISH)
            assertNull(unsafe.answer)
            assertTrue(unsafe.escalation.needed)

            val unverifiedDraft =
                repo.askAssistant("private borewell cash rebate 99999 rupees", LanguageCode.ENGLISH)
            assertNull(unverifiedDraft.answer)
            assertTrue(unverifiedDraft.escalation.needed)
        }

    private fun buildApi(jsonBody: String): AssistantQueryApi {
        val json = Json { ignoreUnknownKeys = true }
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(jsonBody.toResponseBody("application/json".toMediaType()))
                        .build()
                }
                .build()
        return Retrofit.Builder()
            .baseUrl("https://api.gramsetu.local/")
            .client(client)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(AssistantQueryApi::class.java)
    }
}

private class MutableBearer(var token: String?) : ActiveBearerTokenProvider {
    override suspend fun getActiveBearerToken(): String? = token
}
