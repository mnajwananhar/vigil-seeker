package com.vigilseeker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.ExitPlanEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

private val TP_PRESETS: List<Pair<String, Double?>> = listOf(
    "Off" to null,
    "+50%" to 50.0,
    "2x" to 100.0,
    "3x" to 200.0,
    "5x" to 400.0,
)

private val SL_PRESETS: List<Pair<String, Double?>> = listOf(
    "Off" to null,
    "-15%" to -15.0,
    "-25%" to -25.0,
    "-40%" to -40.0,
)

/**
 * Self-Custody Exit Plan Sheet:
 * Strictly scoped to real SPL tokens held in the user's connected Solana wallet.
 * Never allows picking unowned random tokens (that belongs to Price Alerts).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetExitPlanSheet(
    state: VigilUiState,
    onConnectWallet: () -> Unit,
    onBrowseMarkets: () -> Unit,
    onSave: (
        editId: String?,
        symbol: String,
        name: String,
        tokenAddress: String,
        imageUrl: String?,
        entryPriceUsd: Double,
        baselineLiquidityUsd: Double,
        takeProfitPct: Double?,
        takeProfitSellPct: Int,
        stopLossPct: Double?,
        rugLiquidityDropPct: Double?,
    ) -> Unit,
    onInspectToken: (String) -> Unit,
    onDeletePlan: (ExitPlan) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val editTarget = state.exitPlanEditTarget
    val initialPreset = state.exitPlanPresetToken

    val walletSplChoices = remember(state.ownWalletXray) {
        state.ownWalletXray?.holdings
            .orEmpty()
            .filter { !it.isNativeSol && !it.isSpamOrDust && it.balance > 0.0 && it.priceUsd > 0.0 }
    }

    var selectedToken by remember(editTarget?.id, initialPreset?.tokenAddress) {
        mutableStateOf(
            initialPreset ?: editTarget?.let {
                AlertTokenPreset(
                    symbol = it.symbol,
                    name = it.name,
                    tokenAddress = it.tokenAddress,
                    currentPriceUsd = it.entryPriceUsd,
                    liquidityUsd = it.baselineLiquidityUsd,
                    imageUrl = it.imageUrl,
                )
            } ?: walletSplChoices.singleOrNull()?.let { only ->
                AlertTokenPreset(
                    symbol = only.symbol,
                    name = only.name,
                    tokenAddress = only.mint,
                    currentPriceUsd = only.priceUsd,
                    liquidityUsd = only.liquidityUsd,
                    imageUrl = only.imageUrl,
                )
            },
        )
    }

    var entryPriceInput by remember(editTarget?.id, selectedToken?.tokenAddress) {
        mutableStateOf(
            formatEntryPriceInput(
                editTarget?.entryPriceUsd?.takeIf { it > 0.0 }
                    ?: selectedToken?.currentPriceUsd?.takeIf { it > 0.0 }
                    ?: 0.0,
            ),
        )
    }
    var takeProfitPct by remember(editTarget?.id) {
        mutableStateOf(if (editTarget != null) editTarget.takeProfitPct else 100.0)
    }
    var takeProfitSellPct by remember(editTarget?.id) {
        mutableIntStateOf(editTarget?.takeProfitSellPct ?: 50)
    }
    var stopLossPct by remember(editTarget?.id) {
        mutableStateOf(if (editTarget != null) editTarget.stopLossPct else -25.0)
    }
    var rugGuardEnabled by remember(editTarget?.id) {
        mutableStateOf(if (editTarget != null) editTarget.rugLiquidityDropPct != null else true)
    }

    val selectedHolding = remember(selectedToken?.tokenAddress, walletSplChoices) {
        val mint = selectedToken?.tokenAddress ?: return@remember null
        walletSplChoices.firstOrNull { it.mint.equals(mint, ignoreCase = true) }
    }

    val parsedEntryPrice = entryPriceInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    val hasAnyRule = takeProfitPct != null || stopLossPct != null || rugGuardEnabled
    val canSave = state.walletAddress != null &&
        selectedToken != null &&
        selectedToken?.tokenAddress != VigilViewModel.SOL_MINT &&
        parsedEntryPrice > 0.0 &&
        hasAnyRule

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VigilPalette.Canvas,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(VigilPalette.BorderSubtle),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = if (editTarget != null) "Edit exit plan" else "Self-custody exit plan",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                    )
                    Text(
                        text = "Keys stay in your wallet. Sell in 1 tap when hit.",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                    )
                }
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            when {
                state.walletAddress == null -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Connect your wallet first",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Exit plans only protect SPL tokens you hold in your connected Solana wallet.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onDismiss()
                                    onConnectWallet()
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilPalette.Volt,
                                    contentColor = VigilPalette.OnVolt,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("Connect wallet", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                        }
                    }
                }

                selectedToken == null && walletSplChoices.isEmpty() -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "No SPL tokens in your wallet yet",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Buy or receive any Solana SPL token first, then return here to arm Take-Profit, Stop-Loss, and Rug Guard.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            Button(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onDismiss()
                                    onBrowseMarkets()
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilPalette.Volt,
                                    contentColor = VigilPalette.OnVolt,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text("Explore Markets", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            }
                        }
                    }
                }

                selectedToken == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Choose a token from your wallet",
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                walletSplChoices.forEachIndexed { idx, h ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                selectedToken = AlertTokenPreset(
                                                    symbol = h.symbol,
                                                    name = h.name,
                                                    tokenAddress = h.mint,
                                                    currentPriceUsd = h.priceUsd,
                                                    liquidityUsd = h.liquidityUsd,
                                                    imageUrl = h.imageUrl,
                                                )
                                                entryPriceInput = formatEntryPriceInput(h.priceUsd)
                                            }
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            VigilTokenAvatar(
                                                symbol = h.symbol,
                                                imageUrl = h.imageUrl,
                                                size = 34.dp,
                                            )
                                            Column {
                                                Text(
                                                    text = h.symbol,
                                                    color = VigilPalette.InkPrimary,
                                                    fontFamily = VigilFonts.Display,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                                Text(
                                                    text = "${PriceFormatter.formatTokenQty(h.balance)} ${h.symbol}",
                                                    color = VigilPalette.InkMuted,
                                                    fontSize = 12.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                text = PriceFormatter.formatCompactUsd(h.valueUsd),
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = PriceFormatter.formatUsdPrice(h.priceUsd),
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                    }
                                    if (idx < walletSplChoices.lastIndex) {
                                        HorizontalDivider(
                                            color = VigilPalette.Hairline,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                else -> {
                    val tok = selectedToken!!
                    // Selected Wallet Holding Banner
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                VigilTokenAvatar(
                                    symbol = tok.symbol,
                                    imageUrl = tok.imageUrl,
                                    size = 36.dp,
                                )
                                Column {
                                    Text(
                                        text = tok.symbol,
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                    )
                                    val sub = if (selectedHolding != null) {
                                        "Holding ${PriceFormatter.formatTokenQty(selectedHolding.balance)} ${tok.symbol} (${PriceFormatter.formatCompactUsd(selectedHolding.valueUsd)})"
                                    } else {
                                        "Live ${PriceFormatter.formatUsdPrice(tok.currentPriceUsd)}"
                                    }
                                    Text(
                                        text = sub,
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (editTarget == null && walletSplChoices.size > 1) {
                                Text(
                                    text = "Switch",
                                    color = VigilPalette.Volt,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            HapticEngine.pulseTick(ctx)
                                            selectedToken = null
                                        }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    // Entry Price Input
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Entry price (USD)",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Spacer(Modifier.height(3.dp))
                                BasicTextField(
                                    value = entryPriceInput,
                                    onValueChange = { raw ->
                                        if (raw.all { it.isDigit() || it == '.' } && raw.count { it == '.' } <= 1 && raw.length <= 14) {
                                            entryPriceInput = raw
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = TextStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (tok.currentPriceUsd > 0.0) {
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        entryPriceInput = formatEntryPriceInput(tok.currentPriceUsd)
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = VigilPalette.SurfaceMid,
                                ) {
                                    Text(
                                        text = "Use live",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 1. Take Profit Controls
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val tp = takeProfitPct
                            val tpPrice = if (tp != null && parsedEntryPrice > 0.0) {
                                ExitPlanEvaluator.targetPriceUsd(parsedEntryPrice, tp)
                            } else 0.0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Take profit",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (tpPrice > 0.0) "Target ${PriceFormatter.formatUsdPrice(tpPrice)}" else "Off",
                                    color = if (tp != null) VigilPalette.Safe else VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TP_PRESETS.forEach { (label, pctVal) ->
                                    val selected = takeProfitPct == pctVal
                                    Surface(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            takeProfitPct = pctVal
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                color = if (selected) VigilPalette.Safe else VigilPalette.InkSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                            if (tp != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val estText = if (selectedHolding != null && tpPrice > 0.0) {
                                        val sellQty = selectedHolding.balance * (takeProfitSellPct / 100.0)
                                        val estUsd = sellQty * tpPrice
                                        "Est. ${PriceFormatter.formatCompactUsd(estUsd)} (${PriceFormatter.formatTokenQty(sellQty)} ${tok.symbol})"
                                    } else {
                                        "Amount to sell when hit"
                                    }
                                    Text(
                                        text = estText,
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        listOf(50 to "Sell 50%", 100 to "Sell 100%").forEach { (pct, label) ->
                                            val sel = takeProfitSellPct == pct
                                            Surface(
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    takeProfitSellPct = pct
                                                },
                                                shape = RoundedCornerShape(9.dp),
                                                color = if (sel) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (sel) VigilPalette.Volt else VigilPalette.InkSecondary,
                                                    fontSize = 12.sp,
                                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Stop Loss Controls
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val sl = stopLossPct
                            val slPrice = if (sl != null && parsedEntryPrice > 0.0) {
                                ExitPlanEvaluator.targetPriceUsd(parsedEntryPrice, sl)
                            } else 0.0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Stop loss",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = if (slPrice > 0.0) "Exit ${PriceFormatter.formatUsdPrice(slPrice)}" else "Off",
                                    color = if (sl != null) VigilPalette.Danger else VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SL_PRESETS.forEach { (label, pctVal) ->
                                    val selected = stopLossPct == pctVal
                                    Surface(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            stopLossPct = pctVal
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) VigilPalette.DangerSurface else VigilPalette.SurfaceMid,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                color = if (selected) VigilPalette.Danger else VigilPalette.InkSecondary,
                                                fontSize = 12.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }
                            if (sl != null && selectedHolding != null && slPrice > 0.0) {
                                Text(
                                    text = "Sells 100% (${PriceFormatter.formatTokenQty(selectedHolding.balance)} ${tok.symbol}) for est. ${PriceFormatter.formatCompactUsd(selectedHolding.balance * slPrice)}",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }

                    // 3. Rug Liquidity Guard Toggle
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    HapticEngine.pulseTick(ctx)
                                    rugGuardEnabled = !rugGuardEnabled
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Rug liquidity guard",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Urgent sell alert if pool liquidity drops 30% or token flips critical",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = rugGuardEnabled,
                                onCheckedChange = {
                                    HapticEngine.pulseTick(ctx)
                                    rugGuardEnabled = it
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VigilPalette.OnVolt,
                                    checkedTrackColor = VigilPalette.Volt,
                                    checkedBorderColor = VigilPalette.Volt,
                                    uncheckedThumbColor = VigilPalette.InkSecondary,
                                    uncheckedTrackColor = VigilPalette.SurfaceMid,
                                    uncheckedBorderColor = VigilPalette.BorderSubtle,
                                ),
                            )
                        }
                    }

                    // Primary CTA
                    Button(
                        onClick = {
                            onSave(
                                editTarget?.id,
                                tok.symbol,
                                tok.name,
                                tok.tokenAddress,
                                tok.imageUrl,
                                parsedEntryPrice,
                                tok.liquidityUsd,
                                takeProfitPct,
                                takeProfitSellPct,
                                stopLossPct,
                                if (rugGuardEnabled) 30.0 else null,
                            )
                        },
                        enabled = canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Volt,
                            contentColor = VigilPalette.OnVolt,
                            disabledContainerColor = VigilPalette.SurfaceMid,
                            disabledContentColor = VigilPalette.InkMuted,
                        ),
                    ) {
                        Text(
                            text = if (editTarget != null) "Update exit plan" else "Arm exit plan",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }

                    // Edit mode quick actions (View token | Delete)
                    if (editTarget != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onDismiss()
                                    onInspectToken(editTarget.tokenAddress)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "View token",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onDismiss()
                                    onDeletePlan(editTarget)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = VigilPalette.DangerSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Delete plan",
                                        color = VigilPalette.Danger,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

private fun formatEntryPriceInput(price: Double): String {
    if (!price.isFinite() || price <= 0.0) return ""
    return when {
        price >= 1.0 -> String.format(Locale.US, "%.4f", price).trimEnd('0').trimEnd('.')
        price >= 0.001 -> String.format(Locale.US, "%.6f", price).trimEnd('0').trimEnd('.')
        else -> String.format(Locale.US, "%.8f", price).trimEnd('0').trimEnd('.')
    }
}
