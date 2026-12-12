package com.vigilseeker.app.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing

/**
 * Consumer-grade Preferences sheet behind the top-right gear button.
 * Houses Solana cluster switch (Mainnet / Devnet), unmistakable tactile buttons for
 * Home Widget & Devnet test SOL, read-only data attribution, and isolated Disconnect Wallet button.
 */
@Composable
fun SettingsSheet(
    state: VigilUiState,
    onDismiss: () -> Unit,
    onSelectCluster: (String) -> Unit,
    onPinWidget: () -> Unit,
    onRequestDevnetAirdrop: () -> Unit,
    onDisconnectWallet: () -> Unit,
) {
    val context = LocalContext.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xC2000000))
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
                        shape = RoundedCornerShape(VigilRadius.xs),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(VigilRadius.xs))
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

                // Solana Network Selector
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Solana Network",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Mainnet runs live Jupiter swaps. Devnet works with Fake Wallet testing.",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VigilPalette.Canvas, RoundedCornerShape(VigilRadius.sm))
                            .padding(4.dp),
                    ) {
                        listOf("mainnet" to "Mainnet", "devnet" to "Devnet").forEach { (id, label) ->
                            val selected = state.solanaCluster == id
                            Surface(
                                color = if (selected) VigilPalette.Volt else Color.Transparent,
                                shape = RoundedCornerShape(VigilRadius.xs),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(VigilRadius.xs))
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

                // Home Screen Widget — unmistakable tactile button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp),
                    ) {
                        Text(
                            text = "Home Screen Widget",
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Live SOL, SKR, and market warnings on home screen",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    VigilTactileButton(
                        label = "Add Widget",
                        accent = true,
                        onClick = onPinWidget,
                    )
                }

                // Devnet Test SOL — only shown on Devnet with connected wallet, unmistakable button
                if (state.walletAddress != null && state.solanaCluster == "devnet") {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 12.dp),
                        ) {
                            Text(
                                text = "Devnet Test SOL",
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Request 1 free Devnet SOL for test transactions",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        VigilTactileButton(
                            label = if (state.isWalletBusy) "Sending..." else "Get 1 SOL",
                            enabled = !state.isWalletBusy,
                            onClick = onRequestDevnetAirdrop,
                        )
                    }
                }

                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                // Clean Consumer Market Data Attribution (links to CoinGecko per Attribution Guide)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            runCatching {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://www.coingecko.com?utm_source=vigil_seeker&utm_medium=referral"),
                                    ),
                                )
                            }
                        },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Market Data",
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Data by CoinGecko & GeckoTerminal",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(
                        text = "v1.0",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                // Isolated Full-Width Destructive Disconnect Button
                if (state.walletAddress != null) {
                    Surface(
                        color = VigilPalette.DangerSurface,
                        shape = RoundedCornerShape(VigilRadius.sm),
                        border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(VigilRadius.sm))
                            .clickable { onDisconnectWallet() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Disconnect Wallet",
                                color = VigilPalette.Danger,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }
    }
}
