package com.gramsetu.core.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * High-contrast accessible palette (>= 4.5:1 text contrast) for rural outdoor readability.
 */
private val GramSetuLightColors =
    lightColorScheme(
        primary = Color(0xFF0D5C3F),
        onPrimary = Color(0xFFFFFFFF),
        primaryContainer = Color(0xFFD2F2E2),
        onPrimaryContainer = Color(0xFF062E1F),
        secondary = Color(0xFF8C4A00),
        onSecondary = Color(0xFFFFFFFF),
        secondaryContainer = Color(0xFFFFE0B8),
        onSecondaryContainer = Color(0xFF331900),
        background = Color(0xFFFAFAFA),
        onBackground = Color(0xFF141716),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF141716),
        surfaceVariant = Color(0xFFE7ECE9),
        onSurfaceVariant = Color(0xFF2F3834),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
    )

private val GramSetuTypography =
    Typography(
        headlineMedium =
            TextStyle(
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
            ),
        titleLarge =
            TextStyle(
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        bodyLarge =
            TextStyle(
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Normal,
            ),
        labelLarge =
            TextStyle(
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
            ),
    )

@Composable
fun GramSetuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GramSetuLightColors,
        typography = GramSetuTypography,
        content = content,
    )
}
