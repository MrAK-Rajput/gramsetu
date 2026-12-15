package com.gramsetu.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gramsetu.core.ui.R

val GramSetuFontFamily =
    FontFamily(
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.Normal),
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.SemiBold),
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.Bold),
    )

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
        tertiary = Color(0xFF0B57D0),
        onTertiary = Color(0xFFFFFFFF),
        tertiaryContainer = Color(0xFFD0E4FF),
        onTertiaryContainer = Color(0xFF002952),
        background = Color(0xFFF7F9F8),
        onBackground = Color(0xFF141716),
        surface = Color(0xFFFFFFFF),
        onSurface = Color(0xFF141716),
        surfaceVariant = Color(0xFFE7ECE9),
        onSurfaceVariant = Color(0xFF2F3834),
        outline = Color(0xFF6F7974),
        outlineVariant = Color(0xFFC0C9C4),
        error = Color(0xFFB3261E),
        onError = Color(0xFFFFFFFF),
        errorContainer = Color(0xFFFADAD8),
        onErrorContainer = Color(0xFF5A0E09),
    )

private val GramSetuTypography =
    Typography(
        headlineMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
            ),
        titleLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        titleMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Normal,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.Normal,
            ),
        bodySmall =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
            ),
        labelLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.SemiBold,
            ),
        labelMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
    )

val GramSetuShapes =
    Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(28.dp),
    )

object GramSetuSpacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
}

@Composable
fun GramSetuTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = GramSetuLightColors,
        typography = GramSetuTypography,
        shapes = GramSetuShapes,
        content = content,
    )
}
