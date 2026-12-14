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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import com.gramsetu.core.ui.capture.WavAudioRecorder
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge
import java.io.File

@Composable
fun GrievanceRoute(
    onBack: () -> Unit,
    onSwitchProfile: () -> Unit,
    onSessionEnded: () -> Unit,
    viewModel: GrievanceViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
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
    OutlinedButton(
        onClick = actions.onCheckDuplicates,
        enabled = state.description.trim().length >= 3 && !state.isLoading,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("check_duplicates_btn"),
    ) {
        Text(text = stringResource(id = R.string.grievance_check_duplicates_btn))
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
                    Text(
                        text = "• ${cand.trackingId} (${cand.status}): ${cand.description}",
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
    var isRecordingAudio by remember { mutableStateOf(false) }
    val audioRecorder = remember { WavAudioRecorder() }
    val cameraDeniedMsg = stringResource(id = R.string.grievance_permission_camera_denied)
    val audioDeniedMsg = stringResource(id = R.string.grievance_permission_audio_denied)

    val cameraLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
            if (captured) {
                actions.onCompleteCameraCapture()
            } else {
                actions.onCancelCameraCapture()
            }
        }
    val cameraPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "grievance_photo")
                actions.onPrepareCameraCapture(target.file.absolutePath)
                cameraLauncher.launch(target.contentUri)
            } else {
                actions.onSetError(cameraDeniedMsg)
            }
        }
    val galleryLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                DeviceCaptureHelper.copyUriToCacheFile(context, uri, "grievance_gallery")
                    ?.let(actions.onAttachMediaPath)
            }
        }
    val audioPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                isRecordingAudio = audioRecorder.start(context)
            } else {
                actions.onSetError(audioDeniedMsg)
            }
        }

    MediaCaptureButtonsRow(
        isRecordingAudio = isRecordingAudio,
        onCameraClick = {
            if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.CAMERA)) {
                val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "grievance_photo")
                actions.onPrepareCameraCapture(target.file.absolutePath)
                cameraLauncher.launch(target.contentUri)
            } else {
                cameraPermLauncher.launch(Manifest.permission.CAMERA)
            }
        },
        onGalleryClick = { galleryLauncher.launch("image/*") },
        onAudioToggle = {
            if (isRecordingAudio) {
                isRecordingAudio = false
                audioRecorder.stopToCacheFile(context, "grievance_voice")?.let { file ->
                    actions.onAttachMediaPath(file.absolutePath)
                }
            } else if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.RECORD_AUDIO)) {
                isRecordingAudio = audioRecorder.start(context)
            } else {
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
    )
    AttachedMediaChips(paths = state.attachedMediaPaths, onRemove = actions.onRemoveMediaPath)
}

@Composable
private fun GrievanceGpsCaptureSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val gpsDeniedMsg = stringResource(id = R.string.grievance_permission_gps_denied)
    val locationPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            val granted = result.values.any { it }
            val coords = if (granted) DeviceCaptureHelper.readLastKnownCoordinates(context) else null
            if (coords != null) {
                actions.onLatitudeChange("%.6f".format(coords.first))
                actions.onLongitudeChange("%.6f".format(coords.second))
            } else {
                actions.onSetError(gpsDeniedMsg)
            }
        }
    GpsControlsSection(
        state = state,
        actions = actions,
        onRequestCurrentGps = {
            if (DeviceCaptureHelper.hasLocationPermission(context)) {
                val coords = DeviceCaptureHelper.readLastKnownCoordinates(context)
                if (coords != null) {
                    actions.onLatitudeChange("%.6f".format(coords.first))
                    actions.onLongitudeChange("%.6f".format(coords.second))
                } else {
                    actions.onSetError(gpsDeniedMsg)
                }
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
    isRecordingAudio: Boolean,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    onAudioToggle: () -> Unit,
) {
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
                stringResource(
                    id =
                        if (isRecordingAudio) {
                            R.string.grievance_stop_recording
                        } else {
                            R.string.grievance_attach_audio
                        },
                ),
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
    if (state.includeLocation) {
        OutlinedButton(
            onClick = onRequestCurrentGps,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("use_gps_btn"),
        ) {
            Text(text = stringResource(id = R.string.grievance_use_gps_btn))
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = state.latitudeInput,
                onValueChange = actions.onLatitudeChange,
                label = { Text(text = stringResource(id = R.string.grievance_lat_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag("lat_input"),
            )
            OutlinedTextField(
                value = state.longitudeInput,
                onValueChange = actions.onLongitudeChange,
                label = { Text(text = stringResource(id = R.string.grievance_lon_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f).testTag("lon_input"),
            )
        }
    }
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
                    Text(text = stringResource(id = R.string.grievance_remove_media))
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
                text = draft.serverTrackingId ?: draft.category.uppercase(),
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
    val isAuthenticated = state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted
    val canVerifyOrReopen = tracked.status == "RESOLVED" && tracked.id != null && isAuthenticated
    Card(modifier = Modifier.fillMaxWidth().testTag("tracked_timeline_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(id = R.string.grievance_timeline_title, tracked.trackingId, tracked.status),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(8.dp))
            tracked.events.forEach { evt ->
                Text(text = "• ${evt.toStatus} (${evt.createdAtIso})", style = MaterialTheme.typography.bodyLarge)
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
