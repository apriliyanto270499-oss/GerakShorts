package com.gerakshorts.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val StudioBg = Color(0xFF0A0D16)
val StudioSurface = Color(0xFF121826)
val StudioSurfaceVariant = Color(0xFF1B2438)
val StudioBorder = Color(0xFF26334D)
val StudioCyan = Color(0xFF22D3EE)
val StudioPurple = Color(0xFFA855F7)
val StudioYellow = Color(0xFFFACC15)
val StudioGreen = Color(0xFF34D399)
val StudioRed = Color(0xFFFB7185)
val StudioTextPrimary = Color(0xFFF1F5F9)
val StudioTextSecondary = Color(0xFF94A3B8)

private val DarkColorScheme = darkColorScheme(
    primary = StudioCyan,
    onPrimary = Color(0xFF04131E),
    primaryContainer = Color(0xFF0E3A4A),
    onPrimaryContainer = Color(0xFFCCFBF1),
    secondary = StudioPurple,
    onSecondary = Color(0xFF1C0530),
    secondaryContainer = Color(0xFF341857),
    onSecondaryContainer = Color(0xFFF3E8FF),
    tertiary = StudioYellow,
    onTertiary = Color(0xFF1F1600),
    background = StudioBg,
    onBackground = StudioTextPrimary,
    surface = StudioSurface,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioSurfaceVariant,
    onSurfaceVariant = StudioTextSecondary,
    outline = StudioBorder,
    error = StudioRed,
    onError = Color(0xFF29030B)
)

private val StudioTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        color = StudioTextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        color = StudioTextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = StudioTextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        color = StudioTextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        color = StudioTextSecondary
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold
    )
)

@Composable
fun GerakShortsTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = StudioTypography,
        content = content
    )
}
