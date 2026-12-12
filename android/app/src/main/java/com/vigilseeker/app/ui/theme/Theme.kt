package com.vigilseeker.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val VigilDarkColorScheme = darkColorScheme(
    primary = VigilPalette.Volt,
    onPrimary = VigilPalette.OnVolt,
    primaryContainer = VigilPalette.VoltContainer,
    onPrimaryContainer = VigilPalette.Volt,
    secondary = VigilPalette.Safe,
    onSecondary = VigilPalette.OnVolt,
    secondaryContainer = VigilPalette.SafeSurface,
    onSecondaryContainer = VigilPalette.Safe,
    tertiary = VigilPalette.Caution,
    onTertiary = VigilPalette.OnVolt,
    background = VigilPalette.Canvas,
    onBackground = VigilPalette.InkPrimary,
    surface = VigilPalette.Canvas,
    onSurface = VigilPalette.InkPrimary,
    surfaceVariant = VigilPalette.SurfaceMid,
    onSurfaceVariant = VigilPalette.InkSecondary,
    surfaceContainerLowest = VigilPalette.Canvas,
    surfaceContainerLow = VigilPalette.SurfaceLow,
    surfaceContainer = VigilPalette.SurfaceMid,
    surfaceContainerHigh = VigilPalette.SurfaceHigh,
    surfaceContainerHighest = VigilPalette.SurfaceElevated,
    outline = VigilPalette.BorderSubtle,
    outlineVariant = VigilPalette.Hairline,
    error = VigilPalette.Danger,
    onError = VigilPalette.OnVolt,
    errorContainer = VigilPalette.DangerSurface,
    onErrorContainer = VigilPalette.Danger,
)

@Composable
fun VigilTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VigilDarkColorScheme,
        typography = VigilTypography,
        shapes = VigilShapes,
        content = content,
    )
}
