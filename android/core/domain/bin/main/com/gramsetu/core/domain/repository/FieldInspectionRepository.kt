package com.gramsetu.core.domain.repository

import com.gramsetu.core.domain.field.FieldTaskSyncOutcome
import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import kotlinx.coroutines.flow.Flow

interface FieldInspectionRepository {
    fun observeAssignedTasks(
        tenantId: String,
        assigneeId: String,
    ): Flow<List<InspectionTaskItem>>

    fun observeReportsForTask(taskId: String): Flow<List<InspectionReportSubmission>>

    suspend fun refreshAssignedTasks(
        tenantId: String,
        assigneeId: String,
    ): FieldTaskSyncOutcome

    @Suppress("LongParameterList")
    suspend fun queueOfflineInspectionReport(
        taskId: String,
        tenantId: String,
        authorId: String,
        notes: String,
        checklistCompleted: List<String>,
        localEvidencePaths: List<String>,
        latitude: Double? = null,
        longitude: Double? = null,
        markCompleted: Boolean = true,
    ): InspectionReportSubmission
}
