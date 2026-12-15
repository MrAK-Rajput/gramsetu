package com.gramsetu.core.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gramsetu.core.ui.R
import com.gramsetu.core.ui.theme.GramSetuPillShape
import com.gramsetu.core.ui.theme.GramSetuTheme
import java.util.Locale

/**
 * Semantic status pill with optional leading icon and high-contrast container colors.
 */
@Composable
fun GramSetuStatusPill(
    text: String,
    modifier: Modifier = Modifier,
    tone: GramSetuTone = GramSetuTone.NEUTRAL,
    icon: ImageVector? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = GramSetuTheme.colors
    val (bgColor, fgColor) =
        when (tone) {
            GramSetuTone.NEUTRAL -> scheme.surfaceContainerHigh to scheme.onSurfaceVariant
            GramSetuTone.SUCCESS -> semantic.successContainer to semantic.onSuccessContainer
            GramSetuTone.WARNING -> semantic.warningContainer to semantic.onWarningContainer
            GramSetuTone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
            GramSetuTone.INFO -> semantic.infoContainer to semantic.onInfoContainer
        }

    Surface(
        color = bgColor,
        shape = GramSetuPillShape,
        modifier = modifier.semantics { contentDescription = text },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = text,
                color = fgColor,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Category pill displaying a dedicated civic category icon and localized label.
 */
@Composable
fun GramSetuCategoryBadge(
    categoryKey: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    val tint = categoryColorForKey(categoryKey)
    Surface(
        color = tint.copy(alpha = 0.12f),
        shape = MaterialTheme.shapes.extraSmall,
        modifier = modifier.semantics { contentDescription = label },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(id = categoryDrawableForKey(categoryKey)),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                color = tint,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Maps civic category keys to dedicated vector drawables in `:core:ui`.
 */
@DrawableRes
fun categoryDrawableForKey(key: String): Int =
    when (key.trim().lowercase(Locale.US)) {
        "water" -> R.drawable.ic_cat_water
        "sanitation" -> R.drawable.ic_cat_sanitation
        "roads" -> R.drawable.ic_cat_roads
        "electricity" -> R.drawable.ic_cat_electricity
        "health" -> R.drawable.ic_cat_health
        "gram_sabha" -> R.drawable.ic_campaign
        "auto" -> R.drawable.ic_cat_auto
        else -> R.drawable.ic_grievance_file
    }

@Composable
fun categoryColorForKey(key: String): Color {
    val semantic = GramSetuTheme.colors
    return when (key.trim().lowercase(Locale.US)) {
        "water" -> semantic.categoryWater
        "sanitation" -> semantic.categorySanitation
        "roads" -> semantic.categoryRoads
        "electricity" -> semantic.categoryPower
        "health" -> semantic.categoryHealth
        "auto" -> semantic.categoryAuto
        else -> MaterialTheme.colorScheme.primary
    }
}

/**
 * Circular avatar badge rendering 1-2 character initials for shared household profiles and directory entries.
 */
@Composable
fun GramSetuAvatar(
    displayName: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    isActive: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val bgColor = if (isActive) scheme.primary else scheme.primaryContainer
    val fgColor = if (isActive) scheme.onPrimary else scheme.onPrimaryContainer
    val initials =
        displayName
            .trim()
            .split(' ')
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { token -> token.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifEmpty { "G" }

    Surface(
        shape = CircleShape,
        color = bgColor,
        modifier = modifier.size(size),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = initials,
                color = fgColor,
                style = MaterialTheme.typography.titleMedium,
            )
        }
    }
}

/**
 * Vertical timeline node row with dot + connecting track for grievance & inspection history.
 */
@Composable
fun GramSetuTimelineItem(
    title: String,
    timestamp: String,
    modifier: Modifier = Modifier,
    note: String? = null,
    style: GramSetuTimelineStyle = GramSetuTimelineStyle(),
) {
    val scheme = MaterialTheme.colorScheme
    val spacing = GramSetuTheme.spacing
    val dotColor = if (style.isHighlighted) scheme.primary else scheme.outline

    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(18.dp).fillMaxHeight(),
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(modifier = Modifier.size(10.dp).background(dotColor, CircleShape))
            if (!style.isLast) {
                Box(
                    modifier =
                        Modifier
                            .width(2.dp)
                            .weight(1f)
                            .padding(top = 4.dp)
                            .background(scheme.outlineVariant),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f).padding(bottom = if (style.isLast) 0.dp else spacing.md),
            verticalArrangement = Arrangement.spacedBy(spacing.xxs),
        ) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
            Text(text = timestamp, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
            if (!note.isNullOrBlank()) {
                Text(text = note, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface)
            }
        }
    }
}
