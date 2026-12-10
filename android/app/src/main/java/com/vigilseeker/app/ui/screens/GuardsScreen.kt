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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.ui.theme.VigilColors

@Composable
fun GuardsScreen(
    state: VigilUiState,
    onAddAlert: (symbol: String, mint: String, condition: GuardCondition, threshold: Double) -> Unit,
    onToggleAlert: (String) -> Unit,
    onDeleteAlert: (String) -> Unit,
    onTestNotification: () -> Unit,
) {
    var symbolInput by remember { mutableStateOf("SOL") }
    var thresholdInput by remember { mutableStateOf("50.0") }
    var selectedCondition by remember { mutableStateOf(GuardCondition.PRICE_BELOW) }
    val maxSlots = if (state.sgt.isGuardianUnlocked) 12 else 4

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Guard Sentinel",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Phone-native haptic & notification threat alerts",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                }
                Surface(
                    color = if (state.sgt.isGuardianUnlocked) VigilColors.EmeraldContainer else VigilColors.Surface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(
                        1.dp,
                        if (state.sgt.isGuardianUnlocked) VigilColors.Emerald else VigilColors.Border,
                    ),
                ) {
                    Text(
                        text = "${state.alerts.size} / $maxSlots SLOTS",
                        color = if (state.sgt.isGuardianUnlocked) VigilColors.Emerald else VigilColors.TextSecondary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // Quick Add Guard Card
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VigilColors.Border),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Arm New Guard Rule",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = symbolInput,
                            onValueChange = { symbolInput = it.uppercase().take(12) },
                            label = { Text("Token", fontSize = 11.sp) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VigilColors.Emerald,
                                unfocusedBorderColor = VigilColors.Border,
                                focusedTextColor = VigilColors.TextPrimary,
                                unfocusedTextColor = VigilColors.TextPrimary,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = thresholdInput,
                            onValueChange = { thresholdInput = it },
                            label = {
                                Text(
                                    if (selectedCondition == GuardCondition.RISK_ABOVE) "Risk Score" else "USD Price",
                                    fontSize = 11.sp,
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = VigilColors.Emerald,
                                unfocusedBorderColor = VigilColors.Border,
                                focusedTextColor = VigilColors.TextPrimary,
                                unfocusedTextColor = VigilColors.TextPrimary,
                            ),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        GuardCondition.entries.forEach { cond ->
                            val selected = cond == selectedCondition
                            val label = when (cond) {
                                GuardCondition.PRICE_BELOW -> "Price <"
                                GuardCondition.PRICE_ABOVE -> "Price >"
                                GuardCondition.RISK_ABOVE -> "Risk >="
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) VigilColors.EmeraldContainer else VigilColors.Ground)
                                    .clickable { selectedCondition = cond },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) VigilColors.Emerald else VigilColors.TextSecondary,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val thresh = thresholdInput.toDoubleOrNull() ?: return@Button
                                if (symbolInput.isNotBlank()) {
                                    onAddAlert(symbolInput, symbolInput, selectedCondition, thresh)
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.Emerald,
                                contentColor = Color(0xFF061A12),
                            ),
                        ) {
                            Text("Arm Guard", fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onTestNotification,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VigilColors.Amber.copy(alpha = 0.6f)),
                        ) {
                            Text("Test Alert & Haptic", fontSize = 12.sp, color = VigilColors.Amber)
                        }
                    }
                }
            }
        }

        // Active Guards List
        items(state.alerts, key = { it.id }) { alert ->
            GuardAlertCard(
                alert = alert,
                onToggle = { onToggleAlert(alert.id) },
                onDelete = { onDeleteAlert(alert.id) },
            )
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun GuardAlertCard(
    alert: GuardAlert,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val conditionText = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Drops below $${alert.threshold}"
        GuardCondition.PRICE_ABOVE -> "Breaks above $${alert.threshold}"
        GuardCondition.RISK_ABOVE -> "Risk score >= ${alert.threshold.toInt()}/100"
    }
    Surface(
        color = VigilColors.Surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            1.dp,
            if (alert.triggered) VigilColors.Crimson else VigilColors.Border,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = alert.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    if (alert.triggered) {
                        Text(
                            text = "TRIGGERED",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = VigilColors.Crimson,
                        )
                    }
                }
                Text(
                    text = conditionText,
                    style = MaterialTheme.typography.bodySmall,
                    color = VigilColors.TextSecondary,
                )
                Text(
                    text = "Remove",
                    fontSize = 11.sp,
                    color = VigilColors.TextMuted,
                    modifier = Modifier
                        .padding(top = 4.dp)
                        .clickable { onDelete() },
                )
            }
            Switch(
                checked = alert.active,
                onCheckedChange = { onToggle() },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF061A12),
                    checkedTrackColor = VigilColors.Emerald,
                ),
            )
        }
    }
}
