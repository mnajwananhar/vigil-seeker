package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.OhlcvPoint
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.RiskSignal
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.ui.theme.VigilColors
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TokenAuditSheet(
    pool: PoolRadarItem?,
    audit: TokenAuditResult?,
    activeTimeframe: ChartTimeframe,
    isLoading: Boolean,
    error: String?,
    isWalletConnected: Boolean,
    onDismiss: () -> Unit,
    onSelectTimeframe: (ChartTimeframe) -> Unit,
    onArmGuard: (symbol: String, mint: String, condition: GuardCondition, threshold: Double) -> Unit,
    onSignAttestation: (symbol: String, riskScore: Int, level: RiskLevel) -> Unit,
    onStampOnChain: (symbol: String, riskScore: Int, level: RiskLevel) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VigilColors.Surface,
        contentColor = VigilColors.TextPrimary,
    ) {
        val symbol = audit?.symbol ?: pool?.symbol ?: "TOKEN"
        val name = audit?.name ?: pool?.name ?: "Auditing Solana Mint"
        val mint = audit?.tokenAddress ?: pool?.tokenAddress.orEmpty()
        val priceUsd = audit?.priceUsd ?: pool?.priceUsd ?: 0.0
        val change24h = audit?.priceChange24h ?: pool?.priceChange24h ?: 0.0
        val liquidityUsd = audit?.totalLiquidityUsd ?: pool?.liquidityUsd ?: 0.0
        val volumeUsd = audit?.volume24hUsd ?: pool?.volume24hUsd ?: 0.0
        val fdvUsd = audit?.fdvUsd ?: pool?.fdvUsd ?: 0.0
        val riskScore = audit?.riskScore ?: pool?.riskScore ?: 0
        val healthScore = audit?.healthScore ?: pool?.healthScore ?: 100
        val riskLevel = audit?.riskLevel ?: pool?.riskLevel ?: RiskLevel.LOW
        val signals: List<RiskSignal> = audit?.signals ?: pool?.signals ?: emptyList()

        val ohlcvPoints: List<OhlcvPoint> = remember(audit, pool) {
            val pts = audit?.ohlcvPoints.orEmpty()
            if (pts.size >= 2) pts
            else {
                val raw = audit?.ohlcvClose?.takeIf { it.size >= 2 } ?: pool?.sparkline ?: emptyList()
                val nowSec = System.currentTimeMillis() / 1000L
                raw.mapIndexed { idx, v -> OhlcvPoint(nowSec - (raw.size - 1 - idx) * 3600L, v) }
            }
        }
        var scrubIndex by remember(ohlcvPoints) { mutableStateOf<Int?>(null) }
        val activePoint = scrubIndex?.let { ohlcvPoints.getOrNull(it) }
        val displayPrice = activePoint?.closeUsd ?: priceUsd

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = symbol,
                        style = MaterialTheme.typography.headlineMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "$name · ${Formatters.shortAddress(mint)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                    )
                }
                HealthArcGauge(healthScore = healthScore, riskLevel = riskLevel)
            }

            if (isLoading && pool == null && audit == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = VigilColors.Emerald, strokeWidth = 2.5.dp)
                }
            } else if (error != null && pool == null && audit == null) {
                Text(text = error, color = VigilColors.Crimson, style = MaterialTheme.typography.bodyMedium)
            } else {
                // Interactive Touch-Scrubbing Multi-Timeframe Chart Card
                Surface(
                    color = VigilColors.Ground,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, VigilColors.Border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column {
                                Text(
                                    text = Formatters.price(displayPrice),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (activePoint != null) VigilColors.Emerald else VigilColors.TextPrimary,
                                )
                                Text(
                                    text = if (activePoint != null && activePoint.timestampSec > 0) {
                                        val fmt = DateTimeFormatter.ofPattern("MMM dd · HH:mm 'UTC'")
                                            .withZone(ZoneOffset.UTC)
                                        "Candle: ${fmt.format(Instant.ofEpochSecond(activePoint.timestampSec))}"
                                    } else {
                                        "24h ${Formatters.pct(change24h)} · Drag chart to scrub"
                                    },
                                    color = if (activePoint != null) VigilColors.TextSecondary
                                    else if (change24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                )
                            }
                            RiskBadge(level = riskLevel, riskScore = riskScore)
                        }

                        // 1H | 24H | 7D Timeframe Switcher
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ChartTimeframe.entries.forEach { tf ->
                                val selected = tf == activeTimeframe
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (selected) VigilColors.EmeraldContainer else VigilColors.Surface)
                                        .clickable {
                                            scrubIndex = null
                                            onSelectTimeframe(tf)
                                        }
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text(
                                        text = tf.label,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) VigilColors.Emerald else VigilColors.TextSecondary,
                                    )
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (isLoading) {
                                Text(
                                    text = "SYNCING...",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = VigilColors.Emerald,
                                )
                            }
                        }

                        if (ohlcvPoints.size >= 2) {
                            ScrubbableOhlcvCanvas(
                                points = ohlcvPoints,
                                selectedIndex = scrubIndex,
                                lineColor = if (change24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                                onSelectIndex = { scrubIndex = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp),
                            )
                        }
                    }
                }

                // CoinGecko Global Spot vs Solana DEX Pool Spread Bar (Cross-Source Arbitrage/Manipulation Check!)
                if (audit?.coingeckoGlobalPriceUsd != null && audit.dexSpreadPct != null) {
                    val spread = audit.dexSpreadPct
                    val dislocated = abs(spread) >= 2.5
                    val accent = if (dislocated) VigilColors.Amber else VigilColors.Emerald
                    Surface(
                        color = if (dislocated) VigilColors.AmberContainer else VigilColors.EmeraldContainer,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "COINGECKO GLOBAL vs SOLANA DEX",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                )
                                Text(
                                    text = "Global ${Formatters.price(audit.coingeckoGlobalPriceUsd)} · DEX ${Formatters.price(priceUsd)}",
                                    fontSize = 12.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                            Text(
                                text = "${if (spread >= 0) "+" else ""}${"%.2f".format(spread)}%",
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                            )
                        }
                    }
                }

                // Telemetry Grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricCell("Liquidity", Formatters.compactUsd(liquidityUsd), Modifier.weight(1f))
                    MetricCell("24h Volume", Formatters.compactUsd(volumeUsd), Modifier.weight(1f))
                    MetricCell("FDV", Formatters.compactUsd(fdvUsd), Modifier.weight(1f))
                }

                // Itemized Risk Breakdown
                Text(
                    text = "Risk Breakdown (CoinGecko / GeckoTerminal)",
                    style = MaterialTheme.typography.titleMedium,
                    color = VigilColors.TextPrimary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    signals.forEach { signal ->
                        val accent = riskAccentColor(signal.severity)
                        Surface(
                            color = VigilColors.Ground,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = signal.label,
                                        color = accent,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    if (signal.penalty > 0) {
                                        Text(
                                            text = "+${signal.penalty} risk",
                                            color = accent,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                                Text(
                                    text = signal.detail,
                                    color = VigilColors.TextSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }

                // Actions
                Spacer(Modifier.height(2.dp))
                Button(
                    onClick = {
                        val dropTarget = if (priceUsd > 0) priceUsd * 0.90 else 50.0
                        onArmGuard(symbol, mint, GuardCondition.PRICE_BELOW, dropTarget)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilColors.Emerald,
                        contentColor = Color(0xFF061A12),
                    ),
                ) {
                    Text("Arm -10% Drop Guard Alert", fontWeight = FontWeight.SemiBold)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(
                        onClick = { onSignAttestation(symbol, riskScore, riskLevel) },
                        enabled = isWalletConnected,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(1.dp, VigilColors.Border),
                    ) {
                        Text(
                            text = if (isWalletConnected) "Sign Proof" else "Connect Wallet",
                            fontSize = 12.sp,
                            maxLines = 1,
                            color = if (isWalletConnected) VigilColors.TextPrimary else VigilColors.TextMuted,
                        )
                    }
                    OutlinedButton(
                        onClick = { onStampOnChain(symbol, riskScore, riskLevel) },
                        enabled = isWalletConnected,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(1.dp, VigilColors.Emerald.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = "Devnet Memo Tx",
                            fontSize = 12.sp,
                            maxLines = 1,
                            color = if (isWalletConnected) VigilColors.Emerald else VigilColors.TextMuted,
                        )
                    }
                }

                Text(
                    text = audit?.attribution
                        ?: "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal",
                    style = MaterialTheme.typography.bodySmall,
                    color = VigilColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun ScrubbableOhlcvCanvas(
    points: List<OhlcvPoint>,
    selectedIndex: Int?,
    lineColor: Color,
    onSelectIndex: (Int?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .pointerInput(points) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                    onSelectIndex((frac * (points.size - 1)).roundToInt())
                }
            }
            .pointerInput(points) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, _ ->
                        val frac = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                        onSelectIndex((frac * (points.size - 1)).roundToInt())
                    },
                )
            },
    ) {
        if (points.size < 2) return@Canvas
        val values = points.map { it.closeUsd }
        val minVal = values.minOrNull() ?: return@Canvas
        val maxVal = values.maxOrNull() ?: return@Canvas
        val range = if (abs(maxVal - minVal) < 1e-12) 1.0 else (maxVal - minVal)
        val stepX = size.width / (points.size - 1).coerceAtLeast(1)
        val padY = size.height * 0.14f
        val drawH = size.height - padY * 2f

        val coords = values.mapIndexed { idx, v ->
            val x = idx * stepX
            val norm = ((v - minVal) / range).toFloat()
            val y = size.height - padY - norm * drawH
            Offset(x, y)
        }

        val path = Path()
        coords.forEachIndexed { idx, pt ->
            if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
        }
        drawPath(
            path = path,
            color = lineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        selectedIndex?.let { idx ->
            coords.getOrNull(idx)?.let { pt ->
                drawLine(
                    color = VigilColors.TextSecondary.copy(alpha = 0.6f),
                    start = Offset(pt.x, 0f),
                    end = Offset(pt.x, size.height),
                    strokeWidth = 1.2.dp.toPx(),
                )
                drawCircle(
                    color = VigilColors.Emerald,
                    radius = 5.5.dp.toPx(),
                    center = pt,
                )
                drawCircle(
                    color = VigilColors.Ground,
                    radius = 2.4.dp.toPx(),
                    center = pt,
                )
            }
        }
    }
}

@Composable
private fun MetricCell(label: String, value: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(VigilColors.Ground)
            .padding(horizontal = 10.dp, vertical = 10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = label, fontSize = 11.sp, color = VigilColors.TextMuted)
            Text(
                text = value,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = VigilColors.TextPrimary,
            )
        }
    }
}
