package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.domain.sync.OutboxItem
import kotlinx.coroutines.flow.Flow

data class CreateGrievanceOfflineInput(
    val tenantId: String,
    val reporterId: String,
    val operatorId: String?,
    val consentLogId: String?,
    val channel: String,
    val category: String,
    val description: String,
    val localMediaPaths: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
)

/**
 * Transactional local persistence for offline drafts and the append-only outbox.
 */
interface OutboxRepository {
    fun observeGrievances(tenantId: String): Flow<List<GrievanceDraft>>

    fun observePendingCount(): Flow<Int>

    suspend fun saveGrievanceOffline(input: CreateGrievanceOfflineInput): GrievanceDraft

    suspend fun getPendingItems(nowEpochMs: Long): List<OutboxItem>

    suspend fun markSyncing(
        outboxId: Long,
        entityUuid: String,
    )

    suspend fun recoverStuckSyncing() {}

    suspend fun markAcknowledged(
        outboxId: Long,
        entityType: com.gramsetu.core.domain.sync.OutboxEntityType,
        entityUuid: String,
        serverTrackingId: String?,
        serverId: String? = null,
    )

    suspend fun markRetry(
        outboxId: Long,
        entityUuid: String,
        attempts: Int,
        nextRetryAtEpochMs: Long,
        error: String,
    )

    suspend fun markPermanentFailure(
        outboxId: Long,
        entityUuid: String,
        attempts: Int,
        error: String,
    ) {}

    suspend fun retryItem(entityUuid: String) {}
}

interface OutboxScheduler {
    fun scheduleImmediateOrWhenOnline()
}
