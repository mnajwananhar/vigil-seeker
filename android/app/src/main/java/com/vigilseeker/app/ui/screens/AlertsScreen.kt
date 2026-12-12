package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.formatPriceUsd
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing

private data class QuickAlertTarget(val symbol: String, val mint: String, val defaultThreshold: String)

private val PRESET_TARGETS = listOf(
    QuickAlertTarget("SOL", "So11111111111111111111111111111111111111112", "55"),
    QuickAlertTarget("JUP", "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", "0.18"),
    QuickAlertTarget("SKR", "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", "0.02"),
    QuickAlertTarget("BONK", "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", "0.00001"),
)

@Composable
fun AlertsScreen(
    state: VigilUiState,
    onAddAlert: (symbol: String, tokenAddress: String, condition: GuardCondition, threshold: Double) -> Unit,
    onToggleAlert: (String) -> Unit,
    onDeleteAlert: (String) -> Unit,
    onTestNotification: () -> Unit,
    onRunCheckNow: () -> Unit,
) {
    var selectedTarget by remember { mutableStateOf(PRESET_TARGETS.first()) }
    var selectedCondition by remember { mutableStateOf(GuardCondition.PRICE_BELOW) }
    var thresholdText by remember { mutableStateOf("55") }

    val activeCount = state.alerts.count { it.active }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = VigilSpacing.bottomDockClearance),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Price Alerts",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Checks every 15 min even when the app is closed",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Surface(
                    color = VigilPalette.SurfaceMid,
                    shape = RoundedCornerShape(VigilRadius.full),
                    border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(VigilRadius.full))
                        .clickable { onTestNotification() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bell_ping),
                            contentDescription = "Send sample notification",
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
        }

        // Plain-English Alert Composer
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md)
                    .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.lg))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = "Notify me when",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PRESET_TARGETS) { target ->
                        val sel = target.symbol == selectedTarget.symbol
                        Surface(
                            color = if (sel) VigilPalette.SurfaceElevated else VigilPalette.Canvas,
                            shape = RoundedCornerShape(VigilRadius.full),
                            border = BorderStroke(
                                1.dp,
                                if (sel) VigilPalette.Volt else VigilPalette.Hairline,
                            ),
                            modifier = Modifier
                                .clip(RoundedCornerShape(VigilRadius.full))
                                .clickable {
                                    selectedTarget = target
                                    thresholdText = if (selectedCondition == GuardCondition.RISK_ABOVE) {
                                        "55"
                                    } else {
                                        target.defaultThreshold
                                    }
                                },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                VigilTokenAvatar(target.symbol, null, size = 18.dp)
                                Text(
                                    text = target.symbol,
                                    color = if (sel) VigilPalette.InkPrimary else VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    listOf(
                        GuardCondition.PRICE_BELOW to "Drops below",
                        GuardCondition.PRICE_ABOVE to "Rises above",
                        GuardCondition.RISK_ABOVE to "Turns risky",
                    ).forEach { (cond, label) ->
                        val active = selectedCondition == cond
                        Column(
                            modifier = Modifier
                                .clickable {
                                    selectedCondition = cond
                                    thresholdText = if (cond == GuardCondition.RISK_ABOVE) {
                                        "55"
                                    } else {
                                        selectedTarget.defaultThreshold
                                    }
                                }
                                .padding(vertical = 2.dp),
                        ) {
                            Text(
                                text = label,
                                color = if (active) VigilPalette.Volt else VigilPalette.InkMuted,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            )
                            Spacer(Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (active) 24.dp else 0.dp)
                                    .height(2.dp)
                                    .background(VigilPalette.Volt),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selectedCondition != GuardCondition.RISK_ABOVE) {
                        Surface(
                            color = VigilPalette.Canvas,
                            shape = RoundedCornerShape(VigilRadius.md),
                            border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp),
                            ) {
                                Text(
                                    text = "$",
                                    color = VigilPalette.InkMuted,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Spacer(Modifier.width(8.dp))
                                BasicTextField(
                                    value = thresholdText,
                                    onValueChange = { raw ->
                                        if (raw.all { it.isDigit() || it == '.' } && raw.length <= 12) {
                                            thresholdText = raw
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.titleMedium.copy(
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = "Warn if ${selectedTarget.symbol} liquidity drops or heavy selling hits",
                            color = VigilPalette.InkSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Surface(
                        color = VigilPalette.Volt,
                        shape = RoundedCornerShape(VigilRadius.md),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(VigilRadius.md))
                            .clickable {
                                val num = if (selectedCondition == GuardCondition.RISK_ABOVE) {
                                    55.0
                                } else {
                                    thresholdText.toDoubleOrNull()
                                }
                                if (num != null && num > 0.0) {
                                    onAddAlert(
                                        selectedTarget.symbol,
                                        selectedTarget.mint,
                                        selectedCondition,
                                        num,
                                    )
                                }
                            },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 18.dp),
                        ) {
                            Text(
                                text = "Add Alert",
                                color = VigilPalette.OnVolt,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Your Alerts ($activeCount)",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = "Check now",
                    color = VigilPalette.Volt,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { onRunCheckNow() },
                )
            }
        }

        if (state.alerts.isEmpty()) {
            item {
                Text(
                    text = "No alerts yet. Add one above to track prices in the background.",
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = VigilSpacing.lg, vertical = 20.dp),
                )
            }
        } else {
            items(state.alerts, key = { it.id }) { alert ->
                AlertMonitorRow(
                    alert = alert,
                    onToggle = { onToggleAlert(alert.id) },
                    onDelete = { onDeleteAlert(alert.id) },
                )
            }
        }

        item {
            CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
        }
    }
}

@Composable
private fun AlertMonitorRow(
    alert: GuardAlert,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val conditionText = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Drops below ${formatPriceUsd(alert.threshold)}"
        GuardCondition.PRICE_ABOVE -> "Rises above ${formatPriceUsd(alert.threshold)}"
        GuardCondition.RISK_ABOVE -> "Warn if liquidity or safety drops"
    }
    val statusLabel = when {
        alert.triggered -> "Triggered"
        alert.active -> "Active"
        else -> "Paused"
    }
    val statusColor = when {
        alert.triggered -> VigilPalette.Danger
        alert.active -> VigilPalette.Safe
        else -> VigilPalette.InkMuted
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VigilSpacing.lg, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(alert.symbol, null, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = alert.symbol,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = conditionText,
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (alert.lastValue > 0.0 && alert.condition != GuardCondition.RISK_ABOVE) {
                    Text(
                        text = "Currently ${formatPriceUsd(alert.lastValue)}",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Switch(
                checked = alert.active,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = VigilPalette.OnVolt,
                    checkedTrackColor = VigilPalette.Volt,
                    uncheckedThumbColor = VigilPalette.InkSecondary,
                    uncheckedTrackColor = VigilPalette.SurfaceHigh,
                ),
            )
            Spacer(Modifier.width(6.dp))
            Icon(
                painter = painterResource(R.drawable.ic_trash),
                contentDescription = "Delete alert",
                tint = VigilPalette.InkMuted,
                modifier = Modifier
                    .size(20.dp)
                    .clickable { onDelete() },
            )
        }
        HorizontalDivider(
            color = VigilPalette.Hairline.copy(alpha = 0.65f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = VigilSpacing.lg),
        )
    }
}
