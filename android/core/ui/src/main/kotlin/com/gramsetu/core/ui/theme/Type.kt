package com.gramsetu.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.gramsetu.core.ui.R

/**
 * Bundled Devanagari + Latin subset font ensuring consistent offline Hindi & English rendering.
 */
val GramSetuFontFamily =
    FontFamily(
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.Normal),
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.Medium),
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.SemiBold),
        Font(resId = R.font.noto_sans_devanagari_subset, weight = FontWeight.Bold),
    )

private val DevanagariPlatformStyle = PlatformTextStyle(includeFontPadding = true)

internal val GramSetuTypography =
    Typography(
        displaySmall =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 32.sp,
                lineHeight = 40.sp,
                fontWeight = FontWeight.Bold,
                platformStyle = DevanagariPlatformStyle,
            ),
        headlineLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 28.sp,
                lineHeight = 36.sp,
                fontWeight = FontWeight.Bold,
                platformStyle = DevanagariPlatformStyle,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                fontWeight = FontWeight.Bold,
                platformStyle = DevanagariPlatformStyle,
            ),
        headlineSmall =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 21.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = DevanagariPlatformStyle,
            ),
        titleLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 20.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = DevanagariPlatformStyle,
            ),
        titleMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 17.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = DevanagariPlatformStyle,
            ),
        titleSmall =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = DevanagariPlatformStyle,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Normal,
                platformStyle = DevanagariPlatformStyle,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Normal,
                platformStyle = DevanagariPlatformStyle,
            ),
        bodySmall =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Normal,
                platformStyle = DevanagariPlatformStyle,
            ),
        labelLarge =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = DevanagariPlatformStyle,
            ),
        labelMedium =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = DevanagariPlatformStyle,
            ),
        labelSmall =
            TextStyle(
                fontFamily = GramSetuFontFamily,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.Medium,
                platformStyle = DevanagariPlatformStyle,
            ),
    )
