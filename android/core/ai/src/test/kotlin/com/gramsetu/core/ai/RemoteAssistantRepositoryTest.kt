package com.gramsetu.core.ai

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
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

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
            assertNotNull(offline.escalation.contact)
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
