package com.vigilseeker.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.components.AddWatchedWalletSheet
import com.vigilseeker.app.ui.components.BuyTokenSheet
import com.vigilseeker.app.ui.components.SetAlertSheet
import com.vigilseeker.app.ui.components.SetExitPlanSheet
import com.vigilseeker.app.ui.components.SettingsSheet
import com.vigilseeker.app.ui.components.TokenDossierSheet
import com.vigilseeker.app.ui.components.VigilActionSnackbar
import com.vigilseeker.app.ui.components.VigilBottomDock
import com.vigilseeker.app.ui.components.VigilCanvasBackdrop
import com.vigilseeker.app.ui.components.VigilConfirmDialog
import com.vigilseeker.app.ui.components.VigilPaySheet
import com.vigilseeker.app.ui.components.VigilReceiveSheet
import com.vigilseeker.app.ui.components.VigilSplashOverlay
import com.vigilseeker.app.ui.components.WalletCleanupSheet
import com.vigilseeker.app.ui.components.WalletInspectorSheet
import com.vigilseeker.app.ui.components.WidgetPreviewSheet
import com.vigilseeker.app.ui.screens.AlertsScreen
import com.vigilseeker.app.ui.screens.PulseScreen
import com.vigilseeker.app.ui.screens.ScanPayScreen
import com.vigilseeker.app.ui.screens.VaultScreen
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilTheme
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.PriceFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val viewModel: VigilViewModel by viewModels()

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { /* handled gracefully in NotificationHelper */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        handleIncomingIntent(intent)

        setContent {
            VigilTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val livePrices by viewModel.livePrices.collectAsStateWithLifecycle()
                var showSplash by rememberSaveable { mutableStateOf(true) }

                val showDossier = state.selectedPool != null ||
                    state.tokenAudit != null ||
                    state.isAuditingToken ||
                    state.auditError != null ||
                    state.auditDetectedWallet

                val anyDialogOpen = state.confirmDeleteAlert != null ||
                    state.confirmDeleteExitPlan != null ||
                    state.confirmDeleteWatchedWallet != null ||
                    state.confirmDisconnectWallet ||
                    state.confirmSwitchCluster != null ||
                    state.confirmHoneypotSwap ||
                    state.confirmReclaimRent ||
                    state.confirmRevokeApproval != null ||
                    state.confirmRevokeAllApprovals

                // Full cascading Android BackHandler across every dialog, modal sheet, and tab
                BackHandler(
                    enabled = anyDialogOpen ||
                        state.showWidgetPreviewSheet ||
                        state.showWalletCleanupSheet ||
                        state.showAddWatchWalletSheet ||
                        state.showExitPlanSheet ||
                        state.showSetAlertSheet ||
                        state.showSettingsSheet ||
                        state.showPaySheet ||
                        state.showReceiveSheet ||
                        state.showBuySheet ||
                        showDossier ||
                        state.showWalletInspectorSheet ||
                        state.activeTab != VigilTab.PULSE,
                ) {
                    when {
                        state.confirmHoneypotSwap -> viewModel.dismissHoneypotSwapDialog()
                        state.confirmReclaimRent -> viewModel.dismissReclaimRentDialog()
                        state.confirmRevokeApproval != null -> viewModel.dismissRevokeApprovalDialog()
                        state.confirmRevokeAllApprovals -> viewModel.dismissRevokeAllApprovalsDialog()
                        state.confirmDeleteAlert != null -> viewModel.dismissDeleteAlertDialog()
                        state.confirmDeleteExitPlan != null -> viewModel.dismissDeleteExitPlanDialog()
                        state.confirmDeleteWatchedWallet != null -> viewModel.dismissDeleteWatchedWalletDialog()
                        state.confirmDisconnectWallet -> viewModel.dismissDisconnectWalletDialog()
                        state.confirmSwitchCluster != null -> viewModel.dismissClusterSwitchDialog()
                        state.showWidgetPreviewSheet -> viewModel.dismissWidgetPreviewSheet()
                        state.showWalletCleanupSheet -> viewModel.dismissWalletCleanupSheet()
                        state.showAddWatchWalletSheet -> viewModel.dismissAddWatchedWalletSheet()
                        state.showExitPlanSheet -> viewModel.dismissExitPlanSheet()
                        state.showSetAlertSheet -> viewModel.dismissSetAlertSheet()
                        state.showSettingsSheet -> viewModel.dismissSettingsSheet()
                        state.showPaySheet -> viewModel.dismissPaySheet()
                        state.showReceiveSheet -> viewModel.dismissReceiveSheet()
                        state.showBuySheet -> viewModel.dismissBuySheet()
                        showDossier -> viewModel.dismissAuditSheet()
                        state.showWalletInspectorSheet -> viewModel.dismissWalletInspectorSheet()
                        state.activeTab != VigilTab.PULSE -> viewModel.selectTab(VigilTab.PULSE)
                    }
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    VigilCanvasBackdrop()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .clipToBounds(),
                    ) {
                        // Subtle Live Offline Banner when connectivity is lost
                        AnimatedVisibility(visible = !state.isOnline) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(VigilPalette.DangerSurface)
                                    .padding(vertical = 6.dp, horizontal = 16.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "Offline, showing cached prices",
                                    color = VigilPalette.Danger,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }

                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AnimatedContent(
                                targetState = state.activeTab,
                                transitionSpec = {
                                    // Peer tabs crossfade cleanly without sideways slide (anti-ui-slop navigation law)
                                    fadeIn(tween(150, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)))
                                        .togetherWith(fadeOut(tween(110, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))))
                                },
                                label = "vigil_tab_transition",
                            ) { activeTab ->
                                when (activeTab) {
                                    VigilTab.PULSE -> PulseScreen(
                                        state = state,
                                        livePricesFlow = viewModel.livePrices,
                                        streamStateFlow = viewModel.streamState,
                                        onOpenScanTab = { viewModel.selectTab(VigilTab.SCAN) },
                                        onOpenVaultTab = { viewModel.selectTab(VigilTab.VAULT) },
                                        onOpenSettings = viewModel::openSettingsSheet,
                                        onSearchChange = viewModel::updateSearchQuery,
                                        onSearchSubmit = viewModel::submitSearch,
                                        onAcceptClipboard = viewModel::acceptClipboardSuggestion,
                                        onDismissClipboard = viewModel::dismissClipboardSuggestion,
                                        onSelectFeedTab = viewModel::selectFeedTab,
                                        onSelectNewsScope = viewModel::selectNewsScope,
                                        onRetryNews = { viewModel.loadNewsFeed(loadMore = false) },
                                        onSelectDuration = viewModel::setTrendingDuration,
                                        onFilterSelect = viewModel::setRiskFilter,
                                        onCycleSort = {
                                            val all = MarketSort.entries
                                            val next = all[(all.indexOf(state.marketSort) + 1) % all.size]
                                            viewModel.setMarketSort(next)
                                        },
                                        onRefresh = { viewModel.refreshRadar(fromPull = true) },
                                        onLoadNextPage = viewModel::loadNextPage,
                                        onSelectPool = viewModel::openPoolDetail,
                                        onInspectTokenMint = { mint -> viewModel.openTokenAudit(mint) },
                                        onInspectStock = viewModel::inspectStock,
                                    )

                                    VigilTab.SCAN -> ScanPayScreen(
                                        isScannerActive = !showDossier &&
                                            !state.showBuySheet &&
                                            !state.showPaySheet &&
                                            !state.showReceiveSheet &&
                                            !state.showWalletInspectorSheet &&
                                            !state.showSettingsSheet &&
                                            !state.showSetAlertSheet &&
                                            !state.showExitPlanSheet &&
                                            !state.showAddWatchWalletSheet &&
                                            !state.showWalletCleanupSheet &&
                                            !state.showWidgetPreviewSheet &&
                                            !showSplash,
                                        onScannedText = viewModel::handleScannedInput,
                                        onOpenReceive = viewModel::openReceiveSheet,
                                        onOpenWalletInspector = viewModel::openWalletInspectorSheet,
                                    )

                                    VigilTab.ALERTS -> AlertsScreen(
                                        state = state,
                                        livePricesFlow = viewModel.livePrices,
                                        onSelectSection = viewModel::selectAlertsSection,
                                        onConnectWallet = { viewModel.connectWallet(this@MainActivity) },
                                        onBrowseMarkets = { viewModel.selectTab(VigilTab.PULSE) },
                                        onSelectWatchFilter = viewModel::selectWatchFilter,
                                        onOpenAddWatchWallet = { viewModel.openAddWatchedWalletSheet() },
                                        onEditWatchedWallet = viewModel::openEditWatchedWalletSheet,
                                        onToggleWatchedWalletNotify = viewModel::toggleWatchedWalletNotify,
                                        onRefreshWatchFeed = { viewModel.refreshWalletWatchFeed(showSpinner = true, notifyNew = false) },
                                        onOpenNewExitPlan = viewModel::openNewExitPlanSheet,
                                        onEditExitPlan = viewModel::openEditExitPlanSheet,
                                        onToggleExitPlan = viewModel::toggleExitPlan,
                                        onRequestDeleteExitPlan = viewModel::requestDeleteExitPlan,
                                        onExecuteExitSell = { mint, pct, reason ->
                                            viewModel.openSellSheet(mint, pct, reason)
                                        },
                                        onOpenNewAlert = { viewModel.openNewAlertSheet(null) },
                                        onEditAlert = viewModel::openEditAlertSheet,
                                        onToggleAlert = viewModel::toggleGuardAlert,
                                        onRequestDeleteAlert = viewModel::requestDeleteGuardAlert,
                                        onInspectMint = viewModel::openTokenAudit,
                                        onQuickSwapMint = { mint ->
                                            viewModel.openTokenAudit(mint)
                                            viewModel.openBuySheet(mint)
                                        },
                                        onRunCheckNow = viewModel::runAlertsCheckNow,
                                    )

                                    VigilTab.VAULT -> VaultScreen(
                                        state = state,
                                        onOpenSettings = viewModel::openSettingsSheet,
                                        onConnect = { viewModel.connectWallet(this@MainActivity) },
                                        onRefreshWallet = {
                                            viewModel.refreshWalletState()
                                            viewModel.scanOwnWalletProtection()
                                            viewModel.scanOwnWalletCleanup()
                                        },
                                        onOpenReceive = viewModel::openReceiveSheet,
                                        onOpenSend = viewModel::openPaySheet,
                                        onRetryOwnScan = {
                                            viewModel.scanOwnWalletProtection()
                                            viewModel.scanOwnWalletCleanup()
                                        },
                                        onRefreshOwnHistory = { viewModel.loadOwnWalletHistory(loadMore = false) },
                                        onLoadMoreOwnHistory = { viewModel.loadOwnWalletHistory(loadMore = true) },
                                        onInspectHoldingMint = viewModel::openTokenAudit,
                                        onOpenExitPlans = {
                                            viewModel.selectAlertsSection(1)
                                            viewModel.selectTab(VigilTab.ALERTS)
                                        },
                                        onProtectHolding = { preset ->
                                            viewModel.openNewExitPlanSheet(preset)
                                        },
                                        onOpenWalletCleanup = { preferApprovals ->
                                            viewModel.openWalletCleanupSheet(preferApprovals)
                                        },
                                        onRescanCleanup = { viewModel.scanOwnWalletCleanup() },
                                        onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                                    )
                                }
                            }
                        }
                    }

                    // Floating Obsidian Navigation Dock + smooth OLED bottom fade scrim
                    AnimatedVisibility(
                        visible = !showDossier &&
                            !state.showBuySheet &&
                            !state.showPaySheet &&
                            !state.showReceiveSheet &&
                            !state.showWalletInspectorSheet &&
                            !state.showWalletCleanupSheet,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(120)),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to Color.Transparent,
                                            0.38f to VigilPalette.Canvas.copy(alpha = 0.86f),
                                            1.0f to VigilPalette.Canvas,
                                        ),
                                    ),
                                ),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            VigilBottomDock(
                                activeTab = state.activeTab,
                                onSelect = viewModel::selectTab,
                                activeAlertsCount = state.alerts.count { it.active } +
                                    state.exitPlans.count { it.active || it.isTriggered } +
                                    state.watchedWallets.count { it.active && it.notifyEnabled },
                            )
                        }
                    }

                    // Full-Screen External Wallet Inspector (launched from Scan -> Check wallet)
                    AnimatedVisibility(
                        visible = state.showWalletInspectorSheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 6 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 6 },
                    ) {
                        WalletInspectorSheet(
                            state = state,
                            onDismiss = viewModel::dismissWalletInspectorSheet,
                            onOpenSettings = viewModel::openSettingsSheet,
                            onAddressChange = viewModel::updateXrayInput,
                            onRunCheck = viewModel::scanWalletXray,
                            onRefreshHistory = { viewModel.loadExternalWalletHistory(loadMore = false) },
                            onLoadMoreHistory = { viewModel.loadExternalWalletHistory(loadMore = true) },
                            onInspectHoldingMint = viewModel::openTokenAudit,
                            onWatchWallet = { addr ->
                                val existing = state.watchedWallets.firstOrNull {
                                    it.address.equals(addr, ignoreCase = true)
                                }
                                if (existing != null) viewModel.openEditWatchedWalletSheet(existing)
                                else viewModel.openAddWatchedWalletSheet(prefillAddress = addr)
                            },
                            onSendToWallet = viewModel::openScannedAddressInPay,
                            onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                        )
                    }

                    // Full-Bleed Deep Token Dossier
                    AnimatedVisibility(
                        visible = showDossier,
                        enter = fadeIn(tween(180)) + slideInVertically(spring(0.88f, 440f)) { it / 7 },
                        exit = fadeOut(tween(150)) + slideOutVertically(tween(170)) { it / 8 },
                    ) {
                        val activeMint = state.activeAuditMint ?: state.selectedPool?.tokenAddress.orEmpty()
                        val matchingExitPlan = state.exitPlans.firstOrNull {
                            it.tokenAddress.equals(activeMint, ignoreCase = true)
                        }
                        val watchedLower = state.watchedWallets.map { it.address.lowercase() }.toSet()
                        TokenDossierSheet(
                            pool = state.selectedPool,
                            audit = state.tokenAudit,
                            tokenNews = state.tokenNews,
                            isLoadingTokenNews = state.isLoadingTokenNews,
                            liveTick = livePrices[activeMint],
                            activeAddress = activeMint,
                            activeTimeframe = state.auditTimeframe,
                            isStarred = activeMint in state.watchlistMints,
                            alertsCountForToken = state.alerts.count {
                                it.active && it.tokenAddress.equals(activeMint, ignoreCase = true)
                            },
                            heldBalance = viewModel.connectedTokenBalance(activeMint),
                            activeExitPlan = matchingExitPlan,
                            watchedAddressesLower = watchedLower,
                            ownWalletAddressLower = state.walletAddress?.lowercase(),
                            isLoading = state.isAuditingToken,
                            error = state.auditError,
                            detectedAsWallet = state.auditDetectedWallet,
                            openedFromScan = state.auditOpenedFromScan,
                            onDismiss = viewModel::dismissAuditSheet,
                            onRetry = viewModel::retryActiveAudit,
                            onToggleStar = viewModel::toggleWatchlist,
                            onCopyAddress = { viewModel.showSnackbar("Contract address copied") },
                            onSelectTimeframe = viewModel::switchAuditTimeframe,
                            onOpenBuySheet = { viewModel.openBuySheet(activeMint) },
                            onOpenAlertSheet = { preset -> viewModel.openNewAlertSheet(preset) },
                            onOpenExitPlan = { preset, existing ->
                                if (existing != null) viewModel.openEditExitPlanSheet(existing)
                                else viewModel.openNewExitPlanSheet(preset)
                            },
                            onWatchWalletAddress = { addr, suggestedLabel ->
                                val existing = state.watchedWallets.firstOrNull {
                                    it.address.equals(addr, ignoreCase = true)
                                }
                                if (existing != null) viewModel.openEditWatchedWalletSheet(existing)
                                else viewModel.openAddWatchedWalletSheet(addr, suggestedLabel)
                            },
                            onCheckAsWallet = viewModel::openScannedAddressInWalletCheck,
                            onSendSolToAddress = viewModel::openScannedAddressInPay,
                        )
                    }

                    // Full-Screen Two-Way Swap Sheet + Post-Swap Receipt
                    AnimatedVisibility(
                        visible = state.showBuySheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 5 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                    ) {
                        val mint = state.tokenAudit?.tokenAddress ?: state.selectedPool?.tokenAddress.orEmpty()
                        BuyTokenSheet(
                            state = state,
                            tokenBalance = viewModel.connectedTokenBalance(mint),
                            isHighExitDanger = viewModel.isCurrentTokenHighExitDanger(),
                            onDismiss = viewModel::dismissBuySheet,
                            onFlipDirection = viewModel::flipSwapDirection,
                            onAmountChange = viewModel::updateBuySolAmount,
                            onApplyPreset = viewModel::applySwapPercentagePreset,
                            onSelectSlippageBps = viewModel::setSwapSlippageBps,
                            onConfirmBuy = { viewModel.requestExecuteSwap(this@MainActivity) },
                            onSetExitPlan = { preset -> viewModel.openNewExitPlanSheet(preset) },
                            onCopyTx = { viewModel.showSnackbar("Transaction signature copied") },
                        )
                    }

                    // Unified Full-Screen Pay & Send Keypad Sheet
                    AnimatedVisibility(
                        visible = state.showPaySheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 5 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                    ) {
                        VigilPaySheet(
                            state = state,
                            onDismiss = viewModel::dismissPaySheet,
                            onOpenScanner = {
                                viewModel.dismissPaySheet()
                                viewModel.selectTab(VigilTab.SCAN)
                            },
                            onOpenWallet = { viewModel.selectTab(VigilTab.VAULT) },
                            onClearDraft = viewModel::clearPaymentDraft,
                            onExecutePayment = { recipient, solAmt, memo ->
                                viewModel.executeSolanaPayment(
                                    host = this@MainActivity,
                                    recipientInput = recipient,
                                    solAmount = solAmt,
                                    memoNote = memo,
                                )
                            },
                        )
                    }

                    // Unified Full-Screen Receive QR Sheet
                    AnimatedVisibility(
                        visible = state.showReceiveSheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 5 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                    ) {
                        VigilReceiveSheet(
                            state = state,
                            onDismiss = viewModel::dismissReceiveSheet,
                            onOpenWallet = { viewModel.selectTab(VigilTab.VAULT) },
                            onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                        )
                    }

                    // Modal Bottom Sheets (Settings, Widget Preview, Set/Edit Alert, Self-Custody Exit Plan)
                    if (state.showSettingsSheet) {
                        SettingsSheet(
                            state = state,
                            onDismiss = viewModel::dismissSettingsSheet,
                            onOpenWidgetPreview = viewModel::openWidgetPreviewSheet,
                            onPreviewNotification = viewModel::testGuardNotification,
                            onSelectCluster = viewModel::requestClusterSwitch,
                            onRequestDevnetAirdrop = viewModel::requestDevnetAirdrop,
                            onRequestDisconnectWallet = viewModel::requestDisconnectWallet,
                        )
                    }

                    if (state.showWidgetPreviewSheet) {
                        WidgetPreviewSheet(
                            state = state,
                            onSelectMode = viewModel::setWidgetDisplayMode,
                            onAddWatchToken = viewModel::addWidgetWatchToken,
                            onRemoveWatchToken = viewModel::removeWidgetWatchToken,
                            onMoveWatchTokenUp = viewModel::moveWidgetWatchTokenUp,
                            onResetWatchToAuto = viewModel::resetWidgetWatchToAuto,
                            onSearchTokens = viewModel::searchTokensForWidget,
                            onConnectWallet = { viewModel.connectWallet(this@MainActivity) },
                            onPinWidget = { viewModel.requestPinHomeWidget() },
                            onSyncWidgetNow = viewModel::syncHomeWidgetNow,
                            onDismiss = viewModel::dismissWidgetPreviewSheet,
                        )
                    }

                    if (state.showSetAlertSheet) {
                        SetAlertSheet(
                            state = state,
                            onSearchTokens = viewModel::searchTokensForAlert,
                            onSave = viewModel::saveGuardAlert,
                            onInspectToken = viewModel::openTokenAudit,
                            onDeleteAlert = viewModel::requestDeleteGuardAlert,
                            onDismiss = viewModel::dismissSetAlertSheet,
                        )
                    }

                    if (state.showExitPlanSheet) {
                        SetExitPlanSheet(
                            state = state,
                            onConnectWallet = { viewModel.connectWallet(this@MainActivity) },
                            onBrowseMarkets = { viewModel.selectTab(VigilTab.PULSE) },
                            onSave = viewModel::saveExitPlan,
                            onInspectToken = viewModel::openTokenAudit,
                            onDeletePlan = viewModel::requestDeleteExitPlan,
                            onDismiss = viewModel::dismissExitPlanSheet,
                        )
                    }

                    if (state.showAddWatchWalletSheet) {
                        AddWatchedWalletSheet(
                            state = state,
                            onClearError = viewModel::clearWatchWalletInputError,
                            onSave = viewModel::saveWatchedWallet,
                            onRequestDelete = viewModel::requestDeleteWatchedWallet,
                            onDismiss = viewModel::dismissAddWatchedWalletSheet,
                        )
                    }

                    AnimatedVisibility(
                        visible = state.showWalletCleanupSheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 5 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                    ) {
                        val liveSolPrice = livePrices[VigilViewModel.SOL_MINT]?.priceUsd
                            ?.takeIf { it > 0.0 }
                            ?: state.market.solPriceUsd
                        WalletCleanupSheet(
                            state = state,
                            solPriceUsd = liveSolPrice,
                            onSelectSection = viewModel::selectCleanupSection,
                            onRescan = { viewModel.scanOwnWalletCleanup() },
                            onToggleEmptyAccount = viewModel::toggleEmptyAccountSelection,
                            onToggleBatchSelection = viewModel::toggleSelectBatchEmptyAccounts,
                            onRequestReclaimSelected = viewModel::requestReclaimSelectedRent,
                            onRequestRevokeSingle = viewModel::requestRevokeSingleApproval,
                            onRequestRevokeAll = viewModel::requestRevokeAllApprovals,
                            onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                            onDismiss = viewModel::dismissWalletCleanupSheet,
                        )
                    }

                    // Confirmation Dialogs (Bank-Login Safety Discipline)
                    state.confirmDeleteAlert?.let { alert ->
                        VigilConfirmDialog(
                            title = "Delete ${alert.symbol} alert?",
                            body = "You will stop getting notifications for this ${alert.condition.shortLabel.lowercase()} alert.",
                            confirmLabel = "Delete",
                            destructive = true,
                            onConfirm = viewModel::confirmDeleteGuardAlertNow,
                            onDismiss = viewModel::dismissDeleteAlertDialog,
                        )
                    }

                    state.confirmDeleteExitPlan?.let { plan ->
                        VigilConfirmDialog(
                            title = "Remove ${plan.symbol} exit plan?",
                            body = "VIGIL will stop monitoring Take-Profit, Stop-Loss, and Rug Guard for ${plan.symbol}.",
                            confirmLabel = "Remove",
                            destructive = true,
                            onConfirm = viewModel::confirmDeleteExitPlanNow,
                            onDismiss = viewModel::dismissDeleteExitPlanDialog,
                        )
                    }

                    state.confirmDeleteWatchedWallet?.let { watched ->
                        VigilConfirmDialog(
                            title = "Stop watching ${watched.label}?",
                            body = "VIGIL will stop monitoring swaps and wallet transfers for ${watched.label}.",
                            confirmLabel = "Remove",
                            destructive = true,
                            onConfirm = viewModel::confirmDeleteWatchedWalletNow,
                            onDismiss = viewModel::dismissDeleteWatchedWalletDialog,
                        )
                    }

                    if (state.confirmDisconnectWallet) {
                        VigilConfirmDialog(
                            title = "Disconnect wallet?",
                            body = "This clears your local wallet session. Your keys always stay inside your wallet app.",
                            confirmLabel = "Disconnect",
                            destructive = true,
                            onConfirm = viewModel::confirmDisconnectWalletNow,
                            onDismiss = viewModel::dismissDisconnectWalletDialog,
                        )
                    }

                    if (state.confirmHoneypotSwap) {
                        val sym = state.tokenAudit?.symbol ?: "this token"
                        VigilConfirmDialog(
                            title = "High exit loss detected",
                            body = "Live Jupiter exit simulation shows selling $sym may fail or lose at least 25% right away. Cancel to stay protected.",
                            confirmLabel = "Swap anyway",
                            cancelLabel = "Block & cancel",
                            invertedDangerGuard = true,
                            onConfirm = { viewModel.confirmHoneypotSwapOverride(this@MainActivity) },
                            onDismiss = viewModel::dismissHoneypotSwapDialog,
                        )
                    }

                    if (state.confirmReclaimRent) {
                        val report = state.walletCleanupReport
                        val selectedBatch = report?.emptyAccounts
                            .orEmpty()
                            .filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
                            .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
                        val count = selectedBatch.size
                        val reclaimSol = selectedBatch.sumOf { it.lamports }.toDouble() / 1_000_000_000.0
                        val solFormatted = String.format(Locale.US, "%.4f", reclaimSol)
                        val liveSolPrice = livePrices[VigilViewModel.SOL_MINT]?.priceUsd
                            ?.takeIf { it > 0.0 }
                            ?: state.market.solPriceUsd
                        val usdVal = reclaimSol * liveSolPrice
                        val usdSuffix = if (usdVal >= 0.01) " (${PriceFormatter.formatUsdPrice(usdVal)})" else ""
                        VigilConfirmDialog(
                            title = "Claim +$solFormatted SOL rent?",
                            body = "This closes $count zero-balance token ${if (count == 1) "account" else "accounts"} and returns +$solFormatted SOL$usdSuffix directly to your wallet. Network fee is ~0.000005 SOL.",
                            confirmLabel = "Sign & claim",
                            onConfirm = { viewModel.executeReclaimSolRent(this@MainActivity) },
                            onDismiss = viewModel::dismissReclaimRentDialog,
                        )
                    }

                    state.confirmRevokeApproval?.let { target ->
                        VigilConfirmDialog(
                            title = "Revoke ${target.symbol} approval?",
                            body = "Removes delegate ${PriceFormatter.shortAddress(target.delegateAddress, 6, 4)} permission on your ${target.symbol} account. Your tokens stay in your wallet.",
                            confirmLabel = "Sign & revoke",
                            destructive = true,
                            onConfirm = { viewModel.executeRevokeApprovals(this@MainActivity, target) },
                            onDismiss = viewModel::dismissRevokeApprovalDialog,
                        )
                    }

                    if (state.confirmRevokeAllApprovals) {
                        val batchCount = minOf(
                            SolanaRpcClient.MAX_CLEANUP_BATCH,
                            state.walletCleanupReport?.revocableApprovals?.size ?: 0,
                        )
                        VigilConfirmDialog(
                            title = "Revoke $batchCount token approvals?",
                            body = "Removes third-party delegate transfer permission across $batchCount token accounts in one transaction. Your tokens stay in your wallet.",
                            confirmLabel = "Sign & revoke",
                            destructive = true,
                            onConfirm = { viewModel.executeRevokeApprovals(this@MainActivity, null) },
                            onDismiss = viewModel::dismissRevokeAllApprovalsDialog,
                        )
                    }

                    // HIGHEST Z-INDEX: Top-Layer Actionable Snackbar (ALWAYS visible above ALL sheets & modals!)
                    AnimatedVisibility(
                        visible = state.snackbar != null,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(190)) { it / 2 },
                        exit = fadeOut(tween(130)) + slideOutVertically(tween(150)) { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = if (!showDossier && !state.showBuySheet && !state.showWalletInspectorSheet && !state.showWalletCleanupSheet) 88.dp else 72.dp),
                    ) {
                        state.snackbar?.let { msg ->
                            VigilActionSnackbar(
                                message = msg,
                                onAction = viewModel::invokeSnackbarAction,
                                onDismiss = viewModel::dismissSnackbar,
                            )
                        }
                    }

                    // Animated optical-aperture launch splash
                    if (showSplash) {
                        VigilSplashOverlay(onFinished = { showSplash = false })
                    }
                }

                SeekerConnectDialogs(viewModel.dialogs, darkTheme = true)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForegroundStart()
    }

    override fun onStop() {
        viewModel.onAppForegroundStop()
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val openTab = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        val openMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_MINT)
        val openSwapMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT)
        val openSellMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_SELL_MINT)
        val sellPercent = intent.getIntExtra(NotificationHelper.EXTRA_SELL_PERCENT, 100)
        val openWallet = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_WALLET)
        if (openTab != null || openMint != null || openSwapMint != null || openSellMint != null || openWallet != null) {
            viewModel.handleDeepLink(openTab, openMint, openSwapMint, openWallet, openSellMint, sellPercent)
            return
        }

        val dataUri = intent.dataString
        if (!dataUri.isNullOrBlank() && dataUri.lowercase().startsWith("solana:")) {
            viewModel.handleScannedInput(dataUri)
            return
        }
        if (intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED) {
            @Suppress("DEPRECATION")
            val rawMsgs = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
            val firstMsg = rawMsgs?.firstOrNull() as? NdefMessage
            val firstRecord = firstMsg?.records?.firstOrNull()
            val payload = firstRecord?.toUri()?.toString()
            if (!payload.isNullOrBlank()) {
                viewModel.handleScannedInput(payload)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            val clip = runCatching {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
            }.getOrNull()
            viewModel.checkClipboardText(clip)
        }
    }
}
