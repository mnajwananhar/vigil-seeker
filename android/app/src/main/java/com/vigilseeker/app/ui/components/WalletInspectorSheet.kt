package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.ui.screens.HistoryFilter
import com.vigilseeker.app.ui.screens.TransactionDetailSheet
import com.vigilseeker.app.ui.screens.WalletHistoryFeedSection
import com.vigilseeker.app.ui.screens.WalletLoadingSkeletonCard
import com.vigilseeker.app.ui.screens.WalletProtectionResultCard
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter

private enum class InspectorSectionTab {
    TOKENS,
    FLOW_MAP,
    HISTORY,
}

/**
 * Full-Screen External Wallet Inspector (launched from Scan -> Check wallet,
 * scanning a wallet QR, pasting a .skr domain, or tapping Check wallet from an audit).
 * Keeps Tab 4 (Wallet) 100% focused on the user's own connected wallet.
 */
@Composable
fun WalletInspectorSheet(
    state: VigilUiState,
    onDismiss: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddressChange: (String) -> Unit,
    onRunCheck: (String) -> Unit,
    onRefreshHistory: () -> Unit,
    onLoadMoreHistory: () -> Unit,
    onInspectHoldingMint: (String) -> Unit,
    onWatchWallet: (String) -> Unit,
    onSendToWallet: (String) -> Unit,
    onCopyFeedback: (String) -> Unit,
    onLoadFlowMap: (address: String, network: String, force: Boolean) -> Unit,
    onExpandFlowNode: (rootAddress: String, nodeAddress: String, network: String) -> Unit = { _, _, _ -> },
    onOpenFullScreenFlow: (address: String, network: String, title: String?) -> Unit = { _, _, _ -> },
    onConsumeInitialTab: () -> Unit,
    isAddressWatched: (String) -> Boolean,
    onWatchWalletWithLabel: (address: String, label: String?) -> Unit = { addr, _ -> onWatchWallet(addr) },
) {
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current

    var activeSectionTab by remember(state.walletXray?.address) {
        mutableStateOf(
            if (state.inspectorInitialTab == 1) InspectorSectionTab.FLOW_MAP else InspectorSectionTab.TOKENS,
        )
    }
    var historyFilter by remember(state.walletXray?.address) { mutableStateOf(HistoryFilter.ALL) }
    var selectedTxDetail by remember { mutableStateOf<WalletHistoryItem?>(null) }

    LaunchedEffect(state.inspectorInitialTab, state.walletXray?.address) {
        if (state.inspectorInitialTab == 1 &&
            state.walletXray != null &&
            state.walletXray.address.equals(state.xrayInputAddress.trim(), ignoreCase = true)
        ) {
            activeSectionTab = InspectorSectionTab.FLOW_MAP
            onConsumeInitialTab()
        }
    }

    VigilAmbientSurface {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Clean Full-Screen Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Check wallet",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                    )
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onDismiss()
                        },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(40.dp),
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

            // Address / .skr Input Section
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Holdings, flow map, and history",
                            color = VigilPalette.InkMuted,
                            fontSize = 13.sp,
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (state.xrayInputAddress.isEmpty()) {
                                    Text(
                                        text = "Solana address or name.skr",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = state.xrayInputAddress,
                                    onValueChange = onAddressChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontFamily = VigilFonts.Mono,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            keyboard?.hide()
                                            onRunCheck(state.xrayInputAddress)
                                        },
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                        if (clip.isNotBlank()) {
                                            HapticEngine.pulseTick(ctx)
                                            onAddressChange(clip)
                                            onRunCheck(clip)
                                        }
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_paste),
                                    contentDescription = "Paste wallet address",
                                    tint = VigilPalette.InkSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(4.dp))
                            Surface(
                                onClick = {
                                    keyboard?.hide()
                                    onRunCheck(state.xrayInputAddress)
                                },
                                shape = RoundedCornerShape(12.dp),
                                color = VigilPalette.Volt,
                            ) {
                                Box(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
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

                    state.xrayError?.let { err ->
                        Text(
                            text = err,
                            color = VigilPalette.Danger,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
            }

            // Loading / Empty / Result Content
            item {
                val xray = state.walletXray
                when {
                    state.isScanningXray && xray == null -> {
                        WalletLoadingSkeletonCard()
                    }

                    xray == null -> {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                VexMascot(
                                    mood = VexMood.SCAN,
                                    size = 96.dp,
                                )
                                Text(
                                    text = "Audit any Solana wallet",
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = "Inspect token risk exposure, 24h portfolio change, spam dust, and full on-chain history before you trade or send SOL.",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    textAlign = TextAlign.Center,
                                )
                                Spacer(Modifier.height(2.dp))
                                Surface(
                                    onClick = {
                                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                        HapticEngine.pulseTick(ctx)
                                        keyboard?.hide()
                                        if (clip.isNotBlank()) {
                                            onAddressChange(clip)
                                            onRunCheck(clip)
                                        } else {
                                            onCopyFeedback("Copy a Solana address or .skr domain first")
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = VigilPalette.SurfaceMid,
                                ) {
                                    Text(
                                        text = "Paste address to scan",
                                        color = VigilPalette.Volt,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                    )
                                }
                            }
                        }
                    }

                    else -> {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            // Compact Address Bar + Quick Send Action
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                cm.setPrimaryClip(ClipData.newPlainText("Solana address", xray.address))
                                                HapticEngine.pulseConfirm(ctx)
                                                onCopyFeedback("Wallet address copied")
                                            }
                                            .padding(vertical = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = PriceFormatter.shortAddress(xray.address, 6, 6),
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Mono,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            Text(
                                                text = "Solana Mainnet",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.sp,
                                            )
                                        }
                                        Icon(
                                            painter = painterResource(R.drawable.ic_copy),
                                            contentDescription = "Copy address",
                                            tint = VigilPalette.InkMuted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }

                                    Spacer(Modifier.width(8.dp))

                                    val isOwnInspected = !state.walletAddress.isNullOrBlank() &&
                                        xray.address.equals(state.walletAddress, ignoreCase = true)
                                    val isWatched = state.watchedWallets.any {
                                        it.address.equals(xray.address, ignoreCase = true)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (!isOwnInspected) {
                                            Surface(
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    onWatchWallet(xray.address)
                                                },
                                                shape = RoundedCornerShape(12.dp),
                                                color = if (isWatched) VigilPalette.SafeSurface else VigilPalette.SurfaceMid,
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                ) {
                                                    Icon(
                                                        painter = painterResource(
                                                            if (isWatched) R.drawable.ic_check_circle else R.drawable.ic_bell_ping,
                                                        ),
                                                        contentDescription = null,
                                                        tint = if (isWatched) VigilPalette.Safe else VigilPalette.InkPrimary,
                                                        modifier = Modifier.size(13.dp),
                                                    )
                                                    Text(
                                                        text = if (isWatched) "Watching" else "Watch",
                                                        color = if (isWatched) VigilPalette.Safe else VigilPalette.InkPrimary,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                    )
                                                }
                                            }
                                        }

                                        Surface(
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                onSendToWallet(xray.address)
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            color = VigilPalette.VoltContainer,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            ) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_send),
                                                    contentDescription = null,
                                                    tint = VigilPalette.Volt,
                                                    modifier = Modifier.size(13.dp),
                                                )
                                                Text(
                                                    text = "Send",
                                                    color = VigilPalette.Volt,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Segmented Switcher: Holdings | Flow Map | History
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(3.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    listOf(
                                        InspectorSectionTab.TOKENS to "Holdings (${xray.tokenCount})",
                                        InspectorSectionTab.FLOW_MAP to "Flow Map",
                                        InspectorSectionTab.HISTORY to if (state.externalWalletHistory.isNotEmpty()) {
                                            "History (${state.externalWalletHistory.size})"
                                        } else {
                                            "History"
                                        },
                                    ).forEach { (tab, label) ->
                                        val selected = activeSectionTab == tab
                                        Surface(
                                            onClick = {
                                                HapticEngine.pulseTick(ctx)
                                                activeSectionTab = tab
                                                if (tab == InspectorSectionTab.HISTORY &&
                                                    state.externalWalletHistory.isEmpty() &&
                                                    !state.isLoadingExternalHistory
                                                ) {
                                                    onRefreshHistory()
                                                }
                                            },
                                            shape = RoundedCornerShape(11.dp),
                                            color = if (selected) VigilPalette.SurfaceHigh else VigilPalette.SurfaceLow,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(38.dp),
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier.padding(horizontal = 4.dp),
                                            ) {
                                                Text(
                                                    text = label,
                                                    color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            when (activeSectionTab) {
                                InspectorSectionTab.TOKENS -> {
                                    WalletProtectionResultCard(
                                        xray = xray,
                                        isOwnWallet = false,
                                        currency = state.displayCurrency,
                                        usdToFiatRate = state.usdToDisplayRate,
                                        onInspectHoldingMint = onInspectHoldingMint,
                                        onOpenSettings = onOpenSettings,
                                    )
                                }

                                InspectorSectionTab.FLOW_MAP -> {
                                    WalletFlowBubbleSection(
                                        rootAddress = xray.address,
                                        network = "mainnet",
                                        flowMaps = state.walletFlowMaps,
                                        loadingKeys = state.loadingWalletFlowKeys,
                                        expandingNodeKeys = state.expandingWalletFlowNodes,
                                        errors = state.walletFlowErrors,
                                        displayCurrency = state.displayCurrency,
                                        usdToDisplayRate = state.usdToDisplayRate,
                                        isAddressWatched = isAddressWatched,
                                        onLoadFlowMap = onLoadFlowMap,
                                        onExpandFlowNode = onExpandFlowNode,
                                        onWatchWallet = onWatchWalletWithLabel,
                                        onOpenFullScreen = onOpenFullScreenFlow,
                                    )
                                }

                                InspectorSectionTab.HISTORY -> {
                                    WalletHistoryFeedSection(
                                        items = state.externalWalletHistory,
                                        activeFilter = historyFilter,
                                        onSelectFilter = {
                                            HapticEngine.pulseTick(ctx)
                                            historyFilter = it
                                        },
                                        isLoading = state.isLoadingExternalHistory && state.externalWalletHistory.isEmpty(),
                                        isLoadingMore = state.isLoadingMoreExternalHistory,
                                        hasMore = state.externalHistoryHasMore,
                                        error = state.externalHistoryError,
                                        emptyBody = "No recent Mainnet transactions were returned for this wallet.",
                                        onRefresh = onRefreshHistory,
                                        onLoadMore = onLoadMoreHistory,
                                        onSelectItem = { tx ->
                                            HapticEngine.pulseTick(ctx)
                                            selectedTxDetail = tx
                                        },
                                        currency = state.displayCurrency,
                                        usdToFiatRate = state.usdToDisplayRate,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { CoinGeckoFooter() }
        }
    }

    selectedTxDetail?.let { tx ->
        TransactionDetailSheet(
            tx = tx,
            currency = state.displayCurrency,
            usdToFiatRate = state.usdToDisplayRate,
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
