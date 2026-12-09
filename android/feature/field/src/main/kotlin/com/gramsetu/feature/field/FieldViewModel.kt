package com.gramsetu.feature.field

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.field.FieldTaskSyncOutcome
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserProfile
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.domain.repository.FieldInspectionRepository
import com.gramsetu.core.domain.repository.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class FieldDraftState(
    val selectedTaskId: String? = null,
    val checkedItems: Set<String> = emptySet(),
    val notesInput: String = "",
    val localEvidencePaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "25.3176",
    val longitudeInput: String = "82.9739",
    val markCompleted: Boolean = true,
    val statusBanner: String? = null,
    val errorBanner: String? = null,
    val isSyncing: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class FieldViewModel
    @Inject
    constructor(
        private val fieldRepository: FieldInspectionRepository,
        sessionRepository: SessionRepository,
    ) : ViewModel() {
        private val draftState = MutableStateFlow(FieldDraftState())

        private val activeProfileFlow =
            sessionRepository.sessionMode.map { mode ->
                (mode as? SessionMode.Resident)?.profile
            }

        private val tasksFlow =
            activeProfileFlow.flatMapLatest { profile ->
                if (profile != null && isAuthorized(profile)) {
                    fieldRepository.observeAssignedTasks(profile.tenantId, profile.id)
                } else {
                    flowOf(emptyList())
                }
            }

        private val selectedTaskIdFlow =
            combine(tasksFlow, draftState) { tasks, draft ->
                draft.selectedTaskId ?: tasks.firstOrNull()?.id
            }

        private val reportsFlow =
            selectedTaskIdFlow.flatMapLatest { taskId ->
                if (taskId != null) {
                    fieldRepository.observeReportsForTask(taskId)
                } else {
                    flowOf(emptyList())
                }
            }

        val uiState: StateFlow<FieldUiState> =
            combine(activeProfileFlow, tasksFlow, reportsFlow, draftState) { profile, tasks, reports, draft ->
                val resolvedTaskId = draft.selectedTaskId ?: tasks.firstOrNull()?.id
                FieldUiState(
                    activeProfile = profile,
                    isFieldAuthorized = profile != null && isAuthorized(profile),
                    tasks = tasks,
                    selectedTaskId = resolvedTaskId,
                    checkedItems = draft.checkedItems,
                    notesInput = draft.notesInput,
                    localEvidencePaths = draft.localEvidencePaths,
                    includeLocation = draft.includeLocation,
                    latitudeInput = draft.latitudeInput,
                    longitudeInput = draft.longitudeInput,
                    markCompleted = draft.markCompleted,
                    reportsForSelectedTask = reports,
                    statusBanner = draft.statusBanner,
                    errorBanner = draft.errorBanner,
                    isSyncing = draft.isSyncing,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = FieldUiState(),
            )

        fun selectTask(task: InspectionTaskItem) {
            draftState.value =
                draftState.value.copy(
                    selectedTaskId = task.id,
                    checkedItems = task.completedChecklistItems.toSet(),
                    statusBanner = null,
                    errorBanner = null,
                )
        }

        fun toggleChecklistItem(item: String) {
            val current = draftState.value.checkedItems
            val updated = if (item in current) current - item else current + item
            draftState.value = draftState.value.copy(checkedItems = updated, errorBanner = null)
        }

        fun onNotesChanged(notes: String) {
            draftState.value = draftState.value.copy(notesInput = notes, errorBanner = null)
        }

        fun attachEvidencePath(path: String) {
            val trimmed = path.trim()
            if (trimmed.isNotEmpty()) {
                val updated = draftState.value.localEvidencePaths + trimmed
                draftState.value = draftState.value.copy(localEvidencePaths = updated, errorBanner = null)
            }
        }

        fun toggleLocation(enabled: Boolean) {
            draftState.value = draftState.value.copy(includeLocation = enabled, errorBanner = null)
        }

        fun onLatitudeChanged(value: String) {
            draftState.value = draftState.value.copy(latitudeInput = value, errorBanner = null)
        }

        fun onLongitudeChanged(value: String) {
            draftState.value = draftState.value.copy(longitudeInput = value, errorBanner = null)
        }

        fun toggleMarkCompleted(completed: Boolean) {
            draftState.value = draftState.value.copy(markCompleted = completed)
        }

        fun refreshTasks() {
            val profile = uiState.value.activeProfile ?: return
            if (!isAuthorized(profile)) {
                return
            }
            viewModelScope.launch {
                draftState.value = draftState.value.copy(isSyncing = true, errorBanner = null)
                val outcome = fieldRepository.refreshAssignedTasks(profile.tenantId, profile.id)
                val statusMsg =
                    when (outcome) {
                        is FieldTaskSyncOutcome.Synced -> "Synced ${outcome.count} field task(s)."
                        is FieldTaskSyncOutcome.OfflineFallback -> outcome.reason
                    }
                draftState.value = draftState.value.copy(isSyncing = false, statusBanner = statusMsg)
            }
        }

        fun submitOfflineInspection() {
            val state = uiState.value
            val draft = draftState.value
            val profile = state.activeProfile
            val taskId = draft.selectedTaskId ?: state.selectedTaskId
            val trimmedNotes = draft.notesInput.trim()
            when {
                profile == null || !state.isFieldAuthorized -> {
                    draftState.value = draft.copy(errorBanner = "Field Worker login required.")
                }
                taskId == null -> {
                    draftState.value = draft.copy(errorBanner = "Select an inspection task first.")
                }
                trimmedNotes.length < 2 -> {
                    draftState.value = draft.copy(errorBanner = "Enter field notes (at least 2 chars).")
                }
                else -> {
                    val lat = if (draft.includeLocation) draft.latitudeInput.toDoubleOrNull() else null
                    val lon = if (draft.includeLocation) draft.longitudeInput.toDoubleOrNull() else null
                    viewModelScope.launch {
                        val saved =
                            fieldRepository.queueOfflineInspectionReport(
                                taskId = taskId,
                                tenantId = profile.tenantId,
                                authorId = profile.id,
                                notes = trimmedNotes,
                                checklistCompleted = draft.checkedItems.toList(),
                                localEvidencePaths = draft.localEvidencePaths,
                                latitude = lat,
                                longitude = lon,
                                markCompleted = draft.markCompleted,
                            )
                        draftState.value =
                            draftState.value.copy(
                                notesInput = "",
                                localEvidencePaths = emptyList(),
                                statusBanner = "Saved inspection offline (${saved.syncStatus.name}).",
                                errorBanner = null,
                            )
                    }
                }
            }
        }

        private fun isAuthorized(profile: UserProfile): Boolean {
            return profile.role in ALLOWED_FIELD_ROLES
        }

        private companion object {
            val ALLOWED_FIELD_ROLES = setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
        }
    }
