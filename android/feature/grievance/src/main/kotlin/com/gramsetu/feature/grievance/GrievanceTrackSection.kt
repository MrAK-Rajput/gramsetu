package com.gramsetu.feature.grievance

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.grievance.TrackedGrievanceResult
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.sync.GrievanceDraft
import com.gramsetu.core.ui.components.SyncStatusBadge
import com.gramsetu.core.ui.format.UiFormatters

internal fun categoryIconForKey(key: String): ImageVector =
    when (key.lowercase()) {
        "water" -> Icons.Filled.LocationOn
        "sanitation" -> Icons.Filled.Build
        "roads" -> Icons.Filled.Home
        "electricity" -> Icons.Filled.Notifications
        "health" -> Icons.Filled.Check
        "auto" -> Icons.Filled.Edit
        else -> Icons.Filled.Edit
    }

@Composable
internal fun TrackComplaintsSection(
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
                TextButton(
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
    LocalComplaintsHeaderRow(
        drafts = state.localGrievances,
        onSyncAll = actions.onSyncAllPending,
    )
    Spacer(modifier = Modifier.height(8.dp))
    if (state.localGrievances.isEmpty()) {
        Text(
            text = stringResource(id = R.string.grievance_no_local_complaints),
            style = MaterialTheme.typography.bodyLarge,
        )
    } else {
        state.localGrievances.forEach { draft ->
            LocalGrievanceDraftCard(
                draft = draft,
                language = state.language,
                actions = actions,
            )
        }
    }
}

@Composable
private fun LocalComplaintsHeaderRow(
    drafts: List<GrievanceDraft>,
    onSyncAll: () -> Unit,
) {
    val hasPending = drafts.any { it.syncStatus != SyncStatus.SERVER_ACKNOWLEDGED }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(id = R.string.grievance_my_complaints_title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.weight(1f),
        )
        if (hasPending) {
            OutlinedButton(
                onClick = onSyncAll,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("sync_all_pending_btn"),
            ) {
                Icon(imageVector = Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = stringResource(id = R.string.grievance_sync_all_btn))
            }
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
        AlertDialog(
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
                TextButton(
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
                TextButton(onClick = { showSyncPinDialog = false }) {
                    Text(text = stringResource(id = R.string.grievance_dismiss_banner))
                }
            },
        )
    }
}

@Composable
private fun LocalGrievanceDraftCard(
    draft: GrievanceDraft,
    language: LanguageCode,
    actions: GrievanceActions,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val isActionNeeded = draft.syncStatus in setOf(SyncStatus.FAILED_RETRY, SyncStatus.FAILED_PERMANENT)
    val isWaiting = draft.syncStatus in setOf(SyncStatus.SAVED_ON_DEVICE, SyncStatus.SYNCING)
    val categoryLabel = UiFormatters.localizedCategory(context, draft.category)
    val friendlyDate = UiFormatters.formatFriendlyEpochMs(draft.createdAtEpochMs, language)
    val borderColor =
        when {
            isActionNeeded -> scheme.error
            isWaiting -> scheme.secondary
            else -> scheme.outlineVariant
        }

    OutlinedCard(
        border = BorderStroke(if (isActionNeeded) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp).testTag("local_grievance_${draft.clientUuid}"),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            DraftCardHeader(draft = draft, categoryLabel = categoryLabel, friendlyDate = friendlyDate)
            Text(text = draft.description, style = MaterialTheme.typography.bodyLarge)
            SyncStatusBadge(status = draft.syncStatus)
            DraftStatusHintRow(draft = draft, isWaiting = isWaiting, isActionNeeded = isActionNeeded)
            DraftCardActionRow(draft = draft, isActionNeeded = isActionNeeded, actions = actions)
        }
    }
}

@Composable
private fun DraftCardHeader(
    draft: GrievanceDraft,
    categoryLabel: String,
    friendlyDate: String,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(
            color = scheme.primaryContainer,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.size(40.dp),
        ) {
            Icon(
                imageVector = categoryIconForKey(draft.category),
                contentDescription = categoryLabel,
                tint = scheme.onPrimaryContainer,
                modifier = Modifier.padding(8.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = draft.serverTrackingId ?: categoryLabel,
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "$categoryLabel · $friendlyDate",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DraftStatusHintRow(
    draft: GrievanceDraft,
    isWaiting: Boolean,
    isActionNeeded: Boolean,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    if (isWaiting) {
        Text(
            text = stringResource(id = R.string.grievance_waiting_network_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.secondary,
        )
    }
    if (isActionNeeded) {
        val friendlyError = UiFormatters.localizedOutboxError(context, draft.lastError)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = scheme.error,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = friendlyError ?: stringResource(id = R.string.grievance_action_needed_hint),
                color = scheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun DraftCardActionRow(
    draft: GrievanceDraft,
    isActionNeeded: Boolean,
    actions: GrievanceActions,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        draft.serverTrackingId?.let { tid ->
            OutlinedButton(
                onClick = { actions.onLookupTrackingId(tid) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = stringResource(id = R.string.grievance_track_lookup_btn))
            }
        }
        if (isActionNeeded) {
            Button(
                onClick = { actions.onRetryDraftSync(draft.clientUuid) },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("retry_sync_${draft.clientUuid}"),
            ) {
                Text(text = stringResource(id = R.string.grievance_sync_now_btn))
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
    Card(
        colors = CardDefaults.cardColors(),
        modifier = Modifier.fillMaxWidth().testTag("tracked_timeline_card"),
    ) {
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
