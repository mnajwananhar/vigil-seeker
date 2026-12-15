package com.vigilseeker.app.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * VIGIL Locked Brand Identity: Warm Matte Carbon + Signal Vermilion
 *
 * Grounded in 35 full-res flagship teardowns + 1,598-screen empirical corpus:
 * - Single warm grey family (zero cool blue-grey mixing)
 * - Stepped borderless tonal elevation (#0B0A09 -> #141311 -> #1C1A18 -> #252320 -> #302D29)
 * - Single locked brand accent: Signal Vermilion (#FF6A2B, <=10% screen coverage, 6.92:1 on Canvas)
 * - 100% WCAG AA verified foreground & interactive border contrast
 */
object VigilPalette {
    // Warm Matte Carbon OLED Ground & Borderless Tonal Elevation Ladder
    val Canvas = Color(0xFF0B0A09)
    val CanvasWarmTop = Color(0xFF171210)     // Subtle matte espresso-carbon crown (zero orange banding)
    val CanvasWarmMid = Color(0xFF100E0C)     // Clean dithered transition into OLED ground
    val SurfaceLow = Color(0xE6161311)        // Translucent matte carbon absorbing subtle warm wash
    val SurfaceMid = Color(0xF01E1B18)
    val SurfaceHigh = Color(0xFF272420)
    val SurfaceElevated = Color(0xFF322E2A)

    // Warm Carbon Hairlines & Interactive Outlines (used sparingly)
    val Hairline = Color(0xFF262421)
    val BorderSubtle = Color(0xFF35322E)
    val BorderInteractive = Color(0xFF686259) // 3.15:1 on SurfaceLow (WCAG 1.4.11 PASS)

    // Locked Single Brand Accent — Signal Vermilion (#FF6A2B)
    val Volt = Color(0xFFFF6A2B)              // 6.92:1 on Canvas (WCAG AA PASS)
    val VoltDim = Color(0xFFD9531A)
    val VoltContainer = Color(0xFF2B150D)     // 6.04:1 Volt-on-Container (WCAG AA PASS)
    val VoltGlow = Color(0x24FF6A2B)          // 14% subtle atmospheric sheen
    val OnVolt = Color(0xFF0B0A09)            // 6.92:1 on Volt (WCAG AA PASS)

    // Primary Action Aliases (Signal Vermilion Brand Signature)
    val ActionPrimary = Volt
    val OnActionPrimary = OnVolt

    // Warm Porcelain Ink Ladder (100% WCAG AA/AAA PASS)
    val InkPrimary = Color(0xFFF5F2EB)        // 17.69:1 on Canvas (AAA PASS)
    val InkSecondary = Color(0xFFA8A298)      // 6.85:1 on SurfaceMid (AA PASS)
    val InkMuted = Color(0xFF948E84)          // 4.82:1 on SurfaceHigh (AA PASS)

    // Semantic Financial & Safety Signals (never used as brand decoration)
    val Safe = Color(0xFF2DD48F)              // 8.58:1 on SafeSurface (AAA PASS)
    val SafeSurface = Color(0xFF0E231A)
    val SafeDiffTint = Color(0x1A2DD48F)      // 10% subtle positive wash
    val Caution = Color(0xFFF5B731)           // 9.06:1 on CautionSurface (AAA PASS)
    val CautionSurface = Color(0xFF281F0B)
    val CautionDiffTint = Color(0x1AF5B731)
    val Danger = Color(0xFFF25C69)            // 5.42:1 on DangerSurface (AA PASS)
    val DangerSurface = Color(0xFF2B1216)
    val DangerDiffTint = Color(0x1FF25C69)    // 12% subtle danger wash
}
