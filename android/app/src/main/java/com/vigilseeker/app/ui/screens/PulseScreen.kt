package com.vigilseeker.app.ui.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vigilseeker.app.MarketSort
import com.vigilseeker.app.R
import com.vigilseeker.app.RiskFilter
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.NewsScope
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.PriceStreamState
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.TokenizedStockItem
import com.vigilseeker.app.data.TrendingDuration
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.NewsCompactArticle
import com.vigilseeker.app.ui.components.NewsLeadArticle
import com.vigilseeker.app.ui.components.NewsSkeletonRow
import com.vigilseeker.app.ui.components.VigilLivePriceText
import com.vigilseeker.app.ui.components.VigilSkeletonBox
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.VigilTokenAvatarWithSafety
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs

private val MetricEaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

/**
 * Tab 1: Markets — Grounded in full-res teardowns of pump.fun (s02), Jupiter Mobile (s02),
 * Phantom (s01), Coinbase (s02) & Birdeye (s01) under VIGIL's Warm Carbon + Signal Vermilion identity:
 * - Slim top bar with zero status-dot or "Live stream" noise
 * - Single underlined editorial tab strip (Trending | Volume | New | Stocks | Watchlist)
 * - Strictly 2-line borderless token rows (Token Name + Ticker Symbol — ZERO liq/DEX dot clutter!)
 * - Default right-hand metric = bold tabular Market Cap; tapping the figure toggles MCap <-> Price
 * - Rich 18-20 token pages with smooth infinite scroll & bespoke Watchlist studio empty art
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PulseScreen(
    state: VigilUiState,
    livePricesFlow: StateFlow<Map<String, LivePriceTick>>,
    @Suppress("UNUSED_PARAMETER") streamStateFlow: StateFlow<PriceStreamState>,
    onOpenScanTab: () -> Unit,
    onOpenVaultTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSearchSubmit: (String?) -> Unit,
    onAcceptClipboard: () -> Unit,
    onDismissClipboard: () -> Unit,
    onSelectFeedTab: (FeedTab) -> Unit,
    onSelectNewsScope: (NewsScope) -> Unit,
    onRetryNews: () -> Unit,
    onSelectDuration: (TrendingDuration) -> Unit,
    onFilterSelect: (RiskFilter) -> Unit,
    onCycleSort: () -> Unit,
    onRefresh: () -> Unit,
    onLoadNextPage: () -> Unit,
    onSelectPool: (PoolRadarItem) -> Unit,
    onInspectTokenMint: (String) -> Unit,
    onInspectStock: (TokenizedStockItem) -> Unit,
) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val livePrices by livePricesFlow.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()

    var showFilterMenu by remember { mutableStateOf(false) }
    var showDurationMenu by remember { mutableStateOf(false) }
    // Default = Market Cap (false); tap any right-hand figure or header toggle to flip MCap <-> Price
    var showPriceMode by rememberSaveable { mutableStateOf(false) }

    val toggleMetricMode: () -> Unit = {
        HapticEngine.pulseTick(ctx)
        showPriceMode = !showPriceMode
    }

    val rawPools = remember(state.searchResults, state.activeFeedTab, state.feedStates, state.watchlistPools) {
        state.searchResults ?: state.activePools
    }

    val filteredPools = remember(rawPools, state.riskFilter, state.marketSort) {
        val byRisk = when (state.riskFilter) {
            RiskFilter.ALL -> rawPools
            RiskFilter.SAFE -> rawPools.filter { it.riskLevel == RiskLevel.LOW }
            RiskFilter.CAUTION -> rawPools.filter { it.riskLevel == RiskLevel.MODERATE }
            RiskFilter.HIGH_RISK -> rawPools.filter { it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL }
        }
        when (state.marketSort) {
            MarketSort.DEFAULT -> byRisk
            MarketSort.VOLUME -> byRisk.sortedByDescending { it.volume24hUsd }
            MarketSort.LIQUIDITY -> byRisk.sortedByDescending { it.liquidityUsd }
            MarketSort.GAINERS -> byRisk.sortedByDescending { it.priceChange24h }
            MarketSort.SAFEST -> byRisk.sortedByDescending { it.healthScore }
        }
    }

    val activeTabState = state.activeTabState
    val isStocksTab = state.activeFeedTab == FeedTab.STOCKS && state.searchResults == null
    val isNewsTab = state.activeFeedTab == FeedTab.NEWS && state.searchResults == null
    val isWatchlistTab = state.activeFeedTab == FeedTab.WATCHLIST && state.searchResults == null

    val shouldLoadMore by remember(
        activeTabState.hasMore,
        activeTabState.isLoadingMore,
        state.newsHasMore,
        state.isLoadingNews,
        state.isLoadingMoreNews,
        state.searchResults,
        state.activeFeedTab,
    ) {
        derivedStateOf {
            val canMore = when {
                state.searchResults != null || isWatchlistTab -> false
                isNewsTab -> state.newsHasMore && !state.isLoadingNews && !state.isLoadingMoreNews
                else -> activeTabState.hasMore && !activeTabState.isLoadingMore
            }
            if (!canMore) {
                false
            } else {
                val total = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 6 && lastVisible >= total - 4
            }
        }
    }
    LaunchedEffect(state.activeFeedTab, state.searchResults == null) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadNextPage()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Slim Brand Header — Warm Carbon + Signal Vermilion emblem left; Wallet chip + Settings right
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_vigil_logo),
                    contentDescription = "VIGIL",
                    modifier = Modifier.size(26.dp),
                )
                Text(
                    text = "VIGIL",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 20.sp,
                    letterSpacing = 0.6.sp,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.full),
                    color = if (state.walletAddress != null) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                    modifier = Modifier
                        .height(36.dp)
                        .clip(RoundedCornerShape(VigilRadius.full))
                        .clickable { onOpenVaultTab() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_wallet),
                            contentDescription = "Wallet",
                            tint = if (state.walletAddress != null) VigilPalette.Volt else VigilPalette.InkSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = state.walletSkrDomain
                                ?: state.walletAddress?.let { PriceFormatter.shortAddress(it, 4, 4) }
                                ?: "Connect",
                            color = if (state.walletAddress != null) VigilPalette.Volt else VigilPalette.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                    }
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        painter = painterResource(R.drawable.ic_settings),
                        contentDescription = "Settings",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // 2. Borderless Tonal Search Bar (no wireframe outline)
        Surface(
            shape = RoundedCornerShape(VigilRadius.sm),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(46.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(17.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search token, CA, or .skr",
                            color = VigilPalette.InkMuted,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Body,
                            fontSize = 14.sp,
                        ),
                        cursorBrush = SolidColor(VigilPalette.Volt),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                keyboard?.hide()
                                onSearchSubmit(null)
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.isSearching) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp).padding(end = 6.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.Volt,
                    )
                } else if (state.searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(40.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear search",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                } else {
                    IconButton(
                        onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                            if (clip.isNotBlank()) {
                                onSearchChange(clip)
                                onSearchSubmit(clip)
                            }
                        },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_paste),
                            contentDescription = "Paste address",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    IconButton(onClick = onOpenScanTab, modifier = Modifier.size(40.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_scan),
                            contentDescription = "Scan QR",
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Smart Clipboard Auto-Detect banner (fires automatically when returning to VIGIL with a copied CA or .skr)
        state.clipboardSuggestion?.let { clip ->
            Surface(
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(VigilRadius.sm))
                    .clickable {
                        HapticEngine.pulseTick(ctx)
                        onAcceptClipboard()
                    },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_paste),
                        contentDescription = null,
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (clip.isSkrDomain) "Copied Seeker domain" else "Copied Solana address",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = clip.displayLabel,
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.Volt,
                    ) {
                        Text(
                            text = if (clip.isSkrDomain) "Inspect" else "Audit",
                            color = VigilPalette.OnVolt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    IconButton(onClick = onDismissClipboard, modifier = Modifier.size(30.dp)) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Dismiss",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // 3. Single Underlined Editorial Feed Tab Strip (ZERO pill-box soup!)
        val tabLabels = listOf(
            FeedTab.TRENDING to "Trending",
            FeedTab.TOP_VOLUME to "Volume",
            FeedTab.NEW_POOLS to "New",
            FeedTab.STOCKS to "Stocks",
            FeedTab.NEWS to "News",
            FeedTab.WATCHLIST to "Watchlist",
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            tabLabels.forEach { (tab, label) ->
                val active = state.activeFeedTab == tab && state.searchResults == null
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(RoundedCornerShape(VigilRadius.xs))
                        .clickable {
                            HapticEngine.pulseTick(ctx)
                            onSelectFeedTab(tab)
                        }
                        .padding(horizontal = 4.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = label,
                        color = if (active) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                        fontFamily = VigilFonts.Body,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 14.sp,
                        maxLines = 1,
                        softWrap = false,
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .width(if (active) 24.dp else 0.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(VigilPalette.Volt),
                    )
                }
            }
        }
        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

        // 4. Compact Utility Sub-Row — News Scope OR Filter / Timeframe + "MCap / Price" switcher
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (isNewsTab) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    NewsScope.entries.forEach { scope ->
                        val selected = state.newsScope == scope
                        Surface(
                            onClick = { onSelectNewsScope(scope) },
                            shape = RoundedCornerShape(999.dp),
                            color = if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                        ) {
                            Text(
                                text = scope.label,
                                color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
                Text(
                    text = "CoinGecko News",
                    color = VigilPalette.InkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else if (isStocksTab) {
                Text(
                    text = "Tokenized equities",
                    color = VigilPalette.InkMuted,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.activeFeedTab == FeedTab.TRENDING && state.searchResults == null) {
                        Box {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { showDurationMenu = true }
                                    .padding(vertical = 4.dp, horizontal = 2.dp),
                            ) {
                                Text(
                                    text = state.trendingDuration.label,
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_chevron_down),
                                    contentDescription = "Timeframe",
                                    tint = VigilPalette.InkMuted,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = showDurationMenu,
                                onDismissRequest = { showDurationMenu = false },
                                containerColor = VigilPalette.SurfaceMid,
                            ) {
                                TrendingDuration.entries.forEach { d ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "Trending ${d.label}",
                                                color = if (d == state.trendingDuration) VigilPalette.Volt else VigilPalette.InkPrimary,
                                                fontSize = 13.sp,
                                            )
                                        },
                                        onClick = {
                                            showDurationMenu = false
                                            onSelectDuration(d)
                                        },
                                    )
                                }
                            }
                        }
                    }

                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { showFilterMenu = true }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                        ) {
                            Text(
                                text = if (state.riskFilter == RiskFilter.ALL) "Safety: All" else state.riskFilter.label,
                                color = if (state.riskFilter == RiskFilter.ALL) VigilPalette.InkMuted else VigilPalette.Volt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_v_chevron_down),
                                contentDescription = "Filter safety",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = showFilterMenu,
                            onDismissRequest = { showFilterMenu = false },
                            containerColor = VigilPalette.SurfaceMid,
                        ) {
                            RiskFilter.entries.forEach { rf ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = rf.label,
                                            color = if (rf == state.riskFilter) VigilPalette.Volt else VigilPalette.InkPrimary,
                                            fontSize = 13.sp,
                                        )
                                    },
                                    onClick = {
                                        showFilterMenu = false
                                        onFilterSelect(rf)
                                    },
                                )
                            }
                        }
                    }

                    if (state.activeFeedTab != FeedTab.TRENDING || state.searchResults != null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onCycleSort() }
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_sliders),
                                contentDescription = "Sort tokens",
                                tint = if (state.marketSort == MarketSort.DEFAULT) VigilPalette.InkMuted else VigilPalette.Volt,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = if (state.marketSort == MarketSort.DEFAULT) "Sort" else state.marketSort.label,
                                color = if (state.marketSort == MarketSort.DEFAULT) VigilPalette.InkMuted else VigilPalette.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                        }
                    }
                }
            }

            // Right: Interactive MCap <-> Price switcher pill synced with tapping any row's right number!
            if (!isNewsTab) {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.xs),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier
                        .clip(RoundedCornerShape(VigilRadius.xs))
                        .clickable { toggleMetricMode() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = if (showPriceMode) "Price" else "MCap",
                            color = VigilPalette.InkPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "/",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                        )
                        Text(
                            text = if (showPriceMode) "MCap" else "Price",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // 5. Borderless High-Craft Token List
        PullToRefreshBox(
            isRefreshing = state.isRefreshingRadar,
            onRefresh = onRefresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 116.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    isNewsTab -> {
                        when {
                            state.isLoadingNews && state.newsArticles.isEmpty() -> {
                                items(6) { NewsSkeletonRow() }
                            }
                            state.newsError != null && state.newsArticles.isEmpty() -> {
                                item {
                                    Column(
                                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = state.newsError,
                                            color = VigilPalette.InkSecondary,
                                            style = MaterialTheme.typography.bodyMedium,
                                            textAlign = TextAlign.Center,
                                        )
                                        Button(
                                            onClick = onRetryNews,
                                            shape = RoundedCornerShape(VigilRadius.sm),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = VigilPalette.Volt,
                                                contentColor = VigilPalette.OnVolt,
                                            ),
                                        ) {
                                            Text("Retry", fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                            state.newsArticles.isEmpty() -> {
                                item {
                                    EmptyMarketState(
                                        artRes = R.drawable.art_empty_watchlist,
                                        title = "No news stories yet",
                                        subtitle = "Pull down to refresh the CoinGecko News feed.",
                                        actionLabel = "Refresh",
                                        onAction = onRetryNews,
                                    )
                                }
                            }
                            else -> {
                                itemsIndexed(
                                    items = state.newsArticles,
                                    key = { idx, art -> "news_${art.id}_$idx" },
                                ) { idx, article ->
                                    if (idx == 0) {
                                        NewsLeadArticle(
                                            article = article,
                                            onInspectTokenMint = onInspectTokenMint,
                                        )
                                    } else {
                                        NewsCompactArticle(
                                            article = article,
                                            showRelatedChips = true,
                                            onInspectTokenMint = onInspectTokenMint,
                                        )
                                    }
                                    if (idx < state.newsArticles.lastIndex) {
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

                    (state.isLoadingRadar || activeTabState.isLoading) &&
                        filteredPools.isEmpty() &&
                        (!isStocksTab || activeTabState.stocks.isEmpty()) -> {
                        items(9) { MarketRowSkeleton() }
                    }

                    (state.radarError != null || activeTabState.error != null) &&
                        filteredPools.isEmpty() &&
                        (!isStocksTab || activeTabState.stocks.isEmpty()) -> {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = activeTabState.error ?: state.radarError ?: "Markets unavailable right now.",
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                )
                                Button(
                                    onClick = onRefresh,
                                    shape = RoundedCornerShape(VigilRadius.sm),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    Text("Retry", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    isStocksTab -> {
                        val stocks = activeTabState.stocks
                        if (stocks.isEmpty()) {
                            item {
                                EmptyMarketState(
                                    artRes = R.drawable.art_empty_watchlist,
                                    title = "No tokenized equities loaded",
                                    subtitle = "Pull down to refresh CoinGecko market data.",
                                    actionLabel = "Refresh",
                                    onAction = onRefresh,
                                )
                            }
                        } else {
                            itemsIndexed(stocks, key = { _, s -> s.tokenAddress ?: s.id }) { idx, stock ->
                                TokenizedStockRow(
                                    stock = stock,
                                    showPriceMode = showPriceMode,
                                    onToggleMetric = toggleMetricMode,
                                    onClick = { onInspectStock(stock) },
                                )
                                if (idx < stocks.lastIndex) {
                                    HorizontalDivider(
                                        color = VigilPalette.Hairline,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 74.dp),
                                    )
                                }
                            }
                        }
                    }

                    filteredPools.isEmpty() -> {
                        item {
                            if (isWatchlistTab) {
                                EmptyMarketState(
                                    artRes = R.drawable.art_empty_watchlist,
                                    title = "No saved tokens yet",
                                    subtitle = "Star any token to follow its live market cap and alerts here.",
                                    actionLabel = "Explore trending",
                                    onAction = { onSelectFeedTab(FeedTab.TRENDING) },
                                )
                            } else {
                                EmptyMarketState(
                                    artRes = R.drawable.art_empty_watchlist,
                                    title = "No matching tokens",
                                    subtitle = "Reset your safety filter or search by contract address.",
                                    actionLabel = "Reset filter",
                                    onAction = { onFilterSelect(RiskFilter.ALL) },
                                )
                            }
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = filteredPools,
                            key = { idx, p -> "${p.poolAddress.ifBlank { p.tokenAddress }}_$idx" },
                        ) { idx, pool ->
                            val liveTick = livePrices[pool.tokenAddress]
                            MarketPoolRow(
                                pool = pool,
                                liveTick = liveTick,
                                showPriceMode = showPriceMode,
                                onToggleMetric = toggleMetricMode,
                                onClick = { onSelectPool(pool) },
                            )
                            if (idx < filteredPools.lastIndex) {
                                HorizontalDivider(
                                    color = VigilPalette.Hairline,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(start = 74.dp),
                                )
                            }
                        }
                    }
                }

                // Infinite-scroll Pagination Footer
                val hasActiveList = when {
                    isNewsTab -> state.newsArticles.isNotEmpty()
                    isStocksTab -> activeTabState.stocks.isNotEmpty()
                    else -> filteredPools.isNotEmpty()
                }
                val isLoadingMoreNow = if (isNewsTab) state.isLoadingMoreNews else activeTabState.isLoadingMore
                val hasMoreNow = if (isNewsTab) state.newsHasMore else activeTabState.hasMore
                val nextPageNumber = if (isNewsTab) state.newsPage + 1 else activeTabState.page + 1

                if (state.searchResults == null && !isWatchlistTab && hasActiveList) {
                    item(key = "pagination_footer") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                isLoadingMoreNow -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = VigilPalette.Volt,
                                        )
                                        Text(
                                            text = "Loading page $nextPageNumber",
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                hasMoreNow -> {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.full),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(VigilRadius.full))
                                            .clickable { onLoadNextPage() },
                                    ) {
                                        Text(
                                            text = if (isNewsTab) "Load more news" else "Load more tokens",
                                            color = VigilPalette.InkPrimary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                                        )
                                    }
                                }
                                else -> Unit
                            }
                        }
                    }
                }

                item(key = "cg_footer") {
                    CoinGeckoFooter(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}

/**
 * Clean human token display name: strips raw DEX pair suffixes like "PUNCH / SOL" -> "Punch".
 */
private fun cleanTokenTitle(pool: PoolRadarItem): String {
    val raw = pool.name.trim()
    val cleaned = raw.substringBefore(" / ").substringBefore("/").trim()
    return when {
        cleaned.isBlank() -> pool.symbol.uppercase()
        cleaned.equals(pool.symbol, ignoreCase = true) -> cleaned
        else -> cleaned
    }
}

@Composable
private fun MarketPoolRow(
    pool: PoolRadarItem,
    liveTick: LivePriceTick?,
    showPriceMode: Boolean,
    onToggleMetric: () -> Unit,
    onClick: () -> Unit,
) {
    val changePct = liveTick?.change24h ?: pool.priceChange24h
    val isUp = changePct >= 0.0
    val trendColor = if (isUp) VigilPalette.Safe else VigilPalette.Danger
    val trendBg = if (isUp) VigilPalette.SafeSurface else VigilPalette.DangerSurface
    val displayTitle = remember(pool.name, pool.symbol) { cleanTokenTitle(pool) }
    val ticker = remember(pool.symbol) { pool.symbol.replace("$", "").trim().uppercase() }
    val hasMcap = pool.fdvUsd > 0.0

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.58f to Color.Transparent,
                    1.0f to trendColor.copy(alpha = 0.045f),
                ),
            )
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatarWithSafety(
                symbol = pool.symbol,
                imageUrl = pool.imageUrl,
                riskLevel = pool.riskLevel,
                size = 44.dp,
            )
            Spacer(Modifier.width(13.dp))

            // Clean 2-line token hierarchy: Name + optional CoinGecko verified seal, Ticker below
            val isVerifiedToken = !pool.coingeckoCoinId.isNullOrBlank() && pool.riskLevel != RiskLevel.CRITICAL
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = displayTitle,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Body,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isVerifiedToken) {
                        Image(
                            painter = painterResource(R.drawable.ic_verified_badge),
                            contentDescription = "CoinGecko verified",
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Text(
                    text = ticker,
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Body,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(10.dp))

            // Interactive Right Metric Zone: Default MCap, tap figure to toggle MCap <-> Price
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.xs))
                    .clickable { onToggleMetric() }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                AnimatedContent(
                    targetState = showPriceMode || !hasMcap,
                    transitionSpec = {
                        fadeIn(tween(130, easing = MetricEaseOut))
                            .togetherWith(fadeOut(tween(90, easing = MetricEaseOut)))
                    },
                    label = "mcap_price_toggle",
                ) { displayAsPrice ->
                    if (displayAsPrice) {
                        VigilLivePriceText(
                            basePriceUsd = pool.priceUsd,
                            liveTick = liveTick,
                            fontSizeSp = 15f,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Text(
                            text = PriceFormatter.formatCompactUsd(pool.fdvUsd),
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Body,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                        )
                    }
                }

                // Crisp compact directional pill (pump.fun s02 rhythm)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(trendBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    val arrow = if (isUp) "↑" else "↓"
                    val formattedPct = String.format(Locale.US, "%s %.1f%%", arrow, abs(changePct))
                    Text(
                        text = formattedPct,
                        color = trendColor,
                        fontFamily = VigilFonts.Body,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun TokenizedStockRow(
    stock: TokenizedStockItem,
    showPriceMode: Boolean,
    onToggleMetric: () -> Unit,
    onClick: () -> Unit,
) {
    val isUp = stock.priceChange24h >= 0.0
    val trendColor = if (isUp) VigilPalette.Safe else VigilPalette.Danger
    val trendBg = if (isUp) VigilPalette.SafeSurface else VigilPalette.DangerSurface
    val hasMcap = stock.marketCapUsd > 0.0

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.horizontalGradient(
                    0.0f to Color.Transparent,
                    0.58f to Color.Transparent,
                    1.0f to trendColor.copy(alpha = 0.045f),
                ),
            )
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(
                symbol = stock.symbol,
                imageUrl = stock.imageUrl,
                size = 44.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.width(13.dp))
            val cleanStockTitle = remember(stock.name, stock.symbol) {
                stock.name
                    .replace(Regex("\\s*\\((?:Backpack Securities|Ondo Tokenized|Ondo|xStocks)\\)\\s*", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .ifBlank { stock.symbol.uppercase() }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = cleanStockTitle,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Body,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (stock.verified) {
                        Image(
                            painter = painterResource(R.drawable.ic_verified_badge),
                            contentDescription = "Verified Solana RWA",
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stock.symbol.uppercase(),
                        color = VigilPalette.InkMuted,
                        fontSize = 13.sp,
                        maxLines = 1,
                    )
                    stock.issuerName?.takeIf { it.isNotBlank() }?.let { issuer ->
                        Text(
                            text = issuer,
                            color = VigilPalette.InkSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(VigilRadius.xs))
                    .clickable { onToggleMetric() }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (showPriceMode || !hasMcap) {
                        PriceFormatter.formatUsdPrice(stock.priceUsd)
                    } else {
                        PriceFormatter.formatCompactUsd(stock.marketCapUsd)
                    },
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Body,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(trendBg)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    val arrow = if (isUp) "↑" else "↓"
                    Text(
                        text = String.format(Locale.US, "%s %.1f%%", arrow, abs(stock.priceChange24h)),
                        color = trendColor,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun MarketRowSkeleton() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilSkeletonBox(modifier = Modifier.size(44.dp), shape = RoundedCornerShape(12.dp))
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VigilSkeletonBox(modifier = Modifier.width(108.dp).height(14.dp), shape = RoundedCornerShape(4.dp))
            VigilSkeletonBox(modifier = Modifier.width(56.dp).height(11.dp), shape = RoundedCornerShape(4.dp))
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            VigilSkeletonBox(modifier = Modifier.width(68.dp).height(14.dp), shape = RoundedCornerShape(4.dp))
            VigilSkeletonBox(modifier = Modifier.width(48.dp).height(16.dp), shape = RoundedCornerShape(6.dp))
        }
    }
}

@Composable
private fun EmptyMarketState(
    artRes: Int,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Image(
            painter = painterResource(artRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(136.dp),
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = title,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
        )
        Text(
            text = subtitle,
            color = VigilPalette.InkSecondary,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Button(
            onClick = onAction,
            shape = RoundedCornerShape(VigilRadius.full),
            colors = ButtonDefaults.buttonColors(
                containerColor = VigilPalette.Volt,
                contentColor = VigilPalette.OnVolt,
            ),
        ) {
            Text(
                text = actionLabel,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
    }
}
