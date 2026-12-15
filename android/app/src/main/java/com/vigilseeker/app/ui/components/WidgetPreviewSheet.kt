package com.vigilseeker.app.ui.components

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.WidgetDisplayMode
import com.vigilseeker.app.data.WidgetTokenEntry
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.widget.VigilHomeWidgetProvider
import kotlin.math.abs

/**
 * Interactive Home Screen Widget configuration & live preview sheet.
 * Supports two user-controlled modes:
 * 1. Wallet portfolio (mirrors live connected wallet net worth, 24h delta, and top held tokens)
 * 2. Watched tokens (mirrors up to 4 user-selected Solana tokens with inline search & quick-pin)
 */
@Composable
fun WidgetPreviewSheet(
    state: VigilUiState,
    onSelectMode: (WidgetDisplayMode) -> Unit,
    onAddWatchToken: (mint: String, symbol: String, name: String, imageUrl: String?, priceUsd: Double, change24hPct: Double) -> Unit,
    onRemoveWatchToken: (String) -> Unit,
    onMoveWatchTokenUp: (String) -> Unit,
    onResetWatchToAuto: () -> Unit,
    onSearchTokens: (String) -> Unit,
    onConnectWallet: () -> Unit,
    onPinWidget: () -> Unit,
    onSyncWidgetNow: () -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    var searchQuery by rememberSaveable { mutableStateOf("") }

    val hasPinnedWidget = remember(state.showWidgetPreviewSheet) {
        runCatching {
            val mgr = AppWidgetManager.getInstance(ctx)
            mgr.getAppWidgetIds(ComponentName(ctx, VigilHomeWidgetProvider::class.java)).isNotEmpty()
        }.getOrDefault(false)
    }

    val walletConnected = !state.walletAddress.isNullOrBlank()
    val effectivePortfolioTab = when (state.widgetMode) {
        WidgetDisplayMode.PORTFOLIO -> true
        WidgetDisplayMode.WATCHLIST -> false
        WidgetDisplayMode.AUTO -> walletConnected
    }

    val quickAddCandidates = remember(
        state.ownWalletXray,
        state.watchlistPools,
        state.alerts,
        state.exitPlans,
        state.widgetWatchMints,
        state.market,
    ) {
        val pinnedLower = state.widgetWatchMints.map { it.lowercase() }.toSet()
        val seen = HashSet<String>(pinnedLower)
        buildList {
            state.ownWalletXray?.holdings
                ?.filter { !it.isSpamOrDust && it.balance > 0.0 }
                ?.forEach { h ->
                    if (seen.add(h.mint.lowercase())) {
                        add(
                            WidgetTokenEntry(
                                mint = h.mint,
                                symbol = h.symbol,
                                name = h.name,
                                imageUrl = h.imageUrl,
                                priceUsd = h.priceUsd,
                                change24hPct = h.priceChange24h,
                            ),
                        )
                    }
                }
            state.watchlistPools.forEach { p ->
                if (seen.add(p.tokenAddress.lowercase())) {
                    add(
                        WidgetTokenEntry(
                            mint = p.tokenAddress,
                            symbol = p.symbol,
                            name = p.name,
                            imageUrl = p.imageUrl,
                            priceUsd = p.priceUsd,
                            change24hPct = p.priceChange24h,
                        ),
                    )
                }
            }
            state.exitPlans.filter { it.active }.forEach { ep ->
                if (seen.add(ep.tokenAddress.lowercase())) {
                    add(
                        WidgetTokenEntry(
                            mint = ep.tokenAddress,
                            symbol = ep.symbol,
                            name = ep.name,
                            imageUrl = ep.imageUrl,
                            priceUsd = ep.lastObservedPriceUsd,
                            change24hPct = 0.0,
                        ),
                    )
                }
            }
            state.alerts.filter { it.active }.forEach { al ->
                if (seen.add(al.tokenAddress.lowercase())) {
                    add(
                        WidgetTokenEntry(
                            mint = al.tokenAddress,
                            symbol = al.symbol,
                            name = al.symbol,
                            imageUrl = al.imageUrl,
                            priceUsd = al.lastValue,
                            change24hPct = 0.0,
                        ),
                    )
                }
            }
            val solMint = "So11111111111111111111111111111111111111112"
            if (seen.add(solMint.lowercase())) {
                add(
                    WidgetTokenEntry(
                        mint = solMint,
                        symbol = "SOL",
                        name = "Solana",
                        imageUrl = state.market.solImageUrl,
                        priceUsd = state.market.solPriceUsd,
                        change24hPct = state.market.solChange24h,
                    ),
                )
            }
        }.take(10)
    }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            VigilSubScreenHeader(
                title = "Home screen widget",
                subtitle = "Live balance or up to 4 watched Solana tokens",
                onBack = onDismiss,
            )

            // Smooth Spring-Sliding Editorial Mode Selector
            VigilEditorialTabs(
                tabs = listOf("Wallet portfolio", "Watched tokens"),
                selectedIndex = if (effectivePortfolioTab) 0 else 1,
                onSelect = { idx ->
                    onSelectMode(if (idx == 0) WidgetDisplayMode.PORTFOLIO else WidgetDisplayMode.WATCHLIST)
                },
                scrollable = false,
            )

            // Live Compose Preview Mirroring the redesigned Obsidian-Ember widget_vigil_home.xml 1:1
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(26.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF281A13), Color(0xFF14110F), Color(0xFF1F1611)),
                        ),
                    )
                    .padding(14.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color.Transparent,
                    border = BorderStroke(1.dp, Color(0xFF38281F)),
                    shadowElevation = 12.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(Color(0xFF241710), Color(0xFF13100E), Color(0xFF0C0B0A)),
                                ),
                            )
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        val walletTitle = if (effectivePortfolioTab) {
                            if (walletConnected) {
                                state.walletSkrDomain?.takeIf { it.isNotBlank() }
                                    ?: PriceFormatter.shortAddress(state.walletAddress.orEmpty(), 4, 4)
                            } else {
                                "Connect wallet"
                            }
                        } else {
                            "Watched tokens"
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.ic_vigil_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = walletTitle,
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (effectivePortfolioTab && walletConnected && state.solanaCluster == "devnet") {
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = "DEVNET",
                                        color = VigilPalette.Caution,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.0.sp,
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        onSyncWidgetNow()
                                    },
                                    shape = CircleShape,
                                    color = Color(0xFF221C18),
                                    border = BorderStroke(0.75.dp, Color(0xFF3A2F28)),
                                    modifier = Modifier.size(28.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_refresh),
                                            contentDescription = "Refresh widget",
                                            tint = Color(0xFFC9C0B5),
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = Color(0xFF221C18),
                                    border = BorderStroke(0.75.dp, Color(0xFF3A2F28)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_v_edit),
                                            contentDescription = null,
                                            tint = Color(0xFFC9C0B5),
                                            modifier = Modifier.size(11.dp),
                                        )
                                        Text(
                                            text = "Edit",
                                            color = Color(0xFFE2DBD0),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }

                        if (effectivePortfolioTab) {
                            if (!walletConnected) {
                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF171412),
                                    border = BorderStroke(0.75.dp, Color(0xFF2B231E)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = "Connect your Solana wallet to mirror your live balance and held tokens right on your home screen.",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 17.sp,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                            } else {
                                val xray = state.ownWalletXray
                                val totalUsd = xray?.totalValueUsd
                                    ?: ((state.solBalanceCluster ?: 0.0) * state.market.solPriceUsd)
                                val deltaPct = xray?.change24hPct ?: 0.0
                                val deltaUsd = xray?.change24hUsd ?: 0.0
                                val isUp = deltaPct >= 0.0
                                val signedFiat = if (!state.hideBalances && abs(deltaUsd) >= 0.01) {
                                    val p = if (deltaUsd >= 0.0) "+" else "-"
                                    val formatted = if (abs(deltaUsd) < 1_000.0) {
                                        PriceFormatter.formatDisplayPrice(abs(deltaUsd), state.displayCurrency, state.usdToDisplayRate)
                                    } else {
                                        PriceFormatter.formatCompactDisplay(abs(deltaUsd), state.displayCurrency, state.usdToDisplayRate)
                                    }
                                    " ($p$formatted)"
                                } else {
                                    ""
                                }

                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = PriceFormatter.formatDisplayPrice(
                                        usdPrice = totalUsd,
                                        currency = state.displayCurrency,
                                        usdToFiatRate = state.usdToDisplayRate,
                                        masked = state.hideBalances,
                                    ),
                                    color = Color(0xFFFAF6EE),
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 27.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = (-0.6).sp,
                                    style = TextStyle(fontFeatureSettings = "tnum"),
                                )
                                Spacer(Modifier.height(5.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${PriceFormatter.formatSignedPct(deltaPct)}$signedFiat",
                                        color = if (isUp) VigilPalette.Safe else VigilPalette.Danger,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                    Text(
                                        text = "24h",
                                        color = Color(0xFF8D867D),
                                        fontSize = 11.sp,
                                    )
                                }

                                val heldRows = xray?.holdings
                                    ?.filter { !it.isSpamOrDust && it.balance > 0.0 }
                                    ?.sortedByDescending { it.valueUsd }
                                    ?.take(3)
                                    .orEmpty()

                                Spacer(Modifier.height(10.dp))
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = Color(0xFF171412),
                                    border = BorderStroke(0.75.dp, Color(0xFF2B231E)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    if (heldRows.isEmpty()) {
                                        Text(
                                            text = if (state.isScanningOwnWallet) {
                                                "Scanning wallet holdings..."
                                            } else {
                                                "No tokens held on ${if (state.solanaCluster == "devnet") "Devnet" else "Mainnet"} yet."
                                            },
                                            color = VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(12.dp),
                                        )
                                    } else {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 11.dp, vertical = 6.dp),
                                        ) {
                                            heldRows.forEachIndexed { idx, h ->
                                                if (idx > 0) {
                                                    HorizontalDivider(color = Color(0xFF241F1B), thickness = 0.75.dp)
                                                }
                                                WidgetPreviewRow(
                                                    symbol = h.symbol,
                                                    subtitle = if (state.hideBalances) {
                                                        "${PriceFormatter.MASKED_SHORT} ${h.symbol}"
                                                    } else {
                                                        "${PriceFormatter.formatTokenQty(h.balance)} ${h.symbol}"
                                                    },
                                                    imageUrl = h.imageUrl,
                                                    primaryRight = PriceFormatter.formatDisplayPrice(
                                                        usdPrice = h.valueUsd,
                                                        currency = state.displayCurrency,
                                                        usdToFiatRate = state.usdToDisplayRate,
                                                        masked = state.hideBalances,
                                                    ),
                                                    deltaPct = h.priceChange24h,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.height(10.dp))
                            val watchRows = state.widgetWatchEntries.take(4)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF171412),
                                border = BorderStroke(0.75.dp, Color(0xFF2B231E)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                if (watchRows.isEmpty()) {
                                    Text(
                                        text = "Add 1 to 4 Solana tokens below to display them on your widget.",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 11.dp, vertical = 6.dp),
                                    ) {
                                        watchRows.forEachIndexed { idx, entry ->
                                            if (idx > 0) {
                                                HorizontalDivider(color = Color(0xFF241F1B), thickness = 0.75.dp)
                                            }
                                            WidgetPreviewRow(
                                                symbol = entry.symbol,
                                                subtitle = entry.name,
                                                imageUrl = entry.imageUrl,
                                                primaryRight = if (entry.priceUsd > 0.0) {
                                                    PriceFormatter.formatDisplayPrice(
                                                        usdPrice = entry.priceUsd,
                                                        currency = state.displayCurrency,
                                                        usdToFiatRate = state.usdToDisplayRate,
                                                    )
                                                } else {
                                                    "--"
                                                },
                                                deltaPct = entry.change24hPct,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Data by CoinGecko", color = Color(0xFF7A736A), fontSize = 10.5.sp)
                            Text("Live", color = Color(0xFF7A736A), fontSize = 10.5.sp)
                        }
                    }
                }
            }

            if (effectivePortfolioTab && !walletConnected) {
                Button(
                    onClick = {
                        onDismiss()
                        onConnectWallet()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(VigilRadius.md),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.SurfaceMid,
                        contentColor = VigilPalette.InkPrimary,
                    ),
                ) {
                    Text("Connect wallet first", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Interactive Token Picker when Watched Tokens mode is selected
            if (!effectivePortfolioTab) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Tokens on widget (${state.widgetWatchEntries.size}/4)",
                            color = VigilPalette.InkPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (state.widgetHasCustomPins) {
                            Text(
                                text = "Use my watchlist",
                                color = VigilPalette.Volt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .clickable { onResetWatchToAuto() }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                            )
                        }
                    }

                    if (state.widgetWatchEntries.isNotEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                state.widgetWatchEntries.forEachIndexed { idx, entry ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        VigilTokenAvatar(
                                            symbol = entry.symbol,
                                            imageUrl = entry.imageUrl,
                                            size = 30.dp,
                                            shape = CircleShape,
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = entry.symbol,
                                                color = VigilPalette.InkPrimary,
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = entry.name,
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        if (entry.priceUsd > 0.0) {
                                            Text(
                                                text = PriceFormatter.formatDisplayPrice(
                                                    entry.priceUsd,
                                                    state.displayCurrency,
                                                    state.usdToDisplayRate,
                                                ),
                                                color = VigilPalette.InkSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Spacer(Modifier.width(4.dp))
                                        }
                                        if (idx > 0) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .clickable { onMoveWatchTokenUp(entry.mint) },
                                            ) {
                                                Text(
                                                    text = "↑",
                                                    color = VigilPalette.InkSecondary,
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(CircleShape)
                                                .clickable { onRemoveWatchToken(entry.mint) },
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_close),
                                                contentDescription = "Remove ${entry.symbol} from widget",
                                                tint = VigilPalette.InkSecondary,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                    if (idx < state.widgetWatchEntries.lastIndex) {
                                        HorizontalDivider(
                                            color = VigilPalette.Hairline,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.widgetWatchEntries.size < 4) {
                        // Borderless Tonal Search Bar to add ANY Solana token (USDG, cbBTC, JUP, etc.)
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = null,
                                    tint = VigilPalette.InkMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Search token or paste Solana address",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 13.sp,
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { q ->
                                            searchQuery = q
                                            onSearchTokens(q)
                                        },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = VigilPalette.InkPrimary,
                                            fontSize = 13.sp,
                                        ),
                                        cursorBrush = SolidColor(VigilPalette.Volt),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (state.isSearchingWidgetTokens) {
                                    CircularProgressIndicator(
                                        color = VigilPalette.Volt,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp),
                                    )
                                } else if (searchQuery.isNotEmpty()) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                searchQuery = ""
                                                onSearchTokens("")
                                            },
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = "Clear search",
                                            tint = VigilPalette.InkMuted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }

                        if (searchQuery.trim().length >= 2 && state.widgetSearchResults.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(VigilRadius.md),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    val pinnedSet = state.widgetWatchMints.map { it.lowercase() }.toSet()
                                    state.widgetSearchResults.take(6).forEachIndexed { idx, pool ->
                                        val already = pool.tokenAddress.lowercase() in pinnedSet
                                        WidgetSearchCandidateRow(
                                            pool = pool,
                                            alreadyAdded = already,
                                            currency = state.displayCurrency,
                                            usdToFiatRate = state.usdToDisplayRate,
                                            onAdd = {
                                                onAddWatchToken(
                                                    pool.tokenAddress,
                                                    pool.symbol,
                                                    pool.name,
                                                    pool.imageUrl,
                                                    pool.priceUsd,
                                                    pool.priceChange24h,
                                                )
                                                searchQuery = ""
                                                onSearchTokens("")
                                            },
                                        )
                                        if (idx < state.widgetSearchResults.take(6).lastIndex) {
                                            HorizontalDivider(
                                                color = VigilPalette.Hairline,
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(horizontal = 14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (searchQuery.trim().length >= 2 && !state.isSearchingWidgetTokens) {
                            Text(
                                text = "No Solana tokens found. Try another ticker or paste the mint address.",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        } else if (quickAddCandidates.isNotEmpty()) {
                            Text(
                                text = "Quick add from your wallet & watchlist",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                quickAddCandidates.forEach { cand ->
                                    Surface(
                                        onClick = {
                                            onAddWatchToken(
                                                cand.mint,
                                                cand.symbol,
                                                cand.name,
                                                cand.imageUrl,
                                                cand.priceUsd,
                                                cand.change24hPct,
                                            )
                                        },
                                        shape = RoundedCornerShape(VigilRadius.full),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.height(48.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                                        ) {
                                            VigilTokenAvatar(
                                                symbol = cand.symbol,
                                                imageUrl = cand.imageUrl,
                                                size = 20.dp,
                                                shape = CircleShape,
                                            )
                                            Text(
                                                text = "+ ${cand.symbol}",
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

            // Primary Action CTA (widget auto-syncs on every preference or token change)
            Button(
                onClick = {
                    HapticEngine.pulseConfirm(ctx)
                    onPinWidget()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(VigilRadius.md),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_v_overlay),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasPinnedWidget) "Add another widget to home screen" else "Pin to home screen",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            // Clean concise placement hint without clunky multi-button box
            Text(
                text = "Changes sync automatically to your home screen widget. You can also add VIGIL manually from your launcher's Widgets drawer.",
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun WidgetPreviewRow(
    symbol: String,
    subtitle: String,
    imageUrl: String?,
    primaryRight: String,
    deltaPct: Double,
) {
    val isUp = deltaPct >= 0.0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatar(
            symbol = symbol,
            imageUrl = imageUrl,
            size = 30.dp,
            shape = CircleShape,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = symbol,
                color = VigilPalette.InkPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Color(0xFF968F85),
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = primaryRight,
                color = VigilPalette.InkPrimary,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
            Text(
                text = PriceFormatter.formatSignedPct(deltaPct),
                color = if (isUp) VigilPalette.Safe else VigilPalette.Danger,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
    }
}

@Composable
private fun WidgetSearchCandidateRow(
    pool: PoolRadarItem,
    alreadyAdded: Boolean,
    currency: com.vigilseeker.app.data.DisplayCurrency = com.vigilseeker.app.data.DisplayCurrency.USD,
    usdToFiatRate: Double = 1.0,
    onAdd: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clickable(enabled = !alreadyAdded, onClick = onAdd)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatarWithSafety(
            symbol = pool.symbol,
            imageUrl = pool.imageUrl,
            riskLevel = pool.riskLevel,
            size = 32.dp,
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = pool.symbol,
                color = VigilPalette.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = pool.name,
                color = VigilPalette.InkMuted,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (pool.priceUsd > 0.0) {
            Text(
                text = PriceFormatter.formatDisplayPrice(pool.priceUsd, currency, usdToFiatRate),
                color = VigilPalette.InkSecondary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = if (alreadyAdded) "Added" else "+ Add",
            color = if (alreadyAdded) VigilPalette.InkMuted else VigilPalette.Volt,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
