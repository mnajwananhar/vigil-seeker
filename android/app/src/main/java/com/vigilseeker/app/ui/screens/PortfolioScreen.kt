package com.vigilseeker.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SignedAttestation
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.RiskBadge
import com.vigilseeker.app.ui.theme.VigilColors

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
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Column {
                Text(
                    text = "Wallet & X-Ray",
                    style = MaterialTheme.typography.headlineMedium,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = "Seeker Connect signing + Mainnet SPL Portfolio Risk X-Ray",
                    style = MaterialTheme.typography.bodySmall,
                    color = VigilColors.TextSecondary,
                )
            }
        }

        // 1. Seeker Connect (MWA 2.0) Card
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
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.walletAddress == null) {
                        Text(
                            text = "Connect Solana Mobile Wallet",
                            style = MaterialTheme.typography.titleMedium,
                            color = VigilColors.TextPrimary,
                        )
                        Text(
                            text = "Authorize via Seeker Connect (Seed Vault, Phantom, or Fake Wallet on emulator) to sign CoinGecko-bound risk attestations and Devnet SPL Memo records.",
                            style = MaterialTheme.typography.bodySmall,
                            color = VigilColors.TextSecondary,
                        )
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
                            Column {
                                Text(
                                    text = "CONNECTED WALLET (DEVNET)",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = VigilColors.Emerald,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = Formatters.shortAddress(state.walletAddress),
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                            OutlinedButton(
                                onClick = onDisconnect,
                                enabled = !state.isWalletBusy,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, VigilColors.Border),
                            ) {
                                Text("Disconnect", fontSize = 12.sp, color = VigilColors.TextSecondary)
                            }
                        }

                        Surface(
                            color = VigilColors.Ground,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, VigilColors.Border),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "Devnet SOL Balance",
                                        fontSize = 11.sp,
                                        color = VigilColors.TextMuted,
                                    )
                                    Text(
                                        text = "${"%.4f".format(solBalance)} SOL",
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = VigilColors.TextPrimary,
                                    )
                                    Text(
                                        text = "≈ ${Formatters.price(usdValue)} USD (CoinGecko live SOL)",
                                        fontSize = 12.sp,
                                        color = VigilColors.Emerald,
                                    )
                                }
                                OutlinedButton(
                                    onClick = onRefreshWallet,
                                    enabled = !state.isWalletBusy,
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, VigilColors.Border),
                                ) {
                                    Text("Sync", fontSize = 12.sp, color = VigilColors.TextPrimary)
                                }
                            }
                        }

                        Button(
                            onClick = onSignPortfolioAttestation,
                            enabled = !state.isWalletBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.Emerald,
                                contentColor = Color(0xFF061A12),
                            ),
                        ) {
                            Text(
                                text = "Sign Risk Attestation Message (MWA)",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = onStampOnChainMemo,
                                enabled = !state.isWalletBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(1.dp, VigilColors.Emerald.copy(alpha = 0.5f)),
                            ) {
                                Text(
                                    text = "Devnet Memo Tx",
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    color = VigilColors.Emerald,
                                )
                            }
                            OutlinedButton(
                                onClick = onRequestAirdrop,
                                enabled = !state.isWalletBusy,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp),
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp),
                                border = BorderStroke(1.dp, VigilColors.Border),
                            ) {
                                Text(
                                    text = "Airdrop 1 SOL",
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
                            style = MaterialTheme.typography.bodySmall,
                            color = VigilColors.Emerald,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }

        // 2. Mainnet Portfolio X-Ray Card (Live Solana RPC + CoinGecko Multi-Token Valuation & Risk)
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
                        text = "Mainnet Portfolio X-Ray",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Scan any Solana mainnet wallet to inspect real SPL token holdings, CoinGecko USD valuations, and hidden high-risk meme exposure.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                    OutlinedTextField(
                        value = state.xrayInputAddress,
                        onValueChange = onXrayAddressChange,
                        singleLine = true,
                        label = { Text("Solana Mainnet Address", fontSize = 11.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = VigilColors.Emerald,
                            unfocusedBorderColor = VigilColors.Border,
                            focusedTextColor = VigilColors.TextPrimary,
                            unfocusedTextColor = VigilColors.TextPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = { onRunXray(state.xrayInputAddress) },
                            enabled = !state.isScanningXray,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.Emerald,
                                contentColor = Color(0xFF061A12),
                            ),
                        ) {
                            Text(
                                text = if (state.isScanningXray) "Scanning..." else "X-Ray Wallet",
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                        OutlinedButton(
                            onClick = { onRunXray("86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY") },
                            enabled = !state.isScanningXray,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            border = BorderStroke(1.dp, VigilColors.Border),
                        ) {
                            Text(
                                text = "Demo: toly.sol",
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
                            CircularProgressIndicator(color = VigilColors.Emerald, strokeWidth = 2.dp)
                        }
                    }

                    state.xrayError?.let { err ->
                        Text(text = err, color = VigilColors.Crimson, style = MaterialTheme.typography.bodySmall)
                    }

                    state.walletXray?.let { xray ->
                        Surface(
                            color = VigilColors.Ground,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (xray.highRiskCount > 0) VigilColors.Amber.copy(alpha = 0.5f) else VigilColors.Emerald.copy(alpha = 0.4f),
                            ),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column {
                                        Text(
                                            text = "TOTAL VALUE (${Formatters.shortAddress(xray.address)})",
                                            fontSize = 10.sp,
                                            fontFamily = FontFamily.Monospace,
                                            color = VigilColors.TextMuted,
                                        )
                                        Text(
                                            text = Formatters.compactUsd(xray.totalValueUsd),
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace,
                                            color = VigilColors.TextPrimary,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "HEALTH ${xray.portfolioHealthScore}/100",
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            color = VigilColors.Emerald,
                                        )
                                        Text(
                                            text = if (xray.highRiskCount > 0) "${xray.highRiskCount} high-risk token(s)"
                                            else "${xray.tokenCount} verified assets",
                                            fontSize = 11.sp,
                                            color = if (xray.highRiskCount > 0) VigilColors.Crimson else VigilColors.TextSecondary,
                                        )
                                    }
                                }

                                xray.holdings.forEach { h ->
                                    HoldingRow(holding = h, onTap = {
                                        if (!h.isNativeSol) onInspectHoldingMint(h.mint)
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Attestations Ledger
        if (state.attestations.isNotEmpty()) {
            item {
                Text(
                    text = "Signed Risk Attestations (${state.attestations.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = VigilColors.TextPrimary,
                )
            }
            items(state.attestations) { att ->
                AttestationCard(att = att, onOpenExplorer = { url ->
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                })
            }
        }

        item {
            CoinGeckoAttributionFooter()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HoldingRow(holding: WalletHoldingXray, onTap: () -> Unit) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onTap() },
        color = VigilColors.Surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, VigilColors.Border),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${holding.symbol} · ${"%.2f".format(holding.balance)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = VigilColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${Formatters.price(holding.valueUsd)} USD · ${if (holding.isNativeSol) "Native" else "Tap to audit"}",
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = VigilColors.TextSecondary,
                )
            }
            RiskBadge(level = holding.riskLevel, riskScore = holding.riskScore)
        }
    }
}

@Composable
private fun AttestationCard(
    att: SignedAttestation,
    onOpenExplorer: (String) -> Unit,
) {
    Surface(
        color = VigilColors.Surface,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, VigilColors.Border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = att.summary,
                    style = MaterialTheme.typography.titleMedium,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = att.timestampLabel,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    color = VigilColors.TextMuted,
                )
            }
            Text(
                text = "Sig: ${att.signatureBase58.take(28)}...",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                color = VigilColors.TextSecondary,
            )
            att.explorerUrl?.let { url ->
                Text(
                    text = "View on Solana Explorer (Devnet)",
                    fontSize = 12.sp,
                    color = VigilColors.Emerald,
                    textDecoration = TextDecoration.Underline,
                    modifier = Modifier.clickable { onOpenExplorer(url) },
                )
            }
        }
    }
}
