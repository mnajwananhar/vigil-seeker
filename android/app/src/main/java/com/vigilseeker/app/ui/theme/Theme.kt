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
 * VIGIL v4.1 — Luminous Liquid-Glass Native Finance Design System
 * Soft atmospheric studio mesh ground, frosted translucent glass plates with
 * specular light rims, floating glass navigation dock, razor editorial underline tabs,
 * deep obsidian ink, one locked Cobalt brand accent (#0052FF), and semantic market colors.
 */
object VigilColors {
    // Atmospheric Pearl-Glacier Canvas & Liquid Glass Surfaces
    val Ground = Color(0xFFF2F6FC)           // Cool pearl-ice studio base
    val MeshCobalt = Color(0xFFCCE0FF)       // Soft cobalt atmospheric mist
    val MeshMint = Color(0xFFD1F3E8)         // Whisper glacier-mint mist
    val MeshLavender = Color(0xFFE0E8FF)     // Subtle periwinkle dock mist

    val Surface = Color(0xFFFFFFFF)
    val GlassTop = Color(0xDEFFFFFF)         // 87% specular top-left glass
    val GlassBottom = Color(0xA8FFFFFF)      // 66% translucent lower glass
    val GlassBorderLight = Color(0xF5FFFFFF) // Bright glass light catch rim
    val GlassBorderShade = Color(0x260F172A) // Subtle slate edge depth
    val SurfaceSubtle = Color(0xB8EEF3FA)    // Frosted translucent inset pill
    val SurfaceMuted = Color(0xFFE2E8F2)     // Quiet inactive track
    val Border = Color(0xFFDDE5F0)           // Soft glass hairline
    val Divider = Color(0x140F172A)          // Crisp translucent hairline divider

    val TextPrimary = Color(0xFF0A0B0D)      // Deep obsidian ink (>17:1 contrast)
    val TextSecondary = Color(0xFF525A69)    // Cool slate (>6.5:1 contrast)
    val TextMuted = Color(0xFF7D8696)        // Quiet secondary caption

    // Locked Brand Accent: Flagship Cobalt
    val Accent = Color(0xFF0052FF)
    val AccentDeep = Color(0xFF003FD1)
    val AccentContainer = Color(0x200052FF)  // Translucent cobalt glass tint
    val InkButton = Color(0xFF0D1117)
    val InkButtonText = Color(0xFFFFFFFF)

    // Physical Hardware Pass Card (Seeker Pass only)
    val HardwareTop = Color(0xFF151821)
    val HardwareBottom = Color(0xFF0B0D12)
    val HardwareBorder = Color(0xFF282E3D)
    val HardwareGuardianTop = Color(0xFF0E1D19)
    val HardwareGuardianBottom = Color(0xFF081210)
    val HardwareGuardianBorder = Color(0xFF1E4D3E)

    // Semantic Market & Risk States (translucent tints over glass!)
    val Safe = Color(0xFF009B4D)
    val SafeContainer = Color(0x2200A854)
    val Caution = Color(0xFFC86A00)
    val CautionContainer = Color(0x26F59E0B)
    val Danger = Color(0xFFD91944)
    val DangerContainer = Color(0x20E11D48)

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
