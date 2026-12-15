package com.vigilseeker.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.data.WalletTxKind
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAnimatedMetricText
import com.vigilseeker.app.ui.components.VigilEditorialTabs
import com.vigilseeker.app.ui.components.VigilPortfolioHealthGauge
import com.vigilseeker.app.ui.components.VigilSectionOverline
import com.vigilseeker.app.ui.components.VigilSkeletonBox
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.VigilTokenAvatarWithSafety
import com.vigilseeker.app.ui.components.vigilPressable
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.CsvStatementExporter
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

internal enum class WalletSectionTab(val label: String) {
    TOKENS("Tokens"),
    HISTORY("History"),
}

internal enum class HistoryFilter(val label: String) {
    ALL("All"),
    SWAPS("Swaps"),
    SENT("Sent"),
    RECEIVED("Received"),
}

/**
 * Tab 4: Wallet - Clean Personal Solana Wallet (Balance, 24h Portfolio Change, Receive, Send,
 * Connected Tokens Protection, and Full Archival On-Chain History).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    state: VigilUiState,
    onOpenSettings: () -> Unit,
    onConnect: () -> Unit,
    onRefreshWallet: () -> Unit,
    onOpenReceive: () -> Unit,
    onOpenSwap: () -> Unit = {},
    onOpenSend: () -> Unit,
    onOpenEarn: () -> Unit = {},
    onOpenSafeHavenSweep: () -> Unit = {},
    onToggleHideBalances: () -> Unit = {},
    onSaveCounterpartyContact: ((String) -> Unit)? = null,
    onRetryOwnScan: () -> Unit,
    onRefreshOwnHistory: () -> Unit,
    onLoadMoreOwnHistory: () -> Unit,
    onInspectHoldingMint: (String) -> Unit,
    onOpenWalletCleanup: (preferApprovals: Boolean) -> Unit,
    onCopyFeedback: (String) -> Unit,
) {
    val ctx = LocalContext.current

    var activeSectionTab by remember { mutableStateOf(WalletSectionTab.TOKENS) }
    var ownHistoryFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var selectedTxDetail by remember { mutableStateOf<WalletHistoryItem?>(null) }
    var ownTokenSearchQuery by remember(state.walletAddress, state.solanaCluster) { mutableStateOf("") }
    var showAllOwnTokens by remember(state.walletAddress, state.solanaCluster) { mutableStateOf(false) }
    var showOwnQuarantine by remember(state.walletAddress, state.solanaCluster) { mutableStateOf(false) }

    // Merge live on-chain history with local VIGIL signed receipts (strictly scoped to active wallet + cluster)
    val mergedOwnHistory = remember(state.ownWalletHistory, state.activityReceipts, state.solanaCluster, state.walletAddress) {
        val activeWallet = state.walletAddress.orEmpty()
        val seen = HashSet<String>()
        val list = mutableListOf<WalletHistoryItem>()
        state.ownWalletHistory.forEach { item ->
            if (seen.add(item.signature)) list += item
        }
        state.activityReceipts
            .filter { rec ->
                val walletMatches = activeWallet.isNotBlank() &&
                    rec.walletAddress.equals(activeWallet, ignoreCase = true)
                val clusterMatches = rec.cluster.equals(state.solanaCluster, ignoreCase = true)
                walletMatches && clusterMatches
            }
            .forEach { rec ->
                if (rec.signatureBase58.isBlank() || seen.add(rec.signatureBase58)) {
                    list += receiptToHistoryItem(rec)
                }
            }
        list.sortedByDescending { it.blockTimeMs }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PullToRefreshBox(
        isRefreshing = state.walletAddress != null && (state.isCheckingSgt || state.isLoadingOwnHistory || state.isScanningCleanup),
        onRefresh = {
            HapticEngine.pulseTick(ctx)
            if (state.walletAddress != null) {
                onRefreshWallet()
                if (activeSectionTab == WalletSectionTab.HISTORY) {
                    onRefreshOwnHistory()
                }
            }
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = VigilSpacing.bottomDockClearance + 36.dp + navBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Editorial Single-Row Header: "Wallet" left + single Settings circle right (pull down to refresh)
            item(key = "wallet_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Wallet",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 30.sp,
                        letterSpacing = (-0.7).sp,
                    )
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onOpenSettings()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(42.dp),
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

        // Hero: Disconnected Composed Art OR Connected CNC Machined Carbon Seeker Pass
        item(key = "wallet_hero") {
            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                if (state.walletAddress == null) {
                    DisconnectedWalletHero(
                        walletAvailability = state.walletAvailability,
                        isBusy = state.isWalletBusy,
                        onConnect = {
                            HapticEngine.pulseTick(ctx)
                            onConnect()
                        },
                    )
                } else {
                    ConnectedSeekerPassHero(
                        state = state,
                        onToggleHideBalances = onToggleHideBalances,
                        onOpenQr = {
                            HapticEngine.pulseTick(ctx)
                            onOpenReceive()
                        },
                        onOpenSwap = {
                            HapticEngine.pulseTick(ctx)
                            onOpenSwap()
                        },
                        onOpenSend = {
                            HapticEngine.pulseTick(ctx)
                            onOpenSend()
                        },
                        onCopyAddress = { addr ->
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Solana address", addr))
                            HapticEngine.pulseConfirm(ctx)
                            onCopyFeedback("Wallet address copied")
                        },
                    )
                }
            }
        }

        // Connected Wallet Primary Switcher: Tokens | History (Phantom / Solflare / Jupiter standard)
        if (state.walletAddress != null) {
            item(key = "wallet_section_tabs") {
                Box(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                    EditorialUnderlinedTabBar(
                        active = activeSectionTab,
                        historyBadgeCount = mergedOwnHistory.size,
                        onSelect = {
                            HapticEngine.pulseTick(ctx)
                            activeSectionTab = it
                            if (it == WalletSectionTab.HISTORY && state.ownWalletHistory.isEmpty() && !state.isLoadingOwnHistory) {
                                onRefreshOwnHistory()
                            }
                        },
                    )
                }
            }

            if (activeSectionTab == WalletSectionTab.TOKENS) {
                item(key = "wallet_pro_utilities") {
                    // Compact 2-up Pro Utility Row: SOL Liquid Staking (Earn) + 1-Tap Safe-Haven Sweep
                    val swappableCount = remember(state.ownWalletXray, state.solanaCluster) {
                        val usdcMint = if (state.solanaCluster == "devnet") {
                            com.vigilseeker.app.data.SolanaRpcClient.DEVNET_USDC_MINT
                        } else {
                            com.vigilseeker.app.VigilViewModel.USDC_MINT
                        }
                        state.ownWalletXray?.holdings
                            .orEmpty()
                            .count {
                                !it.isNativeSol &&
                                    it.mint != com.vigilseeker.app.VigilViewModel.SOL_MINT &&
                                    it.mint != usdcMint &&
                                    it.balance > 0.0 &&
                                    it.valueUsd >= 0.20
                            }
                    }
                    val topApy = state.lstEarnBundle?.options?.maxOfOrNull { it.apyPct }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(VigilRadius.md))
                                .vigilPressable(scaleDown = 0.97f) { onOpenEarn() },
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_mark_solana),
                                        contentDescription = null,
                                        tint = VigilPalette.Safe,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = if (topApy != null && topApy > 0.0) {
                                            "Earn ${String.format(Locale.US, "%.1f%%", topApy)}"
                                        } else {
                                            "SOL Earn"
                                        },
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        letterSpacing = (-0.25).sp,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    text = "Liquid staking, no lockup",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(VigilRadius.md))
                                .vigilPressable(scaleDown = 0.97f) { onOpenSafeHavenSweep() },
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_shield_check),
                                        contentDescription = null,
                                        tint = VigilPalette.Volt,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "Batch Sell",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        letterSpacing = (-0.25).sp,
                                        maxLines = 1,
                                    )
                                }
                                Text(
                                    text = if (swappableCount > 1) {
                                        "Sell $swappableCount tokens at once"
                                    } else {
                                        "Sell coins to USDC / SOL"
                                    },
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.5.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                when {
                    state.isScanningOwnWallet && state.ownWalletXray == null -> {
                        item(key = "wallet_tokens_loading") {
                            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                                WalletLoadingSkeletonCard()
                            }
                        }
                    }

                    state.ownWalletError != null && state.ownWalletXray == null -> {
                        item(key = "wallet_tokens_error") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 14.dp),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp, vertical = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VexMascot(mood = VexMood.OFFLINE, size = 80.dp)
                                    Text(
                                        text = state.ownWalletError,
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = "Pull down to refresh once connected.",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    state.ownWalletXray == null -> {
                        item(key = "wallet_tokens_skel_idle") {
                            Box(modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                                WalletLoadingSkeletonCard()
                            }
                        }
                    }

                    else -> {
                        val activeProtectedMints = state.exitPlans
                            .filter { it.active }
                            .map { it.tokenAddress }
                            .toHashSet()
                        walletOwnTokensLazyItems(
                            xray = state.ownWalletXray,
                            protectedMints = activeProtectedMints,
                            currency = state.displayCurrency,
                            usdToFiatRate = state.usdToDisplayRate,
                            hideBalances = state.hideBalances,
                            searchQuery = ownTokenSearchQuery,
                            showAllTokens = showAllOwnTokens,
                            showQuarantine = showOwnQuarantine,
                            onSearchChange = { ownTokenSearchQuery = it },
                            onToggleShowAll = { showAllOwnTokens = !showAllOwnTokens },
                            onToggleQuarantine = { showOwnQuarantine = !showOwnQuarantine },
                            onInspectHoldingMint = onInspectHoldingMint,
                            onOpenSettings = onOpenSettings,
                        )
                        item(key = "wallet_cleanup_footer") {
                            Box(modifier = Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 18.dp)) {
                                ManageTokenAccountsFooter(
                                    state = state,
                                    onOpenCleanup = { preferApprovals ->
                                        HapticEngine.pulseTick(ctx)
                                        onOpenWalletCleanup(preferApprovals)
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                item(key = "wallet_history_section") {
                    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                        // Real On-Chain + Local Wallet History Feed
                        WalletHistoryFeedSection(
                            items = mergedOwnHistory,
                            activeFilter = ownHistoryFilter,
                            onSelectFilter = {
                                HapticEngine.pulseTick(ctx)
                                ownHistoryFilter = it
                            },
                            isLoading = state.isLoadingOwnHistory && mergedOwnHistory.isEmpty(),
                            isLoadingMore = state.isLoadingMoreOwnHistory,
                            hasMore = state.ownHistoryHasMore,
                            error = state.ownHistoryError,
                            emptyBody = "Swaps, transfers, and on-chain activity on ${if (state.solanaCluster == "mainnet") "Mainnet" else "Devnet"} will appear here.",
                            onRefresh = onRefreshOwnHistory,
                            onLoadMore = onLoadMoreOwnHistory,
                            onSelectItem = { tx ->
                                HapticEngine.pulseTick(ctx)
                                selectedTxDetail = tx
                            },
                            onExportCsv = { rowsToExport ->
                                val ok = CsvStatementExporter.shareWalletHistoryCsv(
                                    context = ctx,
                                    walletAddress = state.walletAddress.orEmpty(),
                                    cluster = state.solanaCluster,
                                    items = rowsToExport,
                                )
                                if (!ok) onCopyFeedback("Could not export CSV statement")
                            },
                            currency = state.displayCurrency,
                            usdToFiatRate = state.usdToDisplayRate,
                        )
                    }
                }
            }
        }

        item(key = "wallet_footer") { CoinGeckoFooter() }
        }
    }

    // Full Transaction Detail Sheet
    selectedTxDetail?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            currency = state.displayCurrency,
            usdToFiatRate = state.usdToDisplayRate,
            onCopy = { label, value ->
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label, value))
                HapticEngine.pulseTick(ctx)
                onCopyFeedback("$label copied")
            },
            onSaveContact = onSaveCounterpartyContact?.let { saver ->
                { addr ->
                    selectedTxDetail = null
                    saver(addr)
                }
            },
            onOpenExplorer = { url ->
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            },
            onDismiss = { selectedTxDetail = null },
        )
    }
}

@Composable
private fun EditorialUnderlinedTabBar(
    active: WalletSectionTab,
    historyBadgeCount: Int,
    onSelect: (WalletSectionTab) -> Unit,
) {
    val tabs = WalletSectionTab.entries.map { tab ->
        if (tab == WalletSectionTab.HISTORY && historyBadgeCount > 0) {
            "History ($historyBadgeCount)"
        } else {
            tab.label
        }
    }
    val selectedIdx = WalletSectionTab.entries.indexOf(active).coerceAtLeast(0)
    VigilEditorialTabs(
        tabs = tabs,
        selectedIndex = selectedIdx,
        onSelect = { idx -> onSelect(WalletSectionTab.entries[idx]) },
        scrollable = false,
        spacing = 24.dp,
    )
}

@Composable
internal fun WalletHistoryFeedSection(
    items: List<WalletHistoryItem>,
    activeFilter: HistoryFilter,
    onSelectFilter: (HistoryFilter) -> Unit,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    emptyBody: String,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectItem: (WalletHistoryItem) -> Unit,
    onExportCsv: ((List<WalletHistoryItem>) -> Unit)? = null,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
) {
    val filtered = remember(items, activeFilter) {
        when (activeFilter) {
            HistoryFilter.ALL -> items
            HistoryFilter.SWAPS -> items.filter { it.kind == WalletTxKind.SWAP }
            HistoryFilter.SENT -> items.filter { it.kind == WalletTxKind.SEND }
            HistoryFilter.RECEIVED -> items.filter { it.kind == WalletTxKind.RECEIVE }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Filter Chips Row + Quiet Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HistoryFilter.entries.forEach { f ->
                    val selected = activeFilter == f
                    Surface(
                        onClick = { onSelectFilter(f) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                    ) {
                        Text(
                            text = f.label,
                            color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        )
                    }
                }
            }
            if (onExportCsv != null && filtered.isNotEmpty()) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = { onExportCsv(filtered) },
                    shape = RoundedCornerShape(999.dp),
                    color = VigilPalette.SurfaceMid,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_share),
                            contentDescription = "Export CSV",
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "CSV",
                            color = VigilPalette.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }

        when {
            isLoading -> {
                WalletLoadingSkeletonCard()
            }

            error != null && items.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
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
                        VexMascot(mood = VexMood.OFFLINE, size = 76.dp)
                        Text(
                            text = error,
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Pull down to refresh once connected.",
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }

            filtered.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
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
                        VexMascot(mood = VexMood.CALM, size = 80.dp)
                        Text(
                            text = if (activeFilter == HistoryFilter.ALL) "No transactions yet" else "No ${activeFilter.label.lowercase()} yet",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            text = emptyBody,
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }

            else -> {
                val grouped = remember(filtered) { groupHistoryByDay(filtered) }
                grouped.forEach { (dayLabel, dayItems) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        VigilSectionOverline(
                            text = dayLabel,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                dayItems.forEachIndexed { idx, item ->
                                    WalletHistoryRow(
                                        item = item,
                                        currency = currency,
                                        usdToFiatRate = usdToFiatRate,
                                        onClick = { onSelectItem(item) },
                                    )
                                    if (idx < dayItems.lastIndex) {
                                        HorizontalDivider(
                                            color = VigilPalette.Hairline,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (hasMore && activeFilter == HistoryFilter.ALL) {
                    Surface(
                        onClick = { if (!isLoadingMore) onLoadMore() },
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isLoadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = VigilPalette.Volt,
                                )
                            } else {
                                Text(
                                    text = "Load older transactions",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletHistoryRow(
    item: WalletHistoryItem,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    onClick: () -> Unit,
) {
    val (badgeIconRes, badgeBg, badgeTint) = when (item.kind) {
        WalletTxKind.SWAP -> Triple(R.drawable.ic_swap, VigilPalette.Volt, VigilPalette.OnVolt)
        WalletTxKind.RECEIVE -> Triple(R.drawable.ic_arrow_down, VigilPalette.Safe, VigilPalette.Canvas)
        WalletTxKind.SEND -> Triple(R.drawable.ic_arrow_up, VigilPalette.SurfaceElevated, VigilPalette.InkPrimary)
        WalletTxKind.FAILED -> Triple(R.drawable.ic_risk_warning, VigilPalette.Danger, VigilPalette.InkPrimary)
        WalletTxKind.CONTRACT -> Triple(R.drawable.ic_check_circle, VigilPalette.SurfaceHigh, VigilPalette.Safe)
    }

    val amountText = when {
        item.kind == WalletTxKind.FAILED -> "Failed"
        abs(item.primaryDelta) > 0.0 -> {
            val sign = if (item.primaryDelta > 0) "+" else "-"
            "$sign${PriceFormatter.formatTokenQty(abs(item.primaryDelta))} ${item.primarySymbol}"
        }
        else -> item.status
    }
    val amountColor = when {
        item.kind == WalletTxKind.FAILED -> VigilPalette.Danger
        item.primaryDelta > 0 -> VigilPalette.Safe
        item.status == "Signed" -> VigilPalette.Safe
        else -> VigilPalette.InkPrimary
    }

    val subText = item.subtitle.ifBlank { PriceFormatter.formatLocalClock(item.blockTimeMs) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 40dp Squircle Token Logo + Directional Micro-Badge
        Box(modifier = Modifier.size(40.dp)) {
            VigilTokenAvatar(
                symbol = item.primarySymbol,
                imageUrl = item.primaryImageUrl,
                size = 40.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(badgeBg)
                    .border(1.5.dp, VigilPalette.SurfaceLow, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(badgeIconRes),
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(9.dp),
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                color = VigilPalette.InkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.15).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subText,
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = amountText,
                color = amountColor,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = VigilFonts.Display,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
            val secondaryLine = when {
                item.kind == WalletTxKind.SWAP && item.secondaryDelta != null && item.secondarySymbol != null ->
                    "-${PriceFormatter.formatTokenQty(abs(item.secondaryDelta))} ${item.secondarySymbol}"
                item.primaryUsdValue != null && item.primaryUsdValue >= 0.01 ->
                    PriceFormatter.formatDisplayPrice(item.primaryUsdValue, currency, usdToFiatRate)
                else -> PriceFormatter.formatLocalClock(item.blockTimeMs)
            }
            Text(
                text = secondaryLine,
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TransactionDetailSheet(
    tx: WalletHistoryItem,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    onCopy: (label: String, value: String) -> Unit,
    onSaveContact: ((String) -> Unit)? = null,
    onOpenExplorer: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val statusColor = when (tx.status) {
        "Confirmed", "Signed" -> VigilPalette.Safe
        "Failed" -> VigilPalette.Danger
        else -> VigilPalette.Caution
    }
    val dateText = remember(tx.blockTimeMs) {
        val dt = Instant.ofEpochMilli(tx.blockTimeMs).atZone(ZoneId.systemDefault())
        dt.format(DateTimeFormatter.ofPattern("MMM d, yyyy, HH:mm", Locale.US))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = VigilPalette.Canvas,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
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
                    text = tx.title,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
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

            // Hero Amount + Status Pill
            if (abs(tx.primaryDelta) > 0.0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val sign = if (tx.primaryDelta > 0) "+" else "-"
                    Text(
                        text = "$sign${PriceFormatter.formatTokenQty(abs(tx.primaryDelta))} ${tx.primarySymbol}",
                        color = if (tx.primaryDelta > 0) VigilPalette.Safe else VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                    )
                    if (tx.primaryUsdValue != null && tx.primaryUsdValue >= 0.01) {
                        Text(
                            text = "≈ ${PriceFormatter.formatDisplayPrice(tx.primaryUsdValue, currency, usdToFiatRate)}",
                            color = VigilPalette.InkSecondary,
                            fontSize = 14.sp,
                        )
                    }
                    if (tx.kind == WalletTxKind.SWAP && tx.secondaryDelta != null && tx.secondarySymbol != null) {
                        Text(
                            text = "Paid ${PriceFormatter.formatTokenQty(abs(tx.secondaryDelta))} ${tx.secondarySymbol}",
                            color = VigilPalette.InkMuted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            // Clean Borderless Tonal Metadata Ledger
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TxMetaRow(label = "Status", value = tx.status, valueColor = statusColor)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    TxMetaRow(label = "Time", value = dateText)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    TxMetaRow(
                        label = "Network",
                        value = if (tx.network.equals("devnet", ignoreCase = true)) "Solana Devnet" else "Solana Mainnet",
                    )
                    if (!tx.protocol.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(label = "Protocol", value = tx.protocol)
                    }
                    if (!tx.counterparty.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(
                            label = if (tx.kind == WalletTxKind.RECEIVE) "From" else "To",
                            value = PriceFormatter.shortAddress(tx.counterparty, 6, 6),
                            mono = true,
                            copyable = true,
                            onClick = { onCopy("Address", tx.counterparty) },
                        )
                    }
                    if (tx.feeSol > 0.0) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(label = "Network fee", value = "${String.format(Locale.US, "%.6f", tx.feeSol)} SOL")
                    }
                    if (!tx.memo.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(label = "Note", value = tx.memo)
                    }
                    if (tx.signature.isNotBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(
                            label = "Signature",
                            value = PriceFormatter.shortAddress(tx.signature, 8, 8),
                            mono = true,
                            copyable = true,
                            onClick = { onCopy("Signature", tx.signature) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .vigilPressable(scaleDown = 0.97f) {
                            val receiptText = buildString {
                                appendLine("VIGIL Solana Receipt")
                                appendLine("Action: ${tx.title}")
                                if (abs(tx.primaryDelta) > 0.0) {
                                    val s = if (tx.primaryDelta > 0) "+" else "-"
                                    appendLine("Amount: $s${PriceFormatter.formatTokenQty(abs(tx.primaryDelta))} ${tx.primarySymbol}")
                                }
                                appendLine("Status: ${tx.status}")
                                appendLine("Time: $dateText")
                                if (!tx.explorerUrl.isNullOrBlank()) append("Explorer: ${tx.explorerUrl}")
                                else if (tx.signature.isNotBlank()) append("Signature: ${tx.signature}")
                            }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, receiptText)
                            }
                            runCatching { ctx.startActivity(Intent.createChooser(share, "Share receipt")) }
                        },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_share),
                            contentDescription = null,
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(7.dp))
                        Text("Share receipt", color = VigilPalette.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                if (!tx.counterparty.isNullOrBlank() && onSaveContact != null) {
                    Surface(
                        shape = RoundedCornerShape(13.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .clip(RoundedCornerShape(13.dp))
                            .vigilPressable(scaleDown = 0.97f) {
                                onSaveContact(tx.counterparty)
                            },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_contacts),
                                contentDescription = null,
                                tint = VigilPalette.Volt,
                                modifier = Modifier.size(15.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("Save contact", color = VigilPalette.Volt, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }

            if (!tx.explorerUrl.isNullOrBlank()) {
                Button(
                    onClick = { onOpenExplorer(tx.explorerUrl) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_external),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("View on Solscan", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else if (tx.signature.isNotBlank()) {
                Button(
                    onClick = { onCopy("Signature", tx.signature) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.SurfaceMid,
                        contentColor = VigilPalette.InkPrimary,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Copy signature", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun TxMetaRow(
    label: String,
    value: String,
    valueColor: Color = VigilPalette.InkPrimary,
    mono: Boolean = false,
    copyable: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = VigilPalette.InkMuted, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = value,
                color = valueColor,
                fontFamily = if (mono) VigilFonts.Mono else VigilFonts.Body,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (copyable) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copy",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

private fun groupHistoryByDay(items: List<WalletHistoryItem>): List<Pair<String, List<WalletHistoryItem>>> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = today.minusDays(1)
    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    val map = LinkedHashMap<String, MutableList<WalletHistoryItem>>()
    items.forEach { item ->
        val date = Instant.ofEpochMilli(item.blockTimeMs).atZone(zone).toLocalDate()
        val key = when (date) {
            today -> "Today"
            yesterday -> "Yesterday"
            else -> date.format(fmt)
        }
        map.getOrPut(key) { mutableListOf() }.add(item)
    }
    return map.entries.map { it.key to it.value }
}

private fun receiptToHistoryItem(rec: ActivityReceipt): WalletHistoryItem {
    val upperType = rec.type.uppercase(Locale.US)
    val kind = when (upperType) {
        "SWAP" -> WalletTxKind.SWAP
        "PAY" -> WalletTxKind.SEND
        "RENT_CLAIM" -> if (rec.status.contains("Fail", ignoreCase = true)) WalletTxKind.FAILED else WalletTxKind.RECEIVE
        else -> if (rec.status.contains("Fail", ignoreCase = true)) WalletTxKind.FAILED else WalletTxKind.CONTRACT
    }
    val parsedDelta = if (upperType == "RENT_CLAIM") {
        rec.amountSummary
            .replace("+", "")
            .replace("SOL", "", ignoreCase = true)
            .trim()
            .toDoubleOrNull() ?: 0.0
    } else {
        0.0
    }
    return WalletHistoryItem(
        signature = rec.signatureBase58,
        blockTimeMs = rec.timestampMs,
        status = rec.status,
        kind = kind,
        title = rec.title,
        subtitle = rec.amountSummary.ifBlank { rec.subtitle },
        primarySymbol = "SOL",
        primaryMint = null,
        primaryImageUrl = null,
        primaryDelta = parsedDelta,
        primaryUsdValue = null,
        secondarySymbol = null,
        secondaryMint = null,
        secondaryDelta = null,
        counterparty = null,
        protocol = "VIGIL",
        feeSol = 0.0,
        memo = rec.subtitle.takeIf { it.isNotBlank() },
        network = rec.cluster,
        explorerUrl = rec.explorerUrl,
    )
}

@Composable
private fun ManageTokenAccountsFooter(
    state: VigilUiState,
    onOpenCleanup: (preferApprovals: Boolean) -> Unit,
) {
    val report = state.walletCleanupReport
    val emptyCount = report?.emptyAccounts?.size ?: 0
    val dustCount = report?.dustAccounts?.size ?: 0
    val approvalCount = report?.activeApprovals?.size ?: 0
    val preferApprovals = approvalCount > 0 && emptyCount == 0

    val statusText = when {
        report == null -> null
        approvalCount > 0 -> "$approvalCount ${if (approvalCount == 1) "approval" else "approvals"}"
        emptyCount > 0 -> "+${String.format(Locale.US, "%.4f", report.totalReclaimableSol)} SOL rent"
        dustCount > 0 -> "$dustCount dust"
        else -> null
    }
    val statusColor = when {
        approvalCount > 0 -> VigilPalette.Caution
        emptyCount > 0 -> VigilPalette.Safe
        else -> VigilPalette.InkMuted
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(VigilRadius.md))
            .vigilPressable(scaleDown = 0.985f) { onOpenCleanup(preferApprovals) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = VigilSpacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_sliders),
                    contentDescription = null,
                    tint = if (approvalCount > 0) VigilPalette.Caution else VigilPalette.InkSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = "Manage token accounts",
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (statusText != null) {
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontFamily = if (emptyCount > 0 && approvalCount == 0) VigilFonts.Mono else VigilFonts.Body,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
internal fun WalletLoadingSkeletonCard() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(56.dp))
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(52.dp))
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(52.dp))
        }
    }
}

@Composable
private fun DisconnectedWalletHero(
    walletAvailability: String,
    isBusy: Boolean,
    onConnect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VexMascot(
                mood = VexMood.CALM,
                size = 110.dp,
            )
            Text(
                text = "Connect your Solana wallet",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (walletAvailability == "NONE") {
                    "No Solana wallet app found yet. Install Solflare, Phantom, or Seed Vault to connect and sign."
                } else {
                    "Scan every token you hold, track on-chain history, and sign swaps directly from your phone."
                },
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onConnect,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.OnVolt,
                    )
                } else {
                    Text("Connect wallet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ConnectedSeekerPassHero(
    state: VigilUiState,
    onToggleHideBalances: () -> Unit,
    onOpenQr: () -> Unit,
    onOpenSwap: () -> Unit,
    onOpenSend: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    val wallet = state.walletAddress ?: return
    val solAmt = state.solBalanceCluster ?: 0.0
    val solValUsd = solAmt * state.market.solPriceUsd
    val totalUsd = state.ownWalletXray?.totalValueUsd?.takeIf { it > solValUsd } ?: solValUsd
    val (change24hUsd, change24hPct) = remember(state.ownWalletXray, solValUsd, state.market.solChange24h) {
        val own = state.ownWalletXray
        if (own != null && own.totalValueUsd >= 0.01) {
            own.change24hUsd to own.change24hPct
        } else if (solValUsd >= 0.01) {
            val pct = state.market.solChange24h.takeIf { it.isFinite() } ?: 0.0
            val denom = 1.0 + pct.coerceIn(-95.0, 5000.0) / 100.0
            val prev = if (denom > 0.01) solValUsd / denom else solValUsd
            (solValUsd - prev) to pct
        } else {
            0.0 to 0.0
        }
    }
    val isBalanceUnavailable = state.ownWalletXray == null &&
        state.solBalanceCluster == null &&
        (state.ownWalletError != null || !state.isOnline)
    val heroBalanceString = if (!state.hideBalances && isBalanceUnavailable) {
        "--"
    } else {
        PriceFormatter.formatDisplayPrice(
            usdPrice = totalUsd,
            currency = state.displayCurrency,
            usdToFiatRate = state.usdToDisplayRate,
            masked = state.hideBalances,
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF141210),
            border = BorderStroke(
                width = 0.9.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0x52FF6A2B),
                        Color(0x26F5F2EB),
                        Color(0x10FFFFFF),
                        Color(0x2AFF6A2B),
                    ),
                ),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp)),
            ) {
                // Machined dark carbon base texture (kept breathing, not crushed to flat black)
                Image(
                    painter = painterResource(R.drawable.card_seeker_pass_carbon),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.44f,
                    modifier = Modifier.matchParentSize(),
                )
                // Warm obsidian metallic sheen + subtle top-right ember specular glow
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0x52241C16),
                                    Color(0x7A12100E),
                                    Color(0xC00B0A09),
                                ),
                            ),
                        ),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0x29FF6A2B),
                                    Color(0x0AFF6A2B),
                                    Color.Transparent,
                                ),
                                center = Offset(920f, 60f),
                                radius = 720f,
                            ),
                        ),
                )
                // Subtle embossed VIGIL logo watermark anchored cleanly in the bottom-right corner
                Image(
                    painter = painterResource(R.drawable.ic_vigil_logo),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alpha = 0.13f,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 22.dp, y = 26.dp)
                        .size(164.dp)
                        .rotate(-10f),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            if (state.sgt.hasOnChainSgt) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_risk_verified),
                                    contentDescription = null,
                                    tint = VigilPalette.Safe,
                                    modifier = Modifier.size(16.dp),
                                )
                            } else {
                                Image(
                                    painter = painterResource(R.drawable.ic_vigil_logo),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            VigilSectionOverline(
                                text = if (state.sgt.hasOnChainSgt) "Seeker Genesis" else "VIGIL Wallet",
                                color = if (state.sgt.hasOnChainSgt) VigilPalette.Safe else VigilPalette.InkSecondary,
                            )
                        }

                        if (state.solanaCluster == "devnet") {
                            Text(
                                text = "DEVNET",
                                color = VigilPalette.Caution,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.4.sp,
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        val heroWholeSize = when {
                            heroBalanceString.length >= 14 -> 30.sp
                            heroBalanceString.length >= 11 -> 36.sp
                            else -> 44.sp
                        }
                        val heroDecimalSize = when {
                            heroBalanceString.length >= 14 -> 20.sp
                            heroBalanceString.length >= 11 -> 23.sp
                            else -> 27.sp
                        }
                        val dotIndex = if (
                            !state.hideBalances &&
                            !state.displayCurrency.zeroDecimal &&
                            heroBalanceString.contains('.')
                        ) {
                            heroBalanceString.lastIndexOf('.')
                        } else {
                            -1
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (dotIndex > 0) {
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(
                                            SpanStyle(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Display,
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = heroWholeSize,
                                                letterSpacing = (-1.4).sp,
                                                fontFeatureSettings = "tnum",
                                            ),
                                        ) {
                                            append(heroBalanceString.substring(0, dotIndex))
                                        }
                                        withStyle(
                                            SpanStyle(
                                                color = VigilPalette.InkSecondary,
                                                fontFamily = VigilFonts.Display,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = heroDecimalSize,
                                                letterSpacing = (-0.5).sp,
                                                fontFeatureSettings = "tnum",
                                            ),
                                        ) {
                                            append(heroBalanceString.substring(dotIndex))
                                        }
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            } else {
                                VigilAnimatedMetricText(
                                    text = heroBalanceString,
                                    style = TextStyle(
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = heroWholeSize,
                                        letterSpacing = (-1.2).sp,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = VigilPalette.InkPrimary,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            Surface(
                                shape = CircleShape,
                                color = VigilPalette.Canvas.copy(alpha = 0.62f),
                                modifier = Modifier
                                    .size(36.dp)
                                    .vigilPressable(scaleDown = 0.90f) { onToggleHideBalances() },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        painter = painterResource(
                                            if (state.hideBalances) R.drawable.ic_v_eye_off else R.drawable.ic_v_eye,
                                        ),
                                        contentDescription = if (state.hideBalances) "Show balances" else "Hide balances",
                                        tint = VigilPalette.InkSecondary,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                        if (totalUsd >= 0.01) {
                            Wallet24hChangeRow(
                                changeUsd = change24hUsd,
                                changePct = change24hPct,
                                currency = state.displayCurrency,
                                usdToFiatRate = state.usdToDisplayRate,
                                masked = state.hideBalances,
                            )
                        }
                        Text(
                            text = if (state.hideBalances) {
                                "${PriceFormatter.MASKED_SHORT} SOL"
                            } else {
                                state.solBalanceCluster?.let {
                                    "${String.format(Locale.US, "%.4f", it)} SOL"
                                } ?: if (isBalanceUnavailable) {
                                    "Offline"
                                } else {
                                    "Loading SOL balance..."
                                }
                            },
                            color = VigilPalette.InkSecondary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onCopyAddress(wallet) }
                            .padding(vertical = 4.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Text(
                            text = state.walletSkrDomain ?: PriceFormatter.shortAddress(wallet, 6, 6),
                            color = VigilPalette.InkSecondary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = "Copy address",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                }
            }
        }

        // 3 Clear Everyday Wallet Action Pills Directly Beneath Card (Receive | Swap | Send)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .vigilPressable(scaleDown = 0.96f, haptic = false) { onOpenQr() },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_qr),
                        contentDescription = null,
                        tint = VigilPalette.InkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Receive",
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.VoltContainer,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .vigilPressable(scaleDown = 0.96f, haptic = false) { onOpenSwap() },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap),
                        contentDescription = null,
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Swap",
                        color = VigilPalette.Volt,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .vigilPressable(scaleDown = 0.96f, haptic = false) { onOpenSend() },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_send),
                        contentDescription = null,
                        tint = VigilPalette.InkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Send",
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun Wallet24hChangeRow(
    changeUsd: Double,
    changePct: Double,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    masked: Boolean = false,
) {
    val isPos = changePct > 0.005 || (abs(changePct) <= 0.005 && changeUsd > 0.005)
    val isNeg = changePct < -0.005 || (abs(changePct) <= 0.005 && changeUsd < -0.005)
    val toneColor = when {
        isPos -> VigilPalette.Safe
        isNeg -> VigilPalette.Danger
        else -> VigilPalette.InkSecondary
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!masked) {
            val sign = if (changeUsd > 0.005) "+" else if (changeUsd < -0.005) "-" else ""
            val formattedDelta = PriceFormatter.formatDisplayPrice(abs(changeUsd), currency, usdToFiatRate)
            Text(
                text = "$sign$formattedDelta",
                color = toneColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Text(
            text = "(${PriceFormatter.formatSignedPct(changePct)})",
            color = toneColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "24h",
            color = VigilPalette.InkMuted,
            fontSize = 12.sp,
        )
    }
}

private const val WALLET_INITIAL_VISIBLE_TOKENS = 12

@Composable
internal fun WalletTokenSearchField(
    query: String,
    totalTokenCount: Int,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(VigilRadius.sm),
        color = VigilPalette.Canvas.copy(alpha = 0.65f),
        border = BorderStroke(0.75.dp, VigilPalette.Hairline),
        modifier = modifier
            .fillMaxWidth()
            .height(42.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = VigilPalette.InkMuted,
                modifier = Modifier.size(15.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search $totalTokenCount tokens by name, symbol, or mint",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        color = VigilPalette.InkPrimary,
                        fontSize = 13.sp,
                    ),
                    cursorBrush = SolidColor(VigilPalette.Volt),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .clickable { onQueryChange("") },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Clear token search",
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

private fun LazyListScope.walletOwnTokensLazyItems(
    xray: WalletXrayResult,
    protectedMints: Set<String>,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    hideBalances: Boolean,
    searchQuery: String,
    showAllTokens: Boolean,
    showQuarantine: Boolean,
    onSearchChange: (String) -> Unit,
    onToggleShowAll: () -> Unit,
    onToggleQuarantine: () -> Unit,
    onInspectHoldingMint: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    // STRICT $0 HONESTY: Never render "100 Holdings clear" on an empty wallet!
    if (xray.holdings.isEmpty() && xray.totalValueUsd < 0.01) {
        item(key = "own_wallet_empty") {
            Surface(
                shape = RoundedCornerShape(18.dp),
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
                    VexMascot(mood = VexMood.CALM, size = 84.dp)
                    Text(
                        text = "No tokens in this wallet yet",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Receive SOL or tokens to inspect liquidity, mint authority, and exit safety across your portfolio.",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (xray.network.equals("devnet", ignoreCase = true)) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Get Devnet test SOL in Settings",
                            color = VigilPalette.Volt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { onOpenSettings() }
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }
        return
    }

    val cleanHoldings = xray.holdings.filterNot { it.isSpamOrDust }
    val quarantined = xray.holdings.filter { it.isSpamOrDust }
    val totalCount = xray.holdings.size
    val cleanQuery = searchQuery.trim().lowercase(Locale.US)
    val isSearching = cleanQuery.isNotEmpty()
    val showSearchBar = totalCount >= 6 || isSearching

    val displayedClean = if (isSearching) {
        // When searching, search BOTH clean and quarantined tokens so nothing is hidden from the user
        xray.holdings.filter { h ->
            h.symbol.lowercase(Locale.US).contains(cleanQuery) ||
                h.name.lowercase(Locale.US).contains(cleanQuery) ||
                h.mint.lowercase(Locale.US).contains(cleanQuery)
        }
    } else if (showAllTokens || cleanHoldings.size <= WALLET_INITIAL_VISIBLE_TOKENS) {
        cleanHoldings
    } else {
        cleanHoldings.take(WALLET_INITIAL_VISIBLE_TOKENS)
    }

    val hasExpandToggle = !isSearching && cleanHoldings.size > WALLET_INITIAL_VISIBLE_TOKENS
    val hasQuarantineSection = !isSearching && quarantined.isNotEmpty()
    val hasBottomSection = displayedClean.isNotEmpty() || hasExpandToggle || hasQuarantineSection || isSearching

    // Seamless Card Top: Health Gauge + optional compact Search Bar
    item(key = "own_tokens_card_header") {
        Surface(
            shape = if (hasBottomSection) {
                RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 0.dp, bottomEnd = 0.dp)
            } else {
                RoundedCornerShape(18.dp)
            },
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (hasBottomSection) 12.dp else 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                VigilPortfolioHealthGauge(
                    healthScore = xray.portfolioHealthScore,
                    highRiskCount = xray.highRiskCount,
                    totalValueUsd = xray.totalValueUsd,
                    tokenCount = xray.tokenCount,
                    currency = currency,
                    usdToFiatRate = usdToFiatRate,
                    masked = hideBalances,
                )
                if (showSearchBar) {
                    WalletTokenSearchField(
                        query = searchQuery,
                        totalTokenCount = totalCount,
                        onQueryChange = onSearchChange,
                    )
                }
            }
        }
    }

    // Empty search state
    if (isSearching && displayedClean.isEmpty()) {
        item(key = "own_tokens_search_empty") {
            Surface(
                shape = RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Spacer(Modifier.height(4.dp))
                    VexMascot(mood = VexMood.CALM, size = 64.dp, interactive = false, showShadow = false)
                    Text(
                        text = "No tokens match \"$searchQuery\"",
                        color = VigilPalette.InkMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        return
    }

    // True LazyColumn-virtualized Token Rows (scales effortlessly to 150+ tokens at locked 60/120fps)
    if (displayedClean.isNotEmpty()) {
        val closesCardAtCleanEnd = !hasExpandToggle && !hasQuarantineSection
        itemsIndexed(
            items = displayedClean,
            key = { _, h -> "own_tok_${h.mint}" },
        ) { idx, h ->
            val isLastOverall = closesCardAtCleanEnd && idx == displayedClean.lastIndex
            Surface(
                shape = if (isLastOverall) {
                    RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                } else {
                    RectangleShape
                },
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 16.dp,
                            end = 16.dp,
                            bottom = if (isLastOverall) 6.dp else 0.dp,
                        ),
                ) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    HoldingRow(
                        holding = h,
                        isProtected = h.mint in protectedMints,
                        currency = currency,
                        usdToFiatRate = usdToFiatRate,
                        masked = hideBalances,
                        onClick = { onInspectHoldingMint(h.mint) },
                    )
                }
            }
        }
    }

    // Show all / Show top 12 toggle when wallet holds > 12 clean tokens
    if (hasExpandToggle) {
        val remainingCount = (cleanHoldings.size - WALLET_INITIAL_VISIBLE_TOKENS).coerceAtLeast(0)
        val closesAtToggle = !hasQuarantineSection
        item(key = "own_tokens_expand_toggle") {
            Surface(
                shape = if (closesAtToggle) {
                    RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                } else {
                    RectangleShape
                },
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleShowAll() }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (showAllTokens) {
                                "Show top $WALLET_INITIAL_VISIBLE_TOKENS"
                            } else {
                                "Show $remainingCount more tokens (${cleanHoldings.size} total)"
                            },
                            color = VigilPalette.Volt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }

    // Collapsed / Virtualized Spam & dust accordion
    if (hasQuarantineSection) {
        val closesAtHeader = !showQuarantine
        item(key = "own_tokens_quarantine_header") {
            Surface(
                shape = if (closesAtHeader) {
                    RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                } else {
                    RectangleShape
                },
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                ) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onToggleQuarantine() }
                            .padding(vertical = 13.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Spam & dust (${quarantined.size})",
                            color = VigilPalette.InkMuted,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_v_chevron_down),
                            contentDescription = if (showQuarantine) "Collapse spam" else "Expand spam",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(if (showQuarantine) 180f else 0f),
                        )
                    }
                }
            }
        }
        if (showQuarantine) {
            itemsIndexed(
                items = quarantined,
                key = { _, q -> "own_dust_${q.mint}" },
            ) { idx, q ->
                val isLastDust = idx == quarantined.lastIndex
                Surface(
                    shape = if (isLastDust) {
                        RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp)
                    } else {
                        RectangleShape
                    },
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 16.dp,
                                end = 16.dp,
                                bottom = if (isLastDust) 8.dp else 0.dp,
                            ),
                    ) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        HoldingRow(
                            holding = q,
                            currency = currency,
                            usdToFiatRate = usdToFiatRate,
                            masked = hideBalances,
                            onClick = { onInspectHoldingMint(q.mint) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun WalletProtectionResultCard(
    xray: WalletXrayResult,
    isOwnWallet: Boolean,
    protectedMints: Set<String> = emptySet(),
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    hideBalances: Boolean = false,
    onInspectHoldingMint: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val cleanHoldings = remember(xray.holdings) { xray.holdings.filterNot { it.isSpamOrDust } }
    val quarantined = remember(xray.holdings) { xray.holdings.filter { it.isSpamOrDust } }
    var showQuarantine by remember(xray.address) { mutableStateOf(false) }
    var tokenQuery by remember(xray.address) { mutableStateOf("") }
    var visibleLimit by remember(xray.address) { mutableStateOf(WALLET_INITIAL_VISIBLE_TOKENS) }

    val cleanQuery = tokenQuery.trim().lowercase(Locale.US)
    val isSearching = cleanQuery.isNotEmpty()
    val visibleClean = remember(xray.holdings, cleanHoldings, cleanQuery, visibleLimit) {
        if (cleanQuery.isNotEmpty()) {
            xray.holdings.filter { h ->
                h.symbol.lowercase(Locale.US).contains(cleanQuery) ||
                    h.name.lowercase(Locale.US).contains(cleanQuery) ||
                    h.mint.lowercase(Locale.US).contains(cleanQuery)
            }
        } else {
            cleanHoldings.take(visibleLimit)
        }
    }

    // STRICT $0 HONESTY: Never render "100 Holdings clear" on an empty wallet!
    if (xray.holdings.isEmpty() && xray.totalValueUsd < 0.01) {
        Surface(
            shape = RoundedCornerShape(18.dp),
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
                VexMascot(mood = VexMood.CALM, size = 84.dp)
                Text(
                    text = "No tokens in this wallet yet",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (isOwnWallet) {
                        "Receive SOL or tokens to inspect liquidity, mint authority, and exit safety across your portfolio."
                    } else {
                        "This address holds no active SPL tokens on ${xray.network}."
                    },
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    textAlign = TextAlign.Center,
                )
                if (isOwnWallet && xray.network.equals("devnet", ignoreCase = true)) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Get Devnet test SOL in Settings",
                        color = VigilPalette.Volt,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSettings() }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            VigilPortfolioHealthGauge(
                healthScore = xray.portfolioHealthScore,
                highRiskCount = xray.highRiskCount,
                totalValueUsd = xray.totalValueUsd,
                tokenCount = xray.tokenCount,
                currency = currency,
                usdToFiatRate = usdToFiatRate,
                masked = isOwnWallet && hideBalances,
            )

            if (!isOwnWallet && xray.totalValueUsd >= 0.01) {
                Wallet24hChangeRow(
                    changeUsd = xray.change24hUsd,
                    changePct = xray.change24hPct,
                    currency = currency,
                    usdToFiatRate = usdToFiatRate,
                )
            }

            if (xray.holdings.size >= 6 || isSearching) {
                WalletTokenSearchField(
                    query = tokenQuery,
                    totalTokenCount = xray.holdings.size,
                    onQueryChange = { tokenQuery = it },
                )
            }

            if (isSearching && visibleClean.isEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VexMascot(mood = VexMood.CALM, size = 56.dp, interactive = false, showShadow = false)
                    Text(
                        text = "No tokens match \"$tokenQuery\"",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.5.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            } else if (visibleClean.isNotEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Column {
                    visibleClean.forEachIndexed { idx, h ->
                        HoldingRow(
                            holding = h,
                            isProtected = h.mint in protectedMints,
                            currency = currency,
                            usdToFiatRate = usdToFiatRate,
                            masked = isOwnWallet && hideBalances,
                            onClick = { onInspectHoldingMint(h.mint) },
                        )
                        if (idx < visibleClean.lastIndex) {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        }
                    }
                    if (!isSearching && cleanHoldings.size > WALLET_INITIAL_VISIBLE_TOKENS) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        val remaining = (cleanHoldings.size - visibleLimit).coerceAtLeast(0)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    visibleLimit = if (remaining > 0) {
                                        (visibleLimit + 25).coerceAtMost(cleanHoldings.size)
                                    } else {
                                        WALLET_INITIAL_VISIBLE_TOKENS
                                    }
                                }
                                .padding(top = 12.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (remaining > 0) {
                                    "Show ${minOf(25, remaining)} more ($remaining remaining)"
                                } else {
                                    "Show top $WALLET_INITIAL_VISIBLE_TOKENS"
                                },
                                color = VigilPalette.Volt,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }

            if (!isSearching && quarantined.isNotEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showQuarantine = !showQuarantine }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Spam & dust (${quarantined.size})",
                        color = VigilPalette.InkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_v_chevron_down),
                        contentDescription = if (showQuarantine) "Collapse spam" else "Expand spam",
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(if (showQuarantine) 180f else 0f),
                    )
                }
                AnimatedVisibility(visible = showQuarantine) {
                    Column {
                        quarantined.take(30).forEachIndexed { idx, q ->
                            HoldingRow(
                                holding = q,
                                currency = currency,
                                usdToFiatRate = usdToFiatRate,
                                masked = isOwnWallet && hideBalances,
                                onClick = { onInspectHoldingMint(q.mint) },
                            )
                            if (idx < minOf(30, quarantined.size) - 1) {
                                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(
    holding: WalletHoldingXray,
    isProtected: Boolean = false,
    currency: DisplayCurrency = DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    masked: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatarWithSafety(
            symbol = holding.symbol,
            imageUrl = holding.imageUrl,
            riskLevel = holding.riskLevel,
            size = 40.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = holding.symbol,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.2).sp,
                    maxLines = 1,
                )
                if (isProtected) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_shield_check),
                            contentDescription = null,
                            tint = VigilPalette.Safe,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "Guarded",
                            color = VigilPalette.Safe,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
            val sub = when {
                holding.securityFlags.isNotEmpty() -> holding.securityFlags.take(2).joinToString(", ")
                masked -> "${PriceFormatter.MASKED_SHORT} ${holding.symbol}"
                else -> "${PriceFormatter.formatTokenQty(holding.balance)} ${holding.symbol}"
            }
            Text(
                text = sub,
                color = if (holding.securityFlags.isNotEmpty()) VigilPalette.Caution else VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = PriceFormatter.formatCompactDisplay(holding.valueUsd, currency, usdToFiatRate, masked = masked),
                color = VigilPalette.InkPrimary,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.5.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = (-0.3).sp,
                    fontFeatureSettings = "tnum",
                ),
            )
            val hasPct = holding.priceChange24h.isFinite() && abs(holding.priceChange24h) >= 0.01
            Text(
                text = if (hasPct) {
                    PriceFormatter.formatSignedPct(holding.priceChange24h)
                } else {
                    PriceFormatter.formatDisplayPrice(holding.priceUsd, currency, usdToFiatRate)
                },
                color = when {
                    !hasPct -> VigilPalette.InkMuted
                    holding.priceChange24h > 0.0 -> VigilPalette.Safe
                    else -> VigilPalette.Danger
                },
                fontSize = 12.sp,
                fontWeight = if (hasPct) FontWeight.Medium else FontWeight.Normal,
            )
        }
    }
}
