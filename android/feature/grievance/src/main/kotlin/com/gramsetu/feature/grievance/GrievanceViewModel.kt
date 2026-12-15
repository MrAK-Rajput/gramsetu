package com.gramsetu.feature.grievance

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gramsetu.core.domain.audio.AudioPromptPlayer
import com.gramsetu.core.domain.grievance.DuplicateCheckInput
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.repository.GrievanceTrackingRepository
import com.gramsetu.core.domain.repository.OnboardingRepository
import com.gramsetu.core.domain.repository.OutboxRepository
import com.gramsetu.core.domain.repository.OutboxScheduler
import com.gramsetu.core.domain.repository.ProfileRepository
import com.gramsetu.core.domain.repository.ServerLinkResult
import com.gramsetu.core.domain.repository.SessionRepository
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
@Suppress("LargeClass", "TooManyFunctions")
class GrievanceViewModel
    @Inject
    @Suppress("LongParameterList")
    constructor(
        private val outboxRepository: OutboxRepository,
        private val outboxScheduler: OutboxScheduler,
        private val trackingRepository: GrievanceTrackingRepository,
        onboardingRepository: OnboardingRepository,
        private val sessionRepository: SessionRepository,
        private val audioPromptPlayer: AudioPromptPlayer,
        private val savedStateHandle: SavedStateHandle,
        private val profileRepository: ProfileRepository?,
    ) : ViewModel() {
        constructor(
            outboxRepository: OutboxRepository,
            outboxScheduler: OutboxScheduler,
            trackingRepository: GrievanceTrackingRepository,
            onboardingRepository: OnboardingRepository,
            sessionRepository: SessionRepository,
            audioPromptPlayer: AudioPromptPlayer,
        ) : this(
            outboxRepository = outboxRepository,
            outboxScheduler = outboxScheduler,
            trackingRepository = trackingRepository,
            onboardingRepository = onboardingRepository,
            sessionRepository = sessionRepository,
            audioPromptPlayer = audioPromptPlayer,
            savedStateHandle = SavedStateHandle(),
            profileRepository = null,
        )

        private val form = MutableStateFlow(GrievanceDraftHelper.restore(savedStateHandle))
        private var lastObservedSessionKey: String? = null
        private var hasInitializedSessionKey = false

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
            sessionTenantFlow.flatMapLatest { (mode, tenantId) ->
                val profileId = GrievanceDraftHelper.resolveProfileId(mode)
                if (profileId == null) {
                    flowOf(emptyList())
                } else {
                    outboxRepository.observeGrievancesForProfile(tenantId, profileId)
                }
            }

        private val needsServerSignInFlow: Flow<Boolean> =
            sessionRepository.sessionMode.flatMapLatest { mode ->
                val profileId = GrievanceDraftHelper.resolveProfileId(mode)
                val repo = profileRepository
                if (profileId != null && repo != null) {
                    repo.observeHasServerTokens(profileId).map { !it }
                } else {
                    flowOf(false)
                }
            }

        init {
            viewModelScope.launch {
                sessionRepository.sessionMode.collect { mode ->
                    handleSessionChange(mode)
                }
            }
        }

        private suspend fun handleSessionChange(mode: SessionMode?) {
            val newKey = GrievanceDraftHelper.sessionKeyFor(mode)
            if (!hasInitializedSessionKey) {
                hasInitializedSessionKey = true
                lastObservedSessionKey = newKey
                val actors = GrievanceDraftHelper.resolveActors(mode)
                val shouldHydrate =
                    form.value.description.isBlank() &&
                        form.value.attachedMediaPaths.isEmpty()
                if (actors != null && shouldHydrate) {
                    val roomDraft = outboxRepository.loadActiveDraft(actors.tenantId, actors.reporterId)
                    if (roomDraft != null) {
                        val merged = GrievanceDraftHelper.mergeRoomDraft(form.value, roomDraft)
                        form.value = merged
                        GrievanceDraftHelper.save(savedStateHandle, merged)
                    }
                }
            } else if (newKey != lastObservedSessionKey) {
                lastObservedSessionKey = newKey
                val reset = GrievanceDraftForm()
                form.value = reset
                GrievanceDraftHelper.save(savedStateHandle, reset)
                GrievanceDraftHelper.setPendingCapturePath(savedStateHandle, null)
            }
        }

        val uiState: StateFlow<GrievanceUiState> =
            combine(
                onboardingRepository.preferences,
                sessionTenantFlow,
                localGrievancesFlow,
                needsServerSignInFlow,
                form,
            ) { prefs, (mode, _), drafts, needsSignIn, f ->
                GrievanceUiState(
                    language = prefs.selectedLanguage ?: LanguageCode.HINDI,
                    sessionMode = mode,
                    isSessionLoaded = true,
                    needsServerSignIn = needsSignIn,
                    selectedTenantBbox = prefs.selectedTenantBbox,
                    selectedTab = f.selectedTab,
                    category = f.category,
                    channel = f.channel,
                    description = f.description,
                    attachedMediaPaths = f.attachedMediaPaths,
                    includeLocation = f.includeLocation,
                    latitudeInput = f.latitudeInput,
                    longitudeInput = f.longitudeInput,
                    gpsAccuracyMeters = f.gpsAccuracyMeters,
                    isCapturingGps = f.isCapturingGps,
                    gpsErrorMessage = f.gpsErrorMessage,
                    gpsPermanentlyDenied = f.gpsPermanentlyDenied,
                    locationLabel = f.locationLabel,
                    showReadBackConfirm = f.showReadBackConfirm,
                    currentStep = f.currentStep,
                    showSubmissionSuccess = f.showSubmissionSuccess,
                    lastSavedDraft = f.lastSavedDraft,
                    localGrievances = drafts,
                    trackingIdQuery = f.trackingIdQuery,
                    trackedResult = f.trackedResult,
                    reopenReasonInput = f.reopenReasonInput,
                    feedbackCommentInput = f.feedbackCommentInput,
                    statusFeedbackBanner = f.statusFeedbackBanner,
                    duplicateWarnings = f.duplicateWarnings,
                    duplicateCheckState = f.duplicateCheckState,
                    isLoading = f.isLoading,
                    isSaving = f.isSaving,
                    errorMessage = f.errorMessage,
                )
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = GrievanceUiState(isSessionLoaded = false),
            )

        fun selectTab(tab: GrievanceTab) =
            updateFormAndSaveState {
                it.copy(
                    selectedTab = tab,
                    lastSavedDraft = null,
                    showSubmissionSuccess = false,
                    statusFeedbackBanner = null,
                    errorMessage = null,
                )
            }

        fun dismissSavedBanner() =
            updateFormAndSaveState {
                it.copy(lastSavedDraft = null, showSubmissionSuccess = false)
            }

        fun selectStep(step: GrievanceStep) =
            updateFormAndPersistDraft {
                it.copy(
                    currentStep = step,
                    showReadBackConfirm = step == GrievanceStep.REVIEW,
                    showSubmissionSuccess = false,
                    errorMessage = null,
                )
            }

        fun nextStep() {
            val current = uiState.value
            val next = GrievanceDraftHelper.resolveStepOnNext(current)
            when {
                next != null -> selectStep(next)
                current.currentStep == GrievanceStep.PHOTO_LOCATION -> requestReadBack()
                current.currentStep == GrievanceStep.REVIEW -> confirmAndSaveOffline()
            }
        }

        fun previousStep() = selectStep(GrievanceDraftHelper.previousStepOf(form.value.currentStep))

        fun doneAfterSubmit() {
            updateFormAndPersistDraft {
                it.copy(
                    currentStep = GrievanceStep.CATEGORY,
                    showSubmissionSuccess = false,
                    lastSavedDraft = null,
                )
            }
        }

        fun trackLatestDraft(trackingOrLocalId: String) {
            updateFormAndSaveState {
                it.copy(
                    selectedTab = GrievanceTab.TRACK_COMPLAINTS,
                    showSubmissionSuccess = false,
                    trackingIdQuery = trackingOrLocalId,
                )
            }
            if (trackingOrLocalId.startsWith("GS-")) {
                lookupTrackingId(trackingOrLocalId)
            }
        }

        fun syncAllPending() {
            viewModelScope.launch {
                val retryable =
                    uiState.value.localGrievances.filter {
                        it.syncStatus == SyncStatus.FAILED_RETRY ||
                            it.syncStatus == SyncStatus.FAILED_PERMANENT
                    }
                retryable.forEach { outboxRepository.retryItem(it.clientUuid) }
                outboxScheduler.scheduleImmediateOrWhenOnline()
            }
        }

        fun selectCategory(category: String) =
            updateFormAndPersistDraft { it.copy(category = category, duplicateCheckState = DuplicateCheckUiState.Idle) }

        fun selectChannel(channel: String) = updateFormAndPersistDraft { it.copy(channel = channel) }

        fun updateDescription(text: String) =
            updateFormAndPersistDraft { it.copy(description = text, duplicateCheckState = DuplicateCheckUiState.Idle) }

        fun prepareCameraCapture(path: String) = GrievanceDraftHelper.setPendingCapturePath(savedStateHandle, path)

        fun completeCameraCapture() {
            val pendingPath = GrievanceDraftHelper.takePendingCapturePath(savedStateHandle) ?: return
            val file = File(pendingPath)
            if (!file.exists() || file.length() == 0L) {
                runCatching { file.delete() }
                return
            }
            val originalPath = file.absolutePath
            attachMediaPath(originalPath)
            if (file.length() >= MIN_IMAGE_COMPRESS_BYTES) {
                viewModelScope.launch {
                    val cleanPath =
                        withContext(Dispatchers.IO) {
                            DeviceCaptureHelper.compressCapturedImageInPlace(originalPath)
                        }
                    if (cleanPath != originalPath) {
                        updateFormAndPersistDraft { current ->
                            val updated =
                                current.attachedMediaPaths.map { path ->
                                    if (path == originalPath) cleanPath else path
                                }
                            current.copy(attachedMediaPaths = updated)
                        }
                    }
                }
            }
        }

        fun cancelCameraCapture() {
            val pendingPath = GrievanceDraftHelper.takePendingCapturePath(savedStateHandle) ?: return
            runCatching { File(pendingPath).delete() }
        }

        fun attachMediaPath(path: String) {
            val current = form.value.attachedMediaPaths
            if (path.isNotBlank() && path !in current && current.size < MAX_ATTACHMENTS) {
                updateFormAndPersistDraft { it.copy(attachedMediaPaths = current + path, errorMessage = null) }
            }
        }

        fun removeMediaPath(path: String) {
            updateFormAndPersistDraft { it.copy(attachedMediaPaths = it.attachedMediaPaths - path) }
        }

        fun setLocationEnabled(enabled: Boolean) {
            updateFormAndPersistDraft {
                it.copy(
                    includeLocation = enabled,
                    gpsErrorMessage = if (enabled) it.gpsErrorMessage else null,
                    errorMessage = null,
                )
            }
        }

        fun updateLatitude(value: String) {
            updateFormAndPersistDraft { it.copy(latitudeInput = value, gpsErrorMessage = null, errorMessage = null) }
        }

        fun updateLongitude(value: String) {
            updateFormAndPersistDraft { it.copy(longitudeInput = value, gpsErrorMessage = null, errorMessage = null) }
        }

        fun updateLocationLabel(label: String) {
            updateFormAndPersistDraft { it.copy(locationLabel = label, gpsErrorMessage = null, errorMessage = null) }
        }

        fun startGpsCapture() {
            updateFormAndSaveState {
                it.copy(
                    includeLocation = true,
                    isCapturingGps = true,
                    gpsErrorMessage = null,
                    gpsPermanentlyDenied = false,
                )
            }
        }

        fun applyGpsFix(
            latitude: Double,
            longitude: Double,
            accuracyMeters: Float,
        ) {
            val current = uiState.value
            val latStr = "%.6f".format(latitude)
            val lonStr = "%.6f".format(longitude)
            val (_, boundsError) =
                GrievanceDraftHelper.validateOptionalCoordinates(
                    latStr = latStr,
                    lonStr = lonStr,
                    bbox = current.selectedTenantBbox,
                    language = current.language,
                )
            if (boundsError != null) {
                updateFormAndSaveState {
                    it.copy(
                        isCapturingGps = false,
                        gpsErrorMessage = boundsError,
                        gpsPermanentlyDenied = false,
                    )
                }
            } else {
                updateFormAndPersistDraft {
                    it.copy(
                        includeLocation = true,
                        isCapturingGps = false,
                        latitudeInput = latStr,
                        longitudeInput = lonStr,
                        gpsAccuracyMeters = accuracyMeters,
                        gpsErrorMessage = null,
                        gpsPermanentlyDenied = false,
                        errorMessage = null,
                    )
                }
            }
        }

        fun onGpsCaptureError(
            message: String,
            permanentlyDenied: Boolean,
        ) {
            updateFormAndSaveState {
                it.copy(
                    isCapturingGps = false,
                    gpsErrorMessage = message,
                    gpsPermanentlyDenied = permanentlyDenied,
                )
            }
        }

        fun clearGpsFix() {
            updateFormAndPersistDraft {
                it.copy(
                    latitudeInput = "",
                    longitudeInput = "",
                    gpsAccuracyMeters = null,
                    gpsErrorMessage = null,
                    gpsPermanentlyDenied = false,
                )
            }
        }

        fun setError(message: String) = updateFormAndSaveState { it.copy(errorMessage = message) }

        fun dismissError() = updateFormAndSaveState { it.copy(errorMessage = null) }

        fun linkWithPin(pin: String) {
            val repo = profileRepository ?: return
            viewModelScope.launch {
                updateFormAndSaveState { it.copy(isLoading = true, errorMessage = null) }
                val errMsg =
                    when (val res = repo.linkActiveProfileOnline(pin)) {
                        is ServerLinkResult.Linked -> {
                            outboxScheduler.scheduleImmediateOrWhenOnline()
                            null
                        }
                        is ServerLinkResult.InvalidPin ->
                            "Incorrect PIN. ${res.attemptsRemaining} attempt(s) left."
                        ServerLinkResult.LockedOut -> "Profile temporarily locked."
                        is ServerLinkResult.NeedsSignIn -> res.reason
                        is ServerLinkResult.Offline -> res.reason
                    }
                updateFormAndSaveState { it.copy(isLoading = false, errorMessage = errMsg) }
            }
        }

        fun checkSimilarGrievances() {
            val current = uiState.value
            val desc = current.description.trim()
            if (desc.length < 3) return
            val coords =
                GrievanceDraftHelper.resolveCoordinates(current.latitudeInput, current.longitudeInput)
                    ?: (null to null)
            viewModelScope.launch {
                updateFormAndSaveState {
                    it.copy(
                        isLoading = true,
                        duplicateCheckState = DuplicateCheckUiState.Checking,
                        errorMessage = null,
                    )
                }
                val matches =
                    trackingRepository.checkDuplicates(
                        DuplicateCheckInput(
                            description = desc,
                            category = current.category,
                            latitude = coords.first,
                            longitude = coords.second,
                        ),
                    )
                val err = trackingRepository.lastErrorMessage()
                val nextCheckState =
                    when {
                        matches.isNotEmpty() -> DuplicateCheckUiState.Found(matches.size)
                        err != null -> DuplicateCheckUiState.OfflineOrSkipped(err)
                        else -> DuplicateCheckUiState.NoMatch
                    }
                updateFormAndSaveState {
                    it.copy(
                        isLoading = false,
                        duplicateWarnings = matches,
                        duplicateCheckState = nextCheckState,
                    )
                }
            }
        }

        fun requestReadBack() {
            val current = uiState.value
            val hasTextOrAudio =
                current.description.trim().length >= 3 ||
                    current.attachedMediaPaths.any { DeviceCaptureHelper.isAudioPath(it) }
            if (!hasTextOrAudio) return
            val (_, coordError) =
                if (current.includeLocation) {
                    GrievanceDraftHelper.validateOptionalCoordinates(
                        latStr = current.latitudeInput,
                        lonStr = current.longitudeInput,
                        bbox = current.selectedTenantBbox,
                        language = current.language,
                    )
                } else {
                    null to null
                }
            if (coordError != null) {
                updateFormAndSaveState { it.copy(gpsErrorMessage = coordError, errorMessage = coordError) }
                return
            }
            updateFormAndPersistDraft {
                it.copy(
                    currentStep = GrievanceStep.REVIEW,
                    showReadBackConfirm = true,
                    errorMessage = null,
                    gpsErrorMessage = null,
                )
            }
            speakReadBack()
        }

        fun speakReadBack() {
            val snapshot = uiState.value
            val summary =
                GrievanceDraftHelper.buildReadBackSummary(
                    category = snapshot.category,
                    description = snapshot.description,
                    mediaCount = snapshot.attachedMediaPaths.size,
                    language = snapshot.language,
                )
            audioPromptPlayer.speak(summary, snapshot.language)
        }

        fun dismissReadBack() {
            audioPromptPlayer.stop()
            updateFormAndPersistDraft {
                it.copy(showReadBackConfirm = false, currentStep = GrievanceStep.PHOTO_LOCATION)
            }
        }

        fun confirmAndSaveOffline() {
            val current = uiState.value
            val actors = if (current.isSaving) null else GrievanceDraftHelper.resolveActors(current.sessionMode)
            val (coords, coordError) =
                if (current.includeLocation) {
                    GrievanceDraftHelper.validateOptionalCoordinates(
                        latStr = current.latitudeInput,
                        lonStr = current.longitudeInput,
                        bbox = current.selectedTenantBbox,
                        language = current.language,
                    )
                } else {
                    null to null
                }
            when {
                actors == null -> Unit
                coordError != null ->
                    updateFormAndSaveState {
                        it.copy(gpsErrorMessage = coordError, errorMessage = coordError)
                    }
                else -> launchSaveOffline(current, actors, coords ?: (null to null))
            }
        }

        private fun launchSaveOffline(
            current: GrievanceUiState,
            actors: GrievanceActorTriple,
            coords: Pair<Double?, Double?>,
        ) {
            viewModelScope.launch {
                updateFormAndSaveState { it.copy(isSaving = true, errorMessage = null) }
                val input = GrievanceDraftHelper.buildOfflineInputFromState(actors, current, coords)
                val saved = outboxRepository.saveGrievanceOffline(input)
                outboxScheduler.scheduleImmediateOrWhenOnline()
                audioPromptPlayer.stop()
                updateFormAndSaveState { GrievanceDraftHelper.resetAfterSubmit(it, saved) }
            }
        }

        fun retryDraftSync(clientUuid: String) {
            viewModelScope.launch {
                outboxRepository.retryItem(clientUuid)
                outboxScheduler.scheduleImmediateOrWhenOnline()
            }
        }

        fun updateTrackingQuery(query: String) = updateFormAndSaveState { it.copy(trackingIdQuery = query) }

        fun lookupTrackingId(trackingId: String) {
            val cleaned = trackingId.trim()
            if (cleaned.isEmpty()) return
            viewModelScope.launch {
                updateFormAndSaveState {
                    it.copy(isLoading = true, statusFeedbackBanner = null, errorMessage = null)
                }
                val remoteResult = trackingRepository.trackByTrackingId(cleaned)
                val localFallback =
                    if (remoteResult == null) {
                        GrievanceDraftHelper.resolveOfflineTrackedFallback(
                            uiState.value.localGrievances,
                            cleaned,
                        )
                    } else {
                        null
                    }
                val result = remoteResult ?: localFallback
                val err =
                    if (result != null) {
                        null
                    } else {
                        trackingRepository.lastErrorMessage()
                            ?: if (uiState.value.language == LanguageCode.HINDI) {
                                "ट्रैकिंग आईडी नहीं मिली।"
                            } else {
                                "Tracking ID not found."
                            }
                    }
                updateFormAndSaveState {
                    it.copy(
                        isLoading = false,
                        trackingIdQuery = cleaned,
                        trackedResult = result,
                        errorMessage = err,
                    )
                }
            }
        }

        fun updateReopenReason(reason: String) = updateFormAndSaveState { it.copy(reopenReasonInput = reason) }

        fun submitReopen(grievanceId: String) {
            val reason = form.value.reopenReasonInput.trim()
            if (reason.length < 3) return
            viewModelScope.launch {
                updateFormAndSaveState { it.copy(isLoading = true, errorMessage = null) }
                val ok = trackingRepository.reopenGrievance(grievanceId, reason)
                val banner =
                    if (uiState.value.language == LanguageCode.HINDI) "शिकायत पुनः खोली गई।" else "Ticket reopened"
                updateFormAndSaveState { current ->
                    if (ok) {
                        current.copy(
                            isLoading = false,
                            reopenReasonInput = "",
                            statusFeedbackBanner = banner,
                            trackedResult =
                                current.trackedResult?.takeIf { it.id == grievanceId }?.copy(status = "REOPENED")
                                    ?: current.trackedResult,
                        )
                    } else {
                        current.copy(
                            isLoading = false,
                            errorMessage = trackingRepository.lastErrorMessage() ?: "Unable to reopen ticket.",
                        )
                    }
                }
            }
        }

        fun updateFeedbackComment(comment: String) = updateFormAndSaveState { it.copy(feedbackCommentInput = comment) }

        fun submitFeedback(grievanceId: String) {
            val comment = form.value.feedbackCommentInput.trim().ifEmpty { null }
            viewModelScope.launch {
                updateFormAndSaveState { it.copy(isLoading = true, errorMessage = null) }
                val ok = trackingRepository.submitFeedback(grievanceId, rating = 5, comment = comment)
                val banner =
                    if (uiState.value.language == LanguageCode.HINDI) "प्रतिक्रिया दर्ज की गई।" else "Feedback recorded"
                updateFormAndSaveState { current ->
                    if (ok) {
                        current.copy(isLoading = false, feedbackCommentInput = "", statusFeedbackBanner = banner)
                    } else {
                        current.copy(
                            isLoading = false,
                            errorMessage = trackingRepository.lastErrorMessage() ?: "Unable to submit feedback.",
                        )
                    }
                }
            }
        }

        fun verifyResolution(grievanceId: String) {
            val note = form.value.feedbackCommentInput.trim().ifEmpty { null }
            viewModelScope.launch {
                updateFormAndSaveState { it.copy(isLoading = true, errorMessage = null) }
                val ok = trackingRepository.verifyResolution(grievanceId, rating = 5, note = note)
                val banner =
                    if (uiState.value.language == LanguageCode.HINDI) {
                        "समाधान सत्यापित एवं बंद किया गया।"
                    } else {
                        "Resolution verified & closed"
                    }
                updateFormAndSaveState { current ->
                    if (ok) {
                        val updatedTracked =
                            current.trackedResult?.takeIf { it.id == grievanceId }?.copy(
                                status = "VERIFIED_CLOSED",
                            ) ?: current.trackedResult
                        current.copy(
                            isLoading = false,
                            feedbackCommentInput = "",
                            trackedResult = updatedTracked,
                            statusFeedbackBanner = banner,
                        )
                    } else {
                        current.copy(
                            isLoading = false,
                            errorMessage = trackingRepository.lastErrorMessage() ?: "Unable to verify resolution.",
                        )
                    }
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

        private inline fun updateFormAndSaveState(transform: (GrievanceDraftForm) -> GrievanceDraftForm) {
            val next = transform(form.value)
            form.value = next
            GrievanceDraftHelper.save(savedStateHandle, next)
        }

        private inline fun updateFormAndPersistDraft(transform: (GrievanceDraftForm) -> GrievanceDraftForm) {
            val next = transform(form.value)
            form.value = next
            GrievanceDraftHelper.save(savedStateHandle, next)
            val actors = GrievanceDraftHelper.resolveActors(uiState.value.sessionMode) ?: return
            viewModelScope.launch {
                if (next.description.isBlank() && next.attachedMediaPaths.isEmpty() && !next.includeLocation) {
                    outboxRepository.clearActiveDraft(actors.tenantId, actors.reporterId)
                } else {
                    outboxRepository.saveDraft(
                        GrievanceDraftHelper.buildOfflineInputFromForm(actors, next),
                    )
                }
            }
        }

        private companion object {
            const val DEFAULT_TENANT_ID = "0193a8f0-0000-7000-8000-000000000001"
            const val MAX_ATTACHMENTS = 5
            const val MIN_IMAGE_COMPRESS_BYTES = 128L
        }
    }
