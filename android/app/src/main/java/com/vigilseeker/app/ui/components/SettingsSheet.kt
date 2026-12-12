package com.vigilseeker.app.ui.components

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine

/**
 * Clean Consumer Settings Sheet:
 * - Zero stock Icons.Rounded.*, zero 1dp cages, zero developer marketing prose.
 * - Grouped borderless tonal rows: Home screen widget, Floating quick check, Solana network,
 *   Devnet test SOL, collapsible Advanced (custom proxy URL), and crimson Disconnect wallet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    state: VigilUiState,
    onDismiss: () -> Unit,
    onOpenWidgetPreview: () -> Unit,
    onSelectCluster: (String) -> Unit,
    onRequestDevnetAirdrop: () -> Unit,
    onSaveProxyUrl: (String) -> Unit,
    onRequestDisconnectWallet: () -> Unit,
) {
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var proxyDraft by remember(state.proxyUrl) { mutableStateOf(state.proxyUrl) }
    var showAdvanced by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VigilPalette.Canvas,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(VigilPalette.BorderSubtle),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Settings",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                )
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Close",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Phone Shortcuts Group
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onOpenWidgetPreview()
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_nav_radar),
                                contentDescription = null,
                                tint = VigilPalette.Volt,
                                modifier = Modifier.size(19.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Home screen widget", color = VigilPalette.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("Live SOL, SKR, and alert status", color = VigilPalette.InkSecondary, fontSize = 12.sp)
                            }
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_chevron_right),
                            contentDescription = "Setup widget",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    HorizontalDivider(
                        color = VigilPalette.Hairline,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onDismiss()
                                val demoIntent = Intent(ctx, QuickAuditActivity::class.java).apply {
                                    putExtra(QuickAuditActivity.EXTRA_DEMO_TEXT, "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN")
                                }
                                runCatching { ctx.startActivity(demoIntent) }
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_overlay),
                                contentDescription = null,
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(19.dp),
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                Text("Floating overlay", color = VigilPalette.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                                Text("Highlight any CA in Chrome or Telegram", color = VigilPalette.InkSecondary, fontSize = 12.sp)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = VigilPalette.SurfaceMid,
                        ) {
                            Text(
                                text = "Preview",
                                color = VigilPalette.Volt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            // Solana Network Selector (borderless segmented control)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Solana network",
                        color = VigilPalette.InkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = VigilPalette.Canvas,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("mainnet" to "Mainnet", "devnet" to "Devnet").forEach { (id, label) ->
                                val selected = state.solanaCluster == id
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(9.dp))
                                        .background(if (selected) VigilPalette.Volt else VigilPalette.Canvas)
                                        .clickable {
                                            HapticEngine.pulseTick(ctx)
                                            onSelectCluster(id)
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        color = if (selected) VigilPalette.OnVolt else VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }

                    if (state.solanaCluster == "devnet") {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_faucet),
                                    contentDescription = null,
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column {
                                    Text("Devnet test SOL", color = VigilPalette.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                    Text("Request 1 SOL for testing", color = VigilPalette.InkSecondary, fontSize = 12.sp)
                                }
                            }
                            Surface(
                                onClick = {
                                    if (!state.isWalletBusy) {
                                        HapticEngine.pulseTick(ctx)
                                        onRequestDevnetAirdrop()
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = VigilPalette.Volt,
                            ) {
                                Text(
                                    text = "Get 1 SOL",
                                    color = VigilPalette.OnVolt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible Advanced Disclosure (Custom Proxy Endpoint tucked cleanly out of consumer clutter)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                showAdvanced = !showAdvanced
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_sliders),
                                contentDescription = null,
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text("Advanced", color = VigilPalette.InkPrimary, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_v_chevron_down),
                            contentDescription = "Toggle advanced settings",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(if (showAdvanced) 180f else 0f),
                        )
                    }
                    AnimatedVisibility(visible = showAdvanced) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                            Text("Market data proxy", color = VigilPalette.InkMuted, fontSize = 12.sp)
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                BasicTextField(
                                    value = proxyDraft,
                                    onValueChange = { proxyDraft = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontFamily = VigilFonts.Mono,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 12.dp),
                                )
                            }
                            if (proxyDraft.trim() != state.proxyUrl) {
                                Button(
                                    onClick = { onSaveProxyUrl(proxyDraft) },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    Text("Save endpoint", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }

            // Disconnect Wallet Row (Destructive Crimson surface behind AlertDialog confirmation)
            if (state.walletAddress != null) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onDismiss()
                        onRequestDisconnectWallet()
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.DangerSurface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_logout),
                            contentDescription = null,
                            tint = VigilPalette.Danger,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Disconnect wallet",
                            color = VigilPalette.Danger,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            CoinGeckoFooter()
        }
    }
}
