package com.vigilseeker.app.ui.components

import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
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
import java.util.Locale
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
        containerColor = Color(0xFFF6F9FE),
        contentColor = VigilColors.TextPrimary,
    ) {
        val symbol = audit?.symbol ?: pool?.symbol ?: "TOKEN"
        val name = audit?.name ?: pool?.name ?: "Solana Token"
        val mint = audit?.tokenAddress ?: pool?.tokenAddress.orEmpty()
        val imageUrl = audit?.imageUrl ?: pool?.imageUrl
        val dexName = pool?.dexName ?: audit?.topPools?.firstOrNull()?.dexName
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

        // Compute true active-timeframe delta from chart endpoints when available!
        val activeDeltaPct = remember(ohlcvPoints, change24h, activeTimeframe) {
            if (activeTimeframe != ChartTimeframe.H24 && ohlcvPoints.size >= 2 && ohlcvPoints.first().closeUsd > 0.0) {
                ((ohlcvPoints.last().closeUsd - ohlcvPoints.first().closeUsd) / ohlcvPoints.first().closeUsd) * 100.0
            } else {
                change24h
            }
        }
        val chartUp = activeDeltaPct >= 0.0
        val chartColor = if (chartUp) VigilColors.Safe else VigilColors.Danger

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            // 1. Token Header: Real Logo + Name/Mint + Unified Safety Ring
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TokenLogo(
                        symbol = symbol,
                        imageUrl = imageUrl,
                        tokenAddress = mint,
                        dexName = dexName,
                        size = 44.dp,
                    )
                    Column {
                        Text(
                            text = symbol,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = VigilColors.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = name,
                                fontFamily = VigilFonts.Sans,
                                fontSize = 12.sp,
                                color = VigilColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Text(
                                text = "· ${Formatters.shortAddress(mint)}",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 11.sp,
                                color = VigilColors.TextMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                HealthRing(healthScore = healthScore, riskLevel = riskLevel)
            }

            Spacer(Modifier.height(14.dp))

            if (isLoading && pool == null && audit == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = VigilColors.Accent, strokeWidth = 2.5.dp)
                }
            } else if (error != null && pool == null && audit == null) {
                Text(
                    text = error,
                    color = VigilColors.Danger,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            } else {
                // 2. Price Hero + Unified SafetyBadge + Proper Two-Tone Subtitle (muted grey drag hint!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = Formatters.price(displayPrice),
                            style = TextStyle(
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 32.sp,
                                letterSpacing = (-1.0).sp,
                                fontFeatureSettings = "tnum",
                                color = if (activePoint != null) VigilColors.Accent else VigilColors.TextPrimary,
                            ),
                        )
                        SafetyBadge(level = riskLevel, healthScore = healthScore)
                    }

                    if (activePoint != null && activePoint.timestampSec > 0) {
                        val fmt = DateTimeFormatter.ofPattern("MMM d, HH:mm 'UTC'")
                            .withZone(ZoneOffset.UTC)
                        Text(
                            text = fmt.format(Instant.ofEpochSecond(activePoint.timestampSec)),
                            style = TextStyle(
                                fontFamily = VigilFonts.Sans,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                                color = VigilColors.TextSecondary,
                            ),
                        )
                    } else {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = if (chartUp) VigilColors.Safe else VigilColors.Danger,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                ) {
                                    append("${Formatters.pct(activeDeltaPct)} (${activeTimeframe.label})")
                                }
                                withStyle(SpanStyle(color = VigilColors.TextMuted)) {
                                    append("  ·  Drag chart to inspect")
                                }
                            },
                            style = TextStyle(
                                fontFamily = VigilFonts.Sans,
                                fontSize = 13.sp,
                                fontFeatureSettings = "tnum",
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // 3. Full-Bleed Edge-to-Edge Interactive OHLCV Area Chart
                if (ohlcvPoints.size >= 2) {
                    ScrubbableOhlcvCanvas(
                        points = ohlcvPoints,
                        selectedIndex = scrubIndex,
                        lineColor = chartColor,
                        onSelectIndex = { scrubIndex = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp),
                    )
                }

                // 4. Clean Editorial Hairline Underline Timeframe Tabs (Zero 3-pill AI slop!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(26.dp),
                    ) {
                        ChartTimeframe.entries.forEach { tf ->
                            val selected = tf == activeTimeframe
                            Column(
                                modifier = Modifier
                                    .clickable {
                                        scrubIndex = null
                                        onSelectTimeframe(tf)
                                    }
                                    .padding(top = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = tf.label,
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) VigilColors.Accent else VigilColors.TextSecondary,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 26.dp else 0.dp)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(VigilColors.Accent),
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        if (isLoading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = VigilColors.Accent,
                            )
                        }
                    }
                    HorizontalDivider(color = VigilColors.Divider, thickness = 1.dp)
                }

                // 5. CoinGecko Global vs Solana DEX Spread Bar (Proportional tnum — zero boxy mono!)
                if (audit?.coingeckoGlobalPriceUsd != null && audit.dexSpreadPct != null) {
                    val spread = audit.dexSpreadPct
                    val dislocated = abs(spread) >= 2.5
                    val fg = if (dislocated) VigilColors.Caution else VigilColors.Safe
                    val bg = if (dislocated) VigilColors.CautionContainer else VigilColors.SafeContainer
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(bg)
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "CoinGecko Global vs Solana DEX",
                                fontFamily = VigilFonts.Sans,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = fg,
                            )
                            Text(
                                text = "Global ${Formatters.price(audit.coingeckoGlobalPriceUsd)}  ·  DEX ${Formatters.price(priceUsd)}",
                                style = TextStyle(
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                    color = VigilColors.TextPrimary,
                                ),
                            )
                        }
                        Text(
                            text = String.format(Locale.US, "%s%.2f%%", if (spread >= 0) "+" else "", spread),
                            style = TextStyle(
                                fontFamily = VigilFonts.Display,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                fontFeatureSettings = "tnum",
                                color = fg,
                            ),
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = VigilColors.Divider, thickness = 0.75.dp)

                // 6. Clean 3-Column Stats Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StatColumn("Liquidity", Formatters.compactUsd(liquidityUsd), Modifier.weight(1f))
                    StatColumn("24h volume", Formatters.compactUsd(volumeUsd), Modifier.weight(1f))
                    StatColumn("FDV", Formatters.compactUsd(fdvUsd), Modifier.weight(1f))
                }

                HorizontalDivider(color = VigilColors.Divider, thickness = 0.75.dp)
                Spacer(Modifier.height(16.dp))

                // 7. Safety Breakdown (Deductions shown cleanly as "-22 pts" off 100!)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Safety breakdown",
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = VigilColors.TextPrimary,
                    )
                    signals.forEach { signal ->
                        val fg = riskAccentColor(signal.severity)
                        val bg = riskContainerColor(signal.severity)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bg)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(riskSignalIconRes(signal.code, signal.severity)),
                                        contentDescription = null,
                                        tint = fg,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = signal.label,
                                        fontFamily = VigilFonts.Display,
                                        color = VigilColors.TextPrimary,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (signal.penalty > 0) {
                                    Text(
                                        text = "-${signal.penalty} pts",
                                        style = TextStyle(
                                            fontFamily = VigilFonts.Sans,
                                            color = fg,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            fontFeatureSettings = "tnum",
                                        ),
                                    )
                                }
                            }
                            Text(
                                text = signal.detail,
                                color = VigilColors.TextSecondary,
                                fontFamily = VigilFonts.Sans,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))

                    // 8. Primary Cobalt CTA + Clean Retail Secondary Actions
                    Button(
                        onClick = {
                            val dropTarget = if (priceUsd > 0) priceUsd * 0.90 else 50.0
                            onArmGuard(symbol, mint, GuardCondition.PRICE_BELOW, dropTarget)
                            onDismiss()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilColors.Accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text(
                            text = "Set -10% price alert",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { onSignAttestation(symbol, riskScore, riskLevel) },
                            enabled = isWalletConnected,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.SurfaceSubtle,
                                contentColor = VigilColors.TextPrimary,
                                disabledContainerColor = VigilColors.SurfaceSubtle.copy(alpha = 0.6f),
                                disabledContentColor = VigilColors.TextMuted,
                            ),
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                        ) {
                            Text(
                                text = if (isWalletConnected) "Sign proof" else "Connect wallet",
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                        Button(
                            onClick = { onStampOnChain(symbol, riskScore, riskLevel) },
                            enabled = isWalletConnected,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(999.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.SurfaceSubtle,
                                contentColor = VigilColors.TextPrimary,
                                disabledContainerColor = VigilColors.SurfaceSubtle.copy(alpha = 0.6f),
                                disabledContentColor = VigilColors.TextMuted,
                            ),
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                        ) {
                            Text(
                                text = "Log on-chain proof",
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                maxLines = 1,
                            )
                        }
                    }

                    CoinGeckoAttributionFooter(modifier = Modifier.padding(top = 4.dp))
                }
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
        val padX = 16.dp.toPx()
        val drawW = (size.width - padX * 2f).coerceAtLeast(1f)
        val stepX = drawW / (points.size - 1).coerceAtLeast(1)
        val padY = size.height * 0.14f
        val drawH = size.height - padY * 2f

        val coords = values.mapIndexed { idx, v ->
            val x = padX + idx * stepX
            val norm = ((v - minVal) / range).toFloat()
            val y = size.height - padY - norm * drawH
            Offset(x, y)
        }

        val openY = coords.first().y
        drawLine(
            color = VigilColors.Border,
            start = Offset(padX, openY),
            end = Offset(size.width - padX, openY),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
        )

        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 1 until coords.size) {
                val prev = coords[i - 1]
                val curr = coords[i]
                val midX = (prev.x + curr.x) / 2f
                cubicTo(midX, prev.y, midX, curr.y, curr.x, curr.y)
            }
        }

        val fillPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, size.height)
            lineTo(coords.first().x, size.height)
            close()
        }

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.16f), Color.Transparent),
                startY = 0f,
                endY = size.height,
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        selectedIndex?.let { idx ->
            coords.getOrNull(idx)?.let { pt ->
                drawLine(
                    color = VigilColors.TextSecondary.copy(alpha = 0.45f),
                    start = Offset(pt.x, 4.dp.toPx()),
                    end = Offset(pt.x, size.height - 4.dp.toPx()),
                    strokeWidth = 1.2.dp.toPx(),
                )
                drawCircle(
                    color = VigilColors.Accent.copy(alpha = 0.22f),
                    radius = 10.dp.toPx(),
                    center = pt,
                )
                drawCircle(
                    color = VigilColors.Accent,
                    radius = 5.5.dp.toPx(),
                    center = pt,
                )
                drawCircle(
                    color = Color.White,
                    radius = 2.2.dp.toPx(),
                    center = pt,
                )
            }
        }
    }
}

@DrawableRes
private fun riskSignalIconRes(code: String, severity: RiskLevel): Int {
    val c = code.uppercase()
    return when {
        c.contains("VERIFIED") || c.contains("HEALTHY") || c.contains("MULTI_VENUE") -> R.drawable.ic_risk_verified
        c.contains("LIQUIDITY") -> R.drawable.ic_risk_liquidity
        c.contains("POOL") && (c.contains("FRESH") || c.contains("YOUNG")) -> R.drawable.ic_risk_clock
        c.contains("SELL") || c.contains("TURNOVER") -> R.drawable.ic_risk_flow
        severity == RiskLevel.LOW -> R.drawable.ic_risk_verified
        else -> R.drawable.ic_risk_warning
    }
}

@Composable
private fun StatColumn(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            fontFamily = VigilFonts.Sans,
            fontSize = 12.sp,
            color = VigilColors.TextSecondary,
        )
        Text(
            text = value,
            style = TextStyle(
                fontFamily = VigilFonts.Display,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
                color = VigilColors.TextPrimary,
            ),
        )
    }
}
