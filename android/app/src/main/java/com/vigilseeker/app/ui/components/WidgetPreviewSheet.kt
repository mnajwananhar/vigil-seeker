package com.vigilseeker.app.ui.components

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
@OptIn(ExperimentalMaterial3Api::class)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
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

    val oemName = Build.MANUFACTURER.orEmpty()
    val isRestrictedOem = oemName.contains("xiaomi", ignoreCase = true) ||
        oemName.contains("redmi", ignoreCase = true) ||
        oemName.contains("poco", ignoreCase = true) ||
        oemName.contains("oppo", ignoreCase = true) ||
        oemName.contains("vivo", ignoreCase = true)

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

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = VigilPalette.Canvas,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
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
                    text = "Home screen widget",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                )
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.size(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Close widget configuration",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            // Borderless Underlined Editorial Mode Selector (Zero 50/50 Boxed Pill Slop)
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    WidgetModeUnderlineItem(
                        label = "Wallet portfolio",
                        active = effectivePortfolioTab,
                        onClick = { onSelectMode(WidgetDisplayMode.PORTFOLIO) },
                    )
                    WidgetModeUnderlineItem(
                        label = "Watched tokens",
                        active = !effectivePortfolioTab,
                        onClick = { onSelectMode(WidgetDisplayMode.WATCHLIST) },
                    )
                }
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
            }

            // Live Compose Preview Mirroring widget_vigil_home.xml with Real Data
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(VigilRadius.lg))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1F1915), Color(0xFF110F0D), Color(0xFF1A1410)),
                        ),
                    )
                    .padding(16.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFF0E0D0C),
                    shadowElevation = 10.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        val walletTitle = if (effectivePortfolioTab) {
                            if (walletConnected) {
                                val base = state.walletSkrDomain?.takeIf { it.isNotBlank() }
                                    ?: PriceFormatter.shortAddress(state.walletAddress.orEmpty(), 4, 4)
                                if (state.solanaCluster == "devnet") "$base (Devnet)" else base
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    painter = painterResource(R.drawable.ic_vigil_logo),
                                    contentDescription = null,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(7.dp))
                                Text(
                                    text = walletTitle,
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text("Edit", color = VigilPalette.InkSecondary, fontSize = 11.sp)
                                Text(
                                    text = "Sync",
                                    color = VigilPalette.Volt,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        if (effectivePortfolioTab) {
                            if (!walletConnected) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Connect your Solana wallet to mirror your live balance and held tokens here.",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                )
                            } else {
                                val xray = state.ownWalletXray
                                val totalUsd = xray?.totalValueUsd
                                    ?: ((state.solBalanceCluster ?: 0.0) * state.market.solPriceUsd)
                                val deltaPct = xray?.change24hPct ?: 0.0
                                val deltaUsd = xray?.change24hUsd ?: 0.0
                                val isUp = deltaPct >= 0.0
                                val signedUsd = if (abs(deltaUsd) >= 0.01) {
                                    val p = if (deltaUsd >= 0.0) "+" else "-"
                                    " ($p${PriceFormatter.formatCompactUsd(abs(deltaUsd))})"
                                } else {
                                    ""
                                }

                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = PriceFormatter.formatUsdPrice(totalUsd),
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontSize = 21.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(if (isUp) VigilPalette.SafeSurface else VigilPalette.DangerSurface)
                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = "${PriceFormatter.formatSignedPct(deltaPct)}$signedUsd",
                                            color = if (isUp) VigilPalette.Safe else VigilPalette.Danger,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                val heldRows = xray?.holdings
                                    ?.filter { !it.isSpamOrDust && it.balance > 0.0 }
                                    ?.sortedByDescending { it.valueUsd }
                                    ?.take(3)
                                    .orEmpty()

                                Spacer(Modifier.height(8.dp))
                                if (heldRows.isEmpty()) {
                                    Text(
                                        text = if (state.isScanningOwnWallet) {
                                            "Scanning wallet holdings..."
                                        } else {
                                            "No tokens held on ${if (state.solanaCluster == "devnet") "Devnet" else "Mainnet"} yet."
                                        },
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                    )
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        heldRows.forEach { h ->
                                            WidgetPreviewRow(
                                                symbol = h.symbol,
                                                subtitle = "${PriceFormatter.formatTokenQty(h.balance)} ${h.symbol}",
                                                imageUrl = h.imageUrl,
                                                primaryRight = PriceFormatter.formatUsdPrice(h.valueUsd),
                                                deltaPct = h.priceChange24h,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(Modifier.height(8.dp))
                            val watchRows = state.widgetWatchEntries.take(4)
                            if (watchRows.isEmpty()) {
                                Text(
                                    text = "Add 1 to 4 Solana tokens below to display them on your widget.",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            } else {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    watchRows.forEach { entry ->
                                        WidgetPreviewRow(
                                            symbol = entry.symbol,
                                            subtitle = entry.name,
                                            imageUrl = entry.imageUrl,
                                            primaryRight = if (entry.priceUsd > 0.0) {
                                                PriceFormatter.formatUsdPrice(entry.priceUsd)
                                            } else {
                                                "--"
                                            },
                                            deltaPct = entry.change24hPct,
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Data by CoinGecko", color = VigilPalette.InkMuted, fontSize = 10.sp)
                            Text("Live", color = VigilPalette.InkMuted, fontSize = 10.sp)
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
                                                text = PriceFormatter.formatUsdPrice(entry.priceUsd),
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

            // Primary Action CTA (Sync existing widget OR Pin to home screen)
            Button(
                onClick = {
                    if (hasPinnedWidget) {
                        onSyncWidgetNow()
                    } else {
                        HapticEngine.pulseConfirm(ctx)
                        onPinWidget()
                    }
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
                    text = if (hasPinnedWidget) "Update widget now" else "Pin to home screen",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
            }

            if (hasPinnedWidget) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onPinWidget()
                    },
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = "Add another widget to home screen",
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            // Honest OEM guidance (HyperOS / MIUI / Samsung / Pixel)
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = if (isRestrictedOem) {
                            "Using $oemName / HyperOS?"
                        } else {
                            "If your launcher does not show a prompt"
                        },
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "1. Long-press an empty space on your home screen\n2. Tap Widgets and find VIGIL\n3. Drag the VIGIL card onto your screen\n(On Xiaomi/HyperOS, enable Home screen shortcuts in App Info.)",
                        color = VigilPalette.InkSecondary,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                    )
                    Surface(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", ctx.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { ctx.startActivity(intent) }
                        },
                        shape = RoundedCornerShape(VigilRadius.sm),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Open app settings",
                                color = VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun WidgetModeUnderlineItem(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Bottom,
        modifier = Modifier
            .height(48.dp)
            .clip(RoundedCornerShape(VigilRadius.xs))
            .clickable(onClick = onClick)
            .padding(horizontal = 2.dp),
    ) {
        Text(
            text = label,
            color = if (active) VigilPalette.InkPrimary else VigilPalette.InkMuted,
            fontSize = 14.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .width(if (active) 36.dp else 0.dp)
                .height(2.5.dp)
                .clip(CircleShape)
                .background(VigilPalette.Volt),
        )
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
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatar(
            symbol = symbol,
            imageUrl = imageUrl,
            size = 22.dp,
            shape = CircleShape,
        )
        Spacer(Modifier.width(9.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = symbol,
                color = VigilPalette.InkPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = VigilPalette.InkMuted,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = primaryRight,
                color = VigilPalette.InkPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                text = PriceFormatter.formatSignedPct(deltaPct),
                color = if (isUp) VigilPalette.Safe else VigilPalette.Danger,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun WidgetSearchCandidateRow(
    pool: PoolRadarItem,
    alreadyAdded: Boolean,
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
                text = PriceFormatter.formatUsdPrice(pool.priceUsd),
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
