package com.gramsetu.core.data.sync

import com.gramsetu.core.data.local.QueuedGrievancePayload
import com.gramsetu.core.data.local.QueuedInspectionReportPayload
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.media.MediaUploadManager
import com.gramsetu.core.data.remote.GrievanceCreateDto
import com.gramsetu.core.data.remote.GrievanceResponseDto
import com.gramsetu.core.data.remote.GrievanceSyncApi
import com.gramsetu.core.data.remote.SyncBatchItemDto
import com.gramsetu.core.data.remote.SyncBatchRequestDto
import com.gramsetu.core.data.security.EncryptedTokenStore
import com.gramsetu.core.domain.media.MediaUploadResult
import com.gramsetu.core.domain.sync.OutboxDispatchResult
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.OutboxItem
import com.gramsetu.core.domain.sync.OutboxTransport
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import retrofit2.Response
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Dispatches queued outbox mutations to GramSetu FastAPI using Idempotency-Key and JWT bearer auth.
 */
@Singleton
class RetrofitOutboxTransport
    @Inject
    constructor(
        private val syncApi: GrievanceSyncApi,
        private val profileDao: ProfileDao,
        private val tokenStore: EncryptedTokenStore,
        private val mediaUploadManager: MediaUploadManager,
        private val json: Json,
    ) : OutboxTransport {
        override suspend fun dispatch(item: OutboxItem): OutboxDispatchResult {
            val activeProfile = profileDao.getActive()
            val tokens = activeProfile?.let { tokenStore.getTokens(it.id) }
            val result: OutboxDispatchResult =
                if (activeProfile == null || tokens == null) {
                    OutboxDispatchResult.TransientFailure("No authenticated active profile session.")
                } else {
                    val bearer = "Bearer ${tokens.accessToken}"
                    when (item.entityType) {
                        OutboxEntityType.GRIEVANCE -> dispatchGrievance(bearer, item)
                        OutboxEntityType.CONSENT -> dispatchBatchItem(bearer, item, item.payloadJson)
                        OutboxEntityType.INSPECTION_REPORT -> dispatchInspectionReport(bearer, item)
                    }
                }
            return result
        }

        private suspend fun dispatchGrievance(
            bearer: String,
            item: OutboxItem,
        ): OutboxDispatchResult {
            return try {
                val payload = json.decodeFromString<QueuedGrievancePayload>(item.payloadJson)
                val mediaResult = mediaUploadManager.ensureUploadedForGrievance(payload.clientUuid)
                val earlyFailure: OutboxDispatchResult? =
                    when (mediaResult) {
                        is MediaUploadResult.DeferredForWifi ->
                            OutboxDispatchResult.TransientFailure(mediaResult.reason)
                        is MediaUploadResult.Failed ->
                            OutboxDispatchResult.TransientFailure(mediaResult.reason)
                        is MediaUploadResult.Uploaded, null -> null
                    }
                if (earlyFailure != null) {
                    earlyFailure
                } else {
                    val uploadedAssetId =
                        (mediaResult as? MediaUploadResult.Uploaded)?.mediaAssetId
                            ?: payload.mediaAssetIds.firstOrNull()
                    val body =
                        GrievanceCreateDto(
                            clientUuid = payload.clientUuid,
                            channel = payload.channel,
                            category = payload.category,
                            description = payload.description,
                            operatorId = payload.operatorId,
                            consentLogId = payload.consentLogId,
                            audioAssetId = uploadedAssetId,
                            latitude = payload.latitude,
                            longitude = payload.longitude,
                        )
                    val response =
                        syncApi.createGrievance(
                            bearerToken = bearer,
                            idempotencyKey = item.entityUuid,
                            body = body,
                        )
                    mapGrievanceResponse(response)
                }
            } catch (e: SerializationException) {
                OutboxDispatchResult.PermanentFailure("Malformed queued payload: ${e.message}")
            } catch (e: IOException) {
                OutboxDispatchResult.TransientFailure("Network error: ${e.message ?: "I/O failure"}")
            }
        }

        private suspend fun dispatchInspectionReport(
            bearer: String,
            item: OutboxItem,
        ): OutboxDispatchResult {
            return try {
                val payload = json.decodeFromString<QueuedInspectionReportPayload>(item.payloadJson)
                val mediaResult = mediaUploadManager.ensureUploadedForInspectionReport(item.entityUuid)
                val earlyFailure: OutboxDispatchResult? =
                    when (mediaResult) {
                        is MediaUploadResult.DeferredForWifi ->
                            OutboxDispatchResult.TransientFailure(mediaResult.reason)
                        is MediaUploadResult.Failed ->
                            OutboxDispatchResult.TransientFailure(mediaResult.reason)
                        is MediaUploadResult.Uploaded, null -> null
                    }
                if (earlyFailure != null) {
                    earlyFailure
                } else {
                    val uploadedAssetId = (mediaResult as? MediaUploadResult.Uploaded)?.mediaAssetId
                    val mergedEvidence =
                        if (uploadedAssetId != null && uploadedAssetId !in payload.evidenceAssetIds) {
                            payload.evidenceAssetIds + uploadedAssetId
                        } else {
                            payload.evidenceAssetIds
                        }
                    val enrichedJson = json.encodeToString(payload.copy(evidenceAssetIds = mergedEvidence))
                    dispatchBatchItem(bearer, item, enrichedJson)
                }
            } catch (e: SerializationException) {
                OutboxDispatchResult.PermanentFailure("Malformed queued payload: ${e.message}")
            }
        }

        private suspend fun dispatchBatchItem(
            bearer: String,
            item: OutboxItem,
            payloadJsonOverride: String = item.payloadJson,
        ): OutboxDispatchResult {
            return try {
                val payloadObj = json.parseToJsonElement(payloadJsonOverride).jsonObject
                val request =
                    SyncBatchRequestDto(
                        items =
                            listOf(
                                SyncBatchItemDto(
                                    entityType = item.entityType.wireValue,
                                    clientUuid = item.entityUuid,
                                    payload = payloadObj,
                                ),
                            ),
                    )
                val response =
                    syncApi.syncBatch(
                        bearerToken = bearer,
                        idempotencyKey = item.entityUuid,
                        body = request,
                    )
                val first = response.body()?.results?.firstOrNull()
                when {
                    response.isSuccessful && first != null ->
                        OutboxDispatchResult.Acknowledged(
                            serverId = first.serverId,
                            serverTrackingId = first.serverTrackingId,
                        )
                    response.code() in PERMANENT_CLIENT_ERROR_CODES ->
                        OutboxDispatchResult.PermanentFailure("HTTP ${response.code()}")
                    else ->
                        OutboxDispatchResult.TransientFailure("HTTP ${response.code()}")
                }
            } catch (e: SerializationException) {
                OutboxDispatchResult.PermanentFailure("Malformed queued payload: ${e.message}")
            } catch (e: IOException) {
                OutboxDispatchResult.TransientFailure("Network error: ${e.message ?: "I/O failure"}")
            }
        }

        private fun mapGrievanceResponse(response: Response<GrievanceResponseDto>): OutboxDispatchResult {
            val dto = response.body()
            return when {
                response.isSuccessful && dto != null ->
                    OutboxDispatchResult.Acknowledged(
                        serverId = dto.id,
                        serverTrackingId = dto.trackingId,
                    )
                response.code() in PERMANENT_CLIENT_ERROR_CODES ->
                    OutboxDispatchResult.PermanentFailure("HTTP ${response.code()}")
                else ->
                    OutboxDispatchResult.TransientFailure("HTTP ${response.code()}")
            }
        }

        private companion object {
            val PERMANENT_CLIENT_ERROR_CODES = setOf(400, 403, 404, 422)
        }
    }
