package com.gramsetu.feature.field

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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.ui.capture.CaptureTarget
import com.gramsetu.core.ui.capture.DeviceCaptureHelper
import com.gramsetu.core.ui.capture.GpsCaptureOutcome
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.components.SyncStatusBadge
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FieldRoute(
    onBack: () -> Unit,
    showBackButton: Boolean = true,
    viewModel: FieldViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val callbacks =
        FieldFormCallbacks(
            onSelectTask = viewModel::selectTask,
            onToggleChecklistItem = viewModel::toggleChecklistItem,
            onNotesChanged = viewModel::onNotesChanged,
            onAttachEvidencePath = viewModel::attachEvidencePath,
            onToggleLocation = viewModel::toggleLocation,
            onLatitudeChanged = viewModel::onLatitudeChanged,
            onLongitudeChanged = viewModel::onLongitudeChanged,
            onToggleMarkCompleted = viewModel::toggleMarkCompleted,
            onSubmitOffline = viewModel::submitOfflineInspection,
            onRefreshTasks = viewModel::refreshTasks,
            onBack = onBack,
            onRemoveEvidencePath = viewModel::removeEvidencePath,
            onDismissError = viewModel::dismissError,
            onSetError = viewModel::setError,
        )
    FieldScreen(uiState = uiState, callbacks = callbacks, showBackButton = showBackButton)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FieldScreen(
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
    modifier: Modifier = Modifier,
    showBackButton: Boolean = true,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(id = R.string.field_title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (showBackButton) {
                        IconButton(
                            onClick = callbacks.onBack,
                            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(id = R.string.field_back),
                            )
                        }
                    }
                },
                actions = {
                    if (uiState.isFieldAuthorized) {
                        TextButton(
                            onClick = callbacks.onRefreshTasks,
                            enabled = !uiState.isSyncing,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("field_sync_btn"),
                        ) {
                            Text(text = stringResource(id = R.string.field_sync_refresh))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (uiState.isSyncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            FieldBanners(uiState = uiState, callbacks = callbacks)
            if (!uiState.isFieldAuthorized) {
                RestrictedAccessCard()
            } else {
                FieldTaskSelectorList(uiState = uiState, onSelect = callbacks.onSelectTask)
                val selected = uiState.tasks.firstOrNull { it.id == uiState.selectedTaskId }
                if (selected != null) {
                    FieldInspectionEditorCard(task = selected, uiState = uiState, callbacks = callbacks)
                    if (uiState.reportsForSelectedTask.isNotEmpty()) {
                        FieldReportsHistoryCard(reports = uiState.reportsForSelectedTask)
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldBanners(
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
) {
    uiState.errorBanner?.let { err ->
        ProblemErrorBanner(
            message = err,
            retryLabel = stringResource(id = R.string.field_retry_btn),
            onRetry = callbacks.onRefreshTasks,
            onDismiss = callbacks.onDismissError,
            modifier = Modifier.testTag("field_error_banner"),
        )
    }
    uiState.statusBanner?.let { status ->
        Card(modifier = Modifier.fillMaxWidth().testTag("field_status_banner")) {
            Text(text = status, modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun RestrictedAccessCard() {
    Card(modifier = Modifier.fillMaxWidth().testTag("field_restricted_card")) {
        Text(
            text = stringResource(id = R.string.field_restricted_notice),
            modifier = Modifier.padding(16.dp),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
private fun FieldTaskSelectorList(
    uiState: FieldUiState,
    onSelect: (InspectionTaskItem) -> Unit,
) {
    if (uiState.tasks.isEmpty()) {
        Card(modifier = Modifier.fillMaxWidth().testTag("field_empty_tasks")) {
            Text(
                text = stringResource(id = R.string.field_no_tasks),
                modifier = Modifier.padding(16.dp),
            )
        }
    } else {
        uiState.tasks.forEach { task ->
            val selected = task.id == uiState.selectedTaskId
            Card(modifier = Modifier.fillMaxWidth().testTag("field_task_${task.id}")) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = task.title, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text =
                                stringResource(
                                    id = R.string.field_task_summary,
                                    task.status.wireValue.uppercase(),
                                    task.checklistItems.size,
                                ),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    OutlinedButton(
                        onClick = { onSelect(task) },
                        enabled = !selected,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    ) {
                        Text(
                            text =
                                if (selected) {
                                    stringResource(id = R.string.field_selected_task)
                                } else {
                                    stringResource(id = R.string.field_select_task)
                                },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FieldInspectionEditorCard(
    task: InspectionTaskItem,
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("field_editor_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = stringResource(id = R.string.field_checklist_title),
                style = MaterialTheme.typography.titleMedium,
            )
            task.checklistItems.forEach { item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = item in uiState.checkedItems,
                        onCheckedChange = { callbacks.onToggleChecklistItem(item) },
                    )
                    Text(text = item, style = MaterialTheme.typography.bodyLarge)
                }
            }
            OutlinedTextField(
                value = uiState.notesInput,
                onValueChange = callbacks.onNotesChanged,
                label = { Text(stringResource(id = R.string.field_notes_label)) },
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("field_notes_input"),
            )
            EvidenceAndGpsControls(uiState = uiState, callbacks = callbacks)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(text = stringResource(id = R.string.field_mark_completed))
                Switch(checked = uiState.markCompleted, onCheckedChange = callbacks.onToggleMarkCompleted)
            }
            Button(
                onClick = callbacks.onSubmitOffline,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("field_submit_btn"),
            ) {
                Text(text = stringResource(id = R.string.field_submit_offline))
            }
        }
    }
}

@Composable
private fun EvidenceAndGpsControls(
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
) {
    FieldEvidenceCaptureSection(uiState = uiState, callbacks = callbacks)
    FieldGpsCaptureSection(uiState = uiState, callbacks = callbacks)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FieldEvidenceCaptureSection(
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
) {
    val context = LocalContext.current
    var pendingCapture by remember { mutableStateOf<CaptureTarget?>(null) }
    val cameraDeniedMsg = stringResource(id = R.string.field_permission_camera_denied)

    val cameraLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { captured ->
            if (captured) {
                pendingCapture?.file?.takeIf { it.exists() && it.length() > 0L }?.let { file ->
                    callbacks.onAttachEvidencePath(file.absolutePath)
                }
            }
        }
    val cameraPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "field_photo")
                pendingCapture = target
                cameraLauncher.launch(target.contentUri)
            } else {
                callbacks.onSetError(cameraDeniedMsg)
            }
        }
    val galleryLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                DeviceCaptureHelper.copyUriToCacheFile(context, uri, "field_gallery")
                    ?.let(callbacks.onAttachEvidencePath)
            }
        }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = {
                if (DeviceCaptureHelper.hasPermission(context, Manifest.permission.CAMERA)) {
                    val target = DeviceCaptureHelper.createCameraCaptureTarget(context, "field_photo")
                    pendingCapture = target
                    cameraLauncher.launch(target.contentUri)
                } else {
                    cameraPermLauncher.launch(Manifest.permission.CAMERA)
                }
            },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("field_attach_photo_btn"),
        ) {
            Text(text = stringResource(id = R.string.field_attach_photo))
        }
        OutlinedButton(
            onClick = { galleryLauncher.launch("image/*") },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(id = R.string.field_pick_gallery))
        }
    }
    if (uiState.localEvidencePaths.isNotEmpty()) {
        Text(text = stringResource(id = R.string.field_attached_count, uiState.localEvidencePaths.size))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            uiState.localEvidencePaths.forEach { path ->
                InputChip(
                    selected = false,
                    onClick = { callbacks.onRemoveEvidencePath(path) },
                    label = { Text(text = File(path).name) },
                    trailingIcon = {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(id = R.string.field_remove_photo),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun FieldGpsCaptureSection(
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gpsDeniedMsg = stringResource(id = R.string.field_permission_gps_denied)
    val runFieldGps: () -> Unit = {
        scope.launch {
            when (val outcome = DeviceCaptureHelper.captureCurrentLocation(context)) {
                is GpsCaptureOutcome.Success -> {
                    callbacks.onLatitudeChanged("%.6f".format(outcome.latitude))
                    callbacks.onLongitudeChanged("%.6f".format(outcome.longitude))
                }
                else -> callbacks.onSetError(gpsDeniedMsg)
            }
        }
    }
    val gpsPermLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
            if (res.values.any { it }) {
                runFieldGps()
            } else {
                callbacks.onSetError(gpsDeniedMsg)
            }
        }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = stringResource(id = R.string.field_include_gps))
        Switch(checked = uiState.includeLocation, onCheckedChange = callbacks.onToggleLocation)
    }
    if (uiState.includeLocation) {
        OutlinedButton(
            onClick = {
                if (DeviceCaptureHelper.hasLocationPermission(context)) {
                    runFieldGps()
                } else {
                    gpsPermLauncher.launch(
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION,
                            Manifest.permission.ACCESS_COARSE_LOCATION,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(id = R.string.field_use_gps_btn))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = uiState.latitudeInput,
                onValueChange = callbacks.onLatitudeChanged,
                label = { Text(stringResource(id = R.string.field_lat_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = uiState.longitudeInput,
                onValueChange = callbacks.onLongitudeChanged,
                label = { Text(stringResource(id = R.string.field_lon_label)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun FieldReportsHistoryCard(reports: List<InspectionReportSubmission>) {
    Card(modifier = Modifier.fillMaxWidth().testTag("field_reports_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(id = R.string.field_recent_reports, reports.size),
                style = MaterialTheme.typography.titleMedium,
            )
            reports.forEach { report ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(text = report.notes, style = MaterialTheme.typography.bodyMedium)
                SyncStatusBadge(status = report.syncStatus)
            }
        }
    }
}
