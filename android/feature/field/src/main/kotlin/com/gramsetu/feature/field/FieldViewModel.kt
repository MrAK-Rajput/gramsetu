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
    val checkedItems: Set<String>? = null,
    val notesInput: String = "",
    val localEvidencePaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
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
                val resolvedTask =
                    tasks.firstOrNull { it.id == draft.selectedTaskId }
                        ?: tasks.firstOrNull()
                val resolvedChecked =
                    draft.checkedItems ?: resolvedTask?.completedChecklistItems?.toSet().orEmpty()
                FieldUiState(
                    activeProfile = profile,
                    isFieldAuthorized = profile != null && isAuthorized(profile),
                    tasks = tasks,
                    selectedTaskId = resolvedTask?.id,
                    checkedItems = resolvedChecked,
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
                FieldDraftState(
                    selectedTaskId = task.id,
                    checkedItems = task.completedChecklistItems.toSet(),
                )
        }

        fun toggleChecklistItem(item: String) {
            val base = uiState.value.checkedItems
            val updated = if (item in base) base - item else base + item
            draftState.value = draftState.value.copy(checkedItems = updated, errorBanner = null)
        }

        fun onNotesChanged(notes: String) {
            draftState.value = draftState.value.copy(notesInput = notes, errorBanner = null)
        }

        fun attachEvidencePath(path: String) {
            val trimmed = path.trim()
            val current = draftState.value.localEvidencePaths
            if (trimmed.isNotEmpty() && trimmed !in current && current.size < MAX_EVIDENCE) {
                draftState.value = draftState.value.copy(localEvidencePaths = current + trimmed, errorBanner = null)
            }
        }

        fun removeEvidencePath(path: String) {
            draftState.value =
                draftState.value.copy(localEvidencePaths = draftState.value.localEvidencePaths - path)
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

        fun setError(message: String) {
            draftState.value = draftState.value.copy(errorBanner = message)
        }

        fun dismissError() {
            draftState.value = draftState.value.copy(errorBanner = null)
        }

        fun refreshTasks() {
            val profile = uiState.value.activeProfile ?: return
            if (!isAuthorized(profile)) return
            viewModelScope.launch {
                draftState.value = draftState.value.copy(isSyncing = true, errorBanner = null, statusBanner = null)
                when (val outcome = fieldRepository.refreshAssignedTasks(profile.tenantId, profile.id)) {
                    is FieldTaskSyncOutcome.Synced ->
                        draftState.value =
                            draftState.value.copy(
                                isSyncing = false,
                                statusBanner = "Synced ${outcome.count} field task(s).",
                            )
                    is FieldTaskSyncOutcome.OfflineFallback ->
                        draftState.value =
                            draftState.value.copy(
                                isSyncing = false,
                                errorBanner = outcome.reason,
                            )
                }
            }
        }

        fun submitOfflineInspection() {
            val state = uiState.value
            val draft = draftState.value
            val validationError = validateSubmission(state, draft)
            val profile = state.activeProfile
            val taskId = state.selectedTaskId
            if (validationError != null || profile == null || taskId == null) {
                draftState.value = draft.copy(errorBanner = validationError ?: "Invalid task/session state.")
            } else {
                val coords = resolveCoordinates(draft)
                viewModelScope.launch {
                    val saved =
                        fieldRepository.queueOfflineInspectionReport(
                            taskId = taskId,
                            tenantId = profile.tenantId,
                            authorId = profile.id,
                            notes = draft.notesInput.trim(),
                            checklistCompleted = state.checkedItems.toList(),
                            localEvidencePaths = draft.localEvidencePaths,
                            latitude = coords.first,
                            longitude = coords.second,
                            markCompleted = draft.markCompleted,
                        )
                    draftState.value =
                        draftState.value.copy(
                            notesInput = "",
                            localEvidencePaths = emptyList(),
                            checkedItems = null,
                            statusBanner = "Saved inspection offline (${saved.syncStatus.name}).",
                            errorBanner = null,
                        )
                }
            }
        }

        private fun validateSubmission(
            state: FieldUiState,
            draft: FieldDraftState,
        ): String? {
            val trimmedNotes = draft.notesInput.trim()
            val lat = draft.latitudeInput.trim().toDoubleOrNull()
            val lon = draft.longitudeInput.trim().toDoubleOrNull()
            val hasAnyCoordInput = draft.latitudeInput.isNotBlank() || draft.longitudeInput.isNotBlank()
            val validCoordValues = lat != null && lon != null && lat in -90.0..90.0 && lon in -180.0..180.0
            return when {
                state.activeProfile == null || !state.isFieldAuthorized -> "Field Worker login required."
                state.selectedTaskId == null -> "Select an inspection task first."
                trimmedNotes.length < 2 -> "Enter field notes (at least 2 chars)."
                draft.includeLocation && hasAnyCoordInput && !validCoordValues ->
                    "Enter both valid Latitude & Longitude."
                else -> null
            }
        }

        private fun resolveCoordinates(draft: FieldDraftState): Pair<Double?, Double?> {
            if (!draft.includeLocation) return null to null
            val lat = draft.latitudeInput.trim().toDoubleOrNull()
            val lon = draft.longitudeInput.trim().toDoubleOrNull()
            return lat to lon
        }

        private fun isAuthorized(profile: UserProfile): Boolean {
            return profile.role in ALLOWED_FIELD_ROLES
        }

        private companion object {
            val ALLOWED_FIELD_ROLES = setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
            const val MAX_EVIDENCE = 5
        }
    }
