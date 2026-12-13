package com.vigilseeker.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.vigilseeker.app.AlertTokenPreset
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.data.ExitTriggerKind
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.ExitPlanEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs

private enum class AlertFilterTab(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    TRIGGERED("Triggered"),
    PAUSED("Paused"),
}

/**
 * Tab 3: Alerts — Scalable TradingView / CoinStats Financial Ledger built for 1 to 50+ alerts.
 * - Compact 66dp scannable rows inside unified hairline-divided groups (fits 7-8 alerts per screen).
 * - Multi-rule token grouping automatically clusters 2+ alerts on the same token under one live price header.
 * - Instant search (auto-enabled at 4+ alerts) + editorial underlined filter tabs (All | Active | Triggered | Paused).
 * - Triggered alerts pinned cleanly at the top with 1-tap Quick Swap.
 * - Zero noisy pencil/trash clutter on every row: tap row to edit/delete, tap logo to inspect token, swipe left to delete.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertsScreen(
    state: VigilUiState,
    livePricesFlow: StateFlow<Map<String, LivePriceTick>>,
    onSelectSection: (Int) -> Unit,
    onConnectWallet: () -> Unit,
    onBrowseMarkets: () -> Unit,
    onSelectWatchFilter: (String?) -> Unit,
    onOpenAddWatchWallet: () -> Unit,
    onEditWatchedWallet: (WatchedWallet) -> Unit,
    onToggleWatchedWalletNotify: (String) -> Unit,
    onRefreshWatchFeed: () -> Unit,
    onOpenNewExitPlan: (AlertTokenPreset?) -> Unit,
    onEditExitPlan: (ExitPlan) -> Unit,
    onToggleExitPlan: (String) -> Unit,
    onRequestDeleteExitPlan: (ExitPlan) -> Unit,
    onExecuteExitSell: (mint: String, sellPercent: Int, reason: String) -> Unit,
    onOpenNewAlert: () -> Unit,
    onEditAlert: (GuardAlert) -> Unit,
    onToggleAlert: (String) -> Unit,
    onRequestDeleteAlert: (GuardAlert) -> Unit,
    onInspectMint: (String) -> Unit,
    onQuickSwapMint: (String) -> Unit,
    onRunCheckNow: () -> Unit,
) {
    val ctx = LocalContext.current
    val livePrices by livePricesFlow.collectAsStateWithLifecycle()

    var activeFilter by remember { mutableStateOf(AlertFilterTab.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showWatchedWalletsSheet by remember { mutableStateOf(false) }
    var watchSearchQuery by remember { mutableStateOf("") }

    val activeCount = remember(state.alerts) { state.alerts.count { it.active && !it.triggered } }
    val triggeredCount = remember(state.alerts) { state.alerts.count { it.triggered } }
    val pausedCount = remember(state.alerts) { state.alerts.count { !it.active && !it.triggered } }
    val activeExitPlanCount = remember(state.exitPlans) { state.exitPlans.count { it.active && !it.isTriggered } }
    val triggeredExitPlanCount = remember(state.exitPlans) { state.exitPlans.count { it.isTriggered } }
    val notifyWatchCount = remember(state.watchedWallets) { state.watchedWallets.count { it.active && it.notifyEnabled } }
    val walletSplHoldings = remember(state.ownWalletXray) {
        state.ownWalletXray?.holdings
            .orEmpty()
            .filter { !it.isNativeSol && !it.isSpamOrDust && it.balance > 0.0 && it.priceUsd > 0.0 }
    }
    val holdingByMint = remember(walletSplHoldings) {
        walletSplHoldings.associateBy { it.mint }
    }
    val isWalletWatchTab = state.alertsActiveSection == 0
    val isExitPlansTab = state.alertsActiveSection == 1
    val showCreateButton = !isExitPlansTab || (state.walletAddress != null && walletSplHoldings.isNotEmpty())

    val filteredAlerts = remember(state.alerts, activeFilter, searchQuery) {
        val q = searchQuery.trim().lowercase(Locale.US)
        state.alerts
            .filter { alert ->
                when (activeFilter) {
                    AlertFilterTab.ALL -> true
                    AlertFilterTab.ACTIVE -> alert.active && !alert.triggered
                    AlertFilterTab.TRIGGERED -> alert.triggered
                    AlertFilterTab.PAUSED -> !alert.active && !alert.triggered
                }
            }
            .filter { alert ->
                q.isEmpty() ||
                    alert.symbol.lowercase(Locale.US).contains(q) ||
                    alert.tokenAddress.lowercase(Locale.US).contains(q)
            }
    }

    // Separate triggered alerts (pinned at top) from regular active/paused alerts
    val pinnedTriggered = remember(filteredAlerts) {
        filteredAlerts.filter { it.triggered }
    }
    val regularAlerts = remember(filteredAlerts) {
        filteredAlerts.filterNot { it.triggered }
    }

    // Cluster tokens that have 2+ alerts together, and keep single-alert tokens in one calm flat ledger
    val groupedByMint = remember(regularAlerts) {
        regularAlerts.groupBy { it.tokenAddress }
    }
    val multiAlertGroups = remember(groupedByMint) {
        groupedByMint.entries
            .filter { it.value.size >= 2 }
            .sortedByDescending { entry -> entry.value.count { it.active } }
    }
    val singleAlertRows = remember(groupedByMint) {
        groupedByMint.entries
            .filter { it.value.size == 1 }
            .map { it.value.first() }
            .sortedWith(compareByDescending<GuardAlert> { it.active }.thenBy { it.symbol })
    }

    PullToRefreshBox(
        isRefreshing = state.isCheckingAlertsNow,
        onRefresh = onRunCheckNow,
        modifier = Modifier
            .fillMaxSize()
            .background(VigilPalette.Canvas),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = VigilSpacing.bottomDockClearance + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Editorial Header: "Alerts" + calm summary left, crisp Vermilion "+" circle right
            item(key = "alerts_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Alerts",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                        )
                        when {
                            isWalletWatchTab -> {
                                val count = state.watchedWallets.size
                                val watchSummary = when {
                                    count == 0 -> "Follow external Solana wallets and traders"
                                    notifyWatchCount > 0 -> "$count ${if (count == 1) "wallet" else "wallets"} followed, $notifyWatchCount notifying"
                                    else -> "$count ${if (count == 1) "wallet" else "wallets"} followed in feed"
                                }
                                Text(
                                    text = watchSummary,
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            isExitPlansTab -> {
                                val planSummary = when {
                                    state.walletAddress == null -> "Connect wallet to guard your holdings"
                                    triggeredExitPlanCount > 0 -> "$triggeredExitPlanCount exit plan ready to sell"
                                    activeExitPlanCount > 0 -> "$activeExitPlanCount wallet positions guarded"
                                    walletSplHoldings.isNotEmpty() -> "${walletSplHoldings.size} wallet tokens available to guard"
                                    else -> "Guards SPL tokens held in your wallet"
                                }
                                Text(
                                    text = planSummary,
                                    color = if (triggeredExitPlanCount > 0) VigilPalette.Volt else VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            state.alerts.isNotEmpty() -> {
                                val summary = when {
                                    triggeredCount > 0 -> "$triggeredCount triggered, $activeCount active"
                                    activeCount > 0 -> "$activeCount active across ${state.alerts.map { it.tokenAddress }.distinct().size} tokens"
                                    else -> "${state.alerts.size} paused"
                                }
                                Text(
                                    text = summary,
                                    color = if (triggeredCount > 0) VigilPalette.Volt else VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }
                    }

                    if (showCreateButton) {
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                when {
                                    isWalletWatchTab -> onOpenAddWatchWallet()
                                    isExitPlansTab -> onOpenNewExitPlan(null)
                                    else -> onOpenNewAlert()
                                }
                            },
                            shape = CircleShape,
                            color = VigilPalette.Volt,
                            modifier = Modifier.size(44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_plus),
                                    contentDescription = when {
                                        isWalletWatchTab -> "Watch wallet"
                                        isExitPlansTab -> "Create exit plan"
                                        else -> "Create alert"
                                    },
                                    tint = VigilPalette.OnVolt,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Clean Editorial Section Switcher: Wallet Watch | Exit Plans | Price Alerts
            item(key = "alerts_section_tabs") {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(22.dp),
                    ) {
                        listOf(
                            0 to if (state.watchedWallets.isNotEmpty()) "Wallet Watch (${state.watchedWallets.size})" else "Wallet Watch",
                            1 to if (state.exitPlans.isNotEmpty()) "Exit Plans (${state.exitPlans.size})" else "Exit Plans",
                            2 to if (state.alerts.isNotEmpty()) "Price Alerts (${state.alerts.size})" else "Price Alerts",
                        ).forEach { (idx, label) ->
                            val selected = state.alertsActiveSection == idx
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        onSelectSection(idx)
                                    }
                                    .padding(top = 2.dp),
                            ) {
                                Text(
                                    text = label,
                                    color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                    fontFamily = VigilFonts.Display,
                                    fontSize = 15.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.padding(bottom = 8.dp),
                                )
                                Box(
                                    modifier = Modifier
                                        .width(if (selected) 34.dp else 0.dp)
                                        .height(2.5.dp)
                                        .clip(CircleShape)
                                        .background(if (selected) VigilPalette.Volt else Color.Transparent),
                                )
                            }
                        }
                    }
                    HorizontalDivider(thickness = 0.5.dp, color = VigilPalette.Hairline)
                }
            }

            if (isWalletWatchTab) {
                walletWatchLazyItems(
                    state = state,
                    watchSearchQuery = watchSearchQuery,
                    onWatchSearchChange = { q -> watchSearchQuery = q },
                    onOpenWalletsDirectory = { showWatchedWalletsSheet = true },
                    onSelectFilterAddress = onSelectWatchFilter,
                    onOpenAddWallet = onOpenAddWatchWallet,
                    onRefreshWatchFeed = onRefreshWatchFeed,
                    onInspectMint = onInspectMint,
                    onCopyBuyMint = onQuickSwapMint,
                )
            } else if (isExitPlansTab) {
                val walletSplUnprotected = walletSplHoldings.filter { h ->
                    state.exitPlans.none { it.tokenAddress.equals(h.mint, ignoreCase = true) }
                }

                when {
                    state.walletAddress == null -> {
                        item(key = "exit_plans_disconnected") {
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
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(VigilPalette.VoltContainer),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_wallet_connected),
                                            contentDescription = null,
                                            tint = VigilPalette.Volt,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Text(
                                        text = "Connect wallet for exit plans",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 19.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = "Exit plans only protect SPL tokens you actually hold in your wallet. Connect once to arm Take-Profit, Stop-Loss, and Rug Guard while keeping your keys.",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Button(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            onConnectWallet()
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
                                        Text("Connect wallet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    state.isScanningOwnWallet && state.ownWalletXray == null && state.exitPlans.isEmpty() -> {
                        item(key = "exit_plans_scanning") {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 22.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = VigilPalette.Volt,
                                    )
                                    Text(
                                        text = "Checking SPL tokens in your wallet...",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                    )
                                }
                            }
                        }
                    }

                    state.exitPlans.isEmpty() && walletSplHoldings.isEmpty() -> {
                        item(key = "exit_plans_no_holdings") {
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
                                    Box(
                                        modifier = Modifier
                                            .size(50.dp)
                                            .clip(CircleShape)
                                            .background(VigilPalette.SurfaceMid),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_risk_verified),
                                            contentDescription = null,
                                            tint = VigilPalette.InkSecondary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                    Text(
                                        text = "No SPL tokens in your wallet yet",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = "Swap into any Solana token first. Once it is in your wallet, you can guard it here with Take-Profit, Stop-Loss, and Rug Guard.",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        textAlign = TextAlign.Center,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Button(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            onBrowseMarkets()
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
                                        Text("Explore Markets", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    else -> {
                        val sortedPlans = state.exitPlans.sortedWith(
                            compareByDescending<ExitPlan> { it.isTriggered }
                                .thenByDescending { it.active }
                                .thenByDescending { it.createdAtMs },
                        )
                        itemsIndexed(
                            items = sortedPlans,
                            key = { _, plan -> "ep_${plan.id}" },
                        ) { _, plan ->
                            val held = holdingByMint[plan.tokenAddress]
                            val livePrice = livePrices[plan.tokenAddress]?.priceUsd
                                ?: held?.priceUsd?.takeIf { it > 0.0 }
                                ?: plan.lastObservedPriceUsd.takeIf { it > 0.0 }
                                ?: plan.entryPriceUsd
                            SwipeableExitPlanCard(
                                plan = plan,
                                livePriceUsd = livePrice,
                                heldBalance = held?.balance,
                                heldValueUsd = held?.let { it.balance * livePrice },
                                onTapCard = {
                                    HapticEngine.pulseTick(ctx)
                                    onEditExitPlan(plan)
                                },
                                onTapAvatar = {
                                    HapticEngine.pulseTick(ctx)
                                    onInspectMint(plan.tokenAddress)
                                },
                                onToggle = {
                                    HapticEngine.pulseTick(ctx)
                                    onToggleExitPlan(plan.id)
                                },
                                onExecuteSell = { sellPct, reason ->
                                    HapticEngine.pulseConfirm(ctx)
                                    onExecuteExitSell(plan.tokenAddress, sellPct, reason)
                                },
                                onRequestDelete = {
                                    HapticEngine.pulseTick(ctx)
                                    onRequestDeleteExitPlan(plan)
                                },
                            )
                        }

                        // Real Unprotected SPL Holdings in Connected Wallet
                        if (walletSplUnprotected.isNotEmpty()) {
                            item(key = "exit_plans_wallet_quick") {
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = if (state.exitPlans.isEmpty()) "Your wallet holdings" else "Unprotected wallet holdings",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 4.dp),
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = VigilPalette.SurfaceLow,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            walletSplUnprotected.forEachIndexed { idx, h ->
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable {
                                                            HapticEngine.pulseTick(ctx)
                                                            onOpenNewExitPlan(
                                                                AlertTokenPreset(
                                                                    symbol = h.symbol,
                                                                    name = h.name,
                                                                    tokenAddress = h.mint,
                                                                    currentPriceUsd = h.priceUsd,
                                                                    liquidityUsd = h.liquidityUsd,
                                                                    imageUrl = h.imageUrl,
                                                                ),
                                                            )
                                                        }
                                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                ) {
                                                    Row(
                                                        modifier = Modifier.weight(1f),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    ) {
                                                        VigilTokenAvatar(
                                                            symbol = h.symbol,
                                                            imageUrl = h.imageUrl,
                                                            size = 34.dp,
                                                        )
                                                        Column {
                                                            Text(
                                                                text = h.symbol,
                                                                color = VigilPalette.InkPrimary,
                                                                fontSize = 14.sp,
                                                                fontWeight = FontWeight.Bold,
                                                            )
                                                            Text(
                                                                text = "${PriceFormatter.formatTokenQty(h.balance)} ${h.symbol}  ${PriceFormatter.formatCompactUsd(h.valueUsd)}",
                                                                color = VigilPalette.InkMuted,
                                                                fontSize = 12.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = VigilPalette.VoltContainer,
                                                    ) {
                                                        Text(
                                                            text = "Protect",
                                                            color = VigilPalette.Volt,
                                                            fontSize = 12.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                                        )
                                                    }
                                                }
                                                if (idx < walletSplUnprotected.lastIndex) {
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

                        if (state.exitPlans.isNotEmpty()) {
                            item(key = "exit_plans_hint") {
                                Text(
                                    text = "Tap a plan to edit, tap token icon to audit, or swipe left to delete.",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 11.sp,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 2.dp),
                                )
                            }
                        }
                    }
                }
            } else if (state.alerts.isEmpty()) {
                item(key = "alerts_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(R.drawable.art_empty_alerts),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.size(148.dp),
                        )
                        Text(
                            text = "No alerts yet",
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = "Get notified when a token crosses your price target or loses liquidity.",
                            color = VigilPalette.InkSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                onOpenNewAlert()
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Create first alert", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else {
                // Slim search bar appears automatically when user tracks 4+ alerts
                if (state.alerts.size >= 4) {
                    item(key = "alerts_search") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 13.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_search),
                                    contentDescription = null,
                                    tint = VigilPalette.InkMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(9.dp))
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = "Filter ${state.alerts.size} alerts by token",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Body,
                                            fontSize = 13.sp,
                                        ),
                                        cursorBrush = SolidColor(VigilPalette.Volt),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(
                                        onClick = { searchQuery = "" },
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_close),
                                            contentDescription = "Clear filter",
                                            tint = VigilPalette.InkMuted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Editorial Underlined Filter Bar: All | Active | Triggered | Paused
                item(key = "alerts_filter_tabs") {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                        ) {
                            val counts = mapOf(
                                AlertFilterTab.ALL to state.alerts.size,
                                AlertFilterTab.ACTIVE to activeCount,
                                AlertFilterTab.TRIGGERED to triggeredCount,
                                AlertFilterTab.PAUSED to pausedCount,
                            )
                            AlertFilterTab.entries.forEach { tab ->
                                val count = counts[tab] ?: 0
                                val selected = activeFilter == tab
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clickable {
                                            HapticEngine.pulseTick(ctx)
                                            activeFilter = tab
                                        }
                                        .padding(top = 2.dp),
                                ) {
                                    Text(
                                        text = if (count > 0) "${tab.label} ($count)" else tab.label,
                                        color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(bottom = 8.dp),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(if (selected) 28.dp else 0.dp)
                                            .height(2.dp)
                                            .clip(CircleShape)
                                            .background(if (selected) VigilPalette.Volt else Color.Transparent),
                                    )
                                }
                            }
                        }
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    }
                }

                if (filteredAlerts.isEmpty()) {
                    item(key = "alerts_filtered_empty") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = if (searchQuery.isNotBlank()) "No matching alerts" else "No ${activeFilter.label.lowercase(Locale.US)} alerts",
                                    color = VigilPalette.InkPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                )
                                Text(
                                    text = if (searchQuery.isNotBlank()) {
                                        "Try another ticker or clear your filter."
                                    } else {
                                        "Pull down to check live prices or tap + to add an alert."
                                    },
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                } else {
                    // 1. Pinned Triggered Alerts Section (highest priority)
                    if (pinnedTriggered.isNotEmpty()) {
                        item(key = "sec_triggered_label") {
                            Text(
                                text = "TRIGGERED",
                                color = VigilPalette.Volt,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp,
                                modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                            )
                        }
                        item(key = "sec_triggered_ledger") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = VigilPalette.VoltContainer.copy(alpha = 0.55f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    pinnedTriggered.forEachIndexed { idx, alert ->
                                        val livePrice = livePrices[alert.tokenAddress]?.priceUsd
                                            ?: alert.lastValue.takeIf { it > 0 }
                                        SwipeableAlertLedgerRow(
                                            alert = alert,
                                            currentPriceUsd = livePrice,
                                            showAvatar = true,
                                            showSymbol = true,
                                            onTapRow = {
                                                HapticEngine.pulseTick(ctx)
                                                onEditAlert(alert)
                                            },
                                            onTapAvatar = {
                                                HapticEngine.pulseTick(ctx)
                                                onInspectMint(alert.tokenAddress)
                                            },
                                            onToggle = {
                                                HapticEngine.pulseTick(ctx)
                                                onToggleAlert(alert.id)
                                            },
                                            onQuickSwap = {
                                                HapticEngine.pulseTick(ctx)
                                                onQuickSwapMint(alert.tokenAddress)
                                            },
                                            onRequestDelete = {
                                                HapticEngine.pulseTick(ctx)
                                                onRequestDeleteAlert(alert)
                                            },
                                        )
                                        if (idx < pinnedTriggered.lastIndex) {
                                            HorizontalDivider(
                                                color = VigilPalette.Hairline,
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(start = 66.dp, end = 14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Grouped Multi-Rule Tokens (2+ alerts on the same token collapse neatly under 1 token header)
                    itemsIndexed(
                        items = multiAlertGroups,
                        key = { _, entry -> "grp_${entry.key}" },
                    ) { _, entry ->
                        val mint = entry.key
                        val groupAlerts = entry.value
                        val lead = groupAlerts.first()
                        val livePrice = livePrices[mint]?.priceUsd ?: lead.lastValue.takeIf { it > 0 }

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // Clickable Token Group Header (opens Token Dossier)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            HapticEngine.pulseTick(ctx)
                                            onInspectMint(mint)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        VigilTokenAvatar(
                                            symbol = lead.symbol,
                                            imageUrl = lead.imageUrl,
                                            size = 30.dp,
                                            shape = RoundedCornerShape(9.dp),
                                        )
                                        Text(
                                            text = lead.symbol,
                                            color = VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                        )
                                        Text(
                                            text = "${groupAlerts.size} alerts",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 12.sp,
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (livePrice != null && livePrice > 0.0) {
                                            Text(
                                                text = PriceFormatter.formatUsdPrice(livePrice),
                                                color = VigilPalette.InkSecondary,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                        Icon(
                                            painter = painterResource(R.drawable.ic_chevron_right),
                                            contentDescription = "Inspect token",
                                            tint = VigilPalette.InkMuted,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                                HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                                groupAlerts.forEachIndexed { idx, alert ->
                                    SwipeableAlertLedgerRow(
                                        alert = alert,
                                        currentPriceUsd = livePrice,
                                        showAvatar = false,
                                        showSymbol = false,
                                        onTapRow = {
                                            HapticEngine.pulseTick(ctx)
                                            onEditAlert(alert)
                                        },
                                        onTapAvatar = {
                                            HapticEngine.pulseTick(ctx)
                                            onInspectMint(alert.tokenAddress)
                                        },
                                        onToggle = {
                                            HapticEngine.pulseTick(ctx)
                                            onToggleAlert(alert.id)
                                        },
                                        onQuickSwap = {
                                            HapticEngine.pulseTick(ctx)
                                            onQuickSwapMint(alert.tokenAddress)
                                        },
                                        onRequestDelete = {
                                            HapticEngine.pulseTick(ctx)
                                            onRequestDeleteAlert(alert)
                                        },
                                    )
                                    if (idx < groupAlerts.lastIndex) {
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

                    // 3. Single-Rule Tokens Unified Clean Ledger (1 quiet container, 0.5dp hairlines — scales smoothly to 20-50+ tokens!)
                    if (singleAlertRows.isNotEmpty()) {
                        item(key = "sec_single_ledger") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    singleAlertRows.forEachIndexed { idx, alert ->
                                        val livePrice = livePrices[alert.tokenAddress]?.priceUsd
                                            ?: alert.lastValue.takeIf { it > 0 }
                                        SwipeableAlertLedgerRow(
                                            alert = alert,
                                            currentPriceUsd = livePrice,
                                            showAvatar = true,
                                            showSymbol = true,
                                            onTapRow = {
                                                HapticEngine.pulseTick(ctx)
                                                onEditAlert(alert)
                                            },
                                            onTapAvatar = {
                                                HapticEngine.pulseTick(ctx)
                                                onInspectMint(alert.tokenAddress)
                                            },
                                            onToggle = {
                                                HapticEngine.pulseTick(ctx)
                                                onToggleAlert(alert.id)
                                            },
                                            onQuickSwap = {
                                                HapticEngine.pulseTick(ctx)
                                                onQuickSwapMint(alert.tokenAddress)
                                            },
                                            onRequestDelete = {
                                                HapticEngine.pulseTick(ctx)
                                                onRequestDeleteAlert(alert)
                                            },
                                        )
                                        if (idx < singleAlertRows.lastIndex) {
                                            HorizontalDivider(
                                                color = VigilPalette.Hairline,
                                                thickness = 0.5.dp,
                                                modifier = Modifier.padding(start = 64.dp, end = 14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item(key = "alerts_gesture_hint") {
                        Text(
                            text = "Tap an alert to edit, tap token icon to inspect, or swipe left to delete.",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                        )
                    }
                }
            }

            item(key = "alerts_footer") { CoinGeckoFooter() }
        }
    }

    if (showWatchedWalletsSheet && state.watchedWallets.isNotEmpty()) {
        WatchedWalletsSheet(
            wallets = state.watchedWallets,
            selectedAddress = state.selectedWatchFilterAddress,
            onSelectFilterAddress = onSelectWatchFilter,
            onOpenAddWallet = onOpenAddWatchWallet,
            onEditWallet = onEditWatchedWallet,
            onToggleNotify = onToggleWatchedWalletNotify,
            onDismiss = { showWatchedWalletsSheet = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableExitPlanCard(
    plan: ExitPlan,
    livePriceUsd: Double,
    heldBalance: Double?,
    heldValueUsd: Double?,
    onTapCard: () -> Unit,
    onTapAvatar: () -> Unit,
    onToggle: () -> Unit,
    onExecuteSell: (sellPercent: Int, reason: String) -> Unit,
    onRequestDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState()
    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onRequestDelete()
            dismissState.snapTo(SwipeToDismissBoxValue.Settled)
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(VigilPalette.DangerSurface)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_trash),
                        contentDescription = "Delete exit plan",
                        tint = VigilPalette.Danger,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Delete",
                        color = VigilPalette.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        },
        content = {
            ExitPlanCardContent(
                plan = plan,
                livePriceUsd = livePriceUsd,
                heldBalance = heldBalance,
                heldValueUsd = heldValueUsd,
                onTapCard = onTapCard,
                onTapAvatar = onTapAvatar,
                onToggle = onToggle,
                onExecuteSell = onExecuteSell,
            )
        },
    )
}

@Composable
private fun ExitPlanCardContent(
    plan: ExitPlan,
    livePriceUsd: Double,
    heldBalance: Double?,
    heldValueUsd: Double?,
    onTapCard: () -> Unit,
    onTapAvatar: () -> Unit,
    onToggle: () -> Unit,
    onExecuteSell: (sellPercent: Int, reason: String) -> Unit,
) {
    val pctVsEntry = if (plan.entryPriceUsd > 0.0 && livePriceUsd > 0.0) {
        ((livePriceUsd - plan.entryPriceUsd) / plan.entryPriceUsd) * 100.0
    } else 0.0
    val isUp = pctVsEntry >= 0.005
    val isDown = pctVsEntry <= -0.005
    val pctTone = when {
        isUp -> VigilPalette.Safe
        isDown -> VigilPalette.Danger
        else -> VigilPalette.InkSecondary
    }
    val pctBg = when {
        isUp -> VigilPalette.SafeSurface
        isDown -> VigilPalette.DangerSurface
        else -> VigilPalette.SurfaceMid
    }
    val isEmergency = plan.triggeredKind == ExitTriggerKind.RUG_GUARD || plan.triggeredKind == ExitTriggerKind.STOP_LOSS
    val cardAlpha = if (plan.active || plan.isTriggered) 1f else 0.56f

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (plan.isTriggered && isEmergency) VigilPalette.DangerSurface else VigilPalette.SurfaceLow,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(cardAlpha)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onTapCard() },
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
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onTapAvatar() },
                    ) {
                        VigilTokenAvatar(
                            symbol = plan.symbol,
                            imageUrl = plan.imageUrl,
                            size = 38.dp,
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Text(
                                text = plan.symbol,
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = pctBg,
                            ) {
                                Text(
                                    text = PriceFormatter.formatSignedPct(pctVsEntry),
                                    color = pctTone,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                        }
                        val subtitleLine = when {
                            heldBalance != null && heldBalance > 0.0 && heldValueUsd != null ->
                                "${PriceFormatter.formatTokenQty(heldBalance)} ${plan.symbol}  ${PriceFormatter.formatCompactUsd(heldValueUsd)}"
                            livePriceUsd > 0.0 ->
                                "Now ${PriceFormatter.formatUsdPrice(livePriceUsd)}  Entry ${PriceFormatter.formatUsdPrice(plan.entryPriceUsd)}"
                            else ->
                                "Entry ${PriceFormatter.formatUsdPrice(plan.entryPriceUsd)}"
                        }
                        Text(
                            text = subtitleLine,
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                if (plan.isTriggered) {
                    val sellPct = (plan.triggeredSellPct ?: 100).coerceIn(10, 100)
                    Surface(
                        onClick = {
                            onExecuteSell(
                                sellPct,
                                "${plan.triggeredKind?.label ?: "Exit plan"}: selling $sellPct% ${plan.symbol} to SOL",
                            )
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = if (isEmergency) VigilPalette.Danger else VigilPalette.Volt,
                    ) {
                        Text(
                            text = if (isEmergency) "Sell $sellPct%" else "Sell $sellPct%",
                            color = if (isEmergency) Color.White else VigilPalette.OnVolt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                } else {
                    Switch(
                        checked = plan.active,
                        onCheckedChange = { onToggle() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = VigilPalette.OnVolt,
                            checkedTrackColor = VigilPalette.Volt,
                            checkedBorderColor = VigilPalette.Volt,
                            uncheckedThumbColor = VigilPalette.InkSecondary,
                            uncheckedTrackColor = VigilPalette.SurfaceMid,
                            uncheckedBorderColor = VigilPalette.BorderSubtle,
                        ),
                    )
                }
            }

            if (plan.isTriggered && !plan.triggeredReason.isNullOrBlank()) {
                Text(
                    text = plan.triggeredReason,
                    color = if (isEmergency) VigilPalette.Danger else VigilPalette.Safe,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 16.sp,
                )
            } else if (plan.takeProfitPct != null || plan.stopLossPct != null) {
                // Clean SL -> Entry -> TP range progress track
                val minPct = (plan.stopLossPct ?: -30.0).coerceAtMost(-5.0)
                val maxPct = (plan.takeProfitPct ?: 100.0).coerceAtLeast(10.0)
                val span = (maxPct - minPct).coerceAtLeast(1.0)
                val normLive = ((pctVsEntry - minPct) / span).toFloat().coerceIn(0.03f, 0.97f)
                val normEntry = ((0.0 - minPct) / span).toFloat().coerceIn(0.08f, 0.92f)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.SurfaceMid),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(normLive)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(if (pctVsEntry >= 0.0) VigilPalette.Safe else VigilPalette.Danger),
                    )
                    // Subtle entry anchor tick
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(normEntry)
                            .height(5.dp),
                        contentAlignment = Alignment.CenterEnd,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(2.dp)
                                .height(5.dp)
                                .background(VigilPalette.InkPrimary),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ExitPlanEvaluator.compactRulesText(plan),
                    color = VigilPalette.InkMuted,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (!plan.isTriggered && plan.active) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Sell now",
                        color = VigilPalette.Volt,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable {
                                onExecuteSell(
                                    100,
                                    "Manual exit: selling ${plan.symbol} to SOL",
                                )
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableAlertLedgerRow(
    alert: GuardAlert,
    currentPriceUsd: Double?,
    showAvatar: Boolean,
    showSymbol: Boolean,
    onTapRow: () -> Unit,
    onTapAvatar: () -> Unit,
    onToggle: () -> Unit,
    onQuickSwap: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val dismissState = rememberSwipeToDismissBoxState()

    LaunchedEffect(dismissState.currentValue) {
        if (dismissState.currentValue == SwipeToDismissBoxValue.EndToStart) {
            onRequestDelete()
            dismissState.reset()
        }
    }

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = true,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(VigilPalette.DangerSurface)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_trash),
                        contentDescription = "Delete",
                        tint = VigilPalette.Danger,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "Delete",
                        color = VigilPalette.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        },
        content = {
            CompactAlertRowContent(
                alert = alert,
                currentPriceUsd = currentPriceUsd,
                showAvatar = showAvatar,
                showSymbol = showSymbol,
                onTapRow = onTapRow,
                onTapAvatar = onTapAvatar,
                onToggle = onToggle,
                onQuickSwap = onQuickSwap,
            )
        },
    )
}

@Composable
private fun CompactAlertRowContent(
    alert: GuardAlert,
    currentPriceUsd: Double?,
    showAvatar: Boolean,
    showSymbol: Boolean,
    onTapRow: () -> Unit,
    onTapAvatar: () -> Unit,
    onToggle: () -> Unit,
    onQuickSwap: () -> Unit,
) {
    val isPriceCondition = alert.condition == GuardCondition.PRICE_BELOW || alert.condition == GuardCondition.PRICE_ABOVE
    val compactRule = when (alert.condition) {
        GuardCondition.PRICE_BELOW -> "Below ${PriceFormatter.formatUsdPrice(alert.threshold)}"
        GuardCondition.PRICE_ABOVE -> "Above ${PriceFormatter.formatUsdPrice(alert.threshold)}"
        GuardCondition.PCT_MOVE_24H -> "Move ±${String.format(Locale.US, "%.1f", alert.threshold)}% (24h)"
        GuardCondition.LIQUIDITY_DROP -> "Liquidity -${String.format(Locale.US, "%.0f", alert.threshold)}%"
        GuardCondition.WHALE_SELL_SPIKE -> "Whale sells >${String.format(Locale.US, "%.0f", alert.threshold)}%"
        GuardCondition.RISK_ABOVE -> "Safety risk alert"
    }

    val distPct = if (isPriceCondition && currentPriceUsd != null && currentPriceUsd > 0.0 && alert.threshold > 0.0) {
        ((alert.threshold - currentPriceUsd) / currentPriceUsd) * 100.0
    } else {
        null
    }

    val rowBg = if (alert.triggered) Color.Transparent else VigilPalette.SurfaceLow
    val contentAlpha = if (alert.active || alert.triggered) 1f else 0.56f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(rowBg)
            .clickable { onTapRow() },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 14.dp,
                    end = 12.dp,
                    top = if (showAvatar) 11.dp else 9.dp,
                    bottom = if (distPct != null && alert.active) 8.dp else 11.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showAvatar) {
                Box(
                    modifier = Modifier
                        .alpha(contentAlpha)
                        .clip(RoundedCornerShape(11.dp))
                        .clickable { onTapAvatar() },
                ) {
                    VigilTokenAvatar(
                        symbol = alert.symbol,
                        imageUrl = alert.imageUrl,
                        size = 38.dp,
                        shape = RoundedCornerShape(11.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .alpha(contentAlpha),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    if (showSymbol) {
                        Text(
                            text = alert.symbol,
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = compactRule,
                        color = if (showSymbol) VigilPalette.InkSecondary else VigilPalette.InkPrimary,
                        fontSize = 13.sp,
                        fontWeight = if (showSymbol) FontWeight.Medium else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (showAvatar && currentPriceUsd != null && currentPriceUsd > 0.0) {
                        Text(
                            text = "Now ${PriceFormatter.formatUsdPrice(currentPriceUsd)}",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                        )
                    }
                    if (distPct != null) {
                        Text(
                            text = "${if (distPct >= 0) "+" else ""}${String.format(Locale.US, "%.1f", distPct)}%",
                            color = when {
                                alert.triggered -> VigilPalette.Volt
                                abs(distPct) <= 5.0 -> VigilPalette.Safe
                                else -> VigilPalette.InkMuted
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    val modeTag = when {
                        alert.triggered -> "Triggered"
                        !alert.active -> "Paused"
                        alert.repeat -> "Repeat"
                        else -> "Once"
                    }
                    Text(
                        text = modeTag,
                        color = if (alert.triggered) VigilPalette.Volt else VigilPalette.InkMuted,
                        fontSize = 11.sp,
                        fontWeight = if (alert.triggered) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            if (alert.triggered) {
                Surface(
                    onClick = onQuickSwap,
                    shape = RoundedCornerShape(10.dp),
                    color = VigilPalette.Volt,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_swap),
                            contentDescription = null,
                            tint = VigilPalette.OnVolt,
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = "Swap",
                            color = VigilPalette.OnVolt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            } else {
                Switch(
                    checked = alert.active,
                    onCheckedChange = { onToggle() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = VigilPalette.OnVolt,
                        checkedTrackColor = VigilPalette.Volt,
                        checkedBorderColor = VigilPalette.Volt,
                        uncheckedThumbColor = VigilPalette.InkSecondary,
                        uncheckedTrackColor = VigilPalette.SurfaceHigh,
                        uncheckedBorderColor = VigilPalette.SurfaceHigh,
                    ),
                )
            }
        }

        // Subtle 2dp proximity rail at the bottom edge of active price alerts
        if (distPct != null && (alert.active || alert.triggered)) {
            val proximity = (1f - (abs(distPct).toFloat() / 35f)).coerceIn(0.06f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = if (showAvatar) 64.dp else 14.dp, end = 14.dp, bottom = 7.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(1.dp))
                    .background(VigilPalette.SurfaceHigh),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(proximity)
                        .height(2.dp)
                        .clip(RoundedCornerShape(1.dp))
                        .background(if (alert.triggered) VigilPalette.Volt else VigilPalette.Safe),
                )
            }
        }
    }
}
