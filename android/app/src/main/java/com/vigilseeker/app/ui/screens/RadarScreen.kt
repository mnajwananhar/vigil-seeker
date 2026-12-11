package com.vigilseeker.app.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.RiskFilter
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.ui.components.AreaSparklineCanvas
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.MiniSparkline
import com.vigilseeker.app.ui.components.SafetyBadge
import com.vigilseeker.app.ui.components.TokenLogo
import com.vigilseeker.app.ui.theme.VigilColors
import com.vigilseeker.app.ui.theme.VigilFonts

@Composable
fun RadarScreen(
    state: VigilUiState,
    onSearchChange: (String) -> Unit,
    onSearchSubmit: () -> Unit,
    onFilterSelect: (RiskFilter) -> Unit,
    onRefresh: () -> Unit,
    onSelectPool: (PoolRadarItem) -> Unit,
    onQuickAuditMint: (String) -> Unit,
) {
    val sourceList = state.searchResults ?: state.pools
    val filtered = sourceList.filter { pool ->
        when (state.riskFilter) {
            RiskFilter.ALL -> true
            RiskFilter.SAFE -> pool.riskLevel == RiskLevel.LOW
            RiskFilter.CAUTION -> pool.riskLevel == RiskLevel.MODERATE
            RiskFilter.HIGH_RISK -> pool.riskLevel == RiskLevel.HIGH || pool.riskLevel == RiskLevel.CRITICAL
        }
    }
    val solUp = state.market.solChange24h >= 0

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White),
        contentPadding = PaddingValues(top = 12.dp, bottom = 12.dp),
    ) {
        // 1. Clean Native Header
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.ic_vigil_logo),
                        contentDescription = "VIGIL",
                        modifier = Modifier.size(28.dp),
                    )
                    Text(
                        text = "Markets",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VigilColors.TextPrimary,
                    )
                }

                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable { onRefresh() },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(VigilColors.SurfaceSubtle),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.isLoadingRadar) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = VigilColors.Accent,
                            )
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = "Refresh",
                                tint = VigilColors.TextPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2. Full-Bleed Solana Price Hero
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    TokenLogo(symbol = "SOL", imageUrl = state.market.solImageUrl, size = 20.dp)
                    Text(
                        text = "Solana",
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "SOL",
                        fontFamily = VigilFonts.Sans,
                        fontSize = 13.sp,
                        color = VigilColors.TextMuted,
                    )
                }

                Spacer(Modifier.height(4.dp))

                Text(
                    text = Formatters.price(state.market.solPriceUsd),
                    style = MaterialTheme.typography.displaySmall,
                    color = VigilColors.TextPrimary,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )

                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${Formatters.pct(state.market.solChange24h)} today",
                        style = TextStyle(
                            fontFamily = VigilFonts.Sans,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                            color = if (solUp) VigilColors.Safe else VigilColors.Danger,
                        ),
                    )
                    Text(
                        text = "·  24h vol ${Formatters.compactUsd(state.market.solVolume24hUsd)}",
                        style = TextStyle(
                            fontFamily = VigilFonts.Sans,
                            fontSize = 13.sp,
                            fontFeatureSettings = "tnum",
                            color = VigilColors.TextSecondary,
                        ),
                    )
                }

                if (state.market.solSparkline7d.size >= 2) {
                    Spacer(Modifier.height(10.dp))
                    AreaSparklineCanvas(
                        points = state.market.solSparkline7d,
                        lineColor = if (solUp) VigilColors.Safe else VigilColors.Danger,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .height(64.dp),
                    )
                }
            }
        }

        // 3. Watchlist Pills with Real Official Logos & Proportional tnum Prices
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    WatchlistChip(
                        symbol = "SKR",
                        imageUrl = state.market.skrImageUrl,
                        price = state.market.skrPriceUsd,
                        change = state.market.skrChange24h,
                        onClick = null,
                    )
                }
                item {
                    WatchlistChip(
                        symbol = "JUP",
                        imageUrl = state.market.jupImageUrl,
                        price = state.market.jupPriceUsd,
                        change = state.market.jupChange24h,
                        onClick = { onQuickAuditMint("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN") },
                    )
                }
                item {
                    WatchlistChip(
                        symbol = "BONK",
                        imageUrl = state.market.bonkImageUrl,
                        price = state.market.bonkPriceUsd,
                        change = state.market.bonkChange24h,
                        onClick = { onQuickAuditMint("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263") },
                    )
                }
            }
        }

        // 4. Single Native Borderless Search Pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(VigilColors.SurfaceSubtle)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Search",
                    tint = VigilColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (state.searchQuery.isEmpty()) {
                        Text(
                            text = "Search token or Solana mint",
                            fontFamily = VigilFonts.Sans,
                            fontSize = 14.sp,
                            color = VigilColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = VigilFonts.Sans,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = VigilColors.TextPrimary,
                        ),
                        cursorBrush = SolidColor(VigilColors.Accent),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (state.searchQuery.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onSearchChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear",
                            tint = VigilColors.TextSecondary,
                            modifier = Modifier.size(15.dp),
                        )
                    }
                    Text(
                        text = "Scan",
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = VigilColors.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onSearchSubmit() }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
        }

        // 5. Consistent Soft-Filled Filter Pills (matches 1H/24H/7D pills!)
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(RiskFilter.entries) { filter ->
                    val selected = filter == state.riskFilter
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clickable { onFilterSelect(filter) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) VigilColors.InkButton else VigilColors.SurfaceSubtle)
                                .padding(horizontal = 15.dp, vertical = 7.dp),
                        ) {
                            Text(
                                text = filter.label,
                                fontFamily = VigilFonts.Sans,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (selected) Color.White else VigilColors.TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        // 6. Clean Section Heading
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.searchResults != null) "Search results" else "Trending pools",
                    fontFamily = VigilFonts.Display,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = "${filtered.size} pools",
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.sp,
                    color = VigilColors.TextMuted,
                )
            }
        }

        // 7. Full-Bleed Edge-to-Edge Pool List (100% Real Logos + DEX Badges + Smooth Bezier Sparklines!)
        if (state.isLoadingRadar || state.isSearching) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = VigilColors.Accent, strokeWidth = 2.5.dp)
                }
            }
        } else if (state.radarError != null && filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = state.radarError,
                        color = VigilColors.Danger,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Button(
                        onClick = onRefresh,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilColors.Accent,
                            contentColor = Color.White,
                        ),
                    ) {
                        Text("Try again", fontFamily = VigilFonts.Display)
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 40.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "No matching pools",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Try switching filter or searching another symbol or mint.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { pool ->
                PoolRow(pool = pool, onClick = { onSelectPool(pool) })
                HorizontalDivider(
                    modifier = Modifier.padding(start = 74.dp, end = 20.dp),
                    color = VigilColors.Divider,
                    thickness = 0.75.dp,
                )
            }
        }

        item { CoinGeckoAttributionFooter() }
    }
}

@Composable
private fun WatchlistChip(
    symbol: String,
    imageUrl: String?,
    price: Double?,
    change: Double?,
    onClick: (() -> Unit)?,
) {
    val mod = Modifier
        .height(44.dp)
        .clip(RoundedCornerShape(999.dp))
        .background(VigilColors.SurfaceSubtle)
        .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
        .padding(start = 8.dp, end = 12.dp)

    Row(
        modifier = mod,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        TokenLogo(symbol = symbol, imageUrl = imageUrl, size = 24.dp)
        Text(
            text = symbol,
            fontFamily = VigilFonts.Display,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = VigilColors.TextPrimary,
        )
        Text(
            text = price?.let { Formatters.price(it) } ?: "--",
            style = TextStyle(
                fontFamily = VigilFonts.Sans,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                color = VigilColors.TextSecondary,
            ),
        )
        if (change != null) {
            Text(
                text = Formatters.pct(change),
                style = TextStyle(
                    fontFamily = VigilFonts.Sans,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFeatureSettings = "tnum",
                    color = if (change >= 0) VigilColors.Safe else VigilColors.Danger,
                ),
            )
        }
    }
}

@Composable
private fun PoolRow(
    pool: PoolRadarItem,
    onClick: () -> Unit,
) {
    val up = pool.priceChange24h >= 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TokenLogo(
            symbol = pool.symbol,
            imageUrl = pool.imageUrl,
            tokenAddress = pool.tokenAddress,
            dexName = pool.dexName,
            size = 42.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = pool.symbol,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = VigilColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                SafetyBadge(level = pool.riskLevel, healthScore = pool.healthScore)
            }
            Text(
                text = "${pool.dexName} · Liq ${Formatters.compactUsd(pool.liquidityUsd)}",
                style = TextStyle(
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.sp,
                    fontFeatureSettings = "tnum",
                    color = VigilColors.TextSecondary,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        if (pool.sparkline.size >= 2) {
            MiniSparkline(
                points = pool.sparkline,
                lineColor = if (up) VigilColors.Safe else VigilColors.Danger,
                modifier = Modifier
                    .width(48.dp)
                    .height(22.dp),
            )
            Spacer(Modifier.width(10.dp))
        }

        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = Formatters.price(pool.priceUsd),
                style = TextStyle(
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    fontFeatureSettings = "tnum",
                    color = VigilColors.TextPrimary,
                ),
                maxLines = 1,
            )
            Text(
                text = Formatters.pct(pool.priceChange24h),
                style = TextStyle(
                    fontFamily = VigilFonts.Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    fontFeatureSettings = "tnum",
                    color = if (up) VigilColors.Safe else VigilColors.Danger,
                ),
            )
        }
    }
}
