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
 * VIGIL v4.0 — Native Flagship Finance Design System
 * Pure crisp white canvas, soft cool-neutral pill controls, razor-thin hairlines,
 * deep obsidian ink, one locked Cobalt brand accent (#0052FF), and true semantic
 * market/risk colors strictly reserved for charts and risk scoring.
 */
object VigilColors {
    val Ground = Color(0xFFFFFFFF)           // Pure crisp white canvas
    val Surface = Color(0xFFFFFFFF)          // Full-bleed white surface
    val SurfaceSubtle = Color(0xFFF3F4F6)    // Soft cool-neutral input/pill fill
    val SurfaceMuted = Color(0xFFE8EAEE)     // Segmented control track
    val Border = Color(0xFFE5E7EB)           // Crisp hairline outline
    val Divider = Color(0xFFEDF0F3)          // Ultra-thin edge-to-edge list divider

    val TextPrimary = Color(0xFF0A0B0D)      // Deep obsidian ink (>18:1 contrast)
    val TextSecondary = Color(0xFF5B616E)    // Neutral slate (>6:1 contrast)
    val TextMuted = Color(0xFF8A919E)        // Quiet secondary caption

    // Locked Brand Accent: Flagship Cobalt
    val Accent = Color(0xFF0052FF)
    val AccentContainer = Color(0xFFEBF2FF)
    val InkButton = Color(0xFF0A0B0D)
    val InkButtonText = Color(0xFFFFFFFF)

    // Physical Hardware Pass Card (Seeker Pass only)
    val HardwareTop = Color(0xFF151821)
    val HardwareBottom = Color(0xFF0B0D12)
    val HardwareBorder = Color(0xFF282E3D)
    val HardwareGuardianTop = Color(0xFF0E1D19)
    val HardwareGuardianBottom = Color(0xFF081210)
    val HardwareGuardianBorder = Color(0xFF1E4D3E)

    // Semantic Market & Risk States
    val Safe = Color(0xFF00A854)
    val SafeContainer = Color(0xFFE8F7EE)
    val Caution = Color(0xFFD97706)
    val CautionContainer = Color(0xFFFEF3C7)
    val Danger = Color(0xFFE11D48)
    val DangerContainer = Color(0xFFFFE4E6)

    // Compatibility aliases
    val Emerald = Safe
    val EmeraldContainer = SafeContainer
    val Amber = Caution
    val AmberContainer = CautionContainer
    val Crimson = Danger
    val CrimsonContainer = DangerContainer
}

object VigilFonts {
    val Display = FontFamily(
        Font(R.font.plus_jakarta_500, FontWeight.Medium),
        Font(R.font.plus_jakarta_600, FontWeight.SemiBold),
        Font(R.font.plus_jakarta_700, FontWeight.Bold),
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
    onPrimary = Color.White,
    primaryContainer = VigilColors.AccentContainer,
    onPrimaryContainer = VigilColors.Accent,
    secondary = VigilColors.InkButton,
    onSecondary = Color.White,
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
    onError = Color.White,
)

private val VigilTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.1).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp,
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
        fontSize = 15.sp,
        lineHeight = 20.sp,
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
        fontFamily = VigilFonts.Sans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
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
