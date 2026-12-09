package com.gramsetu.feature.grievance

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = actions.onBack, modifier = Modifier.defaultMinSize(minHeight = 48.dp)) {
                    Text(text = stringResource(id = R.string.grievance_back))
                }
                Text(
                    text = stringResource(id = R.string.grievance_screen_title),
                    style = MaterialTheme.typography.headlineMedium,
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
    val canSubmit = state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted
    if (!canSubmit) {
        Card(modifier = Modifier.fillMaxWidth().testTag("guest_grievance_block")) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Text(
                    text = stringResource(id = R.string.grievance_guest_blocked),
                    style = MaterialTheme.typography.bodyLarge,
                )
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
            "water" to R.string.grievance_cat_water,
            "sanitation" to R.string.grievance_cat_sanitation,
            "roads" to R.string.grievance_cat_roads,
            "other" to R.string.grievance_cat_other,
        )
    Text(
        text = stringResource(id = R.string.grievance_category_label),
        style = MaterialTheme.typography.labelLarge,
    )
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
        enabled = state.description.trim().length >= 3,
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
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = { actions.onAttachMediaPath("/cache/photo_sample.jpg") },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("attach_photo_btn"),
        ) {
            Text(text = stringResource(id = R.string.grievance_attach_photo))
        }
        OutlinedButton(
            onClick = { actions.onAttachMediaPath("/cache/voice_sample.aac") },
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).testTag("attach_audio_btn"),
        ) {
            Text(text = stringResource(id = R.string.grievance_attach_audio))
        }
    }
    if (state.attachedMediaPaths.isNotEmpty()) {
        Text(
            text = stringResource(id = R.string.grievance_media_attached_count, state.attachedMediaPaths.size),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag("media_count_label"),
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(
            checked = state.includeLocation,
            onCheckedChange = actions.onToggleLocation,
            modifier = Modifier.testTag("include_gps_checkbox"),
        )
        Text(
            text = stringResource(id = R.string.grievance_include_gps),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    if (state.includeLocation) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = state.latitudeInput,
                onValueChange = actions.onLatitudeChange,
                label = { Text(text = stringResource(id = R.string.grievance_lat_label)) },
                modifier = Modifier.weight(1f).testTag("lat_input"),
            )
            OutlinedTextField(
                value = state.longitudeInput,
                onValueChange = actions.onLongitudeChange,
                label = { Text(text = stringResource(id = R.string.grievance_lon_label)) },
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
            }
        }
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
            Card(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .testTag("local_grievance_${draft.clientUuid}"),
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(
                        text = draft.serverTrackingId ?: draft.category.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(text = draft.description, style = MaterialTheme.typography.bodyLarge)
                    Spacer(modifier = Modifier.height(6.dp))
                    SyncStatusBadge(status = draft.syncStatus)
                    draft.serverTrackingId?.let { tid ->
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(onClick = { actions.onLookupTrackingId(tid) }) {
                            Text(text = stringResource(id = R.string.grievance_track_lookup_btn))
                        }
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
    val canVerifyOrReopen =
        tracked.status == "RESOLVED" &&
            tracked.id != null &&
            (state.sessionMode is SessionMode.Resident || state.sessionMode is SessionMode.SahayakAssisted)
    Card(modifier = Modifier.fillMaxWidth().testTag("tracked_timeline_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                text = stringResource(id = R.string.grievance_timeline_title, tracked.trackingId, tracked.status),
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(modifier = Modifier.height(8.dp))
            tracked.events.forEach { evt ->
                Text(
                    text = "• ${evt.toStatus} (${evt.createdAtIso})",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            if (state.statusFeedbackBanner != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = state.statusFeedbackBanner,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.testTag("status_feedback_banner"),
                )
            }
            if (canVerifyOrReopen) {
                ResolvedTicketActions(
                    grievanceId = tracked.id!!,
                    state = state,
                    actions = actions,
                )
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
        enabled = state.reopenReasonInput.trim().length >= 3,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("reopen_ticket_btn"),
    ) {
        Text(text = stringResource(id = R.string.grievance_reopen_btn))
    }
}
