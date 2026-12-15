package com.gramsetu.core.data.sync

import com.gramsetu.core.data.local.QueuedGrievancePayload
import com.gramsetu.core.data.local.QueuedInspectionReportPayload
import com.gramsetu.core.data.local.db.GramSetuDatabase
import com.gramsetu.core.data.local.db.ProfileDao
import com.gramsetu.core.data.media.MediaUploadManager
import com.gramsetu.core.data.remote.GrievanceCreateDto
import com.gramsetu.core.data.remote.GrievanceResponseDto
import com.gramsetu.core.data.remote.GrievanceSyncApi
import com.gramsetu.core.data.remote.ProblemDetailParser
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
        private val database: GramSetuDatabase? = null,
    ) : OutboxTransport {
        constructor(
            syncApi: GrievanceSyncApi,
            profileDao: ProfileDao,
            tokenStore: EncryptedTokenStore,
            mediaUploadManager: MediaUploadManager,
            json: Json,
        ) : this(syncApi, profileDao, tokenStore, mediaUploadManager, json, null)

        override suspend fun dispatch(item: OutboxItem): OutboxDispatchResult {
            val activeProfile = profileDao.getActive()
            val tokens = activeProfile?.let { tokenStore.getTokens(it.id) }
            val result: OutboxDispatchResult =
                if (activeProfile == null || tokens == null) {
                    OutboxDispatchResult.TransientFailure("OUTBOX_AUTH_REQUIRED")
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
                val resolvedConsentId = resolveServerConsentId(bearer, payload.consentLogId)
                val mediaSummary = mediaUploadManager.ensureAllUploadedForGrievance(payload.clientUuid)
                val mediaFailure = mapBlockingMediaFailure(mediaSummary.blockingResult)
                if (mediaFailure != null) {
                    mediaFailure
                } else {
                    val body =
                        GrievanceCreateDto(
                            clientUuid = payload.clientUuid,
                            channel = payload.channel,
                            category = payload.category,
                            description = payload.description,
                            operatorId = payload.operatorId,
                            consentLogId = resolvedConsentId,
                            audioAssetId = mediaSummary.audioAssetId ?: payload.mediaAssetIds.firstOrNull(),
                            mediaAssetIds = mediaSummary.photoAssetIds,
                            latitude = payload.latitude,
                            longitude = payload.longitude,
                            locationLabel = payload.locationLabel,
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
                OutboxDispatchResult.TransientFailure(ProblemDetailParser.formatNetworkError(e))
            }
        }

        private suspend fun resolveServerConsentId(
            bearer: String,
            localConsentId: String?,
        ): String? {
            val localConsent = localConsentId?.let { database?.consentDao()?.getById(it) }
            val outboxDao = database?.outboxDao()
            return when {
                localConsentId == null -> null
                localConsent == null -> localConsentId
                !localConsent.serverConsentId.isNullOrBlank() -> localConsent.serverConsentId
                outboxDao == null -> localConsentId
                else -> {
                    val queuedConsent = outboxDao.getByEntityUuid(localConsent.id)
                    val result =
                        queuedConsent?.let {
                            dispatchBatchItem(bearer, it.toDomain(), it.payloadJson)
                        }
                    if (queuedConsent != null && result is OutboxDispatchResult.Acknowledged) {
                        outboxDao.markAcknowledged(
                            outboxId = queuedConsent.id,
                            entityUuid = queuedConsent.entityUuid,
                            trackingId = result.serverTrackingId,
                            nowEpochMs = System.currentTimeMillis(),
                            serverId = result.serverId,
                        )
                        result.serverId
                    } else {
                        localConsentId
                    }
                }
            }
        }

        private suspend fun dispatchInspectionReport(
            bearer: String,
            item: OutboxItem,
        ): OutboxDispatchResult {
            return try {
                val payload = json.decodeFromString<QueuedInspectionReportPayload>(item.payloadJson)
                val mediaResult = mediaUploadManager.ensureUploadedForInspectionReport(item.entityUuid)
                val earlyFailure = mapBlockingMediaFailure(mediaResult)
                if (earlyFailure != null) {
                    earlyFailure
                } else {
                    val persisted =
                        database?.inspectionDao()?.getReport(item.entityUuid)?.toDomain(json)
                            ?.evidenceAssetIds.orEmpty()
                    val uploadedAssetId = (mediaResult as? MediaUploadResult.Uploaded)?.mediaAssetId
                    val mergedEvidence =
                        (payload.evidenceAssetIds + persisted + listOfNotNull(uploadedAssetId)).distinct()
                    val enrichedJson = json.encodeToString(payload.copy(evidenceAssetIds = mergedEvidence))
                    dispatchBatchItem(bearer, item, enrichedJson)
                }
            } catch (e: SerializationException) {
                OutboxDispatchResult.PermanentFailure("Malformed queued payload: ${e.message}")
            }
        }

        private fun mapBlockingMediaFailure(mediaResult: MediaUploadResult?): OutboxDispatchResult? {
            return when (mediaResult) {
                is MediaUploadResult.DeferredForWifi ->
                    OutboxDispatchResult.TransientFailure(mediaResult.reason)
                is MediaUploadResult.Failed ->
                    if (mediaResult.reason.startsWith("Unsupported or invalid media file")) {
                        OutboxDispatchResult.PermanentFailure(mediaResult.reason)
                    } else {
                        OutboxDispatchResult.TransientFailure(mediaResult.reason)
                    }
                is MediaUploadResult.Uploaded, null -> null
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
                    response.code() == 401 ->
                        OutboxDispatchResult.TransientFailure("OUTBOX_AUTH_REQUIRED")
                    response.code() in PERMANENT_CLIENT_ERROR_CODES ->
                        OutboxDispatchResult.PermanentFailure(ProblemDetailParser.parseMessage(json, response))
                    else ->
                        OutboxDispatchResult.TransientFailure(ProblemDetailParser.parseMessage(json, response))
                }
            } catch (e: SerializationException) {
                OutboxDispatchResult.PermanentFailure("Malformed queued payload: ${e.message}")
            } catch (e: IOException) {
                OutboxDispatchResult.TransientFailure(ProblemDetailParser.formatNetworkError(e))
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
                response.code() == 401 ->
                    OutboxDispatchResult.TransientFailure("OUTBOX_AUTH_REQUIRED")
                response.code() in PERMANENT_CLIENT_ERROR_CODES ->
                    OutboxDispatchResult.PermanentFailure(ProblemDetailParser.parseMessage(json, response))
                else ->
                    OutboxDispatchResult.TransientFailure(ProblemDetailParser.parseMessage(json, response))
            }
        }

        private companion object {
            val PERMANENT_CLIENT_ERROR_CODES = setOf(400, 403, 404, 405, 409, 413, 415, 422)
        }
    }
