package com.gramsetu.feature.field

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.field.InspectionReportSubmission
import com.gramsetu.core.domain.field.InspectionTaskItem
import com.gramsetu.core.ui.components.SyncStatusBadge

@Composable
fun FieldRoute(
    onBack: () -> Unit,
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
        )
    FieldScreen(uiState = uiState, callbacks = callbacks)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FieldScreen(
    uiState: FieldUiState,
    callbacks: FieldFormCallbacks,
    modifier: Modifier = Modifier,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(id = R.string.field_title)) },
                navigationIcon = {
                    TextButton(onClick = callbacks.onBack) {
                        Text(text = stringResource(id = R.string.field_back))
                    }
                },
                actions = {
                    if (uiState.isFieldAuthorized) {
                        TextButton(
                            onClick = callbacks.onRefreshTasks,
                            enabled = !uiState.isSyncing,
                            modifier = Modifier.testTag("field_sync_btn"),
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
            FieldBanners(uiState = uiState)
            if (!uiState.isFieldAuthorized) {
                RestrictedAccessCard()
            } else {
                FieldTaskSelectorList(uiState = uiState, onSelect = callbacks.onSelectTask)
                val selected = uiState.tasks.firstOrNull { it.id == uiState.selectedTaskId }
                if (selected != null) {
                    FieldInspectionEditorCard(task = selected, uiState = uiState, callbacks = callbacks)
                    FieldReportsHistoryCard(reports = uiState.reportsForSelectedTask)
                }
            }
        }
    }
}

@Composable
private fun FieldBanners(uiState: FieldUiState) {
    uiState.errorBanner?.let { err ->
        Card(modifier = Modifier.fillMaxWidth().testTag("field_error_banner")) {
            Text(
                text = err,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(12.dp),
            )
        }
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = {
                val nextIndex = uiState.localEvidencePaths.size + 1
                callbacks.onAttachEvidencePath("/local/evidence/photo_$nextIndex.jpg")
            },
            modifier = Modifier.testTag("field_attach_photo_btn"),
        ) {
            Text(text = stringResource(id = R.string.field_attach_photo))
        }
        Text(text = stringResource(id = R.string.field_attached_count, uiState.localEvidencePaths.size))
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
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(
                value = uiState.latitudeInput,
                onValueChange = callbacks.onLatitudeChanged,
                label = { Text(stringResource(id = R.string.field_lat_label)) },
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = uiState.longitudeInput,
                onValueChange = callbacks.onLongitudeChanged,
                label = { Text(stringResource(id = R.string.field_lon_label)) },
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
