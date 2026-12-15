package com.gramsetu.feature.field

import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.domain.model.UserProfile

data class FieldUiState(
    val activeProfile: UserProfile? = null,
    val isFieldAuthorized: Boolean = false,
    val tasks: List<InspectionTaskItem> = emptyList(),
    val selectedTaskId: String? = null,
    val checkedItems: Set<String> = emptySet(),
    val notesInput: String = "",
    val localEvidencePaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val markCompleted: Boolean = true,
    val reportsForSelectedTask: List<InspectionReportSubmission> = emptyList(),
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val isSyncing: Boolean = false,
)

data class FieldFormCallbacks(
    val onSelectTask: (InspectionTaskItem) -> Unit,
    val onToggleChecklistItem: (String) -> Unit,
    val onNotesChanged: (String) -> Unit,
    val onAttachEvidencePath: (String) -> Unit,
    val onToggleLocation: (Boolean) -> Unit,
    val onLatitudeChanged: (String) -> Unit,
    val onLongitudeChanged: (String) -> Unit,
    val onToggleMarkCompleted: (Boolean) -> Unit,
    val onSubmitOffline: () -> Unit,
    val onRefreshTasks: () -> Unit,
    val onBack: () -> Unit,
    val onRemoveEvidencePath: (String) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSetError: (String) -> Unit = {},
)
