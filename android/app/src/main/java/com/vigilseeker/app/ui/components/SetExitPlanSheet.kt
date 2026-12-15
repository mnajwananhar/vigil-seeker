package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.ExitPlanEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale
import kotlin.math.abs

private val TP_PRESETS: List<Pair<String, Double?>> = listOf(
    "Off" to null,
    "+25%" to 25.0,
    "+50%" to 50.0,
    "2x" to 100.0,
    "3x" to 200.0,
)

private val SL_PRESETS: List<Pair<String, Double?>> = listOf(
    "Off" to null,
    "-10%" to -10.0,
    "-20%" to -20.0,
    "-30%" to -30.0,
    "-50%" to -50.0,
)

private val EXIT_PLAN_STABLE_SYMBOLS = setOf("USDC", "USDT", "USDG", "PYUSD", "USDS", "EURC")

/**
 * Exit Plan Sheet (Take-Profit, Stop-Loss, and Rug Liquidity Guard):
 * - Scoped strictly to non-stable SPL tokens held in the connected Solana wallet.
 * - Uses live market price as read-only reference (no redundant editable entry price).
 * - Direct editable USD target price inputs for both Take Profit and Stop Loss, bidirectionally
 *   synced with quick percentage presets.
 */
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
        referencePriceUsd: Double,
        baselineLiquidityUsd: Double,
        takeProfitPriceUsd: Double?,
        takeProfitSellPct: Int,
        stopLossPriceUsd: Double?,
        rugLiquidityDropPct: Double?,
    ) -> Unit,
    onInspectToken: (String) -> Unit,
    onDeletePlan: (ExitPlan) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val editTarget = state.exitPlanEditTarget
    val initialPreset = state.exitPlanPresetToken

    val walletSplChoices = remember(state.ownWalletXray) {
        state.ownWalletXray?.holdings
            .orEmpty()
            .filter {
                !it.isNativeSol &&
                    !it.isSpamOrDust &&
                    it.balance > 0.0 &&
                    it.priceUsd > 0.0 &&
                    it.symbol.uppercase(Locale.US) !in EXIT_PLAN_STABLE_SYMBOLS
            }
    }

    var selectedToken by remember(editTarget?.id, initialPreset?.tokenAddress) {
        mutableStateOf(
            initialPreset ?: editTarget?.let {
                AlertTokenPreset(
                    symbol = it.symbol,
                    name = it.name,
                    tokenAddress = it.tokenAddress,
                    currentPriceUsd = it.lastObservedPriceUsd.takeIf { p -> p > 0.0 } ?: it.entryPriceUsd,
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

    val selectedHolding = remember(selectedToken?.tokenAddress, walletSplChoices) {
        val mint = selectedToken?.tokenAddress ?: return@remember null
        walletSplChoices.firstOrNull { it.mint.equals(mint, ignoreCase = true) }
    }

    val livePriceUsd = selectedHolding?.priceUsd?.takeIf { it > 0.0 }
        ?: selectedToken?.currentPriceUsd?.takeIf { it > 0.0 }
        ?: editTarget?.lastObservedPriceUsd?.takeIf { it > 0.0 }
        ?: editTarget?.entryPriceUsd?.takeIf { it > 0.0 }
        ?: 0.0

    var tpPriceInput by remember(editTarget?.id, selectedToken?.tokenAddress) {
        val initialTp = when {
            editTarget != null -> ExitPlanEvaluator.effectiveTakeProfitPriceUsd(editTarget)
            livePriceUsd > 0.0 -> ExitPlanEvaluator.targetPriceUsd(livePriceUsd, 50.0)
            else -> null
        }
        mutableStateOf(initialTp?.let { formatExitPriceInput(it) }.orEmpty())
    }
    var takeProfitSellPct by remember(editTarget?.id) {
        mutableIntStateOf(editTarget?.takeProfitSellPct ?: 50)
    }
    var slPriceInput by remember(editTarget?.id, selectedToken?.tokenAddress) {
        val initialSl = when {
            editTarget != null -> ExitPlanEvaluator.effectiveStopLossPriceUsd(editTarget)
            livePriceUsd > 0.0 -> ExitPlanEvaluator.targetPriceUsd(livePriceUsd, -20.0)
            else -> null
        }
        mutableStateOf(initialSl?.let { formatExitPriceInput(it) }.orEmpty())
    }
    var rugGuardEnabled by remember(editTarget?.id) {
        mutableStateOf(if (editTarget != null) editTarget.rugLiquidityDropPct != null else true)
    }

    val tpRawClean = tpPriceInput.trim().replace(",", ".")
    val parsedTpPrice = tpRawClean.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val tpFormatError = tpRawClean.isNotEmpty() && parsedTpPrice == null
    val tpBelowLiveError = parsedTpPrice != null && livePriceUsd > 0.0 && parsedTpPrice <= livePriceUsd
    val tpPctFromLive = if (parsedTpPrice != null && livePriceUsd > 0.0) {
        ((parsedTpPrice - livePriceUsd) / livePriceUsd) * 100.0
    } else null

    val slRawClean = slPriceInput.trim().replace(",", ".")
    val parsedSlPrice = slRawClean.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val slFormatError = slRawClean.isNotEmpty() && parsedSlPrice == null
    val slAboveLiveError = parsedSlPrice != null && livePriceUsd > 0.0 && parsedSlPrice >= livePriceUsd
    val slPctFromLive = if (parsedSlPrice != null && livePriceUsd > 0.0) {
        ((parsedSlPrice - livePriceUsd) / livePriceUsd) * 100.0
    } else null

    val hasAnyRule = parsedTpPrice != null || parsedSlPrice != null || rugGuardEnabled
    val hasValidationError = tpFormatError || tpBelowLiveError || slFormatError || slAboveLiveError
    val canSave = state.walletAddress != null &&
        selectedToken != null &&
        selectedToken?.tokenAddress != VigilViewModel.SOL_MINT &&
        livePriceUsd > 0.0 &&
        hasAnyRule &&
        !hasValidationError

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VigilSubScreenHeader(
                title = if (editTarget != null) "Edit exit plan" else "Exit plan",
                subtitle = "Keys stay in your wallet. Sell in 1 tap when target hits.",
                onBack = onDismiss,
            )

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
                            VexMascot(mood = VexMood.CALM, size = 84.dp)
                            Text(
                                text = "Connect your wallet first",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Exit plans protect SPL tokens held in your connected Solana wallet.",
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

                state.ownWalletXray == null && state.isScanningOwnWallet -> {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                color = VigilPalette.Volt,
                                strokeWidth = 2.5.dp,
                            )
                            Text(
                                text = "Scanning your wallet holdings...",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Checking held SPL tokens so you can set exact Take-Profit and Stop-Loss targets.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                textAlign = TextAlign.Center,
                            )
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
                            VexMascot(mood = VexMood.CALM, size = 84.dp)
                            Text(
                                text = "No eligible tokens in your wallet yet",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = "Hold any non-stable Solana SPL token first, then return here to set exact Take-Profit, Stop-Loss, and Rug Guard targets.",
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
                                                tpPriceInput = formatExitPriceInput(
                                                    ExitPlanEvaluator.targetPriceUsd(h.priceUsd, 50.0),
                                                )
                                                slPriceInput = formatExitPriceInput(
                                                    ExitPlanEvaluator.targetPriceUsd(h.priceUsd, -20.0),
                                                )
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
                                                text = PriceFormatter.formatDisplayPrice(
                                                    h.valueUsd,
                                                    state.displayCurrency,
                                                    state.usdToDisplayRate,
                                                ),
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                style = TextStyle(fontFeatureSettings = "tnum"),
                                            )
                                            Text(
                                                text = PriceFormatter.formatUsdPrice(h.priceUsd),
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.sp,
                                                style = TextStyle(fontFeatureSettings = "tnum"),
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

                    // Read-Only Selected Holding & Live Price Reference Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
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
                                        size = 38.dp,
                                    )
                                    Column {
                                        Text(
                                            text = tok.symbol,
                                            color = VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                        )
                                        val holdLine = if (selectedHolding != null) {
                                            "${PriceFormatter.formatTokenQty(selectedHolding.balance)} ${tok.symbol} (${
                                                PriceFormatter.formatDisplayPrice(
                                                    selectedHolding.valueUsd,
                                                    state.displayCurrency,
                                                    state.usdToDisplayRate,
                                                )
                                            })"
                                        } else {
                                            tok.name
                                        }
                                        Text(
                                            text = holdLine,
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            style = TextStyle(fontFeatureSettings = "tnum"),
                                        )
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "Live price",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = PriceFormatter.formatUsdPrice(livePriceUsd),
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }
                            }
                            if (editTarget == null && walletSplChoices.size > 1) {
                                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    Text(
                                        text = "Switch token",
                                        color = VigilPalette.Volt,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                selectedToken = null
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                    }

                    // 1. Take Profit: Direct Price Input + Quick % Presets + Sell Portion
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        border = if (tpBelowLiveError || tpFormatError) {
                            BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.65f))
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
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
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Take profit (USD)",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = when {
                                        tpPriceInput.isBlank() -> "Off"
                                        tpBelowLiveError -> "Above live price"
                                        tpPctFromLive != null -> "+${String.format(Locale.US, "%.1f", tpPctFromLive)}%"
                                        else -> "Invalid"
                                    },
                                    color = when {
                                        tpPriceInput.isBlank() -> VigilPalette.InkMuted
                                        tpBelowLiveError || tpFormatError -> VigilPalette.Danger
                                        else -> VigilPalette.Safe
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }

                            // Direct Editable Take Profit Target Price Input
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "$",
                                        color = if (parsedTpPrice != null) VigilPalette.Safe else VigilPalette.InkMuted,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (tpPriceInput.isEmpty()) {
                                            Text(
                                                text = "Type target price (optional)",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 14.sp,
                                            )
                                        }
                                        BasicTextField(
                                            value = tpPriceInput,
                                            onValueChange = { raw ->
                                                val sanitized = raw.replace(",", ".")
                                                if (sanitized.all { it.isDigit() || it == '.' } &&
                                                    sanitized.count { it == '.' } <= 1 &&
                                                    sanitized.length <= 16
                                                ) {
                                                    tpPriceInput = sanitized
                                                }
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            textStyle = TextStyle(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Mono,
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            cursorBrush = SolidColor(VigilPalette.Safe),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (tpPriceInput.isNotEmpty()) {
                                        Text(
                                            text = "Clear",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    HapticEngine.pulseTick(ctx)
                                                    tpPriceInput = ""
                                                }
                                                .padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }

                            // Quick % Preset Chips (fill exact target price directly into the input)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                TP_PRESETS.forEach { (label, pctVal) ->
                                    val selected = if (pctVal == null) {
                                        tpPriceInput.isBlank()
                                    } else {
                                        tpPctFromLive != null && abs(tpPctFromLive - pctVal) < 0.75
                                    }
                                    Surface(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            tpPriceInput = if (pctVal == null) {
                                                ""
                                            } else {
                                                formatExitPriceInput(
                                                    ExitPlanEvaluator.targetPriceUsd(livePriceUsd, pctVal),
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                color = if (selected) VigilPalette.Safe else VigilPalette.InkSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }

                            if (tpBelowLiveError) {
                                Text(
                                    text = "Take profit must be higher than live price (${PriceFormatter.formatUsdPrice(livePriceUsd)}).",
                                    color = VigilPalette.Danger,
                                    fontSize = 11.5.sp,
                                )
                            }

                            if (parsedTpPrice != null && !tpBelowLiveError) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    val estText = if (selectedHolding != null) {
                                        val sellQty = selectedHolding.balance * (takeProfitSellPct / 100.0)
                                        val estUsd = sellQty * parsedTpPrice
                                        "Est. ${
                                            PriceFormatter.formatDisplayPrice(
                                                estUsd,
                                                state.displayCurrency,
                                                state.usdToDisplayRate,
                                            )
                                        }"
                                    } else {
                                        "Sell when hit"
                                    }
                                    Text(
                                        text = estText,
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                        listOf(25, 50, 100).forEach { pct ->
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
                                                    text = "Sell $pct%",
                                                    color = if (sel) VigilPalette.Volt else VigilPalette.InkSecondary,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Stop Loss: Direct Price Input + Quick % Presets
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        border = if (slAboveLiveError || slFormatError) {
                            BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.65f))
                        } else null,
                        modifier = Modifier.fillMaxWidth(),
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
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Stop loss (USD)",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = when {
                                        slPriceInput.isBlank() -> "Off"
                                        slAboveLiveError -> "Below live price"
                                        slPctFromLive != null -> "${String.format(Locale.US, "%.1f", slPctFromLive)}%"
                                        else -> "Invalid"
                                    },
                                    color = when {
                                        slPriceInput.isBlank() -> VigilPalette.InkMuted
                                        else -> VigilPalette.Danger
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                            }

                            // Direct Editable Stop Loss Price Input
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "$",
                                        color = if (parsedSlPrice != null) VigilPalette.Danger else VigilPalette.InkMuted,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (slPriceInput.isEmpty()) {
                                            Text(
                                                text = "Type stop price (optional)",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 14.sp,
                                            )
                                        }
                                        BasicTextField(
                                            value = slPriceInput,
                                            onValueChange = { raw ->
                                                val sanitized = raw.replace(",", ".")
                                                if (sanitized.all { it.isDigit() || it == '.' } &&
                                                    sanitized.count { it == '.' } <= 1 &&
                                                    sanitized.length <= 16
                                                ) {
                                                    slPriceInput = sanitized
                                                }
                                            },
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                            textStyle = TextStyle(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Mono,
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFeatureSettings = "tnum",
                                            ),
                                            cursorBrush = SolidColor(VigilPalette.Danger),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (slPriceInput.isNotEmpty()) {
                                        Text(
                                            text = "Clear",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable {
                                                    HapticEngine.pulseTick(ctx)
                                                    slPriceInput = ""
                                                }
                                                .padding(horizontal = 6.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }

                            // Quick % Preset Chips
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                SL_PRESETS.forEach { (label, pctVal) ->
                                    val selected = if (pctVal == null) {
                                        slPriceInput.isBlank()
                                    } else {
                                        slPctFromLive != null && abs(slPctFromLive - pctVal) < 0.75
                                    }
                                    Surface(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            slPriceInput = if (pctVal == null) {
                                                ""
                                            } else {
                                                formatExitPriceInput(
                                                    ExitPlanEvaluator.targetPriceUsd(livePriceUsd, pctVal),
                                                )
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) VigilPalette.DangerSurface else VigilPalette.SurfaceMid,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(34.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = label,
                                                color = if (selected) VigilPalette.Danger else VigilPalette.InkSecondary,
                                                fontSize = 11.5.sp,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            )
                                        }
                                    }
                                }
                            }

                            if (slAboveLiveError) {
                                Text(
                                    text = "Stop loss must be lower than live price (${PriceFormatter.formatUsdPrice(livePriceUsd)}).",
                                    color = VigilPalette.Danger,
                                    fontSize = 11.5.sp,
                                )
                            } else if (parsedSlPrice != null && selectedHolding != null) {
                                Text(
                                    text = "Sells 100% (${PriceFormatter.formatTokenQty(selectedHolding.balance)} ${tok.symbol}) for est. ${
                                        PriceFormatter.formatDisplayPrice(
                                            selectedHolding.balance * parsedSlPrice,
                                            state.displayCurrency,
                                            state.usdToDisplayRate,
                                        )
                                    }",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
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
                                livePriceUsd,
                                selectedHolding?.liquidityUsd?.takeIf { it > 0.0 } ?: tok.liquidityUsd,
                                parsedTpPrice,
                                takeProfitSellPct,
                                parsedSlPrice,
                                if (rugGuardEnabled) 30.0 else null,
                            )
                        },
                        enabled = canSave,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp),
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

private fun formatExitPriceInput(price: Double): String {
    if (!price.isFinite() || price <= 0.0) return ""
    return when {
        price >= 1.0 -> String.format(Locale.US, "%.4f", price).trimEnd('0').trimEnd('.')
        price >= 0.001 -> String.format(Locale.US, "%.6f", price).trimEnd('0').trimEnd('.')
        else -> String.format(Locale.US, "%.8f", price).trimEnd('0').trimEnd('.')
    }
}
