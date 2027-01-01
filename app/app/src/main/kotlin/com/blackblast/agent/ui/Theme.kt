package com.blackblast.agent.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

private val Cream = Color(0xFFFDF6EC)
private val CreamCard = Color(0xFFFFFFFF)
private val Sand = Color(0xFFF3E4CB)
private val Orange = Color(0xFFE8862E)
private val OrangeDark = Color(0xFFB45F14)
private val Ink = Color(0xFF3B2A1A)
private val InkSoft = Color(0xFF6B4F2E)

private val LightScheme = lightColorScheme(
    primary = Orange,
    onPrimary = Color.White,
    primaryContainer = Sand,
    onPrimaryContainer = Ink,
    secondary = OrangeDark,
    background = Cream,
    onBackground = Ink,
    surface = CreamCard,
    onSurface = Ink,
    surfaceVariant = Sand,
    onSurfaceVariant = InkSoft,
    outline = Color(0xFFD9C3A3),
    error = Color(0xFFB3261E),
)

private val DarkScheme = darkColorScheme(
    primary = Color(0xFFF2A65A),
    onPrimary = Color(0xFF2A1B0D),
    primaryContainer = Color(0xFF4A3420),
    onPrimaryContainer = Color(0xFFF6E7D2),
    secondary = Color(0xFFE8B077),
    background = Color(0xFF17130E),
    onBackground = Color(0xFFF2E8DA),
    surface = Color(0xFF221B13),
    onSurface = Color(0xFFF2E8DA),
    surfaceVariant = Color(0xFF3A2E1F),
    onSurfaceVariant = Color(0xFFCBB594),
    outline = Color(0xFF6E5B41),
    error = Color(0xFFF2B8B5),
)

private val AppTypography = Typography(
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 26.sp, lineHeight = 34.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp),
)

/** App theme: warm cream + orange, light and dark, following the system by default. */
@Composable
fun BlackBlastTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkScheme else LightScheme,
        typography = AppTypography,
        content = content,
    )
}
