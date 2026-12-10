package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts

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
        // 1. Editorial Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Seeker & Proxy",
                            style = MaterialTheme.typography.headlineMedium,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "Token-2022 SGT tier & key-free API",
                            style = MaterialTheme.typography.bodySmall,
                            color = VigilColors.TextSecondary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (unlocked) VigilColors.SafeContainer else VigilColors.CautionContainer)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            text = if (unlocked) "GUARDIAN" else "STANDARD",
                            fontFamily = VigilFonts.Mono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (unlocked) VigilColors.Safe else VigilColors.Caution,
                        )
                    }
                }
                HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)
            }
        }

        // 2. Bespoke Swiss Industrial Solana Seeker Hardware Illustration (blends seamlessly on #F4F0E6!)
        item {
            Image(
                painter = painterResource(R.drawable.hero_seeker_device),
                contentDescription = "Solana Seeker Hardware",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .clip(RoundedCornerShape(14.dp)),
            )
        }

        // 3. Seeker Genesis Token Ledger Plate (flat, ZERO nested cards!)
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(
                    1.dp,
                    if (unlocked) VigilColors.Safe else VigilColors.Border,
                ),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (unlocked) "SEEKER GUARDIAN ACTIVE" else "STANDARD TIER",
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.6.sp,
                            color = if (unlocked) VigilColors.Safe else VigilColors.Caution,
                        )
                        Text(
                            text = if (unlocked) "12 Guard Sentinel slots & priority haptics unlocked"
                            else "4 Guard slots · Verify SGT or Seeker hardware for 12 slots",
                            style = MaterialTheme.typography.bodySmall,
                            color = VigilColors.TextSecondary,
                        )
                    }

                    HorizontalDivider(color = VigilColors.Divider, thickness = 1.dp)

                    StatusRow("Device Model", state.sgt.deviceLabel)
                    StatusRow("Hardware", if (state.sgt.isSeekerHardware) "Solana Seeker" else "Emulator / Android")
                    StatusRow(
                        "On-Chain SGT",
                        when {
                            state.walletAddress == null -> "Connect wallet"
                            state.isCheckingSgt -> "Querying Token-2022..."
                            state.sgt.hasOnChainSgt -> "Verified (${Formatters.shortAddress(state.sgt.sgtMint.orEmpty())})"
                            else -> "Not held on mainnet"
                        },
                    )
                    StatusRow("SGT Group", Formatters.shortAddress(state.sgt.checkedGroupAddress))
                    StatusRow(
                        "Live SKR",
                        state.market.skrPriceUsd?.let {
                            "${Formatters.price(it)} (${Formatters.pct(state.market.skrChange24h ?: 0.0)})"
                        } ?: "Syncing...",
                    )

                    HorizontalDivider(color = VigilColors.Divider, thickness = 1.dp)

                    // Inline Emulator Preview Switch (ZERO nested box!)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Preview Seeker Guardian (Emulator)",
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = VigilColors.TextPrimary,
                            )
                            Text(
                                text = "Test verified SGT tier on emulator",
                                style = MaterialTheme.typography.bodySmall,
                                color = VigilColors.TextSecondary,
                            )
                        }
                        Switch(
                            checked = state.sgt.previewModeEnabled,
                            onCheckedChange = onToggleSeekerPreview,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = VigilColors.Surface,
                                checkedTrackColor = VigilColors.Safe,
                                uncheckedThumbColor = VigilColors.Surface,
                                uncheckedTrackColor = VigilColors.Border,
                            ),
                        )
                    }

                    if (state.walletAddress != null) {
                        OutlinedButton(
                            onClick = onRecheckSgt,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, VigilColors.Border),
                        ) {
                            Text(
                                text = "Re-Verify On-Chain SGT",
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.SemiBold,
                                color = VigilColors.TextPrimary,
                                fontSize = 13.sp,
                            )
                        }
                    }

                    Button(
                        onClick = onPinWidget,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilColors.Accent,
                            contentColor = VigilColors.Surface,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_widget),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Pin Live Radar Widget to Home Screen",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }
            }
        }

        // 4. Compact Key-Free Proxy Settings Plate (terse copy — zero README paragraphs!)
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "CoinGecko Proxy",
                            style = MaterialTheme.typography.titleLarge,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "ZERO KEYS IN APK",
                            fontFamily = VigilFonts.Mono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VigilColors.Safe,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "PROXY BASE URL",
                            fontFamily = VigilFonts.Mono,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.7.sp,
                            color = VigilColors.TextSecondary,
                        )
                        OutlinedTextField(
                            value = proxyField,
                            onValueChange = { proxyField = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = VigilFonts.Mono,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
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
                    Button(
                        onClick = { onSaveProxyUrl(proxyField) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilColors.InkButton,
                            contentColor = VigilColors.Surface,
                        ),
                    ) {
                        Text(
                            text = "Apply & Sync Proxy",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        item {
            CoinGeckoAttributionFooter()
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = VigilFonts.Sans,
            fontSize = 13.sp,
            color = VigilColors.TextSecondary,
        )
        Text(
            text = value,
            fontFamily = VigilFonts.Mono,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = VigilColors.TextPrimary,
        )
    }
}
