package com.gramsetu.feature.grievance

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import com.gramsetu.core.ui.capture.GpsCaptureOutcome
import com.gramsetu.core.ui.capture.LifecycleVoiceRecorderController
import com.gramsetu.core.ui.capture.MicStopReason
import com.gramsetu.core.ui.capture.MicUiState
import com.gramsetu.core.ui.capture.collectMetrics
import com.gramsetu.core.ui.capture.rememberLifecycleVoiceRecorderController
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge
import com.gramsetu.core.ui.format.UiFormatters
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun GrievanceRoute(
    onBack: () -> Unit,
    onSwitchProfile: () -> Unit,
    onSessionEnded: () -> Unit,
    viewModel: GrievanceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    DisposableEffect(Unit) {
        onDispose {
            viewModel.dismissSavedBanner()
        }
    }
    GrievanceScreen(
        state = state,
        actions =
            GrievanceActions(
                onBack = onBack,
                onSwitchProfile = onSwitchProfile,
                onEndAssistedOrGuest = {
                    viewModel.endAssistedOrGuestSession()
                    onSessionEnded()
                },
                onSelectTab = viewModel::selectTab,
                onSelectCategory = viewModel::selectCategory,
                onSelectChannel = viewModel::selectChannel,
                onDescriptionChange = viewModel::updateDescription,
                onAttachMediaPath = viewModel::attachMediaPath,
                onToggleLocation = viewModel::setLocationEnabled,
                onLatitudeChange = viewModel::updateLatitude,
                onLongitudeChange = viewModel::updateLongitude,
                onRequestReadBack = viewModel::requestReadBack,
                onReplayReadBack = viewModel::speakReadBack,
                onDismissReadBack = viewModel::dismissReadBack,
                onConfirmSaveOffline = viewModel::confirmAndSaveOffline,
                onTrackingQueryChange = viewModel::updateTrackingQuery,
                onLookupTrackingId = viewModel::lookupTrackingId,
                onReopenReasonChange = viewModel::updateReopenReason,
                onSubmitReopen = viewModel::submitReopen,
                onFeedbackCommentChange = viewModel::updateFeedbackComment,
                onSubmitFeedback = viewModel::submitFeedback,
                onCheckDuplicates = viewModel::checkSimilarGrievances,
                onVerifyResolution = viewModel::verifyResolution,
                onRemoveMediaPath = viewModel::removeMediaPath,
                onRetryDraftSync = viewModel::retryDraftSync,
                onDismissError = viewModel::dismissError,
                onSetError = viewModel::setError,
                onPrepareCameraCapture = viewModel::prepareCameraCapture,
                onCompleteCameraCapture = viewModel::completeCameraCapture,
                onCancelCameraCapture = viewModel::cancelCameraCapture,
                onLinkWithPin = viewModel::linkWithPin,
                onDismissSavedBanner = viewModel::dismissSavedBanner,
                onLocationLabelChange = viewModel::updateLocationLabel,
                onStartGpsCapture = viewModel::startGpsCapture,
                onApplyGpsFix = viewModel::applyGpsFix,
                onGpsCaptureError = viewModel::onGpsCaptureError,
                onClearGpsFix = viewModel::clearGpsFix,
            ),
    )
}

@Composable
fun GrievanceScreen(
    state: GrievanceUiState,
    actions: GrievanceActions,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (state.sessionMode is SessionMode.SahayakAssisted) {
                SahayakSessionBanner(
                    beneficiaryName = state.sessionMode.beneficiaryName,
                    operatorName = state.sessionMode.operatorProfile.displayName,
                    onEndSession = actions.onEndAssistedOrGuest,
                )
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = actions.onBack,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(id = R.string.grievance_back),
                    )
                }
                Text(
                    text = stringResource(id = R.string.grievance_screen_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            if (state.isLoading || state.isSaving) {
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (state.errorMessage != null) {
                Spacer(modifier = Modifier.height(8.dp))
                ProblemErrorBanner(
                    message = state.errorMessage,
                    onDismiss = actions.onDismissError,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            TabRow(selectedTabIndex = state.selectedTab.ordinal) {
                Tab(
                    selected = state.selectedTab == GrievanceTab.FILE_COMPLAINT,
                    onClick = { actions.onSelectTab(GrievanceTab.FILE_COMPLAINT) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tab_file_grievance"),
                    text = { Text(text = stringResource(id = R.string.grievance_tab_file)) },
                )
                Tab(
                    selected = state.selectedTab == GrievanceTab.TRACK_COMPLAINTS,
                    onClick = { actions.onSelectTab(GrievanceTab.TRACK_COMPLAINTS) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("tab_track_grievance"),
                    text = { Text(text = stringResource(id = R.string.grievance_tab_track)) },
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            when (state.selectedTab) {
                GrievanceTab.FILE_COMPLAINT -> FileComplaintSection(state = state, actions = actions)
                GrievanceTab.TRACK_COMPLAINTS -> TrackComplaintsSection(state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun FileComplaintSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    if (!state.isSessionLoaded) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.fillMaxWidth().padding(32.dp).testTag("grievance_session_loading"),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.CircularProgressIndicator()
        }
        return
    }
    val canSubmit = state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted
    if (!canSubmit) {
        val blockedMsgRes =
            if (state.sessionMode is SessionMode.Guest) {
                R.string.grievance_guest_blocked
            } else {
                R.string.grievance_logged_out_blocked
            }
        Card(modifier = Modifier.fillMaxWidth().testTag("guest_grievance_block")) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(text = stringResource(id = blockedMsgRes), style = MaterialTheme.typography.bodyLarge)
                Spacer(modifier = Modifier.height(12.dp))
                LargeActionButton(
                    text = stringResource(id = R.string.grievance_switch_profile),
                    onClick = actions.onSwitchProfile,
                )
            }
        }
        return
    }
    if (state.showReadBackConfirm) {
        ReadBackConfirmationCard(state = state, actions = actions)
    } else {
        GrievanceDraftFormCard(state = state, actions = actions)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GrievanceDraftFormCard(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val categories =
        listOf(
            "auto" to R.string.grievance_cat_auto,
            "water" to R.string.grievance_cat_water,
            "sanitation" to R.string.grievance_cat_sanitation,
            "roads" to R.string.grievance_cat_roads,
            "electricity" to R.string.grievance_cat_electricity,
            "health" to R.string.grievance_cat_health,
            "other" to R.string.grievance_cat_other,
        )
    Text(text = stringResource(id = R.string.grievance_category_label), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { (key, labelRes) ->
            FilterChip(
                selected = state.category == key,
                onClick = { actions.onSelectCategory(key) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("grievance_cat_$key"),
                label = { Text(text = stringResource(id = labelRes)) },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.channel == "app",
            onClick = { actions.onSelectChannel("app") },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            label = { Text(text = stringResource(id = R.string.grievance_channel_text)) },
        )
        FilterChip(
            selected = state.channel == "voice",
            onClick = { actions.onSelectChannel("voice") },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("channel_voice_chip"),
            label = { Text(text = stringResource(id = R.string.grievance_channel_voice)) },
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = state.description,
        onValueChange = actions.onDescriptionChange,
        label = { Text(text = stringResource(id = R.string.grievance_description_label)) },
        minLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("grievance_desc_input"),
    )
    Spacer(modifier = Modifier.height(8.dp))
    GrievanceMediaAndGpsControls(state = state, actions = actions)
    Spacer(modifier = Modifier.height(10.dp))
    DuplicateWarningSection(state = state, actions = actions)
    Spacer(modifier = Modifier.height(16.dp))
    LargeActionButton(
        text = stringResource(id = R.string.grievance_review_readback_btn),
        enabled = state.description.trim().length >= 3,
        onClick = actions.onRequestReadBack,
        modifier = Modifier.testTag("review_readback_btn"),
    )
}

@Composable
private fun DuplicateWarningSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = actions.onCheckDuplicates,
        enabled = state.description.trim().length >= 3 && state.duplicateCheckState !is DuplicateCheckUiState.Checking,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("check_duplicates_btn"),
    ) {
        Text(
            text =
                stringResource(
                    id =
                        if (state.duplicateCheckState is DuplicateCheckUiState.Checking) {
                            R.string.grievance_checking_duplicates
                        } else {
                            R.string.grievance_check_duplicates_btn
                        },
                ),
        )
    }
    when (state.duplicateCheckState) {
        DuplicateCheckUiState.Checking -> {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().testTag("duplicate_check_loading"))
        }
        DuplicateCheckUiState.NoMatch -> {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(id = R.string.grievance_duplicate_none),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("duplicate_check_no_match"),
            )
        }
        is DuplicateCheckUiState.OfflineOrSkipped -> {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(id = R.string.grievance_duplicate_offline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("duplicate_check_offline"),
            )
        }
        is DuplicateCheckUiState.Found, DuplicateCheckUiState.Idle -> Unit
    }
    if (state.duplicateWarnings.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        Card(modifier = Modifier.fillMaxWidth().testTag("duplicate_warning_card")) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text(
                    text =
                        stringResource(
                            id = R.string.grievance_duplicate_warning_title,
                            state.duplicateWarnings.size,
                        ),
                    style = MaterialTheme.typography.titleLarge,
                )
                state.duplicateWarnings.take(3).forEach { cand ->
                    val statusLabel = UiFormatters.localizedStatus(context, cand.status)
                    Text(
                        text = "• ${cand.trackingId} ($statusLabel): ${cand.description}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun GrievanceMediaAndGpsControls(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    GrievanceMediaCaptureSection(state = state, actions = actions)
    GrievanceGpsCaptureSection(state = state, actions = actions)
}

@Composable
private fun GrievanceMediaCaptureSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val emptyAudioMsg = stringResource(id = R.string.grievance_recording_empty)
    val voiceController =
        rememberGrievanceVoiceController(
            lifecycleOwner = lifecycleOwner,
            emptyAudioMsg = emptyAudioMsg,
            onAttachAudio = actions.onAttachMediaPath,
        )
    val startVoiceRecord =
        rememberStartVoiceHandler(
            voiceController = voiceController,
            emptyAudioMsg = emptyAudioMsg,
            onAttachAudio = actions.onAttachMediaPath,
        )
    val cameraLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
            if (captured) actions.onCompleteCameraCapture() else actions.onCancelCameraCapture()
        }
    val galleryLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                DeviceCaptureHelper.copyUriToCacheFile(context, uri, "grievance_gallery")
                    ?.let(actions.onAttachMediaPath)
            }
        }
    val cameraPermLauncher =
        rememberCameraPermissionLauncher(actions = actions) { uri -> cameraLauncher.launch(uri) }
    val audioPermLauncher =
        rememberAudioPermissionLauncher(
            voiceController = voiceController,
            onGranted = startVoiceRecord,
            onDenied = actions.onSetError,
        )

    MediaCaptureButtonsRow(
        voiceController = voiceController,
        onCameraClick = {
            voiceController.cancelActiveRecording()
            if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.CAMERA)) {
                val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "grievance_photo")
                actions.onPrepareCameraCapture(target.file.absolutePath)
                cameraLauncher.launch(target.contentUri)
            } else {
                cameraPermLauncher.launch(Manifest.permission.CAMERA)
            }
        },
        onGalleryClick = {
            voiceController.cancelActiveRecording()
            galleryLauncher.launch("image/*")
        },
        onAudioToggle = {
            handleAudioToggle(
                context = context,
                voiceController = voiceController,
                startVoiceRecord = startVoiceRecord,
                requestPerm = { audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                onAttachMediaPath = actions.onAttachMediaPath,
            )
        },
    )
    GrievanceMicErrorBanner(voiceController = voiceController)
    AttachedMediaChips(paths = state.attachedMediaPaths, onRemove = actions.onRemoveMediaPath)
}

@Composable
private fun rememberCameraPermissionLauncher(
    actions: GrievanceActions,
    onLaunchCamera: (android.net.Uri) -> Unit,
): androidx.activity.result.ActivityResultLauncher<String> {
    val context = LocalContext.current
    return rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "grievance_photo")
            actions.onPrepareCameraCapture(target.file.absolutePath)
            onLaunchCamera(target.contentUri)
        } else {
            actions.onSetError(context.getString(R.string.grievance_permission_camera_denied))
        }
    }
}

@Composable
private fun rememberAudioPermissionLauncher(
    voiceController: LifecycleVoiceRecorderController,
    onGranted: () -> Unit,
    onDenied: (String) -> Unit,
): androidx.activity.result.ActivityResultLauncher<String> {
    val context = LocalContext.current
    return rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            onGranted()
        } else {
            val msg = context.getString(R.string.grievance_permission_audio_denied)
            val blocked = DeviceCaptureHelper.isPermissionPermanentlyDenied(context, Manifest.permission.RECORD_AUDIO)
            voiceController.markError(msg, permanentlyDenied = blocked)
            onDenied(msg)
        }
    }
}

private fun handleAudioToggle(
    context: android.content.Context,
    voiceController: LifecycleVoiceRecorderController,
    startVoiceRecord: () -> Unit,
    requestPerm: () -> Unit,
    onAttachMediaPath: (String) -> Unit,
) {
    if (voiceController.micState == MicUiState.LISTENING) {
        val file = voiceController.recorder.stopToCacheFile(context, "grievance_voice")
        if (file != null) {
            voiceController.markIdle()
            onAttachMediaPath(file.absolutePath)
        } else {
            voiceController.markError(context.getString(R.string.grievance_recording_empty))
        }
    } else if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
        startVoiceRecord()
    } else {
        requestPerm()
    }
}

@Composable
private fun rememberGrievanceVoiceController(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    emptyAudioMsg: String,
    onAttachAudio: (String) -> Unit,
): LifecycleVoiceRecorderController {
    val context = LocalContext.current
    lateinit var controller: LifecycleVoiceRecorderController
    controller =
        rememberLifecycleVoiceRecorderController(lifecycleOwner) { reason, _ ->
            if (reason == MicStopReason.SILENCE || reason == MicStopReason.TIMEOUT) {
                controller.recorder.stopToCacheFile(context, "grievance_voice")?.let { file ->
                    controller.markIdle()
                    onAttachAudio(file.absolutePath)
                } ?: controller.markError(emptyAudioMsg)
            }
        }
    return controller
}

@Composable
private fun rememberStartVoiceHandler(
    voiceController: LifecycleVoiceRecorderController,
    emptyAudioMsg: String,
    onAttachAudio: (String) -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val micUnavailableMsg = stringResource(id = R.string.grievance_mic_unavailable)
    return {
        val started =
            voiceController.recorder.start(context) { reason ->
                if (reason == MicStopReason.SILENCE || reason == MicStopReason.TIMEOUT) {
                    voiceController.recorder.stopToCacheFile(context, "grievance_voice")?.let { file ->
                        voiceController.markIdle()
                        onAttachAudio(file.absolutePath)
                    } ?: voiceController.markError(emptyAudioMsg)
                }
            }
        if (started) voiceController.markListening() else voiceController.markError(micUnavailableMsg)
    }
}

@Composable
private fun GrievanceMicErrorBanner(voiceController: LifecycleVoiceRecorderController) {
    val context = LocalContext.current
    voiceController.errorMessage?.let { micErr ->
        ProblemErrorBanner(
            message = micErr,
            onDismiss = { voiceController.markIdle() },
            modifier = Modifier.testTag("grievance_mic_error"),
        )
        if (voiceController.isPermissionPermanentlyDenied) {
            TextButton(
                onClick = { DeviceCaptureHelper.openAppSettings(context) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.grievance_open_settings))
            }
        }
    }
}

@Composable
private fun GrievanceGpsCaptureSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gpsDeniedMsg = stringResource(id = R.string.grievance_permission_gps_denied)
    val gpsDisabledMsg = stringResource(id = R.string.grievance_permission_gps_disabled)
    val gpsNoFixMsg = stringResource(id = R.string.grievance_gps_no_fix)
    val runActiveGps: () -> Unit = {
        actions.onStartGpsCapture()
        scope.launch {
            when (val outcome = DeviceCaptureHelper.captureCurrentLocation(context)) {
                is GpsCaptureOutcome.Success ->
                    actions.onApplyGpsFix(outcome.latitude, outcome.longitude, outcome.accuracyMeters)
                GpsCaptureOutcome.PermissionMissing -> actions.onGpsCaptureError(gpsDeniedMsg, false)
                GpsCaptureOutcome.LocationDisabled -> actions.onGpsCaptureError(gpsDisabledMsg, false)
                GpsCaptureOutcome.NoFix -> actions.onGpsCaptureError(gpsNoFixMsg, false)
            }
        }
    }
    val locationPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            if (result.values.any { it }) {
                runActiveGps()
            } else {
                val permBlocked =
                    DeviceCaptureHelper.isPermissionPermanentlyDenied(
                        context,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                    )
                actions.onGpsCaptureError(gpsDeniedMsg, permBlocked)
            }
        }
    GpsControlsSection(
        state = state,
        actions = actions,
        onOpenAppSettings = { DeviceCaptureHelper.openAppSettings(context) },
        onRequestCurrentGps = {
            if (DeviceCaptureHelper.hasLocationPermission(context)) {
                runActiveGps()
            } else {
                locationPermLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            }
        },
    )
}

@Composable
private fun MediaCaptureButtonsRow(
    voiceController: LifecycleVoiceRecorderController,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onAudioToggle: () -> Unit,
) {
    val (elapsedSeconds, amplitudeLevel) = voiceController.recorder.collectMetrics()
    val micState = voiceController.micState
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = onCameraClick,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("attach_photo_btn"),
        ) {
            Text(text = stringResource(id = R.string.grievance_attach_photo))
        }
        OutlinedButton(
            onClick = onGalleryClick,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("pick_gallery_btn"),
        ) {
            Text(text = stringResource(id = R.string.grievance_pick_gallery))
        }
    }
    Spacer(modifier = Modifier.height(6.dp))
    OutlinedButton(
        onClick = onAudioToggle,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("attach_audio_btn"),
    ) {
        Text(
            text =
                if (micState == MicUiState.LISTENING) {
                    stringResource(id = R.string.grievance_recording_timer, elapsedSeconds)
                } else {
                    stringResource(id = R.string.grievance_attach_audio)
                },
        )
    }
    if (micState == MicUiState.LISTENING) {
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { amplitudeLevel.coerceIn(0.08f, 1f) },
            modifier = Modifier.fillMaxWidth().testTag("grievance_mic_level"),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttachedMediaChips(
    paths: List<String>,
    onRemove: (String) -> Unit,
) {
    if (paths.isEmpty()) return
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = stringResource(id = R.string.grievance_media_attached_count, paths.size),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("media_count_label"),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        paths.forEach { path ->
            InputChip(
                selected = false,
                onClick = { onRemove(path) },
                label = { Text(text = File(path).name) },
                trailingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(id = R.string.grievance_remove_media),
                    )
                },
            )
        }
    }
}

@Composable
private fun GpsControlsSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
    onOpenAppSettings: () -> Unit,
    onRequestCurrentGps: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = state.includeLocation,
            onCheckedChange = actions.onToggleLocation,
            modifier = Modifier.testTag("include_gps_checkbox"),
        )
        Text(text = stringResource(id = R.string.grievance_include_gps), style = MaterialTheme.typography.bodyLarge)
    }
    if (!state.includeLocation) return
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val btnLabelRes =
            if (state.isCapturingGps) R.string.grievance_capturing_gps else R.string.grievance_use_gps_btn
        OutlinedButton(
            onClick = onRequestCurrentGps,
            enabled = !state.isCapturingGps,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("use_gps_btn"),
        ) {
            Text(text = stringResource(id = btnLabelRes))
        }
        if (state.isCapturingGps) {
            CircularProgressIndicator(modifier = Modifier.testTag("gps_capture_progress"))
        }
    }
    GpsLockedAndErrorStatus(state = state, actions = actions, onOpenAppSettings = onOpenAppSettings)
    Spacer(modifier = Modifier.height(8.dp))
    WardAndLandmarkFallback(state = state, onLocationLabelChange = actions.onLocationLabelChange)
}

@Composable
private fun GpsLockedAndErrorStatus(
    state: GrievanceUiState,
    actions: GrievanceActions,
    onOpenAppSettings: () -> Unit,
) {
    if (state.latitudeInput.isNotBlank() && state.longitudeInput.isNotBlank()) {
        val accuracyM = (state.gpsAccuracyMeters ?: 20f).roundToInt()
        val gpsText =
            stringResource(
                id = R.string.grievance_gps_locked,
                state.latitudeInput,
                state.longitudeInput,
                accuracyM,
            )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = gpsText,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).testTag("gps_locked_label"),
            )
            TextButton(onClick = actions.onClearGpsFix, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                Text(text = stringResource(id = R.string.grievance_clear_gps))
            }
        }
    }
    state.gpsErrorMessage?.let { gpsErr ->
        Spacer(modifier = Modifier.height(6.dp))
        ProblemErrorBanner(message = gpsErr, modifier = Modifier.testTag("gps_inline_error"))
        if (state.gpsPermanentlyDenied) {
            TextButton(
                onClick = onOpenAppSettings,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("gps_open_settings_btn"),
            ) {
                Text(text = stringResource(id = R.string.grievance_open_settings))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WardAndLandmarkFallback(
    state: GrievanceUiState,
    onLocationLabelChange: (String) -> Unit,
) {
    Text(
        text = stringResource(id = R.string.grievance_location_fallback_label),
        style = MaterialTheme.typography.labelLarge,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (wardNum in 1..6) {
            val wardLabel = stringResource(id = R.string.grievance_ward_chip, wardNum)
            FilterChip(
                selected = state.locationLabel == wardLabel,
                onClick = { onLocationLabelChange(wardLabel) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("ward_chip_$wardNum"),
                label = { Text(text = wardLabel) },
            )
        }
    }
    OutlinedTextField(
        value = state.locationLabel,
        onValueChange = onLocationLabelChange,
        label = { Text(text = stringResource(id = R.string.grievance_landmark_hint)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("landmark_input"),
    )
}

@Composable
private fun ReadBackConfirmationCard(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("readback_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(id = R.string.grievance_readback_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text =
                    stringResource(
                        id = R.string.grievance_readback_template,
                        state.category,
                        state.description.trim(),
                    ),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (state.attachedMediaPaths.isNotEmpty()) {
                Text(
                    text = stringResource(id = R.string.grievance_media_attached_count, state.attachedMediaPaths.size),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            OutlinedButton(
                onClick = actions.onReplayReadBack,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("replay_readback_btn"),
            ) {
                Text(text = stringResource(id = R.string.grievance_replay_readback_btn))
            }
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = actions.onConfirmSaveOffline,
                enabled = !state.isSaving,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).testTag("confirm_save_btn"),
            ) {
                Text(text = stringResource(id = R.string.grievance_confirm_save_btn))
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = actions.onDismissReadBack,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.grievance_edit_back_btn))
            }
        }
    }
}

@Composable
private fun TrackComplaintsSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    if (state.lastSavedDraft != null) {
        Card(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp).testTag("offline_saved_banner")) {
            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                Text(
                    text = stringResource(id = R.string.grievance_saved_banner),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Spacer(modifier = Modifier.height(6.dp))
                SyncStatusBadge(status = state.lastSavedDraft.syncStatus)
                androidx.compose.material3.TextButton(
                    onClick = actions.onDismissSavedBanner,
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text(text = stringResource(id = R.string.grievance_dismiss_banner))
                }
            }
        }
    }
    if (state.needsServerSignIn && state.localGrievances.isNotEmpty()) {
        SyncSignInPromptAndDialog(onLinkWithPin = actions.onLinkWithPin)
    }
    OutlinedTextField(
        value = state.trackingIdQuery,
        onValueChange = actions.onTrackingQueryChange,
        label = { Text(text = stringResource(id = R.string.grievance_track_id_hint)) },
        modifier = Modifier.fillMaxWidth().testTag("tracking_query_input"),
    )
    Spacer(modifier = Modifier.height(8.dp))
    Button(
        onClick = { actions.onLookupTrackingId(state.trackingIdQuery) },
        enabled = !state.isLoading,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("lookup_track_btn"),
    ) {
        Text(text = stringResource(id = R.string.grievance_track_lookup_btn))
    }
    state.trackedResult?.let { tracked ->
        Spacer(modifier = Modifier.height(12.dp))
        TrackedTimelineCard(tracked = tracked, state = state, actions = actions)
    }
    Spacer(modifier = Modifier.height(16.dp))
    Text(
        text = stringResource(id = R.string.grievance_my_complaints_title),
        style = MaterialTheme.typography.titleLarge,
    )
    Spacer(modifier = Modifier.height(8.dp))
    if (state.localGrievances.isEmpty()) {
        Text(
            text = stringResource(id = R.string.grievance_no_local_complaints),
            style = MaterialTheme.typography.bodyLarge,
        )
    } else {
        state.localGrievances.forEach { draft ->
            LocalGrievanceDraftCard(draft = draft, actions = actions)
        }
    }
}

@Composable
private fun SyncSignInPromptAndDialog(onLinkWithPin: (String) -> Unit) {
    var showSyncPinDialog by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { showSyncPinDialog = true },
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("track_signin_sync_btn"),
    ) {
        Text(text = stringResource(id = R.string.grievance_signin_to_sync_btn))
    }
    Spacer(modifier = Modifier.height(8.dp))
    if (showSyncPinDialog) {
        var pin by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showSyncPinDialog = false },
            title = { Text(text = stringResource(id = R.string.grievance_signin_to_sync_btn)) },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it.filter(Char::isDigit).take(6) },
                    label = { Text(text = stringResource(id = R.string.grievance_pin_hint)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    enabled = pin.length in 4..6,
                    onClick = {
                        showSyncPinDialog = false
                        onLinkWithPin(pin)
                    },
                ) {
                    Text(text = stringResource(id = R.string.grievance_sync_now_btn))
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showSyncPinDialog = false }) {
                    Text(text = stringResource(id = R.string.grievance_dismiss_banner))
                }
            },
        )
    }
}

@Composable
private fun LocalGrievanceDraftCard(
    draft: com.gramsetu.core.domain.sync.GrievanceDraft,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp)
                .testTag("local_grievance_${draft.clientUuid}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = draft.serverTrackingId ?: UiFormatters.localizedCategory(context, draft.category),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(text = draft.description, style = MaterialTheme.typography.bodyLarge)
            SyncStatusBadge(status = draft.syncStatus)
            if (!draft.lastError.isNullOrBlank()) {
                Text(
                    text = draft.lastError.orEmpty(),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                draft.serverTrackingId?.let { tid ->
                    OutlinedButton(
                        onClick = { actions.onLookupTrackingId(tid) },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(text = stringResource(id = R.string.grievance_track_lookup_btn))
                    }
                }
                if (draft.syncStatus in setOf(SyncStatus.FAILED_RETRY, SyncStatus.FAILED_PERMANENT)) {
                    OutlinedButton(
                        onClick = { actions.onRetryDraftSync(draft.clientUuid) },
                        modifier =
                            Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("retry_sync_${draft.clientUuid}"),
                    ) {
                        Text(text = stringResource(id = R.string.grievance_sync_now_btn))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackedTimelineCard(
    tracked: TrackedGrievanceResult,
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val isAuthenticated = state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted
    val canVerifyOrReopen = tracked.status == "RESOLVED" && tracked.id != null && isAuthenticated
    val localizedStatus = UiFormatters.localizedStatus(context, tracked.status)
    Card(modifier = Modifier.fillMaxWidth().testTag("tracked_timeline_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(id = R.string.grievance_timeline_title, tracked.trackingId, localizedStatus),
                style = MaterialTheme.typography.titleLarge,
            )
            if (tracked.isCachedFallback) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text =
                        stringResource(
                            id = R.string.grievance_track_offline_as_of,
                            UiFormatters.formatFriendlyDateTime(tracked.updatedAtIso, state.language),
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.testTag("track_offline_as_of"),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            tracked.events.forEach { evt ->
                val stepStatus = UiFormatters.localizedStatus(context, evt.toStatus)
                val stepDate = UiFormatters.formatFriendlyDateTime(evt.createdAtIso, state.language)
                Text(text = "• $stepStatus ($stepDate)", style = MaterialTheme.typography.bodyLarge)
            }
            if (state.statusFeedbackBanner != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = state.statusFeedbackBanner,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.testTag("status_feedback_banner"),
                )
            }
            if (tracked.id != null && isAuthenticated) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = state.feedbackCommentInput,
                    onValueChange = actions.onFeedbackCommentChange,
                    label = { Text(text = stringResource(id = R.string.grievance_feedback_hint)) },
                    modifier = Modifier.fillMaxWidth().testTag("feedback_comment_input"),
                )
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { actions.onSubmitFeedback(tracked.id!!) },
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("submit_feedback_btn"),
                ) {
                    Text(text = stringResource(id = R.string.grievance_feedback_btn))
                }
            }
            if (canVerifyOrReopen) {
                ResolvedTicketActions(grievanceId = tracked.id!!, state = state, actions = actions)
            }
        }
    }
}

@Composable
private fun ResolvedTicketActions(
    grievanceId: String,
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    Spacer(modifier = Modifier.height(12.dp))
    Button(
        onClick = { actions.onVerifyResolution(grievanceId) },
        enabled = !state.isLoading,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("verify_resolution_btn"),
    ) {
        Text(text = stringResource(id = R.string.grievance_verify_resolution_btn))
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = state.reopenReasonInput,
        onValueChange = actions.onReopenReasonChange,
        label = { Text(text = stringResource(id = R.string.grievance_reopen_hint)) },
        modifier = Modifier.fillMaxWidth().testTag("reopen_reason_input"),
    )
    Spacer(modifier = Modifier.height(6.dp))
    OutlinedButton(
        onClick = { actions.onSubmitReopen(grievanceId) },
        enabled = state.reopenReasonInput.trim().length >= 3 && !state.isLoading,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("reopen_ticket_btn"),
    ) {
        Text(text = stringResource(id = R.string.grievance_reopen_btn))
    }
}
