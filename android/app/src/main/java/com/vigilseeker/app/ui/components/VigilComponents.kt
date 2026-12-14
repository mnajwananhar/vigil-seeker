package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.vigilseeker.app.R
import com.vigilseeker.app.data.OhlcvPoint
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.ui.theme.VigilType
import com.vigilseeker.app.util.HapticEngine
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * MoonPay-inspired atmospheric Warm Matte Carbon + Signal Vermilion ambient backdrop.
 * Blends a soft warm Signal Vermilion radial crown wash into deep espresso-carbon ground
 * so the app feels rich and dimensional instead of flat black, while preserving WCAG AAA ink contrast.
 */
@Composable
fun VigilCanvasBackdrop(
    modifier: Modifier = Modifier,
    accentColor: Color = VigilPalette.Volt,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to VigilPalette.CanvasWarmTop,
                        0.26f to VigilPalette.CanvasWarmMid,
                        0.58f to Color(0xFF0E0B0A),
                        1.00f to VigilPalette.Canvas,
                    ),
                ),
            ),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            // Primary top-right/crown Signal Vermilion ambient bloom
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to accentColor.copy(alpha = 0.28f),
                        0.38f to accentColor.copy(alpha = 0.13f),
                        0.72f to accentColor.copy(alpha = 0.04f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset(size.width * 0.64f, -size.height * 0.04f),
                    radius = size.width * 1.08f,
                ),
            )
            // Soft warm left-upper counterbalance haze
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to accentColor.copy(alpha = 0.11f),
                        0.55f to accentColor.copy(alpha = 0.03f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset(size.width * 0.08f, size.height * 0.24f),
                    radius = size.width * 0.78f,
                ),
            )
            // Subtle lower-right ember whisper so deep scrolled views never turn dead black
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.00f to accentColor.copy(alpha = 0.08f),
                        0.60f to accentColor.copy(alpha = 0.02f),
                        1.00f to Color.Transparent,
                    ),
                    center = Offset(size.width * 0.90f, size.height * 0.84f),
                    radius = size.width * 0.75f,
                ),
            )
        }
    }
}

/**
 * Full-screen atmospheric surface container so dedicated sub-pages and overlays share the exact
 * MoonPay-style Warm Matte Carbon + Signal Vermilion ambient backdrop instead of flat black.
 */
@Composable
fun VigilAmbientSurface(
    modifier: Modifier = Modifier,
    accentColor: Color = VigilPalette.Volt,
    content: @Composable BoxScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color.Transparent,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            VigilCanvasBackdrop(accentColor = accentColor)
            content()
        }
    }
}

/**
 * Tier 6 Modular Overline — crisp uppercase wide-tracked eyebrow label (`10.5sp Bold +1.05sp`)
 * used above metric heroes, swap wells, and settings groups to establish unmistakable visual contrast.
 */
@Composable
fun VigilSectionOverline(
    text: String,
    color: Color = VigilPalette.InkMuted,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(Locale.US),
        color = color,
        style = VigilType.overline,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Unmistakable tactile bordered mini-button so secondary actions ("Add", "Get 1 SOL",
 * "Check now", "Refresh") NEVER look like ambiguous floating text.
 */
@Composable
fun VigilTactileButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    destructive: Boolean = false,
    enabled: Boolean = true,
) {
    val bg = when {
        !enabled -> VigilPalette.SurfaceMid
        destructive -> VigilPalette.DangerSurface
        accent -> VigilPalette.VoltContainer
        else -> VigilPalette.SurfaceHigh
    }
    val border = when {
        !enabled -> VigilPalette.Hairline
        destructive -> VigilPalette.Danger.copy(alpha = 0.50f)
        accent -> VigilPalette.Volt.copy(alpha = 0.55f)
        else -> VigilPalette.BorderSubtle
    }
    val fg = when {
        !enabled -> VigilPalette.InkMuted
        destructive -> VigilPalette.Danger
        accent -> VigilPalette.Volt
        else -> VigilPalette.InkPrimary
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(VigilRadius.xs),
        border = BorderStroke(1.dp, border),
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(VigilRadius.xs))
            .clickable(enabled = enabled) { onClick() },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(horizontal = 13.dp),
        ) {
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/**
 * VIGIL Signature Element — Precision Mechanical Safety Gauge.
 * Translates CoinGecko liquidity, contract authority, and holder checks into an iconic
 * 180-degree machined telemetry arc (Risky — Caution — Clear) with spring needle sweep
 * and zero cryptic developer score numbers.
 */
@Composable
fun VigilSafetyGaugeCard(
    riskLevel: RiskLevel,
    riskScore: Int,
    liquidityUsd: Double,
    top10HolderPct: Double?,
    prominent: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val safetyTone = riskToneColor(riskLevel)
    val word = riskShortWord(riskLevel).uppercase()
    // Clamp needle position cleanly inside its verdict zone so the dial never contradicts the label
    val targetNeedle = remember(riskLevel, riskScore) {
        val raw = ((100 - riskScore) / 100f).coerceIn(0.05f, 0.95f)
        when (riskLevel) {
            RiskLevel.LOW -> raw.coerceIn(0.70f, 0.93f)
            RiskLevel.MODERATE -> raw.coerceIn(0.38f, 0.62f)
            RiskLevel.HIGH, RiskLevel.CRITICAL -> raw.coerceIn(0.07f, 0.28f)
        }
    }
    var armed by remember(riskLevel, riskScore) { mutableStateOf(false) }
    LaunchedEffect(riskLevel, riskScore) { armed = true }
    val needlePos by animateFloatAsState(
        targetValue = if (armed) targetNeedle else 0.08f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow,
        ),
        label = "safety_gauge_needle",
    )

    Surface(
        color = VigilPalette.SurfaceLow,
        shape = RoundedCornerShape(VigilRadius.lg),
        border = if (prominent) BorderStroke(1.dp, safetyTone.copy(alpha = 0.35f)) else null,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (prominent) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SafetyDialCanvas(
                    needlePos = needlePos,
                    tone = safetyTone,
                    word = word,
                    dialWidth = 172.dp,
                    dialHeight = 100.dp,
                )
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = riskHumanHeadline(riskLevel),
                        color = safetyTone,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                    )
                    Text(
                        text = riskHumanSummary(riskLevel, liquidityUsd, top10HolderPct),
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
            }
        } else {
            // Compact precision instrument bay on regular coin view
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SafetyDialCanvas(
                    needlePos = needlePos,
                    tone = safetyTone,
                    word = word,
                    dialWidth = 114.dp,
                    dialHeight = 72.dp,
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = riskHumanHeadline(riskLevel),
                        color = safetyTone,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = riskHumanSummary(riskLevel, liquidityUsd, top10HolderPct),
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun SafetyDialCanvas(
    needlePos: Float,
    tone: Color,
    word: String,
    dialWidth: Dp,
    dialHeight: Dp,
) {
    Box(
        modifier = Modifier
            .width(dialWidth)
            .height(dialHeight),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokeW = (size.width * 0.068f).coerceIn(5.dp.toPx(), 9.dp.toPx())
            val padH = strokeW + 6.dp.toPx()
            val radius = ((size.width - padH * 2f) / 2f).coerceAtMost(size.height - 18.dp.toPx())
            val cx = size.width / 2f
            val cy = size.height - 14.dp.toPx()
            val arcTopLeft = Offset(cx - radius, cy - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            // Outer precision tick marks (echoing the machined Seeker Pass rings)
            val tickOuter = radius + strokeW * 0.82f
            val tickInner = radius + strokeW * 0.42f
            for (i in 0..18) {
                val deg = 180.0 + i * 10.0
                val rad = deg * PI / 180.0
                val isMajor = i % 6 == 0
                val startR = if (isMajor) tickInner - 1.dp.toPx() else tickInner
                val endR = if (isMajor) tickOuter + 1.5.dp.toPx() else tickOuter
                drawLine(
                    color = if (isMajor) VigilPalette.InkMuted else VigilPalette.BorderSubtle.copy(alpha = 0.7f),
                    start = Offset(cx + (cos(rad) * startR).toFloat(), cy + (sin(rad) * startR).toFloat()),
                    end = Offset(cx + (cos(rad) * endR).toFloat(), cy + (sin(rad) * endR).toFloat()),
                    strokeWidth = if (isMajor) 1.4.dp.toPx() else 0.9.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Three segmented telemetry zones: Risky (left) | Caution (mid) | Clear (right)
            val segStroke = Stroke(width = strokeW, cap = StrokeCap.Butt)
            drawArc(
                color = VigilPalette.Danger.copy(alpha = if (needlePos < 0.34f) 0.95f else 0.28f),
                startAngle = 180f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = segStroke,
            )
            drawArc(
                color = VigilPalette.Caution.copy(alpha = if (needlePos in 0.34f..0.66f) 0.95f else 0.28f),
                startAngle = 242f,
                sweepAngle = 56f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = segStroke,
            )
            drawArc(
                color = VigilPalette.Safe.copy(alpha = if (needlePos > 0.66f) 0.95f else 0.28f),
                startAngle = 305f,
                sweepAngle = 55f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = segStroke,
            )

            // Mechanical sweep needle + glowing arc detent
            val needleDeg = 180.0 + (needlePos.coerceIn(0f, 1f) * 180.0)
            val needleRad = needleDeg * PI / 180.0
            val tipX = cx + (cos(needleRad) * (radius - strokeW * 0.1f)).toFloat()
            val tipY = cy + (sin(needleRad) * (radius - strokeW * 0.1f)).toFloat()
            val hubStart = radius * 0.48f
            val baseX = cx + (cos(needleRad) * hubStart).toFloat()
            val baseY = cy + (sin(needleRad) * hubStart).toFloat()

            drawLine(
                color = VigilPalette.InkPrimary,
                start = Offset(baseX, baseY),
                end = Offset(tipX, tipY),
                strokeWidth = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = tone.copy(alpha = 0.28f),
                radius = 7.dp.toPx(),
                center = Offset(tipX, tipY),
            )
            drawCircle(
                color = tone,
                radius = 3.5.dp.toPx(),
                center = Offset(tipX, tipY),
            )
        }

        // Crisp verdict word centered inside the dial — ZERO cryptic numeric scores!
        Text(
            text = word,
            color = tone,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.ExtraBold,
            fontSize = if (dialWidth >= 150.dp) 14.sp else 11.sp,
            letterSpacing = 1.2.sp,
            modifier = Modifier.padding(bottom = 2.dp),
        )
    }
}

/**
 * Sculpted Warm Matte Carbon 5-tab bottom navigation dock (`News | Markets | Scan | Alerts | Wallet`):
 * - Vertical `Icon on top + Label text below` across all 5 tabs aligned to one horizontal baseline
 * - Smooth C1-continuous cubic-Bezier center wave arch cradling the elevated Signal Vermilion (`#FF6A2B`)
 *   circular `Scan` action button in the exact center (`index 2`)
 */
@Composable
fun VigilBottomDock(
    activeTab: VigilTab,
    onSelect: (VigilTab) -> Unit,
    activeAlertsCount: Int,
    modifier: Modifier = Modifier,
) {
    val tabs = VigilTab.entries
    val ctx = LocalContext.current
    val isScanActive = activeTab == VigilTab.SCAN
    val surfaceColor = VigilPalette.SurfaceLow.copy(alpha = 0.98f)
    val rimColor = VigilPalette.BorderSubtle
    val archHighlightColor by animateColorAsState(
        targetValue = if (isScanActive) {
            VigilPalette.Volt.copy(alpha = 0.62f)
        } else {
            VigilPalette.Volt.copy(alpha = 0.24f)
        },
        animationSpec = tween(180),
        label = "dock_arch_rim_tint",
    )

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp),
        ) {
            // Smooth sculpted Warm Matte Carbon bar with C1-continuous cubic-Bezier center arch
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val cx = w / 2f
                val deckTop = 18.dp.toPx()
                val cornerR = 20.dp.toPx()
                val archHalfW = 46.dp.toPx()
                val archPeakY = 2.dp.toPx()
                val cp1Offset = 24.dp.toPx()
                val cp2Offset = 18.dp.toPx()

                val fillPath = Path().apply {
                    moveTo(0f, h)
                    lineTo(0f, deckTop + cornerR)
                    quadraticTo(0f, deckTop, cornerR, deckTop)
                    lineTo(cx - archHalfW, deckTop)
                    cubicTo(
                        cx - cp1Offset,
                        deckTop,
                        cx - cp2Offset,
                        archPeakY,
                        cx,
                        archPeakY,
                    )
                    cubicTo(
                        cx + cp2Offset,
                        archPeakY,
                        cx + cp1Offset,
                        deckTop,
                        cx + archHalfW,
                        deckTop,
                    )
                    lineTo(w - cornerR, deckTop)
                    quadraticTo(w, deckTop, w, deckTop + cornerR)
                    lineTo(w, h)
                    close()
                }
                drawPath(path = fillPath, color = surfaceColor)

                val rimPath = Path().apply {
                    moveTo(0f, deckTop + cornerR)
                    quadraticTo(0f, deckTop, cornerR, deckTop)
                    lineTo(cx - archHalfW, deckTop)
                    cubicTo(
                        cx - cp1Offset,
                        deckTop,
                        cx - cp2Offset,
                        archPeakY,
                        cx,
                        archPeakY,
                    )
                    cubicTo(
                        cx + cp2Offset,
                        archPeakY,
                        cx + cp1Offset,
                        deckTop,
                        cx + archHalfW,
                        deckTop,
                    )
                    lineTo(w - cornerR, deckTop)
                    quadraticTo(w, deckTop, w, deckTop + cornerR)
                }
                drawPath(
                    path = rimPath,
                    brush = Brush.horizontalGradient(
                        colorStops = arrayOf(
                            0.0f to rimColor,
                            0.32f to rimColor,
                            0.50f to archHighlightColor,
                            0.68f to rimColor,
                            1.0f to rimColor,
                        ),
                    ),
                    style = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.Bottom,
            ) {
                tabs.forEach { tab ->
                    val selected = tab == activeTab
                    val iconRes = when (tab) {
                        VigilTab.NEWS -> R.drawable.ic_nav_news
                        VigilTab.PULSE -> R.drawable.ic_nav_radar
                        VigilTab.SCAN -> R.drawable.ic_action_scan
                        VigilTab.ALERTS -> R.drawable.ic_nav_guards
                        VigilTab.VAULT -> R.drawable.ic_nav_wallet
                    }

                    val iconScale = remember { Animatable(1f) }
                    val iconRotation = remember { Animatable(0f) }
                    val iconLiftY = remember { Animatable(0f) }

                    LaunchedEffect(selected) {
                        if (selected) {
                            when (tab) {
                                VigilTab.NEWS -> {
                                    iconScale.snapTo(0.86f)
                                    iconLiftY.snapTo(-3f)
                                    iconScale.animateTo(1.14f, tween(105))
                                    iconScale.animateTo(1f, spring(0.60f, 420f))
                                    iconLiftY.animateTo(0f, spring(0.65f, 400f))
                                }
                                VigilTab.PULSE -> {
                                    iconScale.snapTo(0.84f)
                                    iconLiftY.snapTo(-4f)
                                    iconScale.animateTo(1.16f, tween(110))
                                    iconScale.animateTo(1f, spring(0.55f, 420f))
                                    iconLiftY.animateTo(0f, spring(0.65f, 400f))
                                }
                                VigilTab.SCAN -> {
                                    iconScale.snapTo(0.84f)
                                    iconRotation.snapTo(-12f)
                                    iconScale.animateTo(1.10f, tween(120))
                                    iconRotation.animateTo(0f, spring(0.62f, 380f))
                                    iconScale.animateTo(1f, spring(0.62f, 400f))
                                }
                                VigilTab.ALERTS -> {
                                    iconScale.snapTo(1.14f)
                                    iconRotation.animateTo(-16f, tween(65))
                                    iconRotation.animateTo(14f, tween(75))
                                    iconRotation.animateTo(-8f, tween(65))
                                    iconRotation.animateTo(0f, spring(0.60f, 420f))
                                    iconScale.animateTo(1f, spring(0.65f, 400f))
                                }
                                VigilTab.VAULT -> {
                                    iconScale.snapTo(0.86f)
                                    iconRotation.snapTo(10f)
                                    iconLiftY.snapTo(-3f)
                                    iconScale.animateTo(1.14f, tween(110))
                                    iconRotation.animateTo(0f, spring(0.60f, 380f))
                                    iconLiftY.animateTo(0f, spring(0.65f, 400f))
                                    iconScale.animateTo(1f, spring(0.65f, 400f))
                                }
                            }
                        } else {
                            iconScale.animateTo(1f, tween(120))
                            iconRotation.animateTo(0f, tween(120))
                            iconLiftY.animateTo(0f, tween(120))
                        }
                    }

                    if (tab == VigilTab.SCAN) {
                        // Center Elevated Signal Vermilion Scan Action inside the Sculpted Arch
                        val scanLabelColor by animateColorAsState(
                            targetValue = if (selected) VigilPalette.Volt else VigilPalette.InkPrimary,
                            animationSpec = tween(160),
                            label = "dock_scan_label_color",
                        )
                        val ringColor by animateColorAsState(
                            targetValue = if (selected) {
                                VigilPalette.InkPrimary.copy(alpha = 0.90f)
                            } else {
                                VigilPalette.Volt.copy(alpha = 0.28f)
                            },
                            animationSpec = tween(160),
                            label = "dock_scan_ring_color",
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    if (!selected) HapticEngine.pulseTick(ctx)
                                    onSelect(tab)
                                },
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(top = 7.dp, bottom = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = VigilPalette.Volt,
                                    shadowElevation = if (selected) 10.dp else 6.dp,
                                    modifier = Modifier
                                        .size(46.dp)
                                        .graphicsLayer {
                                            scaleX = iconScale.value
                                            scaleY = iconScale.value
                                        }
                                        .border(
                                            width = if (selected) 1.8.dp else 1.dp,
                                            color = ringColor,
                                            shape = CircleShape,
                                        ),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(iconRes),
                                            contentDescription = tab.label,
                                            tint = VigilPalette.OnVolt,
                                            modifier = Modifier
                                                .size(22.dp)
                                                .graphicsLayer {
                                                    rotationZ = iconRotation.value
                                                },
                                        )
                                    }
                                }

                                Text(
                                    text = tab.label,
                                    color = scanLabelColor,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    } else {
                        // Symmetrical Side Tabs (`News`, `Markets`, `Alerts`, `Wallet`): Icon on top + Text below
                        val contentColor by animateColorAsState(
                            targetValue = if (selected) VigilPalette.Volt else VigilPalette.InkMuted,
                            animationSpec = tween(160, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)),
                            label = "dock_tint_${tab.name}",
                        )
                        val indicatorWidth by animateDpAsState(
                            targetValue = if (selected) 16.dp else 0.dp,
                            animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
                            label = "dock_top_pill_${tab.name}",
                        )

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp)
                                .clickable(
                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    if (!selected) HapticEngine.pulseTick(ctx)
                                    onSelect(tab)
                                },
                        ) {
                            if (indicatorWidth > 0.5.dp) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .width(indicatorWidth)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                                        .background(VigilPalette.Volt),
                                )
                            }

                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 8.dp, start = 2.dp, end = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(iconRes),
                                        contentDescription = tab.label,
                                        tint = contentColor,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .graphicsLayer {
                                                scaleX = iconScale.value
                                                scaleY = iconScale.value
                                                rotationZ = iconRotation.value
                                                translationY = iconLiftY.value
                                            },
                                    )
                                    if (tab == VigilTab.ALERTS && activeAlertsCount > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 7.dp, y = (-3).dp)
                                                .clip(RoundedCornerShape(999.dp))
                                                .background(VigilPalette.Volt)
                                                .padding(horizontal = 4.dp, vertical = 0.5.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = if (activeAlertsCount > 9) "9+" else "$activeAlertsCount",
                                                color = VigilPalette.OnVolt,
                                                fontSize = 8.5.sp,
                                                lineHeight = 10.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = tab.label,
                                    color = contentColor,
                                    fontSize = 11.sp,
                                    lineHeight = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Continuous Warm Matte Carbon extension behind system gesture / 3-button navigation bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(surfaceColor)
                .navigationBarsPadding(),
        )
    }
}

@Composable
fun VigilTokenAvatar(
    symbol: String,
    imageUrl: String?,
    size: Dp = 42.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    modifier: Modifier = Modifier,
) {
    val cleanSym = symbol.replace("$", "").trim().uppercase()
    val bundled = when (cleanSym) {
        "SOL", "WSOL" -> R.drawable.token_sol
        "SKR" -> R.drawable.token_skr
        "JUP" -> R.drawable.token_jup
        "BONK" -> R.drawable.token_bonk
        "USDC" -> R.drawable.token_usdc
        "USDT" -> R.drawable.token_usdt
        "WIF" -> R.drawable.token_wif
        "JTO" -> R.drawable.token_jto
        "PYTH" -> R.drawable.token_pyth
        "RAY" -> R.drawable.token_ray
        "ORCA" -> R.drawable.token_orca
        "POPCAT" -> R.drawable.token_popcat
        "PENGU" -> R.drawable.token_pengu
        "FARTCOIN" -> R.drawable.token_fartcoin
        "TRUMP" -> R.drawable.token_trump
        else -> null
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(VigilPalette.SurfaceHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (bundled != null) {
            Image(
                painter = painterResource(bundled),
                contentDescription = symbol,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else if (!imageUrl.isNullOrBlank()) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(imageUrl)
                    .crossfade(true)
                    .build(),
                contentDescription = symbol,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { TokenMonogram(symbol, size) },
                error = { TokenMonogram(symbol, size) },
            )
        } else {
            TokenMonogram(symbol, size)
        }
    }
}

@Composable
private fun TokenMonogram(symbol: String, size: Dp) {
    val clean = symbol.replace("$", "").trim().uppercase().take(3).ifEmpty { "SPL" }
    val hash = abs(clean.hashCode())
    val palette = listOf(
        Color(0xFF28211C),
        Color(0xFF24221C),
        Color(0xFF1F2722),
        Color(0xFF2B1E19),
        Color(0xFF262320),
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette[hash % palette.size]),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = clean,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = if (size >= 38.dp) 12.sp else 10.sp,
            maxLines = 1,
        )
    }
}

@Composable
fun VigilSparkline(
    values: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    strokeWidthDp: Dp = 1.8.dp,
    fillGradient: Boolean = true,
) {
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 1.0
        val span = (max - min).takeIf { it > 0.0 } ?: (max * 0.01).coerceAtLeast(1e-9)

        val padX = 10.dp.toPx()
        val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
        val stepX = usableW / (values.size - 1)
        val padY = size.height * 0.14f
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

        val pts = values.mapIndexed { idx, v ->
            val norm = ((v - min) / span).toFloat().coerceIn(0f, 1f)
            Offset(padX + idx * stepX, size.height - padY - norm * usableH)
        }

        val linePath = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val curr = pts[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        if (fillGradient) {
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(pts.last().x, size.height)
                lineTo(pts.first().x, size.height)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(lineColor.copy(alpha = 0.20f), Color.Transparent),
                ),
            )
        }

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = strokeWidthDp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

/**
 * Full-bleed interactive touch-scrubbing OHLCV Canvas chart.
 * Reports scrubbed point upstream so the hero price updates cleanly in real time.
 */
@Composable
fun VigilInteractiveChart(
    points: List<OhlcvPoint>,
    fallbackValues: List<Double>,
    lineColor: Color,
    onScrubChange: (OhlcvPoint?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val resolvedPoints = remember(points, fallbackValues) {
        if (points.size >= 2) {
            points
        } else {
            val now = System.currentTimeMillis() / 1000L
            fallbackValues.mapIndexed { idx, v ->
                OhlcvPoint(now - (fallbackValues.size - 1 - idx) * 3600L, v)
            }
        }
    }
    var activeIndex by remember(resolvedPoints) { mutableStateOf<Int?>(null) }

    Canvas(
        modifier = modifier
            .pointerInput(resolvedPoints) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (resolvedPoints.size >= 2) {
                            val idx = ((offset.x / size.width) * (resolvedPoints.size - 1))
                                .roundToInt()
                                .coerceIn(0, resolvedPoints.lastIndex)
                            activeIndex = idx
                            HapticEngine.pulseTick(context)
                            onScrubChange(resolvedPoints[idx])
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        if (resolvedPoints.size >= 2) {
                            val idx = ((change.position.x / size.width) * (resolvedPoints.size - 1))
                                .roundToInt()
                                .coerceIn(0, resolvedPoints.lastIndex)
                            if (idx != activeIndex) {
                                activeIndex = idx
                                HapticEngine.pulseTick(context)
                                onScrubChange(resolvedPoints[idx])
                            }
                        }
                    },
                    onDragEnd = {
                        activeIndex = null
                        onScrubChange(null)
                    },
                    onDragCancel = {
                        activeIndex = null
                        onScrubChange(null)
                    },
                )
            }
            .pointerInput(resolvedPoints) {
                detectTapGestures(
                    onPress = { offset ->
                        if (resolvedPoints.size >= 2) {
                            val idx = ((offset.x / size.width) * (resolvedPoints.size - 1))
                                .roundToInt()
                                .coerceIn(0, resolvedPoints.lastIndex)
                            activeIndex = idx
                            HapticEngine.pulseTick(context)
                            onScrubChange(resolvedPoints[idx])
                            tryAwaitRelease()
                            activeIndex = null
                            onScrubChange(null)
                        }
                    },
                )
            },
    ) {
        if (resolvedPoints.size < 2) return@Canvas
        val values = resolvedPoints.map { it.closeUsd }
        val min = values.minOrNull() ?: 0.0
        val max = values.maxOrNull() ?: 1.0
        val span = (max - min).takeIf { it > 0.0 } ?: (max * 0.01).coerceAtLeast(1e-9)

        val padX = 10.dp.toPx()
        val usableW = (size.width - padX * 2f).coerceAtLeast(1f)
        val stepX = usableW / (values.size - 1)
        val padY = size.height * 0.14f
        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

        val pts = values.mapIndexed { idx, v ->
            val norm = ((v - min) / span).toFloat().coerceIn(0f, 1f)
            Offset(padX + idx * stepX, size.height - padY - norm * usableH)
        }

        // Subtle opening price reference dashed hairline
        val openY = pts.first().y
        drawLine(
            color = VigilPalette.BorderSubtle.copy(alpha = 0.65f),
            start = Offset(0f, openY),
            end = Offset(size.width, openY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
        )

        val linePath = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]
                val curr = pts[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(pts.last().x, size.height)
            lineTo(pts.first().x, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.24f), Color.Transparent),
            ),
        )

        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )

        val focusIdx = activeIndex ?: pts.lastIndex
        val focusPt = pts[focusIdx]

        if (activeIndex != null) {
            drawLine(
                color = VigilPalette.InkPrimary.copy(alpha = 0.35f),
                start = Offset(focusPt.x, 0f),
                end = Offset(focusPt.x, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }

        drawCircle(
            color = lineColor.copy(alpha = 0.25f),
            radius = 9.dp.toPx(),
            center = focusPt,
        )
        drawCircle(
            color = lineColor,
            radius = 4.5.dp.toPx(),
            center = focusPt,
        )
    }
}

/**
 * Official CoinGecko + GeckoTerminal brand attribution footer (logo + clickable link
 * per CoinGecko Attribution Guide: https://brand.coingecko.com/resources/attribution-guide).
 */
@Composable
fun CoinGeckoFooter(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = VigilSpacing.lg, bottom = VigilSpacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
        Spacer(Modifier.height(4.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.xs))
                    .clickable { openUrl("https://www.coingecko.com?utm_source=vigil_seeker&utm_medium=referral") }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_coingecko),
                    contentDescription = "CoinGecko",
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape),
                )
                Text(
                    text = "Data by CoinGecko",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.xs))
                    .clickable { openUrl("https://www.geckoterminal.com?utm_source=vigil_seeker&utm_medium=referral") }
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_geckoterminal),
                    contentDescription = "GeckoTerminal",
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape),
                )
                Text(
                    text = "On-chain by GeckoTerminal",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                )
            }
        }
    }
}

// ---- Clean Tabular Formatters ----

fun riskToneColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilPalette.Safe
    RiskLevel.MODERATE -> VigilPalette.Caution
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilPalette.Danger
}

fun riskShortWord(level: RiskLevel): String = when (level) {
    RiskLevel.LOW -> "Clear"
    RiskLevel.MODERATE -> "Caution"
    RiskLevel.HIGH, RiskLevel.CRITICAL -> "Risky"
}

fun riskHumanHeadline(level: RiskLevel): String = when (level) {
    RiskLevel.LOW -> "No major red flags found"
    RiskLevel.MODERATE -> "Caution advised"
    RiskLevel.HIGH, RiskLevel.CRITICAL -> "High risk signals"
}

fun riskHumanSummary(
    level: RiskLevel,
    liquidityUsd: Double,
    top10HolderPct: Double? = null,
): String = when (level) {
    RiskLevel.LOW -> {
        if (top10HolderPct != null && top10HolderPct > 50.0) {
            "Supply locked with ${formatCompactUsd(liquidityUsd)} liquidity, though top 10 wallets hold ${String.format(Locale.US, "%.1f%%", top10HolderPct)}."
        } else {
            "Supply locked, wallets cannot be frozen, and ${formatCompactUsd(liquidityUsd)} liquidity is active."
        }
    }
    RiskLevel.MODERATE -> when {
        top10HolderPct != null && top10HolderPct > 50.0 && liquidityUsd >= 250_000.0 ->
            "Strong liquidity (${formatCompactUsd(liquidityUsd)}), but top 10 wallets hold ${String.format(Locale.US, "%.1f%%", top10HolderPct)}."
        liquidityUsd >= 250_000.0 ->
            "${formatCompactUsd(liquidityUsd)} liquidity active. Review holders and recent swaps before buying."
        else ->
            "Newer or thinner pool (${formatCompactUsd(liquidityUsd)}). Review top holders before buying."
    }
    RiskLevel.HIGH, RiskLevel.CRITICAL -> "Thin liquidity (${formatCompactUsd(liquidityUsd)}) or heavy selling pressure detected."
}

fun formatPriceUsd(price: Double): String =
    com.vigilseeker.app.util.PriceFormatter.formatUsdPrice(price)

fun formatFiat(currency: String, amount: Double): String =
    com.vigilseeker.app.util.PriceFormatter.formatFiatAmount(amount, currency)

fun formatCompactUsd(value: Double): String =
    com.vigilseeker.app.util.PriceFormatter.formatCompactUsd(value)

fun formatCompactCount(count: Long): String = when {
    count >= 1_000_000L -> String.format(Locale.US, "%.2fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}

fun formatTokenQuantity(amount: Double, symbol: String): String {
    if (!amount.isFinite()) return "0 $symbol"
    return "${com.vigilseeker.app.util.PriceFormatter.formatTokenQty(amount)} ${symbol.uppercase()}"
}

fun formatSignedPct(pct: Double): String =
    com.vigilseeker.app.util.PriceFormatter.formatSignedPct(pct)

fun shortAddress(addr: String): String =
    com.vigilseeker.app.util.PriceFormatter.shortAddress(addr, 5, 4)

fun formatUtcShort(epochSec: Long): String {
    if (epochSec <= 0L) return ""
    return runCatching {
        DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.getDefault())
            .withZone(java.time.ZoneId.systemDefault())
            .format(Instant.ofEpochSecond(epochSec))
    }.getOrDefault("")
}
