package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.theme.VigilColors

@Composable
fun SeekerScreen(
    state: VigilUiState,
    onToggleSeekerPreview: (Boolean) -> Unit,
    onSaveProxyUrl: (String) -> Unit,
    onRecheckSgt: () -> Unit,
    onPinWidget: () -> Unit,
) {
    var proxyField by remember(state.proxyUrl) { mutableStateOf(state.proxyUrl) }
    val unlocked = state.sgt.isGuardianUnlocked

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Seeker & Proxy",
                    style = MaterialTheme.typography.headlineMedium,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = "Seeker Genesis Token (SGT) verification & key-free API architecture",
                    style = MaterialTheme.typography.bodySmall,
                    color = VigilColors.TextSecondary,
                )
            }
        }

        // Seeker Genesis Token & Hardware Verification Card
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                    1.dp,
                    if (unlocked) VigilColors.Emerald else VigilColors.Border,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (unlocked) "SEEKER GUARDIAN ACTIVE" else "STANDARD TIER",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (unlocked) VigilColors.Emerald else VigilColors.Amber,
                            )
                            Text(
                                text = if (unlocked) "12 Guard Sentinel slots & priority haptic alerts unlocked"
                                else "4 Guard slots active · Verify SGT or Seeker device for 12 slots",
                                style = MaterialTheme.typography.bodySmall,
                                color = VigilColors.TextSecondary,
                            )
                        }
                    }

                    StatusRow("Device Model", state.sgt.deviceLabel)
                    StatusRow("Seeker Hardware", if (state.sgt.isSeekerHardware) "Detected" else "Emulator / Standard Android")
                    StatusRow(
                        "On-Chain SGT",
                        when {
                            state.walletAddress == null -> "Connect wallet to verify"
                            state.isCheckingSgt -> "Querying Token-2022..."
                            state.sgt.hasOnChainSgt -> "Verified (${Formatters.shortAddress(state.sgt.sgtMint.orEmpty())})"
                            else -> "Not held on mainnet wallet"
                        },
                    )
                    StatusRow("SGT Group", Formatters.shortAddress(state.sgt.checkedGroupAddress))
                    StatusRow(
                        "Live SKR Price",
                        state.market.skrPriceUsd?.let {
                            "${Formatters.price(it)} (${Formatters.pct(state.market.skrChange24h ?: 0.0)})"
                        } ?: "Loading from CoinGecko...",
                    )

                    // Transparent Emulator Preview Toggle for Reviewers
                    Surface(
                        color = VigilColors.Ground,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, VigilColors.Border),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Preview Seeker Guardian (Emulator)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = VigilColors.TextPrimary,
                                )
                                Text(
                                    text = "Simulates verified SGT status when testing on an emulator.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VigilColors.TextMuted,
                                )
                            }
                            Switch(
                                checked = state.sgt.previewModeEnabled,
                                onCheckedChange = onToggleSeekerPreview,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color(0xFF061A12),
                                    checkedTrackColor = VigilColors.Emerald,
                                ),
                            )
                        }
                    }

                    if (state.walletAddress != null) {
                        OutlinedButton(
                            onClick = onRecheckSgt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VigilColors.Border),
                        ) {
                            Text("Re-Verify On-Chain SGT", color = VigilColors.TextPrimary, fontSize = 13.sp)
                        }
                    }

                    Button(
                        onClick = onPinWidget,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilColors.Emerald,
                            contentColor = Color(0xFF061A12),
                        ),
                    ) {
                        Text("Pin Live Radar Widget to Home Screen", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        // CoinGecko Proxy Architecture Settings
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VigilColors.Border),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "CoinGecko Proxy Endpoint",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Zero CoinGecko API keys are bundled in this APK. Point to your local/deployed VIGIL proxy server holding COINGECKO_API_KEY, or leave default to auto-fallback to keyless public feeds.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                    OutlinedTextField(
                        value = proxyField,
                        onValueChange = { proxyField = it },
                        singleLine = true,
                        label = { Text("Proxy Base URL", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VigilColors.Emerald,
                            unfocusedBorderColor = VigilColors.Border,
                            focusedTextColor = VigilColors.TextPrimary,
                            unfocusedTextColor = VigilColors.TextPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onSaveProxyUrl(proxyField) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilColors.Emerald,
                            contentColor = Color(0xFF061A12),
                        ),
                    ) {
                        Text("Apply & Sync Proxy", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            CoinGeckoAttributionFooter()
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = VigilColors.TextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            color = VigilColors.TextPrimary,
            fontFamily = FontFamily.Monospace,
        )
    }
}
