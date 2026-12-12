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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SignedAttestation
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilTactileButton
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.formatCompactUsd
import com.vigilseeker.app.ui.components.formatPriceUsd
import com.vigilseeker.app.ui.components.formatTokenQuantity
import com.vigilseeker.app.ui.components.riskShortWord
import com.vigilseeker.app.ui.components.riskToneColor
import com.vigilseeker.app.ui.components.shortAddress
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import java.util.Locale

@Composable
fun VaultScreen(
    state: VigilUiState,
    onOpenSettings: () -> Unit,
    onOpenScanPay: () -> Unit,
    onConnect: () -> Unit,
    onRefreshWallet: () -> Unit,
    onSignPortfolioAttestation: () -> Unit,
    onPinWidget: () -> Unit,
    onXrayAddressChange: (String) -> Unit,
    onRunXray: () -> Unit,
    onInspectHoldingMint: (String) -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = VigilSpacing.bottomDockClearance),
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "Wallet",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.headlineLarge,
                    )
                    Text(
                        text = "Seeker Pass and wallet safety check",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Surface(
                    color = VigilPalette.SurfaceMid,
                    shape = RoundedCornerShape(VigilRadius.sm),
                    border = BorderStroke(1.dp, VigilPalette.Hairline),
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(VigilRadius.sm))
                        .clickable { onOpenSettings() },
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_settings),
                            contentDescription = "Settings",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Bespoke CNC Titanium Seeker Pass Hero Card
        item {
            SeekerPassHeroCard(
                state = state,
                onConnect = onConnect,
                onRefreshWallet = onRefreshWallet,
            )
        }

        // Clean Consumer Actions (Zero hackathon demo clutter!)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VaultActionTile(
                    label = "Scan & Pay",
                    iconRes = R.drawable.ic_action_scan,
                    accent = true,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenScanPay,
                )
                VaultActionTile(
                    label = "Widget",
                    iconRes = R.drawable.ic_action_widget,
                    accent = false,
                    modifier = Modifier.weight(1f),
                    onClick = onPinWidget,
                )
                if (state.walletAddress != null) {
                    VaultActionTile(
                        label = "Sign Check",
                        iconRes = R.drawable.ic_check_circle,
                        accent = false,
                        modifier = Modifier.weight(1f),
                        onClick = onSignPortfolioAttestation,
                    )
                }
            }
        }

        // Plain-English Wallet Checker (Replaces "Portfolio X-Ray" / "Health Score 86"!)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Check Any Wallet",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = "Live Solana holdings",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Surface(
                    color = VigilPalette.SurfaceLow,
                    shape = RoundedCornerShape(VigilRadius.sm),
                    border = BorderStroke(1.dp, VigilPalette.Hairline),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = 6.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (state.xrayInputAddress.isEmpty()) {
                                Text(
                                    text = "Paste Solana address or .skr name",
                                    color = VigilPalette.InkMuted,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            BasicTextField(
                                value = state.xrayInputAddress,
                                onValueChange = onXrayAddressChange,
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Mono,
                                ),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    onRunXray()
                                }),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 18.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(28.dp)
                                    .fillMaxHeight()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(Color.Transparent, VigilPalette.SurfaceLow),
                                        ),
                                    ),
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        if (state.isScanningXray) {
                            CircularProgressIndicator(
                                color = VigilPalette.Volt,
                                strokeWidth = 2.dp,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(18.dp),
                            )
                        } else {
                            Surface(
                                color = VigilPalette.Volt,
                                shape = RoundedCornerShape(VigilRadius.xs),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .clickable {
                                        focusManager.clearFocus(force = true)
                                        keyboard?.hide()
                                        onRunXray()
                                    },
                            ) {
                                Text(
                                    text = "Check",
                                    color = VigilPalette.OnVolt,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                )
                            }
                        }
                    }
                }

                state.xrayError?.let { err ->
                    Text(
                        text = err,
                        color = VigilPalette.Danger,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                // Plain-English Wallet Summary (ZERO cryptic "Health Score 86"!)
                state.walletXray?.let { xray ->
                    val hasRisky = xray.highRiskCount > 0
                    val statusTone = if (hasRisky) VigilPalette.Caution else VigilPalette.Safe
                    val statusHeadline = when {
                        xray.highRiskCount == 1 -> "1 Risky Coin"
                        xray.highRiskCount > 1 -> "${xray.highRiskCount} Risky Coins"
                        else -> "No Red Flags"
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.md))
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column {
                            Text(
                                text = "Total Balance",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = formatCompactUsd(xray.totalValueUsd),
                                color = VigilPalette.InkPrimary,
                                style = MaterialTheme.typography.displayMedium,
                            )
                            Text(
                                text = "${xray.tokenCount} coins found",
                                color = VigilPalette.InkSecondary,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Safety Check",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = statusHeadline,
                                color = statusTone,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                            )
                            Text(
                                text = "Tap a coin to inspect",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        }

        val holdings = state.walletXray?.holdings.orEmpty()
        if (holdings.isNotEmpty()) {
            items(holdings, key = { "hold_${it.mint}" }) { holding ->
                HoldingRow(
                    holding = holding,
                    onClick = { onInspectHoldingMint(holding.mint) },
                )
            }
        }

        if (state.attestations.isNotEmpty()) {
            item {
                Text(
                    text = "Recent Receipts",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(
                        start = VigilSpacing.lg,
                        end = VigilSpacing.lg,
                        top = VigilSpacing.lg,
                        bottom = 6.dp,
                    ),
                )
            }
            items(state.attestations, key = { it.signatureBase58 }) { rec ->
                AttestationRow(
                    record = rec,
                    onOpenExplorer = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                )
            }
        }

        item {
            CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
        }
    }
}

@Composable
private fun SeekerPassHeroCard(
    state: VigilUiState,
    onConnect: () -> Unit,
    onRefreshWallet: () -> Unit,
) {
    val solBalance = state.solBalanceCluster ?: 0.0
    val usdEst = solBalance * state.market.solPriceUsd
    val sgtStatus = when {
        state.sgt.hasOnChainSgt -> "SGT Verified"
        state.sgt.isSeekerHardware -> "Seeker Device"
        state.walletAddress != null -> "No SGT Found"
        else -> "Not Connected"
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.xs)
            .height(206.dp)
            .clip(RoundedCornerShape(VigilRadius.lg)),
    ) {
        Image(
            painter = painterResource(R.drawable.card_seeker_pass_bg),
            contentDescription = "Seeker Pass",
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            Color(0xCC07080A),
                            Color(0x6607080A),
                            Color(0x3307080A),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            verticalArrangement = Arrangement.SpaceBetween,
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
                    Image(
                        painter = painterResource(R.drawable.vigil_emblem_mark),
                        contentDescription = null,
                        modifier = Modifier
                            .size(22.dp)
                            .clip(RoundedCornerShape(5.dp)),
                    )
                    Text(
                        text = "SEEKER PASS",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 1.6.sp,
                    )
                }

                Text(
                    text = sgtStatus,
                    color = if (state.sgt.isGuardianUnlocked) VigilPalette.Volt else VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            val addr = state.walletAddress
            if (addr != null) {
                Column {
                    Text(
                        text = "${String.format(Locale.US, "%.4f", solBalance)} SOL",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.displayMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = state.walletSkrDomain ?: shortAddress(addr),
                        color = VigilPalette.Volt,
                        fontFamily = if (state.walletSkrDomain != null) VigilFonts.Display else VigilFonts.Mono,
                        fontSize = 13.sp,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            state.sgt.hasOnChainSgt -> "On-chain Token-2022 SGT verified"
                            solBalance > 0.0 -> "Value ${formatPriceUsd(usdEst)}"
                            state.solanaCluster == "devnet" -> "Devnet wallet ready"
                            else -> "Mainnet wallet ready"
                        },
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                    VigilTactileButton(
                        label = "Refresh",
                        onClick = onRefreshWallet,
                    )
                }
            } else {
                Column {
                    Text(
                        text = "Connect Solana Wallet",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Use your Seeker wallet to send SOL, verify safety checks, and link .skr names",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Surface(
                    color = VigilPalette.Volt,
                    shape = RoundedCornerShape(VigilRadius.sm),
                    modifier = Modifier
                        .height(42.dp)
                        .clip(RoundedCornerShape(VigilRadius.sm))
                        .clickable(enabled = !state.isWalletBusy) { onConnect() },
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 22.dp),
                    ) {
                        Text(
                            text = if (state.isWalletBusy) "Connecting..." else "Connect Wallet",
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

@Composable
private fun VaultActionTile(
    label: String,
    iconRes: Int,
    accent: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = if (accent) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
        shape = RoundedCornerShape(VigilRadius.sm),
        border = BorderStroke(
            1.dp,
            if (accent) VigilPalette.Volt.copy(alpha = 0.5f) else VigilPalette.Hairline,
        ),
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(VigilRadius.sm))
            .clickable { onClick() },
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = if (accent) VigilPalette.Volt else VigilPalette.InkPrimary,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (accent) VigilPalette.Volt else VigilPalette.InkPrimary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HoldingRow(
    holding: WalletHoldingXray,
    onClick: () -> Unit,
) {
    val safeTone = riskToneColor(holding.riskLevel)
    val labelWord = riskShortWord(holding.riskLevel)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VigilSpacing.lg, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(holding.symbol, holding.imageUrl, size = 38.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = holding.symbol,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
                Text(
                    text = formatTokenQuantity(holding.balance, holding.symbol),
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatCompactUsd(holding.valueUsd),
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = labelWord,
                    color = safeTone,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        HorizontalDivider(
            color = VigilPalette.Hairline.copy(alpha = 0.65f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = VigilSpacing.lg),
        )
    }
}

@Composable
private fun AttestationRow(
    record: SignedAttestation,
    onOpenExplorer: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = record.explorerUrl != null) {
                record.explorerUrl?.let(onOpenExplorer)
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VigilSpacing.lg, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record.summary,
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = shortAddress(record.signatureBase58),
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Mono,
                    fontSize = 11.sp,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = record.timestampLabel,
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                )
                if (record.explorerUrl != null) {
                    Spacer(Modifier.height(4.dp))
                    VigilTactileButton(
                        label = "Explorer",
                        accent = true,
                        onClick = { onOpenExplorer(record.explorerUrl) },
                    )
                }
            }
        }
        HorizontalDivider(
            color = VigilPalette.Hairline.copy(alpha = 0.6f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = VigilSpacing.lg),
        )
    }
}
