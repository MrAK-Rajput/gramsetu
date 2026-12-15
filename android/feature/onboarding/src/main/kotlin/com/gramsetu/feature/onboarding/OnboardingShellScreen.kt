package com.gramsetu.feature.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.ui.components.FreshnessTimestampLabel
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.ProblemErrorBanner
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge
import com.gramsetu.core.ui.format.UiFormatters

@Composable
fun OnboardingShellRoute(
    selectedLanguage: LanguageCode?,
    sessionMode: SessionMode?,
    actions: OnboardingShellActions,
    syncOverview: OnboardingSyncOverview? = null,
) {
    OnboardingShellScreen(
        selectedLanguage = selectedLanguage,
        sessionMode = sessionMode,
        actions = actions,
        syncOverview = syncOverview,
    )
}

@Composable
fun OnboardingShellScreen(
    selectedLanguage: LanguageCode?,
    sessionMode: SessionMode?,
    actions: OnboardingShellActions,
    modifier: Modifier = Modifier,
    syncOverview: OnboardingSyncOverview? = null,
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            if (sessionMode is SessionMode.SahayakAssisted) {
                SahayakSessionBanner(
                    beneficiaryName = sessionMode.beneficiaryName,
                    operatorName = sessionMode.operatorProfile.displayName,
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
                    .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HeaderStatusCard(
                selectedLanguage = selectedLanguage,
                sessionMode = sessionMode,
                onEndGuest = actions.onEndAssistedOrGuest,
            )
            if (syncOverview != null) {
                OfflineSyncOverviewCard(
                    overview = syncOverview,
                    isGuest = sessionMode is SessionMode.Guest,
                    onRefreshSync = actions.onRefreshSync,
                    onRequestServerSignIn = actions.onRequestServerSignIn,
                )
            }
            val showFieldMode =
                sessionMode is SessionMode.Resident &&
                    sessionMode.profile.role in setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
            OnboardingActionButtons(actions = actions, showFieldMode = showFieldMode)
        }
    }
}

@Composable
private fun HeaderStatusCard(
    selectedLanguage: LanguageCode?,
    sessionMode: SessionMode?,
    onEndGuest: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(id = R.string.onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
                text = stringResource(id = R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (selectedLanguage != null) {
                Text(
                    text = stringResource(id = R.string.language_selected_badge, selectedLanguage.nativeLabel),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            SessionStatusSection(sessionMode = sessionMode, onEndGuest = onEndGuest)
        }
    }
}

@Composable
private fun OnboardingActionButtons(
    actions: OnboardingShellActions,
    showFieldMode: Boolean,
) {
    LargeActionButton(
        text = stringResource(id = R.string.onboarding_get_started),
        icon = Icons.AutoMirrored.Filled.ArrowForward,
        onClick = actions.onContinue,
    )
    IconOutlinedActionButton(
        text = stringResource(id = R.string.onboarding_open_grievance),
        icon = Icons.Filled.Edit,
        onClick = actions.onOpenGrievance,
        modifier = Modifier.testTag("open_grievance_btn"),
    )
    IconOutlinedActionButton(
        text = stringResource(id = R.string.onboarding_open_assistant),
        icon = Icons.Filled.Info,
        onClick = actions.onOpenAssistant,
        modifier = Modifier.testTag("open_assistant_btn"),
    )
    if (showFieldMode) {
        IconOutlinedActionButton(
            text = stringResource(id = R.string.onboarding_open_field_mode),
            icon = Icons.Filled.Build,
            onClick = actions.onOpenFieldMode,
            modifier = Modifier.testTag("open_field_mode_btn"),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedButton(
            onClick = actions.onSwitchProfile,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(imageVector = Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(text = stringResource(id = R.string.profile_switch_action))
        }
        OutlinedButton(
            onClick = actions.onChangeLanguage,
            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
        ) {
            Text(text = stringResource(id = R.string.onboarding_change_language))
        }
    }
}

@Composable
private fun IconOutlinedActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(modifier = Modifier.width(10.dp))
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun SessionStatusSection(
    sessionMode: SessionMode?,
    onEndGuest: () -> Unit,
) {
    when (sessionMode) {
        is SessionMode.Guest -> {
            Text(
                text = stringResource(id = R.string.guest_mode_badge, sessionMode.tenantName),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.testTag("guest_badge"),
            )
            OutlinedButton(
                onClick = onEndGuest,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("exit_guest_btn"),
            ) {
                Text(text = stringResource(id = R.string.guest_mode_exit))
            }
        }
        is SessionMode.Resident -> {
            val tenantLabel = sessionMode.profile.tenantName
            Text(
                text = stringResource(id = R.string.profile_active_badge, sessionMode.profile.displayName),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (tenantLabel.isNotBlank()) {
                Text(
                    text = stringResource(id = R.string.profile_gp_label, tenantLabel),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
        is SessionMode.SahayakAssisted, null -> Unit
    }
}

@Composable
private fun OfflineSyncOverviewCard(
    overview: OnboardingSyncOverview,
    isGuest: Boolean,
    onRefreshSync: () -> Unit,
    onRequestServerSignIn: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("sync_overview_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(id = R.string.sync_hub_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onRefreshSync,
                    enabled = !overview.isRefreshingSync,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("refresh_sync_btn"),
                ) {
                    val refreshLabelRes =
                        if (overview.isRefreshingSync) {
                            R.string.sync_in_progress
                        } else {
                            R.string.sync_refresh_button
                        }
                    Text(text = stringResource(id = refreshLabelRes))
                }
            }
            if (overview.isRefreshingSync) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (overview.syncErrorMessage != null) {
                ProblemErrorBanner(message = overview.syncErrorMessage)
            }
            FreshnessTimestampLabel(
                lastFetchedAtEpochMs = overview.noticesFreshness?.lastFetchedAtEpochMs,
                isOfflineFallback = overview.noticesFreshness?.lastSyncError != null,
                nowEpochMs = overview.nowEpochMs ?: -1L,
            )
            Text(
                text = stringResource(id = R.string.sync_cached_notices_count, overview.notices.size),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (!isGuest) {
                ResidentSyncQueueSection(
                    overview = overview,
                    onRequestServerSignIn = onRequestServerSignIn,
                )
            }
        }
    }
}

@Composable
private fun ResidentSyncQueueSection(
    overview: OnboardingSyncOverview,
    onRequestServerSignIn: () -> Unit,
) {
    Text(
        text = stringResource(id = R.string.sync_pending_count, overview.pendingOutboxCount),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("pending_outbox_label"),
    )
    if (overview.needsServerSignIn) {
        Spacer(modifier = Modifier.height(6.dp))
        OutlinedButton(
            onClick = onRequestServerSignIn,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("sync_signin_btn"),
        ) {
            Text(text = stringResource(id = R.string.sync_signin_button))
        }
    }
    val context = LocalContext.current
    overview.grievances.take(MAX_PREVIEW_DRAFTS).forEach { draft ->
        Spacer(modifier = Modifier.height(4.dp))
        val categoryLabel = UiFormatters.localizedCategory(context, draft.category)
        Text(
            text = draft.serverTrackingId?.let { "$categoryLabel ($it)" } ?: categoryLabel,
            style = MaterialTheme.typography.labelLarge,
        )
        SyncStatusBadge(status = draft.syncStatus)
    }
    if (overview.grievances.size > MAX_PREVIEW_DRAFTS) {
        Text(
            text =
                stringResource(
                    id = R.string.onboarding_recent_drafts_more,
                    overview.grievances.size - MAX_PREVIEW_DRAFTS,
                ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private const val MAX_PREVIEW_DRAFTS = 3
