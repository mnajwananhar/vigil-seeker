package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.RiskFilter
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.RiskBadge
import com.vigilseeker.app.ui.components.SparklineCanvas
import com.vigilseeker.app.ui.theme.VigilColors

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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Brand Header + Data Source Indicator
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = "VIGIL",
                        style = MaterialTheme.typography.headlineMedium,
                        color = VigilColors.TextPrimary,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        text = "Solana Liquidity & Rug Radar",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                }
                Surface(
                    color = VigilColors.Surface,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, VigilColors.Border),
                    modifier = Modifier.clickable { onRefresh() },
                ) {
                    Text(
                        text = when (state.dataSourceMode) {
                            DataSourceMode.PROXY_CONNECTED -> "PROXY LIVE · REFRESH"
                            DataSourceMode.DIRECT_PUBLIC_FALLBACK -> "COINGECKO LIVE · REFRESH"
                            DataSourceMode.OFFLINE -> "RETRY FEED"
                        },
                        color = if (state.dataSourceMode == DataSourceMode.OFFLINE) VigilColors.Crimson else VigilColors.Emerald,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Live CoinGecko Market Strip (SOL + SKR + JUP)
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, VigilColors.Border),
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
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "SOL / USD",
                                fontSize = 11.sp,
                                color = VigilColors.TextMuted,
                                fontFamily = FontFamily.Monospace,
                            )
                            Text(
                                text = Formatters.price(state.market.solPriceUsd),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = VigilColors.TextPrimary,
                            )
                            Text(
                                text = "24h ${Formatters.pct(state.market.solChange24h)} · Vol ${Formatters.compactUsd(state.market.solVolume24hUsd)}",
                                fontSize = 12.sp,
                                color = if (state.market.solChange24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                            )
                        }
                        if (state.market.solSparkline7d.size >= 2) {
                            SparklineCanvas(
                                points = state.market.solSparkline7d,
                                lineColor = if (state.market.solChange24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                                modifier = Modifier
                                    .width(104.dp)
                                    .height(44.dp),
                            )
                        }
                    }

                    // Secondary Solana Ecosystem Ticker (SKR + JUP + BONK)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MiniTickerChip(
                            symbol = "SKR",
                            price = state.market.skrPriceUsd,
                            change = state.market.skrChange24h,
                            modifier = Modifier.weight(1f),
                        )
                        MiniTickerChip(
                            symbol = "JUP",
                            price = state.market.jupPriceUsd,
                            change = state.market.jupChange24h,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onQuickAuditMint("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN")
                                },
                        )
                        MiniTickerChip(
                            symbol = "BONK",
                            price = state.market.bonkPriceUsd,
                            change = state.market.bonkChange24h,
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    onQuickAuditMint("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263")
                                },
                        )
                    }
                }
            }
        }

        // Token Scanner Input (Search name or paste any Solana mint address)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = {
                        Text(
                            text = "Paste Solana mint or search symbol...",
                            fontSize = 13.sp,
                            color = VigilColors.TextMuted,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VigilColors.Emerald,
                        unfocusedBorderColor = VigilColors.Border,
                        focusedContainerColor = VigilColors.Surface,
                        unfocusedContainerColor = VigilColors.Surface,
                        focusedTextColor = VigilColors.TextPrimary,
                        unfocusedTextColor = VigilColors.TextPrimary,
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onSearchSubmit,
                    modifier = Modifier.height(54.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilColors.Emerald,
                        contentColor = Color(0xFF061A12),
                    ),
                ) {
                    Text("Scan", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Risk Filter Row + Shake Hint
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    items(RiskFilter.entries) { filter ->
                        val selected = filter == state.riskFilter
                        Box(
                            modifier = Modifier
                                .height(36.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) VigilColors.EmeraldContainer else VigilColors.Surface)
                                .clickable { onFilterSelect(filter) }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = filter.label,
                                fontSize = 12.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) VigilColors.Emerald else VigilColors.TextSecondary,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Tap any pool for haptic risk dossier & OHLCV chart · Shake phone to refresh",
                style = MaterialTheme.typography.bodySmall,
                color = VigilColors.TextMuted,
            )
        }

        // Loading / Error States
        if (state.isLoadingRadar || state.isSearching) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = VigilColors.Emerald, strokeWidth = 2.5.dp)
                }
            }
        } else if (state.radarError != null && filtered.isEmpty()) {
            item {
                Surface(
                    color = VigilColors.CrimsonContainer,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, VigilColors.Crimson.copy(alpha = 0.4f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = state.radarError,
                            color = VigilColors.TextPrimary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Button(
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.Emerald,
                                contentColor = Color(0xFF061A12),
                            ),
                        ) {
                            Text("Retry Live Feed")
                        }
                    }
                }
            }
        }

        // Trending Solana Pool Cards
        items(filtered, key = { it.id }) { pool ->
            PoolRadarCard(pool = pool, onClick = { onSelectPool(pool) })
        }

        // Mandatory CoinGecko + GeckoTerminal Attribution Footer
        item {
            Spacer(Modifier.height(4.dp))
            CoinGeckoAttributionFooter()
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun MiniTickerChip(
    symbol: String,
    price: Double?,
    change: Double?,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = VigilColors.Ground,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, VigilColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = symbol,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = VigilColors.TextMuted,
            )
            Text(
                text = price?.let { Formatters.price(it) } ?: "--",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = FontFamily.Monospace,
                color = VigilColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = change?.let { Formatters.pct(it) } ?: "Tap to audit",
                fontSize = 10.sp,
                color = when {
                    change == null -> VigilColors.TextMuted
                    change >= 0 -> VigilColors.Emerald
                    else -> VigilColors.Crimson
                },
            )
        }
    }
}

@Composable
private fun PoolRadarCard(
    pool: PoolRadarItem,
    onClick: () -> Unit,
) {
    val total1h = (pool.buys1h + pool.sells1h).coerceAtLeast(1)
    val buyRatio = pool.buys1h.toFloat() / total1h.toFloat()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        color = VigilColors.Surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, VigilColors.Border),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pool.symbol,
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${pool.dexName} · Liq ${Formatters.compactUsd(pool.liquidityUsd)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(8.dp))
                RiskBadge(level = pool.riskLevel, riskScore = pool.riskScore)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = Formatters.price(pool.priceUsd),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "24h ${Formatters.pct(pool.priceChange24h)} · Vol ${Formatters.compactUsd(pool.volume24hUsd)}",
                        fontSize = 12.sp,
                        color = if (pool.priceChange24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                    )
                }
                if (pool.sparkline.size >= 2) {
                    SparklineCanvas(
                        points = pool.sparkline,
                        lineColor = if (pool.priceChange24h >= 0) VigilColors.Emerald else VigilColors.Crimson,
                        modifier = Modifier
                            .width(86.dp)
                            .height(34.dp),
                    )
                }
            }

            // 1h Order-Flow Bar + Top Risk Signal Summary
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "1h Flow: ${pool.buys1h} buys / ${pool.sells1h} sells",
                        fontSize = 11.sp,
                        color = VigilColors.TextMuted,
                        fontFamily = FontFamily.Monospace,
                    )
                    Text(
                        text = pool.signals.firstOrNull()?.label.orEmpty(),
                        fontSize = 11.sp,
                        color = VigilColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(VigilColors.Crimson.copy(alpha = 0.7f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(buyRatio.coerceIn(0.05f, 0.95f))
                            .height(4.dp)
                            .background(VigilColors.Emerald),
                    )
                }
            }
        }
    }
}
