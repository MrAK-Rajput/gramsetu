package com.gramsetu.core.data.media

import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.GrievanceLocalEntity
import com.gramsetu.core.data.remote.MediaUploadApi
import com.gramsetu.core.data.remote.MediaUploadUrlRequestDto
import com.gramsetu.core.data.remote.MediaUploadUrlResponseDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.media.CompressedMedia
import com.gramsetu.core.domain.media.MediaLimits
import com.gramsetu.core.domain.media.MediaUploadRequest
import com.gramsetu.core.domain.media.MediaUploadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Coordinates compression, Wi-Fi deferral, presigned upload, and local Room `media_asset_id` persistence.
 */
@Singleton
class MediaUploadManager
    @Inject
    constructor(
        private val compressor: AndroidMediaCompressor,
        private val mediaUploadApi: MediaUploadApi,
        private val okHttpClient: OkHttpClient,
        private val database: GramSetuDatabase,
        private val tokenStore: EncryptedTokenStore,
        private val json: Json,
    ) {
        suspend fun uploadMediaForGrievance(request: MediaUploadRequest): MediaUploadResult {
            val existing = database.outboxDao().getGrievance(request.clientUuid)?.toDomain(json)
            val persistedIds = existing?.mediaAssetIds.orEmpty()
            val outcome: MediaUploadResult =
                if (persistedIds.isNotEmpty()) {
                    MediaUploadResult.Uploaded(
                        mediaAssetId = persistedIds.first(),
                        objectKey = "persisted",
                    )
                } else {
                    performUpload(request, persistedIds)
                }
            return outcome
        }

        suspend fun ensureUploadedForGrievance(
            clientUuid: String,
            isWifiConnected: Boolean = true,
        ): MediaUploadResult? {
            val row = database.outboxDao().getGrievance(clientUuid)?.toDomain(json)
            return ensureUploadedMedia(
                clientUuid = clientUuid,
                persistedIds = row?.mediaAssetIds.orEmpty(),
                localPaths = row?.localMediaPaths.orEmpty(),
                isGrievance = true,
                isWifiConnected = isWifiConnected,
            )
        }

        suspend fun ensureUploadedForInspectionReport(
            clientUuid: String,
            isWifiConnected: Boolean = true,
        ): MediaUploadResult? {
            val row = database.inspectionDao().getReport(clientUuid)?.toDomain(json)
            return ensureUploadedMedia(
                clientUuid = clientUuid,
                persistedIds = row?.evidenceAssetIds.orEmpty(),
                localPaths = row?.localEvidencePaths.orEmpty(),
                isGrievance = false,
                isWifiConnected = isWifiConnected,
            )
        }

        private suspend fun ensureUploadedMedia(
            clientUuid: String,
            persistedIds: List<String>,
            localPaths: List<String>,
            isGrievance: Boolean,
            isWifiConnected: Boolean,
        ): MediaUploadResult? {
            val result: MediaUploadResult? =
                when {
                    persistedIds.isNotEmpty() -> MediaUploadResult.Uploaded(persistedIds.first(), "persisted")
                    localPaths.isEmpty() -> null
                    else -> {
                        val firstPath = localPaths.first()
                        val isImage =
                            firstPath.endsWith(".jpg", ignoreCase = true) ||
                                firstPath.endsWith(".jpeg", ignoreCase = true)
                        val mime = if (isImage) "image/jpeg" else "audio/aac"
                        performUpload(
                            request =
                                MediaUploadRequest(
                                    clientUuid = clientUuid,
                                    localFilePath = firstPath,
                                    mimeType = mime,
                                    isWifiConnected = isWifiConnected,
                                ),
                            existingIds = persistedIds,
                            isGrievance = isGrievance,
                        )
                    }
                }
            return result
        }

        private suspend fun performUpload(
            request: MediaUploadRequest,
            existingIds: List<String>,
            isGrievance: Boolean = true,
        ): MediaUploadResult {
            val media = prepareMedia(File(request.localFilePath), request.mimeType)
            val result: MediaUploadResult =
                if (media == null) {
                    MediaUploadResult.Failed("Unsupported or invalid media file")
                } else if (
                    request.deferLargeMediaToWifi &&
                    !request.isWifiConnected &&
                    media.sizeBytes > MediaLimits.WIFI_DEFERRAL_THRESHOLD_BYTES
                ) {
                    MediaUploadResult.DeferredForWifi("Large media (> 1 MB) deferred until Wi-Fi")
                } else {
                    presignAndPut(request.clientUuid, media, existingIds, isGrievance)
                }
            return result
        }

        private fun prepareMedia(
            file: File,
            mimeType: String,
        ): CompressedMedia? {
            return runCatching {
                if (mimeType.startsWith("image/")) {
                    compressor.compressImageFile(file)
                } else {
                    compressor.prepareAudioFile(file, mimeType)
                }
            }.getOrNull()
        }

        private suspend fun presignAndPut(
            clientUuid: String,
            media: CompressedMedia,
            existingIds: List<String>,
            isGrievance: Boolean = true,
        ): MediaUploadResult {
            val activeProfile = database.profileDao().getActive()
            val tokens = activeProfile?.let { tokenStore.getTokens(it.id) }
            val outcome: MediaUploadResult =
                if (tokens == null) {
                    MediaUploadResult.Failed("Missing active profile authentication token")
                } else {
                    executePresignedUpload(clientUuid, "Bearer ${tokens.accessToken}", media, existingIds, isGrievance)
                }
            return outcome
        }

        private suspend fun executePresignedUpload(
            clientUuid: String,
            bearer: String,
            media: CompressedMedia,
            existingIds: List<String>,
            isGrievance: Boolean,
        ): MediaUploadResult {
            return try {
                val presignResp =
                    mediaUploadApi.createUploadUrl(
                        bearerToken = bearer,
                        body =
                            MediaUploadUrlRequestDto(
                                clientUuid = clientUuid,
                                mime = media.mimeType,
                                sizeBytes = media.sizeBytes,
                                checksum = media.sha256Hex,
                            ),
                    )
                val body = presignResp.body()
                if (!presignResp.isSuccessful || body == null) {
                    MediaUploadResult.Failed("Presign failed: HTTP ${presignResp.code()}")
                } else {
                    putToObjectStorage(clientUuid, body, media, existingIds, isGrievance)
                }
            } catch (e: IOException) {
                MediaUploadResult.Failed("Network error: ${e.message ?: "I/O failure"}")
            }
        }

        private suspend fun putToObjectStorage(
            clientUuid: String,
            target: MediaUploadUrlResponseDto,
            media: CompressedMedia,
            existingIds: List<String>,
            isGrievance: Boolean,
        ): MediaUploadResult {
            val putRequest =
                Request.Builder()
                    .url(target.uploadUrl)
                    .put(media.bytes.toRequestBody(media.mimeType.toMediaType()))
                    .header("Content-Type", media.mimeType)
                    .build()
            val putCode =
                withContext(Dispatchers.IO) {
                    okHttpClient.newCall(putRequest).execute().use { response -> response.code }
                }
            val result: MediaUploadResult =
                if (putCode in HTTP_SUCCESS_RANGE) {
                    val updatedIds = existingIds + target.mediaAssetId
                    val encodedIds = GrievanceLocalEntity.encodeList(updatedIds, json)
                    if (isGrievance) {
                        database.outboxDao().updateGrievanceMediaAssetIds(
                            clientUuid = clientUuid,
                            mediaAssetIdsJson = encodedIds,
                            updatedAt = System.currentTimeMillis(),
                        )
                    } else {
                        database.inspectionDao().updateReportEvidenceAssets(
                            clientUuid = clientUuid,
                            assetIdsJson = encodedIds,
                        )
                    }
                    MediaUploadResult.Uploaded(
                        mediaAssetId = target.mediaAssetId,
                        objectKey = target.objectKey,
                    )
                } else {
                    MediaUploadResult.Failed("Storage PUT failed: HTTP $putCode")
                }
            return result
        }

        private companion object {
            val HTTP_SUCCESS_RANGE = 200..299
        }
    }
