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
 * Clean Settings drawer behind the top-right gear icon.
 * Keeps proxy URL, SGT preview toggle, and widget pinning 100% off main consumer screens.
 */
@Composable
fun SettingsSheet(
    state: VigilUiState,
    onDismiss: () -> Unit,
    onToggleSeekerPreview: (Boolean) -> Unit,
    onSaveProxyUrl: (String) -> Unit,
    onPinWidget: () -> Unit,
    onRequestDevnetAirdrop: () -> Unit,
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
                verticalArrangement = Arrangement.spacedBy(18.dp),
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

                // Pin 4x2 Home Widget
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPinWidget() }
                        .padding(vertical = 4.dp),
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
                            text = "Pin live SOL, SKR, and risk posture to Android home",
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

                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                // Devnet Test Faucet (cleanly isolated inside Preferences — never clutters consumer Vault!)
                if (state.walletAddress != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !state.isWalletBusy) { onRequestDevnetAirdrop() }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Devnet Test SOL Faucet",
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Text(
                                text = "Request 1 SOL on Solana Devnet for transaction demos",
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

                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                }

                // Seeker Genesis Token Preview Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Seeker Pass Preview",
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Unlock 12 background alert slots on non-Seeker devices",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.sgt.previewModeEnabled,
                        onCheckedChange = onToggleSeekerPreview,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = VigilPalette.OnVolt,
                            checkedTrackColor = VigilPalette.Volt,
                            uncheckedThumbColor = VigilPalette.InkSecondary,
                            uncheckedTrackColor = VigilPalette.SurfaceHigh,
                        ),
                    )
                }

                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                // Backend Proxy Configuration (Zero API Keys in APK)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "CoinGecko Proxy Endpoint",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Zero API keys are stored in this APK. All Pro calls run through your server-side proxy.",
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
            }
        }
    }
}
