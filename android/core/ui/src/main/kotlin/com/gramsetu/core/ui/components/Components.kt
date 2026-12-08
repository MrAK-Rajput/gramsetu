package com.gramsetu.core.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.sync.FreshnessFormatter
import com.gramsetu.core.domain.sync.FreshnessRelativeTime
import com.gramsetu.core.ui.R

/**
 * Accessible primary button enforcing >= 56dp touch target with icon + label.
 */
@Composable
fun LargeActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier =
            modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 56.dp)
                .semantics { contentDescription = text },
        contentPadding = ButtonDefaults.ContentPadding,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(12.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/**
 * Shared sync state badge aligned with `UI_GUIDELINES.md`.
 */
@Composable
fun SyncStatusBadge(
    status: SyncStatus,
    modifier: Modifier = Modifier,
) {
    val (labelRes, bgColor, fgColor) =
        when (status) {
            SyncStatus.DRAFT -> Triple(R.string.sync_status_draft, Color(0xFFE7ECE9), Color(0xFF141716))
            SyncStatus.SAVED_ON_DEVICE ->
                Triple(
                    R.string.sync_status_saved_on_device,
                    Color(0xFFFFE0B8),
                    Color(0xFF331900),
                )
            SyncStatus.SYNCING -> Triple(R.string.sync_status_syncing, Color(0xFFD0E4FF), Color(0xFF002952))
            SyncStatus.SERVER_ACKNOWLEDGED ->
                Triple(
                    R.string.sync_status_server_acknowledged,
                    Color(0xFFD2F2E2),
                    Color(0xFF062E1F),
                )
            SyncStatus.FAILED_RETRY ->
                Triple(
                    R.string.sync_status_failed_retry,
                    Color(0xFFFADAD8),
                    Color(0xFF5A0E09),
                )
        }
    val label = stringResource(id = labelRes)

    Surface(
        color = bgColor,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.semantics { contentDescription = label },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = fgColor,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

/**
 * Persistent assisted-mode banner indicating operator and beneficiary per `UI_GUIDELINES.md`.
 */
@Composable
fun SahayakSessionBanner(
    beneficiaryName: String,
    operatorName: String,
    onEndSession: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = modifier.fillMaxWidth().testTag("sahayak_banner"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(id = R.string.sahayak_banner_title, beneficiaryName),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = stringResource(id = R.string.sahayak_banner_operator, operatorName),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            TextButton(
                onClick = onEndSession,
                modifier = Modifier.testTag("end_sahayak_btn"),
            ) {
                Text(text = stringResource(id = R.string.sahayak_banner_end))
            }
        }
    }
}

/**
 * Displays data freshness timestamp per `UI_GUIDELINES.md` and `SYNC_PROTOCOL.md`.
 */
@Composable
fun FreshnessTimestampLabel(
    lastFetchedAtEpochMs: Long?,
    modifier: Modifier = Modifier,
    isOfflineFallback: Boolean = false,
    nowEpochMs: Long = System.currentTimeMillis(),
) {
    val relative = FreshnessFormatter.formatElapsed(lastFetchedAtEpochMs, nowEpochMs)
    val baseText =
        when (relative) {
            FreshnessRelativeTime.NeverSynced ->
                stringResource(id = R.string.freshness_never_synced)
            FreshnessRelativeTime.JustNow ->
                stringResource(id = R.string.freshness_just_now)
            is FreshnessRelativeTime.MinutesAgo ->
                stringResource(id = R.string.freshness_minutes_ago, relative.minutes)
            is FreshnessRelativeTime.HoursAgo ->
                stringResource(id = R.string.freshness_hours_ago, relative.hours)
            is FreshnessRelativeTime.DaysAgo ->
                stringResource(id = R.string.freshness_days_ago, relative.days)
        }
    val fullText =
        if (isOfflineFallback && lastFetchedAtEpochMs != null) {
            stringResource(id = R.string.freshness_offline_wrapper, baseText)
        } else {
            baseText
        }
    Text(
        text = fullText,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.testTag("freshness_label").semantics { contentDescription = fullText },
    )
}
