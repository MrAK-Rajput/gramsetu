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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gramsetu.core.domain.model.SyncStatus
import com.gramsetu.core.domain.sync.FreshnessFormatter
import com.gramsetu.core.domain.sync.FreshnessRelativeTime
import com.gramsetu.core.ui.R
import kotlinx.coroutines.delay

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
                .defaultMinSize(minHeight = 56.dp),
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

private data class SyncBadgeVisual(
    val labelRes: Int,
    val bgColor: Color,
    val fgColor: Color,
    val icon: ImageVector,
)

/**
 * Shared sync state badge aligned with `UI_GUIDELINES.md`.
 */
@Composable
fun SyncStatusBadge(
    status: SyncStatus,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val visual =
        when (status) {
            SyncStatus.DRAFT ->
                SyncBadgeVisual(R.string.sync_status_draft, scheme.surfaceVariant, scheme.onSurface, Icons.Default.Info)
            SyncStatus.SAVED_ON_DEVICE ->
                SyncBadgeVisual(
                    R.string.sync_status_saved_on_device,
                    scheme.secondaryContainer,
                    scheme.onSecondaryContainer,
                    Icons.Default.Refresh,
                )
            SyncStatus.SYNCING ->
                SyncBadgeVisual(
                    R.string.sync_status_syncing,
                    scheme.tertiaryContainer,
                    scheme.onTertiaryContainer,
                    Icons.Default.Refresh,
                )
            SyncStatus.SERVER_ACKNOWLEDGED ->
                SyncBadgeVisual(
                    R.string.sync_status_server_acknowledged,
                    scheme.primaryContainer,
                    scheme.onPrimaryContainer,
                    Icons.Default.Check,
                )
            SyncStatus.FAILED_RETRY,
            SyncStatus.FAILED_PERMANENT,
            ->
                SyncBadgeVisual(
                    R.string.sync_status_failed_retry,
                    scheme.errorContainer,
                    scheme.onErrorContainer,
                    Icons.Default.Warning,
                )
        }
    val label = stringResource(id = visual.labelRes)

    Surface(
        color = visual.bgColor,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.semantics { contentDescription = label },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = visual.fgColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                color = visual.fgColor,
                style = MaterialTheme.typography.labelMedium,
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
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            TextButton(
                onClick = onEndSession,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("end_sahayak_btn"),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(id = R.string.sahayak_banner_end),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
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
    nowEpochMs: Long = -1L,
) {
    var liveNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(nowEpochMs, lastFetchedAtEpochMs) {
        if (nowEpochMs < 0L) {
            liveNow = System.currentTimeMillis()
            while (true) {
                delay(60_000L)
                liveNow = System.currentTimeMillis()
            }
        }
    }
    val effectiveNow = if (nowEpochMs >= 0L) nowEpochMs else liveNow
    val relative = FreshnessFormatter.formatElapsed(lastFetchedAtEpochMs, effectiveNow)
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
        if (isOfflineFallback) {
            stringResource(id = R.string.freshness_offline_wrapper, baseText)
        } else {
            baseText
        }
    Row(
        modifier = modifier.testTag("freshness_label").semantics { contentDescription = fullText },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isOfflineFallback || lastFetchedAtEpochMs == null) {
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = fullText,
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (isOfflineFallback) {
                    MaterialTheme.colorScheme.secondary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
        )
    }
}

/**
 * Plain-language actionable error banner with optional Retry & Dismiss actions (`UI_GUIDELINES.md`).
 */
@Composable
fun ProblemErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = modifier.fillMaxWidth().testTag("error_banner"),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
            }
            if (onRetry != null || onDismiss != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onRetry != null && retryLabel != null) {
                        TextButton(
                            onClick = onRetry,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(text = retryLabel, color = MaterialTheme.colorScheme.onErrorContainer)
                        }
                    }
                    if (onDismiss != null) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                        ) {
                            Text(
                                text = stringResource(id = android.R.string.ok),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Slim offline / refresh banner for non-blocking surface feedback (Hub, Lists).
 */
@Composable
fun SlimOfflineStrip(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth().testTag("slim_offline_strip"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_cloud_off),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            if (onRetry != null) {
                TextButton(
                    onClick = onRetry,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp).testTag("slim_offline_retry"),
                ) {
                    Text(
                        text = stringResource(id = R.string.slim_offline_retry),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            if (onDismiss != null) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                ) {
                    Text(
                        text = stringResource(id = android.R.string.ok),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

/**
 * Compact inline validation/error strip displayed directly beside a failed control.
 */
@Composable
fun InlineControlError(
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = Icons.Default.Warning,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text(text = actionLabel)
            }
        }
    }
}
