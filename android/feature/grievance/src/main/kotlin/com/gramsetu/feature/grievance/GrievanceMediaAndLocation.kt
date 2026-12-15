package com.gramsetu.feature.grievance

import android.Manifest
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gramsetu.core.ui.audio.AndroidNoticeAudioPlayer
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import com.gramsetu.core.ui.capture.GpsCaptureOutcome
import com.gramsetu.core.ui.capture.LifecycleVoiceRecorderController
import com.gramsetu.core.ui.capture.MicStopReason
import com.gramsetu.core.ui.capture.MicUiState
import com.gramsetu.core.ui.capture.collectMetrics
import com.gramsetu.core.ui.capture.rememberLifecycleVoiceRecorderController
import com.gramsetu.core.ui.components.InlineControlError
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.format.UiFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import com.gramsetu.core.ui.R as CoreUiR

@Composable
internal fun GrievanceDescribeStep(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = state.channel == "app",
            onClick = { actions.onSelectChannel("app") },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
            label = { Text(text = stringResource(id = R.string.grievance_channel_text)) },
        )
        FilterChip(
            selected = state.channel == "voice",
            onClick = { actions.onSelectChannel("voice") },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("channel_voice_chip"),
            label = { Text(text = stringResource(id = R.string.grievance_channel_voice)) },
        )
    }
    Spacer(modifier = Modifier.height(10.dp))
    DescribeVoiceAndTextInputs(state = state, actions = actions)
}

@Composable
private fun DescribeVoiceAndTextInputs(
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
    val audioPermLauncher =
        rememberAudioPermissionLauncher(
            voiceController = voiceController,
            onGranted = startVoiceRecord,
            onDenied = actions.onSetError,
        )
    val toggleVoice = {
        handleAudioToggle(
            context = context,
            voiceController = voiceController,
            startVoiceRecord = startVoiceRecord,
            requestPerm = { audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO) },
            onAttachMediaPath = actions.onAttachMediaPath,
        )
    }

    if (state.channel == "voice") {
        VoicePrimaryRecorderCard(voiceController = voiceController, onAudioToggle = toggleVoice)
        Spacer(modifier = Modifier.height(10.dp))
    }
    OutlinedTextField(
        value = state.description,
        onValueChange = actions.onDescriptionChange,
        label = { Text(text = stringResource(id = R.string.grievance_description_label)) },
        minLines = 3,
        modifier = Modifier.fillMaxWidth().testTag("grievance_desc_input"),
    )
    if (state.channel != "voice") {
        Spacer(modifier = Modifier.height(8.dp))
        VoiceToggleButton(
            voiceController = voiceController,
            labelRes = R.string.grievance_voice_optional_cta,
            onAudioToggle = toggleVoice,
        )
    }
    GrievanceMicErrorBanner(voiceController = voiceController)
    val audioPaths = state.attachedMediaPaths.filter { DeviceCaptureHelper.isAudioPath(it) }
    if (audioPaths.isNotEmpty()) {
        Spacer(modifier = Modifier.height(8.dp))
        AudioAttachmentsPlayerList(paths = audioPaths, onRemove = actions.onRemoveMediaPath)
    }
}

@Composable
private fun VoicePrimaryRecorderCard(
    voiceController: LifecycleVoiceRecorderController,
    onAudioToggle: () -> Unit,
) {
    val (elapsedSeconds, amplitudeLevel) = voiceController.recorder.collectMetrics()
    val isListening = voiceController.micState == MicUiState.LISTENING
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onAudioToggle,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).testTag("attach_audio_btn"),
            ) {
                Icon(
                    painter =
                        painterResource(
                            id = if (isListening) CoreUiR.drawable.ic_stop else CoreUiR.drawable.ic_mic,
                        ),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text =
                        if (isListening) {
                            stringResource(id = R.string.grievance_recording_timer, elapsedSeconds)
                        } else {
                            stringResource(id = R.string.grievance_voice_primary_cta)
                        },
                )
            }
            if (isListening) {
                LinearProgressIndicator(
                    progress = { amplitudeLevel.coerceIn(0.08f, 1f) },
                    modifier = Modifier.fillMaxWidth().testTag("grievance_mic_level"),
                )
            }
        }
    }
}

@Composable
private fun VoiceToggleButton(
    voiceController: LifecycleVoiceRecorderController,
    labelRes: Int,
    onAudioToggle: () -> Unit,
) {
    val (elapsedSeconds, amplitudeLevel) = voiceController.recorder.collectMetrics()
    val isListening = voiceController.micState == MicUiState.LISTENING
    OutlinedButton(
        onClick = onAudioToggle,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("attach_audio_btn"),
    ) {
        Icon(
            painter = painterResource(id = if (isListening) CoreUiR.drawable.ic_stop else CoreUiR.drawable.ic_mic),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text =
                if (isListening) {
                    stringResource(id = R.string.grievance_recording_timer, elapsedSeconds)
                } else {
                    stringResource(id = labelRes)
                },
        )
    }
    if (isListening) {
        Spacer(modifier = Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { amplitudeLevel.coerceIn(0.08f, 1f) },
            modifier = Modifier.fillMaxWidth().testTag("grievance_mic_level"),
        )
    }
}

@Composable
internal fun GrievancePhotoLocationStep(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    GrievancePhotoPickerSection(state = state, actions = actions)
    Spacer(modifier = Modifier.height(10.dp))
    GrievanceGpsCaptureSection(state = state, actions = actions)
    Spacer(modifier = Modifier.height(10.dp))
    DuplicateWarningSection(state = state, actions = actions)
}

@Composable
private fun GrievancePhotoPickerSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cameraLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
            if (captured) actions.onCompleteCameraCapture() else actions.onCancelCameraCapture()
        }
    val galleryLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                scope.launch {
                    val cleanPath =
                        withContext(Dispatchers.IO) {
                            DeviceCaptureHelper.copyUriToCacheFile(context, uri, "grievance_gallery")
                        }
                    cleanPath?.let(actions.onAttachMediaPath)
                }
            }
        }
    val cameraPermLauncher =
        rememberCameraPermissionLauncher(actions = actions) { uri -> cameraLauncher.launch(uri) }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.CAMERA)) {
                    val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "grievance_photo")
                    actions.onPrepareCameraCapture(target.file.absolutePath)
                    cameraLauncher.launch(target.contentUri)
                } else {
                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("attach_photo_btn"),
        ) {
            Icon(painter = painterResource(id = CoreUiR.drawable.ic_camera), contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(id = R.string.grievance_attach_photo))
        }
        OutlinedButton(
            onClick = { galleryLauncher.launch("image/*") },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("pick_gallery_btn"),
        ) {
            Icon(painter = painterResource(id = CoreUiR.drawable.ic_gallery), contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(id = R.string.grievance_pick_gallery))
        }
    }
    AttachedMediaGallery(
        paths = state.attachedMediaPaths,
        onRemove = actions.onRemoveMediaPath,
    )
}

@Composable
internal fun AttachedMediaGallery(
    paths: List<String>,
    onRemove: ((String) -> Unit)? = null,
) {
    if (paths.isEmpty()) return
    val imagePaths = paths.filter { !DeviceCaptureHelper.isAudioPath(it) }
    val audioPaths = paths.filter { DeviceCaptureHelper.isAudioPath(it) }
    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = stringResource(id = R.string.grievance_media_attached_count, paths.size),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("media_count_label"),
    )
    if (imagePaths.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        PhotoThumbnailsRow(imagePaths = imagePaths, onRemove = onRemove)
    }
    if (audioPaths.isNotEmpty()) {
        Spacer(modifier = Modifier.height(6.dp))
        AudioAttachmentsPlayerList(paths = audioPaths, onRemove = onRemove)
    }
}

@Composable
internal fun PhotoThumbnailsRow(
    imagePaths: List<String>,
    onRemove: ((String) -> Unit)? = null,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.testTag("photo_thumbnails_row"),
    ) {
        items(imagePaths, key = { it }) { path ->
            PhotoThumbnailTile(path = path, onRemove = onRemove)
        }
    }
}

@Composable
private fun PhotoThumbnailTile(
    path: String,
    onRemove: ((String) -> Unit)?,
) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) { DeviceCaptureHelper.decodeSampledBitmap(path, THUMB_SIZE_PX) }
    }
    Box(modifier = Modifier.size(96.dp)) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxSize().clip(MaterialTheme.shapes.small),
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = stringResource(id = CoreUiR.string.photo_attachment_desc),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        painter = painterResource(id = CoreUiR.drawable.ic_gallery),
                        contentDescription = stringResource(id = CoreUiR.string.photo_attachment_desc),
                        modifier = Modifier.size(32.dp),
                    )
                }
            }
        }
        if (onRemove != null) {
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                modifier = Modifier.align(Alignment.TopEnd).padding(2.dp),
            ) {
                IconButton(
                    onClick = { onRemove(path) },
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(id = R.string.grievance_remove_media),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AudioAttachmentsPlayerList(
    paths: List<String>,
    onRemove: ((String) -> Unit)? = null,
) {
    val player = remember { AndroidNoticeAudioPlayer() }
    var playingPath by remember { mutableStateOf<String?>(null) }
    DisposableEffect(Unit) {
        onDispose { player.stop() }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        paths.forEach { path ->
            AudioPlayerRowCard(
                path = path,
                isPlaying = playingPath == path,
                onTogglePlay = {
                    if (playingPath == path) {
                        player.stop()
                        playingPath = null
                    } else {
                        playingPath = path
                        player.playCachedFile(
                            filePath = path,
                            onCompleted = { if (playingPath == path) playingPath = null },
                            onErrorFallback = { if (playingPath == path) playingPath = null },
                        )
                    }
                },
                onRemove =
                    onRemove?.let { removeFn ->
                        {
                            if (playingPath == path) {
                                player.stop()
                                playingPath = null
                            }
                            removeFn(path)
                        }
                    },
            )
        }
    }
}

@Composable
private fun AudioPlayerRowCard(
    path: String,
    isPlaying: Boolean,
    onTogglePlay: () -> Unit,
    onRemove: (() -> Unit)?,
) {
    val durationMs by produceState<Long?>(initialValue = null, key1 = path) {
        value = DeviceCaptureHelper.readAudioDurationMs(path)
    }
    val durationText = durationMs?.let { UiFormatters.formatDurationMmSs(it) } ?: "0:00"
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag("audio_player_card")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onTogglePlay,
                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
            ) {
                if (isPlaying) {
                    Icon(
                        painter = painterResource(id = CoreUiR.drawable.ic_stop),
                        contentDescription = stringResource(id = CoreUiR.string.audio_stop_clip),
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = stringResource(id = CoreUiR.string.audio_play_clip),
                    )
                }
            }
            Text(
                text = "${stringResource(id = CoreUiR.string.voice_clip_label)} · $durationText",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(id = R.string.grievance_remove_media),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DuplicateWarningSection(
    state: GrievanceUiState,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val hasInput =
        state.description.trim().length >= 3 ||
            state.attachedMediaPaths.any { DeviceCaptureHelper.isAudioPath(it) }
    OutlinedButton(
        onClick = actions.onCheckDuplicates,
        enabled = hasInput && state.duplicateCheckState !is DuplicateCheckUiState.Checking,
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
    DuplicateStatusFeedback(state = state, context = context)
}

@Composable
private fun DuplicateStatusFeedback(
    state: GrievanceUiState,
    context: android.content.Context,
) {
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
                    style = MaterialTheme.typography.titleMedium,
                )
                state.duplicateWarnings.take(MAX_DUPLICATE_WARNINGS).forEach { cand ->
                    val statusLabel = UiFormatters.localizedStatus(context, cand.status)
                    Text(
                        text = "• ${cand.trackingId} ($statusLabel): ${cand.description}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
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
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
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
        InlineControlError(
            message = gpsErr,
            actionLabel =
                if (state.gpsPermanentlyDenied) {
                    stringResource(id = R.string.grievance_open_settings)
                } else {
                    null
                },
            onAction = if (state.gpsPermanentlyDenied) onOpenAppSettings else null,
            modifier =
                Modifier
                    .testTag("gps_inline_error")
                    .let { if (state.gpsPermanentlyDenied) it else it },
        )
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
        for (wardNum in 1..WARD_COUNT) {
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
            modifier = Modifier.padding(top = 6.dp).testTag("grievance_mic_error"),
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

private const val THUMB_SIZE_PX = 256
private const val WARD_COUNT = 6
private const val MAX_DUPLICATE_WARNINGS = 3
