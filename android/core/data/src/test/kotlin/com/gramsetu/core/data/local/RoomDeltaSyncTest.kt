package com.gramsetu.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.remote.DeltaSyncApi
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
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class RoomDeltaSyncTest {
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
    fun `delta sync applies upserts, removes tombstoned notices, and preserves cache offline`() =
        runTest {
            val tenantId = "0193a8f0-0000-7000-8000-000000000001"
            var mode = "INITIAL"
            val repo =
                buildRepo { chain ->
                    val req = chain.request()
                    val body = deltaPayloadForMode(req.url.encodedPath, mode, tenantId)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }

            val initial = repo.syncNotices(tenantId)
            assertFalse(initial.offlineFallback)
            assertEquals(2, initial.appliedCount)
            assertEquals(2, repo.observeNotices(tenantId).first().size)
            val freshnessAfterInitial = repo.observeFreshness(tenantId, "notices").first()
            assertEquals("cur-1", freshnessAfterInitial?.cursor)
            assertNotNull(freshnessAfterInitial?.lastFetchedAtEpochMs)

            // Airplane mode / IOException preserves existing cached notices & prior timestamp
            mode = "OFFLINE"
            val offlineOutcome = repo.syncNotices(tenantId, bearerToken = "guest-tok")
            assertTrue(offlineOutcome.offlineFallback)
            assertEquals(2, repo.observeNotices(tenantId).first().size)
            assertEquals(
                freshnessAfterInitial?.lastFetchedAtEpochMs,
                repo.observeFreshness(tenantId, "notices").first()?.lastFetchedAtEpochMs,
            )

            // Reconnect and process expiry tombstone for notice-1
            mode = "TOMBSTONE"
            val tombstoneOutcome = repo.syncNotices(tenantId, bearerToken = "guest-tok")
            assertFalse(tombstoneOutcome.offlineFallback)
            assertEquals(1, tombstoneOutcome.tombstoneCount)
            val remaining = repo.observeNotices(tenantId).first()
            assertEquals(listOf("notice-2"), remaining.map { it.id })
        }

    @Test
    fun `delta sync applies verified scheme upserts and removes tombstoned schemes`() =
        runTest {
            val tenantId = "0193a8f0-0000-7000-8000-000000000001"
            var mode = "INITIAL"
            val repo =
                buildRepo { chain ->
                    val req = chain.request()
                    val body = schemePayloadForMode(req.url.encodedPath, mode)
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }

            val initial = repo.syncSchemes(tenantId)
            assertFalse(initial.offlineFallback)
            assertEquals(1, initial.appliedCount)
            assertEquals(listOf("sch-1"), repo.observeSchemes().first().map { it.id })
            assertEquals("sc-1", repo.observeFreshness(tenantId, "schemes").first()?.cursor)

            mode = "TOMBSTONE"
            val retired = repo.syncSchemes(tenantId, bearerToken = "guest-tok")
            assertEquals(1, retired.tombstoneCount)
            assertEquals(emptyList<String>(), repo.observeSchemes().first().map { it.id })
        }

    private fun buildRepo(interceptor: Interceptor): RoomDeltaSyncRepository {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val api =
            Retrofit.Builder()
                .baseUrl("https://api.gramsetu.local/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(DeltaSyncApi::class.java)
        return RoomDeltaSyncRepository(
            deltaSyncDao = database.deltaSyncDao(),
            deltaSyncApi = api,
            profileDao = database.profileDao(),
            tokenStore = tokenStore,
            json = json,
            guestModeStateStore = GuestModeStateStore(ApplicationProvider.getApplicationContext()),
        )
    }

    private fun deltaPayloadForMode(
        path: String,
        mode: String,
        tenantId: String,
    ): String {
        return when {
            path.endsWith("auth/guest") -> """{"access_token":"guest-tok"}"""
            mode == "OFFLINE" -> throw IOException("Airplane mode")
            mode == "TOMBSTONE" ->
                """
                {
                  "resource": "notices",
                  "cursor": "cur-2",
                  "has_more": false,
                  "server_time": "2026-12-09T02:00:00Z",
                  "items": [
                    {
                      "id": "notice-1",
                      "resource": "notices",
                      "tombstone": true,
                      "updated_at": "2026-12-09T02:00:00Z",
                      "payload": {}
                    }
                  ]
                }
                """.trimIndent()
            else ->
                """
                {
                  "resource": "notices",
                  "cursor": "cur-1",
                  "has_more": false,
                  "server_time": "2026-12-09T01:00:00Z",
                  "items": [
                    {
                      "id": "notice-1",
                      "resource": "notices",
                      "tombstone": false,
                      "updated_at": "2026-12-09T01:00:00Z",
                      "payload": {
                        "tenant_id": "$tenantId",
                        "category": "water",
                        "title": "Tank Maintenance",
                        "body": "Supply resumes 5 PM",
                        "publish_at": "2026-12-09T00:00:00Z",
                        "status": "published"
                      }
                    },
                    {
                      "id": "notice-2",
                      "resource": "notices",
                      "tombstone": false,
                      "updated_at": "2026-12-09T01:05:00Z",
                      "payload": {
                        "tenant_id": "$tenantId",
                        "category": "gram_sabha",
                        "title": "Gram Sabha",
                        "body": "Friday 11 AM",
                        "publish_at": "2026-12-09T00:00:00Z",
                        "status": "published"
                      }
                    }
                  ]
                }
                """.trimIndent()
        }
    }

    private fun schemePayloadForMode(
        path: String,
        mode: String,
    ): String {
        return when {
            path.endsWith("auth/guest") -> """{"access_token":"guest-tok"}"""
            mode == "TOMBSTONE" ->
                """
                {
                  "resource": "schemes",
                  "cursor": "sc-2",
                  "has_more": false,
                  "server_time": "2026-12-09T03:00:00Z",
                  "items": [
                    {
                      "id": "sch-1",
                      "resource": "schemes",
                      "tombstone": true,
                      "updated_at": "2026-12-09T03:00:00Z",
                      "payload": {}
                    }
                  ]
                }
                """.trimIndent()
            else ->
                """
                {
                  "resource": "schemes",
                  "cursor": "sc-1",
                  "has_more": false,
                  "server_time": "2026-12-09T02:00:00Z",
                  "items": [
                    {
                      "id": "sch-1",
                      "resource": "schemes",
                      "tombstone": false,
                      "updated_at": "2026-12-09T02:00:00Z",
                      "payload": {
                        "title": "Jal Jeevan Mission",
                        "source_url": "https://jaljeevanmission.gov.in",
                        "publisher": "MoJS",
                        "language": "en",
                        "sector": "water",
                        "verified_at": "2026-12-09T01:00:00Z",
                        "status": "verified"
                      }
                    }
                  ]
                }
                """.trimIndent()
        }
    }
}
