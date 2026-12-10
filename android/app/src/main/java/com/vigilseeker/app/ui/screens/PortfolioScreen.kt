package com.vigilseeker.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SignedAttestation
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.RiskBadge
import com.vigilseeker.app.ui.components.TokenMedallion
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
    val usdValue = solBalance * state.market.solPriceUsd

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Editorial Top Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Wallet & X-Ray",
                            style = MaterialTheme.typography.headlineMedium,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "Seeker Connect signing & Mainnet SPL audit",
                            style = MaterialTheme.typography.bodySmall,
                            color = VigilColors.TextSecondary,
                        )
                    }
                    if (state.walletAddress != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(VigilColors.SafeContainer)
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(
                                text = "DEVNET",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VigilColors.Safe,
                            )
                        }
                    }
                }
                HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)
            }
        }

        // 1. Seeker Connect (MWA 2.0) Plate — flat, zero nested boxes, terse copy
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
                    if (state.walletAddress == null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Seeker Wallet",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = VigilColors.TextPrimary,
                                )
                                Text(
                                    text = "Sign risk proofs & Devnet memos",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = VigilColors.TextSecondary,
                                )
                            }
                            Image(
                                painter = painterResource(R.drawable.ic_vigil_logo),
                                contentDescription = "Seeker Connect",
                                modifier = Modifier.size(30.dp),
                            )
                        }
                        SeekerConnectButton(
                            onClick = onConnect,
                            enabled = !state.isWalletBusy,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(VigilColors.Safe),
                                )
                                Text(
                                    text = Formatters.shortAddress(state.walletAddress),
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onRefreshWallet,
                                    enabled = !state.isWalletBusy,
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    border = BorderStroke(1.dp, VigilColors.Border),
                                ) {
                                    Text("Sync", fontFamily = VigilFonts.Mono, fontSize = 11.sp, color = VigilColors.TextPrimary)
                                }
                                OutlinedButton(
                                    onClick = onDisconnect,
                                    enabled = !state.isWalletBusy,
                                    shape = RoundedCornerShape(999.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    border = BorderStroke(1.dp, VigilColors.Border),
                                ) {
                                    Text("Disconnect", fontFamily = VigilFonts.Sans, fontSize = 11.sp, color = VigilColors.TextSecondary)
                                }
                            }
                        }

                        HorizontalDivider(color = VigilColors.Divider, thickness = 1.dp)

                        // Clean inline balance row (ZERO nested dark sub-box!)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom,
                        ) {
                            Column {
                                Text(
                                    text = "DEVNET BALANCE",
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.7.sp,
                                    color = VigilColors.TextMuted,
                                )
                                Text(
                                    text = "${"%.4f".format(solBalance)} SOL",
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                            Text(
                                text = "≈ ${Formatters.price(usdValue)} USD",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = VigilColors.Safe,
                            )
                        }

                        Button(
                            onClick = onSignPortfolioAttestation,
                            enabled = !state.isWalletBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.Accent,
                                contentColor = VigilColors.Surface,
                            ),
                        ) {
                            Text(
                                text = "Sign Risk Attestation Message (MWA)",
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = onStampOnChainMemo,
                                enabled = !state.isWalletBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(1.dp, VigilColors.TextPrimary),
                            ) {
                                Text(
                                    text = "Devnet Memo Tx",
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                            OutlinedButton(
                                onClick = onRequestAirdrop,
                                enabled = !state.isWalletBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(1.dp, VigilColors.Border),
                            ) {
                                Text(
                                    text = "Airdrop 1 SOL",
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                        }
                    }

                    state.walletStatusMessage?.let { msg ->
                        Text(
                            text = msg,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.sp,
                            color = VigilColors.Safe,
                        )
                    }
                }
            }
        }

        // 2. Mainnet Portfolio X-Ray — SINGLE flat Chalk plate with hairline rows (ZERO nested boxes!)
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, VigilColors.Border),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Mainnet Portfolio X-Ray",
                            style = MaterialTheme.typography.titleLarge,
                            color = VigilColors.TextPrimary,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "SOLANA MAINNET ADDRESS",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.7.sp,
                                color = VigilColors.TextSecondary,
                            )
                            OutlinedTextField(
                                value = state.xrayInputAddress,
                                onValueChange = onXrayAddressChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = VigilColors.TextPrimary,
                                ),
                                placeholder = {
                                    Text(
                                        "Paste Solana wallet address",
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 12.sp,
                                        color = VigilColors.TextMuted,
                                    )
                                },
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = { onRunXray(state.xrayInputAddress) },
                                enabled = !state.isScanningXray,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilColors.InkButton,
                                    contentColor = VigilColors.Surface,
                                ),
                            ) {
                                Text(
                                    text = if (state.isScanningXray) "Scanning..." else "X-Ray Wallet",
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                            }
                            OutlinedButton(
                                onClick = { onRunXray("86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY") },
                                enabled = !state.isScanningXray,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(1.dp, VigilColors.Border),
                            ) {
                                Text(
                                    text = "Demo: toly.sol",
                                    fontFamily = VigilFonts.Mono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                        }

                        if (state.isScanningXray) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(color = VigilColors.Accent, strokeWidth = 2.5.dp)
                            }
                        }

                        state.xrayError?.let { err ->
                            Text(text = err, color = VigilColors.Danger, style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    state.walletXray?.let { xray ->
                        HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)

                        // Summary Header inside same ledger plate (ZERO nested surface!)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(VigilColors.SurfaceSubtle.copy(alpha = 0.45f))
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = "TOTAL VALUE · ${Formatters.shortAddress(xray.address)}",
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 10.sp,
                                    letterSpacing = 0.6.sp,
                                    color = VigilColors.TextSecondary,
                                )
                                Text(
                                    text = Formatters.compactUsd(xray.totalValueUsd),
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "HEALTH ${xray.portfolioHealthScore}/100",
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = VigilColors.Safe,
                                )
                                Text(
                                    text = if (xray.highRiskCount > 0) "${xray.highRiskCount} high-risk token"
                                    else "${xray.tokenCount} verified assets",
                                    fontFamily = VigilFonts.Sans,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (xray.highRiskCount > 0) VigilColors.Danger else VigilColors.TextSecondary,
                                )
                            }
                        }

                        HorizontalDivider(color = VigilColors.Divider, thickness = 1.dp)

                        // Flat hairline-divided holdings list with custom TokenMedallions
                        xray.holdings.forEachIndexed { idx, h ->
                            HoldingLedgerRow(holding = h, onTap = {
                                if (!h.isNativeSol) onInspectHoldingMint(h.mint)
                            })
                            if (idx < xray.holdings.lastIndex) {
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

        // 3. Signed Risk Attestations Ledger
        if (state.attestations.isNotEmpty()) {
            item {
                Text(
                    text = "SIGNED RISK ATTESTATIONS (${state.attestations.size})",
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
                        state.attestations.forEachIndexed { idx, att ->
                            AttestationRow(att = att, onOpenExplorer = { url ->
                                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                            })
                            if (idx < state.attestations.lastIndex) {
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

        item {
            CoinGeckoAttributionFooter()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HoldingLedgerRow(holding: WalletHoldingXray, onTap: () -> Unit) {
    val isHighRisk = holding.riskLevel == RiskLevel.HIGH || holding.riskLevel == RiskLevel.CRITICAL
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onTap() }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TokenMedallion(symbol = holding.symbol, size = 38.dp, isHighRisk = isHighRisk)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${holding.symbol} · ${"%.2f".format(holding.balance)}",
                    fontFamily = VigilFonts.Display,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = VigilColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${Formatters.price(holding.valueUsd)} · ${if (holding.isNativeSol) "Native" else "Tap to audit"}",
                    fontFamily = VigilFonts.Mono,
                    fontSize = 11.sp,
                    color = VigilColors.TextSecondary,
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        RiskBadge(level = holding.riskLevel, riskScore = holding.riskScore)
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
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
                fontFamily = VigilFonts.Mono,
                fontSize = 11.sp,
                color = VigilColors.TextMuted,
            )
        }
        Text(
            text = "Sig: ${att.signatureBase58.take(30)}...",
            fontFamily = VigilFonts.Mono,
            fontSize = 11.sp,
            color = VigilColors.TextSecondary,
        )
        att.explorerUrl?.let { url ->
            Text(
                text = "View on Solana Explorer (Devnet)",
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
