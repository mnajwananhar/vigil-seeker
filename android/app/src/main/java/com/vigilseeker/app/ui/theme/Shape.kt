package com.vigilseeker.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object VigilRadius {
    val xs = 8.dp
    val sm = 12.dp
    val md = 18.dp
    val lg = 24.dp
    val sheet = 28.dp
    val full = 999.dp
}

val VigilShapes = Shapes(
    extraSmall = RoundedCornerShape(VigilRadius.xs),
    small = RoundedCornerShape(VigilRadius.sm),
    medium = RoundedCornerShape(VigilRadius.md),
    large = RoundedCornerShape(VigilRadius.lg),
    extraLarge = RoundedCornerShape(VigilRadius.sheet),
)
