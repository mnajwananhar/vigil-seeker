package com.vigilseeker.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.SignedAttestation
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.SafetyBadge
import com.vigilseeker.app.ui.components.TokenLogo
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts

@Composable
fun PortfolioScreen(
    state: VigilUiState,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRefreshWallet: () -> Unit,
    onRequestAirdrop: () -> Unit,
    onSignPortfolioAttestation: () -> Unit,
    onStampOnChainMemo: () -> Unit,
    onXrayAddressChange: (String) -> Unit,
    onRunXray: (String) -> Unit,
    onInspectHoldingMint: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val solBalance = state.solBalanceDevnet ?: 0.0
    val devnetUsd = solBalance * state.market.solPriceUsd
    val xray = state.walletXray
    val connected = state.walletAddress != null
    val isViewingExternal = xray != null && xray.address != state.walletAddress

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
    ) {
        // 1. Clean Top Header + Connected Wallet Pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Wallet",
                    style = MaterialTheme.typography.headlineMedium,
                    color = VigilColors.TextPrimary,
                )

                if (connected) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VigilColors.SurfaceSubtle)
                                .clickable { onRefreshWallet() }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_wallet_connected),
                                contentDescription = "Connected",
                                tint = VigilColors.Safe,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = Formatters.shortAddress(state.walletAddress),
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VigilColors.TextPrimary,
                            )
                        }
                        Text(
                            text = "Disconnect",
                            fontFamily = VigilFonts.Sans,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = VigilColors.TextSecondary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { onDisconnect() }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        // 2. Clean Balance Hero + 4 Distinct Circular Actions (Zero Duplicate Actions!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (!connected && xray == null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Connect Solana Seeker",
                            fontFamily = VigilFonts.Display,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "Sign verifiable risk proofs with Seeker Connect or X-Ray any Mainnet wallet below.",
                            fontFamily = VigilFonts.Sans,
                            fontSize = 14.sp,
                            color = VigilColors.TextSecondary,
                            lineHeight = 20.sp,
                        )
                    }
                    SeekerConnectButton(
                        onClick = onConnect,
                        enabled = !state.isWalletBusy,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = if (isViewingExternal) {
                                    "Watch-only · ${Formatters.shortAddress(xray.address)}"
                                } else if (xray != null) {
                                    "Mainnet portfolio · ${Formatters.shortAddress(xray.address)}"
                                } else {
                                    "Devnet balance · ${"%.4f".format(solBalance)} SOL"
                                },
                                style = TextStyle(
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Medium,
                                    fontFeatureSettings = "tnum",
                                    color = VigilColors.TextSecondary,
                                ),
                            )
                        }
                        Text(
                            text = if (xray != null) Formatters.usdBalance(xray.totalValueUsd)
                            else Formatters.usdBalance(devnetUsd),
                            style = TextStyle(
                                fontFamily = VigilFonts.Display,
                                fontSize = 36.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-1.1).sp,
                                fontFeatureSettings = "tnum",
                                color = VigilColors.TextPrimary,
                            ),
                        )
                        if (xray != null) {
                            val healthColor = if (xray.highRiskCount > 0) VigilColors.Caution else VigilColors.Safe
                            val healthBg = if (xray.highRiskCount > 0) VigilColors.CautionContainer else VigilColors.SafeContainer
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(healthBg)
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text(
                                        text = "Safety ${xray.portfolioHealthScore}/100",
                                        style = TextStyle(
                                            fontFamily = VigilFonts.Sans,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            fontFeatureSettings = "tnum",
                                            color = healthColor,
                                        ),
                                    )
                                }
                                if (xray.highRiskCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(VigilColors.DangerContainer)
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Text(
                                            text = "${xray.highRiskCount} high-risk token",
                                            fontFamily = VigilFonts.Sans,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = VigilColors.Danger,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 4 Distinct Circular Native Action Buttons
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        CircularAction(
                            iconRes = R.drawable.ic_sign,
                            label = "Sign proof",
                            primary = true,
                            enabled = connected && !state.isWalletBusy,
                            onClick = onSignPortfolioAttestation,
                        )
                        CircularAction(
                            iconRes = R.drawable.ic_send,
                            label = "Memo tx",
                            primary = false,
                            enabled = connected && !state.isWalletBusy,
                            onClick = onStampOnChainMemo,
                        )
                        CircularAction(
                            iconRes = R.drawable.ic_faucet,
                            label = "Airdrop",
                            primary = false,
                            enabled = connected && !state.isWalletBusy,
                            onClick = onRequestAirdrop,
                        )
                        CircularAction(
                            iconRes = R.drawable.ic_refresh,
                            label = "Refresh",
                            primary = false,
                            enabled = !state.isWalletBusy,
                            onClick = onRefreshWallet,
                        )
                    }

                    if (!connected) {
                        SeekerConnectButton(
                            onClick = onConnect,
                            enabled = !state.isWalletBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                state.walletStatusMessage?.let { msg ->
                    Text(
                        text = msg,
                        fontFamily = VigilFonts.Sans,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = VigilColors.Safe,
                    )
                }
            }
        }

        item { HorizontalDivider(color = VigilColors.Divider, thickness = 0.75.dp) }

        // 3. Mainnet Portfolio X-Ray Input Bar (Single Try toly.sol + Clear × Button)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Mainnet X-Ray",
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Try toly.sol",
                        fontFamily = VigilFonts.Sans,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = VigilColors.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = !state.isScanningXray) {
                                onRunXray("86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY")
                            }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(VigilColors.SurfaceSubtle)
                        .padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (state.xrayInputAddress.isEmpty()) {
                            Text(
                                text = "Paste Solana wallet address",
                                fontFamily = VigilFonts.Sans,
                                fontSize = 13.sp,
                                color = VigilColors.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = state.xrayInputAddress,
                            onValueChange = onXrayAddressChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                                color = VigilColors.TextPrimary,
                            ),
                            cursorBrush = SolidColor(VigilColors.Accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.xrayInputAddress.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .clickable { onXrayAddressChange("") },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Clear address",
                                tint = VigilColors.TextSecondary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(VigilColors.InkButton)
                            .clickable(enabled = !state.isScanningXray) {
                                onRunXray(state.xrayInputAddress)
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.isScanningXray) "Scanning" else "X-Ray",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = Color.White,
                        )
                    }
                }

                if (state.isScanningXray) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(color = VigilColors.Accent, strokeWidth = 2.5.dp)
                    }
                }

                state.xrayError?.let { err ->
                    Text(text = err, color = VigilColors.Danger, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // 4. Full-Bleed Holdings List with Real Logos & Exact Comma-Formatted USD Values
        if (xray != null && xray.holdings.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Holdings",
                        fontFamily = VigilFonts.Display,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Tap any token to audit",
                        fontFamily = VigilFonts.Sans,
                        fontSize = 12.sp,
                        color = VigilColors.TextMuted,
                    )
                }
            }
            items(xray.holdings, key = { it.mint }) { holding ->
                HoldingRow(
                    holding = holding,
                    onTap = { if (!holding.isNativeSol) onInspectHoldingMint(holding.mint) },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(start = 72.dp, end = 20.dp),
                    color = VigilColors.Divider,
                    thickness = 0.75.dp,
                )
            }
        }

        // 5. Signed Risk Attestations Ledger
        if (state.attestations.isNotEmpty()) {
            item {
                Spacer(Modifier.height(16.dp))
                Text(
                    text = "Signed proofs (${state.attestations.size})",
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = VigilColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }
            items(state.attestations) { att ->
                AttestationRow(
                    att = att,
                    onOpenExplorer = { url ->
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    },
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    color = VigilColors.Divider,
                    thickness = 0.75.dp,
                )
            }
        }

        item { CoinGeckoAttributionFooter() }
    }
}

@Composable
private fun CircularAction(
    @DrawableRes iconRes: Int,
    label: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> VigilColors.SurfaceSubtle.copy(alpha = 0.55f)
        primary -> VigilColors.Accent
        else -> VigilColors.SurfaceSubtle
    }
    val tint = when {
        !enabled -> VigilColors.TextMuted
        primary -> Color.White
        else -> VigilColors.TextPrimary
    }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(21.dp),
            )
        }
        Text(
            text = label,
            fontFamily = VigilFonts.Sans,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (enabled) VigilColors.TextPrimary else VigilColors.TextMuted,
        )
    }
}

@Composable
private fun HoldingRow(holding: WalletHoldingXray, onTap: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !holding.isNativeSol) { onTap() }
            .padding(horizontal = 20.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TokenLogo(
                symbol = holding.symbol,
                imageUrl = holding.imageUrl,
                tokenAddress = holding.mint,
                size = 40.dp,
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = holding.symbol,
                        fontFamily = VigilFonts.Display,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = VigilColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SafetyBadge(level = holding.riskLevel, healthScore = holding.healthScore)
                }
                Text(
                    text = "${Formatters.compactToken(holding.balance)} ${holding.symbol}",
                    style = TextStyle(
                        fontFamily = VigilFonts.Sans,
                        fontSize = 12.sp,
                        fontFeatureSettings = "tnum",
                        color = VigilColors.TextSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = Formatters.usdBalance(holding.valueUsd),
                style = TextStyle(
                    fontFamily = VigilFonts.Display,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    color = VigilColors.TextPrimary,
                ),
            )
            Text(
                text = if (holding.isNativeSol) "Native" else "Audit ›",
                fontFamily = VigilFonts.Sans,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (holding.isNativeSol) VigilColors.TextMuted else VigilColors.Accent,
            )
        }
    }
}

@Composable
private fun AttestationRow(
    att: SignedAttestation,
    onOpenExplorer: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = att.summary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = VigilColors.TextPrimary,
            )
            Text(
                text = att.timestampLabel,
                style = TextStyle(
                    fontFamily = VigilFonts.Sans,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                    color = VigilColors.TextMuted,
                ),
            )
        }
        Text(
            text = "Sig: ${att.signatureBase58.take(32)}…",
            fontFamily = VigilFonts.Mono,
            fontSize = 11.sp,
            color = VigilColors.TextSecondary,
        )
        att.explorerUrl?.let { url ->
            Text(
                text = "View on Solana Explorer",
                fontFamily = VigilFonts.Sans,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = VigilColors.Accent,
                textDecoration = TextDecoration.Underline,
                modifier = Modifier.clickable { onOpenExplorer(url) },
            )
        }
    }
}
