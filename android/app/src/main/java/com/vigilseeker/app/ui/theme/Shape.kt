package com.vigilseeker.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.dp

object VigilRadius {
    val xs = 7.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val sheet = 24.dp
    val full = 999.dp
}

val VigilShapes = Shapes(
    extraSmall = RoundedCornerShape(VigilRadius.xs),
    small = RoundedCornerShape(VigilRadius.sm),
    medium = RoundedCornerShape(VigilRadius.md),
    large = RoundedCornerShape(VigilRadius.lg),
    extraLarge = RoundedCornerShape(VigilRadius.sheet),
)
