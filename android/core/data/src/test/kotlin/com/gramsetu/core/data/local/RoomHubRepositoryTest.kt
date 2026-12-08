package com.gramsetu.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.remote.PanchayatHubApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.io.IOException
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class RoomHubRepositoryTest {
    private lateinit var context: Context
    private lateinit var database: GramSetuDatabase
    private lateinit var tokenStore: EncryptedTokenStore
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        database =
            Room.inMemoryDatabaseBuilder(context, GramSetuDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        tokenStore = EncryptedTokenStore(context)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `refreshes hub caches with offline audio file, hides expired notices, and preserves cache offline`() =
        runTest {
            val tenantId = "0193a8f0-0000-7000-8000-000000000001"
            var offline = false
            val repo =
                buildRepo { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    if (offline) {
                        throw IOException("Airplane mode")
                    }
                    when {
                        path.endsWith("audio-1.wav") -> binaryResponse(req, "RIFFWAVE".toByteArray(), "audio/wav")
                        else -> jsonResponse(req, mockHubJson(path, tenantId))
                    }
                }

            val refreshOutcome = repo.refreshHub(tenantId)
            assertFalse(refreshOutcome.offlineFallback)
            assertNotNull(refreshOutcome.fetchedAtEpochMs)

            // Active notice visible at T < expires_at; cached audio written to filesDir
            val beforeExpiry = Instant.parse("2026-12-09T02:00:00Z").toEpochMilli()
            val notices = repo.observeActiveNotices(tenantId, beforeExpiry).first()
            assertEquals(listOf("n-active"), notices.map { it.id })
            val audioPath = notices.first().localAudioPath
            assertNotNull(audioPath)
            assertTrue(File(audioPath!!).exists())

            // Client automatically hides notice once current clock crosses expires_at
            val afterExpiry = Instant.parse("2026-12-15T00:00:00Z").toEpochMilli()
            assertTrue(repo.observeActiveNotices(tenantId, afterExpiry).first().isEmpty())

            // Directory, works, charter, weather, mandi, portals cached accurately
            assertEquals("Dr. Asha", repo.observeDirectory(tenantId).first().first().name)
            assertEquals("Drainage Repair", repo.observeWorks(tenantId).first().first().title)
            assertEquals(1, repo.observeCharter(tenantId).first()?.services?.size)
            assertEquals(28.0, repo.observeWeather(tenantId).first()?.temperatureC)
            assertEquals("Wheat", repo.observeMandi(tenantId).first()?.commodities?.first()?.name)
            assertEquals(1, repo.observePortals(tenantId).first()?.links?.size)

            // Airplane mode preserves previously cached cards & previous fetchedAtEpochMs
            offline = true
            val offlineResult = repo.refreshHub(tenantId)
            assertTrue(offlineResult.offlineFallback)
            assertEquals(refreshOutcome.fetchedAtEpochMs, offlineResult.fetchedAtEpochMs)
            assertNotNull(repo.observeWeather(tenantId).first())
            assertEquals(1, repo.observeActiveNotices(tenantId, beforeExpiry).first().size)
        }

    private fun buildRepo(interceptor: Interceptor): RoomHubRepository {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val api =
            Retrofit.Builder()
                .baseUrl("https://api.gramsetu.local/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(PanchayatHubApi::class.java)
        return RoomHubRepository(context, database, api, client, tokenStore, json)
    }

    private fun mockHubJson(
        path: String,
        tenantId: String,
    ): String {
        return when {
            path.endsWith("auth/guest") -> """{"access_token":"guest-hub"}"""
            path.endsWith("v1/notices") ->
                """
                {
                  "server_time": "2026-12-09T01:00:00Z",
                  "items": [
                    {
                      "id": "n-active",
                      "tenant_id": "$tenantId",
                      "category": "water",
                      "title": "Water Supply",
                      "body": "Morning 6-8 AM",
                      "audio_asset_id": "audio-1",
                      "audio_url": "https://storage.gramsetu.local/audio-1.wav",
                      "publish_at": "2026-12-09T00:00:00Z",
                      "expires_at": "2026-12-10T00:00:00Z",
                      "status": "published",
                      "updated_at": "2026-12-09T01:00:00Z"
                    }
                  ]
                }
                """.trimIndent()
            path.endsWith("v1/directory") ->
                """
                {
                  "server_time": "2026-12-09T01:00:00Z",
                  "items": [
                    {
                      "id": "d-1", "tenant_id": "$tenantId",
                      "name": "Dr. Asha", "role_type": "anm", "contact": "9900112233",
                      "updated_at": "2026-12-09T01:00:00Z"
                    }
                  ]
                }
                """.trimIndent()
            path.endsWith("v1/works") ->
                """
                {
                  "server_time": "2026-12-09T01:00:00Z",
                  "items": [
                    {
                      "id": "w-1", "tenant_id": "$tenantId",
                      "title": "Drainage Repair", "status": "in_progress",
                      "budget_text": "INR 50,000", "updated_at": "2026-12-09T01:00:00Z"
                    }
                  ]
                }
                """.trimIndent()
            path.endsWith("v1/charter") ->
                """
                {
                  "tenant_id": "$tenantId",
                  "fetched_at": "2026-12-09T01:00:00Z",
                  "services": [
                    {
                      "service_name": "Handpump Repair",
                      "department": "Water",
                      "sla_days": 3,
                      "fee_text": "Free",
                      "required_docs": ["Ward detail"]
                    }
                  ]
                }
                """.trimIndent()
            else -> mockFeedJson(path, tenantId)
        }
    }

    private fun mockFeedJson(
        path: String,
        tenantId: String,
    ): String {
        return when {
            path.endsWith("v1/feeds/weather") ->
                """
                {
                  "tenant_id": "$tenantId", "source_type": "weather",
                  "fetched_at": "2026-12-09T01:00:00Z", "stale": false,
                  "payload": {"station": "Rampur", "temperature_c": 28.0, "humidity_pct": 60, "forecast": "Sunny"}
                }
                """.trimIndent()
            path.endsWith("v1/feeds/mandi") ->
                """
                {
                  "tenant_id": "$tenantId", "source_type": "mandi",
                  "fetched_at": "2026-12-09T01:00:00Z", "stale": false,
                  "payload": {
                    "market": "Sitapur Mandi", "state": "UP", "unit": "INR/Quintal",
                    "commodities": [{"name": "Wheat", "modal_price": 2325}]
                  }
                }
                """.trimIndent()
            else ->
                """
                {
                  "tenant_id": "$tenantId", "source_type": "portal",
                  "fetched_at": "2026-12-09T01:00:00Z", "stale": false,
                  "payload": {
                    "state": "UP",
                    "links": [
                      {
                        "id": "egramswaraj", "title": "eGramSwaraj",
                        "url": "https://egramswaraj.gov.in/", "category": "works", "read_only": true
                      }
                    ]
                  }
                }
                """.trimIndent()
        }
    }

    private fun jsonResponse(
        req: okhttp3.Request,
        body: String,
    ): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun binaryResponse(
        req: okhttp3.Request,
        bytes: ByteArray,
        mime: String,
    ): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(200)
            .message("OK")
            .body(bytes.toResponseBody(mime.toMediaType()))
            .build()
    }
}
