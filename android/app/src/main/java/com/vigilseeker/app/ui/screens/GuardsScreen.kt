package com.vigilseeker.app.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.TokenLogo
import com.vigilseeker.app.ui.components.vigilGlass
import com.vigilseeker.app.ui.components.vigilGlassPill
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts
import java.util.Locale

@Composable
fun GuardsScreen(
    state: VigilUiState,
    onAddAlert: (symbol: String, mint: String, condition: GuardCondition, threshold: Double) -> Unit,
    onToggleAlert: (String) -> Unit,
    onDeleteAlert: (String) -> Unit,
    onTestNotification: () -> Unit,
) {
    var symbolInput by remember { mutableStateOf("SOL") }
    var thresholdInput by remember { mutableStateOf("50.00") }
    var selectedCondition by remember { mutableStateOf(GuardCondition.PRICE_BELOW) }
    val maxSlots = if (state.sgt.isGuardianUnlocked) 12 else 4
    val poolLogos = remember(state.pools) {
        state.pools.associate { it.symbol.uppercase() to (it.imageUrl to it.tokenAddress) }
    }

    // Live spot reference for the active symbol inside the glass trigger studio
    val liveSpotUsd: Double? = remember(symbolInput, state.market, state.pools) {
        when (symbolInput.trim().uppercase()) {
            "SOL", "WSOL" -> state.market.solPriceUsd.takeIf { it > 0 }
            "SKR" -> state.market.skrPriceUsd
            "JUP" -> state.market.jupPriceUsd
            "BONK" -> state.market.bonkPriceUsd
            else -> state.pools.firstOrNull {
                it.symbol.equals(symbolInput.trim(), ignoreCase = true)
            }?.priceUsd
        }
    }
    val parsedThreshold = thresholdInput.toDoubleOrNull()
    val deltaBadge: Pair<String, Color>? = remember(selectedCondition, liveSpotUsd, parsedThreshold) {
        when (selectedCondition) {
            GuardCondition.RISK_ABOVE -> {
                val r = (parsedThreshold ?: 50.0).toInt().coerceIn(0, 100)
                val safeFloor = (100 - r).coerceIn(0, 100)
                "Safety ≤ $safeFloor" to VigilColors.Caution
            }
            GuardCondition.PRICE_BELOW, GuardCondition.PRICE_ABOVE -> {
                if (liveSpotUsd != null && liveSpotUsd > 0 && parsedThreshold != null && parsedThreshold > 0) {
                    val pct = ((parsedThreshold - liveSpotUsd) / liveSpotUsd) * 100.0
                    val sign = if (pct >= 0) "+" else ""
                    val label = String.format(Locale.US, "%s%.1f%% vs spot", sign, pct)
                    label to if (pct >= 0) VigilColors.Safe else VigilColors.Danger
                } else {
                    null
                }
            }
        }
    }

    val ctaLabel = remember(symbolInput, selectedCondition, thresholdInput) {
        val sym = symbolInput.ifBlank { "SOL" }
        val v = thresholdInput.toDoubleOrNull()
        when (selectedCondition) {
            GuardCondition.PRICE_BELOW -> "Watch $sym below ${v?.let { Formatters.price(it) } ?: "$50.00"}"
            GuardCondition.PRICE_ABOVE -> "Watch $sym above ${v?.let { Formatters.price(it) } ?: "$65.00"}"
            GuardCondition.RISK_ABOVE -> "Flag $sym risk ≥ ${v?.toInt() ?: 50}"
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 116.dp),
    ) {
        // 1. Clean Native Header with Glass Capacity Pill & Tactile Bell Ping Action
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Alerts",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Box(
                        modifier = Modifier
                            .vigilGlassPill(elevation = 2.dp)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "${state.alerts.size} of $maxSlots",
                            style = TextStyle(
                                fontFamily = VigilFonts.Sans,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                fontFeatureSettings = "tnum",
                                color = if (state.sgt.isGuardianUnlocked) VigilColors.Safe else VigilColors.TextSecondary,
                            ),
                        )
                    }
                }

                // Tactile frosted glass ping button with custom bell-wave vector icon
                Row(
                    modifier = Modifier
                        .height(40.dp)
                        .vigilGlassPill(elevation = 4.dp)
                        .clickable { onTestNotification() }
                        .padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bell_ping),
                        contentDescription = "Send ping",
                        tint = VigilColors.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Send ping",
                        fontFamily = VigilFonts.Display,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VigilColors.Accent,
                    )
                }
            }
        }

        // 2. Frosted Liquid-Glass Trigger Studio (ZERO 3-box grey segmented tabs!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .vigilGlass(shape = RoundedCornerShape(24.dp), elevation = 12.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Live Token Spot Strip
                val symClean = symbolInput.trim().uppercase().ifEmpty { "SOL" }
                val symMeta = poolLogos[symClean]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TokenLogo(
                            symbol = symClean,
                            imageUrl = symMeta?.first,
                            tokenAddress = symMeta?.second,
                            size = 34.dp,
                        )
                        Column {
                            Text(
                                text = symClean,
                                fontFamily = VigilFonts.Display,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = VigilColors.TextPrimary,
                            )
                            Text(
                                text = liveSpotUsd?.let { "Live spot ${Formatters.price(it)}" } ?: "Custom Solana token",
                                style = TextStyle(
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 12.sp,
                                    fontFeatureSettings = "tnum",
                                    color = VigilColors.TextSecondary,
                                ),
                            )
                        }
                    }

                    deltaBadge?.let { (txt, tint) ->
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(tint.copy(alpha = 0.13f))
                                .padding(horizontal = 9.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = txt,
                                style = TextStyle(
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                    color = tint,
                                ),
                            )
                        }
                    }
                }

                // Editorial Hairline Underline Trigger Mode Tabs (Icon + Label + 2.5dp Cobalt indicator — ZERO AI grey box!)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        TriggerUnderlineTab(
                            iconRes = R.drawable.ic_arrow_down,
                            label = "Price drop",
                            selected = selectedCondition == GuardCondition.PRICE_BELOW,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedCondition = GuardCondition.PRICE_BELOW
                                if (liveSpotUsd != null && liveSpotUsd > 0) {
                                    thresholdInput = formatPresetInput(liveSpotUsd * 0.90)
                                } else if (thresholdInput == "50") {
                                    thresholdInput = "50.00"
                                }
                            },
                        )
                        TriggerUnderlineTab(
                            iconRes = R.drawable.ic_arrow_up,
                            label = "Price target",
                            selected = selectedCondition == GuardCondition.PRICE_ABOVE,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedCondition = GuardCondition.PRICE_ABOVE
                                if (liveSpotUsd != null && liveSpotUsd > 0) {
                                    thresholdInput = formatPresetInput(liveSpotUsd * 1.15)
                                } else if (thresholdInput == "50") {
                                    thresholdInput = "65.00"
                                }
                            },
                        )
                        TriggerUnderlineTab(
                            iconRes = R.drawable.ic_risk_warning,
                            label = "Safety risk",
                            selected = selectedCondition == GuardCondition.RISK_ABOVE,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                selectedCondition = GuardCondition.RISK_ABOVE
                                thresholdInput = "50"
                            },
                        )
                    }
                    HorizontalDivider(color = VigilColors.Divider, thickness = 1.dp)
                }

                // Clean Frosted Inline Inputs
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    GlassFieldBox(
                        label = "Asset",
                        value = symbolInput,
                        prefix = null,
                        onValueChange = { symbolInput = it.uppercase().take(12) },
                        modifier = Modifier.weight(0.9f),
                    )
                    GlassFieldBox(
                        label = if (selectedCondition == GuardCondition.RISK_ABOVE) "Risk score (0–100)" else "Trigger price",
                        value = thresholdInput,
                        prefix = if (selectedCondition == GuardCondition.RISK_ABOVE) null else "$",
                        onValueChange = { thresholdInput = it },
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1.1f),
                    )
                }

                // One-Thumb Quick Offset Presets (real mobile finance UX!)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when (selectedCondition) {
                        GuardCondition.PRICE_BELOW -> {
                            listOf("-5%" to 0.95, "-10%" to 0.90, "-20%" to 0.80).forEach { (lbl, mult) ->
                                PresetGlassChip(
                                    label = lbl,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val base = liveSpotUsd ?: 58.0
                                        thresholdInput = formatPresetInput(base * mult)
                                    },
                                )
                            }
                        }
                        GuardCondition.PRICE_ABOVE -> {
                            listOf("+5%" to 1.05, "+15%" to 1.15, "+30%" to 1.30).forEach { (lbl, mult) ->
                                PresetGlassChip(
                                    label = lbl,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        val base = liveSpotUsd ?: 58.0
                                        thresholdInput = formatPresetInput(base * mult)
                                    },
                                )
                            }
                        }
                        GuardCondition.RISK_ABOVE -> {
                            listOf("Caution 35" to "35", "High 50" to "50", "Critical 70" to "70").forEach { (lbl, v) ->
                                PresetGlassChip(
                                    label = lbl,
                                    modifier = Modifier.weight(1f),
                                    onClick = { thresholdInput = v },
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        val thresh = thresholdInput.toDoubleOrNull() ?: return@Button
                        if (symbolInput.isNotBlank()) {
                            onAddAlert(symbolInput, symbolInput, selectedCondition, thresh)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilColors.Accent,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = ctaLabel,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // 3. Active Watchlist Monitors Section Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active monitors",
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = "${state.alerts.count { it.active }} armed",
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = VigilColors.TextSecondary,
                )
            }
        }

        if (state.alerts.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                        .vigilGlass(shape = RoundedCornerShape(20.dp), elevation = 6.dp)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "No monitors armed yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Set a price target or safety floor above for instant Seeker notifications.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                }
            }
        } else {
            items(state.alerts, key = { it.id }) { alert ->
                val meta = poolLogos[alert.symbol.uppercase()]
                AlertGlassRow(
                    alert = alert,
                    imageUrl = meta?.first,
                    tokenAddress = meta?.second ?: alert.tokenAddress,
                    onToggle = { onToggleAlert(alert.id) },
                    onDelete = { onDeleteAlert(alert.id) },
                )
            }
        }

        item { CoinGeckoAttributionFooter() }
    }
}

private fun formatPresetInput(v: Double): String = when {
    v >= 10.0 -> String.format(Locale.US, "%.2f", v)
    v >= 1.0 -> String.format(Locale.US, "%.3f", v)
    v >= 0.01 -> String.format(Locale.US, "%.4f", v)
    else -> String.format(Locale.US, "%.6f", v)
}

@Composable
private fun TriggerUnderlineTab(
    @DrawableRes iconRes: Int,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val fg = if (selected) VigilColors.Accent else VigilColors.TextSecondary
    Column(
        modifier = modifier
            .clickable { onClick() }
            .padding(top = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.padding(bottom = 10.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                fontFamily = VigilFonts.Sans,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .height(2.5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(if (selected) VigilColors.Accent else Color.Transparent),
        )
    }
}

@Composable
private fun PresetGlassChip(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.72f))
            .border(0.75.dp, VigilColors.Border, RoundedCornerShape(10.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = TextStyle(
                fontFamily = VigilFonts.Sans,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                color = VigilColors.TextSecondary,
            ),
        )
    }
}

@Composable
private fun GlassFieldBox(
    label: String,
    value: String,
    prefix: String?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.78f))
            .border(1.dp, Color(0x180F172A), RoundedCornerShape(14.dp))
            .padding(horizontal = 13.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            fontFamily = VigilFonts.Sans,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = VigilColors.TextSecondary,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (prefix != null) {
                Text(
                    text = prefix,
                    style = TextStyle(
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VigilColors.TextMuted,
                    ),
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    fontFeatureSettings = "tnum",
                    color = VigilColors.TextPrimary,
                ),
                cursorBrush = SolidColor(VigilColors.Accent),
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun AlertGlassRow(
    alert: GuardAlert,
    imageUrl: String?,
    tokenAddress: String?,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val conditionText = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Notify below ${Formatters.price(alert.threshold)}"
        GuardCondition.PRICE_ABOVE -> "Notify above ${Formatters.price(alert.threshold)}"
        GuardCondition.RISK_ABOVE -> "Flag if risk reaches ${alert.threshold.toInt()}+"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 5.dp)
            .vigilGlass(shape = RoundedCornerShape(18.dp), elevation = 6.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(
            symbol = alert.symbol,
            imageUrl = imageUrl,
            tokenAddress = tokenAddress,
            size = 38.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = alert.symbol,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = VigilColors.TextPrimary,
                )
                if (alert.triggered) {
                    Text(
                        text = "Triggered",
                        fontFamily = VigilFonts.Sans,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VigilColors.Danger,
                    )
                }
            }
            Text(
                text = conditionText,
                style = TextStyle(
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.5.sp,
                    fontFeatureSettings = "tnum",
                    color = VigilColors.TextSecondary,
                ),
            )
        }
        Switch(
            checked = alert.active,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = VigilColors.Accent,
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = VigilColors.SurfaceMuted,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
        Spacer(Modifier.width(6.dp))
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable { onDelete() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = "Remove alert",
                tint = VigilColors.TextMuted.copy(alpha = 0.78f),
                modifier = Modifier.size(15.dp),
            )
        }
    }
}
