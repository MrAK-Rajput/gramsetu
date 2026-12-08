package com.gramsetu.core.data.media

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.GrievanceLocalEntity
import com.gramsetu.core.data.local.db.ProfileEntity
import com.gramsetu.core.data.remote.MediaUploadApi
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.media.MediaLimits
import com.gramsetu.core.domain.media.MediaUploadRequest
import com.gramsetu.core.domain.media.MediaUploadResult
import com.gramsetu.core.domain.model.SyncStatus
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
class MediaUploadManagerTest {
    private lateinit var context: Context
    private lateinit var database: GramSetuDatabase
    private lateinit var tokenStore: EncryptedTokenStore
    private lateinit var tempDir: File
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
        tempDir = Files.createTempDirectory("gramsetu_upload_mgr").toFile()
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    @Test
    fun `persists media_asset_id in Room after PUT and skips re-upload on retry`() =
        runTest {
            val profileId = UuidV7.generate()
            val grievanceUuid = UuidV7.generate()
            seedProfileAndGrievance(profileId, grievanceUuid)

            var presignCalls = 0
            var storagePutCalls = 0
            val manager =
                buildManager { chain ->
                    val req = chain.request()
                    when {
                        req.url.encodedPath.endsWith("media/upload-url") -> {
                            presignCalls += 1
                            val respJson =
                                """
                                {
                                  "media_asset_id": "asset-uuid-1",
                                  "object_key": "gp-1/u-1/asset-uuid-1.aac",
                                  "upload_url": "https://storage.gramsetu.local/gramsetu-media/asset-uuid-1.aac?sig=abc",
                                  "method": "PUT",
                                  "headers": {"Content-Type": "audio/aac"},
                                  "expires_in_seconds": 900
                                }
                                """.trimIndent()
                            okJsonResponse(req, 201, respJson)
                        }
                        req.method == "PUT" -> {
                            storagePutCalls += 1
                            okJsonResponse(req, 200, "")
                        }
                        else -> okJsonResponse(req, 404, "{}")
                    }
                }

            val audioFile = File(tempDir, "voice.aac").apply { writeBytes(ByteArray(4096) { 0x22 }) }
            val firstResult =
                manager.uploadMediaForGrievance(
                    MediaUploadRequest(
                        clientUuid = grievanceUuid,
                        localFilePath = audioFile.absolutePath,
                        mimeType = "audio/aac",
                        isWifiConnected = false,
                    ),
                )
            assertTrue(firstResult is MediaUploadResult.Uploaded)
            assertEquals("asset-uuid-1", (firstResult as MediaUploadResult.Uploaded).mediaAssetId)
            assertEquals(1, presignCalls)
            assertEquals(1, storagePutCalls)

            val savedRow = database.outboxDao().getGrievance(grievanceUuid)
            assertEquals(listOf("asset-uuid-1"), savedRow?.toDomain(json)?.mediaAssetIds)

            // Retry with persisted media_asset_id must NOT hit presign or PUT again
            val retryResult =
                manager.uploadMediaForGrievance(
                    MediaUploadRequest(
                        clientUuid = grievanceUuid,
                        localFilePath = audioFile.absolutePath,
                        mimeType = "audio/aac",
                        isWifiConnected = false,
                    ),
                )
            assertTrue(retryResult is MediaUploadResult.Uploaded)
            assertEquals(1, presignCalls)
            assertEquals(1, storagePutCalls)
        }

    @Test
    fun `defers large media upload when not on Wi-Fi`() =
        runTest {
            val profileId = UuidV7.generate()
            val grievanceUuid = UuidV7.generate()
            seedProfileAndGrievance(profileId, grievanceUuid)

            var networkTouched = false
            val manager =
                buildManager { chain ->
                    networkTouched = true
                    okJsonResponse(chain.request(), 500, "{}")
                }

            val largeAudio =
                File(tempDir, "large.aac").apply {
                    writeBytes(ByteArray(MediaLimits.WIFI_DEFERRAL_THRESHOLD_BYTES + 2048) { 0x33 })
                }
            val result =
                manager.uploadMediaForGrievance(
                    MediaUploadRequest(
                        clientUuid = grievanceUuid,
                        localFilePath = largeAudio.absolutePath,
                        mimeType = "audio/aac",
                        isWifiConnected = false,
                        deferLargeMediaToWifi = true,
                    ),
                )
            assertTrue(result is MediaUploadResult.DeferredForWifi)
            assertEquals(false, networkTouched)
        }

    private suspend fun seedProfileAndGrievance(
        profileId: String,
        grievanceUuid: String,
    ) {
        database.profileDao().insertAndActivate(
            ProfileEntity(
                id = profileId,
                tenantId = "gp-1",
                username = "resident_media",
                displayName = "Resident",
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
        tokenStore.saveTokens(profileId, accessToken = "jwt-media", refreshToken = null)
        database.outboxDao().insertGrievance(
            GrievanceLocalEntity(
                clientUuid = grievanceUuid,
                tenantId = "gp-1",
                reporterId = profileId,
                operatorId = null,
                consentLogId = null,
                channel = "voice",
                category = "water",
                description = "Voice note attached",
                mediaAssetIdsJson = "[]",
                localMediaPathsJson = "[]",
                latitude = null,
                longitude = null,
                syncStatus = SyncStatus.SAVED_ON_DEVICE.name,
                serverTrackingId = null,
                createdAtEpochMs = 10L,
                updatedAtEpochMs = 10L,
            ),
        )
    }

    private fun buildManager(interceptor: Interceptor): MediaUploadManager {
        val client = OkHttpClient.Builder().addInterceptor(interceptor).build()
        val api =
            Retrofit.Builder()
                .baseUrl("https://api.gramsetu.local/")
                .client(client)
                .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
                .build()
                .create(MediaUploadApi::class.java)
        return MediaUploadManager(
            compressor = AndroidMediaCompressor(),
            mediaUploadApi = api,
            okHttpClient = client,
            database = database,
            tokenStore = tokenStore,
            json = json,
        )
    }

    private fun okJsonResponse(
        req: okhttp3.Request,
        code: Int,
        body: String,
    ): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("Status")
            .body(body.toResponseBody("application/json".toMediaType()))
            .build()
    }
}
