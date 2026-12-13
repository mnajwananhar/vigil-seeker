package com.vigilseeker.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class VexMood(val description: String) {
    CALM("Vex calm companion"),
    SCAN("Vex scanning"),
    SAFE("Vex verified safe"),
    ALERT("Vex security alert"),
    OFFLINE("Vex offline"),
}

private val VexEase = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Living, fluid, non-stiff VIGIL Vex mascot rendered natively in Compose Canvas.
 * - CALM: gentle organic hover float, inverse ground shadow, natural blinks, subtle 3/4 gaze, tap-to-hop.
 * - SCAN: translucent Signal Vermilion (#FF6A2B) optical sweep veil gliding up/down inside the 4 brackets,
 *   tightening viewfinder corners, and active optical target iris tracking.
 * - SAFE: joyful spring hop entrance, emerald brackets blooming outward, smiling eye arcs + soft sparkle.
 * - ALERT: subtle horizontal sentinel micro-shake, crimson brackets & aura, sharp-yet-soft sentinel eyes.
 * - OFFLINE: slow calm drift, warm stone brackets, closed sleepy crescent eyes + gentle floating dot cues.
 *
 * Automatically honors Android system reduced motion (`ANIMATOR_DURATION_SCALE == 0f`).
 */
@Composable
fun VexMascot(
    mood: VexMood,
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    interactive: Boolean = true,
    showShadow: Boolean = true,
) {
    val ctx = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var tapCount by remember { mutableIntStateOf(0) }

    // Continuous normalized phase [0..2*PI] driven cleanly via coroutine when animated
    val floatPhase = remember { Animatable(0f) }
    val scanSweep = remember { Animatable(0f) } // 0f..1f down, 1f..0f up
    val scanDown = remember { Animatable(1f) }  // 1f = sweeping down, -1f = sweeping up
    val eyeOpen = remember { Animatable(1f) }
    val eyeLookX = remember { Animatable(0f) }
    val hopOffset = remember { Animatable(0f) }
    val shakeX = remember { Animatable(0f) }
    val bracketExpand = remember { Animatable(0f) } // positive = tighter, negative = wider

    val bracketColor by animateColorAsState(
        targetValue = when (mood) {
            VexMood.CALM, VexMood.SCAN -> VigilPalette.Volt
            VexMood.SAFE -> VigilPalette.Safe
            VexMood.ALERT -> VigilPalette.Danger
            VexMood.OFFLINE -> VigilPalette.InkMuted
        },
        animationSpec = tween(220, easing = VexEase),
        label = "vex_bracket_color",
    )

    // Tap micro-interaction: playful soft hop + quick blink
    LaunchedEffect(tapCount) {
        if (tapCount == 0 || reducedMotion) return@LaunchedEffect
        launch {
            hopOffset.animateTo(-7f, tween(110, easing = VexEase))
            hopOffset.animateTo(0f, spring(dampingRatio = 0.54f, stiffness = 380f))
        }
        launch {
            eyeOpen.animateTo(0.08f, tween(65))
            eyeOpen.animateTo(1f, spring(dampingRatio = 0.68f, stiffness = 460f))
        }
    }

    // Mood-specific entrance & living choreography
    LaunchedEffect(mood, reducedMotion) {
        if (reducedMotion) {
            floatPhase.snapTo(0f)
            scanSweep.snapTo(0.45f)
            eyeOpen.snapTo(1f)
            eyeLookX.snapTo(0f)
            hopOffset.snapTo(0f)
            shakeX.snapTo(0f)
            bracketExpand.snapTo(
                when (mood) {
                    VexMood.SCAN -> 3.5f
                    VexMood.SAFE -> -3.0f
                    else -> 0f
                },
            )
            return@LaunchedEffect
        }

        // Entrance transition per mood
        when (mood) {
            VexMood.SAFE -> {
                launch {
                    bracketExpand.animateTo(-3.2f, spring(dampingRatio = 0.65f, stiffness = 320f))
                }
                launch {
                    hopOffset.snapTo(4f)
                    hopOffset.animateTo(-8f, tween(130, easing = VexEase))
                    hopOffset.animateTo(0f, spring(dampingRatio = 0.50f, stiffness = 340f))
                }
            }
            VexMood.ALERT -> {
                launch {
                    bracketExpand.animateTo(1.8f, spring(dampingRatio = 0.70f, stiffness = 400f))
                }
                launch {
                    val steps = listOf(-6f, 5f, -3.5f, 2f, -1f, 0f)
                    for (dx in steps) {
                        shakeX.animateTo(dx, tween(45))
                    }
                }
            }
            VexMood.SCAN -> {
                launch {
                    bracketExpand.animateTo(3.8f, spring(dampingRatio = 0.72f, stiffness = 340f))
                }
            }
            VexMood.CALM, VexMood.OFFLINE -> {
                launch {
                    bracketExpand.animateTo(0f, spring(dampingRatio = 0.78f, stiffness = 300f))
                }
            }
        }

        // Smooth continuous float breath loop
        launch {
            val cycleMs = when (mood) {
                VexMood.OFFLINE -> 3600
                VexMood.SCAN -> 1900
                VexMood.ALERT -> 2100
                else -> 2700
            }
            while (isActive) {
                floatPhase.snapTo(0f)
                floatPhase.animateTo(
                    targetValue = (2.0 * PI).toFloat(),
                    animationSpec = tween(durationMillis = cycleMs, easing = LinearEasing),
                )
            }
        }

        // Translucent Signal Vermilion optical sweep loop for SCAN mood
        if (mood == VexMood.SCAN) {
            launch {
                while (isActive) {
                    scanDown.snapTo(1f)
                    scanSweep.animateTo(1f, tween(980, easing = CubicBezierEasing(0.35f, 0f, 0.25f, 1f)))
                    delay(140L)
                    scanDown.snapTo(-1f)
                    scanSweep.animateTo(0f, tween(980, easing = CubicBezierEasing(0.35f, 0f, 0.25f, 1f)))
                    delay(140L)
                }
            }
            launch {
                while (isActive) {
                    eyeLookX.animateTo(2.4f, tween(760, easing = VexEase))
                    delay(320L)
                    eyeLookX.animateTo(-2.4f, tween(760, easing = VexEase))
                    delay(320L)
                }
            }
        } else if (mood == VexMood.CALM) {
            // Natural periodic eye blink + quiet subtle glance
            launch {
                var cycle = 0
                while (isActive) {
                    delay(if (cycle % 2 == 0) 3100L else 4300L)
                    eyeOpen.animateTo(0.08f, tween(68))
                    eyeOpen.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 460f))
                    if (cycle % 2 == 1) {
                        delay(500L)
                        eyeLookX.animateTo(-2.2f, tween(280, easing = VexEase))
                        delay(950L)
                        eyeLookX.animateTo(0f, tween(320, easing = VexEase))
                    }
                    cycle++
                }
            }
        } else {
            eyeOpen.snapTo(1f)
            eyeLookX.snapTo(0f)
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = mood.description }
            .then(
                if (interactive) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        HapticEngine.pulseTick(ctx)
                        tapCount++
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val s = this.size.minDimension
            val u = s / 160f
            val wave = sin(floatPhase.value.toDouble()).toFloat()
            val floatAmp = when (mood) {
                VexMood.SCAN -> 1.8f
                VexMood.OFFLINE -> 2.4f
                VexMood.ALERT -> 1.6f
                else -> 3.4f
            }
            val dy = (wave * floatAmp + hopOffset.value) * u
            val dx = shakeX.value * u

            // 1. Soft atmospheric mood aura behind Vex (subtle translucent primary wash on SCAN/SAFE/ALERT)
            val auraAlpha = when (mood) {
                VexMood.SCAN -> 0.16f + 0.06f * ((cos(floatPhase.value.toDouble()).toFloat() + 1f) * 0.5f)
                VexMood.ALERT -> 0.17f + 0.05f * ((sin(floatPhase.value.toDouble()).toFloat() + 1f) * 0.5f)
                VexMood.SAFE -> 0.14f
                VexMood.CALM -> 0.08f
                VexMood.OFFLINE -> 0.04f
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        bracketColor.copy(alpha = auraAlpha),
                        Color.Transparent,
                    ),
                    center = Offset(80f * u + dx, 80f * u + dy),
                    radius = 74f * u,
                ),
                radius = 74f * u,
                center = Offset(80f * u + dx, 80f * u + dy),
            )

            // 2. Inverse-breathing soft ground shadow
            if (showShadow) {
                val shadowScale = (1f - (-dy / (28f * u))).coerceIn(0.84f, 1.10f)
                val rx = 34f * u * shadowScale
                val ry = 4.8f * u * shadowScale
                drawOval(
                    color = Color.Black.copy(alpha = 0.42f),
                    topLeft = Offset(80f * u - rx + dx * 0.4f, 146f * u - ry),
                    size = Size(rx * 2f, ry * 2f),
                )
            }

            // 3. Four rounded optical viewfinder brackets
            val breathPad = when (mood) {
                VexMood.SCAN -> wave * 1.6f
                else -> wave * 0.8f
            }
            val pad = (bracketExpand.value + breathPad) * u
            val a = 26f * u + pad
            val b = 134f * u - pad
            val arm = 22f * u
            val cr = 8f * u
            val brackets = Path().apply {
                moveTo(a + dx, a + arm)
                lineTo(a + dx, a + cr)
                quadraticTo(a + dx, a, a + cr + dx, a)
                lineTo(a + arm + dx, a)

                moveTo(b - arm + dx, a)
                lineTo(b - cr + dx, a)
                quadraticTo(b + dx, a, b + dx, a + cr)
                lineTo(b + dx, a + arm)

                moveTo(b + dx, b - arm)
                lineTo(b + dx, b - cr)
                quadraticTo(b + dx, b, b - cr + dx, b)
                lineTo(b - arm + dx, b)

                moveTo(a + arm + dx, b)
                lineTo(a + cr + dx, b)
                quadraticTo(a + dx, b, a + dx, b - cr)
                lineTo(a + dx, b - arm)
            }
            drawPath(
                path = brackets,
                color = bracketColor,
                style = Stroke(
                    width = 5.4f * u,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            // 4. Soft pillowy Warm Bone Cream squircle body
            val bodyLeft = 42f * u + dx
            val bodyTop = 42f * u + dy
            val bodySize = 76f * u
            drawRoundRect(
                color = VigilPalette.InkPrimary,
                topLeft = Offset(bodyLeft, bodyTop),
                size = Size(bodySize, bodySize),
                cornerRadius = CornerRadius(26f * u, 26f * u),
            )

            // Soft lower sculptural contour
            val shade = Path().apply {
                moveTo(46f * u + dx, 102f * u + dy)
                cubicTo(55f * u + dx, 112f * u + dy, 66f * u + dx, 114f * u + dy, 80f * u + dx, 114f * u + dy)
                cubicTo(94f * u + dx, 114f * u + dy, 105f * u + dx, 112f * u + dy, 114f * u + dx, 102f * u + dy)
                cubicTo(110f * u + dx, 113f * u + dy, 102f * u + dx, 118f * u + dy, 92f * u + dx, 118f * u + dy)
                lineTo(68f * u + dx, 118f * u + dy)
                cubicTo(58f * u + dx, 118f * u + dy, 50f * u + dx, 113f * u + dy, 46f * u + dx, 102f * u + dy)
                close()
            }
            drawPath(path = shade, color = Color(0xFFE3DCD0))

            // 5. Expressive minimal eyes per mood
            val darkInk = Color(0xFF141311)
            val gx = eyeLookX.value * u
            when (mood) {
                VexMood.CALM -> {
                    val eyeW = 9.5f * u
                    val eyeH = (17.5f * u * eyeOpen.value).coerceAtLeast(2.2f * u)
                    val r = eyeW / 2f
                    val cy = 79.25f * u + dy
                    drawRoundRect(
                        color = darkInk,
                        topLeft = Offset(63.5f * u + dx + gx, cy - eyeH / 2f),
                        size = Size(eyeW, eyeH),
                        cornerRadius = CornerRadius(r, r),
                    )
                    drawRoundRect(
                        color = darkInk,
                        topLeft = Offset(91.5f * u + dx + gx, cy - eyeH / 2f),
                        size = Size(eyeW, eyeH),
                        cornerRadius = CornerRadius(r, r),
                    )
                }

                VexMood.SCAN -> {
                    val eyeY = 79.5f * u + dy
                    // Left optical aperture target ring
                    drawCircle(
                        color = darkInk,
                        radius = 8.2f * u,
                        center = Offset(68.5f * u + dx + gx * 0.6f, eyeY),
                        style = Stroke(width = 2.8f * u),
                    )
                    drawCircle(
                        color = VigilPalette.Volt,
                        radius = 3.1f * u,
                        center = Offset(69.5f * u + dx + gx * 1.15f, eyeY),
                    )
                    // Right focused horizontal slit eye
                    drawRoundRect(
                        color = darkInk,
                        topLeft = Offset(89.5f * u + dx + gx * 0.6f, eyeY - 4.0f * u),
                        size = Size(12.0f * u, 8.0f * u),
                        cornerRadius = CornerRadius(4.0f * u, 4.0f * u),
                    )
                }

                VexMood.SAFE -> {
                    val eyePath = Path().apply {
                        moveTo(60.5f * u + dx, 81.5f * u + dy)
                        cubicTo(63f * u + dx, 72.5f * u + dy, 73f * u + dx, 72.5f * u + dy, 75.5f * u + dx, 81.5f * u + dy)
                        moveTo(88.5f * u + dx, 81.5f * u + dy)
                        cubicTo(91f * u + dx, 72.5f * u + dy, 101f * u + dx, 72.5f * u + dy, 103.5f * u + dx, 81.5f * u + dy)
                    }
                    drawPath(
                        path = eyePath,
                        color = darkInk,
                        style = Stroke(width = 4.0f * u, cap = StrokeCap.Round),
                    )
                    // Subtle floating emerald sparkle star at top-right
                    val spScale = 0.88f + 0.16f * ((wave + 1f) * 0.5f)
                    val sx = 136f * u
                    val sy = 24f * u - wave * 2.2f * u
                    val sr = 8.5f * u * spScale
                    val spark = Path().apply {
                        moveTo(sx, sy - sr)
                        lineTo(sx + sr * 0.30f, sy - sr * 0.30f)
                        lineTo(sx + sr, sy)
                        lineTo(sx + sr * 0.30f, sy + sr * 0.30f)
                        lineTo(sx, sy + sr)
                        lineTo(sx - sr * 0.30f, sy + sr * 0.30f)
                        lineTo(sx - sr, sy)
                        lineTo(sx - sr * 0.30f, sy - sr * 0.30f)
                        close()
                    }
                    drawPath(path = spark, color = VigilPalette.Safe)
                }

                VexMood.ALERT -> {
                    val alertPath = Path().apply {
                        moveTo(61f * u + dx, 73f * u + dy)
                        lineTo(75f * u + dx, 78.5f * u + dy)
                        cubicTo(75.5f * u + dx, 84f * u + dy, 72f * u + dx, 87.5f * u + dy, 67.5f * u + dx, 87.5f * u + dy)
                        cubicTo(63f * u + dx, 87.5f * u + dy, 60.5f * u + dx, 83f * u + dy, 61f * u + dx, 73f * u + dy)
                        close()

                        moveTo(103f * u + dx, 73f * u + dy)
                        lineTo(89f * u + dx, 78.5f * u + dy)
                        cubicTo(88.5f * u + dx, 84f * u + dy, 92f * u + dx, 87.5f * u + dy, 96.5f * u + dx, 87.5f * u + dy)
                        cubicTo(101f * u + dx, 87.5f * u + dy, 103.5f * u + dx, 83f * u + dy, 103f * u + dx, 73f * u + dy)
                        close()
                    }
                    drawPath(path = alertPath, color = darkInk)
                }

                VexMood.OFFLINE -> {
                    val sleepyPath = Path().apply {
                        moveTo(61f * u + dx, 80f * u + dy)
                        cubicTo(64f * u + dx, 85f * u + dy, 72f * u + dx, 85f * u + dy, 75f * u + dx, 80f * u + dy)
                        moveTo(89f * u + dx, 80f * u + dy)
                        cubicTo(92f * u + dx, 85f * u + dy, 100f * u + dx, 85f * u + dy, 103f * u + dx, 80f * u + dy)
                    }
                    drawPath(
                        path = sleepyPath,
                        color = darkInk,
                        style = Stroke(width = 3.4f * u, cap = StrokeCap.Round),
                    )
                    // Gentle floating calm pause dots above top-right corner
                    val dotAlpha = 0.45f + 0.35f * ((wave + 1f) * 0.5f)
                    drawCircle(
                        color = VigilPalette.InkMuted.copy(alpha = dotAlpha),
                        radius = 3.2f * u,
                        center = Offset(132f * u, 28f * u - wave * 2.5f * u),
                    )
                    drawCircle(
                        color = VigilPalette.InkMuted.copy(alpha = dotAlpha * 0.55f),
                        radius = 2.0f * u,
                        center = Offset(141f * u, 19f * u - wave * 3.2f * u),
                    )
                }
            }

            // 6. Translucent Signal Vermilion optical scan sweep veil during SCAN mood
            if (mood == VexMood.SCAN) {
                val clipInset = a + 3f * u
                val clipRight = b - 3f * u
                clipRect(
                    left = clipInset + dx,
                    top = clipInset,
                    right = clipRight + dx,
                    bottom = clipRight,
                ) {
                    val span = (clipRight - clipInset)
                    val beamY = clipInset + span * scanSweep.value
                    val trailH = 34f * u
                    val goingDown = scanDown.value >= 0f
                    val trailTop = if (goingDown) beamY - trailH else beamY
                    val gradColors = if (goingDown) {
                        listOf(Color.Transparent, VigilPalette.Volt.copy(alpha = 0.30f))
                    } else {
                        listOf(VigilPalette.Volt.copy(alpha = 0.30f), Color.Transparent)
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = gradColors,
                            startY = trailTop,
                            endY = trailTop + trailH,
                        ),
                        topLeft = Offset(clipInset + dx, trailTop),
                        size = Size(span, trailH),
                    )
                    drawLine(
                        color = VigilPalette.Volt.copy(alpha = 0.92f),
                        start = Offset(clipInset + 6f * u + dx, beamY),
                        end = Offset(clipRight - 6f * u + dx, beamY),
                        strokeWidth = 2.6f * u,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}
