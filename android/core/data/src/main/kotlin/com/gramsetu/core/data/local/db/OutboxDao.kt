package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface OutboxDao {
    @Query(
        "SELECT * FROM grievance_local WHERE tenant_id = :tenantId AND sync_status != 'DRAFT' " +
            "ORDER BY created_at_epoch_ms DESC",
    )
    fun observeGrievances(tenantId: String): Flow<List<GrievanceLocalEntity>>

    @Query(
        "SELECT * FROM grievance_local WHERE tenant_id = :tenantId AND reporter_id = :profileId " +
            "AND sync_status != 'DRAFT' ORDER BY created_at_epoch_ms DESC",
    )
    fun observeGrievancesForProfile(
        tenantId: String,
        profileId: String,
    ): Flow<List<GrievanceLocalEntity>>

    @Query("SELECT COUNT(*) FROM outbox WHERE state IN ('SAVED_ON_DEVICE', 'SYNCING', 'FAILED_RETRY')")
    fun observePendingCount(): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM outbox WHERE owner_profile_id = :profileId " +
            "AND state IN ('SAVED_ON_DEVICE', 'SYNCING', 'FAILED_RETRY')",
    )
    fun observePendingCountForProfile(profileId: String): Flow<Int>

    @Query(
        "SELECT COUNT(*) FROM outbox WHERE owner_profile_id = :profileId " +
            "AND state IN ('FAILED_RETRY', 'FAILED_PERMANENT')",
    )
    fun observeNeedsAttentionCountForProfile(profileId: String): Flow<Int>

    @Query("SELECT * FROM grievance_local WHERE client_uuid = :clientUuid LIMIT 1")
    suspend fun getGrievance(clientUuid: String): GrievanceLocalEntity?

    @Query(
        "SELECT * FROM grievance_local WHERE tenant_id = :tenantId AND reporter_id = :profileId " +
            "AND sync_status = 'DRAFT' ORDER BY updated_at_epoch_ms DESC LIMIT 1",
    )
    suspend fun getActiveDraft(
        tenantId: String,
        profileId: String,
    ): GrievanceLocalEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGrievance(entity: GrievanceLocalEntity)

    @Query(
        "DELETE FROM grievance_local WHERE tenant_id = :tenantId AND reporter_id = :profileId " +
            "AND sync_status = 'DRAFT'",
    )
    suspend fun deleteDraftsForProfile(
        tenantId: String,
        profileId: String,
    )

    @Query("SELECT * FROM outbox WHERE state IN ('SAVED_ON_DEVICE', 'SYNCING', 'FAILED_RETRY') LIMIT 1")
    suspend fun peekPending(): OutboxEntity?

    @Query("SELECT * FROM outbox WHERE entity_uuid = :entityUuid LIMIT 1")
    suspend fun getByEntityUuid(entityUuid: String): OutboxEntity?

    @Query(
        "SELECT entity_uuid AS entityUuid, last_error AS lastError FROM outbox " +
            "WHERE last_error IS NOT NULL",
    )
    fun observeOutboxErrors(): Flow<List<OutboxErrorRow>>

    @Query(
        "UPDATE outbox SET state = 'SAVED_ON_DEVICE', next_retry_at_epoch_ms = :nowEpochMs " +
            "WHERE state = 'SYNCING'",
    )
    suspend fun recoverStuckSyncing(nowEpochMs: Long)

    @Query(
        "SELECT * FROM outbox WHERE state IN ('SAVED_ON_DEVICE', 'FAILED_RETRY') " +
            "AND next_retry_at_epoch_ms <= :nowEpochMs ORDER BY created_at_epoch_ms ASC",
    )
    suspend fun getPendingItems(nowEpochMs: Long): List<OutboxEntity>

    @Query(
        "SELECT * FROM outbox WHERE owner_profile_id = :profileId " +
            "AND state IN ('SAVED_ON_DEVICE', 'FAILED_RETRY') " +
            "AND next_retry_at_epoch_ms <= :nowEpochMs ORDER BY created_at_epoch_ms ASC",
    )
    suspend fun getPendingItemsForProfile(
        profileId: String,
        nowEpochMs: Long,
    ): List<OutboxEntity>

    @Query("UPDATE grievance_local SET reporter_id = :newProfileId WHERE reporter_id = :oldProfileId")
    suspend fun reassignGrievanceReporter(
        oldProfileId: String,
        newProfileId: String,
    )

    @Query("UPDATE grievance_local SET operator_id = :newProfileId WHERE operator_id = :oldProfileId")
    suspend fun reassignGrievanceOperator(
        oldProfileId: String,
        newProfileId: String,
    )

    @Query("UPDATE outbox SET owner_profile_id = :newProfileId WHERE owner_profile_id = :oldProfileId")
    suspend fun reassignOutboxOwner(
        oldProfileId: String,
        newProfileId: String,
    )

    @Query("UPDATE consent_local SET user_id = :newProfileId WHERE user_id = :oldProfileId")
    suspend fun reassignConsentUser(
        oldProfileId: String,
        newProfileId: String,
    )

    @Query("UPDATE consent_local SET operator_id = :newProfileId WHERE operator_id = :oldProfileId")
    suspend fun reassignConsentOperator(
        oldProfileId: String,
        newProfileId: String,
    )

    @Query("UPDATE inspection_report_local SET author_id = :newProfileId WHERE author_id = :oldProfileId")
    suspend fun reassignInspectionAuthor(
        oldProfileId: String,
        newProfileId: String,
    )

    @Query("DELETE FROM grievance_local WHERE reporter_id = :profileId")
    suspend fun deleteGrievancesForProfile(profileId: String)

    @Query("DELETE FROM outbox WHERE owner_profile_id = :profileId")
    suspend fun deleteOutboxForProfile(profileId: String)

    @Query("DELETE FROM consent_local WHERE user_id = :profileId OR operator_id = :profileId")
    suspend fun deleteConsentsForProfile(profileId: String)

    @Query("DELETE FROM inspection_report_local WHERE author_id = :profileId")
    suspend fun deleteInspectionReportsForProfile(profileId: String)

    @Transaction
    suspend fun reassignProfileOwnership(
        oldProfileId: String,
        newProfileId: String,
    ) {
        if (oldProfileId == newProfileId) return
        reassignGrievanceReporter(oldProfileId, newProfileId)
        reassignGrievanceOperator(oldProfileId, newProfileId)
        reassignOutboxOwner(oldProfileId, newProfileId)
        reassignConsentUser(oldProfileId, newProfileId)
        reassignConsentOperator(oldProfileId, newProfileId)
        reassignInspectionAuthor(oldProfileId, newProfileId)
    }

    @Transaction
    suspend fun deleteAllForProfile(profileId: String) {
        deleteGrievancesForProfile(profileId)
        deleteOutboxForProfile(profileId)
        deleteConsentsForProfile(profileId)
        deleteInspectionReportsForProfile(profileId)
    }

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

    @Query(
        "UPDATE outbox SET state = 'FAILED_PERMANENT', attempts = :attempts, " +
            "next_retry_at_epoch_ms = :nextRetryAt, last_error = :error WHERE id = :outboxId",
    )
    suspend fun markOutboxPermanentFailure(
        outboxId: Long,
        attempts: Int,
        nextRetryAt: Long,
        error: String,
    )

    @Query(
        "UPDATE outbox SET state = 'SAVED_ON_DEVICE', next_retry_at_epoch_ms = :nowEpochMs, " +
            "last_error = NULL WHERE entity_uuid = :entityUuid AND state IN ('FAILED_RETRY', 'FAILED_PERMANENT')",
    )
    suspend fun resetOutboxForRetry(
        entityUuid: String,
        nowEpochMs: Long,
    )

    @Query(
        "UPDATE consent_local SET sync_status = 'SERVER_ACKNOWLEDGED', " +
            "server_consent_id = :serverConsentId WHERE id = :clientUuid",
    )
    suspend fun markConsentAcknowledged(
        clientUuid: String,
        serverConsentId: String?,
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
        deleteDraftsForProfile(grievance.tenantId, grievance.reporterId)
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
        serverId: String? = null,
    ) {
        updateOutboxState(outboxId, "SERVER_ACKNOWLEDGED")
        markGrievanceAcknowledged(entityUuid, trackingId, nowEpochMs)
        updateInspectionReportSyncStatus(entityUuid, "SERVER_ACKNOWLEDGED")
        markConsentAcknowledged(entityUuid, serverId)
    }

    @Transaction
    suspend fun markRetry(update: OutboxRetryUpdate) {
        markOutboxRetry(update.outboxId, update.attempts, update.nextRetryAt, update.error)
        updateGrievanceSyncStatus(update.entityUuid, "FAILED_RETRY", update.nowEpochMs)
        updateInspectionReportSyncStatus(update.entityUuid, "FAILED_RETRY")
    }

    @Transaction
    suspend fun markPermanentFailure(update: OutboxRetryUpdate) {
        markOutboxPermanentFailure(update.outboxId, update.attempts, update.nextRetryAt, update.error)
        updateGrievanceSyncStatus(update.entityUuid, "FAILED_PERMANENT", update.nowEpochMs)
        updateInspectionReportSyncStatus(update.entityUuid, "FAILED_PERMANENT")
    }

    @Transaction
    suspend fun retryItem(
        entityUuid: String,
        nowEpochMs: Long,
    ) {
        resetOutboxForRetry(entityUuid, nowEpochMs)
        updateGrievanceSyncStatus(entityUuid, "SAVED_ON_DEVICE", nowEpochMs)
        updateInspectionReportSyncStatus(entityUuid, "SAVED_ON_DEVICE")
    }
}

data class OutboxErrorRow(
    val entityUuid: String,
    val lastError: String?,
)

data class OutboxRetryUpdate(
    val outboxId: Long,
    val entityUuid: String,
    val attempts: Int,
    val nextRetryAt: Long,
    val error: String,
    val nowEpochMs: Long,
)
