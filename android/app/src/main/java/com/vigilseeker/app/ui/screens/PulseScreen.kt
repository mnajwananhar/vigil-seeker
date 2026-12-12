package com.vigilseeker.app.ui.screens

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
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.RiskFilter
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.TokenizedStockItem
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilSparkline
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.formatCompactUsd
import com.vigilseeker.app.ui.components.formatPriceUsd
import com.vigilseeker.app.ui.components.formatSignedPct
import com.vigilseeker.app.ui.components.riskToneColor
import com.vigilseeker.app.ui.components.shortAddress
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing

private const val SOL_MINT = "So11111111111111111111111111111111111111112"
private const val SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
private const val JUP_MINT = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
private const val BONK_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"

@Composable
fun PulseScreen(
    state: VigilUiState,
    onOpenScanTab: () -> Unit,
    onOpenVaultTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onSelectFeedTab: (FeedTab) -> Unit,
    onFilterSelect: (RiskFilter) -> Unit,
    onRefresh: () -> Unit,
    onSelectPool: (PoolRadarItem) -> Unit,
    onQuickAuditMint: (String) -> Unit,
    onInspectStock: (String) -> Unit,
) {
    val activePools = when {
        state.searchResults != null -> state.searchResults
        state.activeFeedTab == FeedTab.NEW_POOLS -> state.newPools
        else -> state.pools
    }

    val filteredPools = when (state.riskFilter) {
        RiskFilter.ALL -> activePools
        RiskFilter.SAFE -> activePools.filter { it.riskLevel == RiskLevel.LOW }
        RiskFilter.CAUTION -> activePools.filter { it.riskLevel == RiskLevel.MODERATE }
        RiskFilter.HIGH_RISK -> activePools.filter {
            it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = VigilSpacing.bottomDockClearance),
    ) {
        // 1. Clean Top Bar
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.vigil_emblem_mark),
                        contentDescription = "VIGIL",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(RoundedCornerShape(7.dp)),
                    )
                    Text(
                        text = "VIGIL",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp,
                        letterSpacing = 1.2.sp,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val walletLabel = state.walletSkrDomain
                        ?: state.walletAddress?.let { shortAddress(it) }
                        ?: "Connect"
                    Surface(
                        color = if (state.walletAddress != null) VigilPalette.SurfaceMid else VigilPalette.VoltContainer,
                        shape = RoundedCornerShape(VigilRadius.full),
                        border = BorderStroke(
                            1.dp,
                            if (state.walletAddress != null) VigilPalette.BorderSubtle else VigilPalette.Volt.copy(alpha = 0.55f),
                        ),
                        modifier = Modifier
                            .height(34.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable { onOpenVaultTab() },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 13.dp),
                        ) {
                            Text(
                                text = walletLabel,
                                color = if (state.walletAddress != null) VigilPalette.InkPrimary else VigilPalette.Volt,
                                fontFamily = if (state.walletAddress != null && state.walletSkrDomain == null) VigilFonts.Mono else VigilFonts.Body,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        }
                    }

                    Surface(
                        color = VigilPalette.SurfaceMid,
                        shape = RoundedCornerShape(VigilRadius.full),
                        border = BorderStroke(1.dp, VigilPalette.Hairline),
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable { onOpenSettings() },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = "Settings",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(17.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2. Unified Search + Inline QR Scan Trigger (Clean Consumer UX — zero wasted space)
        item {
            Surface(
                color = VigilPalette.SurfaceLow,
                shape = RoundedCornerShape(VigilRadius.full),
                border = BorderStroke(1.dp, VigilPalette.Hairline),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = 6.dp)
                    .height(48.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 16.dp, end = 6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_search),
                        contentDescription = null,
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (state.searchQuery.isEmpty()) {
                            Text(
                                text = "Search coins or paste address",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        BasicTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchChange,
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                color = VigilPalette.InkPrimary,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (state.isSearching) {
                        CircularProgressIndicator(
                            color = VigilPalette.Volt,
                            strokeWidth = 2.dp,
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .size(16.dp),
                        )
                    } else if (state.searchQuery.isNotEmpty()) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .size(16.dp)
                                .clickable { onSearchChange("") },
                        )
                    }
                    Surface(
                        color = VigilPalette.Volt,
                        shape = RoundedCornerShape(VigilRadius.full),
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable { onOpenScanTab() },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_action_scan),
                                contentDescription = "Scan QR",
                                tint = VigilPalette.OnVolt,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Scan",
                                color = VigilPalette.OnVolt,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        // 3. Compact Live Solana Ecosystem Strip (SOL, SKR, JUP, BONK — horizontal, breathable, non-bloated)
        item {
            val market = state.market
            LazyRow(
                contentPadding = PaddingValues(horizontal = VigilSpacing.lg, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    LiveCoreCoinTile(
                        symbol = "SOL",
                        name = "Solana",
                        imageUrl = market.solImageUrl,
                        priceUsd = market.solPriceUsd,
                        change24h = market.solChange24h,
                        sparkline = market.solSparkline7d,
                        featured = true,
                        onClick = { onQuickAuditMint(SOL_MINT) },
                    )
                }
                item {
                    LiveCoreCoinTile(
                        symbol = "SKR",
                        name = "Seeker",
                        imageUrl = market.skrImageUrl,
                        priceUsd = market.skrPriceUsd ?: 0.0,
                        change24h = market.skrChange24h ?: 0.0,
                        sparkline = emptyList(),
                        featured = false,
                        onClick = { onQuickAuditMint(SKR_MINT) },
                    )
                }
                item {
                    LiveCoreCoinTile(
                        symbol = "JUP",
                        name = "Jupiter",
                        imageUrl = market.jupImageUrl,
                        priceUsd = market.jupPriceUsd ?: 0.0,
                        change24h = market.jupChange24h ?: 0.0,
                        sparkline = emptyList(),
                        featured = false,
                        onClick = { onQuickAuditMint(JUP_MINT) },
                    )
                }
                item {
                    LiveCoreCoinTile(
                        symbol = "BONK",
                        name = "Bonk",
                        imageUrl = market.bonkImageUrl,
                        priceUsd = market.bonkPriceUsd ?: 0.0,
                        change24h = market.bonkChange24h ?: 0.0,
                        sparkline = emptyList(),
                        featured = false,
                        onClick = { onQuickAuditMint(BONK_MINT) },
                    )
                }
            }
        }

        // 4. Clean Underline Discovery Tabs (Trending | New | Stocks)
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                ) {
                    FeedTab.entries.forEach { tab ->
                        val active = state.activeFeedTab == tab && state.searchResults == null
                        val tabTitle = when (tab) {
                            FeedTab.TRENDING -> "Trending"
                            FeedTab.NEW_POOLS -> "New"
                            FeedTab.STOCKS -> "Stocks"
                        }
                        Column(
                            modifier = Modifier
                                .clickable { onSelectFeedTab(tab) }
                                .padding(top = 6.dp, bottom = 6.dp),
                        ) {
                            Text(
                                text = tabTitle,
                                color = if (active) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                fontFamily = VigilFonts.Display,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 16.sp,
                            )
                            Spacer(Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (active) 28.dp else 0.dp)
                                    .height(2.5.dp)
                                    .background(VigilPalette.Volt, RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                }
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                // Simple human safety filter row (no cryptic numeric scores!)
                if (state.activeFeedTab != FeedTab.STOCKS || state.searchResults != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VigilSpacing.lg, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                            RiskFilter.entries.forEach { filter ->
                                val selected = state.riskFilter == filter
                                Text(
                                    text = filter.label,
                                    color = if (selected) VigilPalette.Volt else VigilPalette.InkMuted,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.clickable { onFilterSelect(filter) },
                                )
                            }
                        }
                        Text(
                            text = if (state.searchResults != null) "${filteredPools.size} results" else "24h change",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        // 5. Loading / Error
        if (state.isLoadingRadar && state.pools.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 56.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.5.dp)
                }
            }
        } else if (state.radarError != null && state.pools.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = state.radarError,
                        color = VigilPalette.Danger,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Surface(
                        color = VigilPalette.SurfaceMid,
                        shape = RoundedCornerShape(VigilRadius.full),
                        border = BorderStroke(1.dp, VigilPalette.BorderSubtle),
                        modifier = Modifier.clickable { onRefresh() },
                    ) {
                        Text(
                            text = "Try again",
                            color = VigilPalette.Volt,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        // 6. Clean Spacious Coin Rows (6-7 visible immediately, ZERO cryptic numbers!)
        if (state.activeFeedTab == FeedTab.STOCKS && state.searchResults == null) {
            if (state.isLoadingFeed && state.tokenizedStocks.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp)
                    }
                }
            } else {
                items(state.tokenizedStocks, key = { "stk_${it.id}" }) { stock ->
                    TokenizedStockRow(
                        stock = stock,
                        onClick = { onInspectStock(stock.symbol) },
                    )
                }
            }
        } else {
            if (state.isLoadingFeed && filteredPools.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp)
                    }
                }
            } else {
                items(filteredPools, key = { it.id }) { pool ->
                    ConsumerCoinRow(
                        pool = pool,
                        onClick = { onSelectPool(pool) },
                    )
                }
            }
        }

        item {
            CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
        }
    }
}

@Composable
private fun LiveCoreCoinTile(
    symbol: String,
    name: String,
    imageUrl: String?,
    priceUsd: Double,
    change24h: Double,
    sparkline: List<Double>,
    featured: Boolean,
    onClick: () -> Unit,
) {
    val up = change24h >= 0.0
    val tone = if (up) VigilPalette.Safe else VigilPalette.Danger

    Surface(
        color = VigilPalette.SurfaceLow,
        shape = RoundedCornerShape(VigilRadius.md),
        border = BorderStroke(
            1.dp,
            if (featured) VigilPalette.BorderSubtle else VigilPalette.Hairline,
        ),
        modifier = Modifier
            .width(if (featured) 186.dp else 132.dp)
            .height(106.dp)
            .clip(RoundedCornerShape(VigilRadius.md))
            .clickable { onClick() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                VigilTokenAvatar(symbol, imageUrl, size = 24.dp)
                Column {
                    Text(
                        text = symbol,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = name,
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column {
                    Text(
                        text = if (priceUsd > 0) formatPriceUsd(priceUsd) else "--",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (featured) 18.sp else 15.sp,
                        maxLines = 1,
                    )
                    Text(
                        text = formatSignedPct(change24h),
                        color = tone,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                if (featured && sparkline.size >= 2) {
                    VigilSparkline(
                        values = sparkline,
                        lineColor = tone,
                        strokeWidthDp = 1.8.dp,
                        modifier = Modifier
                            .width(56.dp)
                            .height(26.dp),
                    )
                }
            }
        }
    }
}

/**
 * Clean consumer coin row (Jupiter Mobile / Phantom / Robinhood clarity).
 * Zero cryptic numeric scores: displays Name, Price, 24h change, and ONLY surfaces
 * a clear human warning ("Caution" / "Risky") when a token actually triggers risk flags.
 */
@Composable
private fun ConsumerCoinRow(
    pool: PoolRadarItem,
    onClick: () -> Unit,
) {
    val up = pool.priceChange24h >= 0.0
    val changeTone = if (up) VigilPalette.Safe else VigilPalette.Danger
    val showWarning = pool.riskLevel != RiskLevel.LOW
    val warnColor = riskToneColor(pool.riskLevel)
    val warnWord = when (pool.riskLevel) {
        RiskLevel.MODERATE -> "Caution"
        RiskLevel.HIGH -> "Risky"
        RiskLevel.CRITICAL -> "High Risk"
        RiskLevel.LOW -> ""
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VigilSpacing.lg, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(
                symbol = pool.symbol,
                imageUrl = pool.imageUrl,
                size = 40.dp,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1.2f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = pool.symbol,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (showWarning) {
                        Text(
                            text = warnWord,
                            color = warnColor,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                    text = pool.name,
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Spacer(Modifier.width(8.dp))

            VigilSparkline(
                values = pool.sparkline,
                lineColor = changeTone,
                strokeWidthDp = 1.6.dp,
                fillGradient = false,
                modifier = Modifier
                    .width(52.dp)
                    .height(24.dp),
            )

            Spacer(Modifier.width(14.dp))

            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.weight(0.95f),
            ) {
                Text(
                    text = formatPriceUsd(pool.priceUsd),
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = formatSignedPct(pool.priceChange24h),
                    color = changeTone,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
        HorizontalDivider(
            color = VigilPalette.Hairline.copy(alpha = 0.6f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = VigilSpacing.lg),
        )
    }
}

@Composable
private fun TokenizedStockRow(
    stock: TokenizedStockItem,
    onClick: () -> Unit,
) {
    val up = stock.priceChange24h >= 0.0
    val tone = if (up) VigilPalette.Safe else VigilPalette.Danger

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = VigilSpacing.lg, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(
                symbol = stock.symbol,
                imageUrl = stock.imageUrl,
                size = 40.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1.3f)) {
                Text(
                    text = stock.symbol,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stock.name,
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Column(
                horizontalAlignment = Alignment.End,
                modifier = Modifier.weight(0.9f),
            ) {
                Text(
                    text = formatPriceUsd(stock.priceUsd),
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = formatSignedPct(stock.priceChange24h),
                        color = tone,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        text = formatCompactUsd(stock.volume24hUsd),
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.labelSmall,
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
