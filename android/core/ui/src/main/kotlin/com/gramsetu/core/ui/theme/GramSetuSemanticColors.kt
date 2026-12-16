package com.gramsetu.core.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Extended semantic and domain-specific color tokens complementing Material 3 ColorScheme.
 * Every foreground/background pair targets >= 4.5:1 WCAG AA contrast for outdoor readability.
 */
@Immutable
data class GramSetuSemanticColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val voiceActive: Color,
    val onVoiceActive: Color,
    val voiceContainer: Color,
    val onVoiceContainer: Color,
    val categoryWater: Color,
    val categorySanitation: Color,
    val categoryRoads: Color,
    val categoryPower: Color,
    val categoryHealth: Color,
    val categoryAuto: Color,
)
