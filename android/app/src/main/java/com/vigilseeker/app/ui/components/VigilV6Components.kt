package com.vigilseeker.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import com.vigilseeker.app.util.HapticEngine
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.SnackbarMessage
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.HolderDistribution
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * 44dp Squircle Token Avatar with crisp bottom-right safety emblem (pump.fun / Phantom craft).
 */
@Composable
fun VigilTokenAvatarWithSafety(
    symbol: String,
    imageUrl: String?,
    riskLevel: RiskLevel,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val badgeColor = riskToneColor(riskLevel)
    val iconRes = when (riskLevel) {
        RiskLevel.LOW -> R.drawable.ic_check_circle
        RiskLevel.MODERATE -> R.drawable.ic_risk_warning
        RiskLevel.HIGH, RiskLevel.CRITICAL -> R.drawable.ic_risk_warning
    }
    Box(modifier = modifier.size(size)) {
        VigilTokenAvatar(
            symbol = symbol,
            imageUrl = imageUrl,
            size = size,
            shape = RoundedCornerShape(12.dp),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .size(15.dp)
                .clip(CircleShape)
                .background(badgeColor)
                .border(1.5.dp, VigilPalette.Canvas, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = androidx.compose.ui.res.painterResource(iconRes),
                contentDescription = riskShortWord(riskLevel),
                tint = VigilPalette.Canvas,
                modifier = Modifier.size(9.dp),
            )
        }
    }
}

/**
 * Bespoke CNC-machined dark-titanium metallic safety seal (Clear / Caution / Danger).
 */
@Composable
fun VigilSafetySealImage(
    riskLevel: RiskLevel,
    size: Dp = 76.dp,
    modifier: Modifier = Modifier,
) {
    val mood = when (riskLevel) {
        RiskLevel.LOW -> VexMood.SAFE
        RiskLevel.MODERATE -> VexMood.CALM
        RiskLevel.HIGH, RiskLevel.CRITICAL -> VexMood.ALERT
    }
    VexMascot(
        mood = mood,
        size = size,
        interactive = size >= 56.dp,
        showShadow = size >= 58.dp,
        modifier = modifier,
    )
}

/**
 * Borderless 3x4 tactile numeric keypad (Jupiter Mobile / Uniswap / Revolut craft).
 * Eliminates Android IME reflow jank on Swap & Pay screens.
 */
@Composable
fun VigilNumericKeypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val rows = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "DEL"),
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                row.forEach { key ->
                    val interaction = remember { MutableInteractionSource() }
                    val pressed by interaction.collectIsPressedAsState()
                    val scale by animateFloatAsState(
                        targetValue = if (pressed) 0.92f else 1f,
                        animationSpec = tween(110, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)),
                        label = "key_scale_$key",
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (pressed) VigilPalette.SurfaceMid else Color.Transparent)
                            .clickable(
                                interactionSource = interaction,
                                indication = null,
                            ) {
                                HapticEngine.pulseTick(ctx)
                                if (key == "DEL") onBackspace() else onDigit(key)
                            },
                    ) {
                        if (key == "DEL") {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(R.drawable.ic_v_backspace),
                                contentDescription = "Delete digit",
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(22.dp),
                            )
                        } else {
                            Text(
                                text = key,
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 24.sp,
                                style = MaterialTheme.typography.titleLarge,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Isolated per-row live price text (`tnum`, subscript memecoin zeros, 300ms tick flash).
 */
@Composable
fun VigilLivePriceText(
    basePriceUsd: Double,
    liveTick: LivePriceTick?,
    fontSizeSp: Float = 15f,
    fontWeight: FontWeight = FontWeight.SemiBold,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    modifier: Modifier = Modifier,
) {
    val displayPrice = liveTick?.priceUsd?.takeIf { it > 0.0 } ?: basePriceUsd
    var flashColor by remember { mutableStateOf<Color?>(null) }

    LaunchedEffect(liveTick?.updatedAtMs) {
        val prev = liveTick?.previousPriceUsd
        val curr = liveTick?.priceUsd
        if (prev != null && curr != null && prev > 0.0 && curr != prev) {
            flashColor = if (curr > prev) VigilPalette.Safe else VigilPalette.Danger
            delay(300L)
            flashColor = null
        }
    }

    val animatedColor by animateColorAsState(
        targetValue = flashColor ?: VigilPalette.InkPrimary,
        animationSpec = tween(200),
        label = "live_price_flash",
    )

    Text(
        text = PriceFormatter.formatDisplayPrice(displayPrice, currency, usdToFiatRate),
        color = animatedColor,
        style = MaterialTheme.typography.labelLarge.copy(
            fontFamily = VigilFonts.Display,
            fontWeight = fontWeight,
            fontSize = fontSizeSp.sp,
            letterSpacing = if (fontSizeSp >= 28f) (-1.0).sp else (-0.25).sp,
            fontFeatureSettings = "tnum",
        ),
        maxLines = 1,
        modifier = modifier,
    )
}

/**
 * Borderless tonal Supply Distribution Bar (Top 10 | 11–30 | 31–50 | Rest).
 */
@Composable
fun VigilHolderDistributionBar(
    distribution: HolderDistribution,
    modifier: Modifier = Modifier,
) {
    val t10 = distribution.top10Pct.coerceIn(0.0, 100.0).toFloat()
    val r11 = distribution.rank11to30Pct.coerceIn(0.0, 100.0).toFloat()
    val r31 = distribution.rank31to50Pct.coerceIn(0.0, 100.0).toFloat()
    val rest = distribution.restPct.coerceIn(0.0, 100.0).toFloat()
    val sum = (t10 + r11 + r31 + rest).coerceAtLeast(1f)

    val top10Color = when {
        t10 >= 65f -> VigilPalette.Danger
        t10 >= 40f -> VigilPalette.Caution
        else -> VigilPalette.Safe
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.lg),
        color = VigilPalette.SurfaceLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Supply Distribution",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = "Top 10 hold ${String.format(Locale.US, "%.1f%%", t10)}",
                    color = top10Color,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                if (t10 > 0.5f) Box(modifier = Modifier.weight(t10 / sum).height(8.dp).background(top10Color))
                if (r11 > 0.5f) Box(modifier = Modifier.weight(r11 / sum).height(8.dp).background(VigilPalette.Volt.copy(alpha = 0.78f)))
                if (r31 > 0.5f) Box(modifier = Modifier.weight(r31 / sum).height(8.dp).background(VigilPalette.InkMuted))
                if (rest > 0.5f) Box(modifier = Modifier.weight(rest / sum).height(8.dp).background(VigilPalette.SurfaceHigh))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                DistLegendItem("Top 10", t10, top10Color)
                DistLegendItem("11-30", r11, VigilPalette.Volt.copy(alpha = 0.85f))
                DistLegendItem("31-50", r31, VigilPalette.InkMuted)
                DistLegendItem("Rest", rest, VigilPalette.SurfaceElevated)
            }
        }
    }
}

@Composable
private fun DistLegendItem(label: String, pct: Float, barColor: Color) {
    Column(horizontalAlignment = Alignment.Start, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .width(16.dp)
                .height(3.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(barColor),
        )
        Text(text = label, color = VigilPalette.InkMuted, fontSize = 11.sp)
        Text(
            text = String.format(Locale.US, "%.1f%%", pct),
            color = VigilPalette.InkPrimary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

/**
 * Clean borderless Alert Target Preview Chart (Now & Target pinned cleanly ABOVE the plot — ZERO overlap!).
 */
@Composable
fun AlertTargetPreviewChart(
    currentPrice: Double,
    targetPrice: Double?,
    sparkline: List<Double>,
    modifier: Modifier = Modifier,
) {
    val curve = remember(currentPrice, sparkline) {
        if (sparkline.size >= 4) sparkline
        else {
            val base = currentPrice.takeIf { it > 0.0 } ?: 1.0
            listOf(base * 0.96, base * 0.985, base * 0.972, base * 1.01, base * 0.992, base)
        }
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.lg),
        color = VigilPalette.SurfaceLow,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Now ${PriceFormatter.formatUsdPrice(currentPrice)}",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (targetPrice != null && targetPrice > 0.0) {
                    Text(
                        text = "Target ${PriceFormatter.formatUsdPrice(targetPrice)}",
                        color = VigilPalette.Volt,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Canvas(modifier = Modifier.fillMaxWidth().height(84.dp)) {
                val allVals = buildList {
                    addAll(curve)
                    if (targetPrice != null && targetPrice > 0.0) add(targetPrice)
                }
                val rawMin = allVals.minOrNull() ?: 0.0
                val rawMax = allVals.maxOrNull() ?: 1.0
                val pad = ((rawMax - rawMin) * 0.16).coerceAtLeast(rawMax * 0.015).coerceAtLeast(1e-9)
                val min = rawMin - pad
                val max = rawMax + pad
                val span = (max - min).coerceAtLeast(1e-9)

                fun yFor(v: Double): Float {
                    val norm = ((v - min) / span).toFloat().coerceIn(0f, 1f)
                    return size.height - norm * size.height
                }

                val stepX = size.width / (curve.size - 1).coerceAtLeast(1)
                val pts = curve.mapIndexed { idx, v -> Offset(idx * stepX, yFor(v)) }

                val path = Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) {
                        val prev = pts[i - 1]
                        val curr = pts[i]
                        val mid = (prev.x + curr.x) / 2f
                        cubicTo(mid, prev.y, mid, curr.y, curr.x, curr.y)
                    }
                }
                val fill = Path().apply {
                    addPath(path)
                    lineTo(pts.last().x, size.height)
                    lineTo(pts.first().x, size.height)
                    close()
                }
                drawPath(
                    path = fill,
                    brush = Brush.verticalGradient(
                        listOf(VigilPalette.Safe.copy(alpha = 0.14f), Color.Transparent),
                    ),
                )
                drawPath(
                    path = path,
                    color = VigilPalette.Safe,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawCircle(color = VigilPalette.Safe, radius = 3.5.dp.toPx(), center = pts.last())

                if (targetPrice != null && targetPrice > 0.0) {
                    val ty = yFor(targetPrice)
                    val nodeX = 11.dp.toPx()
                    drawLine(
                        color = VigilPalette.Volt.copy(alpha = 0.85f),
                        start = Offset(nodeX + 8.dp.toPx(), ty),
                        end = Offset(size.width, ty),
                        strokeWidth = 1.6.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)),
                    )
                    // Precision glowing target node anchored cleanly on left of dashed target rail
                    drawCircle(
                        color = VigilPalette.Volt.copy(alpha = 0.22f),
                        radius = 10.dp.toPx(),
                        center = Offset(nodeX, ty),
                    )
                    drawCircle(
                        color = VigilPalette.Volt,
                        radius = 5.dp.toPx(),
                        center = Offset(nodeX, ty),
                    )
                    drawCircle(
                        color = VigilPalette.Canvas,
                        radius = 2.dp.toPx(),
                        center = Offset(nodeX, ty),
                    )
                }
            }
        }
    }
}

/**
 * Precision 280-degree Portfolio Safety Seal Ring matching TokenDossierSheet 1:1
 * (uses bespoke VIGIL Safety Seal mascot instead of numeric score; rendered ONLY when holdings > 0).
 */
@Composable
fun VigilPortfolioHealthGauge(
    healthScore: Int,
    highRiskCount: Int,
    totalValueUsd: Double,
    tokenCount: Int,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    masked: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val clamped = healthScore.coerceIn(0, 100)
    val riskLevel = when {
        highRiskCount >= 2 || clamped < 55 -> RiskLevel.CRITICAL
        highRiskCount == 1 || clamped < 80 -> RiskLevel.MODERATE
        else -> RiskLevel.LOW
    }
    val tone = when (riskLevel) {
        RiskLevel.LOW -> VigilPalette.Safe
        RiskLevel.MODERATE -> VigilPalette.Caution
        RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilPalette.Danger
    }
    val statusText = when {
        highRiskCount >= 2 -> "$highRiskCount risky tokens found"
        highRiskCount == 1 -> "1 flagged holding"
        riskLevel == RiskLevel.CRITICAL -> "Portfolio needs review"
        riskLevel == RiskLevel.MODERATE -> "Review holdings"
        else -> "Holdings clear"
    }
    var armed by remember(clamped) { mutableStateOf(false) }
    LaunchedEffect(clamped) { armed = true }
    val targetSweep = ((clamped / 100f) * 280f).coerceIn(22f, 280f)
    val sweepAnim by animateFloatAsState(
        targetValue = if (armed) targetSweep else 22f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
        label = "portfolio_health_arc",
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier.size(84.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val sw = 4.dp.toPx()
                val inset = sw / 2f + 1.dp.toPx()
                val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                val topLeft = Offset(inset, inset)
                drawArc(
                    color = VigilPalette.SurfaceHigh,
                    startAngle = 130f,
                    sweepAngle = 280f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
                drawArc(
                    color = tone,
                    startAngle = 130f,
                    sweepAngle = sweepAnim,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = sw, cap = StrokeCap.Round),
                )
            }
            VigilSafetySealImage(riskLevel = riskLevel, size = 60.dp)
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = statusText,
                color = tone,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
            Text(
                text = if (masked) {
                    "$tokenCount ${if (tokenCount == 1) "asset" else "assets"} monitored"
                } else {
                    "${PriceFormatter.formatCompactDisplay(totalValueUsd, currency, usdToFiatRate)} across $tokenCount ${if (tokenCount == 1) "asset" else "assets"}"
                },
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/**
 * Top-layer actionable Snackbar with VIGIL custom vector icon & Undo / Retry action.
 */
@Composable
fun VigilActionSnackbar(
    message: SnackbarMessage,
    onAction: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        color = if (message.isError) VigilPalette.DangerSurface else VigilPalette.SurfaceElevated,
        shape = RoundedCornerShape(14.dp),
        border = if (message.isError) BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.45f)) else null,
        shadowElevation = 18.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable { onDismiss() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Icon(
                    painter = androidx.compose.ui.res.painterResource(if (message.isError) R.drawable.ic_risk_warning else R.drawable.ic_check_circle),
                    contentDescription = null,
                    tint = if (message.isError) VigilPalette.Danger else VigilPalette.Safe,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = message.text,
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!message.actionLabel.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    text = message.actionLabel,
                    color = VigilPalette.Volt,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onAction() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

/**
 * Native dark confirmation dialog with Inverted-Safety Honeypot guard variant.
 */
@Composable
fun VigilConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    cancelLabel: String = "Cancel",
    destructive: Boolean = false,
    invertedDangerGuard: Boolean = false,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = VigilPalette.SurfaceMid,
        titleContentColor = if (invertedDangerGuard) VigilPalette.Danger else VigilPalette.InkPrimary,
        textContentColor = VigilPalette.InkSecondary,
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = title,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
            )
        },
        text = {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                lineHeight = 20.sp,
            )
        },
        confirmButton = {
            if (invertedDangerGuard) {
                Button(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.DangerSurface,
                        contentColor = VigilPalette.Danger,
                    ),
                ) {
                    Text(cancelLabel, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(12.dp),
                    border = if (destructive) BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)) else null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (destructive) VigilPalette.DangerSurface else VigilPalette.ActionPrimary,
                        contentColor = if (destructive) VigilPalette.Danger else VigilPalette.OnActionPrimary,
                    ),
                ) {
                    Text(confirmLabel, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            if (invertedDangerGuard) {
                OutlinedButton(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                ) {
                    Text(confirmLabel, color = VigilPalette.InkSecondary)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(cancelLabel, color = VigilPalette.InkSecondary)
                }
            }
        },
    )
}

@Composable
fun VigilSkeletonBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(12.dp),
) {
    val transition = rememberInfiniteTransition(label = "skeleton_pulse")
    val alpha by transition.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.72f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeleton_alpha",
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(VigilPalette.SurfaceMid.copy(alpha = alpha)),
    )
}
