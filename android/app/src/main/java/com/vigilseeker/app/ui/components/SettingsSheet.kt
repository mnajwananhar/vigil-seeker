package com.vigilseeker.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing

/**
 * Clean Preferences modal behind the top-right gear icon.
 * Houses Solana cluster switch (Mainnet / Devnet), widget pinning, Devnet faucet,
 * proxy URL config, and isolated Disconnect Wallet action.
 */
@Composable
fun SettingsSheet(
    state: VigilUiState,
    onDismiss: () -> Unit,
    onSelectCluster: (String) -> Unit,
    onSaveProxyUrl: (String) -> Unit,
    onPinWidget: () -> Unit,
    onRequestDevnetAirdrop: () -> Unit,
    onDisconnectWallet: () -> Unit,
) {
    var proxyInput by remember(state.proxyUrl) { mutableStateOf(state.proxyUrl) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xB8000000))
            .clickable { onDismiss() },
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            color = VigilPalette.SurfaceLow,
            shape = RoundedCornerShape(topStart = VigilRadius.sheet, topEnd = VigilRadius.sheet),
            border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) { },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Preferences",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Surface(
                        color = VigilPalette.SurfaceHigh,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable { onDismiss() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Solana Network Selector (Mainnet for live Jupiter Swaps | Devnet for Fake Wallet testing)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Solana Network",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Use Mainnet for live Jupiter swaps on Seeker, or Devnet for Fake Wallet testing.",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VigilPalette.Canvas, RoundedCornerShape(VigilRadius.full))
                            .padding(4.dp),
                    ) {
                        listOf("devnet" to "Devnet", "mainnet" to "Mainnet").forEach { (id, label) ->
                            val selected = state.solanaCluster == id
                            Surface(
                                color = if (selected) VigilPalette.Volt else Color.Transparent,
                                shape = RoundedCornerShape(VigilRadius.full),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(VigilRadius.full))
                                    .clickable { onSelectCluster(id) },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = label,
                                        color = if (selected) VigilPalette.OnVolt else VigilPalette.InkSecondary,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                // Pin 4x2 Home Widget
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPinWidget() }
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Home Screen Radar Widget",
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Pin live SOL, SKR, and risk alerts to Android home",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = "Pin",
                        color = VigilPalette.Volt,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (state.walletAddress != null && state.solanaCluster == "devnet") {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isWalletBusy) { onRequestDevnetAirdrop() }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Devnet Test SOL",
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Request 1 SOL on Devnet for testing transactions",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            text = "Airdrop",
                            color = VigilPalette.Volt,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                // Server-side CoinGecko Proxy URL
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CoinGecko Proxy Endpoint",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Zero API keys ship in this APK. All CoinGecko Pro requests run server-side.",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = VigilPalette.Canvas,
                            shape = RoundedCornerShape(VigilRadius.sm),
                            border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.padding(horizontal = 12.dp),
                            ) {
                                BasicTextField(
                                    value = proxyInput,
                                    onValueChange = { proxyInput = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodySmall.copy(
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 12.sp,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        Surface(
                            color = VigilPalette.Volt,
                            shape = RoundedCornerShape(VigilRadius.sm),
                            modifier = Modifier
                                .height(44.dp)
                                .clip(RoundedCornerShape(VigilRadius.sm))
                                .clickable { onSaveProxyUrl(proxyInput) },
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            ) {
                                Text(
                                    text = "Save",
                                    color = VigilPalette.OnVolt,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }

                if (state.walletAddress != null) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDisconnectWallet() }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Disconnect Wallet",
                                color = VigilPalette.Danger,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "End connected Seeker Connect session on this device",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }
    }
}
