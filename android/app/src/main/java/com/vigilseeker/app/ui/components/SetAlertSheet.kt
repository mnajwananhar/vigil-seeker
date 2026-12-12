package com.vigilseeker.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.AlertEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Ground-up Alert Creation & Edit Sheet (GeckoTerminal s03 + CoinStats s03 craft).
 * - Zero OutlinedTextField boxes, zero 1dp cages, zero stock Icons.Rounded.*.
 * - 51M+ Solana token live search picker.
 * - Collision-free AlertTargetPreviewChart with glowing Vermilion target node.
 * - Underlined editorial condition tabs (Below | Above | Move % | Liquidity | Whale).
 * - Clean borderless tonal threshold well with live delta %, presets, segmented frequency,
 *   plain-English sentence, inline validation, and imePadding().
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetAlertSheet(
    state: VigilUiState,
    onSearchTokens: (String) -> Unit,
    onSave: (
        editId: String?,
        symbol: String,
        tokenAddress: String,
        condition: GuardCondition,
        threshold: Double,
        repeat: Boolean,
        baselineLiquidityUsd: Double,
        imageUrl: String?,
    ) -> Unit,
    onInspectToken: (String) -> Unit,
    onDeleteAlert: (com.vigilseeker.app.data.GuardAlert) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val editTarget = state.alertSheetEditTarget
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedToken by remember(editTarget?.id, state.alertSheetPresetToken?.tokenAddress) {
        mutableStateOf(
            state.alertSheetPresetToken ?: AlertTokenPreset(
                symbol = "SOL",
                name = "Solana",
                tokenAddress = "So11111111111111111111111111111111111111112",
                currentPriceUsd = state.market.solPriceUsd.takeIf { it > 0 } ?: 57.80,
                liquidityUsd = state.market.solVolume24hUsd,
                imageUrl = state.market.solImageUrl,
                sparkline = state.market.solSparkline7d,
            ),
        )
    }

    var searchQuery by remember { mutableStateOf("") }
    var showTokenPicker by remember(editTarget?.id, state.alertSheetPresetToken?.tokenAddress) {
        mutableStateOf(editTarget == null && state.alertSheetPresetToken == null)
    }

    var condition by remember(editTarget?.id) {
        mutableStateOf(editTarget?.condition ?: GuardCondition.PRICE_BELOW)
    }
    var thresholdText by remember(editTarget?.id, selectedToken.tokenAddress, condition) {
        val initial = when {
            editTarget != null && editTarget.condition == condition -> formatEditableNumber(editTarget.threshold)
            condition == GuardCondition.PRICE_BELOW -> formatEditableNumber(selectedToken.currentPriceUsd * 0.95)
            condition == GuardCondition.PRICE_ABOVE -> formatEditableNumber(selectedToken.currentPriceUsd * 1.10)
            condition == GuardCondition.PCT_MOVE_24H -> "15"
            condition == GuardCondition.LIQUIDITY_DROP -> "25"
            condition == GuardCondition.WHALE_SELL_SPIKE -> "75"
            else -> "65"
        }
        mutableStateOf(initial)
    }
    var repeat by remember(editTarget?.id) { mutableStateOf(editTarget?.repeat ?: false) }
    var validationError by remember { mutableStateOf<String?>(null) }

    val parsedThreshold = thresholdText.trim().replace(",", ".").toDoubleOrNull()
    val isPriceMode = condition == GuardCondition.PRICE_BELOW || condition == GuardCondition.PRICE_ABOVE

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
            // Subtle Drag Handle
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(VigilPalette.BorderSubtle),
            )

            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (editTarget != null) "Edit alert" else "New alert",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                )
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

            // Borderless Selected Token Bar
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(enabled = editTarget == null) {
                        HapticEngine.pulseTick(ctx)
                        showTokenPicker = !showTokenPicker
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VigilTokenAvatar(
                        symbol = selectedToken.symbol,
                        imageUrl = selectedToken.imageUrl,
                        size = 40.dp,
                        shape = RoundedCornerShape(12.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedToken.symbol,
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            text = "Now ${PriceFormatter.formatUsdPrice(selectedToken.currentPriceUsd)}",
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                        )
                    }
                    if (editTarget == null) {
                        Text(
                            text = if (showTokenPicker) "Hide" else "Change",
                            color = VigilPalette.Volt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // 51M+ Token Search Picker (borderless tonal search + list)
            if (showTokenPicker && editTarget == null) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.fillMaxWidth(),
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
                                modifier = Modifier.size(17.dp),
                            )
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search any Solana token or paste CA",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = {
                                        searchQuery = it
                                        onSearchTokens(it)
                                    },
                                    singleLine = true,
                                    textStyle = TextStyle(color = VigilPalette.InkPrimary, fontSize = 14.sp),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (state.isSearchingAlertTokens) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = VigilPalette.Volt,
                                )
                            }
                        }
                    }

                    val suggestions: List<PoolRadarItem> = if (searchQuery.trim().length >= 2) {
                        state.alertSearchResults
                    } else {
                        state.activePools.take(5)
                    }
                    if (suggestions.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column {
                                suggestions.take(5).forEachIndexed { idx, pool ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                selectedToken = AlertTokenPreset(
                                                    symbol = pool.symbol,
                                                    name = pool.name,
                                                    tokenAddress = pool.tokenAddress,
                                                    currentPriceUsd = pool.priceUsd,
                                                    liquidityUsd = pool.liquidityUsd,
                                                    imageUrl = pool.imageUrl,
                                                    sparkline = pool.sparkline,
                                                )
                                                showTokenPicker = false
                                                validationError = null
                                            }
                                            .padding(horizontal = 14.dp, vertical = 11.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        VigilTokenAvatar(
                                            symbol = pool.symbol,
                                            imageUrl = pool.imageUrl,
                                            size = 30.dp,
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pool.symbol,
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = pool.name,
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = PriceFormatter.formatUsdPrice(pool.priceUsd),
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    if (idx < suggestions.take(5).lastIndex) {
                                        HorizontalDivider(
                                            thickness = 0.5.dp,
                                            color = VigilPalette.Hairline,
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Collision-Free Mini Target Chart (GeckoTerminal s03 + Glowing Vermilion Node)
            if (isPriceMode && selectedToken.currentPriceUsd > 0.0) {
                AlertTargetPreviewChart(
                    currentPrice = selectedToken.currentPriceUsd,
                    targetPrice = parsedThreshold?.takeIf { it > 0.0 },
                    sparkline = selectedToken.sparkline,
                )
            }

            // Underlined Editorial Condition Tabs (matches Markets & Token Detail language)
            val conditionTabs = listOf(
                GuardCondition.PRICE_BELOW to "Below",
                GuardCondition.PRICE_ABOVE to "Above",
                GuardCondition.PCT_MOVE_24H to "Move %",
                GuardCondition.LIQUIDITY_DROP to "Liquidity",
                GuardCondition.WHALE_SELL_SPIKE to "Whale",
            )
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    conditionTabs.forEach { (mode, label) ->
                        val active = condition == mode
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .clickable {
                                    HapticEngine.pulseTick(ctx)
                                    condition = mode
                                    validationError = null
                                }
                                .padding(top = 4.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                fontSize = 14.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .width(if (active) 28.dp else 0.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(if (active) VigilPalette.Volt else VigilPalette.Canvas),
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = VigilPalette.Hairline)
            }

            // Borderless Tonal Target Input Well
            val fieldLabel = when (condition) {
                GuardCondition.PRICE_BELOW, GuardCondition.PRICE_ABOVE -> "Target price (USD)"
                GuardCondition.PCT_MOVE_24H -> "24h price swing (%)"
                GuardCondition.LIQUIDITY_DROP -> "Liquidity drop (%)"
                GuardCondition.WHALE_SELL_SPIKE -> "1h sell share threshold (%)"
                GuardCondition.RISK_ABOVE -> "Safety threshold"
            }

            val deltaPct = if (isPriceMode && parsedThreshold != null && selectedToken.currentPriceUsd > 0.0) {
                ((parsedThreshold - selectedToken.currentPriceUsd) / selectedToken.currentPriceUsd) * 100.0
            } else null

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(text = fieldLabel, color = VigilPalette.InkMuted, fontSize = 12.sp)
                            if (deltaPct != null && deltaPct.isFinite()) {
                                Text(
                                    text = "${if (deltaPct >= 0) "+" else ""}${String.format(Locale.US, "%.1f", deltaPct)}%",
                                    color = if (deltaPct >= 0) VigilPalette.Safe else VigilPalette.Danger,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isPriceMode) {
                                Text(
                                    text = "$",
                                    color = VigilPalette.InkMuted,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    modifier = Modifier.padding(end = 4.dp),
                                )
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                if (thresholdText.isEmpty()) {
                                    Text(
                                        text = "0",
                                        color = VigilPalette.InkMuted,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                    )
                                }
                                BasicTextField(
                                    value = thresholdText,
                                    onValueChange = { raw ->
                                        if (raw.all { it.isDigit() || it == '.' } && raw.count { it == '.' } <= 1 && raw.length <= 14) {
                                            thresholdText = raw
                                            validationError = null
                                        }
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    textStyle = TextStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (!isPriceMode && condition != GuardCondition.RISK_ABOVE) {
                                Text(
                                    text = "%",
                                    color = VigilPalette.InkMuted,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 22.sp,
                                )
                            }
                        }
                    }
                }
                if (validationError != null) {
                    Text(
                        text = validationError!!,
                        color = VigilPalette.Danger,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
            }

            // Quick Percentage Preset Pills (borderless tonal)
            if (isPriceMode && selectedToken.currentPriceUsd > 0.0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf("-10%" to 0.90, "-5%" to 0.95, "+10%" to 1.10, "+25%" to 1.25).forEach { (label, mult) ->
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                condition = if (mult < 1.0) GuardCondition.PRICE_BELOW else GuardCondition.PRICE_ABOVE
                                thresholdText = formatEditableNumber(selectedToken.currentPriceUsd * mult)
                                validationError = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    color = if (mult < 1.0) VigilPalette.Danger else VigilPalette.Safe,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // Borderless Segmented Frequency Control (Notify once | Repeat)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf(false to "Notify once", true to "Repeat").forEach { (isRep, label) ->
                        val selected = repeat == isRep
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) VigilPalette.SurfaceHigh else VigilPalette.SurfaceLow)
                                .clickable {
                                    HapticEngine.pulseTick(ctx)
                                    repeat = isRep
                                }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Quiet Plain-English Preview Sentence
            if (parsedThreshold != null && parsedThreshold > 0.0) {
                Text(
                    text = AlertEvaluator.humanConditionSummary(selectedToken.symbol, condition, parsedThreshold),
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }

            // Primary Signal Vermilion Save CTA
            Button(
                onClick = {
                    val v = parsedThreshold
                    if (v == null || v <= 0.0) {
                        validationError = "Enter a number greater than 0"
                        return@Button
                    }
                    if ((condition == GuardCondition.LIQUIDITY_DROP || condition == GuardCondition.WHALE_SELL_SPIKE) &&
                        (v < 5.0 || v > 99.0)
                    ) {
                        validationError = "Enter a percentage between 5% and 99%"
                        return@Button
                    }
                    HapticEngine.pulseConfirm(ctx)
                    onSave(
                        editTarget?.id,
                        selectedToken.symbol,
                        selectedToken.tokenAddress,
                        condition,
                        v,
                        repeat,
                        selectedToken.liquidityUsd,
                        selectedToken.imageUrl,
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_bell_ping),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (editTarget != null) "Save changes" else "Save alert",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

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
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "View token",
                                color = VigilPalette.InkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onDismiss()
                            onDeleteAlert(editTarget)
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.DangerSurface,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_trash),
                                contentDescription = null,
                                tint = VigilPalette.Danger,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Delete",
                                color = VigilPalette.Danger,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun formatEditableNumber(v: Double): String {
    if (!v.isFinite() || v <= 0.0) return ""
    val scale = when {
        v >= 100.0 -> 2
        v >= 1.0 -> 4
        v >= 0.001 -> 6
        else -> 8
    }
    return BigDecimal.valueOf(v)
        .setScale(scale, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString()
}
