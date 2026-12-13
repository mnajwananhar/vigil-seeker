package com.vigilseeker.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedSafetyVerdict
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletEvent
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
            Image(
                painter = painterResource(R.drawable.art_empty_watchlist),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(136.dp)
                    .clip(RoundedCornerShape(VigilRadius.md)),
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
 * Scalable ModalBottomSheet directory for managing and filtering 1 to 100+ external watched wallets
 * without stacking a second tab bar on the main Alerts screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WatchedWalletsSheet(
    wallets: List<WatchedWallet>,
    selectedAddress: String?,
    onSelectFilterAddress: (String?) -> Unit,
    onOpenAddWallet: () -> Unit,
    onEditWallet: (WatchedWallet) -> Unit,
    onToggleNotify: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var directoryQuery by remember { mutableStateOf("") }

    val cleanQuery = directoryQuery.trim().lowercase(Locale.US)
    val matchedWallets = remember(wallets, cleanQuery) {
        if (cleanQuery.isEmpty()) {
            wallets
        } else {
            wallets.filter { w ->
                w.label.lowercase(Locale.US).contains(cleanQuery) ||
                    w.address.lowercase(Locale.US).contains(cleanQuery) ||
                    (w.skrDomain?.lowercase(Locale.US)?.contains(cleanQuery) == true)
            }
        }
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
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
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
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Watched wallets (${wallets.size})",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "Tap a wallet to filter feed, or toggle push alerts",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onDismiss()
                            onOpenAddWallet()
                        },
                        shape = RoundedCornerShape(VigilRadius.sm),
                        color = VigilPalette.Volt,
                        modifier = Modifier.height(48.dp),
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

                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onDismiss()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            if (wallets.size >= 3) {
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
            }

            // "All watched wallets" reset option
            if (cleanQuery.isEmpty()) {
                val allActive = selectedAddress == null
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onSelectFilterAddress(null)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = if (allActive) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 54.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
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
                                text = "All watched wallets (${wallets.size})",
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

            if (matchedWallets.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = "No watched wallets match that search",
                        color = VigilPalette.InkMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 22.dp),
                    )
                }
            } else {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 400.dp),
                    ) {
                        itemsIndexed(
                            items = matchedWallets,
                            key = { _, w -> "sheet_watch_${w.id}" },
                        ) { idx, w ->
                            val isSelected = selectedAddress?.equals(w.address, ignoreCase = true) == true
                            val ruleSummary = buildString {
                                append(w.mode.label)
                                if (w.minUsd > 0.0) {
                                    append(", ${PriceFormatter.formatCompactUsd(w.minUsd)}+")
                                }
                                append(if (w.notifyEnabled) ", Push alerts on" else ", Feed only")
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .alpha(if (w.active) 1f else 0.58f)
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
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = w.label,
                                            color = if (isSelected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = PriceFormatter.shortAddress(w.address, 4, 4),
                                            color = VigilPalette.InkMuted,
                                            fontFamily = VigilFonts.Mono,
                                            fontSize = 11.sp,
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
                                    // 48dp Push Notification Bell Toggle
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
                                                .size(34.dp)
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

                                    // 48dp Edit / Remove Wallet Settings Trigger
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                HapticEngine.pulseTick(ctx)
                                                onDismiss()
                                                onEditWallet(w)
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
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

                            if (idx < matchedWallets.lastIndex) {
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
        }
    }
}

@Composable
private fun WatchedWalletEventCard(
    event: WatchedWalletEvent,
    isWalletFiltered: Boolean,
    onToggleWalletFilter: (String) -> Unit,
    onInspectMint: (String) -> Unit,
    onCopyBuyMint: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val isSolTarget = event.targetMint == VigilViewModel.SOL_MINT
    val walletName = event.walletLabel?.takeIf { it.isNotBlank() }
        ?: PriceFormatter.shortAddress(event.walletAddress, 4, 4)

    val (tagBg, tagFg) = when (event.actionKind) {
        WatchedActionKind.BUY -> VigilPalette.SafeSurface to VigilPalette.Safe
        WatchedActionKind.SELL -> VigilPalette.DangerSurface to VigilPalette.Danger
        WatchedActionKind.OUTFLOW -> VigilPalette.CautionSurface to VigilPalette.Caution
        WatchedActionKind.INFLOW -> VigilPalette.SafeSurface to VigilPalette.Safe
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
            // Top Meta Row: Tappable Wallet Filter Badge left + Relative Time & Solscan right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        onToggleWalletFilter(event.walletAddress)
                    },
                    shape = RoundedCornerShape(VigilRadius.xs),
                    color = if (isWalletFiltered) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                ) {
                    Text(
                        text = walletName,
                        color = if (isWalletFiltered) VigilPalette.Volt else VigilPalette.InkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = formatWatchRelativeAge(event.blockTimeMs),
                        color = VigilPalette.InkMuted,
                        fontSize = 11.5.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    if (event.explorerUrl.isNotBlank()) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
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

            // Main Token Movement Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isSolTarget) {
                        HapticEngine.pulseTick(ctx)
                        onInspectMint(event.targetMint)
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    VigilTokenAvatar(
                        symbol = event.targetSymbol,
                        imageUrl = event.targetImageUrl,
                        size = 42.dp,
                        shape = RoundedCornerShape(VigilRadius.sm),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = tagBg,
                            ) {
                                Text(
                                    text = event.actionKind.tagLabel,
                                    color = tagFg,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            Text(
                                text = event.headline,
                                color = VigilPalette.InkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = event.detailLine,
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = TextStyle(fontFeatureSettings = "tnum"),
                        )
                    }
                }

                event.usdValue?.takeIf { it > 0.0 }?.let { usd ->
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (usd >= 1000.0) PriceFormatter.formatCompactUsd(usd) else PriceFormatter.formatUsdPrice(usd),
                        color = VigilPalette.InkPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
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

            // Safety-Gated Contextual Actions (>= 44-48dp comfortable thumb height)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when {
                    event.allowQuickBuy && !isSolTarget -> {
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
                                    text = "Copy buy",
                                    color = VigilPalette.OnVolt,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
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

                    event.actionKind == WatchedActionKind.BUY && !isSolTarget -> {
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
                                    text = "High risk, inspect before trading",
                                    color = VigilPalette.Danger,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    !isSolTarget -> {
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                onInspectMint(event.targetMint)
                            },
                            shape = RoundedCornerShape(VigilRadius.sm),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .weight(1f)
                                .height(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = "Inspect ${event.targetSymbol}",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (event.explorerUrl.isNotBlank()) {
                            Surface(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(event.explorerUrl)))
                                    }
                                },
                                shape = RoundedCornerShape(VigilRadius.sm),
                                color = VigilPalette.SurfaceMid,
                                modifier = Modifier
                                    .weight(0.75f)
                                    .height(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "View tx",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Medium,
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
