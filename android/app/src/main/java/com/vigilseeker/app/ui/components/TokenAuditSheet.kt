package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.OhlcvPoint
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.RiskSignal
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts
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
        containerColor = VigilColors.Ground,
        contentColor = VigilColors.TextPrimary,
    ) {
        val symbol = audit?.symbol ?: pool?.symbol ?: "TOKEN"
        val name = audit?.name ?: pool?.name ?: "Solana Mint"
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
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Header: TokenMedallion + Symbol/Mint + Precision Health Arc Gauge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TokenMedallion(
                        symbol = symbol,
                        size = 44.dp,
                        isHighRisk = riskLevel == RiskLevel.HIGH || riskLevel == RiskLevel.CRITICAL,
                    )
                    Column {
                        Text(
                            text = symbol,
                            style = MaterialTheme.typography.headlineMedium,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "$name · ${Formatters.shortAddress(mint)}",
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.sp,
                            color = VigilColors.TextSecondary,
                        )
                    }
                }
                HealthArcGauge(healthScore = healthScore, riskLevel = riskLevel)
            }

            if (isLoading && pool == null && audit == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 30.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = VigilColors.Accent, strokeWidth = 2.5.dp)
                }
            } else if (error != null && pool == null && audit == null) {
                Text(text = error, color = VigilColors.Danger, style = MaterialTheme.typography.bodyMedium)
            } else {
                // 2. Interactive Multi-Timeframe OHLCV Chalk Plate
                Surface(
                    color = VigilColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilColors.Border),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = Formatters.price(displayPrice),
                                    fontFamily = VigilFonts.Mono,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 26.sp,
                                    letterSpacing = (-0.8).sp,
                                    color = if (activePoint != null) VigilColors.Accent else VigilColors.TextPrimary,
                                )
                                Text(
                                    text = if (activePoint != null && activePoint.timestampSec > 0) {
                                        val fmt = DateTimeFormatter.ofPattern("MMM dd · HH:mm 'UTC'")
                                            .withZone(ZoneOffset.UTC)
                                        "Candle · ${fmt.format(Instant.ofEpochSecond(activePoint.timestampSec))}"
                                    } else {
                                        "24h ${Formatters.pct(change24h)} · Drag chart to scrub"
                                    },
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = if (activePoint != null) VigilColors.TextSecondary
                                    else if (change24h >= 0) VigilColors.Safe else VigilColors.Danger,
                                )
                            }
                            RiskBadge(level = riskLevel, riskScore = riskScore)
                        }

                        // 1H | 24H | 7D Timeframe Switcher Pills (48dp touch wrapper)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ChartTimeframe.entries.forEach { tf ->
                                val selected = tf == activeTimeframe
                                Box(
                                    modifier = Modifier
                                        .height(48.dp)
                                        .clickable {
                                            scrubIndex = null
                                            onSelectTimeframe(tf)
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(if (selected) VigilColors.InkButton else VigilColors.Ground)
                                            .border(
                                                1.dp,
                                                if (selected) VigilColors.InkButton else VigilColors.Border,
                                                RoundedCornerShape(999.dp),
                                            )
                                            .padding(horizontal = 14.dp, vertical = 7.dp),
                                    ) {
                                        Text(
                                            text = tf.label,
                                            fontFamily = VigilFonts.Mono,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (selected) VigilColors.Surface else VigilColors.TextPrimary,
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.weight(1f))
                            if (isLoading) {
                                Text(
                                    text = "SYNCING",
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 10.sp,
                                    color = VigilColors.Accent,
                                )
                            }
                        }

                        if (ohlcvPoints.size >= 2) {
                            ScrubbableOhlcvCanvas(
                                points = ohlcvPoints,
                                selectedIndex = scrubIndex,
                                lineColor = if (change24h >= 0) VigilColors.Safe else VigilColors.Accent,
                                onSelectIndex = { scrubIndex = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(112.dp),
                            )
                        }
                    }
                }

                // 3. CoinGecko Global vs Solana DEX Spread Bar
                if (audit?.coingeckoGlobalPriceUsd != null && audit.dexSpreadPct != null) {
                    val spread = audit.dexSpreadPct
                    val dislocated = abs(spread) >= 2.5
                    val fg = if (dislocated) VigilColors.Caution else VigilColors.Safe
                    val bg = if (dislocated) VigilColors.CautionContainer else VigilColors.SafeContainer
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, fg.copy(alpha = 0.28f)),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_spread),
                                    contentDescription = "Spread",
                                    tint = fg,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column {
                                    Text(
                                        text = "COINGECKO GLOBAL vs SOLANA DEX",
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        letterSpacing = 0.5.sp,
                                        color = fg,
                                    )
                                    Text(
                                        text = "Global ${Formatters.price(audit.coingeckoGlobalPriceUsd)} · DEX ${Formatters.price(priceUsd)}",
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 12.sp,
                                        color = VigilColors.TextPrimary,
                                    )
                                }
                            }
                            Text(
                                text = "${if (spread >= 0) "+" else ""}${"%.2f".format(spread)}%",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = fg,
                            )
                        }
                    }
                }

                // 4. Flat Hairline-Divided Telemetry Strip (ZERO nested cards!)
                Surface(
                    color = VigilColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilColors.Border),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TelemetryColumn("LIQUIDITY", Formatters.compactUsd(liquidityUsd), Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(28.dp).background(VigilColors.Divider))
                        TelemetryColumn("24H VOL", Formatters.compactUsd(volumeUsd), Modifier.weight(1f))
                        Box(Modifier.width(1.dp).height(28.dp).background(VigilColors.Divider))
                        TelemetryColumn("FDV", Formatters.compactUsd(fdvUsd), Modifier.weight(1f))
                    }
                }

                // 5. Itemized Risk Breakdown
                Text(
                    text = "RISK SIGNALS",
                    fontFamily = VigilFonts.Mono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                    color = VigilColors.TextSecondary,
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    signals.forEach { signal ->
                        val fg = riskAccentColor(signal.severity)
                        val bg = riskContainerColor(signal.severity)
                        Surface(
                            color = bg,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, fg.copy(alpha = 0.25f)),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = signal.label,
                                        fontFamily = VigilFonts.Display,
                                        color = fg,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                    )
                                    if (signal.penalty > 0) {
                                        Text(
                                            text = "+${signal.penalty} risk",
                                            fontFamily = VigilFonts.Mono,
                                            color = fg,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
                                Text(
                                    text = signal.detail,
                                    color = VigilColors.TextPrimary.copy(alpha = 0.85f),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }

                // 6. Primary Signal Vermilion CTA + Secondary Ink Outlined Actions
                Button(
                    onClick = {
                        val dropTarget = if (priceUsd > 0) priceUsd * 0.90 else 50.0
                        onArmGuard(symbol, mint, GuardCondition.PRICE_BELOW, dropTarget)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilColors.Accent,
                        contentColor = VigilColors.Surface,
                    ),
                ) {
                    Text(
                        text = "Arm -10% Drop Guard Alert",
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { onSignAttestation(symbol, riskScore, riskLevel) },
                        enabled = isWalletConnected,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isWalletConnected) VigilColors.TextPrimary else VigilColors.Border,
                        ),
                    ) {
                        Text(
                            text = if (isWalletConnected) "Sign Proof" else "Connect Wallet",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            color = if (isWalletConnected) VigilColors.TextPrimary else VigilColors.TextMuted,
                        )
                    }
                    OutlinedButton(
                        onClick = { onStampOnChain(symbol, riskScore, riskLevel) },
                        enabled = isWalletConnected,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isWalletConnected) VigilColors.TextPrimary else VigilColors.Border,
                        ),
                    ) {
                        Text(
                            text = "Devnet Memo Tx",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            maxLines = 1,
                            color = if (isWalletConnected) VigilColors.TextPrimary else VigilColors.TextMuted,
                        )
                    }
                }

                Text(
                    text = audit?.attribution
                        ?: "Data powered by CoinGecko · On-chain DEX pools by GeckoTerminal",
                    fontFamily = VigilFonts.Sans,
                    fontSize = 11.sp,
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

        // Subtle Swiss chart gridlines (2 horizontal hairlines)
        drawLine(
            color = VigilColors.Divider,
            start = Offset(0f, size.height * 0.25f),
            end = Offset(size.width, size.height * 0.25f),
            strokeWidth = 1.dp.toPx(),
        )
        drawLine(
            color = VigilColors.Divider,
            start = Offset(0f, size.height * 0.75f),
            end = Offset(size.width, size.height * 0.75f),
            strokeWidth = 1.dp.toPx(),
        )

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
            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        selectedIndex?.let { idx ->
            coords.getOrNull(idx)?.let { pt ->
                drawLine(
                    color = VigilColors.TextPrimary.copy(alpha = 0.45f),
                    start = Offset(pt.x, 0f),
                    end = Offset(pt.x, size.height),
                    strokeWidth = 1.2.dp.toPx(),
                )
                drawCircle(
                    color = VigilColors.Accent,
                    radius = 6.dp.toPx(),
                    center = pt,
                )
                drawCircle(
                    color = VigilColors.Surface,
                    radius = 2.5.dp.toPx(),
                    center = pt,
                )
            }
        }
    }
}

@Composable
private fun TelemetryColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 12.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            fontFamily = VigilFonts.Mono,
            fontSize = 10.sp,
            letterSpacing = 0.6.sp,
            color = VigilColors.TextMuted,
        )
        Text(
            text = value,
            fontFamily = VigilFonts.Mono,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = VigilColors.TextPrimary,
        )
    }
}
