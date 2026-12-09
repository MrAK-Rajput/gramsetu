package com.gramsetu.feature.grievance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.DuplicateCheckInput
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.repository.CreateGrievanceOfflineInput
import com.gramsetu.core.domain.repository.GrievanceTrackingRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.GrievanceDraft
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class GrievanceDraftForm(
    val selectedTab: GrievanceTab = GrievanceTab.FILE_COMPLAINT,
    val category: String = "water",
    val channel: String = "app",
    val description: String = "",
    val attachedMediaPaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val showReadBackConfirm: Boolean = false,
    val lastSavedDraft: GrievanceDraft? = null,
    val trackingIdQuery: String = "",
    val trackedResult: TrackedGrievanceResult? = null,
    val reopenReasonInput: String = "",
    val feedbackCommentInput: String = "",
    val statusFeedbackBanner: String? = null,
    val duplicateWarnings: List<DuplicateCandidate> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class GrievanceViewModel
    @Inject
    constructor(
        private val outboxRepository: OutboxRepository,
        private val outboxScheduler: OutboxScheduler,
        private val trackingRepository: GrievanceTrackingRepository,
        onboardingRepository: OnboardingRepository,
        private val sessionRepository: SessionRepository,
        private val audioPromptPlayer: AudioPromptPlayer,
    ) : ViewModel() {
        private val form = MutableStateFlow(GrievanceDraftForm())

        private val sessionTenantFlow: Flow<Pair<SessionMode?, String>> =
            sessionRepository.sessionMode.map { mode ->
                val tenant =
                    when (mode) {
                        is SessionMode.Guest -> mode.tenantId
                        is SessionMode.Resident -> mode.profile.tenantId
                        is SessionMode.SahayakAssisted -> mode.operatorProfile.tenantId
                        null -> DEFAULT_TENANT_ID
                    }
                mode to tenant
            }

        private val localGrievancesFlow: Flow<List<GrievanceDraft>> =
            sessionTenantFlow.flatMapLatest { (_, tenantId) ->
                outboxRepository.observeGrievances(tenantId)
            }

        val uiState: StateFlow<GrievanceUiState> =
            combine(
                onboardingRepository.preferences,
                sessionTenantFlow,
                localGrievancesFlow,
                form,
            ) { prefs, (mode, _), drafts, f ->
                GrievanceUiState(
                    language = prefs.selectedLanguage ?: LanguageCode.HINDI,
                    sessionMode = mode,
                    selectedTab = f.selectedTab,
                    category = f.category,
                    channel = f.channel,
                    description = f.description,
                    attachedMediaPaths = f.attachedMediaPaths,
                    includeLocation = f.includeLocation,
                    latitudeInput = f.latitudeInput,
                    longitudeInput = f.longitudeInput,
                    showReadBackConfirm = f.showReadBackConfirm,
                    lastSavedDraft = f.lastSavedDraft,
                    localGrievances = drafts,
                    trackingIdQuery = f.trackingIdQuery,
                    trackedResult = f.trackedResult,
                    reopenReasonInput = f.reopenReasonInput,
                    feedbackCommentInput = f.feedbackCommentInput,
                    statusFeedbackBanner = f.statusFeedbackBanner,
                    duplicateWarnings = f.duplicateWarnings,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = GrievanceUiState(),
            )

        fun selectTab(tab: GrievanceTab) {
            form.value = form.value.copy(selectedTab = tab)
        }

        fun selectCategory(category: String) {
            form.value = form.value.copy(category = category)
        }

        fun selectChannel(channel: String) {
            form.value = form.value.copy(channel = channel)
        }

        fun updateDescription(text: String) {
            form.value = form.value.copy(description = text)
        }

        fun attachMediaPath(path: String) {
            if (path.isNotBlank()) {
                form.value = form.value.copy(attachedMediaPaths = form.value.attachedMediaPaths + path)
            }
        }

        fun setLocationEnabled(enabled: Boolean) {
            form.value = form.value.copy(includeLocation = enabled)
        }

        fun updateLatitude(value: String) {
            form.value = form.value.copy(latitudeInput = value)
        }

        fun updateLongitude(value: String) {
            form.value = form.value.copy(longitudeInput = value)
        }

        fun checkSimilarGrievances() {
            val current = uiState.value
            val desc = current.description.trim()
            if (desc.length < 3) {
                return
            }
            val lat = if (current.includeLocation) current.latitudeInput.toDoubleOrNull() else null
            val lon = if (current.includeLocation) current.longitudeInput.toDoubleOrNull() else null
            viewModelScope.launch {
                val matches =
                    trackingRepository.checkDuplicates(
                        DuplicateCheckInput(
                            description = desc,
                            category = current.category,
                            latitude = lat,
                            longitude = lon,
                        ),
                    )
                form.value = form.value.copy(duplicateWarnings = matches)
            }
        }

        fun requestReadBack() {
            if (form.value.description.trim().length < 3) {
                return
            }
            form.value = form.value.copy(showReadBackConfirm = true)
            speakReadBack()
        }

        fun speakReadBack() {
            val snapshot = uiState.value
            val summary =
                if (snapshot.language == LanguageCode.HINDI) {
                    "श्रेणी: ${snapshot.category}। विवरण: ${snapshot.description.trim()}"
                } else {
                    "Category: ${snapshot.category}. Complaint: ${snapshot.description.trim()}"
                }
            audioPromptPlayer.speak(summary, snapshot.language)
        }

        fun dismissReadBack() {
            audioPromptPlayer.stop()
            form.value = form.value.copy(showReadBackConfirm = false)
        }

        fun confirmAndSaveOffline() {
            val current = uiState.value
            val actors = resolveActors(current.sessionMode) ?: return
            viewModelScope.launch {
                val lat = if (current.includeLocation) current.latitudeInput.toDoubleOrNull() else null
                val lon = if (current.includeLocation) current.longitudeInput.toDoubleOrNull() else null
                val saved =
                    outboxRepository.saveGrievanceOffline(
                        CreateGrievanceOfflineInput(
                            tenantId = actors.tenantId,
                            reporterId = actors.reporterId,
                            operatorId = actors.operatorId,
                            consentLogId = actors.consentLogId,
                            channel = current.channel,
                            category = current.category,
                            description = current.description.trim(),
                            localMediaPaths = current.attachedMediaPaths,
                            latitude = lat,
                            longitude = lon,
                        ),
                    )
                outboxScheduler.scheduleImmediateOrWhenOnline()
                audioPromptPlayer.stop()
                form.value =
                    form.value.copy(
                        description = "",
                        attachedMediaPaths = emptyList(),
                        showReadBackConfirm = false,
                        lastSavedDraft = saved,
                        selectedTab = GrievanceTab.TRACK_COMPLAINTS,
                        duplicateWarnings = emptyList(),
                    )
            }
        }

        fun updateTrackingQuery(query: String) {
            form.value = form.value.copy(trackingIdQuery = query)
        }

        fun lookupTrackingId(trackingId: String) {
            val cleaned = trackingId.trim()
            if (cleaned.isEmpty()) {
                return
            }
            viewModelScope.launch {
                val result = trackingRepository.trackByTrackingId(cleaned)
                form.value = form.value.copy(trackingIdQuery = cleaned, trackedResult = result)
            }
        }

        fun updateReopenReason(reason: String) {
            form.value = form.value.copy(reopenReasonInput = reason)
        }

        fun submitReopen(grievanceId: String) {
            val reason = form.value.reopenReasonInput.trim()
            if (reason.length < 3) {
                return
            }
            viewModelScope.launch {
                val ok = trackingRepository.reopenGrievance(grievanceId, reason)
                if (ok) {
                    form.value =
                        form.value.copy(
                            reopenReasonInput = "",
                            statusFeedbackBanner = "Ticket reopened",
                        )
                }
            }
        }

        fun updateFeedbackComment(comment: String) {
            form.value = form.value.copy(feedbackCommentInput = comment)
        }

        fun submitFeedback(grievanceId: String) {
            val comment = form.value.feedbackCommentInput.trim().ifEmpty { null }
            viewModelScope.launch {
                val ok = trackingRepository.submitFeedback(grievanceId, rating = 5, comment = comment)
                if (ok) {
                    form.value =
                        form.value.copy(
                            feedbackCommentInput = "",
                            statusFeedbackBanner = "Feedback recorded",
                        )
                }
            }
        }

        fun verifyResolution(grievanceId: String) {
            val note = form.value.feedbackCommentInput.trim().ifEmpty { null }
            viewModelScope.launch {
                val ok = trackingRepository.verifyResolution(grievanceId, rating = 5, note = note)
                if (ok) {
                    val updatedTracked =
                        form.value.trackedResult?.takeIf { it.id == grievanceId }?.copy(
                            status = "VERIFIED_CLOSED",
                        ) ?: form.value.trackedResult
                    form.value =
                        form.value.copy(
                            feedbackCommentInput = "",
                            trackedResult = updatedTracked,
                            statusFeedbackBanner = "Resolution verified & closed",
                        )
                }
            }
        }

        fun endAssistedOrGuestSession() {
            audioPromptPlayer.stop()
            viewModelScope.launch {
                sessionRepository.endAssistedOrGuestSession()
            }
        }

        override fun onCleared() {
            audioPromptPlayer.stop()
            super.onCleared()
        }

        private data class ActorTriple(
            val tenantId: String,
            val reporterId: String,
            val operatorId: String?,
            val consentLogId: String?,
        )

        private fun resolveActors(sessionMode: SessionMode?): ActorTriple? {
            return when (sessionMode) {
                is SessionMode.Resident ->
                    ActorTriple(
                        tenantId = sessionMode.profile.tenantId,
                        reporterId = sessionMode.profile.id,
                        operatorId = null,
                        consentLogId = null,
                    )
                is SessionMode.SahayakAssisted ->
                    ActorTriple(
                        tenantId = sessionMode.operatorProfile.tenantId,
                        reporterId = sessionMode.operatorProfile.id,
                        operatorId = sessionMode.operatorProfile.id,
                        consentLogId = sessionMode.consentLogId,
                    )
                is SessionMode.Guest, null -> null
            }
        }

        private companion object {
            const val DEFAULT_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
        }
    }
