package com.gramsetu.core.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gramsetu.core.ui.theme.GramSetuTheme
import com.gramsetu.core.ui.theme.gramSetuPressScale

@Immutable
data class GramSetuTileSpec(
    val title: String,
    val containerColor: Color,
    val contentColor: Color,
    val subtitle: String? = null,
    val vectorIcon: ImageVector? = null,
    val painterIcon: Painter? = null,
)

@Immutable
data class GramSetuCardAction(
    val label: String,
    val onClick: () -> Unit,
)

/**
 * Standard elevated surface card with consistent Material 3 corners and padding.
 */
@Composable
fun GramSetuCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val spacing = GramSetuTheme.spacing
    val colors = CardDefaults.cardColors(containerColor = containerColor, contentColor = contentColor)
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        Card(
            onClick = onClick,
            interactionSource = interactionSource,
            shape = MaterialTheme.shapes.medium,
            colors = colors,
            modifier = modifier.fillMaxWidth().gramSetuPressScale(interactionSource, enabled = true),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                content = content,
            )
        }
    } else {
        Card(
            shape = MaterialTheme.shapes.medium,
            colors = colors,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                content = content,
            )
        }
    }
}

/**
 * Outlined card supporting selectable state with 2.dp primary border and container tint.
 */
@Composable
fun GramSetuOutlinedCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = GramSetuTheme.spacing
    val border =
        BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) scheme.primary else scheme.outlineVariant,
        )
    val colors =
        CardDefaults.outlinedCardColors(
            containerColor = if (selected) scheme.primaryContainer else scheme.surface,
            contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
        )
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        OutlinedCard(
            onClick = onClick,
            interactionSource = interactionSource,
            shape = MaterialTheme.shapes.medium,
            border = border,
            colors = colors,
            modifier = modifier.fillMaxWidth().gramSetuPressScale(interactionSource, enabled = true),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                content = content,
            )
        }
    } else {
        OutlinedCard(
            shape = MaterialTheme.shapes.medium,
            border = border,
            colors = colors,
            modifier = modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(spacing.cardPadding),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
                content = content,
            )
        }
    }
}

/**
 * Icon-driven dashboard tile with optional subtitle and tactile press scale.
 */
@Composable
fun GramSetuDashboardTile(
    spec: GramSetuTileSpec,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val spacing = GramSetuTheme.spacing
    Card(
        onClick = onClick,
        interactionSource = interactionSource,
        colors =
            CardDefaults.cardColors(
                containerColor = spec.containerColor,
                contentColor = spec.contentColor,
            ),
        shape = MaterialTheme.shapes.large,
        modifier =
            modifier
                .defaultMinSize(minHeight = 136.dp)
                .gramSetuPressScale(interactionSource, enabled = true)
                .semantics {
                    contentDescription = if (spec.subtitle != null) "${spec.title}, ${spec.subtitle}" else spec.title
                },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(spacing.cardPadding),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.CenterStart) {
                when {
                    spec.vectorIcon != null ->
                        Icon(spec.vectorIcon, contentDescription = null, modifier = Modifier.size(32.dp))
                    spec.painterIcon != null ->
                        Icon(spec.painterIcon, contentDescription = null, modifier = Modifier.size(32.dp))
                }
            }
            Text(
                text = spec.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!spec.subtitle.isNullOrBlank()) {
                Text(
                    text = spec.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = spec.contentColor.copy(alpha = 0.85f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Consistent empty-state card with centered icon badge, guidance text, and optional CTA.
 */
@Composable
fun GramSetuEmptyStateCard(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Default.Info,
    action: GramSetuCardAction? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = GramSetuTheme.spacing
    GramSetuOutlinedCard(modifier = modifier) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Surface(
                shape = CircleShape,
                color = scheme.surfaceContainerHigh,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                GramSetuTonalButton(text = action.label, onClick = action.onClick)
            }
        }
    }
}
