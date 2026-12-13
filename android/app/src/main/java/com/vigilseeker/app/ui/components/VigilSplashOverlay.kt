package com.vigilseeker.app.ui.components

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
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

private val VigilEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Unified VIGIL Vex launch splash (~1.5s total; honors Android system reduced motion).
 * Choreographs:
 * 1. MoonPay-style Warm Signal Vermilion ambient backdrop
 * 2. 4 rounded Signal Vermilion viewfinder brackets springing smoothly into frame
 * 3. Translucent Signal Vermilion optical scan veil sweeping down as soft Bone Cream Vex appears
 * 4. One natural soft eye blink as the VIGIL wordmark settles underneath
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

    val bracketExpand = remember { Animatable(if (reduceMotion) 0f else 0.20f) }
    val bracketAlpha = remember { Animatable(if (reduceMotion) 1f else 0.25f) }
    val bodyScale = remember { Animatable(if (reduceMotion) 1f else 0.80f) }
    val bodyAlpha = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val scanSweep = remember { Animatable(if (reduceMotion) 1.3f else -0.25f) }
    val eyeOpen = remember { Animatable(1f) }
    val titleProgress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val exitAlpha = remember { Animatable(1f) }
    val exitScale = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            delay(540L)
            onFinished()
            return@LaunchedEffect
        }
        delay(100L)
        launch { bracketAlpha.animateTo(1f, tween(210, easing = VigilEaseOut)) }
        launch {
            bracketExpand.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 340f),
            )
        }
        delay(110L)
        launch { bodyAlpha.animateTo(1f, tween(220, easing = VigilEaseOut)) }
        launch {
            bodyScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = 360f),
            )
        }
        launch {
            scanSweep.animateTo(1.25f, tween(420, easing = VigilEaseOut))
        }
        HapticEngine.pulseApertureLock(context)
        delay(240L)
        launch { titleProgress.animateTo(1f, tween(260, easing = VigilEaseOut)) }
        delay(140L)
        // Natural living Vex blink
        eyeOpen.animateTo(0.08f, tween(70))
        eyeOpen.animateTo(1f, spring(dampingRatio = 0.70f, stiffness = 480f))
        delay(440L)
        launch { exitScale.animateTo(1.03f, tween(220, easing = VigilEaseOut)) }
        exitAlpha.animateTo(0f, tween(220, easing = VigilEaseOut))
        onFinished()
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .alpha(exitAlpha.value),
        contentAlignment = Alignment.Center,
    ) {
        VigilCanvasBackdrop()

        Column(
            modifier = Modifier.graphicsLayer {
                scaleX = exitScale.value
                scaleY = exitScale.value
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier.size(124.dp),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val s = size.minDimension
                    val u = s / 160f

                    // 1. Soft floor shadow
                    drawOval(
                        color = Color.Black.copy(alpha = 0.42f * bodyAlpha.value),
                        topLeft = Offset(46f * u, 141f * u),
                        size = Size(68f * u, 9.6f * u),
                    )

                    // 2. 4 rounded Signal Vermilion optical viewfinder brackets
                    val pad = -bracketExpand.value * 14f * u
                    val a = 26f * u + pad
                    val b = 134f * u - pad
                    val arm = 22f * u
                    val cr = 8f * u
                    val brackets = Path().apply {
                        moveTo(a, a + arm)
                        lineTo(a, a + cr)
                        quadraticTo(a, a, a + cr, a)
                        lineTo(a + arm, a)

                        moveTo(b - arm, a)
                        lineTo(b - cr, a)
                        quadraticTo(b, a, b, a + cr)
                        lineTo(b, a + arm)

                        moveTo(b, b - arm)
                        lineTo(b, b - cr)
                        quadraticTo(b, b, b - cr, b)
                        lineTo(b - arm, b)

                        moveTo(a + arm, b)
                        lineTo(a + cr, b)
                        quadraticTo(a, b, a, b - cr)
                        lineTo(a, b - arm)
                    }
                    drawPath(
                        path = brackets,
                        color = VigilPalette.Volt.copy(alpha = bracketAlpha.value),
                        style = Stroke(
                            width = 5.4f * u,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round,
                        ),
                    )

                    // 3. Soft Warm Bone Cream Vex squircle core + blinking eyes
                    if (bodyAlpha.value > 0.01f) {
                        val half = 38f * u * bodyScale.value
                        val cx = 80f * u
                        val cy = 80f * u
                        val left = cx - half
                        val top = cy - half
                        val bodyW = half * 2f
                        val corner = 26f * u * bodyScale.value

                        drawRoundRect(
                            color = VigilPalette.InkPrimary.copy(alpha = bodyAlpha.value),
                            topLeft = Offset(left, top),
                            size = Size(bodyW, bodyW),
                            cornerRadius = CornerRadius(corner, corner),
                        )

                        // Warm bottom tactile contour
                        val contourScale = bodyScale.value
                        val shade = Path().apply {
                            moveTo(cx - 34f * u * contourScale, cy + 22f * u * contourScale)
                            cubicTo(
                                cx - 25f * u * contourScale, cy + 32f * u * contourScale,
                                cx - 14f * u * contourScale, cy + 34f * u * contourScale,
                                cx, cy + 34f * u * contourScale,
                            )
                            cubicTo(
                                cx + 14f * u * contourScale, cy + 34f * u * contourScale,
                                cx + 25f * u * contourScale, cy + 32f * u * contourScale,
                                cx + 34f * u * contourScale, cy + 22f * u * contourScale,
                            )
                            cubicTo(
                                cx + 30f * u * contourScale, cy + 33f * u * contourScale,
                                cx + 22f * u * contourScale, cy + 38f * u * contourScale,
                                cx + 12f * u * contourScale, cy + 38f * u * contourScale,
                            )
                            lineTo(cx - 12f * u * contourScale, cy + 38f * u * contourScale)
                            cubicTo(
                                cx - 22f * u * contourScale, cy + 38f * u * contourScale,
                                cx - 30f * u * contourScale, cy + 33f * u * contourScale,
                                cx - 34f * u * contourScale, cy + 22f * u * contourScale,
                            )
                            close()
                        }
                        drawPath(
                            path = shade,
                            color = Color(0xFFE3DCD0).copy(alpha = bodyAlpha.value),
                        )

                        // Expressive 3/4 Warm Carbon pill eyes with natural blink scale
                        val eyeW = 9.5f * u * contourScale
                        val eyeH = (17.5f * u * contourScale * eyeOpen.value).coerceAtLeast(2.2f * u)
                        val eyeR = eyeW / 2f
                        val eyeCenterY = cy - 0.5f * u * contourScale
                        drawRoundRect(
                            color = Color(0xFF141311).copy(alpha = bodyAlpha.value),
                            topLeft = Offset(cx - 16.5f * u * contourScale, eyeCenterY - eyeH / 2f),
                            size = Size(eyeW, eyeH),
                            cornerRadius = CornerRadius(eyeR, eyeR),
                        )
                        drawRoundRect(
                            color = Color(0xFF141311).copy(alpha = bodyAlpha.value),
                            topLeft = Offset(cx + 11.5f * u * contourScale, eyeCenterY - eyeH / 2f),
                            size = Size(eyeW, eyeH),
                            cornerRadius = CornerRadius(eyeR, eyeR),
                        )
                    }

                    // 4. Translucent Signal Vermilion optical scan sweep passing cleanly across the viewfinder
                    val sweep = scanSweep.value
                    if (sweep in 0.0f..1.18f) {
                        clipRect(left = a + 2f * u, top = a + 2f * u, right = b - 2f * u, bottom = b - 2f * u) {
                            val beamY = a + (b - a) * sweep
                            val trailH = 34f * u
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        VigilPalette.Volt.copy(alpha = 0.30f),
                                    ),
                                    startY = beamY - trailH,
                                    endY = beamY,
                                ),
                                topLeft = Offset(a, beamY - trailH),
                                size = Size(b - a, trailH),
                            )
                            drawLine(
                                color = VigilPalette.Volt.copy(alpha = 0.85f),
                                start = Offset(a + 6f * u, beamY),
                                end = Offset(b - 6f * u, beamY),
                                strokeWidth = 2.4f * u,
                                cap = StrokeCap.Round,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Text(
                text = "VIGIL",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 24.sp,
                letterSpacing = 1.6.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = titleProgress.value
                    translationY = (1f - titleProgress.value) * 8.dp.toPx()
                },
            )
        }
    }
}
