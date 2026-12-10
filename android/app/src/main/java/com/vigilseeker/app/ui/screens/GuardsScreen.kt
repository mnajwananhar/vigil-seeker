package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.layout.ContentScale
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
    var thresholdInput by remember { mutableStateOf("50.0") }
    var selectedCondition by remember { mutableStateOf(GuardCondition.PRICE_BELOW) }
    val maxSlots = if (state.sgt.isGuardianUnlocked) 12 else 4

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Editorial Header + Slot Pill
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                            text = "Heads-up threat alerts & haptic triggers",
                            style = MaterialTheme.typography.bodySmall,
                            color = VigilColors.TextSecondary,
                        )
                    }
                    Surface(
                        color = if (state.sgt.isGuardianUnlocked) VigilColors.SafeContainer else VigilColors.Surface,
                        shape = RoundedCornerShape(999.dp),
                        border = BorderStroke(
                            1.dp,
                            if (state.sgt.isGuardianUnlocked) VigilColors.Safe else VigilColors.Border,
                        ),
                    ) {
                        Text(
                            text = "${state.alerts.size} / $maxSlots SLOTS",
                            color = if (state.sgt.isGuardianUnlocked) VigilColors.Safe else VigilColors.TextPrimary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
                HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)
            }
        }

        // Bespoke Swiss Radar Sentinel Illustration cleanly embedded on Warm Bone
        item {
            Image(
                painter = painterResource(R.drawable.illus_sentinel_radar),
                contentDescription = "VIGIL Sentinel Radar",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
        }

        // Quick Add Guard Rule Plate
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, VigilColors.Border),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Arm New Guard Rule",
                        style = MaterialTheme.typography.titleLarge,
                        color = VigilColors.TextPrimary,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "TOKEN",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                                color = VigilColors.TextSecondary,
                            )
                            OutlinedTextField(
                                value = symbolInput,
                                onValueChange = { symbolInput = it.uppercase().take(12) },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VigilColors.TextPrimary,
                                ),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = VigilColors.TextPrimary,
                                    unfocusedBorderColor = VigilColors.Border,
                                    focusedContainerColor = VigilColors.Ground,
                                    unfocusedContainerColor = VigilColors.Ground,
                                    focusedTextColor = VigilColors.TextPrimary,
                                    unfocusedTextColor = VigilColors.TextPrimary,
                                    cursorColor = VigilColors.Accent,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = if (selectedCondition == GuardCondition.RISK_ABOVE) "RISK SCORE" else "USD PRICE",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                                color = VigilColors.TextSecondary,
                            )
                            OutlinedTextField(
                                value = thresholdInput,
                                onValueChange = { thresholdInput = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = VigilColors.TextPrimary,
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = VigilColors.TextPrimary,
                                    unfocusedBorderColor = VigilColors.Border,
                                    focusedContainerColor = VigilColors.Ground,
                                    unfocusedContainerColor = VigilColors.Ground,
                                    focusedTextColor = VigilColors.TextPrimary,
                                    unfocusedTextColor = VigilColors.TextPrimary,
                                    cursorColor = VigilColors.Accent,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                    .height(48.dp)
                                    .clickable { selectedCondition = cond },
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(38.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (selected) VigilColors.InkButton else VigilColors.Ground)
                                        .border(
                                            1.dp,
                                            if (selected) VigilColors.InkButton else VigilColors.Border,
                                            RoundedCornerShape(999.dp),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) VigilColors.Surface else VigilColors.TextPrimary,
                                    )
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.InkButton,
                                contentColor = VigilColors.Surface,
                            ),
                        ) {
                            Text("Arm Guard", fontFamily = VigilFonts.Display, fontWeight = FontWeight.SemiBold)
                        }
                        OutlinedButton(
                            onClick = onTestNotification,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            border = BorderStroke(1.dp, VigilColors.Accent),
                        ) {
                            Text(
                                text = "Test Alert & Haptic",
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = VigilColors.Accent,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Unified Active Guards Ledger
        if (state.alerts.isNotEmpty()) {
            item {
                Text(
                    text = "ACTIVE RULES (${state.alerts.size})",
                    fontFamily = VigilFonts.Mono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                    color = VigilColors.TextSecondary,
                )
            }
            item {
                Surface(
                    color = VigilColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilColors.Border),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        state.alerts.forEachIndexed { idx, alert ->
                            GuardLedgerRow(
                                alert = alert,
                                onToggle = { onToggleAlert(alert.id) },
                                onDelete = { onDeleteAlert(alert.id) },
                            )
                            if (idx < state.alerts.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = VigilColors.Divider,
                                    thickness = 1.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun GuardLedgerRow(
    alert: GuardAlert,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val conditionText = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Drops below ${Formatters.price(alert.threshold)}"
        GuardCondition.PRICE_ABOVE -> "Breaks above ${Formatters.price(alert.threshold)}"
        GuardCondition.RISK_ABOVE -> "Risk score >= ${alert.threshold.toInt()}/100"
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = VigilColors.TextPrimary,
                )
                if (alert.triggered) {
                    Text(
                        text = "TRIGGERED",
                        fontFamily = VigilFonts.Mono,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = VigilColors.Danger,
                    )
                }
            }
            Text(
                text = conditionText,
                fontFamily = VigilFonts.Mono,
                fontSize = 12.sp,
                color = VigilColors.TextSecondary,
            )
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clickable { onDelete() },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = "Remove",
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = VigilColors.TextMuted,
                )
            }
        }
        Switch(
            checked = alert.active,
            onCheckedChange = { onToggle() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = VigilColors.Surface,
                checkedTrackColor = VigilColors.Accent,
                uncheckedThumbColor = VigilColors.Surface,
                uncheckedTrackColor = VigilColors.Border,
            ),
        )
    }
}
