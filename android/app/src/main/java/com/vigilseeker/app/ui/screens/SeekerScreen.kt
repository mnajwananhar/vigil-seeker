package com.vigilseeker.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import com.vigilseeker.app.ui.components.TokenLogo
import com.vigilseeker.app.ui.components.vigilGlass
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
    var devExpanded by remember { mutableStateOf(false) }
    val unlocked = state.sgt.isGuardianUnlocked
    val isPreviewOnly = state.sgt.previewModeEnabled && !state.sgt.hasOnChainSgt && !state.sgt.isSeekerHardware

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 12.dp, bottom = 116.dp),
    ) {
        // 1. Clean Header
        item {
            Text(
                text = "Seeker",
                style = MaterialTheme.typography.headlineMedium,
                color = VigilColors.TextPrimary,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        // 2. Physical Brushed Anodized Titanium Solana Seeker Hardware Pass Card
        item {
            val cardBorder = if (unlocked) VigilColors.HardwareGuardianBorder else VigilColors.HardwareBorder

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .border(1.dp, cardBorder, RoundedCornerShape(22.dp)),
            ) {
                Image(
                    painter = painterResource(R.drawable.card_seeker_pass_bg),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                if (unlocked) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0x6E064E3B),
                                        Color(0x88022C22),
                                    ),
                                ),
                            ),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_seeker),
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Solana Seeker Pass",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (unlocked) Color(0xFF00A854).copy(alpha = 0.22f)
                                else Color.White.copy(alpha = 0.12f),
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = when {
                                isPreviewOnly -> "Guardian · Preview"
                                unlocked -> "Guardian"
                                else -> "Standard"
                            },
                            fontFamily = VigilFonts.Sans,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (unlocked) Color(0xFF4ADE80) else Color.White.copy(alpha = 0.82f),
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (unlocked) "12 alert slots unlocked" else "4 standard alert slots",
                        fontFamily = VigilFonts.Display,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = if (unlocked) "Token-2022 SGT tier · Priority threat haptics"
                        else "Verify Seeker Genesis Token (SGT) or hardware for 12 slots",
                        fontFamily = VigilFonts.Sans,
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.65f),
                    )
                }

                // Live SKR Official Logo + Proportional tnum Price + Verify SGT Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TokenLogo(symbol = "SKR", imageUrl = state.market.skrImageUrl, size = 28.dp)
                        Column {
                            Text(
                                text = "SKR",
                                fontFamily = VigilFonts.Sans,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.60f),
                            )
                            Text(
                                text = state.market.skrPriceUsd?.let {
                                    "${Formatters.price(it)}  ${Formatters.pct(state.market.skrChange24h ?: 0.0)}"
                                } ?: "Loading…",
                                style = TextStyle(
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    fontFeatureSettings = "tnum",
                                    color = Color.White,
                                ),
                            )
                        }
                    }

                    if (state.walletAddress != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.14f))
                                .clickable { onRecheckSgt() }
                                .padding(horizontal = 13.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = if (state.isCheckingSgt) "Checking…" else "Verify SGT",
                                fontFamily = VigilFonts.Display,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White,
                            )
                        }
                    }
                }
                }
            }
        }

        // 3. Frosted Glass Pin Home Screen Widget Card
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .vigilGlass(shape = RoundedCornerShape(20.dp), elevation = 8.dp)
                    .clickable { onPinWidget() }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(VigilColors.AccentContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_action_widget),
                        contentDescription = null,
                        tint = VigilColors.Accent,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Pin home screen widget",
                        fontFamily = VigilFonts.Display,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Live 4×2 SOL, SKR & top alert widget",
                        fontFamily = VigilFonts.Sans,
                        fontSize = 12.sp,
                        color = VigilColors.TextSecondary,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = VigilColors.TextMuted,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // 4. Frosted Glass Token-2022 SGT Verification Summary
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .vigilGlass(shape = RoundedCornerShape(20.dp), elevation = 8.dp)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Genesis token verification",
                    fontFamily = VigilFonts.Display,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = VigilColors.TextPrimary,
                )
                DetailRow(
                    label = "On-chain SGT",
                    value = when {
                        state.walletAddress == null -> "Wallet not connected"
                        state.isCheckingSgt -> "Querying Token-2022…"
                        state.sgt.hasOnChainSgt -> "Verified (${Formatters.shortAddress(state.sgt.sgtMint.orEmpty())})"
                        else -> "Not held on mainnet"
                    },
                    monoValue = false,
                )
                DetailRow(
                    label = "SGT group",
                    value = Formatters.shortAddress(state.sgt.checkedGroupAddress),
                    monoValue = true,
                )
                DetailRow(
                    label = "API security",
                    value = "Server-side proxy · Zero keys in APK",
                    monoValue = false,
                    valueColor = VigilColors.Safe,
                )
            }
        }

        // 5. Frosted Glass Collapsible "Developer & proxy" Card
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
                    .vigilGlass(shape = RoundedCornerShape(20.dp), elevation = 8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { devExpanded = !devExpanded }
                        .padding(horizontal = 16.dp, vertical = 15.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Developer & proxy",
                            fontFamily = VigilFonts.Display,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "Emulator preview, device diagnostics & proxy endpoint",
                            fontFamily = VigilFonts.Sans,
                            fontSize = 12.sp,
                            color = VigilColors.TextSecondary,
                        )
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = if (devExpanded) "Collapse" else "Expand",
                        tint = VigilColors.TextMuted,
                        modifier = Modifier
                            .size(18.dp)
                            .rotate(if (devExpanded) 90f else 0f),
                    )
                }

                AnimatedVisibility(visible = devExpanded) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Preview Guardian mode",
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = VigilColors.TextPrimary,
                                )
                                Text(
                                    text = "Test unlocked 12-slot tier without Seeker hardware",
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 12.sp,
                                    color = VigilColors.TextSecondary,
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Switch(
                                checked = state.sgt.previewModeEnabled,
                                onCheckedChange = onToggleSeekerPreview,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = VigilColors.Accent,
                                    uncheckedThumbColor = Color.White,
                                    uncheckedTrackColor = VigilColors.SurfaceMuted,
                                    uncheckedBorderColor = Color.Transparent,
                                ),
                            )
                        }

                        DetailRow("Device", state.sgt.deviceLabel, monoValue = true)

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "CoinGecko proxy endpoint",
                                fontFamily = VigilFonts.Sans,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = VigilColors.TextSecondary,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(VigilColors.SurfaceSubtle)
                                    .padding(start = 14.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                BasicTextField(
                                    value = proxyField,
                                    onValueChange = { proxyField = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 12.sp,
                                        color = VigilColors.TextPrimary,
                                    ),
                                    cursorBrush = SolidColor(VigilColors.Accent),
                                    modifier = Modifier.weight(1f),
                                )
                                Box(
                                    modifier = Modifier
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(VigilColors.InkButton)
                                        .clickable { onSaveProxyUrl(proxyField) }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Apply",
                                        fontFamily = VigilFonts.Display,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { CoinGeckoAttributionFooter() }
    }
}

@Composable
private fun DetailRow(
    label: String,
    value: String,
    monoValue: Boolean = false,
    valueColor: Color = VigilColors.TextPrimary,
) {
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
            style = TextStyle(
                fontFamily = if (monoValue) VigilFonts.Mono else VigilFonts.Sans,
                fontSize = if (monoValue) 12.sp else 13.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                color = valueColor,
            ),
        )
    }
}
