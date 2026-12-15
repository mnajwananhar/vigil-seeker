package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.SafeHavenTarget
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilEditorialTabs
import com.vigilseeker.app.ui.components.VigilSectionOverline
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.vigilPressable
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.PriceFormatter

/**
 * Full-Screen 1-Tap Safe-Haven Multi-Token Sweep:
 * Evacuates 1..4 volatile SPL holdings simultaneously into USDC or native SOL
 * using a single Solana Mobile MWA multi-transaction batch approval.
 */
@Composable
fun SafeHavenSweepScreen(
    state: VigilUiState,
    candidates: List<WalletHoldingXray>,
    onBack: () -> Unit,
    onSelectTarget: (SafeHavenTarget) -> Unit,
    onToggleMint: (String) -> Unit,
    onConfirmSweep: () -> Unit,
) {
    val target = state.safeHavenTarget
    val actionableQuotes = remember(state.safeHavenSelectedMints, state.safeHavenQuotes) {
        state.safeHavenSelectedMints
            .mapNotNull { state.safeHavenQuotes[it] }
            .filter { it.quote != null && it.estimatedOutUi > 0.0 }
    }
    val totalEstimatedOut = remember(actionableQuotes) {
        actionableQuotes.sumOf { it.estimatedOutUi }
    }
    val targetPriceUsd = if (target == SafeHavenTarget.USDC) 1.0 else state.market.solPriceUsd
    val totalEstimatedUsd = totalEstimatedOut * targetPriceUsd

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                VigilSubScreenHeader(
                    title = "Batch Sell",
                    subtitle = "Sell multiple tokens to USDC or SOL in 1 wallet approval",
                    onBack = onBack,
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VigilEditorialTabs(
                    tabs = listOf("Sell to USDC", "Sell to SOL"),
                    selectedIndex = if (target == SafeHavenTarget.USDC) 0 else 1,
                    onSelect = { idx ->
                        onSelectTarget(if (idx == 0) SafeHavenTarget.USDC else SafeHavenTarget.SOL)
                    },
                    scrollable = false,
                )

                // Estimated Output Summary Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    border = BorderStroke(0.75.dp, VigilPalette.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VigilSectionOverline(text = "Estimated ${target.symbol} received")
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (state.isLoadingSafeHavenQuotes && actionableQuotes.isEmpty()) {
                                    "Quoting..."
                                } else {
                                    "~${PriceFormatter.formatTokenQty(totalEstimatedOut)} ${target.symbol}"
                                },
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 36.sp,
                                letterSpacing = (-1.1).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (totalEstimatedUsd >= 0.01) {
                                Text(
                                    text = "≈ ${PriceFormatter.formatDisplayPrice(totalEstimatedUsd, state.displayCurrency, state.usdToDisplayRate)}",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 13.sp,
                                    modifier = Modifier.padding(bottom = 5.dp),
                                )
                            }
                        }
                        Text(
                            text = "Select up to 4 holdings below. All swaps sign together in one wallet prompt.",
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                        )
                    }
                }
            }

            if (state.walletAddress == null) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    VexMascot(mood = VexMood.CALM, size = 84.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Connect your wallet first",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Connect a Solana wallet to load your holdings and batch sell into ${target.symbol}.",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (state.ownWalletXray == null && state.isScanningOwnWallet) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(30.dp),
                        color = VigilPalette.Volt,
                        strokeWidth = 2.5.dp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Loading your wallet tokens...",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Scanning SPL balances and live swap quotes.",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (candidates.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    VexMascot(mood = VexMood.SAFE, size = 84.dp)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "No tokens ready to batch sell",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Your wallet has no non-${target.symbol} SPL tokens worth over $0.20 right now.",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(candidates, key = { it.mint }) { holding ->
                        val isSelected = holding.mint in state.safeHavenSelectedMints
                        val quoteItem = state.safeHavenQuotes[holding.mint]
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) VigilPalette.VoltContainer.copy(alpha = 0.55f) else VigilPalette.SurfaceLow,
                            border = BorderStroke(
                                width = if (isSelected) 1.dp else 0.75.dp,
                                color = if (isSelected) VigilPalette.Volt.copy(alpha = 0.65f) else VigilPalette.Hairline,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .vigilPressable(scaleDown = 0.98f) { onToggleMint(holding.mint) },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                ) {
                                    VigilTokenAvatar(
                                        symbol = holding.symbol,
                                        imageUrl = holding.imageUrl,
                                        size = 40.dp,
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = holding.symbol.uppercase(),
                                            color = VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 16.sp,
                                            letterSpacing = (-0.2).sp,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = "${PriceFormatter.formatTokenQty(holding.balance)} (${
                                                PriceFormatter.formatDisplayPrice(
                                                    holding.valueUsd,
                                                    state.displayCurrency,
                                                    state.usdToDisplayRate,
                                                    masked = state.hideBalances,
                                                )
                                            })",
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Spacer(Modifier.width(10.dp))

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (isSelected) {
                                        Column(horizontalAlignment = Alignment.End) {
                                            when {
                                                state.isLoadingSafeHavenQuotes && quoteItem == null -> {
                                                    Text("Quoting...", color = VigilPalette.InkMuted, fontSize = 12.sp)
                                                }
                                                quoteItem?.error != null -> {
                                                    Text(quoteItem.error, color = VigilPalette.Danger, fontSize = 11.sp)
                                                }
                                                quoteItem != null && quoteItem.estimatedOutUi > 0.0 -> {
                                                    Text(
                                                        text = "+${PriceFormatter.formatTokenQty(quoteItem.estimatedOutUi)} ${target.symbol}",
                                                        color = VigilPalette.Safe,
                                                        fontWeight = FontWeight.SemiBold,
                                                        fontSize = 13.sp,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (isSelected) VigilPalette.Volt else VigilPalette.SurfaceHigh)
                                            .then(
                                                if (!isSelected) Modifier.border(1.dp, VigilPalette.BorderInteractive, CircleShape)
                                                else Modifier,
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (isSelected) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_v_check),
                                                contentDescription = "Selected",
                                                tint = VigilPalette.OnVolt,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sticky Execution CTA
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Button(
                    onClick = onConfirmSweep,
                    enabled = actionableQuotes.isNotEmpty() && !state.isLoadingSafeHavenQuotes && !state.txInFlight,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(VigilRadius.sm),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                        disabledContainerColor = VigilPalette.SurfaceHigh,
                        disabledContentColor = VigilPalette.InkMuted,
                    ),
                ) {
                    if (state.txInFlight) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = VigilPalette.OnVolt,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = state.safeHavenProgressLabel ?: "Signing batch...",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    } else {
                        Text(
                            text = if (actionableQuotes.isEmpty()) {
                                "Select tokens to sell"
                            } else {
                                "Sell ${actionableQuotes.size} ${if (actionableQuotes.size == 1) "token" else "tokens"} to ${target.symbol}"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                    }
                }
            }
        }
    }
}
