package com.vigilseeker.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R

/**
 * VIGIL Typography Architecture (Form-Resonant with Vex Squircle-Aperture Brand):
 * - Display & Focal Numerals: Sora (geometric superellipse/squircle counters matching Vex 1:1)
 * - UI & Body: Plus Jakarta Sans (clean, crisp humanist geometric for high mobile legibility)
 * - Addresses & Hashes: JetBrains Mono (tabular precision for Solana Base58 & telemetry)
 *
 * 6-Tier Modular Type Scale (eliminating monotonous 12-14sp clustering):
 * - Tier 1 Hero Metric:   42-46sp ExtraBold (-1.4sp tracking, tnum)
 * - Tier 2 Screen Title:  28-30sp ExtraBold/Bold (-0.7sp tracking)
 * - Tier 3 Card/Asset:    16-18sp Bold/SemiBold (-0.25sp tracking)
 * - Tier 4 Body/CTA:      14-15sp Regular/Medium/Bold
 * - Tier 5 Micro Meta:    11.5-12sp Medium (muted ink)
 * - Tier 6 Section Overline: 10.5sp Bold UPPERCASE (+1.0sp wide tracking)
 */
object VigilFonts {
    val Display = FontFamily(
        Font(R.font.sora_500, FontWeight.Medium),
        Font(R.font.sora_600, FontWeight.SemiBold),
        Font(R.font.sora_700, FontWeight.Bold),
        Font(R.font.sora_800, FontWeight.ExtraBold),
    )

    val Body = FontFamily(
        Font(R.font.plus_jakarta_400, FontWeight.Normal),
        Font(R.font.plus_jakarta_500, FontWeight.Medium),
        Font(R.font.plus_jakarta_600, FontWeight.SemiBold),
        Font(R.font.plus_jakarta_700, FontWeight.Bold),
    )

    val Mono = FontFamily(
        Font(R.font.jetbrains_mono_500, FontWeight.Medium),
        Font(R.font.jetbrains_mono_600, FontWeight.SemiBold),
    )
}

object VigilType {
    val overline = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 1.05.sp,
    )

    val heroWhole = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.4).sp,
        fontFeatureSettings = "tnum",
    )

    val heroDecimal = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum",
    )

    val rowFigure = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 16.5.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    )
}

val VigilTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 44.sp,
        lineHeight = 48.sp,
        letterSpacing = (-1.4).sp,
        fontFeatureSettings = "tnum",
    ),
    displayMedium = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 40.sp,
        letterSpacing = (-1.0).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineLarge = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 30.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.75).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.5).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.5.sp,
        lineHeight = 19.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = VigilFonts.Display,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontFeatureSettings = "tnum",
    ),
    labelSmall = TextStyle(
        fontFamily = VigilFonts.Body,
        fontWeight = FontWeight.Bold,
        fontSize = 10.5.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.85.sp,
    ),
)
