package com.vigilseeker.app

import android.Manifest
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.nfc.Tag
import android.nfc.tech.IsoDep
import android.nfc.tech.Ndef
import android.os.SystemClock
import com.vigilseeker.app.nfc.SolanaPayNfcService
import com.vigilseeker.app.nfc.Type4TagApduEngine
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.BackEventCompat
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs
import com.vigilseeker.app.assist.VigilVoiceWakeService
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.PinSetupMode
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.VigilSubScreen
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.components.AddWatchedWalletSheet
import com.vigilseeker.app.ui.components.BuyTokenSheet
import com.vigilseeker.app.ui.components.SetAlertSheet
import com.vigilseeker.app.ui.components.SetExitPlanSheet
import com.vigilseeker.app.ui.components.TokenDossierSheet
import com.vigilseeker.app.ui.components.VigilActionSnackbar
import com.vigilseeker.app.ui.components.VigilBottomDock
import com.vigilseeker.app.ui.components.VigilCanvasBackdrop
import com.vigilseeker.app.ui.components.VigilConfirmDialog
import com.vigilseeker.app.ui.components.VigilFullScreenGraphStudio
import com.vigilseeker.app.ui.components.VigilMotion
import com.vigilseeker.app.ui.components.VigilReceiveSheet
import com.vigilseeker.app.ui.components.VigilSplashOverlay
import com.vigilseeker.app.ui.components.WalletCleanupSheet
import com.vigilseeker.app.ui.components.WalletInspectorSheet
import com.vigilseeker.app.ui.components.WidgetPreviewSheet
import com.vigilseeker.app.ui.components.rememberReducedMotion
import com.vigilseeker.app.ui.screens.AboutVigilScreen
import com.vigilseeker.app.ui.screens.AddressBookScreen
import com.vigilseeker.app.ui.screens.AlertsScreen
import com.vigilseeker.app.ui.screens.AppLockScreen
import com.vigilseeker.app.ui.screens.DisplayTradingScreen
import com.vigilseeker.app.ui.screens.LinkInspectionScreen
import com.vigilseeker.app.ui.screens.NetworkDiagnosticsScreen
import com.vigilseeker.app.ui.screens.NewsScreen
import com.vigilseeker.app.ui.screens.OnboardingScreen
import com.vigilseeker.app.ui.screens.PinSetupScreen
import com.vigilseeker.app.ui.screens.PulseScreen
import com.vigilseeker.app.ui.screens.SafeHavenSweepScreen
import com.vigilseeker.app.ui.screens.ScanPayScreen
import com.vigilseeker.app.ui.screens.SecurityPrivacyScreen
import com.vigilseeker.app.ui.screens.SendFlowScreen
import com.vigilseeker.app.ui.screens.SettingsHubScreen
import com.vigilseeker.app.ui.screens.SolEarnScreen
import com.vigilseeker.app.ui.screens.TransactionAuthOverlay
import com.vigilseeker.app.ui.screens.VaultScreen
import com.vigilseeker.app.ui.screens.WatchedWalletDetailScreen
import com.vigilseeker.app.ui.screens.WatchedWalletsScreen
import com.vigilseeker.app.ui.screens.WidgetAlertsSettingsScreen
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilTheme
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.CancellationException
import java.util.Locale

class MainActivity : FragmentActivity() {

    private val viewModel: VigilViewModel by viewModels()
    private var pendingUnlockedIntent: Intent? = null
    private var lastNfcReadAtMs: Long = 0L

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
        VigilVoiceWakeService.syncWithPreference(this)

        setContent {
            VigilTheme {
                val state by viewModel.uiState.collectAsStateWithLifecycle()
                val reducedMotion = rememberReducedMotion()
                var showSplash by rememberSaveable { mutableStateOf(true) }

                // Replay any deep-link / Solana Pay / NFC intent received while App Lock was active,
                // and keep NFC foreground reader dispatch strictly off while locked.
                LaunchedEffect(state.isAppLocked) {
                    if (state.isAppLocked) {
                        disableNfcForegroundDispatch()
                    } else {
                        enableNfcForegroundDispatch()
                        val queued = pendingUnlockedIntent
                        if (queued != null) {
                            pendingUnlockedIntent = null
                            handleIncomingIntent(queued)
                        }
                    }
                }

                // Dynamic FLAG_SECURE privacy curtain: always enforced on PIN entry/lock/tx-auth
                // screens even when "Hide screen in recent apps" is off.
                val requireSecureWindow = state.hideScreenInRecents ||
                    state.isAppLocked ||
                    state.pendingTxAuthSummary != null ||
                    state.currentSubScreen == VigilSubScreen.PIN_SETUP
                LaunchedEffect(requireSecureWindow) {
                    if (requireSecureWindow) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                }

                val currentSubScreen = state.currentSubScreen
                val hasSubScreen = currentSubScreen != null

                val showDossier = state.selectedPool != null ||
                    state.tokenAudit != null ||
                    state.isAuditingToken ||
                    state.auditError != null ||
                    state.auditDetectedWallet

                val anyDialogOpen = state.confirmDeleteAlert != null ||
                    state.confirmDeleteExitPlan != null ||
                    state.confirmCancelLimitOrder != null ||
                    state.confirmDeleteWatchedWallet != null ||
                    state.confirmDisconnectWallet ||
                    state.confirmSwitchCluster != null ||
                    state.confirmHoneypotSwap ||
                    state.confirmReclaimRent ||
                    state.confirmRevokeApproval != null ||
                    state.confirmRevokeAllApprovals

                val anyFullOverlayOpen = hasSubScreen ||
                    state.activeFullScreenGraph != null ||
                    showDossier ||
                    state.showBuySheet ||
                    state.showWalletInspectorSheet ||
                    state.showWalletCleanupSheet ||
                    state.showOnboarding ||
                    state.isAppLocked ||
                    state.pendingTxAuthSummary != null

                // Native Android 14-16 predictive swipe-back tracking for pushed full-screen sub-pages
                var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
                var predictiveBackEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

                PredictiveBackHandler(
                    enabled = hasSubScreen &&
                        (state.activeFullScreenGraph == null || currentSubScreen == VigilSubScreen.ADD_WATCHED_WALLET) &&
                        !anyDialogOpen &&
                        !state.showWalletCleanupSheet &&
                        !state.isAppLocked &&
                        state.pendingTxAuthSummary == null &&
                        !state.showOnboarding &&
                        currentSubScreen != VigilSubScreen.SEND_FLOW,
                ) { progressFlow ->
                    try {
                        progressFlow.collect { backEvent ->
                            predictiveBackProgress = backEvent.progress
                            predictiveBackEdge = backEvent.swipeEdge
                        }
                        predictiveBackProgress = 0f
                        viewModel.popSubScreen()
                    } catch (_: CancellationException) {
                        predictiveBackProgress = 0f
                    }
                }

                // Cascading Android BackHandler for dialogs, non-stack sheets, and root tab navigation
                BackHandler(
                    enabled = !state.isAppLocked &&
                        state.pendingTxAuthSummary == null &&
                        !state.showOnboarding &&
                        (
                            anyDialogOpen ||
                                state.activeFullScreenGraph != null ||
                                (hasSubScreen && currentSubScreen != VigilSubScreen.SEND_FLOW) ||
                                state.showWalletCleanupSheet ||
                                state.showBuySheet ||
                                showDossier ||
                                state.showWalletInspectorSheet ||
                                state.activeTab != VigilTab.PULSE
                            ),
                ) {
                    when {
                        state.confirmHoneypotSwap -> viewModel.dismissHoneypotSwapDialog()
                        state.confirmReclaimRent -> viewModel.dismissReclaimRentDialog()
                        state.confirmRevokeApproval != null -> viewModel.dismissRevokeApprovalDialog()
                        state.confirmRevokeAllApprovals -> viewModel.dismissRevokeAllApprovalsDialog()
                        state.confirmDeleteAlert != null -> viewModel.dismissDeleteAlertDialog()
                        state.confirmDeleteExitPlan != null -> viewModel.dismissDeleteExitPlanDialog()
                        state.confirmCancelLimitOrder != null -> viewModel.dismissCancelLimitOrder()
                        state.confirmDeleteWatchedWallet != null -> viewModel.dismissDeleteWatchedWalletDialog()
                        state.confirmDisconnectWallet -> viewModel.dismissDisconnectWalletDialog()
                        state.confirmSwitchCluster != null -> viewModel.dismissClusterSwitchDialog()
                        state.showWalletCleanupSheet -> viewModel.dismissWalletCleanupSheet()
                        currentSubScreen == VigilSubScreen.ADD_WATCHED_WALLET -> viewModel.popSubScreen()
                        state.activeFullScreenGraph != null -> viewModel.popFullScreenGraph()
                        hasSubScreen -> viewModel.popSubScreen()
                        state.showBuySheet && state.swapPickerSide != null -> viewModel.closeSwapTokenPicker()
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

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                        ) {
                            AnimatedContent(
                                targetState = state.activeTab,
                                transitionSpec = {
                                    VigilMotion.directionalTabTransition(
                                        forward = targetState.ordinal >= initialState.ordinal,
                                        reducedMotion = reducedMotion,
                                    )
                                },
                                label = "vigil_tab_transition",
                            ) { activeTab ->
                                when (activeTab) {
                                    VigilTab.NEWS -> NewsScreen(
                                        state = state,
                                        onOpenVaultTab = { viewModel.selectTab(VigilTab.VAULT) },
                                        onOpenSettings = viewModel::openSettingsSheet,
                                        onSelectNewsScope = viewModel::selectNewsScope,
                                        onRefreshNews = { viewModel.loadNewsFeed(loadMore = false) },
                                        onLoadMoreNews = { viewModel.loadNewsFeed(loadMore = true) },
                                        onInspectTokenMint = { mint -> viewModel.openTokenAudit(mint) },
                                    )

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
                                        onInspectStock = viewModel::inspectStock,
                                    )

                                    VigilTab.SCAN -> ScanPayScreen(
                                        isScannerActive = !anyFullOverlayOpen && !anyDialogOpen && !showSplash,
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
                                        onOpenWatchedWalletsDirectory = viewModel::openWatchedWalletsDirectory,
                                        onOpenWatchedWalletDetail = viewModel::openWatchedWalletDetail,
                                        onEnsureWatchedPortfolioLoaded = viewModel::refreshSingleWatchedPortfolio,
                                        onOpenAddWatchWallet = { viewModel.openAddWatchedWalletSheet() },
                                        onEditWatchedWallet = viewModel::openEditWatchedWalletSheet,
                                        onToggleWatchedWalletNotify = viewModel::toggleWatchedWalletNotify,
                                        onRefreshWatchFeed = {
                                            viewModel.refreshWalletWatchFeed(showSpinner = true, notifyNew = false)
                                        },
                                        onOpenNewExitPlan = viewModel::openNewExitPlanSheet,
                                        onEditExitPlan = viewModel::openEditExitPlanSheet,
                                        onToggleExitPlan = viewModel::toggleExitPlan,
                                        onRequestDeleteExitPlan = viewModel::requestDeleteExitPlan,
                                        onExecuteExitSell = { mint, pct, reason ->
                                            viewModel.openSellSheet(mint, pct, reason)
                                        },
                                        onOpenPlaceLimitOrder = {
                                            viewModel.openSwapHub()
                                            viewModel.setSwapOrderMode(com.vigilseeker.app.data.SwapOrderMode.LIMIT)
                                        },
                                        onRequestCancelLimitOrder = viewModel::requestCancelLimitOrder,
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
                                        onOpenSwap = viewModel::openSwapHub,
                                        onOpenSend = viewModel::openPaySheet,
                                        onOpenEarn = viewModel::openSolEarnScreen,
                                        onOpenSafeHavenSweep = { viewModel.openSafeHavenSweep() },
                                        onToggleHideBalances = viewModel::toggleHideBalances,
                                        onSaveCounterpartyContact = viewModel::saveCounterpartyAsContact,
                                        onRetryOwnScan = {
                                            viewModel.scanOwnWalletProtection()
                                            viewModel.scanOwnWalletCleanup()
                                        },
                                        onRefreshOwnHistory = { viewModel.loadOwnWalletHistory(loadMore = false) },
                                        onLoadMoreOwnHistory = { viewModel.loadOwnWalletHistory(loadMore = true) },
                                        onInspectHoldingMint = viewModel::openTokenAudit,
                                        onOpenWalletCleanup = { preferApprovals ->
                                            viewModel.openWalletCleanupSheet(preferApprovals)
                                        },
                                        onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                                    )
                                }
                            }
                        }
                    }

                    // Sculpted 5-Tab Warm Matte Carbon Navigation Dock
                    AnimatedVisibility(
                        visible = !anyFullOverlayOpen,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(120)),
                        modifier = Modifier.align(Alignment.BottomCenter),
                    ) {
                        val activeWallet = state.walletAddress
                        val heldMintsLower = remember(state.ownWalletXray) {
                            state.ownWalletXray?.holdings
                                ?.filter { it.balance > 0.0 }
                                ?.map { it.mint.lowercase() }
                                ?.toSet()
                        }
                        VigilBottomDock(
                            activeTab = state.activeTab,
                            onSelect = viewModel::selectTab,
                            activeAlertsCount = state.alerts.count { it.active } +
                                state.exitPlans.count { plan ->
                                    (plan.active || plan.isTriggered) &&
                                        plan.cluster.equals(state.solanaCluster, ignoreCase = true) &&
                                        (plan.walletAddress.isBlank() || (activeWallet != null && plan.walletAddress.equals(activeWallet, ignoreCase = true))) &&
                                        (heldMintsLower == null || plan.tokenAddress.lowercase() in heldMintsLower)
                                } +
                                state.watchedWallets.count { it.active && it.notifyEnabled },
                        )
                    }

                    // Full-Screen External Wallet Inspector (launched from Scan -> Check wallet or Address Book)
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
                            onLoadFlowMap = viewModel::loadWalletFlowMap,
                            onExpandFlowNode = viewModel::expandWalletFlowNode,
                            onOpenFullScreenFlow = viewModel::openFullScreenWalletFlow,
                            onConsumeInitialTab = viewModel::consumeInspectorInitialTab,
                            isAddressWatched = viewModel::isAddressWatched,
                            onWatchWalletWithLabel = { addr, suggestedLabel ->
                                val existing = state.watchedWallets.firstOrNull {
                                    it.address.equals(addr, ignoreCase = true)
                                }
                                if (existing != null) viewModel.openEditWatchedWalletSheet(existing)
                                else viewModel.openAddWatchedWalletSheet(prefillAddress = addr, prefillLabel = suggestedLabel)
                            },
                        )
                    }

                    // Full-Bleed Deep Token Dossier
                    AnimatedVisibility(
                        visible = showDossier,
                        enter = fadeIn(tween(180)) + slideInVertically(spring(0.88f, 440f)) { it / 7 },
                        exit = fadeOut(tween(150)) + slideOutVertically(tween(170)) { it / 8 },
                    ) {
                        val activeMint = state.activeAuditMint ?: state.selectedPool?.tokenAddress.orEmpty()
                        val dossierLivePrices by viewModel.livePrices.collectAsStateWithLifecycle()
                        val activeWallet = state.walletAddress
                        val matchingExitPlan = state.exitPlans.firstOrNull { plan ->
                            plan.tokenAddress.equals(activeMint, ignoreCase = true) &&
                                plan.cluster.equals(state.solanaCluster, ignoreCase = true) &&
                                (plan.walletAddress.isBlank() || (activeWallet != null && plan.walletAddress.equals(activeWallet, ignoreCase = true)))
                        }
                        val watchedLower = state.watchedWallets.map { it.address.lowercase() }.toSet()
                        TokenDossierSheet(
                            pool = state.selectedPool,
                            audit = state.tokenAudit,
                            tokenNews = state.tokenNews,
                            isLoadingTokenNews = state.isLoadingTokenNews,
                            liveTick = dossierLivePrices[activeMint],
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
                            displayCurrency = state.displayCurrency,
                            usdToFiatRate = state.usdToDisplayRate,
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
                            onOpenOfficialMint = viewModel::openTokenAudit,
                            clusterMap = state.tokenClusterMaps[activeMint],
                            isLoadingClusterMap = activeMint in state.loadingTokenClusterMints,
                            clusterMapError = state.tokenClusterErrors[activeMint],
                            onLoadClusterMap = { force -> viewModel.loadTokenClusterMap(activeMint, force) },
                            onTraceHolderFlow = viewModel::openWalletFlowInspector,
                            onOpenFullScreenClusterMap = viewModel::openFullScreenTokenClusters,
                        )
                    }

                    // Full-Screen Any-to-Any Swap Sheet + Token Picker + Post-Swap Receipt
                    AnimatedVisibility(
                        visible = state.showBuySheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 5 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                    ) {
                        BuyTokenSheet(
                            state = state,
                            payBalance = viewModel.swapAssetBalance(state.swapPayAsset.mint),
                            receiveBalance = viewModel.swapAssetBalance(state.swapReceiveAsset.mint),
                            isHighExitDanger = viewModel.isCurrentTokenHighExitDanger(),
                            livePricesFlow = viewModel.livePrices,
                            quoteSecondsLeftFlow = viewModel.quoteSecondsLeft,
                            onDismiss = viewModel::dismissBuySheet,
                            onOpenTokenPicker = viewModel::openSwapTokenPicker,
                            onCloseTokenPicker = viewModel::closeSwapTokenPicker,
                            onPickerQueryChange = viewModel::updateSwapPickerQuery,
                            onSelectSwapToken = viewModel::selectSwapToken,
                            onFlipDirection = viewModel::flipSwapDirection,
                            onAmountChange = viewModel::updateBuySolAmount,
                            onApplyPreset = viewModel::applySwapPercentagePreset,
                            onSelectSlippageBps = viewModel::setSwapSlippageBps,
                            onSelectOrderMode = viewModel::setSwapOrderMode,
                            onLimitTargetPriceChange = viewModel::onLimitTargetPriceChange,
                            onApplyLimitPresetPct = viewModel::applyLimitPresetPct,
                            onSelectLimitExpiry = viewModel::selectLimitExpiry,
                            onConfirmBuy = { viewModel.requestExecuteSwap(this@MainActivity) },
                            onConfirmCreateLimitOrder = { viewModel.executeCreateLimitOrder(this@MainActivity) },
                            onSwitchToMainnet = {
                                viewModel.requestClusterSwitch("mainnet")
                            },
                            onOpenActiveLimitOrders = {
                                viewModel.dismissBuySheet()
                                viewModel.selectTab(VigilTab.ALERTS)
                                viewModel.selectAlertsSection(1)
                            },
                            onSetExitPlan = { preset -> viewModel.openNewExitPlanSheet(preset) },
                            onCopyTx = { viewModel.showSnackbar("Transaction signature copied") },
                        )
                    }

                    // Unified Full-Screen Pushed Navigation Stack (Zero Scrollable ModalBottomSheets!)
                    AnimatedVisibility(
                        visible = hasSubScreen,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(130)),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val backShiftSign = if (predictiveBackEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
                        val scaleFactor = (1f - (predictiveBackProgress * 0.04f)).coerceIn(0.94f, 1f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = backShiftSign * predictiveBackProgress * size.width * 0.14f
                                    scaleX = scaleFactor
                                    scaleY = scaleFactor
                                },
                        ) {
                            AnimatedContent(
                                targetState = currentSubScreen,
                                transitionSpec = {
                                    VigilMotion.pushPopScreenTransition(
                                        isPush = state.subScreenIsPush,
                                        reducedMotion = reducedMotion,
                                    )
                                },
                                label = "vigil_subscreen_stack",
                            ) { route ->
                                when (route) {
                                    VigilSubScreen.SETTINGS_HUB -> SettingsHubScreen(
                                        state = state,
                                        onNavigateSubScreen = viewModel::pushSubScreen,
                                        onOpenWalletCleanup = viewModel::openWalletCleanupSheet,
                                        onConnectWallet = { viewModel.connectWallet(this@MainActivity) },
                                        onCopyAddress = { addr ->
                                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Solana address", addr))
                                            HapticEngine.pulseConfirm(this@MainActivity)
                                            viewModel.showSnackbar("Wallet address copied")
                                        },
                                        onLockAppNow = viewModel::lockAppNow,
                                        onRequestDisconnectWallet = viewModel::requestDisconnectWallet,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.SETTINGS_SECURITY -> SecurityPrivacyScreen(
                                        activity = this@MainActivity,
                                        state = state,
                                        onStartPinFlow = viewModel::startPinFlow,
                                        onToggleBiometric = viewModel::setBiometricEnabled,
                                        onSelectAutoLockTimeout = viewModel::setAutoLockTimeout,
                                        onToggleRequireTxAuth = viewModel::setRequireAuthForTransactions,
                                        onToggleHideInRecents = viewModel::setHideScreenInRecents,
                                        onShowMessage = { msg, isErr -> viewModel.showSnackbar(msg, isError = isErr) },
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.SETTINGS_DISPLAY -> DisplayTradingScreen(
                                        state = state,
                                        onSelectDisplayCurrency = viewModel::setDisplayCurrency,
                                        onSelectDefaultSlippageBps = viewModel::setDefaultSlippageBps,
                                        onToggleHaptics = viewModel::setHapticsEnabled,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.SETTINGS_ADDRESS_BOOK -> AddressBookScreen(
                                        state = state,
                                        onSaveContact = viewModel::saveAddressBookContact,
                                        onDeleteContact = viewModel::deleteAddressBookContact,
                                        onSendToContact = viewModel::sendToContact,
                                        onInspectContactWallet = viewModel::inspectContactWallet,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.SETTINGS_WIDGET_ALERTS -> WidgetAlertsSettingsScreen(
                                        onOpenWidgetConfig = viewModel::openWidgetPreviewSheet,
                                        onPreviewNotification = viewModel::testGuardNotification,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.SETTINGS_NETWORK -> NetworkDiagnosticsScreen(
                                        state = state,
                                        onSelectCluster = viewModel::requestClusterSwitch,
                                        onRequestDevnetAirdrop = viewModel::requestDevnetAirdrop,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.SETTINGS_ABOUT -> AboutVigilScreen(
                                        onReplayWelcomeTour = viewModel::replayOnboarding,
                                        onClearMarketCache = viewModel::clearMarketCache,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.PIN_SETUP -> PinSetupScreen(
                                        activity = this@MainActivity,
                                        mode = state.pinSetupMode,
                                        canUseBiometricUnlockForDisable = state.isBiometricEnabled,
                                        initialLockoutRemainingMs = viewModel.currentLockoutRemainingMs(),
                                        getLockoutRemainingMs = viewModel::currentLockoutRemainingMs,
                                        onVerifyCurrentPin = viewModel::verifyPin,
                                        onCommitNewPin = viewModel::commitNewPin,
                                        onConfirmDisablePin = viewModel::confirmDisablePin,
                                        onBack = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.WIDGET_CONFIG -> WidgetPreviewSheet(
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

                                    VigilSubScreen.WATCHED_WALLETS -> WatchedWalletsScreen(
                                        wallets = state.watchedWallets,
                                        selectedAddress = state.selectedWatchFilterAddress,
                                        onSelectFilterAddress = { addr ->
                                            val matched = addr?.let { a ->
                                                state.watchedWallets.firstOrNull { it.address.equals(a, ignoreCase = true) }
                                            }
                                            viewModel.popSubScreen()
                                            if (matched != null) {
                                                viewModel.openWatchedWalletDetail(matched)
                                            }
                                        },
                                        onOpenAddWallet = { viewModel.openAddWatchedWalletSheet() },
                                        onEditWallet = viewModel::openEditWatchedWalletSheet,
                                        onToggleNotify = viewModel::toggleWatchedWalletNotify,
                                        onDismiss = viewModel::popSubScreen,
                                    )

                                    VigilSubScreen.WATCHED_WALLET_DETAIL -> WatchedWalletDetailScreen(
                                        state = state,
                                        onBack = viewModel::popSubScreen,
                                        onEditWallet = viewModel::openEditWatchedWalletSheet,
                                        onToggleNotify = viewModel::toggleWatchedWalletNotify,
                                        onRefreshPortfolio = viewModel::refreshSingleWatchedPortfolio,
                                        onRefreshHistory = { addr -> viewModel.loadWatchedDetailHistory(addr, loadMore = false) },
                                        onLoadMoreHistory = { addr -> viewModel.loadWatchedDetailHistory(addr, loadMore = true) },
                                        onInspectMint = viewModel::openTokenAudit,
                                        onCopyBuyMint = { mint -> viewModel.openBuySheet(mint) },
                                        onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                                        onLoadFlowMap = viewModel::loadWalletFlowMap,
                                        onExpandFlowNode = viewModel::expandWalletFlowNode,
                                        onOpenFullScreenFlow = viewModel::openFullScreenWalletFlow,
                                        onWatchAddress = { addr, suggestedLabel ->
                                            val existing = state.watchedWallets.firstOrNull {
                                                it.address.equals(addr, ignoreCase = true)
                                            }
                                            if (existing != null) viewModel.openEditWatchedWalletSheet(existing)
                                            else viewModel.openAddWatchedWalletSheet(prefillAddress = addr, prefillLabel = suggestedLabel)
                                        },
                                        isAddressWatched = viewModel::isAddressWatched,
                                    )

                                    VigilSubScreen.ADD_WATCHED_WALLET -> AddWatchedWalletSheet(
                                        state = state,
                                        onClearError = viewModel::clearWatchWalletInputError,
                                        onSave = viewModel::saveWatchedWallet,
                                        onRequestDelete = viewModel::requestDeleteWatchedWallet,
                                        onDismiss = viewModel::dismissAddWatchedWalletSheet,
                                    )

                                    VigilSubScreen.SET_ALERT -> SetAlertSheet(
                                        state = state,
                                        onSearchTokens = viewModel::searchTokensForAlert,
                                        onSave = viewModel::saveGuardAlert,
                                        onInspectToken = { mint ->
                                            viewModel.dismissSetAlertSheet()
                                            viewModel.openTokenAudit(mint)
                                        },
                                        onDeleteAlert = viewModel::requestDeleteGuardAlert,
                                        onDismiss = viewModel::dismissSetAlertSheet,
                                    )

                                    VigilSubScreen.SET_EXIT_PLAN -> SetExitPlanSheet(
                                        state = state,
                                        onConnectWallet = { viewModel.connectWallet(this@MainActivity) },
                                        onBrowseMarkets = {
                                            viewModel.dismissExitPlanSheet()
                                            viewModel.selectTab(VigilTab.PULSE)
                                        },
                                        onSave = viewModel::saveExitPlan,
                                        onInspectToken = { mint ->
                                            viewModel.dismissExitPlanSheet()
                                            viewModel.openTokenAudit(mint)
                                        },
                                        onDeletePlan = viewModel::requestDeleteExitPlan,
                                        onDismiss = viewModel::dismissExitPlanSheet,
                                    )

                                    VigilSubScreen.SEND_FLOW -> {
                                        val sendLivePrices by viewModel.livePrices.collectAsStateWithLifecycle()
                                        val sendAssets = remember(
                                            state.solBalanceCluster,
                                            state.ownWalletXray,
                                            state.market.solPriceUsd,
                                            state.sendPreselectedMint,
                                            sendLivePrices,
                                        ) {
                                            viewModel.availableSendAssets()
                                        }
                                        SendFlowScreen(
                                            state = state,
                                            availableAssets = sendAssets,
                                            onResolveSkr = viewModel::resolveRecipientSkrInSend,
                                            onInspectRecipient = viewModel::inspectSendRecipient,
                                            onAcknowledgeFirewall = viewModel::acknowledgeSendFirewallWarning,
                                            onCheckRecipientAta = viewModel::checkRecipientAtaStatus,
                                            onExecuteTransfer = { asset, recipient, amount, memo ->
                                                viewModel.executeAssetTransfer(
                                                    host = this@MainActivity,
                                                    asset = asset,
                                                    recipientInput = recipient,
                                                    tokenAmount = amount,
                                                    memoNote = memo,
                                                )
                                            },
                                            onSaveContact = { name, addr, note ->
                                                viewModel.saveAddressBookContact(null, name, addr, note)
                                            },
                                            onOpenScanner = {
                                                viewModel.dismissPaySheet()
                                                viewModel.selectTab(VigilTab.SCAN)
                                            },
                                            onOpenAddressBook = {
                                                viewModel.pushSubScreen(VigilSubScreen.SETTINGS_ADDRESS_BOOK)
                                            },
                                            onConnectWallet = { viewModel.connectWallet(this@MainActivity) },
                                            onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                                            onDismiss = viewModel::dismissPaySheet,
                                        )
                                    }

                                    VigilSubScreen.RECEIVE_FLOW -> VigilReceiveSheet(
                                        state = state,
                                        defaultCurrencyCode = state.displayCurrency.code,
                                        onDismiss = viewModel::dismissReceiveSheet,
                                        onOpenWallet = {
                                            viewModel.dismissReceiveSheet()
                                            viewModel.selectTab(VigilTab.VAULT)
                                        },
                                        onCreateSplitSession = viewModel::createSplitBillSession,
                                        onSelectSplitSession = viewModel::selectSplitBillSession,
                                        onCheckSplitPayments = viewModel::checkSplitBillPaymentsNow,
                                        onToggleSplitCashPaid = viewModel::toggleSplitParticipantCashPaid,
                                        onDeleteSplitSession = viewModel::deleteSplitBillSession,
                                        onPollStandardReceive = viewModel::pollStandardReceivePayment,
                                        onClearReceivedNotice = viewModel::clearReceivedPaymentNotice,
                                        onCopyFeedback = { msg -> viewModel.showSnackbar(msg) },
                                        onRestoreNfcReader = { enableNfcForegroundDispatch() },
                                    )

                                    VigilSubScreen.SAFE_HAVEN_SWEEP -> {
                                        val sweepCandidates = remember(
                                            state.ownWalletXray,
                                            state.safeHavenTarget,
                                        ) {
                                            viewModel.swappableSafeHavenHoldings(state.safeHavenTarget)
                                        }
                                        SafeHavenSweepScreen(
                                            state = state,
                                            candidates = sweepCandidates,
                                            onBack = viewModel::popSubScreen,
                                            onSelectTarget = viewModel::setSafeHavenTarget,
                                            onToggleMint = viewModel::toggleSafeHavenMint,
                                            onConfirmSweep = { viewModel.requestExecuteSafeHavenSweep(this@MainActivity) },
                                        )
                                    }

                                    VigilSubScreen.SOL_EARN -> SolEarnScreen(
                                        state = state,
                                        onBack = viewModel::popSubScreen,
                                        onRefresh = viewModel::loadLstEarnOptions,
                                        onStakeOption = viewModel::stakeSolIntoLst,
                                        onUnstakeOption = viewModel::unstakeLstToSol,
                                    )

                                    VigilSubScreen.LINK_INSPECTOR -> LinkInspectionScreen(
                                        state = state,
                                        onBack = viewModel::popSubScreen,
                                        onRetry = viewModel::retryLinkInspection,
                                    )

                                    null -> Unit
                                }
                            }
                        }
                    }

                    // Edge-to-Edge Responsive Full-Screen Bubble Forensics Studio (9:16, 1:1, 4:3, 16:9)
                    AnimatedVisibility(
                        visible = state.activeFullScreenGraph != null && currentSubScreen != VigilSubScreen.ADD_WATCHED_WALLET,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(140)),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        state.activeFullScreenGraph?.let { graphTarget ->
                            VigilFullScreenGraphStudio(
                                target = graphTarget,
                                state = state,
                                isAddressWatched = viewModel::isAddressWatched,
                                onDismiss = viewModel::popFullScreenGraph,
                                onLoadWalletFlow = viewModel::loadWalletFlowMap,
                                onExpandWalletNode = viewModel::expandWalletFlowNode,
                                onSwitchToWalletFlow = viewModel::openFullScreenWalletFlow,
                                onLoadTokenCluster = viewModel::loadTokenClusterMap,
                                onWatchWallet = { addr, suggestedLabel ->
                                    val existing = state.watchedWallets.firstOrNull {
                                        it.address.equals(addr, ignoreCase = true)
                                    }
                                    if (existing != null) viewModel.openEditWatchedWalletSheet(existing)
                                    else viewModel.openAddWatchedWalletSheet(prefillAddress = addr, prefillLabel = suggestedLabel)
                                },
                            )
                        }
                    }

                    // Full-Screen Token Accounts & Approvals Overlay (renders cleanly above both Vault and Settings)
                    AnimatedVisibility(
                        visible = state.showWalletCleanupSheet,
                        enter = fadeIn(tween(160)) + slideInVertically(spring(0.88f, 440f)) { it / 5 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { it / 5 },
                    ) {
                        val cleanupLivePrices by viewModel.livePrices.collectAsStateWithLifecycle()
                        val liveSolPrice = cleanupLivePrices[VigilViewModel.SOL_MINT]?.priceUsd
                            ?.takeIf { it > 0.0 }
                            ?: state.market.solPriceUsd
                        WalletCleanupSheet(
                            state = state,
                            solPriceUsd = liveSolPrice,
                            onSelectSection = viewModel::selectCleanupSection,
                            onRescan = { viewModel.scanOwnWalletCleanup() },
                            onToggleEmptyAccount = viewModel::toggleEmptyAccountSelection,
                            onToggleDustAccount = viewModel::toggleDustAccountSelection,
                            onToggleBatchSelection = viewModel::toggleSelectBatchEmptyAccounts,
                            onToggleDustBatchSelection = viewModel::toggleSelectBatchDustAccounts,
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

                    state.confirmCancelLimitOrder?.let { order ->
                        VigilConfirmDialog(
                            title = "Cancel ${order.inputSymbol} to ${order.outputSymbol} limit order?",
                            body = "Cancelling returns your remaining ${PriceFormatter.formatTokenQty(order.remainingMakingAmountUi)} ${order.inputSymbol} from Jupiter Trigger escrow directly to your wallet.",
                            confirmLabel = "Cancel order",
                            destructive = true,
                            onConfirm = { viewModel.confirmCancelLimitOrder(this@MainActivity) },
                            onDismiss = viewModel::dismissCancelLimitOrder,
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
                        val sym = state.swapReceiveAsset.symbol.ifBlank { "this token" }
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
                        val isBurnTab = state.cleanupActiveSection == 1
                        val dustBatch = if (isBurnTab) {
                            report?.dustAccounts
                                .orEmpty()
                                .filter { it.tokenAccountAddress in state.selectedDustAccountAddresses }
                                .take(SolanaRpcClient.MAX_DUST_BURN_BATCH)
                        } else {
                            emptyList()
                        }
                        val emptyBatch = if (!isBurnTab) {
                            report?.emptyAccounts
                                .orEmpty()
                                .filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
                                .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
                        } else {
                            emptyList()
                        }
                        val count = if (isBurnTab) dustBatch.size else emptyBatch.size
                        val totalLamports = if (isBurnTab) {
                            dustBatch.sumOf { it.lamports }
                        } else {
                            emptyBatch.sumOf { it.lamports }
                        }
                        val grossSol = totalLamports.toDouble() / 1_000_000_000.0
                        val netSol = (grossSol - 0.000005).coerceAtLeast(0.0)
                        val netFormatted = String.format(Locale.US, "%.4f", netSol)
                        val cleanupLivePrices by viewModel.livePrices.collectAsStateWithLifecycle()
                        val liveSolPrice = cleanupLivePrices[VigilViewModel.SOL_MINT]?.priceUsd
                            ?.takeIf { it > 0.0 }
                            ?: state.market.solPriceUsd
                        val usdVal = netSol * liveSolPrice
                        val fiatSuffix = if (usdVal >= 0.01) {
                            " (${PriceFormatter.formatDisplayPrice(usdVal, state.displayCurrency, state.usdToDisplayRate)})"
                        } else {
                            ""
                        }
                        val dialogTitle = if (isBurnTab) {
                            "Burn & close $count dust ${if (count == 1) "token" else "tokens"}?"
                        } else {
                            "Close $count empty ${if (count == 1) "account" else "accounts"}?"
                        }
                        val dialogBody = if (isBurnTab) {
                            val dustNames = dustBatch.joinToString(", ") { it.symbol }
                            "Permanently burns $count selected dust ${if (count == 1) "token" else "tokens"} ($dustNames), closes ${if (count == 1) "the account" else "all $count accounts"}, and returns +$netFormatted SOL$fiatSuffix net (after ~0.000005 SOL network fee, 0% VIGIL fee)."
                        } else {
                            "Closes $count zero-balance token ${if (count == 1) "account" else "accounts"} with zero loss of holdings and returns +$netFormatted SOL$fiatSuffix net to your wallet (after ~0.000005 SOL network fee, 0% VIGIL fee)."
                        }
                        VigilConfirmDialog(
                            title = dialogTitle,
                            body = dialogBody,
                            confirmLabel = if (isBurnTab) "Burn & close" else "Sign & close",
                            destructive = isBurnTab,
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

                    // Top-Layer Actionable Snackbar (visible above all sheets & dialogs)
                    AnimatedVisibility(
                        visible = state.snackbar != null && !state.isAppLocked,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(190)) { it / 2 },
                        exit = fadeOut(tween(130)) + slideOutVertically(tween(150)) { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = if (!anyFullOverlayOpen) 88.dp else 72.dp),
                    ) {
                        state.snackbar?.let { msg ->
                            VigilActionSnackbar(
                                message = msg,
                                onAction = viewModel::invokeSnackbarAction,
                                onDismiss = viewModel::dismissSnackbar,
                            )
                        }
                    }

                    // Skippable 3-Step First-Run Welcome Flow (or replayed from Settings -> About)
                    AnimatedVisibility(
                        visible = state.showOnboarding && !state.isAppLocked,
                        enter = fadeIn(tween(200)),
                        exit = fadeOut(tween(160)),
                    ) {
                        OnboardingScreen(
                            state = state,
                            onSelectCurrency = viewModel::setDisplayCurrency,
                            onSetupAppLock = {
                                viewModel.completeOnboarding()
                                viewModel.startPinFlow(PinSetupMode.CREATE)
                            },
                            onComplete = viewModel::completeOnboarding,
                        )
                    }

                    // Pre-Transaction PIN / Biometric Authorization Overlay
                    AnimatedVisibility(
                        visible = state.pendingTxAuthSummary != null && !state.isAppLocked,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(140)),
                    ) {
                        state.pendingTxAuthSummary?.let { summary ->
                            TransactionAuthOverlay(
                                activity = this@MainActivity,
                                actionSummary = summary,
                                biometricEnabled = state.isBiometricEnabled,
                                initialLockoutRemainingMs = viewModel.currentLockoutRemainingMs(),
                                onVerifyPin = viewModel::verifyPin,
                                onAuthenticated = { viewModel.onTransactionAuthenticated(this@MainActivity) },
                                onCancel = viewModel::cancelTransactionAuth,
                                getLockoutRemainingMs = viewModel::currentLockoutRemainingMs,
                            )
                        }
                    }

                    // Full-Screen App Lock Curtain (6-Digit PIN + Biometric)
                    if (state.isAppLocked) {
                        if (showSplash) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(VigilPalette.Canvas),
                            )
                        } else {
                            AppLockScreen(
                                activity = this@MainActivity,
                                biometricEnabled = state.isBiometricEnabled,
                                initialLockoutRemainingMs = viewModel.currentLockoutRemainingMs(),
                                getLockoutRemainingMs = viewModel::currentLockoutRemainingMs,
                                onVerifyPin = { pin ->
                                    val res = viewModel.verifyPin(pin)
                                    if (res is AppSecurityStore.PinVerifyResult.Success) {
                                        viewModel.onPinUnlockSucceeded()
                                    }
                                    res
                                },
                                onBiometricUnlocked = viewModel::onBiometricUnlocked,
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

    override fun onResume() {
        super.onResume()
        enableNfcForegroundDispatch()
    }

    override fun onPause() {
        disableNfcForegroundDispatch()
        super.onPause()
    }

    override fun onStop() {
        viewModel.onAppForegroundStop(isConfigChange = isChangingConfigurations)
        super.onStop()
    }

    private fun enableNfcForegroundDispatch() {
        runCatching {
            // Never intercept NFC tags while App Lock curtain is active
            if (viewModel.uiState.value.isAppLocked) return
            // Do not compete with our own HCE CardEmulation when user is actively presenting a Receive QR/NFC tag
            if (SolanaPayNfcService.getActiveSolanaPayUri() != null) return
            val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
            if (!adapter.isEnabled) return

            // Use Reader Mode in foreground so the payer phone acts purely as an NFC reader (no HCE RF contention
            // when tapping another Android phone running SolanaPayNfcService back-to-back), reading both standard
            // NDEF tags and raw IsoDep Type-4 Tag HCE peers.
            val readerFlags = NfcAdapter.FLAG_READER_NFC_A or
                NfcAdapter.FLAG_READER_NFC_B or
                NfcAdapter.FLAG_READER_NFC_F or
                NfcAdapter.FLAG_READER_NFC_V
            val readerExtras = Bundle().apply {
                putInt(NfcAdapter.EXTRA_READER_PRESENCE_CHECK_DELAY, 250)
            }
            adapter.enableReaderMode(
                this,
                { tag -> handleDiscoveredNfcTag(tag) },
                readerFlags,
                readerExtras,
            )
        }
    }

    private fun handleDiscoveredNfcTag(tag: Tag) {
        if (viewModel.uiState.value.isAppLocked) return
        if (SolanaPayNfcService.getActiveSolanaPayUri() != null) return
        val payload = readSolanaPayPayloadFromTag(tag) ?: return
        val now = SystemClock.elapsedRealtime()
        if (now - lastNfcReadAtMs < 2_500L) return
        lastNfcReadAtMs = now
        runOnUiThread {
            if (!isFinishing && !isDestroyed && !viewModel.uiState.value.isAppLocked) {
                viewModel.handleScannedInput(payload)
            }
        }
    }

    private fun readSolanaPayPayloadFromTag(tag: Tag): String? {
        // 1. Standard NDEF read (physical NTAG stickers, NFC cards, and OS-recognized NDEF peers)
        val fromNdef = runCatching {
            val ndef = Ndef.get(tag) ?: return@runCatching null
            val msg = ndef.cachedNdefMessage ?: run {
                ndef.connect()
                try {
                    ndef.ndefMessage
                } finally {
                    runCatching { ndef.close() }
                }
            }
            extractUriFromNdefMessage(msg)
        }.getOrNull()
        if (!fromNdef.isNullOrBlank()) return fromNdef

        // 2. Direct ISO-DEP Type-4 Tag APDU fallback (guarantees first-tap read across Samsung/Xiaomi/Pixel/Seeker
        // when another phone emulates SolanaPayNfcService HCE AID D2760000850101)
        return runCatching {
            val isoDep = IsoDep.get(tag) ?: return@runCatching null
            isoDep.timeout = 2_000
            isoDep.connect()
            try {
                Type4TagApduEngine.readNdefUriOverIsoDep { cmd -> isoDep.transceive(cmd) }
            } finally {
                runCatching { isoDep.close() }
            }
        }.getOrNull()
    }

    private fun extractUriFromNdefMessage(msg: NdefMessage?): String? {
        if (msg == null) return null
        val firstRecord = msg.records?.firstOrNull()
        return firstRecord?.toUri()?.toString()
            ?: Type4TagApduEngine.decodeNdefUriMessage(msg.toByteArray())
    }

    private fun disableNfcForegroundDispatch() {
        runCatching {
            val adapter = NfcAdapter.getDefaultAdapter(this) ?: return
            adapter.disableReaderMode(this)
            adapter.disableForegroundDispatch(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
        VigilVoiceWakeService.syncWithPreference(this)
    }

    private fun consumeHandledIntent(intent: Intent) {
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_TAB)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_MINT)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_SELL_MINT)
        intent.removeExtra(NotificationHelper.EXTRA_SELL_PERCENT)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_WALLET)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_LINK_URL)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_ALERT_MINT)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_ALERT_SYMBOL)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_ALERT_PRICE)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_ALERT_LIQUIDITY)
        intent.removeExtra(NotificationHelper.EXTRA_OPEN_ALERT_IMAGE)
        intent.removeExtra(NotificationHelper.EXTRA_WATCH_WALLET_ADDRESS)
        intent.removeExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
        intent.data = null
        if (intent.action != Intent.ACTION_MAIN) {
            intent.action = Intent.ACTION_MAIN
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        val openTab = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_TAB)
        val openMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_MINT)
        val openSwapMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT)
        val openSellMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_SELL_MINT)
        val sellPercent = intent.getIntExtra(NotificationHelper.EXTRA_SELL_PERCENT, 100)
        val openWallet = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_WALLET)
        val openLinkUrl = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_LINK_URL)
        val openAlertMint = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_ALERT_MINT)
        val openAlertSymbol = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_ALERT_SYMBOL)
        val openAlertPrice = intent.getDoubleExtra(NotificationHelper.EXTRA_OPEN_ALERT_PRICE, 0.0)
        val openAlertLiquidity = intent.getDoubleExtra(NotificationHelper.EXTRA_OPEN_ALERT_LIQUIDITY, 0.0)
        val openAlertImage = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_ALERT_IMAGE)
        val watchWalletAddress = intent.getStringExtra(NotificationHelper.EXTRA_WATCH_WALLET_ADDRESS)
        val hasDeepLinkExtras = openTab != null || openMint != null || openSwapMint != null ||
            openSellMint != null || openWallet != null || openLinkUrl != null ||
            openAlertMint != null || watchWalletAddress != null
        val dataUri = intent.dataString
        val payUri = dataUri?.takeIf { uri ->
            uri.isNotBlank() && run {
                val lower = uri.lowercase()
                lower.startsWith("solana:") ||
                    lower.startsWith("solana-action:") ||
                    (lower.startsWith("https://") && lower.contains("/pay?"))
            }
        }
        val isNfcNdef = intent.action == NfcAdapter.ACTION_NDEF_DISCOVERED
        if (!hasDeepLinkExtras && payUri == null && !isNfcNdef) return

        // Security: never mutate navigation / open Send or Swap behind the App Lock curtain
        if (viewModel.uiState.value.isAppLocked) {
            pendingUnlockedIntent = Intent(intent)
            consumeHandledIntent(intent)
            return
        }

        if (hasDeepLinkExtras) {
            consumeHandledIntent(intent)
            viewModel.handleDeepLink(
                openTab = openTab,
                openMint = openMint,
                openSwapMint = openSwapMint,
                openWallet = openWallet,
                openSellMint = openSellMint,
                sellPercent = sellPercent,
                openLinkUrl = openLinkUrl,
                openAlertMint = openAlertMint,
                openAlertSymbol = openAlertSymbol,
                openAlertPriceUsd = openAlertPrice,
                openAlertLiquidityUsd = openAlertLiquidity,
                openAlertImageUrl = openAlertImage,
                watchWalletAddress = watchWalletAddress,
            )
            return
        }
        if (payUri != null) {
            consumeHandledIntent(intent)
            viewModel.handleScannedInput(payUri)
            return
        }
        if (isNfcNdef) {
            @Suppress("DEPRECATION")
            val rawMsgs = intent.getParcelableArrayExtra(NfcAdapter.EXTRA_NDEF_MESSAGES)
            val firstMsg = rawMsgs?.firstOrNull() as? NdefMessage
            val firstRecord = firstMsg?.records?.firstOrNull()
            val payload = firstRecord?.toUri()?.toString()
                ?: firstMsg?.toByteArray()?.let { Type4TagApduEngine.decodeNdefUriMessage(it) }
            consumeHandledIntent(intent)
            if (!payload.isNullOrBlank()) {
                viewModel.handleScannedInput(payload)
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !viewModel.uiState.value.isAppLocked) {
            val clip = runCatching {
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
            }.getOrNull()
            viewModel.checkClipboardText(clip)
        }
    }
}
