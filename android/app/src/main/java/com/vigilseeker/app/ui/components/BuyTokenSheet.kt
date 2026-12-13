package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SwapReceiptState
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaMath
import java.util.Locale

private val SwapEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Full-Screen Two-Way Swap Surface — rebuilt from full-res teardowns of Uniswap (s02/s03),
 * Revolut (s04), 1inch Shield (s05), and Ledger (s01):
 * - Borderless stacked tonal wells (#141311 on #0B0A09) with seam-straddling flip button
 * - Built-in borderless 3x4 tactile numeric keypad (zero Android IME layout reflow!)
 * - Collapsible transparent fee/route ledger + 8s quote countdown + stale-quote lock
 * - Inverted-safety Honeypot Guard featuring bespoke CNC seal_safety_danger.png
 * - Dedicated Post-Swap Receipt featuring bespoke seal_safety_clear.png + Solscan link
 */
@Composable
fun BuyTokenSheet(
    state: VigilUiState,
    tokenBalance: Double?,
    isHighExitDanger: Boolean,
    onDismiss: () -> Unit,
    onFlipDirection: () -> Unit,
    onAmountChange: (String) -> Unit,
    onApplyPreset: (Double) -> Unit,
    onSelectSlippageBps: (Int) -> Unit,
    onConfirmBuy: () -> Unit,
    onSetExitPlan: (AlertTokenPreset) -> Unit,
    onCopyTx: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val receipt = state.swapReceipt

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = VigilPalette.Canvas,
    ) {
        if (receipt != null) {
            PostSwapReceiptView(
                receipt = receipt,
                onCopyTx = onCopyTx,
                onSetExitPlan = onSetExitPlan,
                onDone = onDismiss,
            )
            return@Surface
        }

        val symbol = state.tokenAudit?.symbol ?: state.selectedPool?.symbol ?: "TOKEN"
        val tokenImage = state.tokenAudit?.imageUrl ?: state.selectedPool?.imageUrl
        val decimals = state.tokenAudit?.security?.decimals ?: 6
        val tokenPriceUsd = state.tokenAudit?.priceUsd?.takeIf { it > 0 } ?: state.selectedPool?.priceUsd ?: 0.0
        val solPriceUsd = state.market.solPriceUsd
        val isBuy = state.swapIsBuy
        val isMainnet = state.solanaCluster == "mainnet"
        val quote = state.jupiterQuote

        val inSymbol = if (isBuy) "SOL" else symbol
        val outSymbol = if (isBuy) symbol else "SOL"
        val availableBalance = if (isBuy) state.solBalanceCluster else tokenBalance

        var showSlippageRow by remember { mutableStateOf(false) }
        var showLedgerExpanded by remember { mutableStateOf(false) }
        var flipSpins by remember { mutableIntStateOf(0) }
        val flipRotation by animateFloatAsState(
            targetValue = flipSpins * 180f,
            animationSpec = tween(200, easing = SwapEaseOut),
            label = "swap_flip_rot",
        )

        val outDisplay = if (quote != null) {
            if (isBuy) {
                val ui = SolanaMath.rawUnitsToUi(quote.outAmountRaw, decimals)
                PriceFormatter.formatTokenQty(ui.toDouble())
            } else {
                val ui = SolanaMath.lamportsToSol(quote.outAmountRaw.toLongOrNull() ?: 0L)
                PriceFormatter.formatTokenQty(ui.toDouble())
            }
        } else {
            if (state.isFetchingQuote) "..." else "0"
        }

        val inputBd = SolanaMath.parsePositiveDecimal(state.buySolInput)
        val inputUsdEst = (inputBd?.toDouble() ?: 0.0) * (if (isBuy) solPriceUsd else tokenPriceUsd)
        val outQtyDouble = if (quote != null) {
            if (isBuy) {
                SolanaMath.rawUnitsToUi(quote.outAmountRaw, decimals).toDouble()
            } else {
                SolanaMath.lamportsToSol(quote.outAmountRaw.toLongOrNull() ?: 0L).toDouble()
            }
        } else 0.0
        val outputUsdEst = outQtyDouble * (if (isBuy) tokenPriceUsd else solPriceUsd)
        val insufficientSol = isBuy &&
            state.walletAddress != null &&
            inputBd != null &&
            !SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, inputBd)
        val insufficientToken = !isBuy &&
            state.walletAddress != null &&
            inputBd != null &&
            (tokenBalance == null || inputBd.toDouble() > tokenBalance + 1e-6)
        val insufficientGasForSell = !isBuy &&
            state.walletAddress != null &&
            state.solBalanceCluster != null &&
            state.solBalanceCluster < 0.00001
        val hasBalanceError = insufficientSol || insufficientToken || insufficientGasForSell

        fun appendDigit(d: String) {
            val cur = state.buySolInput
            if (d == "." && cur.contains(".")) return
            val next = when {
                cur == "0" && d != "." -> d
                cur.isEmpty() && d == "." -> "0."
                cur.length >= 10 -> cur
                else -> cur + d
            }
            onAmountChange(next)
        }

        fun backspaceDigit() {
            val cur = state.buySolInput
            if (cur.isNotEmpty()) {
                onAmountChange(cur.dropLast(1))
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            // 1. Clean Top Bar: Swap + Cluster left; Slippage pill + Close right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "Swap",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Text(
                        text = if (isMainnet) "Solana Mainnet" else "Solana Devnet",
                        color = if (isMainnet) VigilPalette.InkMuted else VigilPalette.Caution,
                        fontSize = 11.sp,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.full),
                        color = if (showSlippageRow) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                showSlippageRow = !showSlippageRow
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_sliders),
                                contentDescription = "Slippage",
                                tint = if (showSlippageRow) VigilPalette.Volt else VigilPalette.InkSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = String.format(Locale.US, "%.1f%%", state.swapSlippageBps / 100.0),
                                color = if (showSlippageRow) VigilPalette.Volt else VigilPalette.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // Active Self-Custody Exit Plan Sell Banner (when opened via 1-tap Sell notification/card)
            state.activeSellExitBanner?.let { bannerText ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VigilPalette.VoltContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_risk_verified),
                            contentDescription = null,
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = bannerText,
                            color = VigilPalette.Volt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Optional expandable slippage preset bar
            AnimatedVisibility(visible = showSlippageRow) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("Max slippage", color = VigilPalette.InkSecondary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(50 to "0.5%", 100 to "1.0%", 300 to "3.0%").forEach { (bps, label) ->
                            val selected = state.swapSlippageBps == bps
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .background(if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceLow)
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        onSelectSlippageBps(bps)
                                        showSlippageRow = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // 2. Scrollable Middle Section: Honeypot Alert + Uniswap Stacked Tonal Wells + Quote Strip
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // High-Severity Honeypot / Exit Danger Banner with bespoke etched seal
                if (isHighExitDanger && isBuy) {
                    val sim = state.tokenAudit?.roundTripSim
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.md),
                        color = VigilPalette.DangerDiffTint,
                        border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.55f)),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            VigilSafetySealImage(riskLevel = RiskLevel.CRITICAL, size = 44.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (sim?.honeypotSuspected == true) "Honeypot suspected" else "Extreme exit loss",
                                    color = VigilPalette.Danger,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                )
                                Text(
                                    text = sim?.summary?.ifBlank {
                                        "Live exit simulation shows severe loss attempting to sell."
                                    } ?: "Live exit simulation detected high sell restrictions.",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }

                // Uniswap / Revolut Borderless Stacked Tonal Wells + Seam-Straddling Flip Button
                Box(modifier = Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Top Well: You pay
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VigilPalette.SurfaceLow,
                            border = if (hasBalanceError) BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.7f)) else null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("You pay", color = VigilPalette.InkMuted, fontSize = 12.sp)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = availableBalance?.let {
                                                "Balance ${PriceFormatter.formatTokenQty(it)}"
                                            } ?: if (state.walletAddress == null) "Connect wallet" else if (!isBuy) "Balance 0" else "Loading...",
                                            color = if (hasBalanceError) VigilPalette.Danger else VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                        )
                                        if (availableBalance != null && availableBalance > 0.0) {
                                            Text(
                                                text = "Max",
                                                color = VigilPalette.Volt,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .clickable {
                                                        HapticEngine.pulseTick(ctx)
                                                        onApplyPreset(1.0)
                                                    }
                                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = state.buySolInput.ifEmpty { "0" },
                                        color = if (state.buySolInput.isEmpty()) VigilPalette.InkMuted else VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 34.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    TokenPill(
                                        symbol = inSymbol,
                                        imageUrl = if (isBuy) state.market.solImageUrl else tokenImage,
                                    )
                                }

                                Text(
                                    text = when {
                                        insufficientSol -> "Keep at least 0.005 SOL for network fees"
                                        insufficientToken -> "Insufficient $symbol balance in your wallet"
                                        insufficientGasForSell -> "Need at least 0.00001 SOL for network fees"
                                        inputUsdEst > 0.0 -> "≈ ${PriceFormatter.formatUsdPrice(inputUsdEst)}"
                                        else -> ""
                                    },
                                    color = if (hasBalanceError) VigilPalette.Danger else VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }

                        // Bottom Well: You receive
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("You receive", color = VigilPalette.InkMuted, fontSize = 12.sp)
                                    Text(
                                        text = if (state.isFetchingQuote) "Updating..." else "Quote ${state.quoteSecondsLeft}s",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 11.sp,
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = outDisplay,
                                        color = if (quote == null) VigilPalette.InkMuted else VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 30.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    TokenPill(
                                        symbol = outSymbol,
                                        imageUrl = if (isBuy) tokenImage else state.market.solImageUrl,
                                    )
                                }

                                if (state.quoteError != null) {
                                    Text(text = state.quoteError, color = VigilPalette.Danger, fontSize = 12.sp)
                                } else if (outputUsdEst > 0.0) {
                                    Text(
                                        text = "≈ ${PriceFormatter.formatUsdPrice(outputUsdEst)}",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }

                    // Seam-Straddling Flip Button (4dp Canvas Cutout Halo — Uniswap s03 signature)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(VigilPalette.SurfaceMid)
                            .border(4.dp, VigilPalette.Canvas, RoundedCornerShape(14.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                flipSpins += 1
                                onFlipDirection()
                            },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap),
                            contentDescription = "Flip swap direction",
                            tint = VigilPalette.Volt,
                            modifier = Modifier
                                .size(19.dp)
                                .graphicsLayer { rotationZ = flipRotation + 90f },
                        )
                    }
                }

                // Quick percentage presets row
                val presetsEnabled = state.walletAddress != null
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("25%" to 0.25, "50%" to 0.50, "75%" to 0.75, "Max" to 1.0).forEach { (label, frac) ->
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .clip(RoundedCornerShape(VigilRadius.xs))
                                .background(VigilPalette.SurfaceLow.copy(alpha = if (presetsEnabled) 1f else 0.50f))
                                .clickable(enabled = presetsEnabled) {
                                    HapticEngine.pulseTick(ctx)
                                    onApplyPreset(frac)
                                },
                        ) {
                            Text(
                                text = label,
                                color = if (presetsEnabled) VigilPalette.InkSecondary else VigilPalette.InkMuted.copy(alpha = 0.55f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Collapsible Transparent Quote Ledger (clean single line -> expands smoothly)
                if (quote != null) {
                    val impactColor = when {
                        quote.priceImpactPct >= 5.0 -> VigilPalette.Danger
                        quote.priceImpactPct >= 1.5 -> VigilPalette.Caution
                        else -> VigilPalette.Safe
                    }
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.md),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(tween(200, easing = SwapEaseOut))
                            .clip(RoundedCornerShape(VigilRadius.md))
                            .clickable { showLedgerExpanded = !showLedgerExpanded },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = quote.routeLabels.firstOrNull().orEmpty().ifBlank { "Jupiter" },
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${String.format(Locale.US, "%.2f%%", quote.priceImpactPct)} impact",
                                        color = impactColor,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_chevron_down),
                                        contentDescription = "Quote details",
                                        tint = VigilPalette.InkMuted,
                                        modifier = Modifier
                                            .size(14.dp)
                                            .graphicsLayer { rotationZ = if (showLedgerExpanded) 180f else 0f },
                                    )
                                }
                            }
                            AnimatedVisibility(visible = showLedgerExpanded) {
                                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                                    SwapLedgerRow(
                                        label = "Route",
                                        value = quote.routeLabels.take(2).joinToString(" → ").ifBlank { "Jupiter" },
                                    )
                                    SwapLedgerRow(
                                        label = "Price impact",
                                        value = String.format(Locale.US, "%.2f%%", quote.priceImpactPct),
                                        valueColor = impactColor,
                                    )
                                    SwapLedgerRow(
                                        label = "Max slippage",
                                        value = String.format(Locale.US, "%.1f%%", quote.slippageBps / 100.0),
                                    )
                                    SwapLedgerRow(label = "Estimated fee", value = "~0.000005 SOL")
                                    SwapLedgerRow(
                                        label = "Network",
                                        value = if (isMainnet) "Solana Mainnet" else "Solana Devnet",
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 3. Built-in Borderless 3x4 Numeric Keypad + Sticky Primary CTA (Uniswap / Jupiter Mobile)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VigilPalette.Canvas)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VigilNumericKeypad(
                    onDigit = ::appendDigit,
                    onBackspace = ::backspaceDigit,
                )

                if (isHighExitDanger && isBuy) {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(VigilRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Danger,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Block & cancel", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    OutlinedButton(
                        onClick = onConfirmBuy,
                        enabled = !state.txInFlight && quote != null && !state.isFetchingQuote && !hasBalanceError,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(VigilRadius.sm),
                        border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.45f)),
                    ) {
                        Text("Continue anyway (high risk)", color = VigilPalette.Danger, fontSize = 13.sp)
                    }
                } else {
                    val ctaEnabled = !state.txInFlight &&
                        (state.walletAddress == null || (quote != null && !state.isFetchingQuote && !hasBalanceError))
                    Button(
                        onClick = onConfirmBuy,
                        enabled = ctaEnabled,
                        modifier = Modifier.fillMaxWidth().height(54.dp),
                        shape = RoundedCornerShape(VigilRadius.sm),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Volt,
                            contentColor = VigilPalette.OnVolt,
                            disabledContainerColor = VigilPalette.SurfaceHigh,
                            disabledContentColor = VigilPalette.InkMuted,
                        ),
                    ) {
                        if (state.txInFlight) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = VigilPalette.OnVolt,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = state.swapProgressLabel ?: "Processing...",
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        } else {
                            val label = when {
                                state.walletAddress == null -> "Connect wallet to swap"
                                isBuy -> "Swap for $symbol"
                                else -> "Swap $symbol to SOL"
                            }
                            Text(text = label, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TokenPill(symbol: String, imageUrl: String?) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.full),
        color = VigilPalette.SurfaceMid,
    ) {
        Row(
            modifier = Modifier.padding(start = 6.dp, end = 12.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            VigilTokenAvatar(
                symbol = symbol,
                imageUrl = imageUrl,
                size = 24.dp,
                shape = RoundedCornerShape(8.dp),
            )
            Text(
                text = symbol.uppercase(),
                color = VigilPalette.InkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun PostSwapReceiptView(
    receipt: SwapReceiptState,
    onCopyTx: (String) -> Unit,
    onSetExitPlan: (AlertTokenPreset) -> Unit,
    onDone: () -> Unit,
) {
    val ctx = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (receipt.isConfirmed) {
                VigilSafetySealImage(riskLevel = RiskLevel.LOW, size = 78.dp)
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(48.dp),
                    strokeWidth = 3.dp,
                    color = VigilPalette.Volt,
                )
            }

            Text(
                text = receipt.status,
                color = if (receipt.isConfirmed) VigilPalette.Safe else VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
            )

            Text(
                text = "${receipt.inputLabel}  →  ${receipt.outputLabel}",
                color = VigilPalette.InkPrimary,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
            )

            Spacer(Modifier.height(6.dp))

            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SwapLedgerRow("Paid", receipt.inputLabel)
                    SwapLedgerRow("Estimated output", receipt.outputLabel)
                    SwapLedgerRow("Execution", receipt.rateSummary)
                    SwapLedgerRow("Network fee", receipt.feeSummary)
                    SwapLedgerRow("Network", receipt.cluster)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Solana Tx", receipt.signatureBase58))
                                HapticEngine.pulseTick(ctx)
                                onCopyTx(receipt.signatureBase58)
                            }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Signature", color = VigilPalette.InkMuted, fontSize = 13.sp)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = PriceFormatter.shortAddress(receipt.signatureBase58, 6, 6),
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = "Copy signature",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val boughtMint = receipt.tokenAddress
            if (receipt.isBuy && !boughtMint.isNullOrBlank() && boughtMint != VigilViewModel.SOL_MINT) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onDone()
                        onSetExitPlan(
                            AlertTokenPreset(
                                symbol = receipt.tokenSymbol ?: "TOKEN",
                                name = receipt.tokenName ?: receipt.tokenSymbol ?: "Solana Token",
                                tokenAddress = boughtMint,
                                currentPriceUsd = receipt.entryPriceUsd,
                                liquidityUsd = receipt.baselineLiquidityUsd,
                                imageUrl = receipt.tokenImageUrl,
                            ),
                        )
                    },
                    shape = RoundedCornerShape(VigilRadius.sm),
                    color = VigilPalette.VoltContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_risk_verified),
                                contentDescription = null,
                                tint = VigilPalette.Volt,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text(
                                    text = "Protect ${receipt.tokenSymbol ?: "this position"}",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "Set TP, SL & rug guard with 1-tap Sell to SOL",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Text(
                            text = "Set plan",
                            color = VigilPalette.Volt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(VigilRadius.sm))
                    .clickable {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(receipt.explorerUrl))) }
                    },
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_external),
                        contentDescription = null,
                        tint = VigilPalette.InkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("View on Solscan", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
            Button(
                onClick = onDone,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(VigilRadius.sm),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                Text("Done", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun SwapLedgerRow(
    label: String,
    value: String,
    valueColor: Color = VigilPalette.InkPrimary,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = VigilPalette.InkMuted, fontSize = 13.sp)
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
