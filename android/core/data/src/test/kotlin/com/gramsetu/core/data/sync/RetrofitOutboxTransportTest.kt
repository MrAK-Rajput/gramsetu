package com.gramsetu.core.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.QueuedGrievancePayload
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.media.AndroidMediaCompressor
import com.gramsetu.core.data.media.MediaUploadManager
import com.gramsetu.core.data.remote.GrievanceSyncApi
import com.gramsetu.core.data.remote.MediaUploadApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.sync.OutboxDispatchResult
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.OutboxItem
import com.gramsetu.core.domain.sync.UuidV7
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

@RunWith(RobolectricTestRunner::class)
class RetrofitOutboxTransportTest {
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
    fun `dispatches grievance with Idempotency-Key and maps tracking id`() =
        runTest {
            val profileId = UuidV7.generate()
            database.profileDao().insertAndActivate(
                ProfileEntity(
                    id = profileId,
                    tenantId = "0193a8f0-0000-7000-8000-000000000001",
                    username = "asha",
                    displayName = "Asha",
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
            tokenStore.saveTokens(profileId, accessToken = "jwt-test-token", refreshToken = "r")

            var capturedIdempotencyKey: String? = null
            var capturedAuth: String? = null
            val interceptor =
                Interceptor { chain ->
                    val req = chain.request()
                    capturedIdempotencyKey = req.header("Idempotency-Key")
                    capturedAuth = req.header("Authorization")
                    val body =
                        """
                        {
                          "id": "0193a8f0-1111-7000-8000-000000000099",
                          "client_uuid": "$capturedIdempotencyKey",
                          "tracking_id": "GS-2026-ABCD1234",
                          "tenant_id": "0193a8f0-0000-7000-8000-000000000001",
                          "status": "SUBMITTED",
                          "created_at": "2026-12-09T00:00:00Z"
                        }
                        """.trimIndent()
                    Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(201)
                        .message("Created")
                        .body(body.toResponseBody("application/json".toMediaType()))
                        .build()
                }
            val transport = buildTransport(interceptor)

            val itemUuid = UuidV7.generate()
            val result = transport.dispatch(sampleOutboxItem(profileId, itemUuid))

            assertEquals(itemUuid, capturedIdempotencyKey)
            assertEquals("Bearer jwt-test-token", capturedAuth)
            assertTrue(result is OutboxDispatchResult.Acknowledged)
            val ack = result as OutboxDispatchResult.Acknowledged
            assertEquals("0193a8f0-1111-7000-8000-000000000099", ack.serverId)
            assertEquals("GS-2026-ABCD1234", ack.serverTrackingId)
        }

    @Test
    fun `maps 503 to TransientFailure and 422 to PermanentFailure`() =
        runTest {
            val profileId = UuidV7.generate()
            database.profileDao().insertAndActivate(
                ProfileEntity(
                    id = profileId,
                    tenantId = "0193a8f0-0000-7000-8000-000000000001",
                    username = "asha2",
                    displayName = "Asha",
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
            tokenStore.saveTokens(profileId, accessToken = "jwt-2", refreshToken = null)

            var responseCode = 503
            val transport =
                buildTransport { chain ->
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(responseCode)
                        .message("Status")
                        .body("{}".toResponseBody("application/json".toMediaType()))
                        .build()
                }

            val transient = transport.dispatch(sampleOutboxItem(profileId, UuidV7.generate()))
            assertTrue(transient is OutboxDispatchResult.TransientFailure)

            responseCode = 422
            val permanent = transport.dispatch(sampleOutboxItem(profileId, UuidV7.generate()))
            assertTrue(permanent is OutboxDispatchResult.PermanentFailure)
        }

    private fun buildTransport(interceptor: Interceptor): RetrofitOutboxTransport {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val retrofit =
            Retrofit.Builder()
                .baseUrl("https://api.gramsetu.local/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
        val api = retrofit.create(GrievanceSyncApi::class.java)
        val mediaApi = retrofit.create(MediaUploadApi::class.java)
        val mediaUploadManager =
            MediaUploadManager(
                compressor = AndroidMediaCompressor(),
                mediaUploadApi = mediaApi,
                okHttpClient = client,
                database = database,
                tokenStore = tokenStore,
                json = json,
            )
        return RetrofitOutboxTransport(api, database.profileDao(), tokenStore, mediaUploadManager, json)
    }

    private fun sampleOutboxItem(
        profileId: String,
        entityUuid: String,
    ): OutboxItem {
        val payload =
            QueuedGrievancePayload(
                clientUuid = entityUuid,
                tenantId = "0193a8f0-0000-7000-8000-000000000001",
                reporterId = profileId,
                operatorId = null,
                consentLogId = null,
                channel = "app",
                category = "water",
                description = "Pump broken in ward 2",
            )
        return OutboxItem(
            id = 1L,
            entityType = OutboxEntityType.GRIEVANCE,
            entityUuid = entityUuid,
            payloadJson = json.encodeToString(payload),
            state = SyncStatus.SAVED_ON_DEVICE,
            attempts = 0,
            nextRetryAtEpochMs = 0L,
            lastError = null,
            createdAtEpochMs = 10L,
        )
    }
}
