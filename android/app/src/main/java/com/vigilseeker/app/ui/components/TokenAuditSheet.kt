package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.RiskSignal
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.ui.theme.VigilColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TokenAuditSheet(
    pool: PoolRadarItem?,
    audit: TokenAuditResult?,
    isLoading: Boolean,
    error: String?,
    isWalletConnected: Boolean,
    onDismiss: () -> Unit,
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
        val chartPoints: List<Double> =
            audit?.ohlcvClose?.takeIf { it.size >= 2 } ?: pool?.sparkline ?: emptyList()

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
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

            if (isLoading && pool == null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        color = VigilColors.Emerald,
                        strokeWidth = 2.5.dp,
                    )
                }
            } else if (error != null && pool == null) {
                Text(text = error, color = VigilColors.Crimson, style = MaterialTheme.typography.bodyMedium)
            } else {
                // Price & 24h Chart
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
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column {
                                Text(
                                    text = Formatters.price(priceUsd),
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = VigilColors.TextPrimary,
                                )
                                Text(
                                    text = "24h ${Formatters.pct(change24h)}",
                                    color = if (change24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                )
                            }
                            RiskBadge(level = riskLevel, riskScore = riskScore)
                        }
                        if (chartPoints.size >= 2) {
                            SparklineCanvas(
                                points = chartPoints,
                                lineColor = if (change24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(72.dp),
                                strokeWidth = 2.2.dp,
                            )
                        }
                    }
                }

                // Telemetry Grid (3 crisp metrics)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MetricCell("Liquidity", Formatters.compactUsd(liquidityUsd), Modifier.weight(1f))
                    MetricCell("24h Volume", Formatters.compactUsd(volumeUsd), Modifier.weight(1f))
                    MetricCell("FDV", Formatters.compactUsd(fdvUsd), Modifier.weight(1f))
                }

                // Itemized On-Chain Risk Signals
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

                // Actions: Arm Guard + Solana Mobile Wallet Signing
                Spacer(Modifier.height(4.dp))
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
                    Text(
                        text = "Arm -10% Drop Guard Alert",
                        fontWeight = FontWeight.SemiBold,
                    )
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
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, VigilColors.Border),
                    ) {
                        Text(
                            text = if (isWalletConnected) "Sign Proof" else "Connect Wallet",
                            fontSize = 12.sp,
                            color = if (isWalletConnected) VigilColors.TextPrimary else VigilColors.TextMuted,
                        )
                    }
                    OutlinedButton(
                        onClick = { onStampOnChain(symbol, riskScore, riskLevel) },
                        enabled = isWalletConnected,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, VigilColors.Emerald.copy(alpha = 0.5f)),
                    ) {
                        Text(
                            text = "Stamp Devnet Memo",
                            fontSize = 12.sp,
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
