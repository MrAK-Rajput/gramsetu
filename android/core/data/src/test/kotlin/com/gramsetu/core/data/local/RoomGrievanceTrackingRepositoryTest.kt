package com.gramsetu.core.data.local

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.remote.GrievanceTrackingApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.sync.UuidV7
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
class RoomGrievanceTrackingRepositoryTest {
    private lateinit var context: Context
    private lateinit var database: GramSetuDatabase
    private lateinit var tokenStore: EncryptedTokenStore
    private val json = Json { ignoreUnknownKeys = true }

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
    fun `tracks public grievance timeline and sends Idempotency-Key on reopen and feedback`() =
        runTest {
            val profileId = UuidV7.generate()
            database.profileDao().insertAndActivate(
                ProfileEntity(
                    id = profileId,
                    tenantId = "gp-1",
                    username = "sita",
                    displayName = "Sita",
                    pinHash = "h",
                    pinSalt = "s",
                    language = "hi",
                    ward = null,
                    role = "resident",
                    failedPinAttempts = 0,
                    lockedUntilEpochMs = null,
                    isActiveSession = true,
                    createdAtEpochMs = 1L,
                ),
            )
            tokenStore.saveTokens(profileId, accessToken = "jwt-griev", refreshToken = null)

            val capturedKeys = mutableListOf<String?>()
            val repo =
                buildRepo { chain ->
                    val req = chain.request()
                    val path = req.url.encodedPath
                    if (req.method == "POST") {
                        capturedKeys.add(req.header("Idempotency-Key"))
                    }
                    val body =
                        when {
                            path.contains("/track/") ->
                                """
                                {
                                  "id": "g-1",
                                  "tracking_id": "GS-2026-1234",
                                  "tenant_id": "gp-1",
                                  "category": "water",
                                  "status": "RESOLVED",
                                  "priority": "high",
                                  "created_at": "2026-12-09T00:00:00Z",
                                  "updated_at": "2026-12-09T01:00:00Z",
                                  "events": [
                                    {"from_status": null, "to_status": "SUBMITTED", "created_at": "2026-12-09T00:00:00Z"},
                                    {"from_status": "SUBMITTED", "to_status": "RESOLVED", "created_at": "2026-12-09T01:00:00Z"}
                                  ]
                                }
                                """.trimIndent()
                            path.endsWith("/reopen") ->
                                """{"id":"g-1","tracking_id":"GS-2026-1234","status":"REOPENED"}"""
                            path.endsWith("/verify") ->
                                """{"id":"g-1","tracking_id":"GS-2026-1234","status":"VERIFIED_CLOSED"}"""
                            else ->
                                """{"id":"evt-1","to_status":"RESOLVED","note":"Good fix"}"""
                        }
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }

            val tracked = repo.trackByTrackingId("gs-2026-1234")
            assertNotNull(tracked)
            assertEquals("g-1", tracked?.id)
            assertEquals("GS-2026-1234", tracked?.trackingId)
            assertEquals(2, tracked?.events?.size)

            assertTrue(repo.verifyResolution("g-1", 5, "All working"))
            assertTrue(repo.reopenGrievance("g-1", "Leaking again"))
            assertTrue(repo.submitFeedback("g-1", 5, "Repaired quickly"))
            assertEquals(3, capturedKeys.size)
            assertTrue(capturedKeys.all { !it.isNullOrBlank() })
        }

    private fun buildRepo(interceptor: Interceptor): RoomGrievanceTrackingRepository {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val api =
            Retrofit.Builder()
                .baseUrl("https://api.gramsetu.local/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(GrievanceTrackingApi::class.java)
        return RoomGrievanceTrackingRepository(
            trackingApi = api,
            profileDao = database.profileDao(),
            tokenStore = tokenStore,
            json = Json { ignoreUnknownKeys = true },
            guestModeStateStore = GuestModeStateStore(ApplicationProvider.getApplicationContext()),
        )
    }
}
