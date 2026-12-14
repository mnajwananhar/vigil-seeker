package com.vigilseeker.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import com.vigilseeker.app.ui.components.VigilEditorialTabs
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.vigilPressable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedSafetyVerdict
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSkeletonBox
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

/**
 * External-only Wallet Watch feed grounded in DEX Screener Watchlist Picker, Phantom Selector,
 * and pump.fun Callouts Feed:
 * - Strictly tracks external Solana wallets, traders, whales, and .skr domains (own wallet is
 *   protected automatically in the background with zero manual toggle clutter).
 * - Zero stacked 2-tab pill boxes: renders one direct chronological activity feed topped by one
 *   compact 48dp selector & filter bar that scales cleanly from 1 to 100+ external addresses.
 */
internal fun LazyListScope.walletWatchLazyItems(
    state: VigilUiState,
    watchSearchQuery: String,
    onWatchSearchChange: (String) -> Unit,
    onOpenWalletsDirectory: () -> Unit,
    onSelectFilterAddress: (String?) -> Unit,
    onOpenAddWallet: () -> Unit,
    onRefreshWatchFeed: () -> Unit,
    onInspectMint: (String) -> Unit,
    onCopyBuyMint: (String) -> Unit,
) {
    val wallets = state.watchedWallets
    if (wallets.isEmpty()) {
        item(key = "wallet_watch_empty") {
            WalletWatchEmptyCard(onOpenAddWallet = onOpenAddWallet)
        }
        return
    }

    val selectedWallet = state.selectedWatchFilterAddress?.let { sel ->
        wallets.firstOrNull { it.address.equals(sel, ignoreCase = true) }
    }

    // Single compact 48dp control bar: Following picker trigger left + inline feed filter right
    item(key = "wallet_watch_control_bar") {
        WalletWatchControlBar(
            walletCount = wallets.size,
            selectedWallet = selectedWallet,
            searchQuery = watchSearchQuery,
            onOpenDirectory = onOpenWalletsDirectory,
            onClearSelectedWallet = { onSelectFilterAddress(null) },
            onSearchChange = onWatchSearchChange,
        )
    }

    val cleanFeedQuery = watchSearchQuery.trim().lowercase(Locale.US)

    // Smart Money Confluence Radar: surfaces tokens bought by 2+ distinct watched wallets within 24h (excluding honeypots & base settlement assets)
    if (selectedWallet == null && cleanFeedQuery.isEmpty() && wallets.size >= 2) {
        val nowMs = System.currentTimeMillis()
        val settlementMints = setOf(
            "So11111111111111111111111111111111111111112",
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo",
        )
        val confluenceGroups = state.walletWatchEvents
            .filter { ev ->
                ev.actionKind == WatchedActionKind.BUY &&
                    ev.targetMint.isNotBlank() &&
                    ev.targetMint !in settlementMints &&
                    (ev.blockTimeMs <= 0L || (nowMs - ev.blockTimeMs) <= 86_400_000L) &&
                    ev.safety?.verdict != WatchedSafetyVerdict.HONEYPOT &&
                    ev.safety?.riskLevel != RiskLevel.HIGH &&
                    ev.safety?.riskLevel != RiskLevel.CRITICAL
            }
            .groupBy { it.targetMint }
            .mapNotNull { (mint, buys) ->
                val distinctBuyers = buys.distinctBy { it.walletAddress.lowercase(Locale.US) }
                if (distinctBuyers.size < 2) return@mapNotNull null
                val latest = buys.maxByOrNull { it.blockTimeMs } ?: buys.first()
                SmartMoneyConfluenceItem(
                    mint = mint,
                    symbol = latest.targetSymbol.ifBlank { mint.take(4).uppercase(Locale.US) },
                    imageUrl = latest.targetImageUrl,
                    buyerLabels = distinctBuyers.map { b ->
                        b.walletLabel?.takeIf { it.isNotBlank() } ?: PriceFormatter.shortAddress(b.walletAddress, 4, 4)
                    },
                    totalBuyUsd = buys.sumOf { it.usdValue ?: 0.0 },
                    allowQuickBuy = buys.any { it.allowQuickBuy },
                )
            }
            .sortedWith(
                compareByDescending<SmartMoneyConfluenceItem> { it.buyerLabels.size }
                    .thenByDescending { it.totalBuyUsd },
            )
            .take(3)

        if (confluenceGroups.isNotEmpty()) {
            item(key = "wallet_watch_confluence") {
                SmartMoneyConfluenceCard(
                    signals = confluenceGroups,
                    currency = state.displayCurrency,
                    usdToFiatRate = state.usdToDisplayRate,
                    onInspectMint = onInspectMint,
                    onQuickSwapMint = onCopyBuyMint,
                )
            }
        }
    }

    val filteredEvents = state.walletWatchEvents.filter { ev ->
        val addrMatches = state.selectedWatchFilterAddress == null ||
            ev.walletAddress.equals(state.selectedWatchFilterAddress, ignoreCase = true)
        val queryMatches = cleanFeedQuery.isEmpty() ||
            ev.targetSymbol.lowercase(Locale.US).contains(cleanFeedQuery) ||
            (ev.walletLabel?.lowercase(Locale.US)?.contains(cleanFeedQuery) == true) ||
            ev.walletAddress.lowercase(Locale.US).contains(cleanFeedQuery) ||
            (ev.protocol?.lowercase(Locale.US)?.contains(cleanFeedQuery) == true)
        addrMatches && queryMatches
    }

    when {
        state.isLoadingWalletWatch && filteredEvents.isEmpty() -> {
            items(3, key = { "watch_skeleton_$it" }) {
                WalletWatchSkeletonCard()
            }
        }

        state.walletWatchError != null && filteredEvents.isEmpty() -> {
            item(key = "wallet_watch_error") {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = state.walletWatchError,
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                        )
                        Surface(
                            onClick = onRefreshWatchFeed,
                            shape = RoundedCornerShape(VigilRadius.sm),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.defaultMinSize(minWidth = 88.dp, minHeight = 48.dp),
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 18.dp),
                            ) {
                                Text(
                                    text = "Retry",
                                    color = VigilPalette.Volt,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }

        filteredEvents.isEmpty() -> {
            item(key = "wallet_watch_no_events") {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = if (cleanFeedQuery.isNotEmpty() || selectedWallet != null) {
                                "No matching activity"
                            } else {
                                "No recent swaps yet"
                            },
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            text = if (cleanFeedQuery.isNotEmpty() || selectedWallet != null) {
                                "Clear the wallet or token filter to view all watched activity."
                            } else {
                                "DEX swaps and wallet moves from your watched external addresses appear here automatically."
                            },
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        else -> {
            items(
                items = filteredEvents,
                key = { ev -> "watch_ev_${ev.id}" },
            ) { ev ->
                WatchedWalletEventCard(
                    event = ev,
                    currency = state.displayCurrency,
                    usdToFiatRate = state.usdToDisplayRate,
                    isWalletFiltered = selectedWallet?.address?.equals(ev.walletAddress, ignoreCase = true) == true,
                    onToggleWalletFilter = { addr ->
                        val next = if (selectedWallet?.address?.equals(addr, ignoreCase = true) == true) {
                            null
                        } else {
                            addr
                        }
                        onSelectFilterAddress(next)
                    },
                    onInspectMint = onInspectMint,
                    onCopyBuyMint = onCopyBuyMint,
                )
            }
        }
    }
}

private data class SmartMoneyConfluenceItem(
    val mint: String,
    val symbol: String,
    val imageUrl: String?,
    val buyerLabels: List<String>,
    val totalBuyUsd: Double,
    val allowQuickBuy: Boolean,
)

@Composable
private fun SmartMoneyConfluenceCard(
    signals: List<SmartMoneyConfluenceItem>,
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
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    VexMascot(
                        mood = VexMood.SAFE,
                        size = 28.dp,
                        interactive = false,
                        showShadow = false,
                    )
                    Column {
                        Text(
                            text = "Smart Money Confluence",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp,
                        )
                        Text(
                            text = "2+ watched wallets bought within 24h (exit-verified)",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            signals.forEachIndexed { idx, sig ->
                if (idx > 0) {
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                }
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
                                )
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = VigilPalette.VoltContainer,
                                ) {
                                    Text(
                                        text = "${sig.buyerLabels.size} wallets",
                                        color = VigilPalette.Volt,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            val namesText = sig.buyerLabels.take(3).joinToString(", ")
                            val volPrefix = if (sig.totalBuyUsd > 0.0) {
                                "${PriceFormatter.formatDisplayPrice(sig.totalBuyUsd, currency, usdToFiatRate)} total by "
                            } else {
                                "Bought by "
                            }
                            Text(
                                text = "$volPrefix$namesText",
                                color = VigilPalette.InkSecondary,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    if (sig.allowQuickBuy) {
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
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    } else {
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                onInspectMint(sig.mint)
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = VigilPalette.SurfaceMid,
                        ) {
                            Text(
                                text = "Inspect",
                                color = VigilPalette.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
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
private fun WalletWatchControlBar(
    walletCount: Int,
    selectedWallet: WatchedWallet?,
    searchQuery: String,
    onOpenDirectory: () -> Unit,
    onClearSelectedWallet: () -> Unit,
    onSearchChange: (String) -> Unit,
) {
    val ctx = LocalContext.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Following Selector Trigger (opens full searchable WatchedWalletsSheet directory)
        Surface(
            onClick = {
                HapticEngine.pulseTick(ctx)
                onOpenDirectory()
            },
            shape = RoundedCornerShape(VigilRadius.sm),
            color = if (selectedWallet != null) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
            modifier = Modifier.height(48.dp),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_xray),
                    contentDescription = null,
                    tint = VigilPalette.Volt,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = selectedWallet?.label
                        ?: if (walletCount == 1) "1 wallet" else "All $walletCount wallets",
                    color = if (selectedWallet != null) VigilPalette.Volt else VigilPalette.InkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                )
                Icon(
                    painter = painterResource(R.drawable.ic_v_chevron_down),
                    contentDescription = "Manage watched wallets",
                    tint = if (selectedWallet != null) VigilPalette.Volt else VigilPalette.InkMuted,
                    modifier = Modifier.size(13.dp),
                )
            }
        }

        if (selectedWallet != null) {
            Surface(
                onClick = {
                    HapticEngine.pulseTick(ctx)
                    onClearSelectedWallet()
                },
                shape = RoundedCornerShape(VigilRadius.sm),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.size(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Show all watched wallets",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        // Inline Feed Token / Wallet Search
        Surface(
            shape = RoundedCornerShape(VigilRadius.sm),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier
                .weight(1f)
                .height(48.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = if (searchQuery.isNotEmpty()) 2.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(15.dp),
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = "Filter token or wallet",
                            color = VigilPalette.InkMuted,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                        ),
                        cursorBrush = SolidColor(VigilPalette.Volt),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { onSearchChange("") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_close),
                            contentDescription = "Clear filter",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier.size(15.dp),
                        )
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
                    scrollable = false,
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (cleanQuery.isEmpty() && filterTabIndex == 0 && wallets.isNotEmpty()) {
                    item(key = "all_watched_wallets_scope") {
                        val allActive = selectedAddress == null
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = if (allActive) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 54.dp)
                                .vigilPressable(scaleDown = 0.98f) {
                                    onSelectFilterAddress(null)
                                    onDismiss()
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_xray),
                                        contentDescription = null,
                                        tint = if (allActive) VigilPalette.Volt else VigilPalette.InkSecondary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                    Text(
                                        text = "Show all watched wallets (${wallets.size})",
                                        color = if (allActive) VigilPalette.Volt else VigilPalette.InkPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                    )
                                }
                                if (allActive) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check_circle),
                                        contentDescription = "Selected",
                                        tint = VigilPalette.Volt,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                if (matchedWallets.isEmpty()) {
                    item(key = "watched_wallets_no_match") {
                        Surface(
                            shape = RoundedCornerShape(VigilRadius.md),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = if (wallets.isEmpty()) {
                                    "No external wallets followed yet"
                                } else {
                                    "No watched wallets match that filter"
                                },
                                color = VigilPalette.InkMuted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 28.dp),
                            )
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
                                        onDismiss()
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

    val (actionVerb, tagBg, tagFg) = when (event.actionKind) {
        WatchedActionKind.BUY -> Triple("Bought", VigilPalette.SafeSurface, VigilPalette.Safe)
        WatchedActionKind.SELL -> Triple("Sold", VigilPalette.DangerSurface, VigilPalette.Danger)
        WatchedActionKind.OUTFLOW -> Triple("Sent", VigilPalette.CautionSurface, VigilPalette.Caution)
        WatchedActionKind.INFLOW -> Triple("Received", VigilPalette.SafeSurface, VigilPalette.Safe)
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
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onToggleWalletFilter(event.walletAddress)
                        },
                        shape = RoundedCornerShape(VigilRadius.xs),
                        color = if (isWalletFiltered) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                        modifier = Modifier.weight(1f, fill = false),
                    ) {
                        Text(
                            text = walletName,
                            color = if (isWalletFiltered) VigilPalette.Volt else VigilPalette.InkPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = tagBg,
                    ) {
                        Text(
                            text = actionVerb,
                            color = tagFg,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                        )
                    }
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
                                    event.usdValue!!,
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
