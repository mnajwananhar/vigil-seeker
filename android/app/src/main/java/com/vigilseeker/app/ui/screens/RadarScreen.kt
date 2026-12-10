package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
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
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.ui.components.CoinGeckoAttributionFooter
import com.vigilseeker.app.ui.components.Formatters
import com.vigilseeker.app.ui.components.OrderFlowBar
import com.vigilseeker.app.ui.components.RiskBadge
import com.vigilseeker.app.ui.components.SparklineCanvas
import com.vigilseeker.app.ui.components.TokenMedallion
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(VigilColors.Ground),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Clean Swiss Top App Bar (matches ui_target_radar.png 1:1)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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
                            modifier = Modifier.size(30.dp),
                        )
                        Text(
                            text = "VIGIL",
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 23.sp,
                            letterSpacing = (-0.5).sp,
                            color = VigilColors.TextPrimary,
                        )
                    }

                    // Capsule LIVE · SYNC status pill with Signal Vermilion indicator dot
                    Box(
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clickable { onRefresh() },
                        contentAlignment = Alignment.Center,
                    ) {
                        Surface(
                            color = VigilColors.Surface,
                            shape = RoundedCornerShape(999.dp),
                            border = BorderStroke(1.dp, VigilColors.Border),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (state.dataSourceMode == DataSourceMode.OFFLINE) VigilColors.Danger
                                            else VigilColors.Accent,
                                        ),
                                )
                                Text(
                                    text = when (state.dataSourceMode) {
                                        DataSourceMode.PROXY_CONNECTED -> "LIVE · SYNC"
                                        DataSourceMode.DIRECT_PUBLIC_FALLBACK -> "LIVE · PUBLIC"
                                        DataSourceMode.OFFLINE -> "RETRY"
                                    },
                                    fontFamily = VigilFonts.Mono,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    letterSpacing = 0.8.sp,
                                    color = VigilColors.TextPrimary,
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = VigilColors.Border, thickness = 1.dp)
            }
        }

        // 2. Hero Market Strip — SINGLE flat hairline-divided Chalk plate (ZERO nested cards!)
        item {
            Surface(
                color = VigilColors.Surface,
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, VigilColors.Border),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "SOL / USD",
                                fontFamily = VigilFonts.Mono,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                letterSpacing = 0.8.sp,
                                color = VigilColors.TextSecondary,
                            )
                            Text(
                                text = Formatters.price(state.market.solPriceUsd),
                                fontFamily = VigilFonts.Mono,
                                fontWeight = FontWeight.Bold,
                                fontSize = 32.sp,
                                letterSpacing = (-1.0).sp,
                                color = VigilColors.TextPrimary,
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = Formatters.pct(state.market.solChange24h),
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (state.market.solChange24h >= 0) VigilColors.Safe else VigilColors.Accent,
                                )
                                Text(
                                    text = "·  ${Formatters.compactUsd(state.market.solVolume24hUsd)}",
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 12.sp,
                                    color = VigilColors.TextSecondary,
                                )
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (state.market.solSparkline7d.size >= 2) {
                                SparklineCanvas(
                                    points = state.market.solSparkline7d,
                                    lineColor = if (state.market.solChange24h >= 0) VigilColors.Safe else VigilColors.Accent,
                                    modifier = Modifier
                                        .width(124.dp)
                                        .height(44.dp),
                                    strokeWidth = 2.4.dp,
                                )
                            }
                            Row(
                                modifier = Modifier.width(124.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("7D", fontFamily = VigilFonts.Mono, fontSize = 10.sp, color = VigilColors.TextMuted)
                                Text("NOW", fontFamily = VigilFonts.Mono, fontSize = 10.sp, color = VigilColors.TextMuted)
                            }
                        }
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = VigilColors.Divider,
                        thickness = 1.dp,
                    )

                    // Inline ecosystem ticker row (hairline vertical separators — ZERO nested boxes!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        InlineTickerItem(
                            symbol = "SKR",
                            price = state.market.skrPriceUsd,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(VigilColors.Divider),
                        )
                        InlineTickerItem(
                            symbol = "JUP",
                            price = state.market.jupPriceUsd,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clickable {
                                    onQuickAuditMint("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN")
                                },
                        )
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(VigilColors.Divider),
                        )
                        InlineTickerItem(
                            symbol = "BONK",
                            price = state.market.bonkPriceUsd,
                            modifier = Modifier
                                .weight(1.15f)
                                .height(48.dp)
                                .clickable {
                                    onQuickAuditMint("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263")
                                },
                        )
                    }
                }
            }
        }

        // 3. Search Bar + Solid Iron-Ink "● Scan" Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    textStyle = TextStyle(
                        fontFamily = VigilFonts.Mono,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = VigilColors.TextPrimary,
                    ),
                    leadingIcon = {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_scan),
                            contentDescription = "Search",
                            tint = VigilColors.TextSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    },
                    placeholder = {
                        Text(
                            text = "Search Solana symbol or mint",
                            fontFamily = VigilFonts.Sans,
                            fontSize = 13.sp,
                            color = VigilColors.TextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit() }),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = VigilColors.TextPrimary,
                        unfocusedBorderColor = VigilColors.Border,
                        focusedContainerColor = VigilColors.Surface,
                        unfocusedContainerColor = VigilColors.Surface,
                        focusedTextColor = VigilColors.TextPrimary,
                        unfocusedTextColor = VigilColors.TextPrimary,
                        cursorColor = VigilColors.Accent,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = onSearchSubmit,
                    modifier = Modifier.height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilColors.InkButton,
                        contentColor = VigilColors.InkButtonText,
                    ),
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(VigilColors.Accent),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Scan",
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                    )
                }
            }
        }

        // 4. Capsule Risk Filter Pills (48dp touch wrapper preserving crisp 38dp pill height)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(RiskFilter.entries) { filter ->
                    val selected = filter == state.riskFilter
                    Box(
                        modifier = Modifier
                            .height(48.dp)
                            .clickable { onFilterSelect(filter) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (selected) VigilColors.InkButton else VigilColors.Surface)
                                .border(
                                    width = 1.dp,
                                    color = if (selected) VigilColors.InkButton else VigilColors.Border,
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = filter.label,
                                fontFamily = VigilFonts.Sans,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) VigilColors.Surface else VigilColors.TextPrimary,
                            )
                        }
                    }
                }
            }
        }

        // 5. Section Label
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (state.searchResults != null) "SCAN RESULTS (${filtered.size})"
                    else "POOLS · ACTIVE RADAR (${filtered.size})",
                    fontFamily = VigilFonts.Mono,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.9.sp,
                    color = VigilColors.TextSecondary,
                )
                Text(
                    text = "SHAKE TO SYNC",
                    fontFamily = VigilFonts.Mono,
                    fontSize = 10.sp,
                    color = VigilColors.TextMuted,
                    letterSpacing = 0.7.sp,
                )
            }
        }

        // 6. Loading / Error / Empty / Unified Hairline Ledger
        if (state.isLoadingRadar || state.isSearching) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 32.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(color = VigilColors.Accent, strokeWidth = 2.5.dp)
                }
            }
        } else if (state.radarError != null && filtered.isEmpty()) {
            item {
                Surface(
                    color = VigilColors.DangerContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilColors.Danger.copy(alpha = 0.35f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = state.radarError,
                            color = VigilColors.Danger,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Button(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilColors.InkButton,
                                contentColor = VigilColors.Surface,
                            ),
                        ) {
                            Text("Retry Feed", fontFamily = VigilFonts.Display)
                        }
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.illus_sentinel_radar),
                        contentDescription = "No pools match filter",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth(0.75f)
                            .height(140.dp),
                    )
                    Text(
                        text = "No matching pools",
                        style = MaterialTheme.typography.titleMedium,
                        color = VigilColors.TextPrimary,
                    )
                    Text(
                        text = "Clear your filter or search another Solana mint.",
                        style = MaterialTheme.typography.bodySmall,
                        color = VigilColors.TextSecondary,
                    )
                }
            }
        } else {
            // SINGLE Unified Chalk Ledger Plate with hairline dividers between rows (matches ui_target_radar.png 1:1!)
            item {
                Surface(
                    color = VigilColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilColors.Border),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        filtered.forEachIndexed { idx, pool ->
                            PoolLedgerRow(pool = pool, onClick = { onSelectPool(pool) })
                            if (idx < filtered.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                    color = VigilColors.Divider,
                                    thickness = 1.dp,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Clean Attribution Footer
        item {
            CoinGeckoAttributionFooter()
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun InlineTickerItem(
    symbol: String,
    price: Double?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = symbol,
            fontFamily = VigilFonts.Mono,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = VigilColors.TextSecondary,
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = price?.let { Formatters.price(it) } ?: "--",
            fontFamily = VigilFonts.Mono,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = VigilColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PoolLedgerRow(
    pool: PoolRadarItem,
    onClick: () -> Unit,
) {
    val isHighRisk = pool.riskLevel == RiskLevel.HIGH || pool.riskLevel == RiskLevel.CRITICAL
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TokenMedallion(symbol = pool.symbol, size = 40.dp, isHighRisk = isHighRisk)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = pool.symbol,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = VigilColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${pool.dexName} · Liq ${Formatters.compactUsd(pool.liquidityUsd)}",
                    fontFamily = VigilFonts.Sans,
                    fontSize = 12.sp,
                    color = VigilColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = Formatters.price(pool.priceUsd),
                    fontFamily = VigilFonts.Mono,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = VigilColors.TextPrimary,
                )
                Text(
                    text = Formatters.pct(pool.priceChange24h),
                    fontFamily = VigilFonts.Mono,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = if (pool.priceChange24h >= 0) VigilColors.Safe else VigilColors.Danger,
                )
            }
        }

        // Bottom hairline telemetry row: 1h buy/sell ratio + bar + sell% + RiskBadge (1:1 match to target!)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "1h flow",
                fontFamily = VigilFonts.Sans,
                fontSize = 11.sp,
                color = VigilColors.TextSecondary,
            )
            OrderFlowBar(
                buys = pool.buys1h,
                sells = pool.sells1h,
                modifier = Modifier.weight(1f),
            )
            RiskBadge(level = pool.riskLevel, riskScore = pool.riskScore)
        }
    }
}
