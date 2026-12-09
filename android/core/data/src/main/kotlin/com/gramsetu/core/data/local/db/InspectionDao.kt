package com.gramsetu.core.data.local.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface InspectionDao {
    @Query(
        "SELECT * FROM inspection_task_local " +
            "WHERE tenant_id = :tenantId AND assignee_id = :assigneeId " +
            "ORDER BY updated_at_iso DESC",
    )
    fun observeAssignedTasks(
        tenantId: String,
        assigneeId: String,
    ): Flow<List<InspectionTaskLocalEntity>>

    @Query("SELECT * FROM inspection_task_local WHERE id = :taskId LIMIT 1")
    suspend fun getTaskById(taskId: String): InspectionTaskLocalEntity?

    @Query("DELETE FROM inspection_task_local WHERE tenant_id = :tenantId AND assignee_id = :assigneeId")
    suspend fun deleteTasksForAssignee(
        tenantId: String,
        assigneeId: String,
    )

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTasks(tasks: List<InspectionTaskLocalEntity>)

    @Transaction
    suspend fun replaceAssignedTasks(
        tenantId: String,
        assigneeId: String,
        tasks: List<InspectionTaskLocalEntity>,
    ) {
        deleteTasksForAssignee(tenantId, assigneeId)
        if (tasks.isNotEmpty()) {
            upsertTasks(tasks)
        }
    }

    @Query(
        "UPDATE inspection_task_local SET status = :status, " +
            "completed_checklist_json = :completedChecklistJson, " +
            "updated_at_iso = :updatedAtIso WHERE id = :taskId",
    )
    suspend fun updateTaskCompletion(
        taskId: String,
        status: String,
        completedChecklistJson: String,
        updatedAtIso: String,
    )

    @Query("SELECT * FROM inspection_report_local WHERE task_id = :taskId ORDER BY created_at_epoch_ms DESC")
    fun observeReportsForTask(taskId: String): Flow<List<InspectionReportLocalEntity>>

    @Query("SELECT * FROM inspection_report_local WHERE client_uuid = :clientUuid LIMIT 1")
    suspend fun getReport(clientUuid: String): InspectionReportLocalEntity?

    @Query(
        "UPDATE inspection_report_local SET evidence_asset_ids_json = :assetIdsJson WHERE client_uuid = :clientUuid",
    )
    suspend fun updateReportEvidenceAssets(
        clientUuid: String,
        assetIdsJson: String,
    )

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertReport(report: InspectionReportLocalEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOutbox(outbox: OutboxEntity): Long

    @Transaction
    suspend fun queueReportWithTaskUpdate(
        report: InspectionReportLocalEntity,
        outbox: OutboxEntity,
        nextTaskStatus: String,
        completedChecklistJson: String,
        updatedAtIso: String,
    ) {
        insertReport(report)
        insertOutbox(outbox)
        updateTaskCompletion(
            taskId = report.taskId,
            status = nextTaskStatus,
            completedChecklistJson = completedChecklistJson,
            updatedAtIso = updatedAtIso,
        )
    }
}
