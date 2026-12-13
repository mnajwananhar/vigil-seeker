package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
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
 * Full-screen in-window overlay for reclaiming locked SOL rent from zero-balance SPL/Token-2022
 * accounts and revoking active third-party token spending delegates with 0% platform fee.
 *
 * Rendered directly inside MainActivity's Compose window (like BuyTokenSheet and VigilPaySheet)
 * rather than a floating ModalBottomSheet Dialog so MWA LocalAssociationScenario never loses
 * window focus when Phantom/Solflare/Seed Vault launches on Android 16 / HyperOS.
 */
@Composable
fun WalletCleanupSheet(
    state: VigilUiState,
    solPriceUsd: Double,
    onSelectSection: (Int) -> Unit,
    onRescan: () -> Unit,
    onToggleEmptyAccount: (String) -> Unit,
    onToggleBatchSelection: () -> Unit,
    onRequestReclaimSelected: () -> Unit,
    onRequestRevokeSingle: (TokenDelegateApprovalItem) -> Unit,
    onRequestRevokeAll: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val report = state.walletCleanupReport
    val isRentTab = state.cleanupActiveSection == 0

    Surface(
        color = VigilPalette.Canvas,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.md),
        ) {
            // Header with 48dp accessible Rescan & Close actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(VigilSpacing.xxs),
                ) {
                    Text(
                        text = "Wallet cleanup",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.headlineMedium,
                    )
                    Text(
                        text = if (state.solanaCluster == "mainnet") {
                            "Solana Mainnet, 0% VIGIL fee"
                        } else {
                            "Solana Devnet, 0% VIGIL fee"
                        },
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
                ) {
                    Surface(
                        onClick = {
                            if (!state.isScanningCleanup && !state.txInFlight) {
                                HapticEngine.pulseTick(ctx)
                                onRescan()
                            }
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (state.isScanningCleanup) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(VigilSpacing.md),
                                    strokeWidth = 2.dp,
                                    color = VigilPalette.Volt,
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = "Rescan wallet accounts",
                                    tint = VigilPalette.InkSecondary,
                                    modifier = Modifier.size(VigilSpacing.md),
                                )
                            }
                        }
                    }

                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onDismiss()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.minimumInteractiveComponentSize(),
                    ) {
                        Box(
                            modifier = Modifier.size(40.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close wallet cleanup",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(VigilSpacing.md),
                            )
                        }
                    }
                }
            }

            // 2-Segment Editorial Underlined Switcher: Locked rent | Approvals
            CleanupSectionTabBar(
                activeSection = state.cleanupActiveSection,
                emptyCount = report?.emptyAccounts?.size ?: 0,
                approvalCount = report?.activeApprovals?.size ?: 0,
                onSelect = onSelectSection,
            )

            // Body (Loading / Error / Content)
            when {
                state.isScanningCleanup && report == null -> {
                    CleanupLoadingSkeleton()
                }

                state.cleanupError != null && report == null -> {
                    CleanupErrorCard(
                        message = state.cleanupError,
                        onRetry = {
                            HapticEngine.pulseTick(ctx)
                            onRescan()
                        },
                    )
                }

                report != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(VigilSpacing.sm),
                    ) {
                        if (isRentTab) {
                            LockedRentTabContent(
                                report = report,
                                selectedAddresses = state.selectedEmptyAccountAddresses,
                                solPriceUsd = solPriceUsd,
                                onToggleAccount = onToggleEmptyAccount,
                                onToggleBatch = onToggleBatchSelection,
                                onCopyAddress = { addr ->
                                    copyToClipboard(ctx, "Token account", addr)
                                    HapticEngine.pulseTick(ctx)
                                    onCopyFeedback("Token account address copied")
                                },
                            )
                        } else {
                            ApprovalsTabContent(
                                report = report,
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

                    // Sticky Bottom Execution CTA when actionable items exist
                    if (isRentTab && report.emptyAccounts.isNotEmpty()) {
                        val selectedItems = remember(report.emptyAccounts, state.selectedEmptyAccountAddresses) {
                            report.emptyAccounts.filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
                        }
                        val selectedLamports = remember(selectedItems) {
                            selectedItems.sumOf { it.lamports }
                        }
                        val selectedSol = selectedLamports.toDouble() / 1_000_000_000.0
                        val solFormatted = String.format(Locale.US, "%.4f", selectedSol)

                        Button(
                            onClick = onRequestReclaimSelected,
                            enabled = selectedItems.isNotEmpty() && !state.txInFlight,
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
                                    text = "Confirming in wallet...",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            } else {
                                Text(
                                    text = if (selectedItems.isEmpty()) {
                                        "Select empty accounts to claim"
                                    } else {
                                        "Claim +$solFormatted SOL (${selectedItems.size})"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    } else if (!isRentTab && report.revocableApprovals.size > 1) {
                        val batchCount = minOf(SolanaRpcClient.MAX_CLEANUP_BATCH, report.revocableApprovals.size)
                        Button(
                            onClick = onRequestRevokeAll,
                            enabled = !state.txInFlight,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(VigilRadius.md),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Danger,
                                contentColor = VigilPalette.InkPrimary,
                                disabledContainerColor = VigilPalette.SurfaceMid,
                                disabledContentColor = VigilPalette.InkMuted,
                            ),
                        ) {
                            if (state.txInFlight) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(VigilSpacing.md),
                                    strokeWidth = 2.dp,
                                    color = VigilPalette.InkPrimary,
                                )
                                Spacer(Modifier.width(VigilSpacing.xs))
                                Text(
                                    text = "Revoking in wallet...",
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

            Spacer(Modifier.height(VigilSpacing.xxs))
        }
    }
}

@Composable
private fun CleanupSectionTabBar(
    activeSection: Int,
    emptyCount: Int,
    approvalCount: Int,
    onSelect: (Int) -> Unit,
) {
    val tabs = listOf(
        0 to if (emptyCount > 0) "Locked rent ($emptyCount)" else "Locked rent",
        1 to if (approvalCount > 0) "Approvals ($approvalCount)" else "Approvals",
    )
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xl),
        ) {
            tabs.forEach { (idx, label) ->
                val selected = activeSection == idx
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { onSelect(idx) }
                        .padding(top = VigilSpacing.xs),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = label,
                        color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = VigilFonts.Display,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    )
                    Box(
                        modifier = Modifier
                            .width(if (selected) VigilSpacing.xxl else 0.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (selected) VigilPalette.Volt else VigilPalette.Canvas),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = VigilPalette.Hairline)
    }
}

@Composable
private fun LockedRentTabContent(
    report: WalletCleanupReport,
    selectedAddresses: Set<String>,
    solPriceUsd: Double,
    onToggleAccount: (String) -> Unit,
    onToggleBatch: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    val totalSol = report.totalReclaimableSol
    val totalUsd = if (solPriceUsd > 0.0) totalSol * solPriceUsd else 0.0
    val hasRent = report.emptyAccounts.isNotEmpty()

    // Tonal Hero Summary Card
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
                text = "Reclaimable rent deposit",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Text(
                    text = if (hasRent) {
                        "+${String.format(Locale.US, "%.4f", totalSol)} SOL"
                    } else {
                        "0.0000 SOL"
                    },
                    color = if (hasRent) VigilPalette.Safe else VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.displayMedium,
                )
                if (hasRent && totalUsd >= 0.01) {
                    Text(
                        text = "≈ ${PriceFormatter.formatUsdPrice(totalUsd)}",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(bottom = VigilSpacing.xxs),
                    )
                }
            }
            Text(
                text = "Closes zero-balance token accounts and returns 100% of locked SOL rent to your wallet. Non-zero holdings and NFTs are never touched.",
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }

    if (!hasRent) {
        Surface(
            shape = RoundedCornerShape(VigilRadius.md),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(VigilSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_risk_verified),
                        contentDescription = null,
                        tint = VigilPalette.Safe,
                        modifier = Modifier.size(VigilSpacing.md),
                    )
                    Text(
                        text = "No locked rent found",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "Every open token account in this wallet currently holds a balance. After you sell 100% of a token on a DEX, return here to reclaim its ~0.00204 SOL deposit.",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        return
    }

    // Batch Selection Control Row
    val topBatchSize = minOf(SolanaRpcClient.MAX_CLEANUP_BATCH, report.emptyAccounts.size)
    val topBatchSelected = selectedAddresses.size == topBatchSize &&
        report.emptyAccounts.take(topBatchSize).all { it.tokenAccountAddress in selectedAddresses }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Empty accounts (${selectedAddresses.size} of ${report.emptyAccounts.size} selected)",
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

    // Tonal Borderless Account List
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
private fun EmptyAccountRow(
    item: EmptyTokenAccountItem,
    selected: Boolean,
    solPriceUsd: Double,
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
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.xs),
                        color = VigilPalette.SurfaceMid,
                    ) {
                        Text(
                            text = "Token-2022",
                            color = VigilPalette.InkSecondary,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(
                                horizontal = VigilSpacing.xs,
                                vertical = 2.dp,
                            ),
                        )
                    }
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
                    PriceFormatter.formatUsdPrice(itemUsd)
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
                    painter = painterResource(R.drawable.ic_check_circle),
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
                    exposedUsd >= 0.01 -> "${PriceFormatter.formatUsdPrice(exposedUsd)} exposed now"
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
                    .padding(VigilSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(VigilSpacing.xs),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_risk_verified),
                        contentDescription = null,
                        tint = VigilPalette.Safe,
                        modifier = Modifier.size(VigilSpacing.md),
                    )
                    Text(
                        text = "No active token approvals",
                        color = VigilPalette.InkPrimary,
                        style = MaterialTheme.typography.titleMedium,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = "No third-party contracts or external wallets currently hold delegate transfer permission over your SPL or Token-2022 accounts.",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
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
        item.exposedNowUsd >= 0.01 -> "${PriceFormatter.formatUsdPrice(item.exposedNowUsd)} in wallet"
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
            Surface(
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.SurfaceMid,
            ) {
                Text(
                    text = "Frozen",
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(
                        horizontal = VigilSpacing.sm,
                        vertical = VigilSpacing.xs,
                    ),
                )
            }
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
            verticalArrangement = Arrangement.spacedBy(VigilSpacing.sm),
        ) {
            VigilSkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(VigilRadius.sm),
            )
            VigilSkeletonBox(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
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
    onRetry: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(VigilSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = message,
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(VigilSpacing.sm))
            Surface(
                onClick = onRetry,
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.Volt,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = VigilSpacing.md),
                ) {
                    Text(
                        text = "Retry",
                        color = VigilPalette.OnVolt,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(ctx: Context, label: String, value: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, value))
}
