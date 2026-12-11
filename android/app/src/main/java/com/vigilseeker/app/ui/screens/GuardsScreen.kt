package com.vigilseeker.app.ui.screens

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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.TokenLogo
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts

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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentPadding = PaddingValues(top = 12.dp, bottom = 72.dp),
    ) {
        // 1. Clean Header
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
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (state.sgt.isGuardianUnlocked) VigilColors.SafeContainer
                                else VigilColors.SurfaceSubtle,
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "${state.alerts.size} / $maxSlots",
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

                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clickable { onTestNotification() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(VigilColors.AccentContainer)
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "Test alert",
                            fontFamily = VigilFonts.Display,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VigilColors.Accent,
                        )
                    }
                }
            }
        }

        // 2. Humanized Alert Composer (Below | Above | Risk)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(VigilColors.SurfaceSubtle)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(VigilColors.SurfaceMuted)
                        .padding(3.dp),
                ) {
                    GuardCondition.entries.forEach { cond ->
                        val selected = cond == selectedCondition
                        val label = when (cond) {
                            GuardCondition.PRICE_BELOW -> "Below"
                            GuardCondition.PRICE_ABOVE -> "Above"
                            GuardCondition.RISK_ABOVE -> "Risk"
                        }
                        Surface(
                            color = if (selected) Color.White else Color.Transparent,
                            shape = RoundedCornerShape(8.dp),
                            shadowElevation = if (selected) 1.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clickable {
                                    selectedCondition = cond
                                    if (cond == GuardCondition.RISK_ABOVE && thresholdInput.contains(".")) {
                                        thresholdInput = "50"
                                    } else if (cond != GuardCondition.RISK_ABOVE && thresholdInput == "50") {
                                        thresholdInput = "50.00"
                                    }
                                },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 13.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) VigilColors.TextPrimary else VigilColors.TextSecondary,
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CleanFieldBox(
                        label = "Token",
                        value = symbolInput,
                        prefix = null,
                        onValueChange = { symbolInput = it.uppercase().take(12) },
                        modifier = Modifier.weight(1f),
                    )
                    CleanFieldBox(
                        label = if (selectedCondition == GuardCondition.RISK_ABOVE) "Risk threshold" else "Target price",
                        value = thresholdInput,
                        prefix = if (selectedCondition == GuardCondition.RISK_ABOVE) null else "$",
                        onValueChange = { thresholdInput = it },
                        keyboardType = KeyboardType.Decimal,
                        modifier = Modifier.weight(1f),
                    )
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
                        .height(48.dp),
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilColors.Accent,
                        contentColor = Color.White,
                    ),
                ) {
                    Text(
                        text = "Create alert",
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                    )
                }
            }
        }

        // 3. Full-Bleed Active Alerts List
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Active alerts",
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = "${state.alerts.count { it.active }} enabled",
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.sp,
                    color = VigilColors.TextMuted,
                )
            }
        }

        if (state.alerts.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = "No alerts yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Create a price or risk alert above to receive notifications.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                }
            }
        } else {
            items(state.alerts, key = { it.id }) { alert ->
                val meta = poolLogos[alert.symbol.uppercase()]
                AlertRow(
                    alert = alert,
                    imageUrl = meta?.first,
                    tokenAddress = meta?.second ?: alert.tokenAddress,
                    onToggle = { onToggleAlert(alert.id) },
                    onDelete = { onDeleteAlert(alert.id) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 70.dp, end = 20.dp),
                    color = VigilColors.Divider,
                    thickness = 0.75.dp,
                )
            }
        }
    }
}

@Composable
private fun CleanFieldBox(
    label: String,
    value: String,
    prefix: String?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White)
            .padding(horizontal = 12.dp, vertical = 10.dp),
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
                        fontSize = 15.sp,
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
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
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
private fun AlertRow(
    alert: GuardAlert,
    imageUrl: String?,
    tokenAddress: String?,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val conditionText = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Drops below ${Formatters.price(alert.threshold)}"
        GuardCondition.PRICE_ABOVE -> "Rises above ${Formatters.price(alert.threshold)}"
        GuardCondition.RISK_ABOVE -> "Risk above ${alert.threshold.toInt()}"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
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
                    fontSize = 13.sp,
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
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable { onDelete() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_close),
                contentDescription = "Remove alert",
                tint = VigilColors.TextMuted.copy(alpha = 0.75f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
