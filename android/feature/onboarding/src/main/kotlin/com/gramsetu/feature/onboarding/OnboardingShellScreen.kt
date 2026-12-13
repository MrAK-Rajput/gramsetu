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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.ui.components.FreshnessTimestampLabel
import com.gramsetu.core.ui.components.LargeActionButton
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge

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
                    .padding(24.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = stringResource(id = R.string.onboarding_title),
                style = MaterialTheme.typography.headlineMedium,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(id = R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyLarge,
            )
            if (selectedLanguage != null) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text =
                        stringResource(
                            id = R.string.language_selected_badge,
                            selectedLanguage.nativeLabel,
                        ),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            SessionStatusSection(sessionMode = sessionMode, onEndGuest = actions.onEndAssistedOrGuest)
            if (syncOverview != null) {
                Spacer(modifier = Modifier.height(16.dp))
                OfflineSyncOverviewCard(
                    overview = syncOverview,
                    onRefreshSync = actions.onRefreshSync,
                )
            }
            Spacer(modifier = Modifier.height(24.dp))
            val showFieldMode =
                sessionMode is SessionMode.Resident &&
                    sessionMode.profile.role in setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
            OnboardingActionButtons(actions = actions, showFieldMode = showFieldMode)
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
    Spacer(modifier = Modifier.height(12.dp))
    OutlinedButton(
        onClick = actions.onOpenGrievance,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("open_grievance_btn"),
    ) {
        Text(text = stringResource(id = R.string.onboarding_open_grievance))
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedButton(
        onClick = actions.onOpenAssistant,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("open_assistant_btn"),
    ) {
        Text(text = stringResource(id = R.string.onboarding_open_assistant))
    }
    if (showFieldMode) {
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = actions.onOpenFieldMode,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("open_field_mode_btn"),
        ) {
            Text(text = stringResource(id = R.string.onboarding_open_field_mode))
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedButton(
        onClick = actions.onSwitchProfile,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
    ) {
        Text(text = stringResource(id = R.string.profile_switch_action))
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedButton(
        onClick = actions.onChangeLanguage,
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp),
    ) {
        Text(text = stringResource(id = R.string.onboarding_change_language))
    }
}

@Composable
private fun SessionStatusSection(
    sessionMode: SessionMode?,
    onEndGuest: () -> Unit,
) {
    when (sessionMode) {
        is SessionMode.Guest -> {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(id = R.string.guest_mode_badge, sessionMode.tenantName),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("guest_badge"),
            )
            Spacer(modifier = Modifier.height(6.dp))
            OutlinedButton(onClick = onEndGuest, modifier = Modifier.testTag("exit_guest_btn")) {
                Text(text = stringResource(id = R.string.guest_mode_exit))
            }
        }
        is SessionMode.Resident -> {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(id = R.string.profile_active_badge, sessionMode.profile.displayName),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        is SessionMode.SahayakAssisted -> Unit
        null -> Unit
    }
}

@Composable
private fun OfflineSyncOverviewCard(
    overview: OnboardingSyncOverview,
    onRefreshSync: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("sync_overview_card")) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(id = R.string.sync_hub_section_title),
                    style = MaterialTheme.typography.titleLarge,
                )
                TextButton(
                    onClick = onRefreshSync,
                    modifier = Modifier.testTag("refresh_sync_btn"),
                ) {
                    Text(text = stringResource(id = R.string.sync_refresh_button))
                }
            }
            FreshnessTimestampLabel(
                lastFetchedAtEpochMs = overview.noticesFreshness?.lastFetchedAtEpochMs,
                isOfflineFallback = overview.noticesFreshness?.lastSyncError != null,
                nowEpochMs = overview.nowEpochMs ?: System.currentTimeMillis(),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(id = R.string.sync_cached_notices_count, overview.notices.size),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(
                text = stringResource(id = R.string.sync_pending_count, overview.pendingOutboxCount),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.testTag("pending_outbox_label"),
            )
            overview.grievances.forEach { draft ->
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = draft.serverTrackingId?.let { "${draft.category} ($it)" } ?: draft.category,
                    style = MaterialTheme.typography.labelLarge,
                )
                SyncStatusBadge(status = draft.syncStatus)
            }
        }
    }
}
