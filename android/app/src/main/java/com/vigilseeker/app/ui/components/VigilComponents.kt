package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.theme.VigilColors
import kotlin.math.abs

object Formatters {
    fun price(v: Double): String = when {
        v <= 0.0 -> "$0.00"
        v >= 10.0 -> "$${"%.2f".format(v)}"
        v >= 1.0 -> "$${"%.3f".format(v)}"
        v >= 0.01 -> "$${"%.4f".format(v)}"
        v >= 0.0001 -> "$${"%.6f".format(v)}"
        else -> "$${"%.8f".format(v)}"
    }

    fun compactUsd(v: Double): String = when {
        v >= 1_000_000_000.0 -> "$${"%.2f".format(v / 1_000_000_000.0)}B"
        v >= 1_000_000.0 -> "$${"%.2f".format(v / 1_000_000.0)}M"
        v >= 1_000.0 -> "$${"%.1f".format(v / 1_000.0)}K"
        else -> "$${"%.0f".format(v)}"
    }

    fun pct(v: Double): String {
        val sign = if (v >= 0) "+" else ""
        return "$sign${"%.1f".format(v)}%"
    }

    fun shortAddress(addr: String): String =
        if (addr.length > 10) "${addr.take(4)}…${addr.takeLast(4)}" else addr
}

fun riskAccentColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilColors.Emerald
    RiskLevel.MODERATE -> VigilColors.Amber
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilColors.Crimson
}

fun riskContainerColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilColors.EmeraldContainer
    RiskLevel.MODERATE -> VigilColors.AmberContainer
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilColors.CrimsonContainer
}

@Composable
fun RiskBadge(
    level: RiskLevel,
    riskScore: Int,
    modifier: Modifier = Modifier,
) {
    val fg = riskAccentColor(level)
    val bg = riskContainerColor(level)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(
            text = "${level.name} · $riskScore",
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}

@Composable
fun SparklineCanvas(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 1.8.dp,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: return@Canvas
        val maxVal = points.maxOrNull() ?: return@Canvas
        val range = if (abs(maxVal - minVal) < 1e-12) 1.0 else (maxVal - minVal)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = size.height * 0.12f
        val drawH = size.height - padY * 2f

        val path = Path()
        points.forEachIndexed { idx, value ->
            val x = idx * stepX
            val norm = ((value - minVal) / range).toFloat()
            val y = size.height - padY - norm * drawH
            if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(
                width = strokeWidth.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

@Composable
fun HealthArcGauge(
    healthScore: Int,
    riskLevel: RiskLevel,
    modifier: Modifier = Modifier.size(96.dp),
) {
    val color = riskAccentColor(riskLevel)
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = 8.dp.toPx()
            val inset = stroke / 2f
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(
                color = VigilColors.Border,
                startAngle = 140f,
                sweepAngle = 260f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                color = color,
                startAngle = 140f,
                sweepAngle = 260f * (healthScore.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$healthScore",
                color = VigilColors.TextPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            )
            Text(
                text = "HEALTH",
                color = VigilColors.TextMuted,
                fontSize = 9.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

@Composable
fun CoinGeckoAttributionFooter(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = VigilColors.Surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, VigilColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "Data Attribution",
                style = MaterialTheme.typography.labelMedium,
                color = VigilColors.TextSecondary,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Market data powered by CoinGecko",
                    style = MaterialTheme.typography.bodySmall,
                    color = VigilColors.Emerald,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable {
                        runCatching {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.coingecko.com/en/api")),
                            )
                        }
                    },
                )
            }
            Text(
                text = "On-chain Solana DEX pools provided by GeckoTerminal",
                style = MaterialTheme.typography.bodySmall,
                color = VigilColors.TextSecondary,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.geckoterminal.com")),
                        )
                    }
                },
            )
        }
    }
}

@Composable
fun VigilBottomBar(
    activeTab: VigilTab,
    onSelect: (VigilTab) -> Unit,
    activeAlertsCount: Int,
) {
    Surface(
        color = VigilColors.Surface,
        border = BorderStroke(1.dp, VigilColors.Border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val fg = if (selected) VigilColors.Emerald else VigilColors.TextSecondary
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) VigilColors.EmeraldContainer else Color.Transparent)
                        .clickable { onSelect(tab) }
                        .padding(vertical = 4.dp),
                ) {
                    TabIcon(tab = tab, tint = fg, badgeCount = if (tab == VigilTab.GUARDS) activeAlertsCount else 0)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tab.label,
                        color = fg,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TabIcon(tab: VigilTab, tint: Color, badgeCount: Int) {
    Box(contentAlignment = Alignment.TopEnd) {
        Canvas(modifier = Modifier.size(20.dp)) {
            val s = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val w = size.width
            val h = size.height
            when (tab) {
                VigilTab.RADAR -> {
                    drawCircle(color = tint, radius = w * 0.44f, style = s)
                    drawCircle(color = tint.copy(alpha = 0.55f), radius = w * 0.22f, style = s)
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.5f, h * 0.5f),
                        end = Offset(w * 0.84f, h * 0.22f),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
                VigilTab.PORTFOLIO -> {
                    val p = Path().apply {
                        moveTo(w * 0.12f, h * 0.25f)
                        lineTo(w * 0.88f, h * 0.25f)
                        lineTo(w * 0.88f, h * 0.80f)
                        lineTo(w * 0.12f, h * 0.80f)
                        close()
                    }
                    drawPath(p, color = tint, style = s)
                    drawCircle(color = tint, radius = 2.dp.toPx(), center = Offset(w * 0.72f, h * 0.52f))
                }
                VigilTab.GUARDS -> {
                    val p = Path().apply {
                        moveTo(w * 0.5f, h * 0.10f)
                        lineTo(w * 0.84f, h * 0.24f)
                        lineTo(w * 0.84f, h * 0.54f)
                        cubicTo(w * 0.84f, h * 0.74f, w * 0.68f, h * 0.86f, w * 0.5f, h * 0.92f)
                        cubicTo(w * 0.32f, h * 0.86f, w * 0.16f, h * 0.74f, w * 0.16f, h * 0.54f)
                        lineTo(w * 0.16f, h * 0.24f)
                        close()
                    }
                    drawPath(p, color = tint, style = s)
                }
                VigilTab.SEEKER -> {
                    val p = Path().apply {
                        moveTo(w * 0.26f, h * 0.10f)
                        lineTo(w * 0.74f, h * 0.10f)
                        lineTo(w * 0.74f, h * 0.90f)
                        lineTo(w * 0.26f, h * 0.90f)
                        close()
                    }
                    drawPath(p, color = tint, style = s)
                    drawLine(
                        color = tint,
                        start = Offset(w * 0.42f, h * 0.78f),
                        end = Offset(w * 0.58f, h * 0.78f),
                        strokeWidth = 1.8.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(VigilColors.Amber),
            )
        }
    }
}
