package com.gramsetu.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

internal val GramSetuLightColors: ColorScheme =
    lightColorScheme(
        primary = Color(0xFF0D5C3F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD2F2E2),
        onPrimaryContainer = Color(0xFF062E1F),
        secondary = Color(0xFF8C4A00),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFE0B8),
        onSecondaryContainer = Color(0xFF331900),
        tertiary = Color(0xFF0B57D0),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD0E4FF),
        onTertiaryContainer = Color(0xFF002952),
        background = Color(0xFFF6F8F6),
        onBackground = Color(0xFF141716),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF141716),
        surfaceVariant = Color(0xFFE4EBE7),
        onSurfaceVariant = Color(0xFF35403B),
        surfaceContainerLowest = Color(0xFFFFFFFF),
        surfaceContainerLow = Color(0xFFF1F5F3),
        surfaceContainer = Color(0xFFEAEFED),
        surfaceContainerHigh = Color(0xFFE3E9E6),
        surfaceContainerHighest = Color(0xFFDCE3DF),
        surfaceDim = Color(0xFFD8DFDC),
        surfaceBright = Color(0xFFFFFFFF),
        outline = Color(0xFF6B7671),
        outlineVariant = Color(0xFFC2CBC6),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFADAD8),
        onErrorContainer = Color(0xFF5A0E09),
        scrim = Color(0xFF000000),
    )

internal val DefaultGramSetuSemanticColors =
    GramSetuSemanticColors(
        success = Color(0xFF146C2E),
        onSuccess = Color(0xFFFFFFFF),
        successContainer = Color(0xFFD3F3DC),
        onSuccessContainer = Color(0xFF072E12),
        warning = Color(0xFF8C4A00),
        onWarning = Color(0xFFFFFFFF),
        warningContainer = Color(0xFFFFE8CC),
        onWarningContainer = Color(0xFF331900),
        info = Color(0xFF0B57D0),
        onInfo = Color(0xFFFFFFFF),
        infoContainer = Color(0xFFD8E7FF),
        onInfoContainer = Color(0xFF002952),
        voiceActive = Color(0xFF0D5C3F),
        onVoiceActive = Color(0xFFFFFFFF),
        voiceContainer = Color(0xFFC4EED7),
        onVoiceContainer = Color(0xFF05281A),
        categoryWater = Color(0xFF0B57D0),
        categorySanitation = Color(0xFF0D5C3F),
        categoryRoads = Color(0xFF5C4D3C),
        categoryPower = Color(0xFF8C4A00),
        categoryHealth = Color(0xFFB3261E),
        categoryAuto = Color(0xFF4758B8),
    )

val LocalGramSetuColors = staticCompositionLocalOf { DefaultGramSetuSemanticColors }
