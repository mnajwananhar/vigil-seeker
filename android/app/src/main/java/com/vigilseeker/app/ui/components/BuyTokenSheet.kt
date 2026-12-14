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
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SwapPickerSide
import com.vigilseeker.app.data.SwapReceiptState
import com.vigilseeker.app.data.SwapTokenAsset
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaMath
import java.util.Locale

private val SwapEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Full-Screen Any-to-Any Solana Swap Surface (SOL / USDC / USDT / any held SPL <-> any Solana token):
 * - Interactive dual token selector pills opening full-screen zero-collision SwapTokenPickerView
 * - Borderless stacked tonal wells with seam-straddling flip button
 * - Built-in tactile 3x4 numeric keypad + collapsible route & live rate ledger + 8s auto-refresh
 * - Live Vex output-token Honeypot & Exit Loss Guard across all swap pairs
 * - Post-Swap Receipt with live on-chain confirmation & 1-tap Exit Plan protection
 */
@Composable
fun BuyTokenSheet(
    state: VigilUiState,
    payBalance: Double?,
    receiveBalance: Double?,
    isHighExitDanger: Boolean,
    onDismiss: () -> Unit,
    onOpenTokenPicker: (SwapPickerSide) -> Unit,
    onCloseTokenPicker: () -> Unit,
    onPickerQueryChange: (String) -> Unit,
    onSelectSwapToken: (SwapPickerSide, SwapTokenAsset) -> Unit,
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
    val activePickerSide = state.swapPickerSide

    VigilAmbientSurface {
        if (receipt != null) {
            PostSwapReceiptView(
                receipt = receipt,
                onCopyTx = onCopyTx,
                onSetExitPlan = onSetExitPlan,
                onDone = onDismiss,
            )
            return@VigilAmbientSurface
        }

        if (activePickerSide != null) {
            SwapTokenPickerView(
                side = activePickerSide,
                state = state,
                onBack = onCloseTokenPicker,
                onQueryChange = onPickerQueryChange,
                onSelect = { asset -> onSelectSwapToken(activePickerSide, asset) },
            )
            return@VigilAmbientSurface
        }

        val pay = state.swapPayAsset
        val receive = state.swapReceiveAsset
        val isPayingSol = pay.mint == VigilViewModel.SOL_MINT
        val isReceivingSol = receive.mint == VigilViewModel.SOL_MINT
        val isMainnet = state.solanaCluster == "mainnet"
        val quote = state.jupiterQuote

        val payPriceUsd: Double = when {
            pay.priceUsd > 0.0 -> pay.priceUsd
            isPayingSol -> state.market.solPriceUsd
            pay.mint == VigilViewModel.USDC_MINT || pay.mint == VigilViewModel.USDT_MINT -> 1.0
            pay.mint == VigilViewModel.SKR_MINT -> state.market.skrPriceUsd ?: 0.0
            else -> 0.0
        }
        val receivePriceUsd: Double = when {
            receive.priceUsd > 0.0 -> receive.priceUsd
            isReceivingSol -> state.market.solPriceUsd
            receive.mint == VigilViewModel.USDC_MINT || receive.mint == VigilViewModel.USDT_MINT -> 1.0
            receive.mint == VigilViewModel.SKR_MINT -> state.market.skrPriceUsd ?: 0.0
            else -> 0.0
        }

        var showSlippageRow by remember { mutableStateOf(false) }
        var showLedgerExpanded by remember { mutableStateOf(false) }
        var flipSpins by remember { mutableIntStateOf(0) }
        val flipRotation by animateFloatAsState(
            targetValue = flipSpins * 180f,
            animationSpec = tween(200, easing = SwapEaseOut),
            label = "swap_flip_rot",
        )

        val outQtyDouble = if (quote != null) {
            if (isReceivingSol) {
                SolanaMath.lamportsToSol(quote.outAmountRaw.toLongOrNull() ?: 0L).toDouble()
            } else {
                SolanaMath.rawUnitsToUi(quote.outAmountRaw, receive.decimals).toDouble()
            }
        } else 0.0

        val outDisplay = when {
            quote != null -> PriceFormatter.formatTokenQty(outQtyDouble)
            state.isFetchingQuote -> "..."
            else -> "0"
        }

        val inputBd = SolanaMath.parsePositiveDecimal(state.buySolInput)
        val inputQtyDouble = inputBd?.toDouble() ?: 0.0
        val inputUsdEst = inputQtyDouble * payPriceUsd
        val outputUsdEst = outQtyDouble * receivePriceUsd

        val rateLine = remember(inputQtyDouble, outQtyDouble, pay.symbol, receive.symbol) {
            if (inputQtyDouble > 0.0 && outQtyDouble > 0.0) {
                val perOne = outQtyDouble / inputQtyDouble
                "1 ${pay.symbol.uppercase()} ≈ ${PriceFormatter.formatTokenQty(perOne)} ${receive.symbol.uppercase()}"
            } else {
                null
            }
        }

        val insufficientSol = isPayingSol &&
            state.walletAddress != null &&
            inputBd != null &&
            !SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, inputBd)
        val insufficientToken = !isPayingSol &&
            state.walletAddress != null &&
            inputBd != null &&
            (payBalance == null || inputQtyDouble > payBalance + 1e-6)
        val insufficientGasForSpl = !isPayingSol &&
            state.walletAddress != null &&
            state.solBalanceCluster != null &&
            state.solBalanceCluster < 0.00001
        val hasBalanceError = insufficientSol || insufficientToken || insufficientGasForSpl

        fun appendDigit(d: String) {
            val cur = state.buySolInput
            if (d == "." && cur.contains(".")) return
            val next = when {
                cur == "0" && d != "." -> d
                cur.isEmpty() && d == "." -> "0."
                cur.length >= 11 -> cur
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
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 24.sp,
                        letterSpacing = (-0.5).sp,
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

            // Active Self-Custody Exit Plan Sell Banner (when opened via 1-tap Exit Plan)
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

            // 2. Scrollable Middle Section: Honeypot Alert + Stacked Tonal Wells + Quote Strip
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // High-Severity Honeypot / Exit Danger Banner powered by live Vex audit
                if (isHighExitDanger) {
                    val sim = state.swapReceiveAudit?.takeIf {
                        it.tokenAddress.equals(receive.mint, ignoreCase = true)
                    }?.roundTripSim ?: state.tokenAudit?.takeIf {
                        it.tokenAddress.equals(receive.mint, ignoreCase = true)
                    }?.roundTripSim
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
                            VexMascot(mood = VexMood.ALERT, size = 46.dp)
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (sim?.honeypotSuspected == true) "Honeypot suspected" else "Extreme exit loss",
                                    color = VigilPalette.Danger,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                )
                                Text(
                                    text = sim?.summary?.ifBlank {
                                        "Live exit simulation shows severe loss attempting to sell ${receive.symbol}."
                                    } ?: "Live exit simulation detected high sell restrictions on ${receive.symbol}.",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }

                // Stacked Tonal Wells + Seam-Straddling Flip Button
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
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    VigilSectionOverline(text = "You pay")
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = payBalance?.let {
                                                "Balance ${PriceFormatter.formatTokenQty(it)}"
                                            } ?: if (state.walletAddress == null) "Connect wallet" else if (!isPayingSol) "Balance 0" else "Loading...",
                                            color = if (hasBalanceError) VigilPalette.Danger else VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                        )
                                        if (payBalance != null && payBalance > 0.0) {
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
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 36.sp,
                                        letterSpacing = (-1.0).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    SelectableTokenPill(
                                        symbol = pay.symbol,
                                        imageUrl = pay.imageUrl,
                                        onClick = { onOpenTokenPicker(SwapPickerSide.PAY) },
                                    )
                                }

                                Text(
                                    text = when {
                                        insufficientSol -> "Keep at least 0.005 SOL for network fees"
                                        insufficientToken -> "Insufficient ${pay.symbol} balance in your wallet"
                                        insufficientGasForSpl -> "Need at least 0.00001 SOL for network fees"
                                        inputUsdEst > 0.0 -> "≈ ${PriceFormatter.formatDisplayPrice(inputUsdEst, state.displayCurrency, state.usdToDisplayRate)}"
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
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 15.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        VigilSectionOverline(text = "You receive")
                                        if (receiveBalance != null && receiveBalance > 0.0) {
                                            Text(
                                                text = "Held ${PriceFormatter.formatTokenQty(receiveBalance)}",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                    Text(
                                        text = when {
                                            state.isFetchingQuote -> "Updating..."
                                            state.isAuditingSwapReceive -> "Checking safety..."
                                            else -> "Quote ${state.quoteSecondsLeft}s"
                                        },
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
                                        fontSize = 34.sp,
                                        letterSpacing = (-0.8).sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    SelectableTokenPill(
                                        symbol = receive.symbol,
                                        imageUrl = receive.imageUrl,
                                        onClick = { onOpenTokenPicker(SwapPickerSide.RECEIVE) },
                                    )
                                }

                                if (state.quoteError != null) {
                                    Text(text = state.quoteError, color = VigilPalette.Danger, fontSize = 12.sp)
                                } else if (outputUsdEst > 0.0) {
                                    Text(
                                        text = "≈ ${PriceFormatter.formatDisplayPrice(outputUsdEst, state.displayCurrency, state.usdToDisplayRate)}",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }

                    // Seam-Straddling Flip Button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(VigilPalette.SurfaceMid)
                            .border(3.5.dp, VigilPalette.Canvas, RoundedCornerShape(14.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                flipSpins += 1
                                onFlipDirection()
                            },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap),
                            contentDescription = "Flip swap pair",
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

                // Collapsible Transparent Quote Ledger (shows live rate, route, impact & network fee)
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
                                    text = rateLine ?: quote.routeLabels.firstOrNull().orEmpty().ifBlank { "Jupiter" },
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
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

            // 3. Built-in Borderless 3x4 Numeric Keypad + Sticky Primary CTA
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VigilNumericKeypad(
                    onDigit = ::appendDigit,
                    onBackspace = ::backspaceDigit,
                )

                if (isHighExitDanger) {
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
                                else -> "Swap ${pay.symbol.uppercase()} for ${receive.symbol.uppercase()}"
                            }
                            Text(
                                text = label,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectableTokenPill(
    symbol: String,
    imageUrl: String?,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.full),
        color = VigilPalette.SurfaceMid,
        border = BorderStroke(0.75.dp, VigilPalette.BorderSubtle),
        modifier = Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(VigilRadius.full))
            .vigilPressable(scaleDown = 0.96f, haptic = true) { onClick() },
    ) {
        Row(
            modifier = Modifier.padding(start = 7.dp, end = 10.dp),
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
                maxLines = 1,
            )
            Icon(
                painter = painterResource(R.drawable.ic_v_chevron_down),
                contentDescription = "Select token",
                tint = VigilPalette.InkSecondary,
                modifier = Modifier.size(13.dp),
            )
        }
    }
}

@Composable
private fun SwapTokenPickerView(
    side: SwapPickerSide,
    state: VigilUiState,
    onBack: () -> Unit,
    onQueryChange: (String) -> Unit,
    onSelect: (SwapTokenAsset) -> Unit,
) {
    val ctx = LocalContext.current
    val activeMint = if (side == SwapPickerSide.PAY) state.swapPayAsset.mint else state.swapReceiveAsset.mint
    val oppositeMint = if (side == SwapPickerSide.PAY) state.swapReceiveAsset.mint else state.swapPayAsset.mint
    val query = state.swapPickerQuery.trim()

    val walletHoldings = remember(state.ownWalletXray, state.solBalanceCluster, state.market.solPriceUsd) {
        val raw = state.ownWalletXray?.holdings.orEmpty()
            .filter { !it.isSpamOrDust && it.balance > 0.0 }
            .sortedByDescending { it.valueUsd }
            .toMutableList()
        val solBal = state.solBalanceCluster ?: 0.0
        if (solBal > 0.0 && raw.none { it.isNativeSol || it.mint == VigilViewModel.SOL_MINT }) {
            raw.add(
                0,
                com.vigilseeker.app.data.WalletHoldingXray(
                    mint = VigilViewModel.SOL_MINT,
                    symbol = "SOL",
                    name = "Solana",
                    imageUrl = state.market.solImageUrl,
                    decimals = 9,
                    balance = solBal,
                    priceUsd = state.market.solPriceUsd,
                    valueUsd = solBal * state.market.solPriceUsd,
                    priceChange24h = state.market.solChange24h,
                    liquidityUsd = state.market.solVolume24hUsd,
                    riskScore = 0,
                    healthScore = 100,
                    riskLevel = RiskLevel.LOW,
                    isNativeSol = true,
                    isVerified = true,
                ),
            )
        }
        raw
    }

    val balanceByMint = remember(walletHoldings) {
        walletHoldings.associate { it.mint to (it.balance to it.valueUsd) }
    }

    val quickChips = remember(state.market.solPriceUsd, state.market.solImageUrl, state.market.skrPriceUsd) {
        VigilViewModel.QUICK_SWAP_ASSETS.map { asset ->
            when (asset.mint) {
                VigilViewModel.SOL_MINT -> asset.copy(
                    priceUsd = state.market.solPriceUsd,
                    imageUrl = state.market.solImageUrl ?: asset.imageUrl,
                )
                VigilViewModel.SKR_MINT -> asset.copy(priceUsd = state.market.skrPriceUsd ?: 0.0)
                else -> asset
            }
        }
    }

    val marketCandidates = remember(state.feedStates, quickChips) {
        val seen = HashSet<String>()
        val list = mutableListOf<SwapTokenAsset>()
        quickChips.forEach {
            if (seen.add(it.mint)) list += it
        }
        val trending = state.feedStates[FeedTab.TRENDING]?.items.orEmpty()
        val topVol = state.feedStates[FeedTab.TOP_VOLUME]?.items.orEmpty()
        (trending + topVol).forEach { pool ->
            if (seen.add(pool.tokenAddress)) {
                list += SwapTokenAsset(
                    mint = pool.tokenAddress,
                    symbol = pool.symbol,
                    name = pool.name,
                    decimals = VigilViewModel.KNOWN_TOKEN_DECIMALS[pool.tokenAddress] ?: 6,
                    imageUrl = pool.imageUrl,
                    priceUsd = pool.priceUsd,
                    riskLevel = pool.riskLevel,
                    isVerified = pool.riskLevel == RiskLevel.LOW,
                )
            }
        }
        list
    }

    val filteredWallet = remember(walletHoldings, query) {
        if (query.isBlank()) {
            walletHoldings
        } else {
            walletHoldings.filter { h ->
                h.symbol.contains(query, ignoreCase = true) ||
                    h.name.contains(query, ignoreCase = true) ||
                    h.mint.contains(query, ignoreCase = true)
            }
        }
    }

    val filteredPopularAndSearch = remember(marketCandidates, state.swapPickerSearchResults, filteredWallet, query) {
        val walletMints = filteredWallet.map { it.mint }.toHashSet()
        val merged = linkedMapOf<String, SwapTokenAsset>()
        if (query.isBlank()) {
            marketCandidates.forEach { asset ->
                if (asset.mint !in walletMints) merged[asset.mint] = asset
            }
        } else {
            marketCandidates.forEach { asset ->
                if (asset.mint !in walletMints && (
                        asset.symbol.contains(query, ignoreCase = true) ||
                            asset.name.contains(query, ignoreCase = true) ||
                            asset.mint.contains(query, ignoreCase = true)
                        )
                ) {
                    merged[asset.mint] = asset
                }
            }
            state.swapPickerSearchResults.forEach { pool ->
                if (pool.tokenAddress !in walletMints && !merged.containsKey(pool.tokenAddress)) {
                    merged[pool.tokenAddress] = SwapTokenAsset(
                        mint = pool.tokenAddress,
                        symbol = pool.symbol,
                        name = pool.name,
                        decimals = VigilViewModel.KNOWN_TOKEN_DECIMALS[pool.tokenAddress] ?: 6,
                        imageUrl = pool.imageUrl,
                        priceUsd = pool.priceUsd,
                        riskLevel = pool.riskLevel,
                        isVerified = pool.riskLevel == RiskLevel.LOW,
                    )
                }
            }
        }
        merged.values.toList()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        VigilSubScreenHeader(
            title = if (side == SwapPickerSide.PAY) "Select token to pay" else "Select token to receive",
            onBack = onBack,
        )

        // Search input bar
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = VigilPalette.SurfaceLow,
            border = BorderStroke(0.75.dp, VigilPalette.Hairline),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (state.swapPickerQuery.isEmpty()) {
                        Text(
                            text = "Search token, ticker, or mint address",
                            color = VigilPalette.InkMuted,
                            fontSize = 14.sp,
                        )
                    }
                    BasicTextField(
                        value = state.swapPickerQuery,
                        onValueChange = onQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = VigilPalette.InkPrimary,
                            fontSize = 14.sp,
                            fontFamily = VigilFonts.Body,
                        ),
                        cursorBrush = SolidColor(VigilPalette.Volt),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.isSearchingSwapTokens) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.Volt,
                    )
                } else if (state.swapPickerQuery.isNotEmpty()) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Clear search",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onQueryChange("")
                            },
                    )
                }
            }
        }

        // Quick-tap major Solana chips (SOL, USDC, USDT, JUP, BONK, SKR)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            quickChips.forEach { chip ->
                val isSelectedHere = chip.mint.equals(activeMint, ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(VigilRadius.full),
                    color = if (isSelectedHere) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                    border = BorderStroke(
                        width = if (isSelectedHere) 1.dp else 0.75.dp,
                        color = if (isSelectedHere) VigilPalette.Volt.copy(alpha = 0.65f) else VigilPalette.Hairline,
                    ),
                    modifier = Modifier
                        .height(38.dp)
                        .clip(RoundedCornerShape(VigilRadius.full))
                        .vigilPressable(scaleDown = 0.95f) { onSelect(chip) },
                ) {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, end = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VigilTokenAvatar(
                            symbol = chip.symbol,
                            imageUrl = chip.imageUrl,
                            size = 22.dp,
                            shape = RoundedCornerShape(7.dp),
                        )
                        Text(
                            text = chip.symbol,
                            color = if (isSelectedHere) VigilPalette.Volt else VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (filteredWallet.isNotEmpty()) {
                item(key = "header_wallet") {
                    Text(
                        text = "Your wallet",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp, bottom = 6.dp),
                    )
                }
                items(filteredWallet, key = { "w_${it.mint}" }) { holding ->
                    val asset = SwapTokenAsset(
                        mint = holding.mint,
                        symbol = holding.symbol,
                        name = holding.name,
                        decimals = holding.decimals ?: VigilViewModel.KNOWN_TOKEN_DECIMALS[holding.mint] ?: 6,
                        imageUrl = holding.imageUrl,
                        priceUsd = holding.priceUsd,
                        riskLevel = holding.riskLevel,
                        isVerified = holding.isVerified,
                    )
                    SwapPickerTokenRow(
                        asset = asset,
                        heldBalance = holding.balance,
                        heldValueUsd = holding.valueUsd,
                        state = state,
                        isSelected = holding.mint.equals(activeMint, ignoreCase = true),
                        isOppositeSide = holding.mint.equals(oppositeMint, ignoreCase = true),
                        onClick = { onSelect(asset) },
                    )
                }
            }

            if (filteredPopularAndSearch.isNotEmpty()) {
                item(key = "header_market") {
                    Text(
                        text = if (query.isBlank()) "Popular on Solana" else "Search results",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = if (filteredWallet.isNotEmpty()) 14.dp else 4.dp, bottom = 6.dp),
                    )
                }
                items(filteredPopularAndSearch, key = { "m_${it.mint}" }) { asset ->
                    val heldPair = balanceByMint[asset.mint]
                    SwapPickerTokenRow(
                        asset = asset,
                        heldBalance = heldPair?.first,
                        heldValueUsd = heldPair?.second,
                        state = state,
                        isSelected = asset.mint.equals(activeMint, ignoreCase = true),
                        isOppositeSide = asset.mint.equals(oppositeMint, ignoreCase = true),
                        onClick = { onSelect(asset) },
                    )
                }
            }

            if (filteredWallet.isEmpty() && filteredPopularAndSearch.isEmpty() && !state.isSearchingSwapTokens) {
                item(key = "empty_picker") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 44.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VexMascot(mood = VexMood.CALM, size = 76.dp)
                        Text(
                            text = "No tokens found",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            text = "Try a ticker like USDC, JUP, BONK, or paste a Solana mint address.",
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SwapPickerTokenRow(
    asset: SwapTokenAsset,
    heldBalance: Double?,
    heldValueUsd: Double?,
    state: VigilUiState,
    isSelected: Boolean,
    isOppositeSide: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isSelected) VigilPalette.VoltContainer.copy(alpha = 0.65f) else Color.Transparent,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .vigilPressable(scaleDown = 0.98f) { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VigilTokenAvatar(
                    symbol = asset.symbol,
                    imageUrl = asset.imageUrl,
                    size = 40.dp,
                    shape = RoundedCornerShape(12.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = asset.symbol.uppercase(),
                            color = VigilPalette.InkPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                        )
                        if (isOppositeSide) {
                            Text(
                                text = "Flip",
                                color = VigilPalette.Volt,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Text(
                        text = asset.name.ifBlank { PriceFormatter.shortAddress(asset.mint, 4, 4) },
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (heldBalance != null && heldBalance > 0.0) {
                        Text(
                            text = PriceFormatter.formatTokenQty(heldBalance),
                            color = VigilPalette.InkPrimary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        if (heldValueUsd != null && heldValueUsd >= 0.01) {
                            Text(
                                text = PriceFormatter.formatDisplayPrice(
                                    usdPrice = heldValueUsd,
                                    currency = state.displayCurrency,
                                    usdToFiatRate = state.usdToDisplayRate,
                                    masked = state.hideBalances,
                                ),
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                        }
                    } else if (asset.priceUsd > 0.0) {
                        Text(
                            text = PriceFormatter.formatDisplayPrice(
                                usdPrice = asset.priceUsd,
                                currency = state.displayCurrency,
                                usdToFiatRate = state.usdToDisplayRate,
                            ),
                            color = VigilPalette.InkSecondary,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                        )
                    }
                }
                if (isSelected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_check),
                        contentDescription = "Selected",
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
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
            VexMascot(
                mood = if (receipt.isConfirmed) VexMood.SAFE else VexMood.SCAN,
                size = 92.dp,
            )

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
            if (receipt.isBuy && !boughtMint.isNullOrBlank() && boughtMint !in VigilViewModel.SAFE_SETTLEMENT_MINTS) {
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
                                    text = "Set TP, SL & rug guard with 1-tap exit",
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
