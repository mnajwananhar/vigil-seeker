package com.vigilseeker.app

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.nfc.NdefMessage
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.provider.Settings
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
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.ui.components.BuyTokenSheet
import com.vigilseeker.app.ui.components.SetAlertSheet
import com.vigilseeker.app.ui.components.SettingsSheet
import com.vigilseeker.app.ui.components.TokenDossierSheet
import com.vigilseeker.app.ui.components.VigilActionSnackbar
import com.vigilseeker.app.ui.components.VigilBottomDock
import com.vigilseeker.app.ui.components.VigilCanvasBackdrop
import com.vigilseeker.app.ui.components.VigilConfirmDialog
import com.vigilseeker.app.ui.components.VigilPaySheet
import com.vigilseeker.app.ui.components.VigilReceiveSheet
import com.vigilseeker.app.ui.components.VigilSplashOverlay
import com.vigilseeker.app.ui.components.WalletInspectorSheet
import com.vigilseeker.app.ui.components.WidgetPreviewSheet
import com.vigilseeker.app.ui.screens.AlertsScreen
import com.vigilseeker.app.ui.screens.PulseScreen
import com.vigilseeker.app.ui.screens.ScanPayScreen
import com.vigilseeker.app.ui.screens.VaultScreen
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilTheme
import com.vigilseeker.app.util.NotificationHelper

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
                    state.confirmDisconnectWallet ||
                    state.confirmSwitchCluster != null ||
                    state.confirmHoneypotSwap

                // Full cascading Android BackHandler across every dialog, modal sheet, and tab
                BackHandler(
                    enabled = anyDialogOpen ||
                        state.showWidgetPreviewSheet ||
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
                        state.confirmDeleteAlert != null -> viewModel.dismissDeleteAlertDialog()
                        state.confirmDisconnectWallet -> viewModel.dismissDisconnectWalletDialog()
                        state.confirmSwitchCluster != null -> viewModel.dismissClusterSwitchDialog()
                        state.showWidgetPreviewSheet -> viewModel.dismissWidgetPreviewSheet()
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
                                            !state.showWidgetPreviewSheet &&
                                            !showSplash,
                                        onScannedText = viewModel::handleScannedInput,
                                        onOpenReceive = viewModel::openReceiveSheet,
                                        onOpenWalletInspector = viewModel::openWalletInspectorSheet,
                                    )

                                    VigilTab.ALERTS -> AlertsScreen(
                                        state = state,
                                        livePricesFlow = viewModel.livePrices,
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
                                        },
                                        onOpenReceive = viewModel::openReceiveSheet,
                                        onOpenSend = viewModel::openPaySheet,
                                        onRetryOwnScan = { viewModel.scanOwnWalletProtection() },
                                        onRefreshOwnHistory = { viewModel.loadOwnWalletHistory(loadMore = false) },
                                        onLoadMoreOwnHistory = { viewModel.loadOwnWalletHistory(loadMore = true) },
                                        onInspectHoldingMint = viewModel::openTokenAudit,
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
                            !state.showWalletInspectorSheet,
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
                                activeAlertsCount = state.alerts.count { it.active },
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
                            onInspectSampleWhale = viewModel::inspectSampleWhaleWallet,
                            onAddressChange = viewModel::updateXrayInput,
                            onRunCheck = viewModel::scanWalletXray,
                            onRefreshHistory = { viewModel.loadExternalWalletHistory(loadMore = false) },
                            onLoadMoreHistory = { viewModel.loadExternalWalletHistory(loadMore = true) },
                            onInspectHoldingMint = viewModel::openTokenAudit,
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

                    // Modal Bottom Sheets (Settings, Widget Preview, Set/Edit Alert)
                    if (state.showSettingsSheet) {
                        SettingsSheet(
                            state = state,
                            onDismiss = viewModel::dismissSettingsSheet,
                            onOpenWidgetPreview = viewModel::openWidgetPreviewSheet,
                            onToggleShakeAudit = { enabled ->
                                if (!viewModel.setShakeAuditEnabled(enabled)) {
                                    openOverlayPermissionSettings()
                                }
                            },
                            onPreviewNotification = viewModel::testGuardNotification,
                            onSelectCluster = viewModel::requestClusterSwitch,
                            onRequestDevnetAirdrop = viewModel::requestDevnetAirdrop,
                            onRequestDisconnectWallet = viewModel::requestDisconnectWallet,
                        )
                    }

                    if (state.showWidgetPreviewSheet) {
                        WidgetPreviewSheet(
                            market = state.market,
                            activeAlertsCount = state.alerts.count { it.active },
                            flaggedPoolsCount = state.activePools.count {
                                it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL
                            },
                            onPinWidget = { viewModel.requestPinHomeWidget() },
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

                    state.confirmSwitchCluster?.let { targetCluster ->
                        val label = if (targetCluster == "mainnet") "Solana Mainnet" else "Solana Devnet"
                        VigilConfirmDialog(
                            title = "Switch to $label?",
                            body = "Switching networks resets your active wallet session so Mainnet and Devnet stay separate.",
                            confirmLabel = "Switch",
                            onConfirm = viewModel::confirmClusterSwitchNow,
                            onDismiss = viewModel::dismissClusterSwitchDialog,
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

                    // HIGHEST Z-INDEX: Top-Layer Actionable Snackbar (ALWAYS visible above ALL sheets & modals!)
                    AnimatedVisibility(
                        visible = state.snackbar != null,
                        enter = fadeIn(tween(150)) + slideInVertically(tween(190)) { it / 2 },
                        exit = fadeOut(tween(130)) + slideOutVertically(tween(150)) { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp)
                            .padding(bottom = if (!showDossier && !state.showBuySheet && !state.showWalletInspectorSheet) 88.dp else 72.dp),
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
        val openWallet = intent.getStringExtra(NotificationHelper.EXTRA_OPEN_WALLET)
        if (openTab != null || openMint != null || openSwapMint != null || openWallet != null) {
            viewModel.handleDeepLink(openTab, openMint, openSwapMint, openWallet)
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

    override fun onResume() {
        super.onResume()
        viewModel.syncShakeAuditRuntimeState()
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

    private fun openOverlayPermissionSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName"),
        )
        runCatching {
            startActivity(intent)
        }.onFailure {
            runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }
        }
    }
}
