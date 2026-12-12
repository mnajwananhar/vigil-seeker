package com.vigilseeker.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Precision optical-aperture launch splash (~1.15s total).
 * Viewfinder brackets snap into focus, calibration ring sweeps cleanly, the Aperture-V
 * emblem locks with a subtle haptic tick, and the overlay lifts into live Markets.
 */
@Composable
fun VigilSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bracketExpand = remember { Animatable(0.85f) }     // 0.85f = wide aperture -> 0f = focus lock
    val ringSweep = remember { Animatable(0f) }          // 0f -> 360f precision calibration arc
    val markScale = remember { Animatable(0.84f) }       // seamless scale-up from Android launch icon
    val markAlpha = remember { Animatable(0.35f) }
    val titleProgress = remember { Animatable(0f) }      // 0f -> 1f lift & fade
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        // Phase 1: Aperture brackets snap inward + calibration ring sweeps
        launch {
            bracketExpand.animateTo(
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = 0.72f,
                    stiffness = 320f,
                ),
            )
        }
        launch {
            ringSweep.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing),
            )
        }
        delay(120L)

        // Phase 2: Emblem locks in center with subtle haptic micro-tick
        launch {
            markAlpha.animateTo(1f, animationSpec = tween(240))
        }
        launch {
            markScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = 360f,
                ),
            )
        }
        delay(140L)
        HapticEngine.pulseTick(context)

        // Phase 3: Wordmark lifts cleanly into place
        launch {
            titleProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            )
        }
        delay(560L)

        // Phase 4: Clean optical lift-out into Markets
        launch {
            exitScale.animateTo(1.045f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        }
        exitAlpha.animateTo(0f, animationSpec = tween(260, easing = FastOutSlowInEasing))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(exitAlpha.value)
            .background(VigilPalette.Canvas)
            .graphicsLayer {
                scaleX = exitScale.value
                scaleY = exitScale.value
            },
        contentAlignment = Alignment.Center,
    ) {
        // Subtle warm vermilion optical vignette
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VigilPalette.Volt.copy(alpha = 0.085f),
                        VigilPalette.Volt.copy(alpha = 0.015f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.44f),
                    radius = size.width * 0.65f,
                ),
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(152.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val ringR = size.minDimension * 0.37f

                    // Fine concentric calibration ticks
                    for (i in 0 until 24) {
                        val deg = i * 15.0
                        if (deg > ringSweep.value) continue
                        val rad = (deg - 90.0) * PI / 180.0
                        val major = i % 6 == 0
                        val r0 = ringR + (if (major) 3.dp.toPx() else 5.dp.toPx())
                        val r1 = ringR + 9.dp.toPx()
                        drawLine(
                            color = if (major) VigilPalette.Volt.copy(alpha = 0.72f) else VigilPalette.BorderSubtle,
                            start = Offset(cx + (cos(rad) * r0).toFloat(), cy + (sin(rad) * r0).toFloat()),
                            end = Offset(cx + (cos(rad) * r1).toFloat(), cy + (sin(rad) * r1).toFloat()),
                            strokeWidth = if (major) 1.6.dp.toPx() else 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    // Sweeping calibration arc
                    drawArc(
                        color = VigilPalette.Volt.copy(alpha = 0.28f),
                        startAngle = -90f,
                        sweepAngle = ringSweep.value,
                        useCenter = false,
                        topLeft = Offset(cx - ringR, cy - ringR),
                        size = Size(ringR * 2f, ringR * 2f),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                    )

                    // Four optical viewfinder brackets snapping inward
                    val halfBox = size.minDimension * (0.31f + bracketExpand.value * 0.16f)
                    val len = 18.dp.toPx()
                    val stroke = 2.6.dp.toPx()
                    val bracketAlpha = (1f - bracketExpand.value * 0.6f).coerceIn(0.25f, 1f)
                    val c = VigilPalette.Volt.copy(alpha = bracketAlpha)
                    val l = cx - halfBox
                    val r = cx + halfBox
                    val t = cy - halfBox
                    val b = cy + halfBox

                    val segs = listOf(
                        Offset(l, t) to Offset(l + len, t),
                        Offset(l, t) to Offset(l, t + len),
                        Offset(r, t) to Offset(r - len, t),
                        Offset(r, t) to Offset(r, t + len),
                        Offset(l, b) to Offset(l + len, b),
                        Offset(l, b) to Offset(l, b - len),
                        Offset(r, b) to Offset(r - len, b),
                        Offset(r, b) to Offset(r, b - len),
                    )
                    segs.forEach { (s, e) -> drawLine(c, s, e, stroke, StrokeCap.Square) }
                }

                // Center pure faceted Aperture-V chevron (no duplicate inner corner brackets!)
                Canvas(
                    modifier = Modifier
                        .size(72.dp)
                        .graphicsLayer {
                            alpha = markAlpha.value
                            scaleX = markScale.value
                            scaleY = markScale.value
                        },
                ) {
                    val w = size.width
                    val h = size.height
                    val leftBlade = Path().apply {
                        moveTo(w * 0.14f, h * 0.16f)
                        lineTo(w * 0.46f, h * 0.46f)
                        lineTo(w * 0.46f, h * 0.88f)
                        close()
                    }
                    val rightBlade = Path().apply {
                        moveTo(w * 0.86f, h * 0.16f)
                        lineTo(w * 0.54f, h * 0.46f)
                        lineTo(w * 0.54f, h * 0.88f)
                        close()
                    }
                    drawPath(leftBlade, color = VigilPalette.Volt)
                    drawPath(rightBlade, color = VigilPalette.Volt.copy(alpha = 0.86f))
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    alpha = titleProgress.value
                    translationY = (1f - titleProgress.value) * 14.dp.toPx()
                },
            ) {
                Text(
                    text = "VIGIL",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = (4.5f - titleProgress.value * 1.6f).sp,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "KNOW BEFORE YOU TAP",
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Mono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp,
                    letterSpacing = 2.0.sp,
                )
            }
        }
    }
}
