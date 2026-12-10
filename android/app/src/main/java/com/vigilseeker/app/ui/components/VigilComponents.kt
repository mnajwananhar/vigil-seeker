package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts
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
        v >= 1_000.0 -> "$${"%.0f".format(v / 1_000.0)}K"
        else -> "$${"%.0f".format(v)}"
    }

    fun pct(v: Double): String {
        val sign = if (v >= 0) "+" else ""
        return if (abs(v) >= 10.0) "$sign${"%.0f".format(v)}%" else "$sign${"%.1f".format(v)}%"
    }

    fun shortAddress(addr: String): String =
        if (addr.length > 10) "${addr.take(4)}…${addr.takeLast(4)}" else addr
}

fun riskAccentColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilColors.Safe
    RiskLevel.MODERATE -> VigilColors.Caution
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilColors.Danger
}

fun riskContainerColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> VigilColors.SafeContainer
    RiskLevel.MODERATE -> VigilColors.CautionContainer
    RiskLevel.HIGH, RiskLevel.CRITICAL -> VigilColors.DangerContainer
}

fun riskShortLabel(level: RiskLevel): String = when (level) {
    RiskLevel.LOW -> "LOW"
    RiskLevel.MODERATE -> "MOD"
    RiskLevel.HIGH -> "HIGH"
    RiskLevel.CRITICAL -> "CRIT"
}

/**
 * Custom circular Swiss Iron-Ink Token Medallion matching ui_target_radar.png 1:1.
 * Displays Solana vector mark for native SOL, and crisp Space Grotesk 2-letter monogram for SPL tokens.
 */
@Composable
fun TokenMedallion(
    symbol: String,
    size: Dp = 40.dp,
    isHighRisk: Boolean = false,
) {
    val clean = symbol.trim().uppercase()
    val bg = if (isHighRisk) VigilColors.Danger else VigilColors.InkButton
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center,
    ) {
        if (clean == "SOL") {
            Icon(
                painter = painterResource(R.drawable.ic_mark_solana),
                contentDescription = "SOL",
                tint = VigilColors.Surface,
                modifier = Modifier.size(size * 0.52f),
            )
        } else {
            val monogram = clean.filter { it.isLetterOrDigit() }.take(2).ifEmpty { "TK" }
            Text(
                text = monogram,
                color = VigilColors.Surface,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.34f).sp,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
            )
        }
    }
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
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = "${riskShortLabel(level)} $riskScore",
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = VigilFonts.Mono,
            maxLines = 1,
        )
    }
}

@Composable
fun OrderFlowBar(
    buys: Int,
    sells: Int,
    modifier: Modifier = Modifier,
) {
    val total = (buys + sells).coerceAtLeast(1)
    val buyFraction = (buys.toFloat() / total.toFloat()).coerceIn(0.06f, 0.94f)
    val sellPct = ((sells.toFloat() / total.toFloat()) * 100f).toInt()
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .height(4.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(VigilColors.Accent),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(buyFraction)
                    .height(4.dp)
                    .background(VigilColors.Safe),
            )
            Spacer(
                modifier = Modifier
                    .width(2.dp)
                    .height(4.dp)
                    .background(VigilColors.Surface),
            )
        }
        Text(
            text = "$sellPct%",
            color = if (sellPct >= 52) VigilColors.Danger else VigilColors.Accent,
            fontFamily = VigilFonts.Mono,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

@Composable
fun SparklineCanvas(
    points: List<Double>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 2.2.dp,
) {
    Canvas(modifier = modifier) {
        if (points.size < 2) return@Canvas
        val minVal = points.minOrNull() ?: return@Canvas
        val maxVal = points.maxOrNull() ?: return@Canvas
        val range = if (abs(maxVal - minVal) < 1e-12) 1.0 else (maxVal - minVal)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = size.height * 0.14f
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
    modifier: Modifier = Modifier.size(84.dp),
) {
    val color = riskAccentColor(riskLevel)
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val stroke = 7.dp.toPx()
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
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = VigilFonts.Mono,
            )
            Text(
                text = "HEALTH",
                color = VigilColors.TextMuted,
                fontSize = 9.sp,
                fontFamily = VigilFonts.Mono,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.8.sp,
            )
        }
    }
}

/**
 * Clean, quiet hairline attribution footer — mandatory clickable CoinGecko & GeckoTerminal links
 * without heavy card clutter.
 */
@Composable
fun CoinGeckoAttributionFooter(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Data by",
                fontFamily = VigilFonts.Sans,
                fontSize = 11.sp,
                color = VigilColors.TextMuted,
            )
            Text(
                text = "CoinGecko",
                fontFamily = VigilFonts.Sans,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = VigilColors.TextPrimary,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable {
                    runCatching {
                        ctx.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.coingecko.com/en/api")),
                        )
                    }
                },
            )
            Text(
                text = "·",
                fontSize = 11.sp,
                color = VigilColors.TextMuted,
            )
            Text(
                text = "GeckoTerminal",
                fontFamily = VigilFonts.Sans,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = VigilColors.TextPrimary,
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
        shadowElevation = 0.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VigilTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val fg = if (selected) VigilColors.Accent else VigilColors.TextSecondary
                    val iconRes = when (tab) {
                        VigilTab.RADAR -> R.drawable.ic_nav_radar
                        VigilTab.PORTFOLIO -> R.drawable.ic_nav_wallet
                        VigilTab.GUARDS -> R.drawable.ic_nav_guards
                        VigilTab.SEEKER -> R.drawable.ic_nav_seeker
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(54.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelect(tab) }
                            .padding(vertical = 4.dp),
                    ) {
                        Box(contentAlignment = Alignment.TopEnd) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = tab.label,
                                tint = fg,
                                modifier = Modifier.size(22.dp),
                            )
                            if (tab == VigilTab.GUARDS && activeAlertsCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(VigilColors.Accent),
                                )
                            }
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = tab.label,
                            color = fg,
                            fontFamily = VigilFonts.Sans,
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
}
