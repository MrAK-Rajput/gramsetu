package com.gramsetu.feature.grievance

import com.gramsetu.core.domain.grievance.DuplicateCandidate
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.TenantBoundingBox
import com.gramsetu.core.domain.sync.GrievanceDraft

enum class GrievanceTab {
    FILE_COMPLAINT,
    TRACK_COMPLAINTS,
}

enum class GrievanceStep {
    CATEGORY,
    DESCRIBE,
    PHOTO_LOCATION,
    REVIEW,
}

sealed interface DuplicateCheckUiState {
    data object Idle : DuplicateCheckUiState

    data object Checking : DuplicateCheckUiState

    data class Found(val count: Int) : DuplicateCheckUiState

    data object NoMatch : DuplicateCheckUiState

    data class OfflineOrSkipped(val reason: String? = null) : DuplicateCheckUiState
}

data class GrievanceUiState(
    val language: LanguageCode = LanguageCode.HINDI,
    val sessionMode: SessionMode? = null,
    val isSessionLoaded: Boolean = true,
    val needsServerSignIn: Boolean = false,
    val selectedTenantBbox: TenantBoundingBox? = null,
    val selectedTab: GrievanceTab = GrievanceTab.FILE_COMPLAINT,
    val category: String = "water",
    val channel: String = "app",
    val description: String = "",
    val attachedMediaPaths: List<String> = emptyList(),
    val includeLocation: Boolean = false,
    val latitudeInput: String = "",
    val longitudeInput: String = "",
    val gpsAccuracyMeters: Float? = null,
    val isCapturingGps: Boolean = false,
    val gpsErrorMessage: String? = null,
    val gpsPermanentlyDenied: Boolean = false,
    val locationLabel: String = "",
    val showReadBackConfirm: Boolean = false,
    val currentStep: GrievanceStep = GrievanceStep.CATEGORY,
    val showSubmissionSuccess: Boolean = false,
    val lastSavedDraft: GrievanceDraft? = null,
    val localGrievances: List<GrievanceDraft> = emptyList(),
    val trackingIdQuery: String = "",
    val trackedResult: TrackedGrievanceResult? = null,
    val reopenReasonInput: String = "",
    val feedbackCommentInput: String = "",
    val statusFeedbackBanner: String? = null,
    val duplicateWarnings: List<DuplicateCandidate> = emptyList(),
    val duplicateCheckState: DuplicateCheckUiState = DuplicateCheckUiState.Idle,
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
)

data class GrievanceActions(
    val onBack: () -> Unit,
    val onSwitchProfile: () -> Unit,
    val onEndAssistedOrGuest: () -> Unit,
    val onSelectTab: (GrievanceTab) -> Unit,
    val onSelectCategory: (String) -> Unit,
    val onSelectChannel: (String) -> Unit,
    val onDescriptionChange: (String) -> Unit,
    val onAttachMediaPath: (String) -> Unit,
    val onToggleLocation: (Boolean) -> Unit,
    val onLatitudeChange: (String) -> Unit,
    val onLongitudeChange: (String) -> Unit,
    val onRequestReadBack: () -> Unit,
    val onReplayReadBack: () -> Unit,
    val onDismissReadBack: () -> Unit,
    val onConfirmSaveOffline: () -> Unit,
    val onTrackingQueryChange: (String) -> Unit,
    val onLookupTrackingId: (String) -> Unit,
    val onReopenReasonChange: (String) -> Unit,
    val onSubmitReopen: (String) -> Unit,
    val onFeedbackCommentChange: (String) -> Unit,
    val onSubmitFeedback: (String) -> Unit,
    val onCheckDuplicates: () -> Unit = {},
    val onVerifyResolution: (String) -> Unit = {},
    val onRemoveMediaPath: (String) -> Unit = {},
    val onRetryDraftSync: (String) -> Unit = {},
    val onDismissError: () -> Unit = {},
    val onSetError: (String) -> Unit = {},
    val onPrepareCameraCapture: (String) -> Unit = {},
    val onCompleteCameraCapture: () -> Unit = {},
    val onCancelCameraCapture: () -> Unit = {},
    val onLinkWithPin: (String) -> Unit = {},
    val onDismissSavedBanner: () -> Unit = {},
    val onLocationLabelChange: (String) -> Unit = {},
    val onStartGpsCapture: () -> Unit = {},
    val onApplyGpsFix: (Double, Double, Float) -> Unit = { _, _, _ -> },
    val onGpsCaptureError: (String, Boolean) -> Unit = { _, _ -> },
    val onClearGpsFix: () -> Unit = {},
    val onSelectStep: (GrievanceStep) -> Unit = {},
    val onNextStep: () -> Unit = {},
    val onPreviousStep: () -> Unit = {},
    val onSyncAllPending: () -> Unit = {},
    val onTrackLatestDraft: (String) -> Unit = {},
    val onDoneAfterSubmit: () -> Unit = {},
)
