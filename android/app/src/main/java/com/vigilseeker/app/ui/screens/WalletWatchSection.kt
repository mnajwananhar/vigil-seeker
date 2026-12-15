package com.vigilseeker.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.vigilseeker.app.ui.components.VigilEditorialTabs
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.vigilPressable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SmartMoneyOverlapEngine
import com.vigilseeker.app.data.SmartMoneyOverlapSignal
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedSafetyVerdict
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSkeletonBox
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.WalletFlowBubbleSection
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

/**
 * Holdings-First External Wallet Watch:
 * - Shows every followed wallet's live Mainnet portfolio & top held tokens immediately
 *   with automatic loading/shimmer (zero manual "Tap to load" / "Reload" buttons, zero unused filter bars).
 * - Tapping any wallet card opens its full-screen WatchedWalletDetailScreen (all Tokens + Transactions).
 */
internal fun LazyListScope.walletWatchLazyItems(
    state: VigilUiState,
    onSelectWatchFilter: (String?) -> Unit,
    onOpenWalletDetail: (WatchedWallet) -> Unit,
    onEnsurePortfolioLoaded: (String) -> Unit,
    onOpenAddWallet: () -> Unit,
    onInspectMint: (String) -> Unit,
    onCopyBuyMint: (String) -> Unit,
) {
    val allWallets = state.watchedWallets
    if (allWallets.isEmpty()) {
        item(key = "wallet_watch_empty") {
            WalletWatchEmptyCard(onOpenAddWallet = onOpenAddWallet)
        }
        return
    }

    val activeFilterAddr = state.selectedWatchFilterAddress?.takeIf { filterAddr ->
        allWallets.any { it.address.equals(filterAddr, ignoreCase = true) }
    }
    val wallets = if (activeFilterAddr != null) {
        allWallets.filter { it.address.equals(activeFilterAddr, ignoreCase = true) }
    } else {
        allWallets
    }

    if (activeFilterAddr != null) {
        val filteredLabel = wallets.firstOrNull()?.label ?: PriceFormatter.shortAddress(activeFilterAddr, 4, 4)
        item(key = "wallet_watch_active_filter") {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = VigilPalette.VoltContainer,
                border = BorderStroke(0.75.dp, VigilPalette.Volt.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Showing $filteredLabel only",
                        color = VigilPalette.InkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Show all",
                        color = VigilPalette.Volt,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSelectWatchFilter(null) }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }

    // Smart Money Overlap: surfaces non-stablecoin, liquid, non-spam tokens held or bought by 2+ watched wallets
    if (activeFilterAddr == null && allWallets.size >= 2) {
        val overlapSignals = SmartMoneyOverlapEngine.compute(
            watchedWallets = allWallets,
            portfolios = state.watchedWalletPortfolios,
            watchEvents = state.walletWatchEvents,
        )
        if (overlapSignals.isNotEmpty()) {
            item(key = "wallet_watch_overlap") {
                SmartMoneyOverlapCard(
                    signals = overlapSignals,
                    currency = state.displayCurrency,
                    usdToFiatRate = state.usdToDisplayRate,
                    onInspectMint = onInspectMint,
                    onQuickSwapMint = onCopyBuyMint,
                )
            }
        }
    }

    items(
        items = wallets,
        key = { w -> "watch_portfolio_${w.id}" },
    ) { wallet ->
        val portfolio = state.watchedWalletPortfolios[wallet.address]
        val portfolioError = state.watchedPortfolioErrors[wallet.address]
        val isLoadingPortfolio = wallet.address in state.loadingWatchedPortfolios
        val recentEventCount = state.walletWatchEvents.count {
            it.walletAddress.equals(wallet.address, ignoreCase = true)
        }
        WatchedWalletPortfolioCard(
            wallet = wallet,
            portfolio = portfolio,
            isLoadingPortfolio = isLoadingPortfolio,
            portfolioError = portfolioError,
            recentSwapCount = recentEventCount,
            currency = state.displayCurrency,
            usdToFiatRate = state.usdToDisplayRate,
            onEnsureLoaded = { onEnsurePortfolioLoaded(wallet.address) },
            onOpenDetail = { onOpenWalletDetail(wallet) },
            onInspectMint = onInspectMint,
        )
    }

    // Enriched recent swap callouts appear below the live portfolios when available
    val recentEvents = if (activeFilterAddr != null) {
        state.walletWatchEvents.filter { it.walletAddress.equals(activeFilterAddr, ignoreCase = true) }
    } else {
        state.walletWatchEvents
    }
    if (recentEvents.isNotEmpty()) {
        item(key = "wallet_watch_recent_swaps_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp, start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Recent DEX swaps",
                    color = VigilPalette.InkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${recentEvents.size} latest",
                    color = VigilPalette.InkMuted,
                    fontSize = 11.5.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }

        items(
            items = recentEvents.take(8),
            key = { ev -> "watch_ev_${ev.id}" },
        ) { ev ->
            WatchedWalletEventCard(
                event = ev,
                currency = state.displayCurrency,
                usdToFiatRate = state.usdToDisplayRate,
                isWalletFiltered = false,
                onToggleWalletFilter = { addr ->
                    wallets.firstOrNull { it.address.equals(addr, ignoreCase = true) }
                        ?.let { onOpenWalletDetail(it) }
                },
                onInspectMint = onInspectMint,
                onCopyBuyMint = onCopyBuyMint,
            )
        }
    }
}

@Composable
private fun WatchedWalletPortfolioCard(
    wallet: WatchedWallet,
    portfolio: WalletXrayResult?,
    isLoadingPortfolio: Boolean,
    portfolioError: String?,
    recentSwapCount: Int,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onEnsureLoaded: () -> Unit,
    onOpenDetail: () -> Unit,
    onInspectMint: (String) -> Unit,
) {
    val ctx = LocalContext.current
    LaunchedEffect(wallet.address) {
        if (portfolio == null && !isLoadingPortfolio && portfolioError == null) {
            onEnsureLoaded()
        }
    }
    val visibleHoldings = remember(portfolio) {
        portfolio?.holdings
            .orEmpty()
            .filter { !it.isSpamOrDust && it.balance > 0.0 }
            .sortedByDescending { it.valueUsd }
    }
    val previewHoldings = remember(visibleHoldings) { visibleHoldings.take(4) }
    val hiddenMoreCount = (visibleHoldings.size - previewHoldings.size).coerceAtLeast(0)

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(0.75.dp, VigilPalette.Hairline),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Top Header: Wallet Label + Address left, Live Total Portfolio Value + 24h % right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable {
                        HapticEngine.pulseTick(ctx)
                        onOpenDetail()
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(VigilPalette.VoltContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = wallet.label.take(2).uppercase(Locale.US),
                            color = VigilPalette.Volt,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = wallet.label,
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (wallet.notifyEnabled) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_bell_ping),
                                    contentDescription = "Notifications enabled",
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        Text(
                            text = wallet.skrDomain ?: PriceFormatter.shortAddress(wallet.address, 6, 4),
                            color = VigilPalette.InkMuted,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                if (portfolio != null) {
                    val deltaPos = portfolio.change24hPct >= 0.0
                    val deltaColor = if (deltaPos) VigilPalette.Safe else VigilPalette.Danger
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = PriceFormatter.formatDisplayPrice(
                                portfolio.totalValueUsd,
                                currency,
                                usdToFiatRate,
                            ),
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                        Text(
                            text = PriceFormatter.formatSignedPct(portfolio.change24hPct),
                            color = deltaColor,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                } else if (portfolioError != null && !isLoadingPortfolio) {
                    Text(
                        text = "Offline",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        VigilSkeletonBox(modifier = Modifier.width(72.dp).height(16.dp), shape = RoundedCornerShape(6.dp))
                        VigilSkeletonBox(modifier = Modifier.width(44.dp).height(12.dp), shape = RoundedCornerShape(6.dp))
                    }
                }
            }

            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

            // Live Held Tokens Preview (shimmer while loading, honest offline Vex on error, Vex calm only if verified 0 tokens)
            when {
                portfolio == null && portfolioError != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VexMascot(mood = VexMood.OFFLINE, size = 56.dp, interactive = false, showShadow = false)
                        Text(
                            text = portfolioError,
                            color = VigilPalette.InkMuted,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                portfolio == null -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(3) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VigilSkeletonBox(modifier = Modifier.size(32.dp), shape = CircleShape)
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        VigilSkeletonBox(modifier = Modifier.width(64.dp).height(13.dp), shape = RoundedCornerShape(5.dp))
                                        VigilSkeletonBox(modifier = Modifier.width(92.dp).height(11.dp), shape = RoundedCornerShape(5.dp))
                                    }
                                }
                                VigilSkeletonBox(modifier = Modifier.width(56.dp).height(14.dp), shape = RoundedCornerShape(5.dp))
                            }
                        }
                    }
                }

                previewHoldings.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VexMascot(mood = VexMood.CALM, size = 56.dp, interactive = false, showShadow = false)
                        Text(
                            text = "No active tokens on Solana Mainnet",
                            color = VigilPalette.InkMuted,
                            fontSize = 12.5.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        previewHoldings.forEach { holding ->
                            WatchedHoldingPreviewRow(
                                holding = holding,
                                currency = currency,
                                usdToFiatRate = usdToFiatRate,
                                onClick = {
                                    if (!holding.isNativeSol) {
                                        onInspectMint(holding.mint)
                                    } else {
                                        onOpenDetail()
                                    }
                                },
                            )
                        }
                    }
                }
            }

            // Footer Action Strip: Opens full WatchedWalletDetailScreen (all tokens + full transactions)
            Surface(
                onClick = {
                    HapticEngine.pulseTick(ctx)
                    onOpenDetail()
                },
                shape = RoundedCornerShape(12.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val footerLabel = buildString {
                        if (hiddenMoreCount > 0) {
                            append("+$hiddenMoreCount more tokens and transactions")
                        } else if (recentSwapCount > 0) {
                            append("View all tokens and $recentSwapCount recent swaps")
                        } else {
                            append("View all tokens and transactions")
                        }
                    }
                    Text(
                        text = footerLabel,
                        color = VigilPalette.InkPrimary,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = "Open wallet details",
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchedHoldingPreviewRow(
    holding: WalletHoldingXray,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onClick: () -> Unit,
) {
    val ctx = LocalContext.current
    val chPos = holding.priceChange24h >= 0.0
    val chColor = if (chPos) VigilPalette.Safe else VigilPalette.Danger
    val isRisky = holding.riskLevel == RiskLevel.HIGH || holding.riskLevel == RiskLevel.CRITICAL

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable {
                HapticEngine.pulseTick(ctx)
                onClick()
            }
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VigilTokenAvatar(
                symbol = holding.symbol,
                imageUrl = holding.imageUrl,
                size = 34.dp,
                shape = CircleShape,
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = holding.symbol.uppercase(Locale.US),
                        color = VigilPalette.InkPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isRisky) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_risk_warning),
                                contentDescription = null,
                                tint = VigilPalette.Danger,
                                modifier = Modifier.size(11.dp),
                            )
                            Text(
                                text = "Risky",
                                color = VigilPalette.Danger,
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Text(
                    text = "${formatCompactWatchQty(holding.balance)} ${holding.symbol.uppercase(Locale.US)}",
                    color = VigilPalette.InkMuted,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            Text(
                text = PriceFormatter.formatDisplayPrice(holding.valueUsd, currency, usdToFiatRate),
                color = VigilPalette.InkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            if (holding.priceChange24h != 0.0) {
                Text(
                    text = PriceFormatter.formatSignedPct(holding.priceChange24h),
                    color = chColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

/**
 * Full-Screen Watched Wallet Detail (Tokens + Transactions):
 * Lets users inspect every single token held by a followed wallet AND browse its complete
 * on-chain transaction history (enriched DEX swaps + full archival Solana Mainnet history).
 */
@Composable
fun WatchedWalletDetailScreen(
    state: VigilUiState,
    onBack: () -> Unit,
    onEditWallet: (WatchedWallet) -> Unit,
    onToggleNotify: (String) -> Unit,
    onRefreshPortfolio: (String) -> Unit,
    onRefreshHistory: (String) -> Unit,
    onLoadMoreHistory: (String) -> Unit,
    onInspectMint: (String) -> Unit,
    onCopyBuyMint: (String) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onLoadFlowMap: (address: String, network: String, force: Boolean) -> Unit,
    onExpandFlowNode: (rootAddress: String, nodeAddress: String, network: String) -> Unit = { _, _, _ -> },
    onOpenFullScreenFlow: (address: String, network: String, title: String?) -> Unit = { _, _, _ -> },
    onWatchAddress: (address: String, label: String?) -> Unit,
    isAddressWatched: (String) -> Boolean,
) {
    val ctx = LocalContext.current
    val address = state.activeWatchedWalletDetailAddress.orEmpty()
    val wallet = remember(state.watchedWallets, address) {
        state.watchedWallets.firstOrNull { it.address.equals(address, ignoreCase = true) }
    }
    val portfolio = state.watchedWalletPortfolios[address]
    val portfolioError = state.watchedPortfolioErrors[address]
    val isLoadingPortfolio = address in state.loadingWatchedPortfolios
    val walletSwaps = remember(state.walletWatchEvents, address) {
        state.walletWatchEvents.filter { it.walletAddress.equals(address, ignoreCase = true) }
    }

    var activeTabIndex by remember(address) { mutableIntStateOf(0) } // 0 = Tokens, 1 = Flow Map, 2 = Transactions
    var showDust by remember(address) { mutableStateOf(false) }
    var historyFilter by remember(address) { mutableStateOf(HistoryFilter.ALL) }
    var selectedTxDetail by remember { mutableStateOf<WalletHistoryItem?>(null) }

    val cleanHoldings = remember(portfolio) {
        portfolio?.holdings.orEmpty().filter { !it.isSpamOrDust && it.balance > 0.0 }.sortedByDescending { it.valueUsd }
    }
    val dustHoldings = remember(portfolio) {
        portfolio?.holdings.orEmpty().filter { it.isSpamOrDust && it.balance > 0.0 }.sortedByDescending { it.valueUsd }
    }

    LaunchedEffect(address) {
        if (address.isNotBlank() && portfolio == null && !isLoadingPortfolio && portfolioError == null) {
            onRefreshPortfolio(address)
        }
    }

    VigilAmbientSurface {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "watched_detail_header") {
                VigilSubScreenHeader(
                    title = wallet?.label ?: PriceFormatter.shortAddress(address, 5, 4),
                    subtitle = wallet?.skrDomain ?: PriceFormatter.shortAddress(address, 6, 6),
                    onBack = onBack,
                    trailing = {
                        if (wallet != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        onToggleNotify(wallet.id)
                                    },
                                    shape = CircleShape,
                                    color = if (wallet.notifyEnabled) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_bell_ping),
                                            contentDescription = "Toggle notifications",
                                            tint = if (wallet.notifyEnabled) VigilPalette.Volt else VigilPalette.InkMuted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        onEditWallet(wallet)
                                    },
                                    shape = CircleShape,
                                    color = VigilPalette.SurfaceLow,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_settings),
                                            contentDescription = "Edit watched wallet",
                                            tint = VigilPalette.InkSecondary,
                                            modifier = Modifier.size(17.dp),
                                        )
                                    }
                                }
                            }
                        }
                    },
                )
            }

            // Hero Portfolio Card
            item(key = "watched_detail_hero") {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.lg),
                    color = VigilPalette.SurfaceLow,
                    border = BorderStroke(0.75.dp, VigilPalette.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "SOLANA MAINNET PORTFOLIO",
                                color = VigilPalette.InkMuted,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                            )
                            Surface(
                                onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("Solana address", address))
                                    HapticEngine.pulseConfirm(ctx)
                                    onCopyFeedback("Wallet address copied")
                                },
                                shape = RoundedCornerShape(8.dp),
                                color = VigilPalette.SurfaceMid,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = PriceFormatter.shortAddress(address, 4, 4),
                                        color = VigilPalette.InkSecondary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 11.sp,
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_copy),
                                        contentDescription = "Copy address",
                                        tint = VigilPalette.InkMuted,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            }
                        }

                        if (portfolio != null) {
                            val pos = portfolio.change24hPct >= 0.0
                            val deltaColor = if (pos) VigilPalette.Safe else VigilPalette.Danger
                            Text(
                                text = PriceFormatter.formatDisplayPrice(
                                    portfolio.totalValueUsd,
                                    state.displayCurrency,
                                    state.usdToDisplayRate,
                                ),
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 30.sp,
                                letterSpacing = (-0.8).sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = "${PriceFormatter.formatSignedPct(portfolio.change24hPct)} (24h)",
                                    color = deltaColor,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                Text(
                                    text = "${cleanHoldings.size} tokens",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Medium,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                if (portfolio.highRiskCount > 0) {
                                    Text(
                                        text = "${portfolio.highRiskCount} risky",
                                        color = VigilPalette.Danger,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        } else if (portfolioError != null) {
                            Text(
                                text = "Portfolio unavailable",
                                color = VigilPalette.InkSecondary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp,
                            )
                            Text(
                                text = portfolioError,
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else {
                            VigilSkeletonBox(modifier = Modifier.width(160.dp).height(32.dp), shape = RoundedCornerShape(8.dp))
                            VigilSkeletonBox(modifier = Modifier.width(120.dp).height(20.dp), shape = RoundedCornerShape(6.dp))
                        }
                    }
                }
            }

            // Editorial Tabs: Tokens | Flow Map | Transactions
            item(key = "watched_detail_tabs") {
                val txCount = state.watchedDetailHistory.size
                VigilEditorialTabs(
                    tabs = listOf(
                        if (cleanHoldings.isNotEmpty()) "Tokens (${cleanHoldings.size})" else "Tokens",
                        "Flow Map",
                        if (txCount > 0) "Transactions ($txCount)" else "Transactions",
                    ),
                    selectedIndex = activeTabIndex,
                    onSelect = { idx ->
                        activeTabIndex = idx
                        if (idx == 2 && state.watchedDetailHistory.isEmpty() && !state.isLoadingWatchedDetailHistory) {
                            onRefreshHistory(address)
                        }
                    },
                    scrollable = true,
                )
            }

            if (activeTabIndex == 0) {
                when {
                    portfolio == null && portfolioError != null -> {
                        item(key = "detail_tokens_error") {
                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VexMascot(mood = VexMood.OFFLINE, size = 84.dp)
                                    Text(
                                        text = "Connection issue",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                    )
                                    Text(
                                        text = portfolioError,
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    portfolio == null -> {
                        items(4, key = { "detail_tok_skel_$it" }) {
                            WalletWatchSkeletonCard()
                        }
                    }

                    cleanHoldings.isEmpty() && dustHoldings.isEmpty() -> {
                        item(key = "detail_tokens_empty") {
                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    VexMascot(mood = VexMood.CALM, size = 84.dp)
                                    Text(
                                        text = "No token balances found",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                    )
                                    Text(
                                        text = "This wallet currently holds 0 SPL tokens on Solana Mainnet.",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.5.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        item(key = "detail_tokens_card") {
                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    cleanHoldings.forEachIndexed { idx, holding ->
                                        if (idx > 0) {
                                            HorizontalDivider(
                                                color = VigilPalette.Hairline,
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                            )
                                        }
                                        WatchedDetailTokenRow(
                                            holding = holding,
                                            currency = state.displayCurrency,
                                            usdToFiatRate = state.usdToDisplayRate,
                                            onInspect = {
                                                if (!holding.isNativeSol) {
                                                    onInspectMint(holding.mint)
                                                }
                                            },
                                        )
                                    }
                                }
                            }
                        }

                        if (dustHoldings.isNotEmpty()) {
                            item(key = "detail_dust_toggle") {
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        showDust = !showDust
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = VigilPalette.SurfaceLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = if (showDust) "Hide low-value / unpriced tokens (${dustHoldings.size})" else "Show low-value / unpriced tokens (${dustHoldings.size})",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Icon(
                                            painter = painterResource(
                                                if (showDust) R.drawable.ic_v_chevron_down else R.drawable.ic_chevron_right,
                                            ),
                                            contentDescription = null,
                                            tint = VigilPalette.InkMuted,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }

                            if (showDust) {
                                item(key = "detail_dust_list") {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.md),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            dustHoldings.forEachIndexed { idx, holding ->
                                                if (idx > 0) {
                                                    HorizontalDivider(
                                                        color = VigilPalette.Hairline,
                                                        thickness = 0.5.dp,
                                                        modifier = Modifier.padding(horizontal = 14.dp),
                                                    )
                                                }
                                                WatchedDetailTokenRow(
                                                    holding = holding,
                                                    currency = state.displayCurrency,
                                                    usdToFiatRate = state.usdToDisplayRate,
                                                    onInspect = {
                                                        if (!holding.isNativeSol) {
                                                            onInspectMint(holding.mint)
                                                        }
                                                    },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (activeTabIndex == 1) {
                item(key = "detail_flow_map") {
                    WalletFlowBubbleSection(
                        rootAddress = address,
                        network = "mainnet",
                        flowMaps = state.walletFlowMaps,
                        loadingKeys = state.loadingWalletFlowKeys,
                        expandingNodeKeys = state.expandingWalletFlowNodes,
                        errors = state.walletFlowErrors,
                        displayCurrency = state.displayCurrency,
                        usdToDisplayRate = state.usdToDisplayRate,
                        isAddressWatched = isAddressWatched,
                        onLoadFlowMap = onLoadFlowMap,
                        onExpandFlowNode = onExpandFlowNode,
                        onWatchWallet = onWatchAddress,
                        onOpenFullScreen = { addr, net, title ->
                            onOpenFullScreenFlow(addr, net, wallet?.label ?: title)
                        },
                    )
                }
            } else {
                // Transactions Tab: Enriched DEX swap alerts + Full archival Solana Mainnet history
                if (walletSwaps.isNotEmpty()) {
                    item(key = "detail_enriched_swaps_label") {
                        Text(
                            text = "Highlighted DEX swaps (${walletSwaps.size})",
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                    items(
                        items = walletSwaps.take(5),
                        key = { ev -> "detail_swap_${ev.id}" },
                    ) { ev ->
                        WatchedWalletEventCard(
                            event = ev,
                            currency = state.displayCurrency,
                            usdToFiatRate = state.usdToDisplayRate,
                            isWalletFiltered = true,
                            onToggleWalletFilter = {},
                            onInspectMint = onInspectMint,
                            onCopyBuyMint = onCopyBuyMint,
                        )
                    }
                }

                item(key = "detail_archival_history") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "On-chain transaction history",
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        WalletHistoryFeedSection(
                            items = state.watchedDetailHistory,
                            activeFilter = historyFilter,
                            onSelectFilter = {
                                HapticEngine.pulseTick(ctx)
                                historyFilter = it
                            },
                            isLoading = state.isLoadingWatchedDetailHistory && state.watchedDetailHistory.isEmpty(),
                            isLoadingMore = state.isLoadingMoreWatchedDetailHistory,
                            hasMore = state.watchedDetailHistoryHasMore,
                            error = state.watchedDetailHistoryError,
                            emptyBody = "No on-chain transactions found for this wallet on Solana Mainnet.",
                            onRefresh = { onRefreshHistory(address) },
                            onLoadMore = { onLoadMoreHistory(address) },
                            onSelectItem = { item -> selectedTxDetail = item },
                            currency = state.displayCurrency,
                            usdToFiatRate = state.usdToDisplayRate,
                        )
                    }
                }
            }
        }
    }

    selectedTxDetail?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            currency = state.displayCurrency,
            usdToFiatRate = state.usdToDisplayRate,
            onCopy = { label, value ->
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.setPrimaryClip(ClipData.newPlainText(label, value))
                HapticEngine.pulseConfirm(ctx)
                onCopyFeedback("$label copied")
            },
            onOpenExplorer = { url ->
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            },
            onDismiss = { selectedTxDetail = null },
        )
    }
}

@Composable
private fun WatchedDetailTokenRow(
    holding: WalletHoldingXray,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onInspect: () -> Unit,
) {
    val ctx = LocalContext.current
    val chPos = holding.priceChange24h >= 0.0
    val chColor = if (chPos) VigilPalette.Safe else VigilPalette.Danger
    val (riskLabel, riskFg) = when (holding.riskLevel) {
        RiskLevel.LOW -> "Clear" to VigilPalette.Safe
        RiskLevel.MODERATE -> "Caution" to VigilPalette.Caution
        RiskLevel.HIGH, RiskLevel.CRITICAL -> "Risky" to VigilPalette.Danger
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = !holding.isNativeSol) {
                HapticEngine.pulseTick(ctx)
                onInspect()
            }
            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                shape = CircleShape,
            )
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = holding.symbol.uppercase(Locale.US),
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!holding.isNativeSol && holding.riskLevel != RiskLevel.LOW) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_risk_warning),
                                contentDescription = null,
                                tint = riskFg,
                                modifier = Modifier.size(12.dp),
                            )
                            Text(
                                text = riskLabel,
                                color = riskFg,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
                Text(
                    text = "${formatCompactWatchQty(holding.balance)} ${holding.symbol.uppercase(Locale.US)}",
                    color = VigilPalette.InkMuted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = PriceFormatter.formatDisplayPrice(holding.valueUsd, currency, usdToFiatRate),
                color = VigilPalette.InkPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            if (holding.priceChange24h != 0.0) {
                Text(
                    text = PriceFormatter.formatSignedPct(holding.priceChange24h),
                    color = chColor,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            } else if (holding.priceUsd > 0.0) {
                Text(
                    text = PriceFormatter.formatDisplayPrice(holding.priceUsd, currency, usdToFiatRate),
                    color = VigilPalette.InkMuted,
                    fontSize = 11.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
            }
        }
    }
}

@Composable
private fun SmartMoneyOverlapCard(
    signals: List<SmartMoneyOverlapSignal>,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    onInspectMint: (String) -> Unit,
    onQuickSwapMint: (String) -> Unit,
) {
    val ctx = LocalContext.current
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        border = BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.42f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                VexMascot(
                    mood = VexMood.SAFE,
                    size = 30.dp,
                    interactive = false,
                    showShadow = false,
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Smart Money Overlap",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                    )
                    Text(
                        text = "Shared non-stablecoin positions across watched wallets",
                        color = VigilPalette.InkMuted,
                        fontSize = 11.5.sp,
                    )
                }
            }

            signals.forEachIndexed { idx, sig ->
                if (idx > 0) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                }
                val walletCount = sig.holdingWalletLabels.size
                val namesText = sig.holdingWalletLabels.take(3).joinToString(", ") +
                    if (sig.holdingWalletLabels.size > 3) " +${sig.holdingWalletLabels.size - 3}" else ""
                val deltaColor = if (sig.priceChange24h >= 0.0) VigilPalette.Safe else VigilPalette.Danger
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            HapticEngine.pulseTick(ctx)
                            onInspectMint(sig.mint)
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        VigilTokenAvatar(
                            symbol = sig.symbol,
                            imageUrl = sig.imageUrl,
                            size = 36.dp,
                            shape = RoundedCornerShape(10.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = sig.symbol,
                                    color = VigilPalette.InkPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "$walletCount/${sig.totalWatchedCount} wallets",
                                    color = VigilPalette.Volt,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                if (sig.isRecentAccumulation) {
                                    Text(
                                        text = "Bought",
                                        color = VigilPalette.Safe,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Text(
                                text = namesText,
                                color = VigilPalette.InkSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Spacer(Modifier.width(8.dp))

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (sig.combinedValueUsd > 0.0) {
                            Text(
                                text = PriceFormatter.formatCompactDisplay(sig.combinedValueUsd, currency, usdToFiatRate),
                                color = VigilPalette.InkPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (sig.priceChange24h != 0.0) {
                            Text(
                                text = PriceFormatter.formatSignedPct(sig.priceChange24h),
                                color = deltaColor,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }

                    if (sig.riskLevel != RiskLevel.HIGH && sig.riskLevel != RiskLevel.CRITICAL) {
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                onQuickSwapMint(sig.mint)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = VigilPalette.Volt,
                        ) {
                            Text(
                                text = "Swap",
                                color = VigilPalette.OnVolt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletWatchEmptyCard(
    onOpenAddWallet: () -> Unit,
) {
    val ctx = LocalContext.current
    Surface(
        shape = RoundedCornerShape(VigilRadius.lg),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VexMascot(
                mood = VexMood.CALM,
                size = 108.dp,
            )

            Text(
                text = "Follow smart wallets",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                textAlign = TextAlign.Center,
            )

            Text(
                text = "Add any number of external Solana wallets or .skr domains to track live DEX swaps with automatic CoinGecko liquidity and honeypot checks.",
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                textAlign = TextAlign.Center,
            )

            Spacer(Modifier.height(2.dp))

            Button(
                onClick = {
                    HapticEngine.pulseTick(ctx)
                    onOpenAddWallet()
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Text("Watch a wallet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Dedicated full-screen directory for managing and filtering 1 to 100+ external watched wallets.
 * Replaces the old ModalBottomSheet popup so vertical LazyColumn scrolling never collides with
 * bottom-sheet drag gestures.
 */
@Composable
fun WatchedWalletsScreen(
    wallets: List<WatchedWallet>,
    selectedAddress: String?,
    onSelectFilterAddress: (String?) -> Unit,
    onOpenAddWallet: () -> Unit,
    onEditWallet: (WatchedWallet) -> Unit,
    onToggleNotify: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var directoryQuery by remember { mutableStateOf("") }
    var filterTabIndex by remember { mutableStateOf(0) }

    val cleanQuery = directoryQuery.trim().lowercase(Locale.US)
    val matchedWallets = remember(wallets, cleanQuery, filterTabIndex) {
        wallets
            .filter { w ->
                when (filterTabIndex) {
                    1 -> w.notifyEnabled
                    2 -> !w.notifyEnabled
                    else -> true
                }
            }
            .filter { w ->
                if (cleanQuery.isEmpty()) {
                    true
                } else {
                    w.label.lowercase(Locale.US).contains(cleanQuery) ||
                        w.address.lowercase(Locale.US).contains(cleanQuery) ||
                        (w.skrDomain?.lowercase(Locale.US)?.contains(cleanQuery) == true)
                }
            }
    }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            VigilSubScreenHeader(
                title = "Watched wallets (${wallets.size})",
                subtitle = "Tap a wallet to filter feed, or manage notifications",
                onBack = onDismiss,
                trailing = {
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.sm),
                        color = VigilPalette.Volt,
                        modifier = Modifier
                            .height(44.dp)
                            .vigilPressable(scaleDown = 0.95f) {
                                onOpenAddWallet()
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_plus),
                                contentDescription = null,
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Add",
                                color = VigilPalette.OnVolt,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                },
            )

            Surface(
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                        if (directoryQuery.isEmpty()) {
                            Text(
                                text = "Search ${wallets.size} wallets by name or address",
                                color = VigilPalette.InkMuted,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = directoryQuery,
                            onValueChange = { directoryQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(
                                color = VigilPalette.InkPrimary,
                                fontSize = 13.5.sp,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (directoryQuery.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .clickable { directoryQuery = "" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Clear search",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }

            if (wallets.size >= 2) {
                val notifyCount = wallets.count { it.notifyEnabled }
                val mutedCount = wallets.size - notifyCount
                VigilEditorialTabs(
                    tabs = listOf(
                        "All (${wallets.size})",
                        "Push on ($notifyCount)",
                        "Feed only ($mutedCount)",
                    ),
                    selectedIndex = filterTabIndex,
                    onSelect = { filterTabIndex = it },
                    scrollable = true,
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (matchedWallets.isEmpty()) {
                    item(key = "watched_wallets_no_match") {
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                VexMascot(mood = VexMood.CALM, size = 84.dp)
                                Text(
                                    text = if (wallets.isEmpty()) {
                                        "No external wallets followed yet"
                                    } else {
                                        "No watched wallets match that filter"
                                    },
                                    color = VigilPalette.InkMuted,
                                    fontSize = 13.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = matchedWallets,
                        key = { _, w -> "dir_watch_${w.id}" },
                    ) { _, w ->
                        val isSelected = selectedAddress?.equals(w.address, ignoreCase = true) == true
                        val ruleSummary = buildString {
                            append(w.mode.label)
                            if (w.minUsd > 0.0) {
                                append(", ${PriceFormatter.formatCompactUsd(w.minUsd)}+")
                            }
                            append(if (w.notifyEnabled) ", Push alerts on" else ", Feed only")
                        }

                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = if (isSelected) VigilPalette.SurfaceMid else VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(if (w.active) 1f else 0.58f),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        onSelectFilterAddress(w.address)
                                    }
                                    .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = w.label,
                                            color = if (isSelected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = PriceFormatter.shortAddress(w.address, 4, 4),
                                            color = VigilPalette.InkMuted,
                                            fontFamily = VigilFonts.Mono,
                                            fontSize = 11.5.sp,
                                        )
                                    }
                                    Text(
                                        text = ruleSummary,
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                onToggleNotify(w.id)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (w.notifyEnabled) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                                ),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_bell_ping),
                                                contentDescription = if (w.notifyEnabled) {
                                                    "Mute push notifications for ${w.label}"
                                                } else {
                                                    "Enable push notifications for ${w.label}"
                                                },
                                                tint = if (w.notifyEnabled) VigilPalette.Volt else VigilPalette.InkMuted,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                onEditWallet(w)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(VigilPalette.SurfaceMid),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_v_sliders),
                                                contentDescription = "Edit ${w.label}",
                                                tint = VigilPalette.InkSecondary,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WatchedWalletEventCard(
    event: WatchedWalletEvent,
    currency: DisplayCurrency,
    usdToFiatRate: Double,
    isWalletFiltered: Boolean,
    onToggleWalletFilter: (String) -> Unit,
    onInspectMint: (String) -> Unit,
    onCopyBuyMint: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val isSolTarget = event.targetMint == VigilViewModel.SOL_MINT
    val walletName = event.walletLabel?.takeIf { it.isNotBlank() }
        ?: PriceFormatter.shortAddress(event.walletAddress, 4, 4)
    val cleanSymbol = event.targetSymbol.trim().ifBlank {
        PriceFormatter.shortAddress(event.targetMint, 4, 4)
    }

    val (actionVerb, tagFg) = when (event.actionKind) {
        WatchedActionKind.BUY -> "Bought" to VigilPalette.Safe
        WatchedActionKind.SELL -> "Sold" to VigilPalette.Danger
        WatchedActionKind.OUTFLOW -> "Sent" to VigilPalette.Caution
        WatchedActionKind.INFLOW -> "Received" to VigilPalette.Safe
    }

    val signedQtyText = remember(event.actionKind, event.targetAmount, cleanSymbol) {
        val sign = when (event.actionKind) {
            WatchedActionKind.BUY, WatchedActionKind.INFLOW -> "+"
            WatchedActionKind.SELL, WatchedActionKind.OUTFLOW -> "-"
        }
        if (event.targetAmount > 0.0) {
            "$sign${formatCompactWatchQty(event.targetAmount)} $cleanSymbol"
        } else {
            cleanSymbol
        }
    }

    val signedQtyColor = when (event.actionKind) {
        WatchedActionKind.BUY, WatchedActionKind.INFLOW -> VigilPalette.Safe
        WatchedActionKind.SELL -> VigilPalette.Danger
        WatchedActionKind.OUTFLOW -> VigilPalette.Caution
    }

    val secondaryRightText = remember(
        event.actionKind,
        event.quoteAmount,
        event.quoteSymbol,
        event.counterparty,
    ) {
        val qAmt = event.quoteAmount
        val qSym = event.quoteSymbol?.trim()
        when {
            qAmt != null && qAmt > 0.0 && !qSym.isNullOrBlank() -> {
                val verb = if (event.actionKind == WatchedActionKind.BUY) "paid" else "for"
                "$verb ${formatCompactWatchQty(qAmt)} $qSym"
            }
            !event.counterparty.isNullOrBlank() -> {
                val prep = if (event.actionKind == WatchedActionKind.OUTFLOW) "to" else "from"
                "$prep ${PriceFormatter.shortAddress(event.counterparty, 4, 4)}"
            }
            else -> null
        }
    }

    val venueLabel = remember(event.protocol) {
        val p = event.protocol?.trim().orEmpty()
        if (p.isBlank() || p.equals("Transfer", ignoreCase = true) || p.equals("Solana", ignoreCase = true)) {
            null
        } else {
            p
        }
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Top Meta Row: [Wallet] [Action Verb] left + Venue, Age & Solscan right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = walletName,
                        color = if (isWalletFiltered) VigilPalette.Volt else VigilPalette.InkPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                onToggleWalletFilter(event.walletAddress)
                            }
                            .padding(vertical = 2.dp),
                    )
                    Text(
                        text = actionVerb,
                        color = tagFg,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                    )
                }

                Spacer(Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (venueLabel != null) {
                        Text(
                            text = venueLabel,
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = formatWatchRelativeAge(event.blockTimeMs),
                        color = VigilPalette.InkMuted,
                        fontSize = 11.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    if (event.explorerUrl.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable {
                                    HapticEngine.pulseTick(ctx)
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(event.explorerUrl)))
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_external),
                                contentDescription = "Open on Solscan",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                }
            }

            // Main Asset Row: Pure Token Ticker & Signed Quantity left + Fiat Value & Quote Pair right
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !isSolTarget) {
                        HapticEngine.pulseTick(ctx)
                        onInspectMint(event.targetMint)
                    }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    VigilTokenAvatar(
                        symbol = cleanSymbol,
                        imageUrl = event.targetImageUrl,
                        size = 42.dp,
                        shape = RoundedCornerShape(VigilRadius.sm),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = cleanSymbol,
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.2).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = signedQtyText,
                            color = signedQtyColor,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }

                val hasUsd = event.usdValue != null && event.usdValue > 0.0
                if (hasUsd || secondaryRightText != null) {
                    Spacer(Modifier.width(10.dp))
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (hasUsd) {
                            Text(
                                text = PriceFormatter.formatDisplayPrice(
                                    event.usdValue,
                                    currency,
                                    usdToFiatRate,
                                ),
                                color = VigilPalette.InkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                        if (secondaryRightText != null) {
                            Text(
                                text = secondaryRightText,
                                color = VigilPalette.InkMuted,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontFeatureSettings = "tnum"),
                            )
                        }
                    }
                }
            }

            // Automatic CoinGecko Liquidity + Jupiter Round-Trip Safety Strip
            event.safety?.let { safety ->
                val (safetyBg, safetyFg, iconRes) = when (safety.verdict) {
                    WatchedSafetyVerdict.CLEAR -> Triple(
                        VigilPalette.SafeDiffTint,
                        VigilPalette.Safe,
                        R.drawable.ic_risk_verified,
                    )
                    WatchedSafetyVerdict.CAUTION -> Triple(
                        VigilPalette.CautionDiffTint,
                        VigilPalette.Caution,
                        R.drawable.ic_risk_warning,
                    )
                    WatchedSafetyVerdict.RISKY,
                    WatchedSafetyVerdict.HONEYPOT -> Triple(
                        VigilPalette.DangerDiffTint,
                        VigilPalette.Danger,
                        R.drawable.ic_risk_warning,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = safetyBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            painter = painterResource(iconRes),
                            contentDescription = null,
                            tint = safetyFg,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = safety.summary,
                            color = VigilPalette.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            lineHeight = 16.sp,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }
            }

            // Safety-Gated Contextual Actions (rendered only for inspectable SPL tokens; no duplicate View tx button)
            if (!isSolTarget) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    when {
                        event.allowQuickBuy -> {
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onCopyBuyMint(event.targetMint)
                                },
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.Volt,
                                modifier = Modifier
                                    .weight(1.15f)
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Copy buy $cleanSymbol",
                                        color = VigilPalette.OnVolt,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onInspectMint(event.targetMint)
                                },
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .weight(0.85f)
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Inspect",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }

                        event.actionKind == WatchedActionKind.BUY -> {
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onInspectMint(event.targetMint)
                                },
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.DangerSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "High risk, inspect $cleanSymbol",
                                        color = VigilPalette.Danger,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        else -> {
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    onInspectMint(event.targetMint)
                                },
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Inspect $cleanSymbol",
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatCompactWatchQty(amount: Double): String {
    val a = kotlin.math.abs(amount)
    return when {
        a >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", a / 1_000_000_000.0)
        a >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", a / 1_000_000.0)
        a >= 10_000.0 -> String.format(Locale.US, "%.1fK", a / 1_000.0)
        else -> PriceFormatter.formatTokenQty(a)
    }
}

@Composable
private fun WalletWatchSkeletonCard() {
    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                VigilSkeletonBox(modifier = Modifier.width(96.dp).height(22.dp), shape = RoundedCornerShape(VigilRadius.xs))
                VigilSkeletonBox(modifier = Modifier.width(52.dp).height(14.dp), shape = RoundedCornerShape(VigilRadius.xs))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                VigilSkeletonBox(modifier = Modifier.size(42.dp), shape = RoundedCornerShape(VigilRadius.sm))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    VigilSkeletonBox(modifier = Modifier.width(138.dp).height(16.dp), shape = RoundedCornerShape(6.dp))
                    VigilSkeletonBox(modifier = Modifier.width(196.dp).height(13.dp), shape = RoundedCornerShape(6.dp))
                }
                VigilSkeletonBox(modifier = Modifier.width(64.dp).height(16.dp), shape = RoundedCornerShape(6.dp))
            }
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(38.dp), shape = RoundedCornerShape(10.dp))
        }
    }
}

private fun formatWatchRelativeAge(blockTimeMs: Long): String {
    if (blockTimeMs <= 0L) return "Recent"
    val diffSec = ((System.currentTimeMillis() - blockTimeMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 45L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3600L}h ago"
        diffSec < 7 * 86_400L -> "${diffSec / 86_400L}d ago"
        else -> "${diffSec / 604_800L}w ago"
    }
}
