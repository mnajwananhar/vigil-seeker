package com.vigilseeker.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletHoldingXray
import com.vigilseeker.app.data.WalletPnlSummary
import com.vigilseeker.app.data.WalletTxKind
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilPortfolioHealthGauge
import com.vigilseeker.app.ui.components.VigilSkeletonBox
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.VigilTokenAvatarWithSafety
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

private enum class WalletSectionTab(val label: String) {
    TOKENS("Tokens"),
    HISTORY("History"),
}

private enum class HistoryFilter(val label: String) {
    ALL("All"),
    SWAPS("Swaps"),
    SENT("Sent"),
    RECEIVED("Received"),
}

/**
 * Tab 4: Wallet — Seeker Pass Hero, Tokens Protection, Real On-Chain Wallet History,
 * Inspected Wallet Lookup (Holdings + History), and Full Transaction Detail Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    state: VigilUiState,
    onOpenSettings: () -> Unit,
    onConnect: () -> Unit,
    onRefreshWallet: () -> Unit,
    onOpenReceive: () -> Unit,
    onOpenPay: () -> Unit,
    onRetryOwnScan: () -> Unit,
    onRefreshOwnHistory: () -> Unit,
    onLoadMoreOwnHistory: () -> Unit,
    onRefreshExternalHistory: () -> Unit,
    onLoadMoreExternalHistory: () -> Unit,
    onInspectSampleWhale: () -> Unit,
    onXrayAddressChange: (String) -> Unit,
    onRunXray: (String) -> Unit,
    onInspectHoldingMint: (String) -> Unit,
    onCopyFeedback: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val lookupFocus = remember { FocusRequester() }

    var activeSectionTab by remember { mutableStateOf(WalletSectionTab.TOKENS) }
    var ownHistoryFilter by remember { mutableStateOf(HistoryFilter.ALL) }
    var externalSubTab by remember(state.walletXray?.address) { mutableStateOf(WalletSectionTab.TOKENS) }
    var selectedTxDetail by remember { mutableStateOf<WalletHistoryItem?>(null) }
    var showExternalLookup by remember { mutableStateOf(false) }
    val lookupExpanded = showExternalLookup || state.walletXray != null || state.isScanningXray

    // Merge live on-chain history with local VIGIL signed receipts (deduplicated by signature)
    val mergedOwnHistory = remember(state.ownWalletHistory, state.activityReceipts, state.solanaCluster) {
        val seen = HashSet<String>()
        val list = mutableListOf<WalletHistoryItem>()
        state.ownWalletHistory.forEach { item ->
            if (seen.add(item.signature)) list += item
        }
        state.activityReceipts
            .filter { it.cluster.equals(state.solanaCluster, ignoreCase = true) || it.type == "PASS_VERIFY" }
            .forEach { rec ->
                if (rec.signatureBase58.isBlank() || seen.add(rec.signatureBase58)) {
                    list += receiptToHistoryItem(rec)
                }
            }
        list.sortedByDescending { it.blockTimeMs }
    }

    PullToRefreshBox(
        isRefreshing = state.walletAddress != null && (state.isCheckingSgt || state.isLoadingOwnHistory),
        onRefresh = {
            HapticEngine.pulseTick(ctx)
            if (state.walletAddress != null) {
                onRefreshWallet()
            } else if (state.walletXray != null) {
                onRunXray(state.walletXray.address)
            }
        },
        modifier = Modifier
            .fillMaxSize()
            .background(VigilPalette.Canvas),
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = VigilSpacing.bottomDockClearance + 18.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            // Editorial Single-Row Header: "Wallet" left + single Settings circle right (pull down to refresh)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Wallet",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 28.sp,
                    )
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onOpenSettings()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(42.dp),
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

        // Hero: Disconnected Composed Art OR Connected CNC Machined Carbon Seeker Pass
        item {
            if (state.walletAddress == null) {
                DisconnectedWalletHero(
                    walletAvailability = state.walletAvailability,
                    isBusy = state.isWalletBusy,
                    onConnect = {
                        HapticEngine.pulseTick(ctx)
                        onConnect()
                    },
                )
            } else {
                ConnectedSeekerPassHero(
                    state = state,
                    onOpenQr = {
                        HapticEngine.pulseTick(ctx)
                        onOpenReceive()
                    },
                    onOpenPay = {
                        HapticEngine.pulseTick(ctx)
                        onOpenPay()
                    },
                    onCopyAddress = { addr ->
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Solana address", addr))
                        HapticEngine.pulseConfirm(ctx)
                        onCopyFeedback("Wallet address copied")
                    },
                )
            }
        }

        // Connected Wallet Primary Switcher: Tokens | History (Phantom / Solflare / Jupiter standard)
        if (state.walletAddress != null) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    EditorialUnderlinedTabBar(
                        active = activeSectionTab,
                        historyBadgeCount = mergedOwnHistory.size,
                        onSelect = {
                            HapticEngine.pulseTick(ctx)
                            activeSectionTab = it
                            if (it == WalletSectionTab.HISTORY && state.ownWalletHistory.isEmpty() && !state.isLoadingOwnHistory) {
                                onRefreshOwnHistory()
                            }
                        },
                    )

                    if (activeSectionTab == WalletSectionTab.TOKENS) {
                        when {
                            state.isScanningOwnWallet && state.ownWalletXray == null -> {
                                WalletLoadingSkeletonCard()
                            }

                            state.ownWalletError != null && state.ownWalletXray == null -> {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = VigilPalette.SurfaceLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = state.ownWalletError,
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 13.sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(12.dp))
                                        Surface(
                                            onClick = onRetryOwnScan,
                                            shape = RoundedCornerShape(10.dp),
                                            color = VigilPalette.Volt,
                                        ) {
                                            Text(
                                                text = "Retry",
                                                color = VigilPalette.OnVolt,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            state.ownWalletXray != null -> {
                                WalletProtectionResultCard(
                                    xray = state.ownWalletXray,
                                    isOwnWallet = true,
                                    onInspectHoldingMint = onInspectHoldingMint,
                                    onOpenSettings = onOpenSettings,
                                )
                            }
                        }
                    } else {
                        // Real On-Chain + Local Wallet History Feed
                        WalletHistoryFeedSection(
                            items = mergedOwnHistory,
                            activeFilter = ownHistoryFilter,
                            onSelectFilter = {
                                HapticEngine.pulseTick(ctx)
                                ownHistoryFilter = it
                            },
                            isLoading = state.isLoadingOwnHistory && mergedOwnHistory.isEmpty(),
                            isLoadingMore = state.isLoadingMoreOwnHistory,
                            hasMore = state.ownHistoryHasMore,
                            error = state.ownHistoryError,
                            emptyBody = "Swaps, transfers, and on-chain activity on ${if (state.solanaCluster == "mainnet") "Mainnet" else "Devnet"} will appear here.",
                            onRefresh = onRefreshOwnHistory,
                            onLoadMore = onLoadMoreOwnHistory,
                            onSelectItem = { tx ->
                                HapticEngine.pulseTick(ctx)
                                selectedTxDetail = tx
                            },
                        )
                    }
                }
            }
        }

        // Quiet Collapsible "Check another wallet" Tool (collapsed by default so your own wallet stays clean)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        showExternalLookup = !lookupExpanded
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 15.dp, vertical = 13.dp),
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
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Check another wallet",
                                color = VigilPalette.InkPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_v_chevron_down),
                            contentDescription = if (lookupExpanded) "Collapse" else "Expand",
                            tint = VigilPalette.InkMuted,
                            modifier = Modifier
                                .size(16.dp)
                                .rotate(if (lookupExpanded) 180f else 0f),
                        )
                    }
                }

                AnimatedVisibility(visible = lookupExpanded) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Holdings, PnL, and history",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                            Text(
                                text = "Try sample whale",
                                color = VigilPalette.Volt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        onInspectSampleWhale()
                                    }
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }

                        // Borderless Tonal Lookup Bar
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { runCatching { lookupFocus.requestFocus() } },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = null,
                                    tint = VigilPalette.InkMuted,
                                    modifier = Modifier.size(17.dp),
                                )
                                Spacer(Modifier.width(10.dp))
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .padding(end = 8.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (state.xrayInputAddress.isEmpty()) {
                                        Text(
                                            text = "Solana address or name.skr",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = state.xrayInputAddress,
                                        onValueChange = onXrayAddressChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = VigilPalette.InkPrimary,
                                            fontSize = 14.sp,
                                            fontFamily = VigilFonts.Body,
                                        ),
                                        cursorBrush = SolidColor(VigilPalette.Volt),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(
                                            onSearch = {
                                                keyboard?.hide()
                                                onRunXray(state.xrayInputAddress)
                                            },
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(lookupFocus),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                            if (clip.isNotBlank()) {
                                                HapticEngine.pulseTick(ctx)
                                                onXrayAddressChange(clip)
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_paste),
                                        contentDescription = "Paste wallet address",
                                        tint = VigilPalette.InkSecondary,
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Spacer(Modifier.width(4.dp))
                                Surface(
                                    onClick = {
                                        keyboard?.hide()
                                        if (!state.isScanningXray) {
                                            HapticEngine.pulseTick(ctx)
                                            onRunXray(state.xrayInputAddress)
                                        }
                                    },
                                    shape = RoundedCornerShape(11.dp),
                                    color = VigilPalette.Volt,
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (state.isScanningXray) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(15.dp),
                                                strokeWidth = 2.dp,
                                                color = VigilPalette.OnVolt,
                                            )
                                        } else {
                                            Text(
                                                text = "Check",
                                                color = VigilPalette.OnVolt,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (state.xrayError != null) {
                            Text(
                                text = state.xrayError,
                                color = VigilPalette.Danger,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 4.dp),
                            )
                        }

                        if (state.isScanningXray && state.walletXray == null) {
                            WalletLoadingSkeletonCard()
                        }

                        state.walletXray?.let { externalXray ->
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                // Inline Holdings | History Switcher for Inspected Wallet
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = VigilPalette.SurfaceLow,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        listOf(
                                            WalletSectionTab.TOKENS to "Holdings (${externalXray.tokenCount})",
                                            WalletSectionTab.HISTORY to "History (${state.externalWalletHistory.size})",
                                        ).forEach { (tab, label) ->
                                            val selected = externalSubTab == tab
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(9.dp))
                                                    .background(if (selected) VigilPalette.SurfaceHigh else VigilPalette.SurfaceLow)
                                                    .clickable {
                                                        HapticEngine.pulseTick(ctx)
                                                        externalSubTab = tab
                                                    }
                                                    .padding(vertical = 9.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                                    fontSize = 13.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                )
                                            }
                                        }
                                    }
                                }

                                if (externalSubTab == WalletSectionTab.TOKENS) {
                                    WalletProtectionResultCard(
                                        xray = externalXray,
                                        isOwnWallet = false,
                                        onInspectHoldingMint = onInspectHoldingMint,
                                        onOpenSettings = onOpenSettings,
                                    )
                                } else {
                                    var extFilter by remember(externalXray.address) { mutableStateOf(HistoryFilter.ALL) }
                                    WalletHistoryFeedSection(
                                        items = state.externalWalletHistory,
                                        activeFilter = extFilter,
                                        onSelectFilter = {
                                            HapticEngine.pulseTick(ctx)
                                            extFilter = it
                                        },
                                        isLoading = state.isLoadingExternalHistory && state.externalWalletHistory.isEmpty(),
                                        isLoadingMore = state.isLoadingMoreExternalHistory,
                                        hasMore = state.externalHistoryHasMore,
                                        error = state.externalHistoryError,
                                        emptyBody = "No recent transactions found on Solana Mainnet for this wallet.",
                                        onRefresh = onRefreshExternalHistory,
                                        onLoadMore = onLoadMoreExternalHistory,
                                        onSelectItem = { tx ->
                                            HapticEngine.pulseTick(ctx)
                                            selectedTxDetail = tx
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item { CoinGeckoFooter() }
        }
    }

    // Full Transaction Detail Sheet
    selectedTxDetail?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            onCopy = { label, value ->
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(label, value))
                HapticEngine.pulseTick(ctx)
                onCopyFeedback("$label copied")
            },
            onOpenExplorer = { url ->
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            },
            onDismiss = { selectedTxDetail = null },
        )
    }
}

@Composable
private fun EditorialUnderlinedTabBar(
    active: WalletSectionTab,
    historyBadgeCount: Int,
    onSelect: (WalletSectionTab) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            WalletSectionTab.entries.forEach { tab ->
                val isSelected = active == tab
                val label = if (tab == WalletSectionTab.HISTORY && historyBadgeCount > 0) {
                    "History ($historyBadgeCount)"
                } else {
                    tab.label
                }
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clickable { onSelect(tab) }
                        .padding(top = 4.dp),
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        modifier = Modifier.padding(bottom = 9.dp),
                    )
                    Box(
                        modifier = Modifier
                            .width(if (isSelected) 34.dp else 0.dp)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(if (isSelected) VigilPalette.Volt else Color.Transparent),
                    )
                }
            }
        }
        HorizontalDivider(thickness = 0.5.dp, color = VigilPalette.Hairline)
    }
}

@Composable
private fun WalletHistoryFeedSection(
    items: List<WalletHistoryItem>,
    activeFilter: HistoryFilter,
    onSelectFilter: (HistoryFilter) -> Unit,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    emptyBody: String,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectItem: (WalletHistoryItem) -> Unit,
) {
    val filtered = remember(items, activeFilter) {
        when (activeFilter) {
            HistoryFilter.ALL -> items
            HistoryFilter.SWAPS -> items.filter { it.kind == WalletTxKind.SWAP }
            HistoryFilter.SENT -> items.filter { it.kind == WalletTxKind.SEND }
            HistoryFilter.RECEIVED -> items.filter { it.kind == WalletTxKind.RECEIVE }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Filter Chips Row + Quiet Refresh
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HistoryFilter.entries.forEach { f ->
                    val selected = activeFilter == f
                    Surface(
                        onClick = { onSelectFilter(f) },
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                    ) {
                        Text(
                            text = f.label,
                            color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
                        )
                    }
                }
            }
        }

        when {
            isLoading -> {
                WalletLoadingSkeletonCard()
            }

            error != null && items.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(error, color = VigilPalette.InkSecondary, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        Spacer(Modifier.width(12.dp))
                        Surface(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(10.dp),
                            color = VigilPalette.Volt,
                        ) {
                            Text(
                                text = "Retry",
                                color = VigilPalette.OnVolt,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            filtered.isEmpty() -> {
                Surface(
                    shape = RoundedCornerShape(18.dp),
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
                            text = if (activeFilter == HistoryFilter.ALL) "No transactions yet" else "No ${activeFilter.label.lowercase()} yet",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            text = emptyBody,
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                            textAlign = TextAlign.Center,
                            lineHeight = 18.sp,
                        )
                        Spacer(Modifier.height(2.dp))
                        Surface(
                            onClick = onRefresh,
                            shape = RoundedCornerShape(12.dp),
                            color = VigilPalette.SurfaceMid,
                        ) {
                            Text(
                                text = "Refresh history",
                                color = VigilPalette.Volt,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }

            else -> {
                val grouped = remember(filtered) { groupHistoryByDay(filtered) }
                grouped.forEach { (dayLabel, dayItems) ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = dayLabel,
                            color = VigilPalette.InkMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                dayItems.forEachIndexed { idx, item ->
                                    WalletHistoryRow(
                                        item = item,
                                        onClick = { onSelectItem(item) },
                                    )
                                    if (idx < dayItems.lastIndex) {
                                        HorizontalDivider(
                                            color = VigilPalette.Hairline,
                                            thickness = 0.5.dp,
                                            modifier = Modifier.padding(horizontal = 16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (hasMore && activeFilter == HistoryFilter.ALL) {
                    Surface(
                        onClick = { if (!isLoadingMore) onLoadMore() },
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isLoadingMore) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = VigilPalette.Volt,
                                )
                            } else {
                                Text(
                                    text = "Load older transactions",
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

@Composable
private fun WalletHistoryRow(
    item: WalletHistoryItem,
    onClick: () -> Unit,
) {
    val (badgeIconRes, badgeBg, badgeTint) = when (item.kind) {
        WalletTxKind.SWAP -> Triple(R.drawable.ic_swap, VigilPalette.Volt, VigilPalette.OnVolt)
        WalletTxKind.RECEIVE -> Triple(R.drawable.ic_arrow_down, VigilPalette.Safe, VigilPalette.Canvas)
        WalletTxKind.SEND -> Triple(R.drawable.ic_arrow_up, VigilPalette.SurfaceElevated, VigilPalette.InkPrimary)
        WalletTxKind.FAILED -> Triple(R.drawable.ic_risk_warning, VigilPalette.Danger, Color.White)
        WalletTxKind.CONTRACT -> Triple(R.drawable.ic_check_circle, VigilPalette.SurfaceHigh, VigilPalette.Safe)
    }

    val amountText = when {
        item.kind == WalletTxKind.FAILED -> "Failed"
        abs(item.primaryDelta) > 0.0 -> {
            val sign = if (item.primaryDelta > 0) "+" else "-"
            "$sign${PriceFormatter.formatTokenQty(abs(item.primaryDelta))} ${item.primarySymbol}"
        }
        else -> item.status
    }
    val amountColor = when {
        item.kind == WalletTxKind.FAILED -> VigilPalette.Danger
        item.primaryDelta > 0 -> VigilPalette.Safe
        item.status == "Signed" -> VigilPalette.Safe
        else -> VigilPalette.InkPrimary
    }

    val subText = item.subtitle.ifBlank { PriceFormatter.formatLocalClock(item.blockTimeMs) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 40dp Squircle Token Logo + Directional Micro-Badge
        Box(modifier = Modifier.size(40.dp)) {
            VigilTokenAvatar(
                symbol = item.primarySymbol,
                imageUrl = item.primaryImageUrl,
                size = 40.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(badgeBg)
                    .border(1.5.dp, VigilPalette.SurfaceLow, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(badgeIconRes),
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(9.dp),
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = item.title,
                color = VigilPalette.InkPrimary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subText,
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = amountText,
                color = amountColor,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            val secondaryLine = when {
                item.kind == WalletTxKind.SWAP && item.secondaryDelta != null && item.secondarySymbol != null ->
                    "-${PriceFormatter.formatTokenQty(abs(item.secondaryDelta))} ${item.secondarySymbol}"
                item.primaryUsdValue != null && item.primaryUsdValue >= 0.01 ->
                    PriceFormatter.formatUsdPrice(item.primaryUsdValue)
                else -> PriceFormatter.formatLocalClock(item.blockTimeMs)
            }
            Text(
                text = secondaryLine,
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TransactionDetailSheet(
    tx: WalletHistoryItem,
    onCopy: (label: String, value: String) -> Unit,
    onOpenExplorer: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val statusColor = when (tx.status) {
        "Confirmed", "Signed" -> VigilPalette.Safe
        "Failed" -> VigilPalette.Danger
        else -> VigilPalette.Caution
    }
    val dateText = remember(tx.blockTimeMs) {
        val dt = Instant.ofEpochMilli(tx.blockTimeMs).atZone(ZoneId.systemDefault())
        dt.format(DateTimeFormatter.ofPattern("MMM d, yyyy, HH:mm", Locale.US))
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = VigilPalette.Canvas,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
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
                    text = tx.title,
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = onDismiss,
                    shape = CircleShape,
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier.size(36.dp),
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

            // Hero Amount + Status Pill
            if (abs(tx.primaryDelta) > 0.0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val sign = if (tx.primaryDelta > 0) "+" else "-"
                    Text(
                        text = "$sign${PriceFormatter.formatTokenQty(abs(tx.primaryDelta))} ${tx.primarySymbol}",
                        color = if (tx.primaryDelta > 0) VigilPalette.Safe else VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 30.sp,
                    )
                    if (tx.primaryUsdValue != null && tx.primaryUsdValue >= 0.01) {
                        Text(
                            text = "≈ ${PriceFormatter.formatUsdPrice(tx.primaryUsdValue)}",
                            color = VigilPalette.InkSecondary,
                            fontSize = 14.sp,
                        )
                    }
                    if (tx.kind == WalletTxKind.SWAP && tx.secondaryDelta != null && tx.secondarySymbol != null) {
                        Text(
                            text = "Paid ${PriceFormatter.formatTokenQty(abs(tx.secondaryDelta))} ${tx.secondarySymbol}",
                            color = VigilPalette.InkMuted,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            // Clean Borderless Tonal Metadata Ledger
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    TxMetaRow(label = "Status", value = tx.status, valueColor = statusColor)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    TxMetaRow(label = "Time", value = dateText)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                    TxMetaRow(
                        label = "Network",
                        value = if (tx.network.equals("devnet", ignoreCase = true)) "Solana Devnet" else "Solana Mainnet",
                    )
                    if (!tx.protocol.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(label = "Protocol", value = tx.protocol)
                    }
                    if (!tx.counterparty.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(
                            label = if (tx.kind == WalletTxKind.RECEIVE) "From" else "To",
                            value = PriceFormatter.shortAddress(tx.counterparty, 6, 6),
                            mono = true,
                            copyable = true,
                            onClick = { onCopy("Address", tx.counterparty) },
                        )
                    }
                    if (tx.feeSol > 0.0) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(label = "Network fee", value = "${String.format(Locale.US, "%.6f", tx.feeSol)} SOL")
                    }
                    if (!tx.memo.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(label = "Note", value = tx.memo)
                    }
                    if (tx.signature.isNotBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        TxMetaRow(
                            label = "Signature",
                            value = PriceFormatter.shortAddress(tx.signature, 8, 8),
                            mono = true,
                            copyable = true,
                            onClick = { onCopy("Signature", tx.signature) },
                        )
                    }
                }
            }

            if (!tx.explorerUrl.isNullOrBlank()) {
                Button(
                    onClick = { onOpenExplorer(tx.explorerUrl) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_external),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("View on Solscan", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            } else if (tx.signature.isNotBlank()) {
                Button(
                    onClick = { onCopy("Signature", tx.signature) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.SurfaceMid,
                        contentColor = VigilPalette.InkPrimary,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_copy),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Copy signature", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun TxMetaRow(
    label: String,
    value: String,
    valueColor: Color = VigilPalette.InkPrimary,
    mono: Boolean = false,
    copyable: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = VigilPalette.InkMuted, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = value,
                color = valueColor,
                fontFamily = if (mono) VigilFonts.Mono else VigilFonts.Body,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (copyable) {
                Icon(
                    painter = painterResource(R.drawable.ic_copy),
                    contentDescription = "Copy",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
    }
}

private fun groupHistoryByDay(items: List<WalletHistoryItem>): List<Pair<String, List<WalletHistoryItem>>> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val yesterday = today.minusDays(1)
    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

    val map = LinkedHashMap<String, MutableList<WalletHistoryItem>>()
    items.forEach { item ->
        val date = Instant.ofEpochMilli(item.blockTimeMs).atZone(zone).toLocalDate()
        val key = when (date) {
            today -> "Today"
            yesterday -> "Yesterday"
            else -> date.format(fmt)
        }
        map.getOrPut(key) { mutableListOf() }.add(item)
    }
    return map.entries.map { it.key to it.value }
}

private fun receiptToHistoryItem(rec: ActivityReceipt): WalletHistoryItem {
    val kind = when (rec.type.uppercase(Locale.US)) {
        "SWAP" -> WalletTxKind.SWAP
        "PAY" -> WalletTxKind.SEND
        else -> if (rec.status.contains("Fail", ignoreCase = true)) WalletTxKind.FAILED else WalletTxKind.CONTRACT
    }
    return WalletHistoryItem(
        signature = rec.signatureBase58,
        blockTimeMs = rec.timestampMs,
        status = rec.status,
        kind = kind,
        title = rec.title,
        subtitle = rec.amountSummary.ifBlank { rec.subtitle },
        primarySymbol = "SOL",
        primaryMint = null,
        primaryImageUrl = null,
        primaryDelta = 0.0,
        primaryUsdValue = null,
        secondarySymbol = null,
        secondaryMint = null,
        secondaryDelta = null,
        counterparty = null,
        protocol = "VIGIL",
        feeSol = 0.0,
        memo = rec.subtitle.takeIf { it.isNotBlank() },
        network = rec.cluster,
        explorerUrl = rec.explorerUrl,
    )
}

@Composable
private fun WalletLoadingSkeletonCard() {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(56.dp))
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(52.dp))
            VigilSkeletonBox(modifier = Modifier.fillMaxWidth().height(52.dp))
        }
    }
}

@Composable
private fun DisconnectedWalletHero(
    walletAvailability: String,
    isBusy: Boolean,
    onConnect: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 26.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.art_empty_wallet),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(136.dp),
            )
            Text(
                text = "Connect your Solana wallet",
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontWeight = FontWeight.Bold,
                fontSize = 21.sp,
                textAlign = TextAlign.Center,
            )
            Text(
                text = if (walletAvailability == "NONE") {
                    "No Solana wallet app found yet. Install Solflare, Phantom, or Seed Vault to connect and sign."
                } else {
                    "Scan every token you hold, track on-chain history, and sign swaps directly from your phone."
                },
                color = VigilPalette.InkSecondary,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Button(
                onClick = onConnect,
                enabled = !isBusy,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = VigilPalette.OnVolt,
                    )
                } else {
                    Text("Connect wallet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun ConnectedSeekerPassHero(
    state: VigilUiState,
    onOpenQr: () -> Unit,
    onOpenPay: () -> Unit,
    onCopyAddress: (String) -> Unit,
) {
    val wallet = state.walletAddress ?: return
    val solAmt = state.solBalanceCluster ?: 0.0
    val solValUsd = solAmt * state.market.solPriceUsd
    val totalUsd = state.ownWalletXray?.totalValueUsd?.takeIf { it > solValUsd } ?: solValUsd
    val (wholeStr, decStr) = splitUsdBalance(totalUsd)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Image(
                    painter = painterResource(R.drawable.card_seeker_pass_carbon),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alpha = 0.72f,
                    modifier = Modifier.matchParentSize(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0x660B0A09),
                                    Color(0xB80B0A09),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (state.sgt.hasOnChainSgt) R.drawable.ic_risk_verified else R.drawable.ic_wallet_connected,
                                ),
                                contentDescription = null,
                                tint = if (state.sgt.hasOnChainSgt) VigilPalette.Safe else VigilPalette.Volt,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = if (state.sgt.hasOnChainSgt) "Seeker Genesis" else "Solana wallet",
                                color = if (state.sgt.hasOnChainSgt) VigilPalette.Safe else VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = VigilPalette.Canvas.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text = if (state.solanaCluster == "mainnet") "Mainnet" else "Devnet",
                                color = if (state.solanaCluster == "mainnet") VigilPalette.InkSecondary else VigilPalette.Caution,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = buildAnnotatedString {
                                withStyle(
                                    SpanStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 36.sp,
                                    ),
                                ) {
                                    append(wholeStr)
                                }
                                withStyle(
                                    SpanStyle(
                                        color = VigilPalette.InkMuted,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 26.sp,
                                    ),
                                ) {
                                    append(decStr)
                                }
                            },
                            fontFamily = VigilFonts.Display,
                            maxLines = 1,
                        )
                        Text(
                            text = state.solBalanceCluster?.let {
                                "${String.format(Locale.US, "%.4f", it)} SOL"
                            } ?: "Loading SOL balance...",
                            color = VigilPalette.InkSecondary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }

                    val ownPnl = state.ownWalletXray?.pnl?.takeIf { it.hasData }
                    if (ownPnl != null) {
                        HorizontalDivider(
                            color = VigilPalette.Hairline,
                            thickness = 0.5.dp,
                        )
                        WalletPnlMetricsRow(pnl = ownPnl)
                    }

                    Surface(
                        onClick = { onCopyAddress(wallet) },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.Canvas.copy(alpha = 0.68f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                text = state.walletSkrDomain ?: PriceFormatter.shortAddress(wallet, 6, 6),
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = "Copy address",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }
        }

        // 2 Clear Everyday Wallet Action Pills Directly Beneath Card (Receive | Pay)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                onClick = onOpenQr,
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_qr),
                        contentDescription = null,
                        tint = VigilPalette.InkPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Receive",
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Surface(
                onClick = onOpenPay,
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.VoltContainer,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_send),
                        contentDescription = null,
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Pay",
                        color = VigilPalette.Volt,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

private fun splitUsdBalance(amount: Double): Pair<String, String> {
    val safe = if (amount.isFinite() && amount > 0.0) amount else 0.0
    val formatted = String.format(Locale.US, "%,.2f", safe)
    val dot = formatted.lastIndexOf('.')
    return if (dot >= 0) {
        "$${formatted.substring(0, dot)}" to formatted.substring(dot)
    } else {
        "$$formatted" to ".00"
    }
}

private fun formatSignedPnlUsd(amount: Double): String {
    if (!amount.isFinite() || kotlin.math.abs(amount) < 0.005) return "$0.00"
    val sign = if (amount > 0) "+" else "-"
    val absVal = kotlin.math.abs(amount)
    val body = when {
        absVal >= 1_000_000_000.0 -> String.format(Locale.US, "%.2fB", absVal / 1_000_000_000.0)
        absVal >= 1_000_000.0 -> String.format(Locale.US, "%.2fM", absVal / 1_000_000.0)
        absVal >= 10_000.0 -> String.format(Locale.US, "%.1fK", absVal / 1_000.0)
        else -> String.format(Locale.US, "%,.2f", absVal)
    }
    return "$sign$$body"
}

private fun pnlToneColor(amount: Double): Color = when {
    amount > 0.005 -> VigilPalette.Safe
    amount < -0.005 -> VigilPalette.Danger
    else -> VigilPalette.InkSecondary
}

@Composable
private fun WalletPnlMetricsRow(pnl: WalletPnlSummary) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Unrealized",
                color = VigilPalette.InkMuted,
                fontSize = 11.sp,
            )
            Text(
                text = formatSignedPnlUsd(pnl.unrealizedPnlUsd),
                color = pnlToneColor(pnl.unrealizedPnlUsd),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = "Realized",
                color = VigilPalette.InkMuted,
                fontSize = 11.sp,
            )
            Text(
                text = formatSignedPnlUsd(pnl.realizedPnlUsd),
                color = pnlToneColor(pnl.realizedPnlUsd),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.labelLarge,
            )
        }
        if (pnl.winRatePct != null) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Win rate",
                    color = VigilPalette.InkMuted,
                    fontSize = 11.sp,
                )
                Text(
                    text = "${String.format(Locale.US, "%.1f", pnl.winRatePct)}%",
                    color = VigilPalette.InkPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@Composable
private fun WalletPnlBreakdownSection(
    pnl: WalletPnlSummary,
    showHeaderMetrics: Boolean,
    onInspectMint: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var expanded by remember(pnl.address) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (showHeaderMetrics) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Trading PnL",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                )
                if (pnl.totalTrades > 0) {
                    Text(
                        text = "${String.format(Locale.US, "%,d", pnl.totalTrades)} trades",
                        color = VigilPalette.InkMuted,
                        fontSize = 11.sp,
                    )
                }
            }
            WalletPnlMetricsRow(pnl = pnl)
        }

        if (pnl.topTokens.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        HapticEngine.pulseTick(ctx)
                        expanded = !expanded
                    }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (expanded) "Hide PnL by token" else "PnL by token (${pnl.topTokens.size})",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                )
                Icon(
                    painter = painterResource(R.drawable.ic_v_chevron_down),
                    contentDescription = "Toggle token PnL breakdown",
                    tint = VigilPalette.InkMuted,
                    modifier = Modifier
                        .size(14.dp)
                        .rotate(if (expanded) 180f else 0f),
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    pnl.topTokens.take(6).forEachIndexed { idx, tok ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    HapticEngine.pulseTick(ctx)
                                    onInspectMint(tok.mint)
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = tok.symbol,
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${tok.buyCount} buys, ${tok.sellCount} sells",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.sp,
                                )
                            }
                            Text(
                                text = formatSignedPnlUsd(tok.totalPnlUsd),
                                color = pnlToneColor(tok.totalPnlUsd),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                        if (idx < minOf(6, pnl.topTokens.size) - 1) {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WalletProtectionResultCard(
    xray: WalletXrayResult,
    isOwnWallet: Boolean,
    onInspectHoldingMint: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val cleanHoldings = remember(xray.holdings) { xray.holdings.filterNot { it.isSpamOrDust } }
    val quarantined = remember(xray.holdings) { xray.holdings.filter { it.isSpamOrDust } }
    var showQuarantine by remember(xray.address) { mutableStateOf(false) }

    // STRICT $0 HONESTY: Never render "100 Holdings clear" on an empty wallet!
    if (xray.holdings.isEmpty() && xray.totalValueUsd < 0.01) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "No tokens in this wallet yet",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
                Text(
                    text = if (isOwnWallet) {
                        "Receive SOL or tokens to inspect liquidity, mint authority, and exit safety across your portfolio."
                    } else {
                        "This address holds no active SPL tokens on ${xray.network}."
                    },
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                if (isOwnWallet) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Get Devnet test SOL in Settings",
                        color = VigilPalette.Volt,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenSettings() }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }
        return
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = VigilPalette.SurfaceLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(animationSpec = tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (!isOwnWallet) {
                Text(
                    text = PriceFormatter.shortAddress(xray.address, 6, 6),
                    color = VigilPalette.InkMuted,
                    fontFamily = VigilFonts.Mono,
                    fontSize = 12.sp,
                )
            }

            VigilPortfolioHealthGauge(
                healthScore = xray.portfolioHealthScore,
                highRiskCount = xray.highRiskCount,
                totalValueUsd = xray.totalValueUsd,
                tokenCount = xray.tokenCount,
            )

            val pnl = xray.pnl?.takeIf { it.hasData }
            if (pnl != null) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                WalletPnlBreakdownSection(
                    pnl = pnl,
                    showHeaderMetrics = !isOwnWallet,
                    onInspectMint = onInspectHoldingMint,
                )
            }

            if (cleanHoldings.isNotEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Column {
                    cleanHoldings.forEachIndexed { idx, h ->
                        HoldingRow(holding = h, onClick = { onInspectHoldingMint(h.mint) })
                        if (idx < cleanHoldings.lastIndex) {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        }
                    }
                }
            }

            if (quarantined.isNotEmpty()) {
                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showQuarantine = !showQuarantine }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Spam & dust (${quarantined.size})",
                        color = VigilPalette.InkMuted,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_v_chevron_down),
                        contentDescription = if (showQuarantine) "Collapse spam" else "Expand spam",
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier
                            .size(16.dp)
                            .rotate(if (showQuarantine) 180f else 0f),
                    )
                }
                AnimatedVisibility(visible = showQuarantine) {
                    Column {
                        quarantined.forEachIndexed { idx, q ->
                            HoldingRow(holding = q, onClick = { onInspectHoldingMint(q.mint) })
                            if (idx < quarantined.lastIndex) {
                                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HoldingRow(
    holding: WalletHoldingXray,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VigilTokenAvatarWithSafety(
            symbol = holding.symbol,
            imageUrl = holding.imageUrl,
            riskLevel = holding.riskLevel,
            size = 40.dp,
        )
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = holding.symbol,
                color = VigilPalette.InkPrimary,
                fontFamily = VigilFonts.Display,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            val sub = if (holding.securityFlags.isNotEmpty()) {
                holding.securityFlags.take(2).joinToString(", ")
            } else {
                "${PriceFormatter.formatTokenQty(holding.balance)} ${holding.symbol}"
            }
            Text(
                text = sub,
                color = if (holding.securityFlags.isNotEmpty()) VigilPalette.Caution else VigilPalette.InkMuted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = PriceFormatter.formatCompactUsd(holding.valueUsd),
                color = VigilPalette.InkPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = PriceFormatter.formatUsdPrice(holding.priceUsd),
                color = VigilPalette.InkMuted,
                fontSize = 12.sp,
            )
        }
    }
}
