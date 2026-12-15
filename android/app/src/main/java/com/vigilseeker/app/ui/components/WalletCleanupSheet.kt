package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.DustTokenAccountItem
import com.vigilseeker.app.data.EmptyTokenAccountItem
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.TokenDelegateApprovalItem
import com.vigilseeker.app.data.WalletCleanupReport
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

/**
 * Full-screen in-window overlay for managing Solana SPL/Token-2022 token accounts:
 *   Tab 0: Empty (100% lossless zero-balance account closure to recover locked rent deposit)
 *   Tab 1: Burn dust (explicit opt-in destructive burn & close for leftover balances under $1)
 *   Tab 2: Approvals (third-party SPL delegate revocation)
 *
 * Rendered directly inside MainActivity's Compose window so MWA LocalAssociationScenario never
 * loses window focus when Phantom, Solflare, or Seed Vault launches.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletCleanupSheet(
    state: VigilUiState,
    solPriceUsd: Double,
    onSelectSection: (Int) -> Unit,
    onRescan: () -> Unit,
    onToggleEmptyAccount: (String) -> Unit,
    onToggleDustAccount: (String) -> Unit = {},
    onToggleBatchSelection: () -> Unit,
    onToggleDustBatchSelection: () -> Unit = {},
    onRequestReclaimSelected: () -> Unit,
    onRequestRevokeSingle: (TokenDelegateApprovalItem) -> Unit,
    onRequestRevokeAll: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val report = state.walletCleanupReport
    val activeTab = state.cleanupActiveSection.coerceIn(0, 2)
    val emptyCount = report?.emptyAccounts?.size ?: 0
    val dustCount = report?.dustAccounts?.size ?: 0
    val approvalCount = report?.activeApprovals?.size ?: 0

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.md),
        ) {
            VigilSubScreenHeader(
                title = "Token Accounts",
                subtitle = if (state.solanaCluster == "devnet") {
                    "Solana Devnet, 0% VIGIL fee"
                } else {
                    "Close empty accounts, burn dust, or revoke approvals"
                },
                onBack = onDismiss,
            )

            VigilEditorialTabs(
                tabs = listOf(
                    if (emptyCount > 0) "Empty ($emptyCount)" else "Empty",
                    if (dustCount > 0) "Burn dust ($dustCount)" else "Burn dust",
                    if (approvalCount > 0) "Approvals ($approvalCount)" else "Approvals",
                ),
                selectedIndex = activeTab,
                onSelect = onSelectSection,
                scrollable = true,
                spacing = 16.dp,
            )

            // Body (Loading / Error / Content with pull-to-refresh)
            when {
                state.walletAddress == null && report == null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        VexMascot(mood = VexMood.CALM, size = 84.dp)
                        Spacer(Modifier.height(VigilSpacing.sm))
                        Text(
                            text = "Connect your wallet first",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(VigilSpacing.xxs))
                        Text(
                            text = "Connect a Solana wallet to scan empty token accounts, burn spam dust, and revoke token approvals.",
                            color = VigilPalette.InkSecondary,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                state.isScanningCleanup && report == null -> {
                    CleanupLoadingSkeleton()
                }

                state.cleanupError != null && report == null -> {
                    var pullRefreshing by remember { mutableStateOf(false) }
                    LaunchedEffect(state.isScanningCleanup) {
                        if (!state.isScanningCleanup) pullRefreshing = false
                    }
                    PullToRefreshBox(
                        isRefreshing = pullRefreshing && state.isScanningCleanup,
                        onRefresh = {
                            if (!state.txInFlight) {
                                pullRefreshing = true
                                onRescan()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CleanupErrorCard(message = state.cleanupError)
                        }
                    }
                }

                report == null -> {
                    CleanupLoadingSkeleton()
                }

                else -> {
                    var pullRefreshing by remember { mutableStateOf(false) }
                    LaunchedEffect(state.isScanningCleanup) {
                        if (!state.isScanningCleanup) pullRefreshing = false
                    }
                    PullToRefreshBox(
                        isRefreshing = pullRefreshing && state.isScanningCleanup,
                        onRefresh = {
                            if (!state.txInFlight) {
                                pullRefreshing = true
                                onRescan()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(VigilSpacing.sm),
                        ) {
                            when (activeTab) {
                                0 -> EmptyAccountsTabContent(
                                    report = report,
                                    selectedAddresses = state.selectedEmptyAccountAddresses,
                                    solPriceUsd = solPriceUsd,
                                    currency = state.displayCurrency,
                                    usdToFiatRate = state.usdToDisplayRate,
                                    onToggleAccount = onToggleEmptyAccount,
                                    onToggleBatch = onToggleBatchSelection,
                                    onCopyAddress = { addr ->
                                        copyToClipboard(ctx, "Token account", addr)
                                        HapticEngine.pulseTick(ctx)
                                        onCopyFeedback("Token account address copied")
                                    },
                                )

                                1 -> BurnDustTabContent(
                                    report = report,
                                    selectedDustAddresses = state.selectedDustAccountAddresses,
                                    solPriceUsd = solPriceUsd,
                                    currency = state.displayCurrency,
                                    usdToFiatRate = state.usdToDisplayRate,
                                    onToggleDustAccount = onToggleDustAccount,
                                    onToggleDustBatch = onToggleDustBatchSelection,
                                    onCopyAddress = { addr ->
                                        copyToClipboard(ctx, "Token account", addr)
                                        HapticEngine.pulseTick(ctx)
                                        onCopyFeedback("Token account address copied")
                                    },
                                )

                                else -> ApprovalsTabContent(
                                    report = report,
                                    currency = state.displayCurrency,
                                    usdToFiatRate = state.usdToDisplayRate,
                                    isBusy = state.txInFlight,
                                    onRevokeSingle = onRequestRevokeSingle,
                                    onCopyDelegate = { addr ->
                                        copyToClipboard(ctx, "Delegate address", addr)
                                        HapticEngine.pulseTick(ctx)
                                        onCopyFeedback("Delegate address copied")
                                    },
                                )
                            }
                        }
                    }

                    // Transparent Net-SOL Breakdown + Sticky Bottom Execution CTA (strictly scoped to active tab)
                    when (activeTab) {
                        0 -> if (report.emptyAccounts.isNotEmpty()) {
                            val selectedEmptyItems = remember(report.emptyAccounts, state.selectedEmptyAccountAddresses) {
                                report.emptyAccounts
                                    .filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
                                    .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
                            }
                            val selectedCount = selectedEmptyItems.size
                            val grossSol = selectedEmptyItems.sumOf { it.lamports }.toDouble() / 1_000_000_000.0
                            val estimatedFeeSol = 0.000005
                            val netSol = (grossSol - estimatedFeeSol).coerceAtLeast(0.0)
                            val netFormatted = String.format(Locale.US, "%.4f", netSol)

                            if (selectedCount > 0) {
                                RentRecoveryBreakdownCard(
                                    grossSol = grossSol,
                                    estimatedFeeSol = estimatedFeeSol,
                                    netSol = netSol,
                                    solPriceUsd = solPriceUsd,
                                    currency = state.displayCurrency,
                                    usdToFiatRate = state.usdToDisplayRate,
                                )
                            }

                            Button(
                                onClick = onRequestReclaimSelected,
                                enabled = selectedCount > 0 && !state.txInFlight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(VigilRadius.md),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilPalette.ActionPrimary,
                                    contentColor = VigilPalette.OnActionPrimary,
                                    disabledContainerColor = VigilPalette.SurfaceMid,
                                    disabledContentColor = VigilPalette.InkMuted,
                                ),
                            ) {
                                if (state.txInFlight) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(VigilSpacing.md),
                                        strokeWidth = 2.dp,
                                        color = VigilPalette.OnActionPrimary,
                                    )
                                    Spacer(Modifier.width(VigilSpacing.xs))
                                    Text(
                                        text = "Opening wallet to approve...",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else {
                                    Text(
                                        text = if (selectedCount == 0) {
                                            "Select empty accounts to close"
                                        } else {
                                            "Close $selectedCount empty ${if (selectedCount == 1) "account" else "accounts"} (+$netFormatted SOL)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        1 -> if (report.dustAccounts.isNotEmpty()) {
                            val selectedDustItems = remember(report.dustAccounts, state.selectedDustAccountAddresses) {
                                report.dustAccounts
                                    .filter { it.tokenAccountAddress in state.selectedDustAccountAddresses }
                                    .take(SolanaRpcClient.MAX_DUST_BURN_BATCH)
                            }
                            val selectedCount = selectedDustItems.size
                            val grossSol = selectedDustItems.sumOf { it.lamports }.toDouble() / 1_000_000_000.0
                            val estimatedFeeSol = 0.000005
                            val netSol = (grossSol - estimatedFeeSol).coerceAtLeast(0.0)
                            val netFormatted = String.format(Locale.US, "%.4f", netSol)

                            if (selectedCount > 0) {
                                RentRecoveryBreakdownCard(
                                    grossSol = grossSol,
                                    estimatedFeeSol = estimatedFeeSol,
                                    netSol = netSol,
                                    solPriceUsd = solPriceUsd,
                                    currency = state.displayCurrency,
                                    usdToFiatRate = state.usdToDisplayRate,
                                )
                            }

                            Button(
                                onClick = onRequestReclaimSelected,
                                enabled = selectedCount > 0 && !state.txInFlight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(VigilRadius.md),
                                border = if (selectedCount > 0 && !state.txInFlight) {
                                    BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f))
                                } else {
                                    null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilPalette.DangerSurface,
                                    contentColor = VigilPalette.Danger,
                                    disabledContainerColor = VigilPalette.SurfaceMid,
                                    disabledContentColor = VigilPalette.InkMuted,
                                ),
                            ) {
                                if (state.txInFlight) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(VigilSpacing.md),
                                        strokeWidth = 2.dp,
                                        color = VigilPalette.Danger,
                                    )
                                    Spacer(Modifier.width(VigilSpacing.xs))
                                    Text(
                                        text = "Opening wallet to approve...",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else {
                                    Text(
                                        text = if (selectedCount == 0) {
                                            "Select dust tokens to burn"
                                        } else {
                                            "Burn & close $selectedCount dust (+$netFormatted SOL)"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        else -> if (report.revocableApprovals.size > 1) {
                            val batchCount = minOf(SolanaRpcClient.MAX_CLEANUP_BATCH, report.revocableApprovals.size)
                            Button(
                                onClick = onRequestRevokeAll,
                                enabled = !state.txInFlight,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp),
                                shape = RoundedCornerShape(VigilRadius.md),
                                border = if (!state.txInFlight) {
                                    BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f))
                                } else {
                                    null
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilPalette.DangerSurface,
                                    contentColor = VigilPalette.Danger,
                                    disabledContainerColor = VigilPalette.SurfaceMid,
                                    disabledContentColor = VigilPalette.InkMuted,
                                ),
                            ) {
                                if (state.txInFlight) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(VigilSpacing.md),
                                        strokeWidth = 2.dp,
                                        color = VigilPalette.Danger,
                                    )
                                    Spacer(Modifier.width(VigilSpacing.xs))
                                    Text(
                                        text = "Opening wallet to approve...",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                } else {
                                    Text(
                                        text = "Revoke all ($batchCount)",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(VigilSpacing.xxs))
        }
    }
}

@Composable
private fun RentRecoveryBreakdownCard(
    grossSol: Double,
    estimatedFeeSol: Double,
    netSol: Double,
    solPriceUsd: Double,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
) {
    val netUsd = if (solPriceUsd > 0.0) netSol * solPriceUsd else 0.0
    val netFiatSuffix = if (netUsd >= 0.01) {
        " (${PriceFormatter.formatDisplayPrice(netUsd, currency, usdToFiatRate)})"
    } else {
        ""
    }
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VigilSpacing.md, vertical = VigilSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BreakdownRow(
                label = "Rent deposit returned",
                value = "+${String.format(Locale.US, "%.5f", grossSol)} SOL",
                valueColor = VigilPalette.InkPrimary,
                monoValue = true,
            )
            BreakdownRow(
                label = "Solana network fee",
                value = "~${String.format(Locale.US, "%.6f", estimatedFeeSol)} SOL",
                valueColor = VigilPalette.InkMuted,
                monoValue = true,
            )
            BreakdownRow(
                label = "VIGIL fee",
                value = "0%",
                valueColor = VigilPalette.Safe,
                monoValue = false,
            )
            HorizontalDivider(
                color = VigilPalette.Hairline,
                thickness = 0.5.dp,
            )
            BreakdownRow(
                label = "Net to your wallet",
                value = "+${String.format(Locale.US, "%.5f", netSol)} SOL$netFiatSuffix",
                valueColor = VigilPalette.Safe,
                monoValue = true,
                emphasized = true,
            )
        }
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color,
    monoValue: Boolean,
    emphasized: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            color = if (emphasized) VigilPalette.InkPrimary else VigilPalette.InkSecondary,
            style = if (emphasized) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal,
        )
        Text(
            text = value,
            color = valueColor,
            fontFamily = if (monoValue) VigilFonts.Mono else VigilFonts.Body,
            style = if (emphasized) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodySmall,
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyAccountsTabContent(
    report: WalletCleanupReport,
    selectedAddresses: Set<String>,
    solPriceUsd: Double,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onToggleAccount: (String) -> Unit,
    onToggleBatch: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    val totalSol = report.totalReclaimableSol
    val totalUsd = if (solPriceUsd > 0.0) totalSol * solPriceUsd else 0.0
    val hasEmpty = report.emptyAccounts.isNotEmpty()

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VigilSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
        ) {
            VigilSectionOverline(text = "Recoverable rent deposit")
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Text(
                    text = if (hasEmpty) {
                        "+${String.format(Locale.US, "%.4f", totalSol)} SOL"
                    } else {
                        "0.0000 SOL"
                    },
                    color = if (hasEmpty) VigilPalette.Safe else VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.displayMedium,
                )
                if (hasEmpty && totalUsd >= 0.01) {
                    Text(
                        text = "≈ ${PriceFormatter.formatDisplayPrice(totalUsd, currency, usdToFiatRate)}",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(bottom = VigilSpacing.xxs),
                    )
                }
            }
            val summaryText = if (hasEmpty) {
                val avgSol = totalSol / report.emptyAccounts.size.coerceAtLeast(1)
                "Zero-balance token accounts lock ~${String.format(Locale.US, "%.5f", avgSol)} SOL each as a Solana rent deposit. Closing them is 100% lossless and returns the full deposit to your wallet."
            } else {
                "Zero-balance token accounts lock a refundable Solana rent deposit. Closing them is 100% lossless and returns the full deposit to your wallet."
            }
            Text(
                text = summaryText,
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (!hasEmpty) {
        Surface(
            shape = RoundedCornerShape(VigilRadius.md),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VexMascot(mood = VexMood.SAFE, size = 84.dp)
                Text(
                    text = "No empty token accounts",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "All open token accounts in this wallet currently hold a balance. After you sell 100% of a token, come back here to close its empty account and recover its locked SOL rent deposit.",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    val topBatchSize = minOf(SolanaRpcClient.MAX_CLEANUP_BATCH, report.emptyAccounts.size)
    val topBatchSelected = selectedAddresses.size == topBatchSize &&
        report.emptyAccounts.take(topBatchSize).all { it.tokenAccountAddress in selectedAddresses }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "${selectedAddresses.size} of ${report.emptyAccounts.size} selected",
            color = VigilPalette.InkMuted,
            style = MaterialTheme.typography.labelMedium,
        )
        Surface(
            onClick = onToggleBatch,
            shape = RoundedCornerShape(VigilRadius.full),
            color = VigilPalette.SurfaceMid,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = VigilSpacing.sm),
            ) {
                Text(
                    text = when {
                        topBatchSelected -> "Clear selection"
                        report.emptyAccounts.size > SolanaRpcClient.MAX_CLEANUP_BATCH ->
                            "Select batch (${SolanaRpcClient.MAX_CLEANUP_BATCH})"
                        else -> "Select all"
                    },
                    color = VigilPalette.Volt,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    if (report.emptyAccounts.size > SolanaRpcClient.MAX_CLEANUP_BATCH) {
        val txBatches = (report.emptyAccounts.size + SolanaRpcClient.MAX_CLEANUP_BATCH - 1) /
            SolanaRpcClient.MAX_CLEANUP_BATCH
        Text(
            text = "Solana fits up to ${SolanaRpcClient.MAX_CLEANUP_BATCH} account closures per transaction ($txBatches transactions total).",
            color = VigilPalette.InkMuted,
            style = MaterialTheme.typography.bodySmall,
        )
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            report.emptyAccounts.forEachIndexed { idx, item ->
                EmptyAccountRow(
                    item = item,
                    selected = item.tokenAccountAddress in selectedAddresses,
                    solPriceUsd = solPriceUsd,
                    currency = currency,
                    usdToFiatRate = usdToFiatRate,
                    onToggle = { onToggleAccount(item.tokenAccountAddress) },
                    onCopyAddress = { onCopyAddress(item.tokenAccountAddress) },
                )
                if (idx < report.emptyAccounts.lastIndex) {
                    HorizontalDivider(
                        color = VigilPalette.Hairline,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = VigilSpacing.md),
                    )
                }
            }
        }
    }
}

@Composable
private fun BurnDustTabContent(
    report: WalletCleanupReport,
    selectedDustAddresses: Set<String>,
    solPriceUsd: Double,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onToggleDustAccount: (String) -> Unit,
    onToggleDustBatch: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    val totalDustSol = report.totalDustReclaimableSol
    val totalDustUsd = if (solPriceUsd > 0.0) totalDustSol * solPriceUsd else 0.0
    val hasDust = report.dustAccounts.isNotEmpty()

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.CautionSurface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, VigilPalette.Caution.copy(alpha = 0.25f), RoundedCornerShape(VigilRadius.md)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VigilSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_risk_warning),
                    contentDescription = null,
                    tint = VigilPalette.Caution,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Permanent token burn",
                    color = VigilPalette.Caution,
                    style = MaterialTheme.typography.titleSmall,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                text = "Opt-in only. Burning permanently destroys selected balances under $1 and closes each account to recover its locked SOL rent deposit. SOL, USDC, USDT, and staked SOL are always protected.",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            if (hasDust) {
                val fiatPart = if (totalDustUsd >= 0.01) {
                    " (≈ ${PriceFormatter.formatDisplayPrice(totalDustUsd, currency, usdToFiatRate)})"
                } else {
                    ""
                }
                Text(
                    text = "Available rent in ${report.dustAccounts.size} dust ${if (report.dustAccounts.size == 1) "account" else "accounts"}: +${String.format(Locale.US, "%.4f", totalDustSol)} SOL$fiatPart",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }

    if (!hasDust) {
        Surface(
            shape = RoundedCornerShape(VigilRadius.md),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VexMascot(mood = VexMood.SAFE, size = 84.dp)
                Text(
                    text = "No dust accounts under $1",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Your wallet has no leftover low-value dust or spam token accounts eligible for burn and rent recovery.",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    val topBatchSize = minOf(SolanaRpcClient.MAX_DUST_BURN_BATCH, report.dustAccounts.size)
    val topBatchSelected = selectedDustAddresses.size == topBatchSize &&
        report.dustAccounts.take(topBatchSize).all { it.tokenAccountAddress in selectedDustAddresses }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "${selectedDustAddresses.size} of ${report.dustAccounts.size} selected to burn",
            color = VigilPalette.InkMuted,
            style = MaterialTheme.typography.labelMedium,
        )
        Surface(
            onClick = onToggleDustBatch,
            shape = RoundedCornerShape(VigilRadius.full),
            color = VigilPalette.SurfaceMid,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = VigilSpacing.sm),
            ) {
                Text(
                    text = when {
                        topBatchSelected -> "Clear selection"
                        report.dustAccounts.size > SolanaRpcClient.MAX_DUST_BURN_BATCH ->
                            "Select batch (${SolanaRpcClient.MAX_DUST_BURN_BATCH})"
                        else -> "Select all"
                    },
                    color = VigilPalette.Caution,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            report.dustAccounts.forEachIndexed { idx, item ->
                DustAccountRow(
                    item = item,
                    selected = item.tokenAccountAddress in selectedDustAddresses,
                    currency = currency,
                    usdToFiatRate = usdToFiatRate,
                    onToggle = { onToggleDustAccount(item.tokenAccountAddress) },
                    onCopyAddress = { onCopyAddress(item.tokenAccountAddress) },
                )
                if (idx < report.dustAccounts.lastIndex) {
                    HorizontalDivider(
                        color = VigilPalette.Hairline,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = VigilSpacing.md),
                    )
                }
            }
        }
    }
}

@Composable
private fun DustAccountRow(
    item: DustTokenAccountItem,
    selected: Boolean,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onToggle: () -> Unit,
    onCopyAddress: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 62.dp)
            .clickable { onToggle() }
            .padding(horizontal = VigilSpacing.md, vertical = VigilSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatar(
            symbol = item.symbol,
            imageUrl = item.imageUrl,
            size = 40.dp,
            shape = RoundedCornerShape(VigilRadius.sm),
        )
        Spacer(Modifier.width(VigilSpacing.sm))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.xxs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Text(
                    text = item.symbol,
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${PriceFormatter.formatTokenQty(item.uiBalance)} ${item.symbol} (${
                    if (item.valueUsd >= 0.005) PriceFormatter.formatDisplayPrice(item.valueUsd, currency, usdToFiatRate) else "unpriced dust"
                })",
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clickable { onCopyAddress() },
            )
        }

        Spacer(Modifier.width(VigilSpacing.xs))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "+${String.format(Locale.US, "%.5f", item.reclaimSol)} SOL",
                color = VigilPalette.Safe,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = "rent refund",
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.labelMedium,
            )
        }

        Spacer(Modifier.width(VigilSpacing.sm))

        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) VigilPalette.Caution else VigilPalette.SurfaceHigh)
                .then(
                    if (!selected) Modifier.border(1.dp, VigilPalette.BorderInteractive, CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_check),
                    contentDescription = "Selected to burn",
                    tint = VigilPalette.OnVolt,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyAccountRow(
    item: EmptyTokenAccountItem,
    selected: Boolean,
    solPriceUsd: Double,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onToggle: () -> Unit,
    onCopyAddress: () -> Unit,
) {
    val itemUsd = if (solPriceUsd > 0.0) item.reclaimSol * solPriceUsd else 0.0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .clickable { onToggle() }
            .padding(horizontal = VigilSpacing.md, vertical = VigilSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatar(
            symbol = item.symbol,
            imageUrl = item.imageUrl,
            size = 40.dp,
            shape = RoundedCornerShape(VigilRadius.sm),
        )
        Spacer(Modifier.width(VigilSpacing.sm))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.xxs),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Text(
                    text = item.symbol,
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.isToken2022) {
                    Text(
                        text = "TOKEN-2022",
                        color = VigilPalette.InkMuted,
                        fontFamily = VigilFonts.Mono,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 0.6.sp,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xxs),
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.xs))
                    .clickable { onCopyAddress() },
            ) {
                Text(
                    text = PriceFormatter.shortAddress(item.tokenAccountAddress, 6, 4),
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Mono,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copy token account address",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(VigilSpacing.sm),
                )
            }
        }

        Spacer(Modifier.width(VigilSpacing.xs))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "+${String.format(Locale.US, "%.5f", item.reclaimSol)} SOL",
                color = VigilPalette.Safe,
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = if (itemUsd >= 0.01) {
                    PriceFormatter.formatDisplayPrice(itemUsd, currency, usdToFiatRate)
                } else {
                    "0 balance"
                },
                color = VigilPalette.InkMuted,
                style = MaterialTheme.typography.labelMedium,
            )
        }

        Spacer(Modifier.width(VigilSpacing.sm))

        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) VigilPalette.Volt else VigilPalette.SurfaceHigh)
                .then(
                    if (!selected) Modifier.border(1.dp, VigilPalette.BorderInteractive, CircleShape)
                    else Modifier,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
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

@Composable
private fun ApprovalsTabContent(
    report: WalletCleanupReport,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    isBusy: Boolean,
    onRevokeSingle: (TokenDelegateApprovalItem) -> Unit,
    onCopyDelegate: (String) -> Unit,
) {
    val count = report.activeApprovals.size
    val exposedUsd = report.totalExposedNowUsd

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VigilSpacing.md),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
        ) {
            Text(
                text = "Third-party token delegates",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = when {
                    count == 0 -> "0 active approvals"
                    exposedUsd >= 0.01 -> "${PriceFormatter.formatDisplayPrice(exposedUsd, currency, usdToFiatRate)} exposed now"
                    else -> "$count active ${if (count == 1) "approval" else "approvals"}"
                },
                color = when {
                    count == 0 -> VigilPalette.Safe
                    exposedUsd >= 10.0 -> VigilPalette.Danger
                    else -> VigilPalette.Caution
                },
                style = MaterialTheme.typography.headlineLarge,
            )
            Text(
                text = "Revoking removes a delegate contract's permission to move tokens from your account. Your token balance stays in your wallet.",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (report.activeApprovals.isEmpty()) {
        Surface(
            shape = RoundedCornerShape(VigilRadius.md),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VexMascot(mood = VexMood.SAFE, size = 84.dp)
                Text(
                    text = "No active token approvals",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "No third-party contracts or external wallets currently hold delegate transfer permission over your SPL or Token-2022 accounts.",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            report.activeApprovals.forEachIndexed { idx, item ->
                ApprovalRow(
                    item = item,
                    currency = currency,
                    usdToFiatRate = usdToFiatRate,
                    isBusy = isBusy,
                    onRevoke = { onRevokeSingle(item) },
                    onCopyDelegate = { onCopyDelegate(item.delegateAddress) },
                )
                if (idx < report.activeApprovals.lastIndex) {
                    HorizontalDivider(
                        color = VigilPalette.Hairline,
                        thickness = 0.5.dp,
                        modifier = Modifier.padding(horizontal = VigilSpacing.md),
                    )
                }
            }
        }
    }
}

@Composable
private fun ApprovalRow(
    item: TokenDelegateApprovalItem,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    isBusy: Boolean,
    onRevoke: () -> Unit,
    onCopyDelegate: () -> Unit,
) {
    val allowanceText = if (item.isUnlimitedAllowance) {
        "Allowance: Unlimited"
    } else {
        "Allowance: ${PriceFormatter.formatTokenQty(item.delegatedUiAmount)} ${item.symbol}"
    }
    val exposureText = when {
        item.exposedNowUsd >= 0.01 -> "${PriceFormatter.formatDisplayPrice(item.exposedNowUsd, currency, usdToFiatRate)} in wallet"
        item.heldUiBalance > 0.0 -> "${PriceFormatter.formatTokenQty(item.heldUiBalance)} ${item.symbol} in wallet"
        else -> "0 in wallet, future deposits exposed"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.md, vertical = VigilSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatar(
            symbol = item.symbol,
            imageUrl = item.imageUrl,
            size = 40.dp,
            shape = RoundedCornerShape(VigilRadius.sm),
        )
        Spacer(Modifier.width(VigilSpacing.sm))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Text(
                    text = item.symbol,
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.titleMedium,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                )
                Text(
                    text = exposureText,
                    color = if (item.exposedNowUsd >= 0.01) VigilPalette.Caution else VigilPalette.InkMuted,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = allowanceText,
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xxs),
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.xs))
                    .clickable { onCopyDelegate() },
            ) {
                Text(
                    text = "Delegate ${PriceFormatter.shortAddress(item.delegateAddress, 6, 4)}",
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Mono,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copy delegate address",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(VigilSpacing.sm),
                )
            }
        }

        Spacer(Modifier.width(VigilSpacing.xs))

        if (item.isFrozen) {
            Text(
                text = "FROZEN",
                color = VigilPalette.InkMuted,
                fontFamily = VigilFonts.Mono,
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 0.8.sp,
                modifier = Modifier.padding(horizontal = VigilSpacing.xs),
            )
        } else {
            Surface(
                onClick = { if (!isBusy) onRevoke() },
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.DangerSurface,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = VigilSpacing.sm),
                ) {
                    Text(
                        text = "Revoke",
                        color = VigilPalette.Danger,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

@Composable
private fun CleanupLoadingSkeleton() {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VigilSpacing.md),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.sm),
        ) {
            VexMascot(mood = VexMood.SCAN, size = 82.dp)
            Text(
                text = "Scanning empty accounts and token approvals",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            VigilSkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(VigilRadius.sm),
            )
            VigilSkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(VigilRadius.sm),
            )
        }
    }
}

@Composable
private fun CleanupErrorCard(
    message: String,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        VexMascot(mood = VexMood.OFFLINE, size = 92.dp)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "Token accounts unavailable",
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            text = message.takeIf { it.isNotBlank() && !it.contains("Unable to resolve host", ignoreCase = true) }
                ?: "Check your connection or pull down to refresh.",
            color = VigilPalette.InkSecondary,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

private fun copyToClipboard(ctx: Context, label: String, value: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, value))
}
