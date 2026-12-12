package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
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
import com.vigilseeker.app.util.HapticEngine
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Atmospheric carbon-obsidian backdrop with a single whisper-subtle Signal Volt
 * optical vignette at top-right. Zero neon glow, zero muddy gray wash.
 */
@Composable
fun VigilCanvasBackdrop(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(VigilPalette.Canvas),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        VigilPalette.Volt.copy(alpha = 0.055f),
                        VigilPalette.Volt.copy(alpha = 0.015f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.92f, size.height * 0.04f),
                    radius = size.width * 0.85f,
                ),
            )
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF1A2332).copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    center = Offset(size.width * 0.08f, size.height * 0.42f),
                    radius = size.width * 0.72f,
                ),
            )
        }
    }
}

/**
 * Floating obsidian bottom navigation dock with crisp 48dp touch targets and a
 * razor-sharp Signal Volt active indicator bar.
 */
@Composable
fun VigilBottomDock(
    activeTab: VigilTab,
    onSelect: (VigilTab) -> Unit,
    activeAlertsCount: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.22f to VigilPalette.Canvas.copy(alpha = 0.94f),
                    0.48f to VigilPalette.Canvas,
                    1f to VigilPalette.Canvas,
                ),
            )
            .navigationBarsPadding()
            .padding(horizontal = VigilSpacing.md, vertical = VigilSpacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            color = VigilPalette.SurfaceLow.copy(alpha = 0.96f),
            shape = RoundedCornerShape(VigilRadius.full),
            border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
            shadowElevation = 18.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VigilTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val iconRes = when (tab) {
                        VigilTab.PULSE -> R.drawable.ic_nav_radar
                        VigilTab.SCAN -> R.drawable.ic_action_scan
                        VigilTab.ALERTS -> R.drawable.ic_nav_guards
                        VigilTab.VAULT -> R.drawable.ic_nav_wallet
                    }
                    val contentColor = if (selected) VigilPalette.OnVolt else VigilPalette.InkSecondary

                    Surface(
                        color = if (selected) VigilPalette.Volt else Color.Transparent,
                        shape = RoundedCornerShape(VigilRadius.full),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable { onSelect(tab) },
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        ) {
                            Icon(
                                painter = painterResource(iconRes),
                                contentDescription = tab.label,
                                tint = contentColor,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = tab.label,
                                color = contentColor,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Clip,
                            )
                            if (tab == VigilTab.ALERTS && activeAlertsCount > 0 && !selected) {
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "$activeAlertsCount",
                                    color = VigilPalette.Volt,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun VigilTokenAvatar(
    symbol: String,
    imageUrl: String?,
    size: Dp = 38.dp,
    modifier: Modifier = Modifier,
) {
    val bundled = when (symbol.uppercase()) {
        "SOL", "WSOL" -> R.drawable.token_sol
        "SKR" -> R.drawable.token_skr
        "JUP" -> R.drawable.token_jup
        "BONK" -> R.drawable.token_bonk
        "USDC" -> R.drawable.token_usdc
        else -> null
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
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
        Color(0xFF1F2D27),
        Color(0xFF28261B),
        Color(0xFF1D2634),
        Color(0xFF2A1F2D),
        Color(0xFF2A221D),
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
 * Clean CoinGecko + GeckoTerminal brand attribution footer (required by hackathon rules).
 * Zero middot concatenation.
 */
@Composable
fun CoinGeckoFooter(modifier: Modifier = Modifier) {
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
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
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
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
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
    RiskLevel.MODERATE -> "Newer or thinner pool (${formatCompactUsd(liquidityUsd)}). Review top holders before buying."
    RiskLevel.HIGH, RiskLevel.CRITICAL -> "Thin liquidity (${formatCompactUsd(liquidityUsd)}) or heavy selling pressure detected."
}

fun formatPriceUsd(price: Double): String {
    if (!price.isFinite() || price <= 0.0) return "$0.00"
    return when {
        price >= 1000.0 -> String.format(Locale.US, "$%,.2f", price)
        price >= 1.0 -> String.format(Locale.US, "$%.2f", price)
        price >= 0.01 -> String.format(Locale.US, "$%.4f", price)
        price >= 0.0001 -> String.format(Locale.US, "$%.6f", price)
        else -> String.format(Locale.US, "$%.8f", price)
    }
}

fun formatFiat(currency: String, amount: Double): String {
    if (!amount.isFinite()) return "0"
    return when (currency.uppercase()) {
        "IDR" -> String.format(Locale.US, "Rp %,.0f", amount)
        "JPY" -> String.format(Locale.US, "¥%,.0f", amount)
        "EUR" -> String.format(Locale.US, "€%,.2f", amount)
        "GBP" -> String.format(Locale.US, "£%,.2f", amount)
        "SGD" -> String.format(Locale.US, "S$%,.2f", amount)
        else -> String.format(Locale.US, "$%,.2f", amount)
    }
}

fun formatCompactUsd(value: Double): String {
    if (!value.isFinite() || value <= 0.0) return "$0.00"
    return when {
        value >= 1_000_000_000.0 -> String.format(Locale.US, "$%.2fB", value / 1_000_000_000.0)
        value >= 1_000_000.0 -> String.format(Locale.US, "$%.2fM", value / 1_000_000.0)
        value >= 1_000.0 -> String.format(Locale.US, "$%.1fK", value / 1_000.0)
        value >= 10.0 -> String.format(Locale.US, "$%.0f", value)
        else -> String.format(Locale.US, "$%.2f", value)
    }
}

fun formatCompactCount(count: Long): String = when {
    count >= 1_000_000L -> String.format(Locale.US, "%.2fM", count / 1_000_000.0)
    count >= 1_000L -> String.format(Locale.US, "%.1fK", count / 1_000.0)
    else -> count.toString()
}

fun formatTokenQuantity(amount: Double, symbol: String): String {
    if (!amount.isFinite()) return "0 $symbol"
    val num = when {
        amount >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", amount / 1_000_000_000.0)
        amount >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", amount / 1_000_000.0)
        amount >= 10_000.0 -> String.format(Locale.US, "%,.0f", amount)
        amount >= 100.0 -> String.format(Locale.US, "%,.1f", amount)
        amount >= 1.0 -> String.format(Locale.US, "%.2f", amount)
        else -> String.format(Locale.US, "%.4f", amount)
    }
    return "$num ${symbol.uppercase()}"
}

fun formatSignedPct(pct: Double): String {
    if (!pct.isFinite()) return "0.0%"
    val sign = if (pct >= 0.0) "+" else ""
    return String.format(Locale.US, "%s%.2f%%", sign, pct)
}

fun shortAddress(addr: String): String {
    if (addr.length <= 12) return addr
    return "${addr.take(5)}...${addr.takeLast(4)}"
}

fun formatUtcShort(epochSec: Long): String {
    if (epochSec <= 0L) return ""
    return runCatching {
        DateTimeFormatter.ofPattern("MMM d HH:mm 'UTC'", Locale.US)
            .withZone(ZoneOffset.UTC)
            .format(Instant.ofEpochSecond(epochSec))
    }.getOrDefault("")
}
