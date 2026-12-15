package com.gramsetu.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Root light-only high-contrast Material 3 theme for GramSetu.
 * Provides unified color, typography, shape, spacing, elevation, and motion tokens.
 */
@Composable
fun GramSetuTheme(content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    val motionTokens = GramSetuMotionTokens(reduceMotion = reduceMotion)

    CompositionLocalProvider(
        LocalGramSetuColors provides DefaultGramSetuSemanticColors,
        LocalGramSetuSpacing provides GramSetuSpacingTokens(),
        LocalGramSetuElevation provides GramSetuElevationTokens(),
        LocalGramSetuMotion provides motionTokens,
    ) {
        MaterialTheme(
            colorScheme = GramSetuLightColors,
            typography = GramSetuTypography,
            shapes = GramSetuShapes,
            content = content,
        )
    }
}

object GramSetuTheme {
    val colors: GramSetuSemanticColors
        @Composable
        @ReadOnlyComposable
        get() = LocalGramSetuColors.current

    val spacing: GramSetuSpacingTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalGramSetuSpacing.current

    val elevation: GramSetuElevationTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalGramSetuElevation.current

    val motion: GramSetuMotionTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalGramSetuMotion.current
}
