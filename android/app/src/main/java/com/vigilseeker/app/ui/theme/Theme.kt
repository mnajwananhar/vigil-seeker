package com.vigilseeker.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R

/**
 * VIGIL v3.0 — Swiss Hardware Instrument Design System
 * Warm unbleached bone ground, crisp chalk ledger surfaces, 1px warm graphite hairlines,
 * deep iron-black ink, and one locked Signal Vermilion brand accent.
 */
object VigilColors {
    val Ground = Color(0xFFF4F0E6)           // Warm unbleached bone paper
    val Surface = Color(0xFFFDFBF7)          // Crisp chalk ledger plate
    val SurfaceSubtle = Color(0xFFECE6DA)    // Warm pressed paper tint
    val Border = Color(0xFFDDD6C8)           // 1px warm graphite hairline
    val Divider = Color(0xFFE7E1D5)          // Fine internal ledger rule

    val TextPrimary = Color(0xFF111418)      // Deep iron-black ink (>14:1 contrast)
    val TextSecondary = Color(0xFF5A5F66)    // Warm slate (>5.5:1 contrast)
    val TextMuted = Color(0xFF847E74)        // Warm archival taupe

    // Locked Brand Accent: Signal Vermilion
    val Accent = Color(0xFFE03E1A)
    val AccentContainer = Color(0xFFFDECE8)
    val InkButton = Color(0xFF111418)
    val InkButtonText = Color(0xFFFDFBF7)

    // Semantic Risk States (used strictly for risk badges & market telemetry)
    val Safe = Color(0xFF0D7A4E)
    val SafeContainer = Color(0xFFE3F2EB)
    val Caution = Color(0xFFA86100)
    val CautionContainer = Color(0xFFFAF0D7)
    val Danger = Color(0xFFC9242B)
    val DangerContainer = Color(0xFFFCE8E9)

    // Compatibility aliases so ViewModel/components stay cleanly named
    val Emerald = Safe
    val EmeraldContainer = SafeContainer
    val Amber = Caution
    val AmberContainer = CautionContainer
    val Crimson = Danger
    val CrimsonContainer = DangerContainer
}

object VigilFonts {
    val Display = FontFamily(
        Font(R.font.space_grotesk_500, FontWeight.Medium),
        Font(R.font.space_grotesk_600, FontWeight.SemiBold),
        Font(R.font.space_grotesk_700, FontWeight.Bold),
    )
    val Sans = FontFamily(
        Font(R.font.plus_jakarta_400, FontWeight.Normal),
        Font(R.font.plus_jakarta_500, FontWeight.Medium),
        Font(R.font.plus_jakarta_600, FontWeight.SemiBold),
        Font(R.font.plus_jakarta_700, FontWeight.Bold),
    )
    val Mono = FontFamily(
        Font(R.font.ibm_plex_mono_medium, FontWeight.Medium),
        Font(R.font.ibm_plex_mono_semibold, FontWeight.SemiBold),
        Font(R.font.ibm_plex_mono_semibold, FontWeight.Bold),
    )
}

private val VigilLightColorScheme = lightColorScheme(
    primary = VigilColors.Accent,
    onPrimary = VigilColors.Surface,
    primaryContainer = VigilColors.AccentContainer,
    onPrimaryContainer = VigilColors.Accent,
    secondary = VigilColors.InkButton,
    onSecondary = VigilColors.Surface,
    secondaryContainer = VigilColors.SurfaceSubtle,
    onSecondaryContainer = VigilColors.TextPrimary,
    background = VigilColors.Ground,
    onBackground = VigilColors.TextPrimary,
    surface = VigilColors.Surface,
    onSurface = VigilColors.TextPrimary,
    surfaceVariant = VigilColors.SurfaceSubtle,
    onSurfaceVariant = VigilColors.TextSecondary,
    outline = VigilColors.Border,
    outlineVariant = VigilColors.Divider,
    error = VigilColors.Danger,
    onError = VigilColors.Surface,
)

private val VigilTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = VigilFonts.Mono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.0).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = VigilFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = VigilFonts.Sans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = VigilFonts.Sans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = VigilFonts.Mono,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun VigilTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VigilLightColorScheme,
        typography = VigilTypography,
        content = content,
    )
}
