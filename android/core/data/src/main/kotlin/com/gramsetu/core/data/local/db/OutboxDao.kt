package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {
    @Query("SELECT * FROM grievance_local WHERE tenant_id = :tenantId ORDER BY created_at_epoch_ms DESC")
    fun observeGrievances(tenantId: String): Flow<List<GrievanceLocalEntity>>

    @Query("SELECT COUNT(*) FROM outbox WHERE state IN ('SAVED_ON_DEVICE', 'SYNCING', 'FAILED_RETRY')")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT * FROM grievance_local WHERE client_uuid = :clientUuid LIMIT 1")
    suspend fun getGrievance(clientUuid: String): GrievanceLocalEntity?

    @Query(
        "SELECT * FROM outbox WHERE state IN ('SAVED_ON_DEVICE', 'FAILED_RETRY') " +
            "AND next_retry_at_epoch_ms <= :nowEpochMs ORDER BY created_at_epoch_ms ASC",
    )
    suspend fun getPendingItems(nowEpochMs: Long): List<OutboxEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertGrievance(entity: GrievanceLocalEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutbox(entity: OutboxEntity): Long

    @Query("UPDATE outbox SET state = :state WHERE id = :outboxId")
    suspend fun updateOutboxState(
        outboxId: Long,
        state: String,
    )

    @Query(
        "UPDATE grievance_local SET sync_status = :syncStatus, " +
            "updated_at_epoch_ms = :updatedAt WHERE client_uuid = :clientUuid",
    )
    suspend fun updateGrievanceSyncStatus(
        clientUuid: String,
        syncStatus: String,
        updatedAt: Long,
    )

    @Query(
        "UPDATE grievance_local SET media_asset_ids_json = :mediaAssetIdsJson, " +
            "updated_at_epoch_ms = :updatedAt WHERE client_uuid = :clientUuid",
    )
    suspend fun updateGrievanceMediaAssetIds(
        clientUuid: String,
        mediaAssetIdsJson: String,
        updatedAt: Long,
    )

    @Query(
        "UPDATE grievance_local SET sync_status = 'SERVER_ACKNOWLEDGED', " +
            "server_tracking_id = :trackingId, updated_at_epoch_ms = :updatedAt WHERE client_uuid = :clientUuid",
    )
    suspend fun markGrievanceAcknowledged(
        clientUuid: String,
        trackingId: String?,
        updatedAt: Long,
    )

    @Query(
        "UPDATE outbox SET state = 'FAILED_RETRY', attempts = :attempts, " +
            "next_retry_at_epoch_ms = :nextRetryAt, last_error = :error WHERE id = :outboxId",
    )
    suspend fun markOutboxRetry(
        outboxId: Long,
        attempts: Int,
        nextRetryAt: Long,
        error: String,
    )

    @Query("UPDATE grievance_local SET media_asset_ids_json = :assetIdsJson WHERE client_uuid = :clientUuid")
    suspend fun updateGrievanceMediaAssets(
        clientUuid: String,
        assetIdsJson: String,
    )

    @Query("UPDATE inspection_report_local SET sync_status = :syncStatus WHERE client_uuid = :clientUuid")
    suspend fun updateInspectionReportSyncStatus(
        clientUuid: String,
        syncStatus: String,
    )

    @Transaction
    suspend fun insertGrievanceWithOutbox(
        grievance: GrievanceLocalEntity,
        outbox: OutboxEntity,
    ) {
        insertGrievance(grievance)
        insertOutbox(outbox)
    }

    @Transaction
    suspend fun markSyncing(
        outboxId: Long,
        entityUuid: String,
        nowEpochMs: Long,
    ) {
        updateOutboxState(outboxId, "SYNCING")
        updateGrievanceSyncStatus(entityUuid, "SYNCING", nowEpochMs)
        updateInspectionReportSyncStatus(entityUuid, "SYNCING")
    }

    @Transaction
    suspend fun markAcknowledged(
        outboxId: Long,
        entityUuid: String,
        trackingId: String?,
        nowEpochMs: Long,
    ) {
        updateOutboxState(outboxId, "SERVER_ACKNOWLEDGED")
        markGrievanceAcknowledged(entityUuid, trackingId, nowEpochMs)
        updateInspectionReportSyncStatus(entityUuid, "SERVER_ACKNOWLEDGED")
    }

    @Transaction
    suspend fun markRetry(update: OutboxRetryUpdate) {
        markOutboxRetry(update.outboxId, update.attempts, update.nextRetryAt, update.error)
        updateGrievanceSyncStatus(update.entityUuid, "FAILED_RETRY", update.nowEpochMs)
        updateInspectionReportSyncStatus(update.entityUuid, "FAILED_RETRY")
    }
}

data class OutboxRetryUpdate(
    val outboxId: Long,
    val entityUuid: String,
    val attempts: Int,
    val nextRetryAt: Long,
    val error: String,
    val nowEpochMs: Long,
)
