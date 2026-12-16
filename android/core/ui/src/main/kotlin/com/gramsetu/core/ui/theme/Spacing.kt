package com.gramsetu.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing & touch-target scale enforcing >= 48.dp interactive targets for rural accessibility.
 */
object GramSetuSpacing {
    val xxs: Dp = 2.dp
    val xs: Dp = 4.dp
    val sm: Dp = 8.dp
    val md: Dp = 12.dp
    val lg: Dp = 16.dp
    val xl: Dp = 24.dp
    val xxl: Dp = 32.dp
    val screenHorizontal: Dp = 16.dp
    val cardPadding: Dp = 16.dp
    val sectionGap: Dp = 16.dp
    val touchTargetMin: Dp = 48.dp
    val primaryButtonMin: Dp = 56.dp
}

@Immutable
data class GramSetuSpacingTokens(
    val xxs: Dp = GramSetuSpacing.xxs,
    val xs: Dp = GramSetuSpacing.xs,
    val sm: Dp = GramSetuSpacing.sm,
    val md: Dp = GramSetuSpacing.md,
    val lg: Dp = GramSetuSpacing.lg,
    val xl: Dp = GramSetuSpacing.xl,
    val xxl: Dp = GramSetuSpacing.xxl,
    val screenHorizontal: Dp = GramSetuSpacing.screenHorizontal,
    val cardPadding: Dp = GramSetuSpacing.cardPadding,
    val sectionGap: Dp = GramSetuSpacing.sectionGap,
    val touchTargetMin: Dp = GramSetuSpacing.touchTargetMin,
    val primaryButtonMin: Dp = GramSetuSpacing.primaryButtonMin,
)

@Immutable
data class GramSetuElevationTokens(
    val none: Dp = 0.dp,
    val subtle: Dp = 1.dp,
    val card: Dp = 2.dp,
    val stickyBar: Dp = 3.dp,
    val floating: Dp = 6.dp,
)

val LocalGramSetuSpacing = staticCompositionLocalOf { GramSetuSpacingTokens() }
val LocalGramSetuElevation = staticCompositionLocalOf { GramSetuElevationTokens() }
