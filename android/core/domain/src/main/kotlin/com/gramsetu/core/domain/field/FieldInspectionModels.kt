package com.gramsetu.core.domain.field

import com.gramsetu.core.domain.model.SyncStatus

enum class FieldTaskStatus(val wireValue: String) {
    ASSIGNED("assigned"),
    IN_PROGRESS("in_progress"),
    COMPLETED("completed"),
    ;

    companion object {
        fun fromWireValue(value: String): FieldTaskStatus {
            return entries.firstOrNull {
                it.wireValue.equals(value.trim(), ignoreCase = true)
            } ?: ASSIGNED
        }
    }
}

data class InspectionTaskItem(
    val id: String,
    val tenantId: String,
    val assigneeId: String,
    val title: String,
    val checklistItems: List<String>,
    val completedChecklistItems: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val status: FieldTaskStatus,
    val dueAtIso: String? = null,
    val updatedAtIso: String,
    val fetchedAtEpochMs: Long,
)

data class InspectionReportSubmission(
    val clientUuid: String,
    val taskId: String,
    val tenantId: String,
    val authorId: String,
    val notes: String,
    val localEvidencePaths: List<String> = emptyList(),
    val evidenceAssetIds: List<String> = emptyList(),
    val checklistCompleted: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val markCompleted: Boolean = true,
    val syncStatus: SyncStatus,
    val createdAtEpochMs: Long,
)

sealed interface FieldTaskSyncOutcome {
    data class Synced(val count: Int) : FieldTaskSyncOutcome

    data class OfflineFallback(val reason: String) : FieldTaskSyncOutcome
}
