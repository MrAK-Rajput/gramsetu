package com.gramsetu.feature.onboarding

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.LanguageCode
import com.gramsetu.core.domain.model.SessionMode
import com.gramsetu.core.domain.model.UserRole
import com.gramsetu.core.ui.components.FreshnessTimestampLabel
import com.gramsetu.core.ui.components.InlineControlError
import com.gramsetu.core.ui.components.SahayakSessionBanner
import com.gramsetu.core.ui.components.SyncStatusBadge
import com.gramsetu.core.ui.format.UiFormatters
import com.gramsetu.core.ui.R as CoreUiR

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
            Column {
                HomeTopBar(
                    selectedLanguage = selectedLanguage,
                    sessionMode = sessionMode,
                    onSwitchProfile = actions.onSwitchProfile,
                    onChangeLanguage = actions.onChangeLanguage,
                )
                if (sessionMode is SessionMode.SahayakAssisted) {
                    SahayakSessionBanner(
                        beneficiaryName = sessionMode.beneficiaryName,
                        operatorName = sessionMode.operatorProfile.displayName,
                        onEndSession = actions.onEndAssistedOrGuest,
                    )
                }
            }
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (sessionMode is SessionMode.Guest) {
                GuestModeCompactStrip(tenantName = sessionMode.tenantName, onEndGuest = actions.onEndAssistedOrGuest)
            }
            if (syncOverview != null) {
                CompactExpandableSyncStrip(
                    overview = syncOverview,
                    isGuest = sessionMode is SessionMode.Guest,
                    onRefreshSync = actions.onRefreshSync,
                    onRequestServerSignIn = actions.onRequestServerSignIn,
                )
            }
            HomeActionTileGrid(
                actions = actions,
                showFieldMode =
                    sessionMode is SessionMode.Resident &&
                        sessionMode.profile.role in STAFF_ROLES,
            )
        }
    }
}

@Composable
private fun HomeTopBar(
    selectedLanguage: LanguageCode?,
    sessionMode: SessionMode?,
    onSwitchProfile: () -> Unit,
    onChangeLanguage: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(
                    text = stringResource(id = R.string.onboarding_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                val subtitle = resolveTopBarSubtitle(sessionMode)
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TopBarPillButton(
                    icon = Icons.Filled.Person,
                    label = resolveProfileChipLabel(sessionMode),
                    contentDesc = stringResource(id = R.string.profile_switch_action),
                    onClick = onSwitchProfile,
                    modifier = Modifier.testTag("home_profile_btn"),
                )
                TopBarLanguageChip(
                    selectedLanguage = selectedLanguage,
                    onClick = onChangeLanguage,
                    modifier = Modifier.testTag("home_lang_btn"),
                )
            }
        }
    }
}

@Composable
private fun resolveTopBarSubtitle(sessionMode: SessionMode?): String {
    val result: String =
        when (sessionMode) {
            is SessionMode.Resident -> sessionMode.profile.tenantName
            is SessionMode.Guest -> sessionMode.tenantName
            is SessionMode.SahayakAssisted -> sessionMode.operatorProfile.tenantName
            null -> stringResource(id = R.string.onboarding_subtitle)
        }
    return result
}

@Composable
private fun resolveProfileChipLabel(sessionMode: SessionMode?): String {
    val result: String =
        when (sessionMode) {
            is SessionMode.Resident -> sessionMode.profile.displayName.substringBefore(' ')
            is SessionMode.Guest -> stringResource(id = R.string.home_guest_chip)
            is SessionMode.SahayakAssisted -> sessionMode.beneficiaryName.substringBefore(' ')
            null -> stringResource(id = R.string.profile_switch_action)
        }
    return result
}

@Composable
private fun TopBarPillButton(
    icon: ImageVector,
    label: String,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp).semantics { contentDescription = contentDesc },
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun TopBarLanguageChip(
    selectedLanguage: LanguageCode?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val langLabel =
        when (selectedLanguage) {
            LanguageCode.HINDI -> "हिन्दी"
            LanguageCode.ENGLISH -> "EN"
            null -> "EN/हि"
        }
    val desc = stringResource(id = R.string.onboarding_change_language)
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.defaultMinSize(minHeight = 48.dp).semantics { contentDescription = desc },
    ) {
        Text(text = langLabel, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun GuestModeCompactStrip(
    tenantName: String,
    onEndGuest: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth().testTag("guest_badge"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = stringResource(id = R.string.guest_mode_badge, tenantName),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onEndGuest,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("exit_guest_btn"),
            ) {
                Text(
                    text = stringResource(id = R.string.guest_mode_exit),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun CompactExpandableSyncStrip(
    overview: OnboardingSyncOverview,
    isGuest: Boolean,
    onRefreshSync: () -> Unit,
    onRequestServerSignIn: () -> Unit,
) {
    var isExpanded by rememberSaveable { mutableStateOf(false) }
    OutlinedCard(
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().testTag("sync_overview_card"),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SyncStripHeaderRow(
                overview = overview,
                isGuest = isGuest,
                isExpanded = isExpanded,
                onRefreshSync = onRefreshSync,
                onToggleExpand = { isExpanded = !isExpanded },
            )
            if (overview.isRefreshingSync) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            if (overview.syncErrorMessage != null) {
                InlineControlError(message = overview.syncErrorMessage)
            }
            AnimatedVisibility(visible = isExpanded) {
                SyncExpandedDetails(
                    overview = overview,
                    isGuest = isGuest,
                    onRequestServerSignIn = onRequestServerSignIn,
                )
            }
        }
    }
}

@Composable
private fun SyncStripHeaderRow(
    overview: OnboardingSyncOverview,
    isGuest: Boolean,
    isExpanded: Boolean,
    onRefreshSync: () -> Unit,
    onToggleExpand: () -> Unit,
) {
    val statusIcon =
        when {
            overview.needsAttentionCount > 0 || overview.syncErrorMessage != null -> Icons.Filled.Warning
            overview.pendingOutboxCount > 0 -> Icons.Filled.Refresh
            else -> Icons.Filled.Check
        }
    val expandDesc =
        stringResource(
            id = if (isExpanded) R.string.home_sync_details_collapse else R.string.home_sync_details_expand,
        )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = statusIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            FreshnessTimestampLabel(
                lastFetchedAtEpochMs = overview.noticesFreshness?.lastFetchedAtEpochMs,
                isOfflineFallback = overview.noticesFreshness?.lastSyncError != null,
                nowEpochMs = overview.nowEpochMs ?: -1L,
            )
            if (!isGuest && overview.pendingOutboxCount > 0) {
                Text(
                    text = stringResource(id = R.string.sync_pending_count, overview.pendingOutboxCount),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.secondary,
                )
            }
        }
        IconButton(
            onClick = onRefreshSync,
            enabled = !overview.isRefreshingSync,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("refresh_sync_btn"),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = stringResource(id = R.string.sync_refresh_button),
            )
        }
        IconButton(
            onClick = onToggleExpand,
            modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp).testTag("sync_expand_btn"),
        ) {
            Icon(
                imageVector = if (isExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                contentDescription = expandDesc,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun SyncExpandedDetails(
    overview: OnboardingSyncOverview,
    isGuest: Boolean,
    onRequestServerSignIn: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("sync_expanded_details"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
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

@Composable
private fun ResidentSyncQueueSection(
    overview: OnboardingSyncOverview,
    onRequestServerSignIn: () -> Unit,
) {
    val context = LocalContext.current
    Text(
        text = stringResource(id = R.string.sync_pending_count, overview.pendingOutboxCount),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("pending_outbox_label"),
    )
    if (overview.needsServerSignIn) {
        OutlinedButton(
            onClick = onRequestServerSignIn,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 48.dp).testTag("sync_signin_btn"),
        ) {
            Text(text = stringResource(id = R.string.sync_signin_button))
        }
    }
    overview.grievances.take(MAX_PREVIEW_DRAFTS).forEach { draft ->
        val categoryLabel = UiFormatters.localizedCategory(context, draft.category)
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = draft.serverTrackingId?.let { "$categoryLabel ($it)" } ?: categoryLabel,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).padding(end = 8.dp),
            )
            SyncStatusBadge(status = draft.syncStatus)
        }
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

@Composable
private fun HomeActionTileGrid(
    actions: OnboardingShellActions,
    showFieldMode: Boolean,
) {
    val scheme = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HomeDashboardTile(
                spec =
                    TileSpec(
                        title = stringResource(id = R.string.home_tile_report_problem),
                        containerColor = scheme.primaryContainer,
                        contentColor = scheme.onPrimaryContainer,
                        vectorIcon = Icons.Filled.Edit,
                    ),
                onClick = actions.onOpenGrievance,
                modifier = Modifier.weight(1f).testTag("home_tile_report_problem"),
            )
            HomeDashboardTile(
                spec =
                    TileSpec(
                        title = stringResource(id = R.string.home_tile_my_complaints),
                        containerColor = scheme.secondaryContainer,
                        contentColor = scheme.onSecondaryContainer,
                        vectorIcon = Icons.AutoMirrored.Filled.List,
                    ),
                onClick = actions.onOpenMyComplaints,
                modifier = Modifier.weight(1f).testTag("home_tile_my_complaints"),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HomeDashboardTile(
                spec =
                    TileSpec(
                        title = stringResource(id = R.string.home_tile_notices),
                        containerColor = scheme.tertiaryContainer,
                        contentColor = scheme.onTertiaryContainer,
                        painterIcon = painterResource(id = CoreUiR.drawable.ic_campaign),
                    ),
                onClick = actions.onContinue,
                modifier = Modifier.weight(1f).testTag("home_tile_notices"),
            )
            HomeDashboardTile(
                spec =
                    TileSpec(
                        title = stringResource(id = R.string.home_tile_ask_sahayak),
                        containerColor = scheme.surfaceVariant,
                        contentColor = scheme.onSurfaceVariant,
                        painterIcon = painterResource(id = CoreUiR.drawable.ic_sahayak_chat),
                    ),
                onClick = actions.onOpenAssistant,
                modifier = Modifier.weight(1f).testTag("home_tile_ask_sahayak"),
            )
        }
        if (showFieldMode) {
            OutlinedCard(
                onClick = actions.onOpenFieldMode,
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).testTag("open_field_mode_btn"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(imageVector = Icons.Filled.Build, contentDescription = null, modifier = Modifier.size(28.dp))
                    Text(
                        text = stringResource(id = R.string.onboarding_open_field_mode),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

private data class TileSpec(
    val title: String,
    val containerColor: Color,
    val contentColor: Color,
    val vectorIcon: ImageVector? = null,
    val painterIcon: Painter? = null,
)

@Composable
private fun HomeDashboardTile(
    spec: TileSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = spec.containerColor, contentColor = spec.contentColor),
        shape = MaterialTheme.shapes.large,
        modifier = modifier.defaultMinSize(minHeight = 136.dp).semantics { contentDescription = spec.title },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.CenterStart) {
                when {
                    spec.vectorIcon != null ->
                        Icon(
                            imageVector = spec.vectorIcon,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                    spec.painterIcon != null ->
                        Icon(
                            painter = spec.painterIcon,
                            contentDescription = null,
                            modifier = Modifier.size(32.dp),
                        )
                }
            }
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private val STAFF_ROLES = setOf(UserRole.FIELD_WORKER, UserRole.OFFICIAL, UserRole.ADMIN)
private const val MAX_PREVIEW_DRAFTS = 3
