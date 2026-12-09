package com.gramsetu.core.data.local.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.gramsetu.core.domain.field.FieldTaskStatus
import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.domain.model.SyncStatus
import kotlinx.serialization.json.Json

private fun decodeStringList(
    rawJson: String,
    json: Json,
): List<String> = runCatching { json.decodeFromString<List<String>>(rawJson) }.getOrDefault(emptyList())

@Entity(
    tableName = "inspection_task_local",
    indices = [
        Index(value = ["tenant_id", "assignee_id", "updated_at_iso"]),
    ],
)
data class InspectionTaskLocalEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "assignee_id")
    val assigneeId: String,
    @ColumnInfo(name = "title")
    val title: String,
    @ColumnInfo(name = "checklist_json")
    val checklistJson: String,
    @ColumnInfo(name = "completed_checklist_json")
    val completedChecklistJson: String = "[]",
    @ColumnInfo(name = "latitude")
    val latitude: Double? = null,
    @ColumnInfo(name = "longitude")
    val longitude: Double? = null,
    @ColumnInfo(name = "status")
    val status: String,
    @ColumnInfo(name = "due_at_iso")
    val dueAtIso: String? = null,
    @ColumnInfo(name = "updated_at_iso")
    val updatedAtIso: String,
    @ColumnInfo(name = "fetched_at_epoch_ms")
    val fetchedAtEpochMs: Long,
) {
    fun toDomain(json: Json): InspectionTaskItem {
        return InspectionTaskItem(
            id = id,
            tenantId = tenantId,
            assigneeId = assigneeId,
            title = title,
            checklistItems = decodeStringList(checklistJson, json),
            completedChecklistItems = decodeStringList(completedChecklistJson, json),
            latitude = latitude,
            longitude = longitude,
            status = FieldTaskStatus.fromWireValue(status),
            dueAtIso = dueAtIso,
            updatedAtIso = updatedAtIso,
            fetchedAtEpochMs = fetchedAtEpochMs,
        )
    }
}

@Entity(
    tableName = "inspection_report_local",
    indices = [
        Index(value = ["task_id", "created_at_epoch_ms"]),
    ],
)
data class InspectionReportLocalEntity(
    @PrimaryKey
    @ColumnInfo(name = "client_uuid")
    val clientUuid: String,
    @ColumnInfo(name = "task_id")
    val taskId: String,
    @ColumnInfo(name = "tenant_id")
    val tenantId: String,
    @ColumnInfo(name = "author_id")
    val authorId: String,
    @ColumnInfo(name = "notes")
    val notes: String,
    @ColumnInfo(name = "local_evidence_paths_json")
    val localEvidencePathsJson: String,
    @ColumnInfo(name = "evidence_asset_ids_json")
    val evidenceAssetIdsJson: String,
    @ColumnInfo(name = "checklist_completed_json")
    val checklistCompletedJson: String,
    @ColumnInfo(name = "latitude")
    val latitude: Double? = null,
    @ColumnInfo(name = "longitude")
    val longitude: Double? = null,
    @ColumnInfo(name = "mark_completed")
    val markCompleted: Boolean,
    @ColumnInfo(name = "sync_status")
    val syncStatus: String,
    @ColumnInfo(name = "created_at_epoch_ms")
    val createdAtEpochMs: Long,
) {
    fun toDomain(json: Json): InspectionReportSubmission {
        return InspectionReportSubmission(
            clientUuid = clientUuid,
            taskId = taskId,
            tenantId = tenantId,
            authorId = authorId,
            notes = notes,
            localEvidencePaths = decodeStringList(localEvidencePathsJson, json),
            evidenceAssetIds = decodeStringList(evidenceAssetIdsJson, json),
            checklistCompleted = decodeStringList(checklistCompletedJson, json),
            latitude = latitude,
            longitude = longitude,
            markCompleted = markCompleted,
            syncStatus = runCatching { SyncStatus.valueOf(syncStatus) }.getOrDefault(SyncStatus.SAVED_ON_DEVICE),
            createdAtEpochMs = createdAtEpochMs,
        )
    }
}
