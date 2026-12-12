package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import java.util.Locale
import kotlin.math.pow

/**
 * Real in-app Buy / Swap modal sheet powered by Jupiter Swap API + Mobile Wallet Adapter (Seeker Connect).
 * Shows live Jupiter route, price impact, and CoinGecko safety warning before wallet signing.
 */
@Composable
fun BuyTokenSheet(
    state: VigilUiState,
    onDismiss: () -> Unit,
    onAmountChange: (String) -> Unit,
    onConfirmBuy: () -> Unit,
) {
    val audit = state.tokenAudit
    val pool = state.selectedPool
    val symbol = audit?.symbol ?: pool?.symbol ?: "TOKEN"
    val imageUrl = audit?.imageUrl ?: pool?.imageUrl
    val decimals = audit?.security?.decimals ?: 6
    val riskLevel = audit?.riskLevel ?: pool?.riskLevel ?: RiskLevel.LOW
    val quote = state.jupiterQuote
    val solPrice = state.market.solPriceUsd
    val solInputVal = state.buySolInput.toDoubleOrNull() ?: 0.0
    val usdEst = solInputVal * solPrice
    val isMainnet = state.solanaCluster == "mainnet"

    val formattedOut = quote?.let { q ->
        val raw = q.outAmountRaw.toDoubleOrNull() ?: 0.0
        val human = raw / 10.0.pow(decimals.toDouble())
        formatTokenQuantity(human, symbol)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2000000))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            color = VigilPalette.SurfaceLow,
            shape = RoundedCornerShape(topStart = VigilRadius.sheet, topEnd = VigilRadius.sheet),
            border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) { },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VigilTokenAvatar(symbol, imageUrl, size = 34.dp)
                        Column {
                            Text(
                                text = "Buy $symbol",
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.headlineMedium,
                            )
                            Text(
                                text = if (isMainnet) "Live Jupiter swap via wallet" else "Devnet wallet mode (live quote)",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    Surface(
                        color = VigilPalette.SurfaceHigh,
                        shape = RoundedCornerShape(VigilRadius.xs),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(VigilRadius.xs))
                            .clickable { onDismiss() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Inline Safety Guardrail Warning when token has caution/risk flags
                if (riskLevel != RiskLevel.LOW) {
                    val tone = riskToneColor(riskLevel)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(34.dp)
                                .background(tone, RoundedCornerShape(2.dp)),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = if (riskLevel == RiskLevel.MODERATE) {
                                "Caution flagged on CoinGecko checks. Review holders before buying."
                            } else {
                                "High risk signals detected. Liquidity is thin or selling is heavy."
                            },
                            color = tone,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }

                // Pay SOL Input + Quick Presets
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VigilPalette.Canvas, RoundedCornerShape(VigilRadius.md))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "You pay (SOL)",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (usdEst > 0.0) {
                            Text(
                                text = formatPriceUsd(usdEst),
                                color = VigilPalette.InkSecondary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        BasicTextField(
                            value = state.buySolInput,
                            onValueChange = onAmountChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.displayMedium.copy(
                                color = VigilPalette.InkPrimary,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f),
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VigilTokenAvatar("SOL", state.market.solImageUrl, size = 22.dp)
                            Text(
                                text = "SOL",
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("0.05", "0.1", "0.5", "1").forEach { preset ->
                            val sel = state.buySolInput == preset
                            Surface(
                                color = if (sel) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                shape = RoundedCornerShape(VigilRadius.xs),
                                border = BorderStroke(
                                    1.dp,
                                    if (sel) VigilPalette.Volt else VigilPalette.Hairline,
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .clickable { onAmountChange(preset) },
                            ) {
                                Text(
                                    text = "$preset SOL",
                                    color = if (sel) VigilPalette.Volt else VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }

                // Live Jupiter Quote Readout
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(VigilPalette.Canvas, RoundedCornerShape(VigilRadius.md))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Estimated receive",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (state.isFetchingQuote) {
                            CircularProgressIndicator(
                                color = VigilPalette.Volt,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                        } else if (formattedOut != null) {
                            Text(
                                text = formattedOut,
                                color = VigilPalette.Volt,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            )
                        }
                    }

                    if (state.quoteError != null) {
                        Text(
                            text = state.quoteError,
                            color = VigilPalette.Danger,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    } else if (quote != null) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        val routeStr = quote.routeLabels.take(2).joinToString(", ").ifBlank { "Jupiter" }
                        val impactColor = when {
                            quote.priceImpactPct >= 3.0 -> VigilPalette.Danger
                            quote.priceImpactPct >= 1.0 -> VigilPalette.Caution
                            else -> VigilPalette.Safe
                        }
                        QuoteRow("Route", routeStr, VigilPalette.InkPrimary)
                        QuoteRow(
                            "Price impact",
                            String.format(Locale.US, "%.2f%%", quote.priceImpactPct),
                            impactColor,
                        )
                        QuoteRow(
                            "Max slippage",
                            String.format(Locale.US, "%.1f%%", quote.slippageBps / 100.0),
                            VigilPalette.InkSecondary,
                        )
                    }
                }

                // Primary Wallet Execution CTA
                val ctaLabel = when {
                    state.isWalletBusy -> "Opening Wallet..."
                    state.walletAddress == null -> "Connect Wallet to Buy"
                    isMainnet -> "Swap via Wallet"
                    else -> "Sign Quote on Devnet"
                }

                Surface(
                    color = if (quote != null || state.walletAddress == null) VigilPalette.Volt else VigilPalette.SurfaceHigh,
                    shape = RoundedCornerShape(VigilRadius.sm),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(VigilRadius.sm))
                        .clickable(enabled = !state.isWalletBusy && (quote != null || state.walletAddress == null)) {
                            onConfirmBuy()
                        },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = ctaLabel,
                            color = if (quote != null || state.walletAddress == null) VigilPalette.OnVolt else VigilPalette.InkMuted,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuoteRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = VigilPalette.InkMuted, style = MaterialTheme.typography.bodySmall)
        Text(
            text = value,
            color = valueColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
