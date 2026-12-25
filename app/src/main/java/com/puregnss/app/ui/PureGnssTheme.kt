package com.puregnss.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object PurePalette {
    val Black = Color(0xFF000000)
    val Hairline = Color(0xFF1E1E1E)
    val SubtleBorder = Color(0xFF2D2D2D)
    val TextPrimary = Color(0xFFF3F3F3)
    val TextSecondary = Color(0xFF8E8E8E)
    val TextMuted = Color(0xFF636363)
    val Green = Color(0xFF4ADE80)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFF87171)
    val Blue = Color(0xFF60A5FA)
}

private val PureDarkColorScheme = darkColorScheme(
    primary = PurePalette.TextPrimary,
    onPrimary = PurePalette.Black,
    secondary = PurePalette.Green,
    onSecondary = PurePalette.Black,
    background = PurePalette.Black,
    onBackground = PurePalette.TextPrimary,
    surface = PurePalette.Black,
    onSurface = PurePalette.TextPrimary,
    surfaceVariant = PurePalette.Black,
    onSurfaceVariant = PurePalette.TextSecondary,
    outline = PurePalette.SubtleBorder,
    outlineVariant = PurePalette.Hairline
)

private val PureTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 62.sp,
        letterSpacing = (-1.5).sp,
        fontFeatureSettings = "tnum",
        color = PurePalette.TextPrimary
    ),
    displayMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Light,
        fontSize = 48.sp,
        letterSpacing = (-1.0).sp,
        fontFeatureSettings = "tnum",
        color = PurePalette.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        letterSpacing = 0.2.sp,
        color = PurePalette.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        fontFeatureSettings = "tnum",
        color = PurePalette.TextPrimary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.0.sp,
        color = PurePalette.TextSecondary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 11.sp,
        fontFeatureSettings = "tnum",
        color = PurePalette.TextMuted
    )
)

@Composable
fun PureGnssTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PureDarkColorScheme,
        typography = PureTypography,
        content = content
    )
}
