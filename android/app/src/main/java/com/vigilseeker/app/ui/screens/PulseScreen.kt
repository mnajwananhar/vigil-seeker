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
import androidx.compose.ui.graphics.Color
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

    val spotlightPools = state.pools
        .sortedByDescending { it.volume24hUsd }
        .take(4)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = VigilSpacing.bottomDockClearance),
    ) {
        // 1. Clean Top Bar: Bespoke Aperture-V Emblem + Wallet Chip + Settings Gear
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
                            .size(30.dp)
                            .clip(RoundedCornerShape(8.dp)),
                    )
                    Text(
                        text = "VIGIL",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        letterSpacing = 1.4.sp,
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
                            .height(36.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
                            .clickable { onOpenVaultTab() },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 14.dp),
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
                            .size(36.dp)
                            .clip(RoundedCornerShape(VigilRadius.full))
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
        }

        // 2. Asymmetric Editorial Hero Market Band (NOT a generic rounded rectangle card)
        item {
            EditorialMarketHero(
                state = state,
                onTapSol = { onQuickAuditMint(SOL_MINT) },
                onTapSkr = { onQuickAuditMint(SKR_MINT) },
                onTapJup = { onQuickAuditMint(JUP_MINT) },
                onRefresh = onRefresh,
            )
        }

        // 3. Asymmetric Hardware Action Bar: Primary Volt Scan/Pay + Inline Search
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = VigilPalette.Volt,
                    shape = RoundedCornerShape(VigilRadius.md),
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(VigilRadius.md))
                        .clickable { onOpenScanTab() },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(horizontal = 16.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_scan),
                            contentDescription = "Scan or Pay",
                            tint = VigilPalette.OnVolt,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Scan",
                            color = VigilPalette.OnVolt,
                            fontFamily = VigilFonts.Body,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                    }
                }

                Surface(
                    color = VigilPalette.SurfaceLow,
                    shape = RoundedCornerShape(VigilRadius.md),
                    border = BorderStroke(1.dp, VigilPalette.Hairline),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp),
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
                                    text = "Search token or paste mint",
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
                                modifier = Modifier.size(16.dp),
                            )
                        } else if (state.searchQuery.isNotEmpty()) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Clear search",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier
                                    .size(16.dp)
                                    .clickable { onSearchChange("") },
                            )
                        }
                    }
                }
            }
        }

        // 4. Horizontal Spotlight Movers Rail (sculptural contrast against borderless list below)
        if (state.searchResults == null && spotlightPools.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(top = 4.dp, bottom = VigilSpacing.md)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = VigilSpacing.lg, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Top Volume Now",
                            color = VigilPalette.InkPrimary,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = "Solana DEX",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = VigilSpacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(spotlightPools, key = { "spot_${it.id}" }) { pool ->
                            SpotlightPoolCard(
                                pool = pool,
                                onClick = { onSelectPool(pool) },
                            )
                        }
                    }
                }
            }
        }

        // 5. Clean Underline Discovery Feed Selector (Trending | New Launches | Stocks)
        item {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    FeedTab.entries.forEach { tab ->
                        val active = state.activeFeedTab == tab && state.searchResults == null
                        Column(
                            modifier = Modifier
                                .clickable { onSelectFeedTab(tab) }
                                .padding(vertical = 8.dp),
                            horizontalAlignment = Alignment.Start,
                        ) {
                            Text(
                                text = tab.label,
                                color = if (active) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                fontFamily = VigilFonts.Display,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 15.sp,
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

                // Quiet risk filter strip (bare typography — ZERO pill boxes or dots)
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
                            text = if (state.searchResults != null) "${filteredPools.size} found" else "Safety score",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }

        // 6. Loading or Error State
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
                            text = "Retry feed",
                            color = VigilPalette.Volt,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        // 7. Feed Rows — Clean Borderless Hairline List (Phantom / Jupiter / Robinhood cadence)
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
                    CleanPoolRow(
                        pool = pool,
                        onClick = { onSelectPool(pool) },
                    )
                }
            }
        }

        // 8. Required CoinGecko Attribution Footer
        item {
            CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
        }
    }
}

@Composable
private fun EditorialMarketHero(
    state: VigilUiState,
    onTapSol: () -> Unit,
    onTapSkr: () -> Unit,
    onTapJup: () -> Unit,
    onRefresh: () -> Unit,
) {
    val market = state.market
    val solUp = market.solChange24h >= 0.0
    val solTone = if (solUp) VigilPalette.Safe else VigilPalette.Danger

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.xs),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            // Left Primary Anchor: SOL Spot + 7D Curve
            Column(
                modifier = Modifier
                    .weight(1.45f)
                    .clip(RoundedCornerShape(VigilRadius.sm))
                    .clickable { onTapSol() }
                    .padding(end = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VigilTokenAvatar("SOL", market.solImageUrl, size = 22.dp)
                    Text(
                        text = "SOLANA",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 1.1.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = if (market.solPriceUsd > 0) formatPriceUsd(market.solPriceUsd) else "--",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.displayLarge,
                    maxLines = 1,
                )
                Spacer(Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = formatSignedPct(market.solChange24h),
                        color = solTone,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Text(
                        text = "24H",
                        color = VigilPalette.InkMuted,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
                Spacer(Modifier.height(10.dp))
                VigilSparkline(
                    values = market.solSparkline7d.ifEmpty { listOf(1.0, 1.01, 0.99, 1.02) },
                    lineColor = solTone,
                    strokeWidthDp = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp),
                )
            }

            // Hairline vertical divider
            Box(
                modifier = Modifier
                    .width(0.5.dp)
                    .height(126.dp)
                    .background(VigilPalette.Hairline),
            )

            // Right Secondary Column: Seeker (SKR) + Jupiter (JUP) live spot
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                HeroMiniTicker(
                    symbol = "SKR",
                    imageUrl = market.skrImageUrl,
                    priceUsd = market.skrPriceUsd,
                    change24h = market.skrChange24h,
                    onClick = onTapSkr,
                )
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                HeroMiniTicker(
                    symbol = "JUP",
                    imageUrl = market.jupImageUrl,
                    priceUsd = market.jupPriceUsd,
                    change24h = market.jupChange24h,
                    onClick = onTapJup,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
    }
}

@Composable
private fun HeroMiniTicker(
    symbol: String,
    imageUrl: String?,
    priceUsd: Double?,
    change24h: Double?,
    onClick: () -> Unit,
) {
    val pct = change24h ?: 0.0
    val tone = if (pct >= 0.0) VigilPalette.Safe else VigilPalette.Danger
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(VigilRadius.xs))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VigilTokenAvatar(symbol, imageUrl, size = 18.dp)
            Text(
                text = symbol,
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            text = priceUsd?.let { formatPriceUsd(it) } ?: "--",
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontWeight = FontWeight.Bold,
            fontSize = 17.sp,
            maxLines = 1,
        )
        Text(
            text = formatSignedPct(pct),
            color = tone,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}

@Composable
private fun SpotlightPoolCard(
    pool: PoolRadarItem,
    onClick: () -> Unit,
) {
    val up = pool.priceChange24h >= 0.0
    val priceTone = if (up) VigilPalette.Safe else VigilPalette.Danger
    val safeTone = riskToneColor(pool.riskLevel)

    Surface(
        color = VigilPalette.SurfaceLow,
        shape = RoundedCornerShape(VigilRadius.md),
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier
            .width(176.dp)
            .clip(RoundedCornerShape(VigilRadius.md))
            .clickable { onClick() },
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VigilTokenAvatar(pool.symbol, pool.imageUrl, size = 28.dp)
                    Text(
                        text = pool.symbol,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                    )
                }
                Text(
                    text = "${pool.healthScore}",
                    color = safeTone,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }

            Spacer(Modifier.height(10.dp))
            VigilSparkline(
                values = pool.sparkline,
                lineColor = priceTone,
                strokeWidthDp = 1.8.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(30.dp),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = formatPriceUsd(pool.priceUsd),
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatSignedPct(pool.priceChange24h),
                    color = priceTone,
                    style = MaterialTheme.typography.labelSmall,
                )
                Text(
                    text = formatCompactUsd(pool.volume24hUsd),
                    color = VigilPalette.InkMuted,
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            Spacer(Modifier.height(8.dp))
            // Razor-thin proportional safety spectrum bar (zero dot-pills!)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(VigilPalette.SurfaceHigh, RoundedCornerShape(1.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth((pool.healthScore / 100f).coerceIn(0.08f, 1f))
                        .height(2.dp)
                        .background(safeTone, RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}

@Composable
private fun CleanPoolRow(
    pool: PoolRadarItem,
    onClick: () -> Unit,
) {
    val up = pool.priceChange24h >= 0.0
    val changeTone = if (up) VigilPalette.Safe else VigilPalette.Danger
    val safetyTone = riskToneColor(pool.riskLevel)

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
                size = 38.dp,
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1.15f)) {
                Text(
                    text = pool.symbol,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                    .width(46.dp)
                    .height(22.dp),
            )

            Spacer(Modifier.width(12.dp))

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

            Spacer(Modifier.width(12.dp))

            // Dedicated aligned Safety Score column + hairline vertical edge stripe
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "${pool.healthScore}",
                    color = safetyTone,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(28.dp),
                )
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(26.dp)
                        .background(safetyTone.copy(alpha = 0.85f), RoundedCornerShape(2.dp)),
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
                size = 38.dp,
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
            color = VigilPalette.Hairline.copy(alpha = 0.65f),
            thickness = 0.5.dp,
            modifier = Modifier.padding(horizontal = VigilSpacing.lg),
        )
    }
}
