package com.gramsetu.core.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gramsetu.core.ui.R
import com.gramsetu.core.ui.theme.GramSetuPillShape
import com.gramsetu.core.ui.theme.GramSetuTheme

@Immutable
private data class StepNodeSpec(
    val index: Int,
    val label: String,
    val isCompleted: Boolean,
    val isActive: Boolean,
    val isEnabled: Boolean,
    val a11yDescription: String,
)

/**
 * Standardized screen header supporting optional back navigation, 2-line title, subtitle, and trailing actions.
 */
@Composable
fun GramSetuTopHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailingContent: (@Composable RowScope.() -> Unit)? = null,
) {
    val spacing = GramSetuTheme.spacing
    Surface(color = MaterialTheme.colorScheme.surface, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.lg, vertical = spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            if (onBack != null) {
                GramSetuIconActionButton(
                    onClick = onBack,
                    contentDescription = stringResource(id = R.string.navigate_back_desc),
                    icon = Icons.AutoMirrored.Filled.ArrowBack,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (trailingContent != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    content = trailingContent,
                )
            }
        }
    }
}

/**
 * Standardized section header with optional count pill or trailing text action.
 */
@Composable
fun GramSetuSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val spacing = GramSetuTheme.spacing
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (count != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = GramSetuPillShape,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = spacing.sm, vertical = spacing.xxs),
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            TextButton(
                onClick = onAction,
                modifier = Modifier.defaultMinSize(minHeight = spacing.touchTargetMin),
            ) {
                Text(text = actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Numbered horizontal step indicator (1..N) with checkmarks on completed steps.
 */
@Composable
fun GramSetuStepIndicator(
    steps: List<String>,
    activeIndex: Int,
    modifier: Modifier = Modifier,
    maxEnabledIndex: Int = steps.lastIndex,
    onStepClick: ((Int) -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        steps.forEachIndexed { index, label ->
            val stepDesc = stringResource(id = R.string.step_progress_a11y, index + 1, steps.size, label)
            StepNodeColumn(
                spec =
                    StepNodeSpec(
                        index = index,
                        label = label,
                        isCompleted = index < activeIndex,
                        isActive = index == activeIndex,
                        isEnabled = index <= maxEnabledIndex && onStepClick != null,
                        a11yDescription = stepDesc,
                    ),
                onClick = { onStepClick?.invoke(index) },
                modifier = Modifier.weight(1f),
            )
            if (index < steps.lastIndex) {
                HorizontalDivider(
                    thickness = 2.dp,
                    color =
                        if (index < activeIndex) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    modifier = Modifier.padding(top = 15.dp).weight(0.35f),
                )
            }
        }
    }
}

@Composable
private fun StepNodeColumn(
    spec: StepNodeSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = GramSetuTheme.motion
    val targetBg =
        if (spec.isActive || spec.isCompleted) scheme.primary else scheme.surfaceContainerHigh
    val targetFg =
        if (spec.isActive || spec.isCompleted) scheme.onPrimary else scheme.onSurfaceVariant
    val bgColor by animateColorAsState(targetBg, animationSpec = motion.fastTween(), label = "stepBg")
    val fgColor by animateColorAsState(targetFg, animationSpec = motion.fastTween(), label = "stepFg")

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier =
            modifier
                .defaultMinSize(minHeight = GramSetuTheme.spacing.touchTargetMin)
                .clip(MaterialTheme.shapes.small)
                .clickable(enabled = spec.isEnabled, onClick = onClick)
                .padding(horizontal = 2.dp, vertical = 2.dp)
                .semantics { contentDescription = spec.a11yDescription },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(30.dp).background(bgColor, CircleShape),
        ) {
            if (spec.isCompleted) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(16.dp),
                )
            } else {
                Text(
                    text = (spec.index + 1).toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = fgColor,
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = spec.label,
            style = if (spec.isActive) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelSmall,
            color = if (spec.isActive) scheme.primary else scheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
