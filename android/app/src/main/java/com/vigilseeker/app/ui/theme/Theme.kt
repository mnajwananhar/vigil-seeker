package com.vigilseeker.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Obsidian Ledger palette for VIGIL:
 * Matte dark financial-instrument ground with strict semantic signal accents.
 * No decorative purple/neon gradients.
 */
object VigilColors {
    val Ground = Color(0xFF0B0E11)
    val Surface = Color(0xFF141920)
    val SurfaceElevated = Color(0xFF1B222C)
    val Border = Color(0xFF242D3A)
    val TextPrimary = Color(0xFFF2F4F7)
    val TextSecondary = Color(0xFF8C97A8)
    val TextMuted = Color(0xFF5D6778)

    // Strict semantic financial accents
    val Emerald = Color(0xFF10D98D)       // Healthy / Up / Connected / Seeker Verified
    val EmeraldContainer = Color(0xFF0E2920)
    val Amber = Color(0xFFF5A623)         // Moderate Caution
    val AmberContainer = Color(0xFF2C210D)
    val Crimson = Color(0xFFEF4454)       // High / Critical Rug Risk / Down
    val CrimsonContainer = Color(0xFF2F1218)
    val SlateAction = Color(0xFF253041)
}

private val VigilDarkScheme = darkColorScheme(
    primary = VigilColors.Emerald,
    onPrimary = Color(0xFF061A12),
    primaryContainer = VigilColors.EmeraldContainer,
    onPrimaryContainer = VigilColors.Emerald,
    secondary = VigilColors.Amber,
    onSecondary = Color(0xFF1F1503),
    error = VigilColors.Crimson,
    onError = Color(0xFFFFFFFF),
    background = VigilColors.Ground,
    onBackground = VigilColors.TextPrimary,
    surface = VigilColors.Surface,
    onSurface = VigilColors.TextPrimary,
    surfaceVariant = VigilColors.SurfaceElevated,
    onSurfaceVariant = VigilColors.TextSecondary,
    outline = VigilColors.Border,
)

private val VigilTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 19.sp,
        lineHeight = 25.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

@Composable
fun VigilTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VigilDarkScheme,
        typography = VigilTypography,
        content = content,
    )
}
