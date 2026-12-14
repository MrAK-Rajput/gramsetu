package com.gramsetu.core.data.media

import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.GrievanceLocalEntity
import com.gramsetu.core.data.remote.MediaUploadApi
import com.gramsetu.core.data.remote.MediaUploadUrlRequestDto
import com.gramsetu.core.data.remote.MediaUploadUrlResponseDto
import com.gramsetu.core.data.remote.ProblemDetailParser
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.media.CompressedMedia
import com.gramsetu.core.domain.media.MediaLimits
import com.gramsetu.core.domain.media.MediaUploadRequest
import com.gramsetu.core.domain.media.MediaUploadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class GrievanceMediaUploadSummary(
    val audioAssetId: String? = null,
    val photoAssetIds: List<String> = emptyList(),
    val blockingResult: MediaUploadResult? = null,
)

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

        suspend fun ensureAllUploadedForGrievance(
            clientUuid: String,
            isWifiConnected: Boolean = true,
        ): GrievanceMediaUploadSummary {
            val row = database.outboxDao().getGrievance(clientUuid)?.toDomain(json)
            val localPaths = row?.localMediaPaths.orEmpty()
            var persistedIds = row?.mediaAssetIds.orEmpty()
            for (index in persistedIds.size until localPaths.size) {
                val path = localPaths[index]
                val outcome =
                    performUpload(
                        request =
                            MediaUploadRequest(
                                clientUuid = clientUuid,
                                localFilePath = path,
                                mimeType = detectMimeType(path),
                                isWifiConnected = isWifiConnected,
                            ),
                        existingIds = persistedIds,
                        isGrievance = true,
                    )
                when (outcome) {
                    is MediaUploadResult.Uploaded -> persistedIds = persistedIds + outcome.mediaAssetId
                    is MediaUploadResult.DeferredForWifi,
                    is MediaUploadResult.Failed,
                    -> return GrievanceMediaUploadSummary(blockingResult = outcome)
                }
            }
            var audioAssetId: String? = null
            val photoAssetIds = mutableListOf<String>()
            persistedIds.forEachIndexed { index, assetId ->
                val path = localPaths.getOrNull(index).orEmpty()
                if (audioAssetId == null && isAudioPath(path)) {
                    audioAssetId = assetId
                } else {
                    photoAssetIds.add(assetId)
                }
            }
            return GrievanceMediaUploadSummary(
                audioAssetId = audioAssetId,
                photoAssetIds = photoAssetIds,
                blockingResult = null,
            )
        }

        suspend fun ensureUploadedForInspectionReport(
            clientUuid: String,
            isWifiConnected: Boolean = true,
        ): MediaUploadResult? {
            val row = database.inspectionDao().getReport(clientUuid)?.toDomain(json)
            var persistedIds = row?.evidenceAssetIds.orEmpty()
            val localPaths = row?.localEvidencePaths.orEmpty()
            var lastResult: MediaUploadResult? =
                persistedIds.lastOrNull()?.let { MediaUploadResult.Uploaded(it, "persisted") }
            for (index in persistedIds.size until localPaths.size) {
                val path = localPaths[index]
                val outcome =
                    performUpload(
                        request =
                            MediaUploadRequest(
                                clientUuid = clientUuid,
                                localFilePath = path,
                                mimeType = detectMimeType(path),
                                isWifiConnected = isWifiConnected,
                            ),
                        existingIds = persistedIds,
                        isGrievance = false,
                    )
                lastResult = outcome
                if (outcome !is MediaUploadResult.Uploaded) {
                    return outcome
                }
                persistedIds = persistedIds + outcome.mediaAssetId
            }
            return lastResult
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
                        performUpload(
                            request =
                                MediaUploadRequest(
                                    clientUuid = clientUuid,
                                    localFilePath = firstPath,
                                    mimeType = detectMimeType(firstPath),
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
                    MediaUploadResult.Failed("Unsupported or invalid media file: ${request.localFilePath}")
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
                    MediaUploadResult.Failed(ProblemDetailParser.parseMessage(json, presignResp))
                } else {
                    putToObjectStorage(clientUuid, body, media, existingIds, isGrievance)
                }
            } catch (e: IOException) {
                MediaUploadResult.Failed(ProblemDetailParser.formatNetworkError(e))
            } catch (_: SerializationException) {
                MediaUploadResult.Failed("Unexpected upload response from server.")
            } catch (_: IllegalArgumentException) {
                MediaUploadResult.Failed("Invalid upload URL returned by server.")
            }
        }

        private suspend fun putToObjectStorage(
            clientUuid: String,
            target: MediaUploadUrlResponseDto,
            media: CompressedMedia,
            existingIds: List<String>,
            isGrievance: Boolean,
        ): MediaUploadResult {
            val requestBuilder =
                Request.Builder()
                    .url(target.uploadUrl)
                    .put(media.bytes.toRequestBody(media.mimeType.toMediaType()))
            target.headers.forEach { (key, value) ->
                requestBuilder.header(key, value)
            }
            if (!target.headers.containsKey("Content-Type")) {
                requestBuilder.header("Content-Type", media.mimeType)
            }
            val putCode =
                withContext(Dispatchers.IO) {
                    okHttpClient.newCall(requestBuilder.build()).execute().use { response -> response.code }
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

        private fun detectMimeType(path: String): String {
            val lower = path.lowercase()
            return when {
                lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                    lower.endsWith(".png") || lower.endsWith(".webp") -> "image/jpeg"
                lower.endsWith(".wav") -> "audio/wav"
                lower.endsWith(".m4a") || lower.endsWith(".mp4") -> "audio/mp4"
                lower.endsWith(".ogg") -> "audio/ogg"
                lower.endsWith(".mp3") -> "audio/mpeg"
                else -> "audio/aac"
            }
        }

        private fun isAudioPath(path: String): Boolean {
            val lower = path.lowercase()
            return lower.endsWith(".wav") ||
                lower.endsWith(".aac") ||
                lower.endsWith(".m4a") ||
                lower.endsWith(".mp4") ||
                lower.endsWith(".ogg") ||
                lower.endsWith(".mp3")
        }

        private companion object {
            val HTTP_SUCCESS_RANGE = 200..299
        }
    }
