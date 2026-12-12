package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale

/**
 * Tab 3: Alerts — Ground-up CoinStats + Oura Redesign.
 * - Single-row editorial header: "Alerts" left; compact Check pill, Test bell circle & 48dp Vermilion "+" circle right.
 * - Zero WorkManager jargon, zero "<=" / ">=" symbols, zero 1dp border cages, zero stock Icons.Rounded.*.
 * - Bespoke art_empty_alerts hardware illustration for empty state.
 * - Borderless tonal cards with real squircle token logos, plain-English rules, thin price-proximity bar,
 *   native Signal Vermilion Switch, inline Quick swap when triggered, and Confirm -> UNDO delete flow.
 */
@Composable
fun AlertsScreen(
    state: VigilUiState,
    livePricesFlow: StateFlow<Map<String, LivePriceTick>>,
    onOpenNewAlert: () -> Unit,
    onEditAlert: (GuardAlert) -> Unit,
    onToggleAlert: (String) -> Unit,
    onRequestDeleteAlert: (GuardAlert) -> Unit,
    onInspectMint: (String) -> Unit,
    onQuickSwapMint: (String) -> Unit,
    onRunCheckNow: () -> Unit,
    onTestNotification: () -> Unit,
) {
    val ctx = LocalContext.current
    val livePrices by livePricesFlow.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilPalette.Canvas),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 14.dp,
            bottom = VigilSpacing.bottomDockClearance + 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // CoinStats Single-Row Header: "Alerts" + Check pill + Test Bell + 48dp Vermilion "+" Circle
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Alerts",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // Compact Check now pill
                    Surface(
                        onClick = {
                            if (!state.isCheckingAlertsNow) {
                                HapticEngine.pulseTick(ctx)
                                onRunCheckNow()
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.height(40.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (state.isCheckingAlertsNow) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = VigilPalette.Volt,
                                )
                                Text(
                                    text = "Checking",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = "Check alerts now",
                                    tint = VigilPalette.InkPrimary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = "Check",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }

                    // Quiet Test Notification Circle
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onTestNotification()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_bell_ping),
                                contentDescription = "Send test alert",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }

                    // Crisp 48dp Signal Vermilion "+" Circle (CoinStats signature)
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onOpenNewAlert()
                        },
                        shape = CircleShape,
                        color = VigilPalette.Volt,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_plus),
                                contentDescription = "Create alert",
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }

        if (state.alerts.isEmpty()) {
            // Composed Empty State with Bespoke Hardware Illustration
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.art_empty_alerts),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(148.dp),
                    )
                    Text(
                        text = "No alerts yet",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Get notified when a token crosses your price target or loses liquidity.",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(6.dp))
                    Button(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onOpenNewAlert()
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Volt,
                            contentColor = VigilPalette.OnVolt,
                        ),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Create first alert", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        } else {
            items(state.alerts, key = { it.id }) { alert ->
                val livePrice = livePrices[alert.tokenAddress]?.priceUsd ?: alert.lastValue.takeIf { it > 0 }
                AlertRowCard(
                    alert = alert,
                    currentPriceUsd = livePrice,
                    onClick = { onInspectMint(alert.tokenAddress) },
                    onToggle = {
                        HapticEngine.pulseTick(ctx)
                        onToggleAlert(alert.id)
                    },
                    onEdit = {
                        HapticEngine.pulseTick(ctx)
                        onEditAlert(alert)
                    },
                    onRequestDelete = {
                        HapticEngine.pulseTick(ctx)
                        onRequestDeleteAlert(alert)
                    },
                    onQuickSwap = {
                        HapticEngine.pulseTick(ctx)
                        onQuickSwapMint(alert.tokenAddress)
                    },
                )
            }
        }

        item { CoinGeckoFooter() }
    }
}

@Composable
private fun AlertRowCard(
    alert: GuardAlert,
    currentPriceUsd: Double?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onRequestDelete: () -> Unit,
    onQuickSwap: () -> Unit,
) {
    val isPriceCondition = alert.condition == GuardCondition.PRICE_BELOW || alert.condition == GuardCondition.PRICE_ABOVE
    val conditionText = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Drops below ${PriceFormatter.formatUsdPrice(alert.threshold)}"
        GuardCondition.PRICE_ABOVE -> "Rises above ${PriceFormatter.formatUsdPrice(alert.threshold)}"
        GuardCondition.PCT_MOVE_24H -> "Moves ±${String.format(Locale.US, "%.1f", alert.threshold)}% in 24h"
        GuardCondition.LIQUIDITY_DROP -> "Liquidity drops ${String.format(Locale.US, "%.0f", alert.threshold)}%"
        GuardCondition.WHALE_SELL_SPIKE -> "Whale sells exceed ${String.format(Locale.US, "%.0f", alert.threshold)}% in 1h"
        GuardCondition.RISK_ABOVE -> "Safety warning triggered"
    }

    val statusCaption = when {
        alert.triggered -> "Triggered"
        !alert.active -> "Paused"
        alert.repeat -> "Repeats"
        else -> "One time"
    }
    val statusCaptionColor = when {
        alert.triggered -> VigilPalette.Volt
        !alert.active -> VigilPalette.InkMuted
        else -> VigilPalette.InkMuted
    }

    val cardBg = when {
        alert.triggered -> VigilPalette.VoltContainer.copy(alpha = 0.65f)
        !alert.active -> VigilPalette.SurfaceLow.copy(alpha = 0.72f)
        else -> VigilPalette.SurfaceLow
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                VigilTokenAvatar(
                    symbol = alert.symbol,
                    imageUrl = alert.imageUrl,
                    size = 40.dp,
                    shape = RoundedCornerShape(12.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = statusCaption,
                        color = statusCaptionColor,
                        fontSize = 11.sp,
                        fontWeight = if (alert.triggered) FontWeight.Bold else FontWeight.Medium,
                    )
                    Text(
                        text = alert.symbol,
                        color = if (alert.active || alert.triggered) VigilPalette.InkPrimary else VigilPalette.InkSecondary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        text = conditionText,
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                    )
                }

                Switch(
                    checked = alert.active,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VigilPalette.OnVolt,
                        checkedTrackColor = VigilPalette.Volt,
                        uncheckedThumbColor = VigilPalette.InkSecondary,
                        uncheckedTrackColor = VigilPalette.SurfaceHigh,
                        uncheckedBorderColor = VigilPalette.SurfaceHigh,
                    ),
                )
            }

            // Thin Live Price-to-Target Progress Bar
            if (isPriceCondition && currentPriceUsd != null && currentPriceUsd > 0.0 && alert.threshold > 0.0) {
                val distPct = ((alert.threshold - currentPriceUsd) / currentPriceUsd) * 100.0
                val proximity = (1f - (kotlin.math.abs(distPct).toFloat() / 35f)).coerceIn(0.08f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Now ${PriceFormatter.formatUsdPrice(currentPriceUsd)}",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = "${if (distPct >= 0) "+" else ""}${String.format(Locale.US, "%.1f", distPct)}% away",
                            color = if (alert.triggered) VigilPalette.Volt else VigilPalette.InkSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(VigilPalette.SurfaceHigh),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(proximity)
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (alert.triggered) VigilPalette.Volt else VigilPalette.Safe),
                        )
                    }
                }
            }

            // Clean Action Row: Triggered Quick Swap + Edit & Delete Icons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (alert.triggered) {
                    Surface(
                        onClick = onQuickSwap,
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.Volt,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_swap),
                                contentDescription = null,
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Quick swap",
                                color = VigilPalette.OnVolt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onEdit() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_edit),
                            contentDescription = "Edit alert",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onRequestDelete() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_trash),
                            contentDescription = "Delete alert",
                            tint = VigilPalette.Danger,
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }
    }
}
