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
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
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
            combine(
                sessionRepository.sessionMode,
                onboardingRepository.preferences,
            ) { mode, prefs ->
                val tenant =
                    when (mode) {
                        is SessionMode.Guest -> mode.tenantId
                        is SessionMode.Resident -> mode.profile.tenantId
                        is SessionMode.SahayakAssisted -> mode.operatorProfile.tenantId
                        null -> prefs.selectedTenantId ?: DEFAULT_TENANT_ID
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
                    isLoading = f.isLoading,
                    isSaving = f.isSaving,
                    errorMessage = f.errorMessage,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = GrievanceUiState(),
            )

        fun selectTab(tab: GrievanceTab) {
            form.value =
                form.value.copy(
                    selectedTab = tab,
                    statusFeedbackBanner = null,
                    errorMessage = null,
                )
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
            val current = form.value.attachedMediaPaths
            if (path.isNotBlank() && path !in current && current.size < MAX_ATTACHMENTS) {
                form.value = form.value.copy(attachedMediaPaths = current + path, errorMessage = null)
            }
        }

        fun removeMediaPath(path: String) {
            form.value = form.value.copy(attachedMediaPaths = form.value.attachedMediaPaths - path)
        }

        fun setLocationEnabled(enabled: Boolean) {
            form.value = form.value.copy(includeLocation = enabled, errorMessage = null)
        }

        fun updateLatitude(value: String) {
            form.value = form.value.copy(latitudeInput = value, errorMessage = null)
        }

        fun updateLongitude(value: String) {
            form.value = form.value.copy(longitudeInput = value, errorMessage = null)
        }

        fun setError(message: String) {
            form.value = form.value.copy(errorMessage = message)
        }

        fun dismissError() {
            form.value = form.value.copy(errorMessage = null)
        }

        fun checkSimilarGrievances() {
            val current = uiState.value
            val desc = current.description.trim()
            if (desc.length < 3) return
            val coords = resolveValidatedCoordinates(current) ?: (null to null)
            viewModelScope.launch {
                form.value = form.value.copy(isLoading = true, errorMessage = null)
                val matches =
                    trackingRepository.checkDuplicates(
                        DuplicateCheckInput(
                            description = desc,
                            category = current.category,
                            latitude = coords.first,
                            longitude = coords.second,
                        ),
                    )
                form.value =
                    form.value.copy(
                        isLoading = false,
                        duplicateWarnings = matches,
                        errorMessage = trackingRepository.lastErrorMessage(),
                    )
            }
        }

        fun requestReadBack() {
            val current = uiState.value
            if (current.description.trim().length < 3) return
            if (current.includeLocation && resolveValidatedCoordinates(current) == null) {
                val msg =
                    if (current.language == LanguageCode.HINDI) {
                        "अक्षांश और देशांतर दोनों मान्य रूप में दर्ज करें।"
                    } else {
                        "Provide both valid Latitude (-90..90) and Longitude (-180..180)."
                    }
                form.value = form.value.copy(errorMessage = msg)
                return
            }
            form.value = form.value.copy(showReadBackConfirm = true, errorMessage = null)
            speakReadBack()
        }

        fun speakReadBack() {
            val snapshot = uiState.value
            val localizedCategory = localizedCategoryLabel(snapshot.category, snapshot.language)
            val mediaCount = snapshot.attachedMediaPaths.size
            val summary =
                if (snapshot.language == LanguageCode.HINDI) {
                    "श्रेणी: $localizedCategory। विवरण: ${snapshot.description.trim()}। संलग्न फ़ाइलें: $mediaCount।"
                } else {
                    "Category: $localizedCategory. Complaint: ${snapshot.description.trim()}. Attachments: $mediaCount."
                }
            audioPromptPlayer.speak(summary, snapshot.language)
        }

        fun dismissReadBack() {
            audioPromptPlayer.stop()
            form.value = form.value.copy(showReadBackConfirm = false)
        }

        fun confirmAndSaveOffline() {
            val current = uiState.value
            val actors = if (current.isSaving) null else resolveActors(current.sessionMode)
            val coords =
                if (current.includeLocation) {
                    resolveValidatedCoordinates(current)
                } else {
                    null to null
                }
            when {
                actors == null -> Unit
                coords == null ->
                    form.value = form.value.copy(errorMessage = "Provide both valid Latitude and Longitude.")
                else -> launchSaveOffline(current, actors, coords)
            }
        }

        private fun launchSaveOffline(
            current: GrievanceUiState,
            actors: ActorTriple,
            coords: Pair<Double?, Double?>,
        ) {
            viewModelScope.launch {
                form.value = form.value.copy(isSaving = true, errorMessage = null)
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
                            latitude = coords.first,
                            longitude = coords.second,
                        ),
                    )
                outboxScheduler.scheduleImmediateOrWhenOnline()
                audioPromptPlayer.stop()
                form.value =
                    form.value.copy(
                        category = "water",
                        channel = "app",
                        description = "",
                        attachedMediaPaths = emptyList(),
                        includeLocation = false,
                        latitudeInput = "",
                        longitudeInput = "",
                        showReadBackConfirm = false,
                        lastSavedDraft = saved,
                        selectedTab = GrievanceTab.TRACK_COMPLAINTS,
                        duplicateWarnings = emptyList(),
                        isSaving = false,
                    )
            }
        }

        fun retryDraftSync(clientUuid: String) {
            viewModelScope.launch {
                outboxRepository.retryItem(clientUuid)
                outboxScheduler.scheduleImmediateOrWhenOnline()
            }
        }

        fun updateTrackingQuery(query: String) {
            form.value = form.value.copy(trackingIdQuery = query)
        }

        fun lookupTrackingId(trackingId: String) {
            val cleaned = trackingId.trim()
            if (cleaned.isEmpty()) return
            viewModelScope.launch {
                form.value = form.value.copy(isLoading = true, statusFeedbackBanner = null, errorMessage = null)
                val result = trackingRepository.trackByTrackingId(cleaned)
                val err =
                    trackingRepository.lastErrorMessage()
                        ?: if (result == null) {
                            if (uiState.value.language == LanguageCode.HINDI) {
                                "ट्रैकिंग आईडी नहीं मिली।"
                            } else {
                                "Tracking ID not found."
                            }
                        } else {
                            null
                        }
                form.value =
                    form.value.copy(
                        isLoading = false,
                        trackingIdQuery = cleaned,
                        trackedResult = result,
                        errorMessage = err,
                    )
            }
        }

        fun updateReopenReason(reason: String) {
            form.value = form.value.copy(reopenReasonInput = reason)
        }

        fun submitReopen(grievanceId: String) {
            val reason = form.value.reopenReasonInput.trim()
            if (reason.length < 3) return
            viewModelScope.launch {
                form.value = form.value.copy(isLoading = true, errorMessage = null)
                val ok = trackingRepository.reopenGrievance(grievanceId, reason)
                val banner =
                    if (uiState.value.language == LanguageCode.HINDI) {
                        "शिकायत पुनः खोली गई।"
                    } else {
                        "Ticket reopened"
                    }
                form.value =
                    if (ok) {
                        form.value.copy(
                            isLoading = false,
                            reopenReasonInput = "",
                            statusFeedbackBanner = banner,
                            trackedResult =
                                form.value.trackedResult?.takeIf { it.id == grievanceId }?.copy(status = "REOPENED")
                                    ?: form.value.trackedResult,
                        )
                    } else {
                        form.value.copy(
                            isLoading = false,
                            errorMessage = trackingRepository.lastErrorMessage() ?: "Unable to reopen ticket.",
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
                form.value = form.value.copy(isLoading = true, errorMessage = null)
                val ok = trackingRepository.submitFeedback(grievanceId, rating = 5, comment = comment)
                val banner =
                    if (uiState.value.language == LanguageCode.HINDI) {
                        "प्रतिक्रिया दर्ज की गई।"
                    } else {
                        "Feedback recorded"
                    }
                form.value =
                    if (ok) {
                        form.value.copy(
                            isLoading = false,
                            feedbackCommentInput = "",
                            statusFeedbackBanner = banner,
                        )
                    } else {
                        form.value.copy(
                            isLoading = false,
                            errorMessage = trackingRepository.lastErrorMessage() ?: "Unable to submit feedback.",
                        )
                    }
            }
        }

        fun verifyResolution(grievanceId: String) {
            val note = form.value.feedbackCommentInput.trim().ifEmpty { null }
            viewModelScope.launch {
                form.value = form.value.copy(isLoading = true, errorMessage = null)
                val ok = trackingRepository.verifyResolution(grievanceId, rating = 5, note = note)
                val banner =
                    if (uiState.value.language == LanguageCode.HINDI) {
                        "समाधान सत्यापित एवं बंद किया गया।"
                    } else {
                        "Resolution verified & closed"
                    }
                form.value =
                    if (ok) {
                        val updatedTracked =
                            form.value.trackedResult?.takeIf { it.id == grievanceId }?.copy(
                                status = "VERIFIED_CLOSED",
                            ) ?: form.value.trackedResult
                        form.value.copy(
                            isLoading = false,
                            feedbackCommentInput = "",
                            trackedResult = updatedTracked,
                            statusFeedbackBanner = banner,
                        )
                    } else {
                        form.value.copy(
                            isLoading = false,
                            errorMessage = trackingRepository.lastErrorMessage() ?: "Unable to verify resolution.",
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

        private fun resolveValidatedCoordinates(state: GrievanceUiState): Pair<Double, Double>? {
            val lat = state.latitudeInput.trim().toDoubleOrNull()
            val lon = state.longitudeInput.trim().toDoubleOrNull()
            val coordinates =
                if (lat != null && lon != null) {
                    lat to lon
                } else {
                    null
                }
            return coordinates?.takeIf { (y, x) -> y in -90.0..90.0 && x in -180.0..180.0 }
        }

        private fun localizedCategoryLabel(
            category: String,
            lang: LanguageCode,
        ): String {
            return if (lang == LanguageCode.HINDI) {
                when (category.lowercase()) {
                    "water" -> "पेयजल"
                    "sanitation" -> "स्वच्छता"
                    "roads" -> "सड़क व नाली"
                    else -> "अन्य"
                }
            } else {
                category.replaceFirstChar { it.uppercaseChar() }
            }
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
            const val MAX_ATTACHMENTS = 5
        }
    }
