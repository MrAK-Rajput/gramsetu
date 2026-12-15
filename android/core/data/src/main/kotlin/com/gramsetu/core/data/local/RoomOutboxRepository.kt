package com.gramsetu.core.data.local

import com.gramsetu.core.data.local.db.GrievanceLocalEntity
import com.gramsetu.core.data.local.db.OutboxDao
import com.gramsetu.core.data.local.db.OutboxEntity
import com.gramsetu.core.data.local.db.OutboxRetryUpdate
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.domain.sync.OutboxEntityType
import com.gramsetu.core.domain.sync.OutboxItem
import com.gramsetu.core.domain.sync.UuidV7
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class QueuedGrievancePayload(
    val clientUuid: String,
    val tenantId: String,
    val reporterId: String,
    val operatorId: String?,
    val consentLogId: String?,
    val channel: String,
    val category: String,
    val description: String,
    val mediaAssetIds: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val locationLabel: String? = null,
)

@Singleton
class RoomOutboxRepository
    @Inject
    constructor(
        private val outboxDao: OutboxDao,
        private val json: Json,
    ) : OutboxRepository {
        override fun observeGrievances(tenantId: String): Flow<List<GrievanceDraft>> {
            return combine(
                outboxDao.observeGrievances(tenantId),
                outboxDao.observeOutboxErrors(),
            ) { rows, errors ->
                val errorByUuid = errors.associate { it.entityUuid to it.lastError }
                rows.map { entity ->
                    entity.toDomain(json).copy(lastError = errorByUuid[entity.clientUuid])
                }
            }
        }

        override fun observeGrievancesForProfile(
            tenantId: String,
            profileId: String,
        ): Flow<List<GrievanceDraft>> {
            return combine(
                outboxDao.observeGrievancesForProfile(tenantId, profileId),
                outboxDao.observeOutboxErrors(),
            ) { rows, errors ->
                val errorByUuid = errors.associate { it.entityUuid to it.lastError }
                rows.map { entity ->
                    entity.toDomain(json).copy(lastError = errorByUuid[entity.clientUuid])
                }
            }
        }

        override fun observePendingCount(): Flow<Int> = outboxDao.observePendingCount()

        override fun observePendingCountForProfile(profileId: String): Flow<Int> {
            return outboxDao.observePendingCountForProfile(profileId)
        }

        override fun observeNeedsAttentionCountForProfile(profileId: String): Flow<Int> =
            outboxDao.observeNeedsAttentionCountForProfile(profileId)

        override suspend fun saveGrievanceOffline(input: CreateGrievanceOfflineInput): GrievanceDraft {
            val now = System.currentTimeMillis()
            val clientUuid = UuidV7.generate(now)
            val grievance =
                GrievanceLocalEntity(
                    clientUuid = clientUuid,
                    tenantId = input.tenantId,
                    reporterId = input.reporterId,
                    operatorId = input.operatorId,
                    consentLogId = input.consentLogId,
                    channel = input.channel,
                    category = input.category,
                    description = input.description.trim(),
                    mediaAssetIdsJson = GrievanceLocalEntity.encodeList(emptyList(), json),
                    localMediaPathsJson = GrievanceLocalEntity.encodeList(input.localMediaPaths, json),
                    latitude = input.latitude,
                    longitude = input.longitude,
                    locationLabel = input.locationLabel?.trim()?.takeIf { it.isNotEmpty() },
                    syncStatus = SyncStatus.SAVED_ON_DEVICE.name,
                    serverTrackingId = null,
                    createdAtEpochMs = now,
                    updatedAtEpochMs = now,
                )
            val payload =
                QueuedGrievancePayload(
                    clientUuid = clientUuid,
                    tenantId = input.tenantId,
                    reporterId = input.reporterId,
                    operatorId = input.operatorId,
                    consentLogId = input.consentLogId,
                    channel = input.channel,
                    category = input.category,
                    description = input.description.trim(),
                    latitude = input.latitude,
                    longitude = input.longitude,
                    locationLabel = input.locationLabel?.trim()?.takeIf { it.isNotEmpty() },
                )
            val outbox =
                OutboxEntity(
                    entityType = OutboxEntityType.GRIEVANCE.wireValue,
                    entityUuid = clientUuid,
                    payloadJson = json.encodeToString(payload),
                    state = SyncStatus.SAVED_ON_DEVICE.name,
                    attempts = 0,
                    nextRetryAtEpochMs = now,
                    createdAtEpochMs = now,
                    ownerProfileId = input.reporterId,
                )
            outboxDao.insertGrievanceWithOutbox(grievance, outbox)
            return grievance.toDomain(json)
        }

        override suspend fun saveDraft(input: CreateGrievanceOfflineInput): GrievanceDraft {
            val now = System.currentTimeMillis()
            val existing = outboxDao.getActiveDraft(input.tenantId, input.reporterId)
            val draftUuid = existing?.clientUuid ?: UuidV7.generate(now)
            val entity =
                GrievanceLocalEntity(
                    clientUuid = draftUuid,
                    tenantId = input.tenantId,
                    reporterId = input.reporterId,
                    operatorId = input.operatorId,
                    consentLogId = input.consentLogId,
                    channel = input.channel,
                    category = input.category,
                    description = input.description,
                    mediaAssetIdsJson = GrievanceLocalEntity.encodeList(emptyList(), json),
                    localMediaPathsJson = GrievanceLocalEntity.encodeList(input.localMediaPaths, json),
                    latitude = input.latitude,
                    longitude = input.longitude,
                    locationLabel = input.locationLabel?.trim()?.takeIf { it.isNotEmpty() },
                    syncStatus = SyncStatus.DRAFT.name,
                    serverTrackingId = null,
                    createdAtEpochMs = existing?.createdAtEpochMs ?: now,
                    updatedAtEpochMs = now,
                )
            outboxDao.upsertGrievance(entity)
            return entity.toDomain(json)
        }

        override suspend fun loadActiveDraft(
            tenantId: String,
            reporterId: String,
        ): GrievanceDraft? {
            return outboxDao.getActiveDraft(tenantId, reporterId)?.toDomain(json)
        }

        override suspend fun clearActiveDraft(
            tenantId: String,
            reporterId: String,
        ) {
            outboxDao.deleteDraftsForProfile(tenantId, reporterId)
        }

        override suspend fun getPendingItems(nowEpochMs: Long): List<OutboxItem> {
            return outboxDao.getPendingItems(nowEpochMs).map { it.toDomain() }
        }

        override suspend fun getPendingItemsForProfile(
            profileId: String,
            nowEpochMs: Long,
        ): List<OutboxItem> {
            return outboxDao.getPendingItemsForProfile(profileId, nowEpochMs).map { it.toDomain() }
        }

        override suspend fun markSyncing(
            outboxId: Long,
            entityUuid: String,
        ) {
            outboxDao.markSyncing(outboxId, entityUuid, System.currentTimeMillis())
        }

        override suspend fun recoverStuckSyncing() {
            outboxDao.recoverStuckSyncing(System.currentTimeMillis())
        }

        override suspend fun markAcknowledged(
            outboxId: Long,
            entityType: OutboxEntityType,
            entityUuid: String,
            serverTrackingId: String?,
            serverId: String?,
        ) {
            outboxDao.markAcknowledged(
                outboxId = outboxId,
                entityUuid = entityUuid,
                trackingId = serverTrackingId,
                nowEpochMs = System.currentTimeMillis(),
                serverId = serverId,
            )
        }

        override suspend fun markPermanentFailure(
            outboxId: Long,
            entityUuid: String,
            attempts: Int,
            error: String,
        ) {
            outboxDao.markPermanentFailure(
                OutboxRetryUpdate(
                    outboxId = outboxId,
                    entityUuid = entityUuid,
                    attempts = attempts,
                    nextRetryAt = Long.MAX_VALUE,
                    error = error,
                    nowEpochMs = System.currentTimeMillis(),
                ),
            )
        }

        override suspend fun retryItem(entityUuid: String) {
            outboxDao.retryItem(entityUuid, System.currentTimeMillis())
        }

        override suspend fun markRetry(
            outboxId: Long,
            entityUuid: String,
            attempts: Int,
            nextRetryAtEpochMs: Long,
            error: String,
        ) {
            outboxDao.markRetry(
                OutboxRetryUpdate(
                    outboxId = outboxId,
                    entityUuid = entityUuid,
                    attempts = attempts,
                    nextRetryAt = nextRetryAtEpochMs,
                    error = error,
                    nowEpochMs = System.currentTimeMillis(),
                ),
            )
        }
    }
