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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.NewsScope
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.NewsCompactArticle
import com.vigilseeker.app.ui.components.NewsLeadArticle
import com.vigilseeker.app.ui.components.NewsSkeletonRow
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilEditorialTabs
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.PriceFormatter

/**
 * Tab 0 (Leftmost): Dedicated Editorial Crypto & Solana Ecosystem News Screen.
 * Powered by CoinGecko News with tappable Solana token chips that open the live Security Dossier,
 * instant headline/source/ticker filtering, pull-to-refresh, and infinite scroll.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsScreen(
    state: VigilUiState,
    onOpenVaultTab: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectNewsScope: (NewsScope) -> Unit,
    onRefreshNews: () -> Unit,
    onLoadMoreNews: () -> Unit,
    onInspectTokenMint: (String) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    var filterQuery by rememberSaveable { mutableStateOf("") }

    val trimmedFilter = filterQuery.trim()
    val filteredArticles = remember(state.newsArticles, trimmedFilter) {
        if (trimmedFilter.isEmpty()) {
            state.newsArticles
        } else {
            state.newsArticles.filter { art ->
                art.title.contains(trimmedFilter, ignoreCase = true) ||
                    art.sourceName.contains(trimmedFilter, ignoreCase = true) ||
                    art.relatedTokens.any { tok ->
                        tok.symbol.contains(trimmedFilter, ignoreCase = true)
                    }
            }
        }
    }

    val shouldLoadMore by remember(
        state.newsHasMore,
        state.isLoadingNews,
        state.isLoadingMoreNews,
        trimmedFilter,
    ) {
        derivedStateOf {
            if (trimmedFilter.isNotEmpty() || !state.newsHasMore || state.isLoadingNews || state.isLoadingMoreNews) {
                false
            } else {
                val total = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 5 && lastVisible >= total - 3
            }
        }
    }

    LaunchedEffect(state.newsScope) {
        listState.scrollToItem(0)
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMoreNews()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Unified Top Brand Header — Aperture-V Emblem + "News" left; Wallet chip + Settings right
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
                    text = "News",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = (-0.5).sp,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (state.walletAddress != null) {
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenVaultTab() }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_nav_wallet),
                            contentDescription = "Wallet",
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = state.walletSkrDomain
                                ?: PriceFormatter.shortAddress(state.walletAddress, 4, 4),
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 132.dp),
                        )
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onOpenVaultTab() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_nav_wallet),
                                contentDescription = "Wallet",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "Connect",
                                color = VigilPalette.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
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

        // 2. Borderless Tonal Headline / Ticker Filter Bar
        Surface(
            shape = RoundedCornerShape(VigilRadius.sm),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .height(46.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Filter news",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (filterQuery.isEmpty()) {
                        Text(
                            text = "Filter headlines, sources, or tickers",
                            color = VigilPalette.InkMuted,
                            fontSize = 14.sp,
                            maxLines = 1,
                        )
                    }
                    BasicTextField(
                        value = filterQuery,
                        onValueChange = { filterQuery = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = VigilPalette.InkPrimary,
                            fontSize = 14.sp,
                        ),
                        cursorBrush = SolidColor(VigilPalette.Volt),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = { keyboard?.hide() },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (filterQuery.isNotEmpty()) {
                    IconButton(onClick = { filterQuery = "" }) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear filter",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // 3. Spring-Gliding Editorial Scope Strip (Solana | All crypto)
        val scopes = NewsScope.entries
        val selectedScopeIndex = scopes.indexOf(state.newsScope).coerceAtLeast(0)
        VigilEditorialTabs(
            tabs = scopes.map { it.label },
            selectedIndex = selectedScopeIndex,
            onSelect = { idx -> onSelectNewsScope(scopes[idx]) },
            spacing = 24.dp,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        // 4. Editorial News Feed with Pull-to-Refresh & Infinite Pagination
        PullToRefreshBox(
            isRefreshing = state.isLoadingNews && state.newsArticles.isNotEmpty(),
            onRefresh = onRefreshNews,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 136.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                when {
                    state.isLoadingNews && state.newsArticles.isEmpty() -> {
                        items(6) { NewsSkeletonRow() }
                    }

                    state.newsError != null && state.newsArticles.isEmpty() -> {
                        item(key = "news_error") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 32.dp, vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                VexMascot(mood = VexMood.OFFLINE, size = 104.dp)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = "News unavailable right now",
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Check your connection or pull down to refresh.",
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    filteredArticles.isEmpty() -> {
                        item(key = "news_empty") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 32.dp, vertical = 48.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                VexMascot(
                                    mood = if (trimmedFilter.isNotEmpty()) VexMood.SCAN else VexMood.CALM,
                                    size = 108.dp,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = if (trimmedFilter.isNotEmpty()) "No matching stories" else "No stories loaded yet",
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = if (trimmedFilter.isNotEmpty()) {
                                        "Try another keyword, publisher, or token symbol."
                                    } else {
                                        "Pull down to check the latest market stories."
                                    },
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                )
                                if (trimmedFilter.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Button(
                                        onClick = { filterQuery = "" },
                                        shape = RoundedCornerShape(VigilRadius.full),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VigilPalette.Volt,
                                            contentColor = VigilPalette.OnVolt,
                                        ),
                                    ) {
                                        Text(
                                            text = "Clear filter",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        itemsIndexed(
                            items = filteredArticles,
                            key = { idx, art -> "news_${art.id}_$idx" },
                        ) { idx, article ->
                            if (idx == 0 && trimmedFilter.isEmpty()) {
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
                            if (idx < filteredArticles.lastIndex) {
                                HorizontalDivider(
                                    color = VigilPalette.Hairline,
                                    thickness = 0.5.dp,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }

                if (trimmedFilter.isEmpty() && filteredArticles.isNotEmpty()) {
                    item(key = "news_pagination_footer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp, horizontal = 16.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                state.isLoadingMoreNews -> {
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
                                            text = "Loading page ${state.newsPage + 1}",
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 12.sp,
                                        )
                                    }
                                }
                                state.newsHasMore -> {
                                    Surface(
                                        shape = RoundedCornerShape(VigilRadius.full),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(VigilRadius.full))
                                            .clickable { onLoadMoreNews() },
                                    ) {
                                        Text(
                                            text = "Load more stories",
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

                item(key = "news_cg_footer") {
                    CoinGeckoFooter(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
    }
}
