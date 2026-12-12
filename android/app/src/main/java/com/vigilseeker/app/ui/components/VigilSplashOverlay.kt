package com.vigilseeker.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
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

private val VigilEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Deliberate precision optical-aperture launch splash (~1.5s total; honors system reduced motion).
 * Warm Matte Carbon ground + Signal Vermilion viewfinder brackets, 3-beat mechanical aperture lock-in,
 * and a clear hold so the VIGIL mark registers cleanly after Android's launcher transition finishes.
 */
@Composable
fun VigilSplashOverlay(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val reduceMotion = remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }

    val bracketExpand = remember { Animatable(if (reduceMotion) 0f else 0.78f) }
    val ringSweep = remember { Animatable(if (reduceMotion) 360f else 0f) }
    val markScale = remember { Animatable(if (reduceMotion) 1f else 0.84f) }
    val markAlpha = remember { Animatable(if (reduceMotion) 1f else 0.0f) }
    val titleProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            delay(550L)
            onFinished()
            return@LaunchedEffect
        }
        // Let Android's window launch transition finish before starting aperture choreography
        delay(140L)
        launch {
            bracketExpand.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.76f, stiffness = 300f),
            )
        }
        launch {
            ringSweep.animateTo(
                targetValue = 360f,
                animationSpec = tween(durationMillis = 560, easing = VigilEaseOut),
            )
        }
        delay(180L)
        launch { markAlpha.animateTo(1f, tween(280, easing = VigilEaseOut)) }
        launch {
            markScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 340f),
            )
        }
        // 3-beat mechanical camera-aperture haptic cadence as emblem locks into center
        HapticEngine.pulseApertureLock(context)
        delay(220L)
        launch { titleProgress.animateTo(1f, tween(300, easing = VigilEaseOut)) }
        // Hold logo & VIGIL wordmark cleanly on screen so user actually sees the brand mark
        delay(680L)
        launch { exitScale.animateTo(1.04f, tween(240, easing = VigilEaseOut)) }
        exitAlpha.animateTo(0f, tween(240, easing = VigilEaseOut))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(exitAlpha.value)
            .background(VigilPalette.Canvas),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VigilPalette.Volt.copy(alpha = 0.08f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.45f),
                    radius = size.width * 0.62f,
                ),
            )
        }

        Column(
            modifier = Modifier.graphicsLayer {
                scaleX = exitScale.value
                scaleY = exitScale.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(144.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val ringR = size.minDimension * 0.37f

                    for (i in 0 until 24) {
                        val deg = i * 15.0
                        if (deg > ringSweep.value) continue
                        val rad = (deg - 90.0) * PI / 180.0
                        val major = i % 6 == 0
                        val r0 = ringR + (if (major) 3.dp.toPx() else 5.dp.toPx())
                        val r1 = ringR + 8.5.dp.toPx()
                        drawLine(
                            color = if (major) VigilPalette.Volt.copy(alpha = 0.72f) else VigilPalette.BorderSubtle,
                            start = Offset(cx + (cos(rad) * r0).toFloat(), cy + (sin(rad) * r0).toFloat()),
                            end = Offset(cx + (cos(rad) * r1).toFloat(), cy + (sin(rad) * r1).toFloat()),
                            strokeWidth = if (major) 1.5.dp.toPx() else 1.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }

                    drawArc(
                        color = VigilPalette.Volt.copy(alpha = 0.28f),
                        startAngle = -90f,
                        sweepAngle = ringSweep.value,
                        useCenter = false,
                        topLeft = Offset(cx - ringR, cy - ringR),
                        size = Size(ringR * 2f, ringR * 2f),
                        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round),
                    )

                    val halfBox = size.minDimension * (0.31f + bracketExpand.value * 0.14f)
                    val len = 17.dp.toPx()
                    val stroke = 2.4.dp.toPx()
                    val c = VigilPalette.Volt.copy(alpha = (1f - bracketExpand.value * 0.5f).coerceIn(0.35f, 1f))
                    val l = cx - halfBox
                    val r = cx + halfBox
                    val t = cy - halfBox
                    val b = cy + halfBox
                    listOf(
                        Offset(l, t) to Offset(l + len, t),
                        Offset(l, t) to Offset(l, t + len),
                        Offset(r, t) to Offset(r - len, t),
                        Offset(r, t) to Offset(r, t + len),
                        Offset(l, b) to Offset(l + len, b),
                        Offset(l, b) to Offset(l, b - len),
                        Offset(r, b) to Offset(r - len, b),
                        Offset(r, b) to Offset(r, b - len),
                    ).forEach { (s, e) -> drawLine(c, s, e, stroke, StrokeCap.Square) }
                }

                Canvas(
                    modifier = Modifier
                        .size(68.dp)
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
                    drawPath(rightBlade, color = VigilPalette.InkPrimary)
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "VIGIL",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 25.sp,
                letterSpacing = 3.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = titleProgress.value
                    translationY = (1f - titleProgress.value) * 10.dp.toPx()
                },
            )
        }
    }
}
