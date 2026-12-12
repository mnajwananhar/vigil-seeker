package com.vigilseeker.app

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.CryptoNewsArticle
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.FxRatesBundle
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.JupiterQuoteResult
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.NewsScope
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.PriceStreamState
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SgtVerification
import com.vigilseeker.app.data.SolanaPayDraft
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SwapReceiptState
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.TokenizedStockItem
import com.vigilseeker.app.data.TrendingDuration
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.VigilPriceStreamClient
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.service.VigilShakeGuardService
import com.vigilseeker.app.util.AlertEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NetworkMonitor
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SolanaMath
import com.vigilseeker.app.widget.VigilHomeWidgetProvider
import com.vigilseeker.app.worker.AlertMonitorWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

enum class RiskFilter(val label: String) {
    ALL("All"),
    SAFE("Clear"),
    CAUTION("Caution"),
    HIGH_RISK("Risky"),
}

enum class MarketSort(val label: String) {
    DEFAULT("Rank"),
    VOLUME("Volume"),
    LIQUIDITY("Liquidity"),
    GAINERS("24h %"),
    SAFEST("Safety"),
}

@Immutable
data class SnackbarMessage(
    val id: Long = System.currentTimeMillis(),
    val text: String,
    val actionLabel: String? = null,
    val isError: Boolean = false,
)

@Immutable
data class AlertTokenPreset(
    val symbol: String,
    val name: String,
    val tokenAddress: String,
    val currentPriceUsd: Double,
    val liquidityUsd: Double,
    val imageUrl: String?,
    val sparkline: List<Double> = emptyList(),
)

@Immutable
data class ClipboardSuggestion(
    val rawValue: String,
    val displayLabel: String,
    val isSkrDomain: Boolean,
)

@Immutable
data class TabFeedState(
    val items: List<PoolRadarItem> = emptyList(),
    val stocks: List<TokenizedStockItem> = emptyList(),
    val page: Int = 1,
    val hasMore: Boolean = true,
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val error: String? = null,
)

data class VigilUiState(
    val activeTab: VigilTab = VigilTab.PULSE,
    val isOnline: Boolean = true,
    val showSettingsSheet: Boolean = false,
    val showWidgetPreviewSheet: Boolean = false,
    val shakeAuditEnabled: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val solanaCluster: String = "mainnet",
    // Top-layer Feedback & Confirmation Dialogs
    val snackbar: SnackbarMessage? = null,
    val confirmDeleteAlert: GuardAlert? = null,
    val confirmDisconnectWallet: Boolean = false,
    val confirmSwitchCluster: String? = null,
    val confirmHoneypotSwap: Boolean = false,
    // Markets & Paginated Feeds
    val activeFeedTab: FeedTab = FeedTab.TRENDING,
    val trendingDuration: TrendingDuration = TrendingDuration.H24,
    val marketSort: MarketSort = MarketSort.DEFAULT,
    val isLoadingRadar: Boolean = true,
    val isRefreshingRadar: Boolean = false,
    val radarError: String? = null,
    val dataSourceMode: DataSourceMode = DataSourceMode.OFFLINE,
    val market: MarketOverview = MarketOverview(),
    val feedStates: Map<FeedTab, TabFeedState> = mapOf(
        FeedTab.TRENDING to TabFeedState(),
        FeedTab.TOP_VOLUME to TabFeedState(),
        FeedTab.NEW_POOLS to TabFeedState(),
        FeedTab.STOCKS to TabFeedState(),
    ),
    val watchlistMints: Set<String> = emptySet(),
    val watchlistPools: List<PoolRadarItem> = emptyList(),
    // CoinGecko Analyst Crypto News (Solana & All Crypto + Per-Token News)
    val newsScope: NewsScope = NewsScope.SOLANA,
    val newsArticles: List<CryptoNewsArticle> = emptyList(),
    val newsPage: Int = 1,
    val newsHasMore: Boolean = true,
    val isLoadingNews: Boolean = false,
    val isLoadingMoreNews: Boolean = false,
    val newsError: String? = null,
    val tokenNews: List<CryptoNewsArticle> = emptyList(),
    val isLoadingTokenNews: Boolean = false,
    val searchResults: List<PoolRadarItem>? = null,
    val searchQuery: String = "",
    val riskFilter: RiskFilter = RiskFilter.ALL,
    val isSearching: Boolean = false,
    val clipboardSuggestion: ClipboardSuggestion? = null,
    // Deep Token Dossier
    val selectedPool: PoolRadarItem? = null,
    val activeAuditMint: String? = null,
    val auditOpenedFromScan: Boolean = false,
    val auditTimeframe: ChartTimeframe = ChartTimeframe.H24,
    val tokenAudit: TokenAuditResult? = null,
    val isAuditingToken: Boolean = false,
    val auditError: String? = null,
    val auditDetectedWallet: Boolean = false,
    // Two-Way Swap, Pre-Sign Guard & Post-Swap Receipt
    val showBuySheet: Boolean = false,
    val swapIsBuy: Boolean = true,
    val buySolInput: String = "0.1",
    val swapSlippageBps: Int = 100, // 1.0% default
    val jupiterQuote: JupiterQuoteResult? = null,
    val quoteSecondsLeft: Int = 8,
    val isFetchingQuote: Boolean = false,
    val quoteError: String? = null,
    val txInFlight: Boolean = false,
    val swapProgressLabel: String? = null,
    val swapReceipt: SwapReceiptState? = null,
    // Set / Edit Alert Sheet
    val showSetAlertSheet: Boolean = false,
    val alertSheetEditTarget: GuardAlert? = null,
    val alertSheetPresetToken: AlertTokenPreset? = null,
    val alertSearchResults: List<PoolRadarItem> = emptyList(),
    val isSearchingAlertTokens: Boolean = false,
    // Scan, Unified Pay & Receive Sheets + Multi-Fiat FX
    val fxRates: FxRatesBundle = FxRatesBundle(),
    val showPaySheet: Boolean = false,
    val showReceiveSheet: Boolean = false,
    val showWalletInspectorSheet: Boolean = false,
    val activePayDraft: SolanaPayDraft? = null,
    val isResolvingSkr: Boolean = false,
    val skrLookupFeedback: String? = null,
    // Wallet, Seeker Connect & .skr Identity
    val walletAddress: String? = null,
    val walletSkrDomain: String? = null,
    val walletAvailability: String = "OTHER", // CERTIFIED | OTHER | NONE
    val solBalanceCluster: Double? = null,
    val isWalletBusy: Boolean = false,
    val isRequestingAirdrop: Boolean = false,
    val airdropStatusMessage: String? = null,
    val airdropStatusIsError: Boolean = false,
    // Auto-Scanned Connected Wallet Protection & On-Chain History
    val ownWalletXray: WalletXrayResult? = null,
    val isScanningOwnWallet: Boolean = false,
    val ownWalletError: String? = null,
    val ownWalletHistory: List<WalletHistoryItem> = emptyList(),
    val ownHistoryNextBefore: String? = null,
    val ownHistoryHasMore: Boolean = false,
    val isLoadingOwnHistory: Boolean = false,
    val isLoadingMoreOwnHistory: Boolean = false,
    val ownHistoryError: String? = null,
    // Check Any Wallet / .skr Lookup & Inspected Wallet History
    val xrayInputAddress: String = "",
    val walletXray: WalletXrayResult? = null,
    val isScanningXray: Boolean = false,
    val xrayError: String? = null,
    val externalWalletHistory: List<WalletHistoryItem> = emptyList(),
    val externalHistoryNextBefore: String? = null,
    val externalHistoryHasMore: Boolean = false,
    val isLoadingExternalHistory: Boolean = false,
    val isLoadingMoreExternalHistory: Boolean = false,
    val externalHistoryError: String? = null,
    // Persistent Chronological Activity Receipts
    val activityReceipts: List<ActivityReceipt> = emptyList(),
    // Genuine On-Chain Seeker Genesis Token (Token-2022)
    val sgt: SgtVerification = SgtVerification(
        address = "",
        hasOnChainSgt = false,
        sgtMint = null,
        isSeekerHardware = false,
        deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
        previewModeEnabled = false,
    ),
    val isCheckingSgt: Boolean = false,
    // Alerts & Settings
    val alerts: List<GuardAlert> = emptyList(),
    val isCheckingAlertsNow: Boolean = false,
    val proxyUrl: String = VigilApiClient.DEFAULT_PROXY_URL,
) {
    val activePools: List<PoolRadarItem>
        get() = when (activeFeedTab) {
            FeedTab.WATCHLIST -> watchlistPools
            else -> feedStates[activeFeedTab]?.items.orEmpty()
        }

    val activeTabState: TabFeedState
        get() = feedStates[activeFeedTab] ?: TabFeedState()
}

class VigilViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val SOL_MINT = "So11111111111111111111111111111111111111112"
        const val SAMPLE_WHALE_WALLET = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
        private const val QUOTE_REFRESH_SECONDS = 8
        private const val QUOTE_STALE_MS = 25_000L
        private val KNOWN_SOLANA_COIN_IDS = mapOf(
            "SOL" to "solana",
            "WSOL" to "solana",
            "USDC" to "usd-coin",
            "JUP" to "jupiter-exchange-solana",
            "BONK" to "bonk",
            "SKR" to "seeker",
            "WIF" to "dogwifcoin",
            "PYTH" to "pyth-network",
            "RAY" to "raydium",
            "JTO" to "jito-governance-token",
            "PENGU" to "pudgy-penguins",
            "TRUMP" to "official-trump",
            "RENDER" to "render-token",
            "HNT" to "helium",
            "ORCA" to "orca",
            "POPCAT" to "popcat",
            "FARTCOIN" to "fartcoin",
            "MEW" to "cat-in-a-dogs-world",
            "KMNO" to "kamino",
            "DRIFT" to "drift-protocol",
            "TNSR" to "tensor",
            "BOME" to "book-of-meme",
            "PONKE" to "ponke",
        )
    }

    val dialogs = SeekerConnectDialogState()

    private val apiClient = VigilApiClient()
    private val rpcClient = SolanaRpcClient()
    private val store = GuardAlertStore(application)
    private val networkMonitor = NetworkMonitor(application)
    private val priceStream = VigilPriceStreamClient(viewModelScope, apiClient)

    val livePrices: StateFlow<Map<String, LivePriceTick>> = priceStream.livePrices
    val streamState: StateFlow<PriceStreamState> = priceStream.streamState

    private var snackbarJob: Job? = null
    private var snackbarActionCallback: (() -> Unit)? = null
    private var lastDeletedAlert: GuardAlert? = null
    private var lastRemovedWatchlistMint: String? = null
    private var dismissedClipboardValue: String? = null
    private var pendingEnableShakeAfterOverlayPermission: Boolean = false
    private var stickyWalletAddress: String? = null

    private var searchJob: Job? = null
    private var alertSearchJob: Job? = null
    private var auditJob: Job? = null
    private var feedJob: Job? = null
    private var newsJob: Job? = null
    private var tokenNewsJob: Job? = null
    private var quoteJob: Job? = null
    private var quoteCountdownJob: Job? = null
    private var authCollectorJob: Job? = null

    private fun buildSeekerConnect(cluster: String): SeekerConnect<ComponentActivity> {
        val app = getApplication<Application>()
        val chainId = if (cluster == "mainnet") "solana:mainnet" else "solana:devnet"
        return SeekerConnect(
            SeekerConnectConfig(
                identity = DappIdentity(
                    "VIGIL",
                    VigilApiClient.DEFAULT_PROXY_URL,
                    "icon.png",
                ),
                chain = chainId,
            ),
            MwaSeekerLink(app),
            SharedPreferencesAuthorizationCache(app, "vigil_auth_v3_$cluster"),
            dialogs,
        )
    }

    private var seekerConnect: SeekerConnect<ComponentActivity> = buildSeekerConnect(store.loadSolanaCluster())

    private val isSeekerHardware: Boolean = run {
        val m = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".lowercase()
        m.contains("seeker") || m.contains("solana mobile")
    }

    private val _uiState = MutableStateFlow(
        run {
            val savedCluster = store.loadSolanaCluster()
            val savedProxy = store.loadProxyUrl()
            val canOverlay = Settings.canDrawOverlays(application)
            val savedShake = store.loadShakeAuditEnabled() && canOverlay
            val cached = store.loadCachedRadarJson()?.let { apiClient.parseCachedRadar(it) }
            val initialTrending = cached?.pools.orEmpty()
            VigilUiState(
                solanaCluster = savedCluster,
                shakeAuditEnabled = savedShake,
                hasOverlayPermission = canOverlay,
                isOnline = networkMonitor.isOnline.value,
                isLoadingRadar = initialTrending.isEmpty(),
                market = cached?.market ?: MarketOverview(),
                feedStates = mapOf(
                    FeedTab.TRENDING to TabFeedState(items = initialTrending, page = 1, hasMore = true),
                    FeedTab.TOP_VOLUME to TabFeedState(),
                    FeedTab.NEW_POOLS to TabFeedState(),
                    FeedTab.STOCKS to TabFeedState(),
                ),
                watchlistMints = store.loadWatchlistMints(),
                dataSourceMode = cached?.sourceMode ?: DataSourceMode.OFFLINE,
                alerts = store.loadAlerts(),
                activityReceipts = store.loadActivityReceipts(),
                proxyUrl = savedProxy,
                sgt = SgtVerification(
                    address = "",
                    hasOnChainSgt = false,
                    sgtMint = null,
                    isSeekerHardware = isSeekerHardware,
                    deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
                    previewModeEnabled = false,
                ),
            )
        },
    )
    val uiState: StateFlow<VigilUiState> = _uiState.asStateFlow()

    init {
        NotificationHelper.ensureChannel(application)
        AlertMonitorWorker.schedule(application)
        priceStream.setProxyUrl(_uiState.value.proxyUrl)
        bindSeekerAuthFlow()
        observeNetworkConnectivity()
        observeShakeServiceState()
        if (_uiState.value.shakeAuditEnabled) {
            VigilShakeGuardService.start(application)
        }

        viewModelScope.launch {
            refreshWalletAvailability()
            seekerConnect.restore()
        }
        refreshRadar(fromPull = false)
        loadFxRates()
    }

    // ---- App Lifecycle Hooks (Battery & WebSocket Hygiene) ----

    fun onAppForegroundStart() {
        networkMonitor.start()
        priceStream.setOnline(networkMonitor.isOnline.value)
        priceStream.onStart()
        syncSubscribedMints()
    }

    fun onAppForegroundStop() {
        priceStream.onStop()
        networkMonitor.stop()
    }

    private fun observeNetworkConnectivity() {
        networkMonitor.isOnline
            .onEach { online ->
                val wasOffline = !_uiState.value.isOnline
                _uiState.update { it.copy(isOnline = online) }
                priceStream.setOnline(online)
                if (online && wasOffline) {
                    showSnackbar("Back online, refreshing prices")
                    refreshRadar(fromPull = false)
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observeShakeServiceState() {
        VigilShakeGuardService.isRunning
            .onEach { running ->
                val canOverlay = Settings.canDrawOverlays(getApplication())
                val persisted = store.loadShakeAuditEnabled()
                _uiState.update {
                    it.copy(
                        hasOverlayPermission = canOverlay,
                        shakeAuditEnabled = (running || persisted) && canOverlay,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Toggles system-wide Shake-to-Audit.
     * Returns true if applied immediately, or false if the Activity should launch
     * Android's "Display over other apps" permission screen first.
     */
    fun setShakeAuditEnabled(enabled: Boolean): Boolean {
        val app = getApplication<Application>()
        if (!enabled) {
            pendingEnableShakeAfterOverlayPermission = false
            store.saveShakeAuditEnabled(false)
            VigilShakeGuardService.stop(app)
            HapticEngine.pulseTick(app)
            _uiState.update { it.copy(shakeAuditEnabled = false) }
            showSnackbar("Shake to audit turned off")
            return true
        }
        val canOverlay = Settings.canDrawOverlays(app)
        if (!canOverlay) {
            pendingEnableShakeAfterOverlayPermission = true
            _uiState.update { it.copy(hasOverlayPermission = false) }
            return false
        }
        pendingEnableShakeAfterOverlayPermission = false
        val started = VigilShakeGuardService.start(app)
        store.saveShakeAuditEnabled(started)
        _uiState.update { it.copy(shakeAuditEnabled = started, hasOverlayPermission = true) }
        if (started) {
            HapticEngine.pulseConfirm(app)
            showSnackbar("Shake to audit active in Telegram, X, and all apps")
        } else {
            showSnackbar("Could not start Shake to audit right now", isError = true)
        }
        return true
    }

    fun syncShakeAuditRuntimeState() {
        val app = getApplication<Application>()
        val canOverlay = Settings.canDrawOverlays(app)
        if (pendingEnableShakeAfterOverlayPermission) {
            pendingEnableShakeAfterOverlayPermission = false
            if (canOverlay) {
                setShakeAuditEnabled(true)
            } else {
                _uiState.update { it.copy(hasOverlayPermission = false, shakeAuditEnabled = false) }
                showSnackbar("Allow Display over other apps to use Shake to audit", isError = true)
            }
            return
        }
        val persisted = store.loadShakeAuditEnabled()
        if (persisted && canOverlay) {
            if (!VigilShakeGuardService.isRunning.value) {
                VigilShakeGuardService.start(app)
            } else {
                VigilShakeGuardService.ensureListening(app)
            }
        } else if (persisted && !canOverlay) {
            store.saveShakeAuditEnabled(false)
            VigilShakeGuardService.stop(app)
        }
        _uiState.update {
            it.copy(
                hasOverlayPermission = canOverlay,
                shakeAuditEnabled = store.loadShakeAuditEnabled() && canOverlay,
            )
        }
    }

    private fun refreshWalletAvailability() {
        val avail = runCatching { seekerConnect.walletAvailability().name }.getOrDefault("OTHER")
        _uiState.update { it.copy(walletAvailability = avail) }
    }

    // ---- Top-Layer Snackbar with Optional Undo / Retry ----

    fun showSnackbar(
        text: String,
        actionLabel: String? = null,
        isError: Boolean = false,
        durationMs: Long = if (actionLabel != null) 4_800L else 3_000L,
        onAction: (() -> Unit)? = null,
    ) {
        snackbarJob?.cancel()
        snackbarActionCallback = onAction
        val msg = SnackbarMessage(
            id = System.currentTimeMillis(),
            text = text,
            actionLabel = actionLabel,
            isError = isError,
        )
        _uiState.update { it.copy(snackbar = msg) }
        snackbarJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { state ->
                if (state.snackbar?.id == msg.id) state.copy(snackbar = null) else state
            }
            if (_uiState.value.snackbar == null) snackbarActionCallback = null
        }
    }

    fun invokeSnackbarAction() {
        val cb = snackbarActionCallback
        dismissSnackbar()
        cb?.invoke()
    }

    fun dismissSnackbar() {
        snackbarJob?.cancel()
        snackbarActionCallback = null
        _uiState.update { it.copy(snackbar = null) }
    }

    // ---- Clipboard Smart Detector (AfterShip Pattern) ----

    fun checkClipboardText(rawClipboard: String?) {
        val clean = rawClipboard?.trim().orEmpty()
        if (clean.isBlank() || clean == dismissedClipboardValue) return
        val parsed = SolanaInputParser.parse(clean) ?: return
        val suggestion = when (parsed) {
            is ParsedSolanaTarget.Address -> {
                if (parsed.base58 == _uiState.value.walletAddress) return
                ClipboardSuggestion(
                    rawValue = parsed.base58,
                    displayLabel = PriceFormatter.shortAddress(parsed.base58, 6, 4),
                    isSkrDomain = false,
                )
            }
            is ParsedSolanaTarget.SkrDomain -> {
                ClipboardSuggestion(
                    rawValue = parsed.domain,
                    displayLabel = parsed.domain,
                    isSkrDomain = true,
                )
            }
            is ParsedSolanaTarget.SolanaPayUri -> return
        }
        _uiState.update { it.copy(clipboardSuggestion = suggestion) }
    }

    fun acceptClipboardSuggestion() {
        val s = _uiState.value.clipboardSuggestion ?: return
        dismissedClipboardValue = s.rawValue
        _uiState.update { it.copy(clipboardSuggestion = null) }
        if (s.isSkrDomain) {
            _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = s.rawValue) }
            scanWalletXray(s.rawValue)
        } else {
            openTokenAudit(s.rawValue)
        }
    }

    fun dismissClipboardSuggestion() {
        dismissedClipboardValue = _uiState.value.clipboardSuggestion?.rawValue
        _uiState.update { it.copy(clipboardSuggestion = null) }
    }

    // ---- Deep Link Handlers (Notification Quick Swap, Quick Tile, Floating Overlay) ----

    fun handleDeepLink(
        openTab: String?,
        openMint: String?,
        openSwapMint: String?,
        openWallet: String? = null,
    ) {
        when (openTab?.uppercase(Locale.US)) {
            "SCAN" -> selectTab(VigilTab.SCAN)
            "ALERTS" -> selectTab(VigilTab.ALERTS)
            "WALLET", "VAULT" -> selectTab(VigilTab.VAULT)
            "MARKETS", "PULSE" -> selectTab(VigilTab.PULSE)
        }
        if (!openWallet.isNullOrBlank()) {
            _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = openWallet) }
            scanWalletXray(openWallet)
            return
        }
        if (!openSwapMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openSwapMint)) {
            openTokenAudit(openSwapMint)
            viewModelScope.launch {
                delay(280L)
                openBuySheet(openSwapMint)
            }
        } else if (!openMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openMint)) {
            openTokenAudit(openMint)
        }
    }

    // ---- Auth & Cluster Isolation ----

    private fun bindSeekerAuthFlow() {
        authCollectorJob?.cancel()
        authCollectorJob = seekerConnect.authorization
            .onEach { auth ->
                val authAddr = auth?.accounts?.firstOrNull()?.address
                if (authAddr != null) {
                    stickyWalletAddress = authAddr
                }
                val effectiveAddr = authAddr ?: stickyWalletAddress
                val prevAddr = _uiState.value.walletAddress
                _uiState.update { state ->
                    state.copy(
                        walletAddress = effectiveAddr,
                        sgt = state.sgt.copy(address = effectiveAddr.orEmpty()),
                    )
                }
                if (effectiveAddr != null) {
                    if (effectiveAddr != prevAddr || _uiState.value.ownWalletXray == null) {
                        refreshWalletState(effectiveAddr)
                        scanOwnWalletProtection(effectiveAddr)
                        loadOwnWalletHistory(address = effectiveAddr, loadMore = false)
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            solBalanceCluster = null,
                            walletSkrDomain = null,
                            ownWalletXray = null,
                            ownWalletError = null,
                            ownWalletHistory = emptyList(),
                            ownHistoryNextBefore = null,
                            ownHistoryHasMore = false,
                            ownHistoryError = null,
                        )
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    fun requestClusterSwitch(cluster: String) {
        val clean = if (cluster == "devnet") "devnet" else "mainnet"
        if (clean == _uiState.value.solanaCluster) return
        applySolanaCluster(clean)
    }

    fun dismissClusterSwitchDialog() {
        _uiState.update { it.copy(confirmSwitchCluster = null) }
    }

    fun confirmClusterSwitchNow() {
        val target = _uiState.value.confirmSwitchCluster ?: return
        _uiState.update { it.copy(confirmSwitchCluster = null) }
        applySolanaCluster(target)
    }

    private fun applySolanaCluster(clean: String) {
        store.saveSolanaCluster(clean)
        HapticEngine.pulseTick(getApplication())
        val keepWallet = _uiState.value.walletAddress ?: stickyWalletAddress
        stickyWalletAddress = keepWallet
        _uiState.update {
            it.copy(
                solanaCluster = clean,
                walletAddress = keepWallet,
                solBalanceCluster = null,
                ownWalletXray = null,
                ownWalletError = null,
                ownWalletHistory = emptyList(),
                ownHistoryNextBefore = null,
                ownHistoryHasMore = false,
                ownHistoryError = null,
                airdropStatusMessage = null,
                airdropStatusIsError = false,
            )
        }
        seekerConnect = buildSeekerConnect(clean)
        bindSeekerAuthFlow()
        viewModelScope.launch {
            refreshWalletAvailability()
            seekerConnect.restore()
            if (keepWallet != null) {
                refreshWalletState(keepWallet)
                scanOwnWalletProtection(keepWallet)
                loadOwnWalletHistory(address = keepWallet, loadMore = false)
            }
        }
        showSnackbar(if (clean == "mainnet") "Switched to Solana Mainnet" else "Switched to Solana Devnet")
    }

    // ---- Navigation & Modals ----

    fun selectTab(tab: VigilTab) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == VigilTab.SCAN && _uiState.value.fxRates.tokens.isEmpty()) {
            loadFxRates()
        }
    }

    fun openSettingsSheet() {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(showSettingsSheet = true) }
    }

    fun dismissSettingsSheet() {
        _uiState.update { it.copy(showSettingsSheet = false) }
    }

    fun openWidgetPreviewSheet() {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(showSettingsSheet = false, showWidgetPreviewSheet = true) }
    }

    fun dismissWidgetPreviewSheet() {
        _uiState.update { it.copy(showWidgetPreviewSheet = false) }
    }

    // ---- Paginated Markets, Watchlist & Realtime Subscription ----

    fun selectFeedTab(tab: FeedTab) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(activeFeedTab = tab) }
        if (tab == FeedTab.WATCHLIST) {
            refreshWatchlistPools()
            return
        }
        if (tab == FeedTab.NEWS) {
            if (_uiState.value.newsArticles.isEmpty() && !_uiState.value.isLoadingNews) {
                loadNewsFeed(loadMore = false)
            }
            return
        }
        val tabState = _uiState.value.feedStates[tab]
        if (tabState == null || (tabState.items.isEmpty() && tabState.stocks.isEmpty())) {
            fetchPaginatedFeed(tab, page = 1, append = false)
        } else {
            syncSubscribedMints()
        }
    }

    fun selectNewsScope(scope: NewsScope) {
        if (scope == _uiState.value.newsScope && _uiState.value.newsArticles.isNotEmpty()) return
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                newsScope = scope,
                newsArticles = emptyList(),
                newsPage = 1,
                newsHasMore = true,
                newsError = null,
            )
        }
        loadNewsFeed(loadMore = false)
    }

    fun loadNewsFeed(loadMore: Boolean = false) {
        val current = _uiState.value
        if (loadMore) {
            if (current.isLoadingNews || current.isLoadingMoreNews || !current.newsHasMore) return
        } else {
            newsJob?.cancel()
        }
        val targetPage = if (loadMore) current.newsPage + 1 else 1
        val scope = current.newsScope
        newsJob = viewModelScope.launch {
            _uiState.update {
                if (loadMore) it.copy(isLoadingMoreNews = true, newsError = null)
                else it.copy(isLoadingNews = true, newsError = null)
            }
            runCatching {
                apiClient.fetchCryptoNews(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    scope = scope.apiValue,
                    coinId = null,
                    page = targetPage,
                    perPage = 15,
                )
            }.onSuccess { page ->
                if (_uiState.value.newsScope != scope) return@onSuccess
                _uiState.update { prev ->
                    val merged = if (loadMore) {
                        (prev.newsArticles + page.items).distinctBy { it.url }
                    } else {
                        page.items
                    }
                    prev.copy(
                        newsArticles = merged,
                        newsPage = page.page,
                        newsHasMore = page.hasMore,
                        isLoadingNews = false,
                        isLoadingMoreNews = false,
                        newsError = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { prev ->
                    prev.copy(
                        isLoadingNews = false,
                        isLoadingMoreNews = false,
                        newsError = "Could not load CoinGecko news right now",
                    )
                }
            }
        }
    }

    private fun loadTokenNews(coinId: String?, symbol: String, mint: String) {
        tokenNewsJob?.cancel()
        val resolvedCoinId = coinId?.trim()?.takeIf { it.isNotBlank() && it != "null" }
            ?: KNOWN_SOLANA_COIN_IDS[symbol.trim().uppercase(Locale.US)]
            ?: if (mint == SOL_MINT) "solana" else null
        if (resolvedCoinId == null) {
            _uiState.update { it.copy(tokenNews = emptyList(), isLoadingTokenNews = false) }
            return
        }
        tokenNewsJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingTokenNews = true) }
            runCatching {
                apiClient.fetchCryptoNews(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    scope = "solana",
                    coinId = resolvedCoinId,
                    page = 1,
                    perPage = 10,
                )
            }.onSuccess { page ->
                if (_uiState.value.activeAuditMint != mint) return@onSuccess
                _uiState.update { it.copy(tokenNews = page.items, isLoadingTokenNews = false) }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (_uiState.value.activeAuditMint != mint) return@onFailure
                _uiState.update { it.copy(tokenNews = emptyList(), isLoadingTokenNews = false) }
            }
        }
    }

    fun setTrendingDuration(duration: TrendingDuration) {
        if (duration == _uiState.value.trendingDuration) return
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(trendingDuration = duration) }
        fetchPaginatedFeed(FeedTab.TRENDING, page = 1, append = false)
    }

    fun setMarketSort(sort: MarketSort) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(marketSort = sort) }
    }

    fun setRiskFilter(filter: RiskFilter) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(riskFilter = filter) }
    }

    fun loadNextPage() {
        val tab = _uiState.value.activeFeedTab
        if (tab == FeedTab.WATCHLIST) return
        if (tab == FeedTab.NEWS) {
            loadNewsFeed(loadMore = true)
            return
        }
        val current = _uiState.value.feedStates[tab] ?: return
        if (current.isLoading || current.isLoadingMore || !current.hasMore) return
        fetchPaginatedFeed(tab, page = current.page + 1, append = true)
    }

    private fun fetchPaginatedFeed(tab: FeedTab, page: Int, append: Boolean) {
        if (tab == FeedTab.WATCHLIST) {
            refreshWatchlistPools()
            return
        }
        if (!append) feedJob?.cancel()
        val duration = _uiState.value.trendingDuration
        feedJob = viewModelScope.launch {
            updateTabState(tab) {
                if (append) it.copy(isLoadingMore = true, error = null)
                else it.copy(isLoading = true, error = null)
            }
            runCatching {
                apiClient.loadPaginatedMarkets(_uiState.value.proxyUrl, tab, page, duration)
            }.onSuccess { res ->
                updateTabState(tab) { prev ->
                    val mergedItems = if (append) {
                        (prev.items + res.items).distinctBy { it.poolAddress.ifBlank { it.tokenAddress } }
                    } else {
                        res.items
                    }
                    val mergedStocks = if (append) {
                        (prev.stocks + res.stocks).distinctBy { it.id }
                    } else {
                        res.stocks
                    }
                    prev.copy(
                        items = mergedItems,
                        stocks = mergedStocks,
                        page = res.page,
                        hasMore = res.hasMore,
                        isLoading = false,
                        isLoadingMore = false,
                        error = null,
                    )
                }
                syncSubscribedMints()
            }.onFailure { err ->
                updateTabState(tab) { prev ->
                    prev.copy(
                        isLoading = false,
                        isLoadingMore = false,
                        error = "Could not load ${tab.label.lowercase()}: ${err.message?.take(60) ?: "network error"}",
                    )
                }
            }
        }
    }

    private fun updateTabState(tab: FeedTab, transform: (TabFeedState) -> TabFeedState) {
        _uiState.update { state ->
            val current = state.feedStates[tab] ?: TabFeedState()
            state.copy(feedStates = state.feedStates + (tab to transform(current)))
        }
    }

    fun toggleWatchlist(mint: String, symbol: String) {
        val clean = mint.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val current = _uiState.value.watchlistMints
        val wasStarred = clean in current
        val next = if (wasStarred) current - clean else current + clean
        store.saveWatchlistMints(next)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(watchlistMints = next) }
        refreshWatchlistPools()
        syncSubscribedMints()
        if (wasStarred) {
            lastRemovedWatchlistMint = clean
            showSnackbar(
                text = "Removed $symbol from Watchlist",
                actionLabel = "Undo",
                onAction = {
                    val undoMint = lastRemovedWatchlistMint ?: return@showSnackbar
                    val restored = _uiState.value.watchlistMints + undoMint
                    store.saveWatchlistMints(restored)
                    _uiState.update { it.copy(watchlistMints = restored) }
                    refreshWatchlistPools()
                    syncSubscribedMints()
                },
            )
        } else {
            showSnackbar("Added $symbol to Watchlist")
        }
    }

    private fun refreshWatchlistPools() {
        val state = _uiState.value
        val mints = state.watchlistMints
        val knownPools = buildList {
            state.feedStates.values.forEach { addAll(it.items) }
            state.searchResults?.let { addAll(it) }
            state.selectedPool?.let { add(it) }
        }.associateBy { it.tokenAddress }

        val resolved = mints.mapNotNull { m ->
            val pool = knownPools[m] ?: fallbackPoolForMajorMint(m, state.market)
            if (pool != null && m == SOL_MINT && state.market.solMarketCapUsd > 0.0) {
                pool.copy(name = "Solana", fdvUsd = state.market.solMarketCapUsd)
            } else {
                pool
            }
        }
        _uiState.update { it.copy(watchlistPools = resolved) }
    }

    private fun fallbackPoolForMajorMint(mint: String, market: MarketOverview): PoolRadarItem? {
        return when (mint) {
            SOL_MINT -> PoolRadarItem(
                id = "wl_sol",
                poolAddress = "sol_native",
                tokenAddress = SOL_MINT,
                symbol = "SOL",
                name = "Solana",
                dexName = "Solana",
                priceUsd = market.solPriceUsd,
                priceChange5m = 0.0,
                priceChange1h = 0.0,
                priceChange24h = market.solChange24h,
                liquidityUsd = market.solVolume24hUsd,
                volume24hUsd = market.solVolume24hUsd,
                fdvUsd = market.solMarketCapUsd,
                buys1h = 0,
                sells1h = 0,
                poolAgeHours = 35_000.0,
                sparkline = market.solSparkline7d,
                riskScore = 0,
                healthScore = 100,
                riskLevel = RiskLevel.LOW,
                signals = emptyList(),
                coingeckoCoinId = "solana",
                imageUrl = market.solImageUrl,
            )
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" -> PoolRadarItem(
                id = "wl_jup",
                poolAddress = "jup_spot",
                tokenAddress = mint,
                symbol = "JUP",
                name = "Jupiter",
                dexName = "Solana",
                priceUsd = market.jupPriceUsd ?: 0.0,
                priceChange5m = 0.0,
                priceChange1h = 0.0,
                priceChange24h = market.jupChange24h ?: 0.0,
                liquidityUsd = 1_800_000.0,
                volume24hUsd = 0.0,
                fdvUsd = 0.0,
                buys1h = 0,
                sells1h = 0,
                poolAgeHours = 18_000.0,
                sparkline = emptyList(),
                riskScore = 12,
                healthScore = 88,
                riskLevel = RiskLevel.LOW,
                signals = emptyList(),
                coingeckoCoinId = "jupiter-exchange-solana",
                imageUrl = market.jupImageUrl,
            )
            "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3" -> PoolRadarItem(
                id = "wl_skr",
                poolAddress = "skr_spot",
                tokenAddress = mint,
                symbol = "SKR",
                name = "Seeker",
                dexName = "Solana",
                priceUsd = market.skrPriceUsd ?: 0.0,
                priceChange5m = 0.0,
                priceChange1h = 0.0,
                priceChange24h = market.skrChange24h ?: 0.0,
                liquidityUsd = 950_000.0,
                volume24hUsd = 0.0,
                fdvUsd = 0.0,
                buys1h = 0,
                sells1h = 0,
                poolAgeHours = 4_000.0,
                sparkline = emptyList(),
                riskScore = 15,
                healthScore = 85,
                riskLevel = RiskLevel.LOW,
                signals = emptyList(),
                coingeckoCoinId = "seeker",
                imageUrl = market.skrImageUrl,
            )
            else -> null
        }
    }

    private fun syncSubscribedMints() {
        val state = _uiState.value
        val mints = buildList {
            add(SOL_MINT)
            state.activeAuditMint?.let { add(it) }
            state.watchlistMints.forEach { add(it) }
            state.alerts.filter { it.active }.forEach { add(it.tokenAddress) }
            state.activePools.take(24).forEach { add(it.tokenAddress) }
            state.ownWalletXray?.holdings?.take(10)?.forEach { add(it.mint) }
        }.filter { SolanaMath.isValidBase58Address(it) }.distinct().take(55)
        priceStream.updateSubscribedMints(mints)
    }

    // ---- Search (Universal Parser + Debounced Race-Safe Query) ----

    fun updateSearchQuery(query: String) {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = query) }
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(searchResults = null, isSearching = false) }
            return
        }
        val parsed = SolanaInputParser.parse(trimmed)
        if (parsed != null) return // Wait for submit or explicit paste tap for addresses/URLs/.skr
        if (trimmed.length >= 2) {
            searchJob = viewModelScope.launch {
                delay(320L)
                _uiState.update { it.copy(isSearching = true, radarError = null) }
                runCatching { apiClient.searchPools(_uiState.value.proxyUrl, trimmed) }
                    .onSuccess { pools ->
                        _uiState.update { it.copy(searchResults = pools, isSearching = false) }
                    }
                    .onFailure {
                        _uiState.update { it.copy(isSearching = false) }
                    }
            }
        }
    }

    fun submitSearch(explicitInput: String? = null) {
        val raw = (explicitInput ?: _uiState.value.searchQuery).trim()
        if (raw.length < 2) return
        val parsed = SolanaInputParser.parse(raw)
        when (parsed) {
            is ParsedSolanaTarget.Address -> {
                openTokenAudit(parsed.base58)
                return
            }
            is ParsedSolanaTarget.SkrDomain -> {
                _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = parsed.domain) }
                scanWalletXray(parsed.domain)
                return
            }
            is ParsedSolanaTarget.SolanaPayUri -> {
                handleScannedInput(raw)
                return
            }
            null -> Unit
        }
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, radarError = null) }
            runCatching { apiClient.searchPools(_uiState.value.proxyUrl, raw) }
                .onSuccess { pools ->
                    HapticEngine.pulseTick(getApplication())
                    _uiState.update { it.copy(searchResults = pools, isSearching = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isSearching = false, radarError = "Search unavailable: ${err.message}")
                    }
                }
        }
    }

    fun inspectStock(stock: TokenizedStockItem) {
        HapticEngine.pulseTick(getApplication())
        val verifiedMint = stock.tokenAddress?.trim()
        if (!verifiedMint.isNullOrBlank() && SolanaMath.isValidBase58Address(verifiedMint)) {
            openTokenAudit(verifiedMint)
            return
        }
        viewModelScope.launch {
            showSnackbar("Finding ${stock.symbol} pool on Solana...")
            runCatching { apiClient.searchPools(_uiState.value.proxyUrl, stock.symbol) }
                .onSuccess { pools ->
                    val hit = pools.firstOrNull()
                    if (hit != null) {
                        openPoolDetail(hit)
                    } else {
                        showSnackbar("${stock.symbol} tracks CoinGecko global tokenized stock price")
                    }
                }
                .onFailure { showSnackbar("Pool lookup unavailable", isError = true) }
        }
    }

    fun refreshRadar(fromPull: Boolean = false) {
        viewModelScope.launch {
            if (fromPull) {
                HapticEngine.pulseTick(getApplication())
                _uiState.update { it.copy(isRefreshingRadar = true) }
            }
            if (_uiState.value.feedStates[FeedTab.TRENDING]?.items.isNullOrEmpty()) {
                _uiState.update { it.copy(isLoadingRadar = true, radarError = null) }
            }
            runCatching { apiClient.loadRadar(_uiState.value.proxyUrl) }
                .onSuccess { bundle ->
                    bundle.rawJson?.let { store.saveCachedRadarJson(it) }
                    _uiState.update { state ->
                        val prevTrending = state.feedStates[FeedTab.TRENDING] ?: TabFeedState()
                        val updatedFeedMap = state.feedStates + (
                            FeedTab.TRENDING to prevTrending.copy(
                                items = bundle.pools,
                                page = 1,
                                hasMore = true,
                                isLoading = false,
                                error = null,
                            )
                            )
                        state.copy(
                            isLoadingRadar = false,
                            isRefreshingRadar = false,
                            radarError = null,
                            market = bundle.market,
                            feedStates = updatedFeedMap,
                            dataSourceMode = bundle.sourceMode,
                        )
                    }
                    refreshWatchlistPools()
                    syncSubscribedMints()
                    VigilHomeWidgetProvider.updateFromApp(getApplication(), bundle.market, bundle.pools)
                    evaluateGuards(bundle.market, bundle.pools)
                    val activeTab = _uiState.value.activeFeedTab
                    if (activeTab == FeedTab.NEWS) {
                        loadNewsFeed(loadMore = false)
                    } else if (activeTab == FeedTab.TOP_VOLUME || activeTab == FeedTab.NEW_POOLS || activeTab == FeedTab.STOCKS) {
                        fetchPaginatedFeed(activeTab, page = 1, append = false)
                    }
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        val empty = state.feedStates[FeedTab.TRENDING]?.items.isNullOrEmpty()
                        state.copy(
                            isLoadingRadar = false,
                            isRefreshingRadar = false,
                            dataSourceMode = if (empty) DataSourceMode.OFFLINE else state.dataSourceMode,
                            radarError = if (empty) "Unable to reach CoinGecko feed: ${err.message}" else null,
                        )
                    }
                    if (fromPull) showSnackbar("Refresh failed. Check your connection.", isError = true)
                }
        }
    }

    fun loadFxRates() {
        viewModelScope.launch {
            runCatching { apiClient.loadFxRates(_uiState.value.proxyUrl) }
                .onSuccess { bundle ->
                    if (bundle.tokens.isNotEmpty()) {
                        _uiState.update { it.copy(fxRates = bundle) }
                    }
                }
        }
    }

    // ---- Deep Token Inspection ----

    fun openPoolDetail(pool: PoolRadarItem) {
        HapticEngine.pulseForRisk(getApplication(), pool.riskLevel)
        _uiState.update {
            it.copy(
                selectedPool = pool,
                activeAuditMint = pool.tokenAddress,
                auditOpenedFromScan = false,
                auditTimeframe = ChartTimeframe.H24,
                tokenAudit = null,
                tokenNews = emptyList(),
                isLoadingTokenNews = false,
                auditError = null,
                auditDetectedWallet = false,
                isAuditingToken = true,
                showBuySheet = false,
                swapReceipt = null,
            )
        }
        syncSubscribedMints()
        fetchAuditForCurrent(pool.tokenAddress, ChartTimeframe.H24)
    }

    fun openTokenAudit(mintAddress: String, fromScan: Boolean = false) {
        val clean = mintAddress.trim()
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                selectedPool = null,
                activeAuditMint = clean,
                auditOpenedFromScan = fromScan,
                auditTimeframe = ChartTimeframe.H24,
                tokenAudit = null,
                tokenNews = emptyList(),
                isLoadingTokenNews = false,
                auditError = null,
                auditDetectedWallet = false,
                isAuditingToken = true,
                showBuySheet = false,
                swapReceipt = null,
            )
        }
        syncSubscribedMints()
        fetchAuditForCurrent(clean, ChartTimeframe.H24)
    }

    fun retryActiveAudit() {
        val mint = _uiState.value.activeAuditMint ?: return
        _uiState.update { it.copy(isAuditingToken = true, auditError = null, auditDetectedWallet = false) }
        fetchAuditForCurrent(mint, _uiState.value.auditTimeframe)
    }

    fun switchAuditTimeframe(timeframe: ChartTimeframe) {
        val mint = _uiState.value.activeAuditMint ?: _uiState.value.selectedPool?.tokenAddress ?: return
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(auditTimeframe = timeframe, isAuditingToken = true) }
        fetchAuditForCurrent(mint, timeframe)
    }

    private fun fetchAuditForCurrent(mint: String, timeframe: ChartTimeframe) {
        auditJob?.cancel()
        auditJob = viewModelScope.launch {
            runCatching { apiClient.auditToken(_uiState.value.proxyUrl, mint, timeframe) }
                .onSuccess { audit ->
                    if (_uiState.value.activeAuditMint != mint) return@onSuccess
                    HapticEngine.pulseForRisk(getApplication(), audit.riskLevel)
                    _uiState.update {
                        it.copy(
                            tokenAudit = audit,
                            isAuditingToken = false,
                            auditError = null,
                            auditDetectedWallet = false,
                        )
                    }
                    val resolvedCgId = _uiState.value.selectedPool?.coingeckoCoinId
                        ?: audit.topPools.firstOrNull()?.coingeckoCoinId
                    loadTokenNews(resolvedCgId, audit.symbol, mint)
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    if (_uiState.value.activeAuditMint != mint) return@onFailure
                    val isNotFound = err.message.orEmpty().contains("404") ||
                        err.message.orEmpty().contains("Not Found", ignoreCase = true)
                    val isWallet = if (isNotFound && SolanaMath.isValidBase58Address(mint)) {
                        rpcClient.isLikelyWalletAddress(mint)
                    } else false
                    _uiState.update {
                        it.copy(
                            isAuditingToken = false,
                            auditDetectedWallet = isWallet,
                            auditError = friendlyLookupMessage(err),
                        )
                    }
                }
        }
    }

    fun dismissAuditSheet() {
        auditJob?.cancel()
        stopQuoteLoop()
        _uiState.update {
            it.copy(
                selectedPool = null,
                activeAuditMint = null,
                auditOpenedFromScan = false,
                tokenAudit = null,
                tokenNews = emptyList(),
                isLoadingTokenNews = false,
                auditError = null,
                auditDetectedWallet = false,
                isAuditingToken = false,
                showBuySheet = false,
                swapReceipt = null,
                confirmHoneypotSwap = false,
            )
        }
    }

    private fun friendlyLookupMessage(err: Throwable): String {
        val msg = err.message.orEmpty()
        return when {
            msg.contains("404") || msg.contains("Not Found", ignoreCase = true) ->
                "This address is not indexed as an active Solana token pool yet."
            msg.contains("429") ->
                "Rate limit reached briefly. Tap Retry in a few seconds."
            msg.contains("Unable to resolve host", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Could not reach VIGIL market proxy. Check your connection."
            else -> "Could not load token safety data right now."
        }
    }

    // ---- Two-Way Swap, Live 8s Auto-Refresh, Pre-Sign Safety & Post-Swap Receipt ----

    fun openBuySheet(explicitMint: String? = null) {
        val mint = explicitMint ?: _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress ?: return
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showBuySheet = true,
                swapIsBuy = true,
                buySolInput = "0.1",
                jupiterQuote = null,
                quoteError = null,
                quoteSecondsLeft = QUOTE_REFRESH_SECONDS,
                swapReceipt = null,
                swapProgressLabel = null,
                confirmHoneypotSwap = false,
            )
        }
        requestSwapQuote(mint, isBuy = true, amountStr = "0.1", slippageBps = _uiState.value.swapSlippageBps)
    }

    fun dismissBuySheet() {
        stopQuoteLoop()
        _uiState.update {
            it.copy(
                showBuySheet = false,
                isFetchingQuote = false,
                quoteError = null,
                swapReceipt = null,
                swapProgressLabel = null,
                confirmHoneypotSwap = false,
            )
        }
    }

    fun flipSwapDirection() {
        val mint = _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress ?: return
        val nextBuy = !_uiState.value.swapIsBuy
        HapticEngine.pulseTick(getApplication())
        val defaultInput = if (nextBuy) "0.1" else {
            val held = connectedTokenBalance(mint)
            if (held != null && held > 0.0) PriceFormatter.formatTokenQty(held * 0.5).replace(",", "") else "10"
        }
        _uiState.update {
            it.copy(
                swapIsBuy = nextBuy,
                buySolInput = defaultInput,
                jupiterQuote = null,
                quoteError = null,
            )
        }
        requestSwapQuote(mint, isBuy = nextBuy, amountStr = defaultInput, slippageBps = _uiState.value.swapSlippageBps)
    }

    fun setSwapSlippageBps(bps: Int) {
        val clean = bps.coerceIn(10, 1500)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(swapSlippageBps = clean) }
        val mint = _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress ?: return
        requestSwapQuote(mint, _uiState.value.swapIsBuy, _uiState.value.buySolInput, clean)
    }

    fun applySwapPercentagePreset(fraction: Double) {
        val state = _uiState.value
        val mint = state.tokenAudit?.tokenAddress ?: state.selectedPool?.tokenAddress ?: return
        HapticEngine.pulseTick(getApplication())
        val amountBd = if (state.swapIsBuy) {
            val avail = state.solBalanceCluster ?: 0.0
            if (avail <= 0.0) {
                showSnackbar("Connect a funded wallet or enter an amount manually")
                return
            }
            val spendable = (BigDecimal.valueOf(avail) - SolanaMath.FEE_BUFFER_SOL).max(BigDecimal.ZERO)
            spendable.multiply(BigDecimal.valueOf(fraction)).setScale(4, RoundingMode.DOWN)
        } else {
            val held = connectedTokenBalance(mint) ?: 0.0
            if (held <= 0.0) {
                showSnackbar("You don't hold this token in your connected wallet")
                return
            }
            BigDecimal.valueOf(held).multiply(BigDecimal.valueOf(fraction)).setScale(4, RoundingMode.DOWN)
        }
        val str = amountBd.stripTrailingZeros().toPlainString()
        updateBuySolAmount(if (amountBd > BigDecimal.ZERO) str else "0")
    }

    fun updateBuySolAmount(raw: String) {
        if (!raw.all { it.isDigit() || it == '.' } || raw.count { it == '.' } > 1 || raw.length > 12) return
        _uiState.update { it.copy(buySolInput = raw) }
        val mint = _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress ?: return
        requestSwapQuote(mint, _uiState.value.swapIsBuy, raw, _uiState.value.swapSlippageBps)
    }

    fun connectedTokenBalance(mint: String): Double? {
        return _uiState.value.ownWalletXray?.holdings
            ?.firstOrNull { it.mint.equals(mint, ignoreCase = true) }
            ?.balance
    }

    private fun stopQuoteLoop() {
        quoteJob?.cancel()
        quoteCountdownJob?.cancel()
    }

    private fun requestSwapQuote(tokenMint: String, isBuy: Boolean, amountStr: String, slippageBps: Int) {
        stopQuoteLoop()
        if (tokenMint == SOL_MINT) {
            _uiState.update {
                it.copy(
                    isFetchingQuote = false,
                    jupiterQuote = null,
                    quoteError = "Select an SPL token (such as JUP, BONK, or SKR) to swap with SOL.",
                )
            }
            return
        }
        val bd = SolanaMath.parsePositiveDecimal(amountStr)
        if (bd == null) {
            _uiState.update { it.copy(isFetchingQuote = false, jupiterQuote = null, quoteError = null) }
            return
        }
        val tokenDecimals = _uiState.value.tokenAudit?.security?.decimals ?: 6
        val inputMint = if (isBuy) SOL_MINT else tokenMint
        val outputMint = if (isBuy) tokenMint else SOL_MINT
        val rawAmt = if (isBuy) {
            SolanaMath.solToLamports(bd).coerceAtLeast(100_000L).toString()
        } else {
            SolanaMath.uiToRawUnits(bd, tokenDecimals).toString()
        }
        if (rawAmt == "0") return

        quoteJob = viewModelScope.launch {
            delay(220L)
            fetchSingleQuote(inputMint, outputMint, rawAmt, slippageBps)
            // Start 8-second live quote auto-refresh ticker while SwapSheet is open & idle
            quoteCountdownJob = viewModelScope.launch {
                while (isActive && _uiState.value.showBuySheet && _uiState.value.swapReceipt == null) {
                    for (sec in QUOTE_REFRESH_SECONDS downTo 1) {
                        _uiState.update { it.copy(quoteSecondsLeft = sec) }
                        delay(1_000L)
                        if (!_uiState.value.showBuySheet || _uiState.value.swapReceipt != null) return@launch
                    }
                    if (!_uiState.value.txInFlight && _uiState.value.isOnline) {
                        fetchSingleQuote(inputMint, outputMint, rawAmt, slippageBps)
                    }
                }
            }
        }
    }

    private suspend fun fetchSingleQuote(
        inputMint: String,
        outputMint: String,
        rawAmt: String,
        slippageBps: Int,
    ) {
        _uiState.update { it.copy(isFetchingQuote = true, quoteError = null) }
        runCatching {
            apiClient.fetchJupiterQuoteRaw(_uiState.value.proxyUrl, inputMint, outputMint, rawAmt, slippageBps)
        }.onSuccess { quote ->
            _uiState.update {
                it.copy(
                    jupiterQuote = quote,
                    isFetchingQuote = false,
                    quoteError = null,
                    quoteSecondsLeft = QUOTE_REFRESH_SECONDS,
                )
            }
        }.onFailure { err ->
            if (err is CancellationException) throw err
            _uiState.update {
                it.copy(
                    isFetchingQuote = false,
                    jupiterQuote = null,
                    quoteError = "No active Jupiter route for this amount (${err.message?.take(55)})",
                )
            }
        }
    }

    fun isCurrentTokenHighExitDanger(): Boolean {
        val sim = _uiState.value.tokenAudit?.roundTripSim
        val sec = _uiState.value.tokenAudit?.security
        return sim?.honeypotSuspected == true ||
            sim?.verdict == "HONEYPOT" ||
            (sim?.roundTripLossPct != null && sim.roundTripLossPct >= 25.0) ||
            sec?.isHoneypot?.equals("yes", ignoreCase = true) == true
    }

    fun requestExecuteSwap(host: ComponentActivity) {
        val state = _uiState.value
        if (state.txInFlight) return
        if (state.walletAddress == null) {
            connectWallet(host)
            return
        }
        val quote = state.jupiterQuote
        if (quote == null || state.isFetchingQuote) {
            showSnackbar("Wait for live quote to refresh")
            return
        }
        if (System.currentTimeMillis() - quote.fetchedAtMs > QUOTE_STALE_MS) {
            showSnackbar("Quote expired, refreshing now")
            val mint = state.tokenAudit?.tokenAddress ?: state.selectedPool?.tokenAddress ?: return
            requestSwapQuote(mint, state.swapIsBuy, state.buySolInput, state.swapSlippageBps)
            return
        }
        val bd = SolanaMath.parsePositiveDecimal(state.buySolInput)
        if (bd == null) {
            showSnackbar("Enter a valid positive amount", isError = true)
            return
        }
        if (state.swapIsBuy && !SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, bd)) {
            val avail = state.solBalanceCluster ?: 0.0
            showSnackbar(
                "Insufficient SOL (${String.format(Locale.US, "%.4f", avail)} SOL available, keep 0.005 SOL for gas)",
                isError = true,
            )
            return
        }
        // Risk-calibrated inverted-safety guard for suspected honeypot / >=25% exit loss
        if (state.swapIsBuy && isCurrentTokenHighExitDanger()) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.CRITICAL)
            _uiState.update { it.copy(confirmHoneypotSwap = true) }
            return
        }
        executeInAppBuy(host)
    }

    fun dismissHoneypotSwapDialog() {
        _uiState.update { it.copy(confirmHoneypotSwap = false) }
    }

    fun confirmHoneypotSwapOverride(host: ComponentActivity) {
        _uiState.update { it.copy(confirmHoneypotSwap = false) }
        executeInAppBuy(host)
    }

    fun executeInAppBuy(host: ComponentActivity) = host.lifecycleScope.launch {
        val state = _uiState.value
        if (state.txInFlight) return@launch
        val wallet = state.walletAddress ?: return@launch
        val quote = state.jupiterQuote ?: return@launch
        val symbol = state.tokenAudit?.symbol ?: state.selectedPool?.symbol ?: "TOKEN"
        val riskLevel = state.tokenAudit?.riskLevel ?: state.selectedPool?.riskLevel ?: RiskLevel.LOW
        val tokenDecimals = state.tokenAudit?.security?.decimals ?: 6
        val isBuy = state.swapIsBuy

        quoteCountdownJob?.cancel()
        _uiState.update {
            it.copy(
                txInFlight = true,
                isWalletBusy = true,
                swapProgressLabel = "Building Jupiter transaction...",
            )
        }
        try {
            val isMainnet = state.solanaCluster == "mainnet"
            val txBytes: ByteArray = if (isMainnet) {
                val built = apiClient.buildJupiterSwapTx(state.proxyUrl, quote.rawQuoteJson, wallet)
                Base64.decode(built.swapTransactionBase64, Base64.DEFAULT)
            } else {
                val blockhash = rpcClient.getLatestBlockhash(SolanaRpcClient.DEVNET_RPC)
                val side = if (isBuy) "BUY" else "SELL"
                val memo = "VIGIL:$side|${state.buySolInput}|$symbol|OUT:${quote.outAmountRaw}|RISK:$riskLevel"
                SolanaRpcClient.buildMemoTransaction(wallet, blockhash, memo)
            }

            _uiState.update { it.copy(swapProgressLabel = "Approve in your wallet...") }
            val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseConfirm(getApplication())

            val outHuman = if (isBuy) {
                val uiOut = SolanaMath.rawUnitsToUi(quote.outAmountRaw, tokenDecimals)
                "${PriceFormatter.formatTokenQty(uiOut.toDouble())} $symbol"
            } else {
                val uiOut = SolanaMath.lamportsToSol(quote.outAmountRaw.toLongOrNull() ?: 0L)
                "${PriceFormatter.formatTokenQty(uiOut.toDouble())} SOL"
            }
            val inHuman = if (isBuy) "${state.buySolInput} SOL" else "${state.buySolInput} $symbol"
            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
            val routeText = quote.routeLabels.take(2).joinToString(" -> ").ifBlank { "Jupiter" }

            // Show dedicated Post-Swap Receipt immediately while polling on-chain confirmation
            val pendingReceipt = SwapReceiptState(
                isBuy = isBuy,
                inputLabel = inHuman,
                outputLabel = outHuman,
                rateSummary = "Route: $routeText",
                feeSummary = "~0.000005 SOL network fee",
                cluster = if (isMainnet) "Mainnet" else "Devnet",
                signatureBase58 = sigBase58,
                explorerUrl = solscanUrl,
                status = "Confirming on Solana...",
                isConfirmed = false,
            )
            _uiState.update {
                it.copy(
                    swapReceipt = pendingReceipt,
                    swapProgressLabel = null,
                    txInFlight = false,
                    isWalletBusy = false,
                )
            }

            // Persist receipt immediately so it survives even if user closes app during confirmation
            val activityId = "tx_${System.currentTimeMillis()}"
            val initialActivity = ActivityReceipt(
                id = activityId,
                type = if (isMainnet) "SWAP" else "ORDER",
                title = if (isBuy) "Swapped SOL -> $symbol" else "Swapped $symbol -> SOL",
                subtitle = if (isMainnet) "Jupiter ($routeText)" else "Devnet quote signed",
                amountSummary = "$inHuman -> $outHuman",
                feeSummary = "~0.000005 SOL",
                signatureBase58 = sigBase58,
                explorerUrl = solscanUrl,
                cluster = state.solanaCluster,
                status = "Submitted",
                timestampMs = System.currentTimeMillis(),
            )
            prependActivityReceipt(initialActivity)

            // Poll real on-chain confirmation status
            val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
            val conf = rpcClient.pollSignatureConfirmation(sigBase58, rpcUrl, timeoutMs = 28_000L)
            val finalStatus = when (conf) {
                SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
            }
            _uiState.update { s ->
                val updatedReceipt = s.swapReceipt?.takeIf { it.signatureBase58 == sigBase58 }?.copy(
                    status = finalStatus,
                    isConfirmed = conf == SolanaRpcClient.TxConfirmation.CONFIRMED,
                )
                s.copy(swapReceipt = updatedReceipt ?: s.swapReceipt)
            }
            updateActivityReceiptStatus(activityId, finalStatus)
            refreshWalletState(wallet)
            scanOwnWalletProtection(wallet)
            loadOwnWalletHistory(loadMore = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            showSnackbar(
                if (state.solanaCluster == "mainnet") "Swap failed: check SOL balance or liquidity"
                else "Devnet tx failed: request test SOL in Settings",
                isError = true,
            )
        } finally {
            _uiState.update { it.copy(txInFlight = false, isWalletBusy = false, swapProgressLabel = null) }
        }
    }

    private suspend fun signAndSendWithAuthRecovery(
        host: ComponentActivity,
        txBytes: ByteArray,
    ): ByteArray {
        val hadWallet = _uiState.value.walletAddress != null
        val startedAt = System.currentTimeMillis()
        return try {
            seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
        } catch (e: SeekerConnectException) {
            val isStaleAuth = hadWallet &&
                e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED &&
                (System.currentTimeMillis() - startedAt) < 1_800L
            if (isStaleAuth) {
                // Phantom silently rejected an expired auth_token; SeekerConnect cleared it,
                // so retry once cleanly to open a fresh approval prompt instead of disconnecting.
                seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
            } else {
                throw e
            }
        }
    }

    private fun handleSeekerException(e: SeekerConnectException, isTransaction: Boolean) {
        val codeName = e.code.toString().uppercase(Locale.US)
        when {
            codeName.contains("CANCEL") -> {
                // Per Seeker Connect spec: CANCELLED is normal user intent, stays silent.
            }
            codeName.contains("SESSION_CLOSED") && isTransaction -> {
                showSnackbar("Wallet closed early. Check Solscan before retrying.")
            }
            codeName.contains("NO_WALLET") -> {
                showSnackbar("Install Phantom, Solflare, or Seed Vault wallet to sign", isError = true)
            }
            codeName.contains("DECLINED") -> {
                showSnackbar("Request declined in wallet")
            }
            else -> {
                showSnackbar("Wallet interaction did not complete ($codeName)", isError = true)
            }
        }
    }

    private fun prependActivityReceipt(receipt: ActivityReceipt) {
        val next = (listOf(receipt) + _uiState.value.activityReceipts).take(30)
        store.saveActivityReceipts(next)
        _uiState.update { it.copy(activityReceipts = next) }
    }

    private fun updateActivityReceiptStatus(id: String, newStatus: String) {
        val next = _uiState.value.activityReceipts.map {
            if (it.id == id) it.copy(status = newStatus) else it
        }
        store.saveActivityReceipts(next)
        _uiState.update { it.copy(activityReceipts = next) }
    }

    // ---- Optical Scan, Solana Pay URI & Fresh .skr Resolution ----

    fun handleScannedInput(rawText: String) {
        val parsed = SolanaInputParser.parse(rawText)
        when (parsed) {
            is ParsedSolanaTarget.SolanaPayUri -> {
                HapticEngine.pulseApertureLock(getApplication())
                val solPrice = _uiState.value.market.solPriceUsd.takeIf { it > 0 } ?: 60.0
                val amtSol = parsed.amountSol ?: 0.05
                val draft = SolanaPayDraft(
                    recipientAddress = parsed.recipient,
                    recipientDomain = if (parsed.recipient.endsWith(".skr", ignoreCase = true)) parsed.recipient else null,
                    fiatCurrency = "USD",
                    fiatAmount = amtSol * solPrice,
                    tokenSymbol = "SOL",
                    tokenAmount = amtSol,
                    label = parsed.label ?: "Solana Pay Request",
                    memo = parsed.memo.orEmpty(),
                )
                if (parsed.recipient.endsWith(".skr", ignoreCase = true)) {
                    resolveSkrAndPreparePay(parsed.recipient, draft)
                } else {
                    if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
                    _uiState.update {
                        it.copy(
                            showPaySheet = true,
                            showReceiveSheet = false,
                            activePayDraft = draft,
                        )
                    }
                }
            }

            is ParsedSolanaTarget.SkrDomain -> {
                HapticEngine.pulseApertureLock(getApplication())
                _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = parsed.domain) }
                scanWalletXray(parsed.domain)
            }

            is ParsedSolanaTarget.Address -> {
                HapticEngine.pulseApertureLock(getApplication())
                openTokenAudit(parsed.base58, fromScan = true)
            }

            null -> {
                showSnackbar("Not a valid Solana token, .skr name, or Pay QR", isError = true)
            }
        }
    }

    fun resolveSkrAndPreparePay(domain: String, baseDraft: SolanaPayDraft) {
        viewModelScope.launch {
            _uiState.update { it.copy(isResolvingSkr = true, skrLookupFeedback = "Looking up $domain...") }
            runCatching { apiClient.resolveSkrForward(_uiState.value.proxyUrl, domain) }
                .onSuccess { res ->
                    if (res.address != null) {
                        HapticEngine.pulseTick(getApplication())
                        if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
                        _uiState.update {
                            it.copy(
                                isResolvingSkr = false,
                                showPaySheet = true,
                                showReceiveSheet = false,
                                skrLookupFeedback = "Resolved to ${PriceFormatter.shortAddress(res.address, 6, 6)}",
                                activePayDraft = baseDraft.copy(
                                    recipientAddress = res.address,
                                    recipientDomain = res.domain,
                                ),
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                isResolvingSkr = false,
                                skrLookupFeedback = "${res.domain} is not registered on Solana Mainnet",
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isResolvingSkr = false, skrLookupFeedback = "Lookup failed: ${err.message?.take(48)}")
                    }
                }
        }
    }

    fun openPaySheet() {
        HapticEngine.pulseTick(getApplication())
        if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
        _uiState.update { it.copy(showPaySheet = true, showReceiveSheet = false) }
    }

    fun dismissPaySheet() {
        _uiState.update { it.copy(showPaySheet = false, activePayDraft = null, skrLookupFeedback = null) }
    }

    fun openReceiveSheet() {
        HapticEngine.pulseTick(getApplication())
        if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
        _uiState.update { it.copy(showReceiveSheet = true, showPaySheet = false) }
    }

    fun dismissReceiveSheet() {
        _uiState.update { it.copy(showReceiveSheet = false) }
    }

    fun openWalletInspectorSheet() {
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showWalletInspectorSheet = true,
                showPaySheet = false,
                showReceiveSheet = false,
            )
        }
    }

    fun dismissWalletInspectorSheet() {
        _uiState.update { it.copy(showWalletInspectorSheet = false) }
    }

    fun clearPaymentDraft() {
        _uiState.update { it.copy(activePayDraft = null, skrLookupFeedback = null) }
    }

    fun openScannedAddressInWalletCheck(address: String) {
        dismissAuditSheet()
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = address) }
        scanWalletXray(address)
    }

    fun openScannedAddressInPay(address: String) {
        dismissAuditSheet()
        HapticEngine.pulseTick(getApplication())
        val solPrice = _uiState.value.market.solPriceUsd.takeIf { it > 0 } ?: 60.0
        val defaultSol = 0.05
        if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
        _uiState.update {
            it.copy(
                showPaySheet = true,
                showReceiveSheet = false,
                showWalletInspectorSheet = false,
                activePayDraft = SolanaPayDraft(
                    recipientAddress = address,
                    recipientDomain = null,
                    fiatCurrency = "USD",
                    fiatAmount = defaultSol * solPrice,
                    tokenSymbol = "SOL",
                    tokenAmount = defaultSol,
                    label = "Solana Transfer",
                    memo = "",
                ),
            )
        }
    }

    fun executeSolanaPayment(
        host: ComponentActivity,
        recipientInput: String,
        solAmount: Double,
        memoNote: String,
    ) = host.lifecycleScope.launch {
        val state = _uiState.value
        if (state.txInFlight) return@launch
        val sender = state.walletAddress
        if (sender == null) {
            showSnackbar("Connect your wallet first to send SOL", isError = true)
            connectWallet(host)
            return@launch
        }
        val bdAmount = BigDecimal.valueOf(solAmount)
        if (bdAmount <= BigDecimal.ZERO) {
            showSnackbar("Enter a positive amount to send", isError = true)
            return@launch
        }
        if (SolanaMath.isBelowRentExempt(bdAmount)) {
            showSnackbar("Minimum transfer is 0.00089 SOL (Solana rent-exempt floor)", isError = true)
            return@launch
        }
        if (!SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, bdAmount)) {
            showSnackbar("Insufficient SOL balance (keep 0.005 SOL for network fee)", isError = true)
            return@launch
        }

        _uiState.update { it.copy(txInFlight = true, isWalletBusy = true) }
        try {
            // Fresh .skr resolution on EVERY Send (never trust cached domain -> address mapping!)
            val trimmed = recipientInput.trim()
            val resolvedRecipient = if (trimmed.endsWith(".skr", ignoreCase = true)) {
                val fresh = apiClient.resolveSkrForward(state.proxyUrl, trimmed)
                fresh.address ?: run {
                    showSnackbar("$trimmed could not be resolved on-chain", isError = true)
                    return@launch
                }
            } else {
                trimmed
            }

            if (!SolanaMath.isValidBase58Address(resolvedRecipient)) {
                showSnackbar("Enter a valid Solana wallet address or .skr name", isError = true)
                return@launch
            }
            if (resolvedRecipient.equals(sender, ignoreCase = false)) {
                showSnackbar("Cannot send SOL to your own connected wallet address", isError = true)
                return@launch
            }

            val lamports = SolanaMath.solToLamports(bdAmount)
            val isMainnet = state.solanaCluster == "mainnet"
            val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
            val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
            val txBytes = SolanaRpcClient.buildSolTransferWithMemoTransaction(
                feePayerBase58 = sender,
                recipientBase58 = resolvedRecipient,
                lamports = lamports,
                recentBlockhashBase58 = blockhash,
                memoText = memoNote.ifBlank { "VIGIL Seeker Pay" },
            )
            val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseConfirm(getApplication())

            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
            val recipientLabel = if (trimmed.endsWith(".skr", ignoreCase = true)) trimmed
            else PriceFormatter.shortAddress(resolvedRecipient, 6, 4)

            val activityId = "pay_${System.currentTimeMillis()}"
            prependActivityReceipt(
                ActivityReceipt(
                    id = activityId,
                    type = "PAY",
                    title = "Sent SOL to $recipientLabel",
                    subtitle = memoNote.ifBlank { "Solana Pay Transfer" },
                    amountSummary = "-${PriceFormatter.formatTokenQty(solAmount)} SOL",
                    feeSummary = "~0.000005 SOL",
                    signatureBase58 = sigBase58,
                    explorerUrl = solscanUrl,
                    cluster = state.solanaCluster,
                    status = "Submitted",
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            _uiState.update { it.copy(activePayDraft = null, showPaySheet = false) }
            showSnackbar("Sent ${PriceFormatter.formatTokenQty(solAmount)} SOL to $recipientLabel")

            val conf = rpcClient.pollSignatureConfirmation(sigBase58, rpcUrl, timeoutMs = 25_000L)
            if (conf == SolanaRpcClient.TxConfirmation.CONFIRMED) {
                updateActivityReceiptStatus(activityId, "Confirmed")
            }
            refreshWalletState(sender)
            loadOwnWalletHistory(loadMore = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            showSnackbar("Transfer failed: check SOL balance", isError = true)
        } finally {
            _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
        }
    }

    // ---- Connected Wallet Auto-Scan & External Wallet Lookup ----

    fun scanOwnWalletProtection(address: String = _uiState.value.walletAddress.orEmpty()) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        viewModelScope.launch {
            _uiState.update { it.copy(isScanningOwnWallet = true, ownWalletError = null) }
            runCatching { apiClient.scanWalletXray(_uiState.value.proxyUrl, clean, _uiState.value.solanaCluster) }
                .onSuccess { res ->
                    _uiState.update { it.copy(ownWalletXray = res, isScanningOwnWallet = false, ownWalletError = null) }
                    syncSubscribedMints()
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isScanningOwnWallet = false,
                            ownWalletError = "Could not scan wallet holdings right now",
                        )
                    }
                }
        }
    }

    fun inspectSampleWhaleWallet() {
        _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = SAMPLE_WHALE_WALLET) }
        scanWalletXray(SAMPLE_WHALE_WALLET)
    }

    fun updateXrayInput(address: String) {
        _uiState.update { it.copy(xrayInputAddress = address, xrayError = null) }
    }

    fun scanWalletXray(input: String = _uiState.value.xrayInputAddress) {
        val clean = input.trim()
        if (clean.isEmpty()) {
            _uiState.update { it.copy(xrayError = "Enter a Solana wallet address or .skr domain") }
            return
        }
        viewModelScope.launch {
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(isScanningXray = true, xrayError = null) }

            val resolvedAddr = if (clean.lowercase().endsWith(".skr")) {
                val res = runCatching { apiClient.resolveSkrForward(_uiState.value.proxyUrl, clean) }.getOrNull()
                if (res?.address == null) {
                    _uiState.update {
                        it.copy(isScanningXray = false, xrayError = "$clean is not registered on Solana Mainnet")
                    }
                    return@launch
                }
                res.address
            } else {
                clean
            }

            if (!SolanaMath.isValidBase58Address(resolvedAddr)) {
                _uiState.update {
                    it.copy(isScanningXray = false, xrayError = "Invalid Solana address or .skr name")
                }
                return@launch
            }

            runCatching { apiClient.scanWalletXray(_uiState.value.proxyUrl, resolvedAddr, "mainnet") }
                .onSuccess { res ->
                    HapticEngine.pulseForRisk(
                        getApplication(),
                        if (res.highRiskCount > 0) RiskLevel.HIGH else RiskLevel.LOW,
                    )
                    _uiState.update { it.copy(walletXray = res, isScanningXray = false, xrayError = null) }
                    loadExternalWalletHistory(address = resolvedAddr, loadMore = false)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isScanningXray = false, xrayError = "Wallet check failed: ${err.message?.take(60)}")
                    }
                }
        }
    }

    private fun buildKnownTokenMetaMap(): Map<String, Triple<String, Double, String?>> {
        val state = _uiState.value
        val map = HashMap<String, Triple<String, Double, String?>>()
        state.feedStates.values.forEach { tab ->
            tab.items.forEach { p ->
                if (p.tokenAddress.isNotBlank()) {
                    map[p.tokenAddress] = Triple(p.symbol.uppercase(), p.priceUsd, p.imageUrl)
                }
            }
            tab.stocks.forEach { s ->
                val m = s.tokenAddress
                if (!m.isNullOrBlank()) {
                    map[m] = Triple(s.symbol.uppercase(), s.priceUsd, s.imageUrl)
                }
            }
        }
        state.ownWalletXray?.holdings?.forEach { h ->
            if (h.mint.isNotBlank()) {
                map[h.mint] = Triple(h.symbol.uppercase(), h.priceUsd, h.imageUrl)
            }
        }
        state.walletXray?.holdings?.forEach { h ->
            if (h.mint.isNotBlank()) {
                map[h.mint] = Triple(h.symbol.uppercase(), h.priceUsd, h.imageUrl)
            }
        }
        return map
    }

    private suspend fun fetchMergedArchivalHistoryPage(
        address: String,
        network: String,
        limit: Int,
        before: String?,
    ): com.vigilseeker.app.data.WalletHistoryPage = coroutineScope {
        val state = _uiState.value
        val solPrice = livePrices.value[SOL_MINT]?.priceUsd ?: state.market.solPriceUsd
        val knownTokens = buildKnownTokenMetaMap()

        // Run archival device-IP Solana RPC + Mainnet CoinGecko Analyst enrichment in parallel!
        val archivalDeferred = async {
            runCatching {
                rpcClient.fetchArchivalWalletHistory(
                    address = address,
                    network = network,
                    limit = limit,
                    before = before,
                    solPriceUsd = solPrice,
                    solImageUrl = state.market.solImageUrl,
                    knownTokens = knownTokens,
                )
            }.getOrNull()
        }
        val proxyDeferred = if (network == "mainnet" && before == null) {
            async {
                runCatching {
                    apiClient.fetchWalletHistory(
                        proxyBaseUrl = state.proxyUrl,
                        address = address,
                        network = network,
                        limit = limit,
                        before = before,
                    )
                }.getOrNull()
            }
        } else {
            null
        }

        val archivalRes = archivalDeferred.await()
        val proxyRes = proxyDeferred?.await() ?: if (archivalRes == null) {
            runCatching {
                apiClient.fetchWalletHistory(
                    proxyBaseUrl = state.proxyUrl,
                    address = address,
                    network = network,
                    limit = limit,
                    before = before,
                )
            }.getOrNull()
        } else {
            null
        }

        if (archivalRes == null && proxyRes == null) {
            throw IllegalStateException("Could not load wallet transactions")
        }
        if (archivalRes == null) return@coroutineScope proxyRes!!
        if (proxyRes == null) return@coroutineScope archivalRes

        // Merge rich CoinGecko Analyst swap/transfer metadata onto archival RPC items + include ATA transfers
        val cgBySig = proxyRes.items.associateBy { it.signature }
        val mergedItems = ArrayList<WalletHistoryItem>(archivalRes.items.size + proxyRes.items.size)
        val seen = HashSet<String>()
        archivalRes.items.forEach { rpcItem ->
            seen.add(rpcItem.signature)
            val rich = cgBySig[rpcItem.signature]
            if (rich != null && rich.kind != com.vigilseeker.app.data.WalletTxKind.CONTRACT) {
                mergedItems += rich.copy(
                    status = if (rpcItem.status == "Failed") "Failed" else rich.status,
                    feeSol = if (rpcItem.feeSol > 0.0) rpcItem.feeSol else rich.feeSol,
                    memo = rpcItem.memo ?: rich.memo,
                )
            } else {
                mergedItems += rpcItem
            }
        }
        // Append any CoinGecko-indexed incoming ATA transfers newer than the oldest archival item on page 1
        val oldestArchivalMs = archivalRes.items.minOfOrNull { it.blockTimeMs } ?: 0L
        proxyRes.items.forEach { cgItem ->
            if (cgItem.kind != com.vigilseeker.app.data.WalletTxKind.CONTRACT &&
                cgItem.blockTimeMs >= oldestArchivalMs &&
                seen.add(cgItem.signature)
            ) {
                mergedItems += cgItem
            }
        }
        mergedItems.sortByDescending { it.blockTimeMs }

        com.vigilseeker.app.data.WalletHistoryPage(
            address = archivalRes.address,
            network = archivalRes.network,
            items = mergedItems,
            nextBefore = archivalRes.nextBefore ?: proxyRes.nextBefore,
            hasMore = archivalRes.hasMore || proxyRes.hasMore,
        )
    }

    fun loadOwnWalletHistory(
        address: String = _uiState.value.walletAddress.orEmpty(),
        loadMore: Boolean = false,
    ) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val current = _uiState.value
        if (loadMore && (current.isLoadingMoreOwnHistory || !current.ownHistoryHasMore || current.ownHistoryNextBefore.isNullOrBlank())) {
            return
        }
        val beforeCursor = if (loadMore) current.ownHistoryNextBefore else null
        viewModelScope.launch {
            _uiState.update {
                if (loadMore) it.copy(isLoadingMoreOwnHistory = true, ownHistoryError = null)
                else it.copy(isLoadingOwnHistory = true, ownHistoryError = null)
            }
            runCatching {
                fetchMergedArchivalHistoryPage(
                    address = clean,
                    network = _uiState.value.solanaCluster,
                    limit = 20,
                    before = beforeCursor,
                )
            }.onSuccess { page ->
                _uiState.update { state ->
                    val merged = if (loadMore) {
                        val seen = state.ownWalletHistory.map { it.signature }.toHashSet()
                        state.ownWalletHistory + page.items.filter { seen.add(it.signature) }
                    } else {
                        page.items
                    }
                    state.copy(
                        ownWalletHistory = merged,
                        ownHistoryNextBefore = page.nextBefore,
                        ownHistoryHasMore = page.hasMore,
                        isLoadingOwnHistory = false,
                        isLoadingMoreOwnHistory = false,
                        ownHistoryError = null,
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        isLoadingOwnHistory = false,
                        isLoadingMoreOwnHistory = false,
                        ownHistoryError = "Could not load on-chain history right now",
                    )
                }
            }
        }
    }

    fun loadExternalWalletHistory(
        address: String = _uiState.value.walletXray?.address.orEmpty(),
        loadMore: Boolean = false,
    ) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val current = _uiState.value
        if (loadMore && (current.isLoadingMoreExternalHistory || !current.externalHistoryHasMore || current.externalHistoryNextBefore.isNullOrBlank())) {
            return
        }
        val beforeCursor = if (loadMore) current.externalHistoryNextBefore else null
        viewModelScope.launch {
            _uiState.update {
                if (loadMore) it.copy(isLoadingMoreExternalHistory = true, externalHistoryError = null)
                else it.copy(isLoadingExternalHistory = true, externalHistoryError = null, externalWalletHistory = emptyList())
            }
            runCatching {
                fetchMergedArchivalHistoryPage(
                    address = clean,
                    network = "mainnet",
                    limit = 20,
                    before = beforeCursor,
                )
            }.onSuccess { page ->
                _uiState.update { state ->
                    val merged = if (loadMore) {
                        val seen = state.externalWalletHistory.map { it.signature }.toHashSet()
                        state.externalWalletHistory + page.items.filter { seen.add(it.signature) }
                    } else {
                        page.items
                    }
                    state.copy(
                        externalWalletHistory = merged,
                        externalHistoryNextBefore = page.nextBefore,
                        externalHistoryHasMore = page.hasMore,
                        isLoadingExternalHistory = false,
                        isLoadingMoreExternalHistory = false,
                        externalHistoryError = null,
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        isLoadingExternalHistory = false,
                        isLoadingMoreExternalHistory = false,
                        externalHistoryError = "Could not load wallet transactions",
                    )
                }
            }
        }
    }

    // ---- Seeker Connect Wallet & On-Chain SGT ----

    fun connectWallet(host: ComponentActivity) = host.lifecycleScope.launch {
        refreshWalletAvailability()
        _uiState.update { it.copy(isWalletBusy = true) }
        try {
            seekerConnect.connect(host)
            HapticEngine.pulseTick(getApplication())
            showSnackbar("Wallet connected")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = false)
        } catch (e: Exception) {
            showSnackbar("Could not connect wallet", isError = true)
        } finally {
            _uiState.update { it.copy(isWalletBusy = false) }
        }
    }

    fun requestDisconnectWallet() {
        _uiState.update { it.copy(confirmDisconnectWallet = true) }
    }

    fun dismissDisconnectWalletDialog() {
        _uiState.update { it.copy(confirmDisconnectWallet = false) }
    }

    fun confirmDisconnectWalletNow() = viewModelScope.launch {
        stickyWalletAddress = null
        _uiState.update { it.copy(confirmDisconnectWallet = false, isWalletBusy = true) }
        runCatching { seekerConnect.disconnect() }
        _uiState.update {
            it.copy(
                isWalletBusy = false,
                walletAddress = null,
                walletSkrDomain = null,
                solBalanceCluster = null,
                ownWalletXray = null,
                ownWalletError = null,
                ownWalletHistory = emptyList(),
                ownHistoryNextBefore = null,
                ownHistoryHasMore = false,
                ownHistoryError = null,
                airdropStatusMessage = null,
                airdropStatusIsError = false,
                sgt = it.sgt.copy(address = "", hasOnChainSgt = false, sgtMint = null),
            )
        }
        showSnackbar("Wallet disconnected")
    }

    fun refreshWalletState(address: String = _uiState.value.walletAddress.orEmpty()) {
        if (address.isBlank()) return
        loadOwnWalletHistory(address = address, loadMore = false)
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingSgt = true) }
            val rpcUrl = if (_uiState.value.solanaCluster == "mainnet") {
                SolanaRpcClient.MAINNET_RPC
            } else {
                SolanaRpcClient.DEVNET_RPC
            }
            val solBal = runCatching { rpcClient.getSolBalance(address, rpcUrl) }.getOrNull()
            val (hasSgt, sgtMint) = rpcClient.checkOnChainSgt(address, SolanaRpcClient.MAINNET_RPC)
            val skrDomain = runCatching {
                apiClient.resolveSkrReverse(_uiState.value.proxyUrl, address)
            }.getOrNull()
            _uiState.update { state ->
                state.copy(
                    solBalanceCluster = solBal ?: state.solBalanceCluster,
                    walletSkrDomain = skrDomain,
                    isCheckingSgt = false,
                    sgt = state.sgt.copy(
                        address = address,
                        hasOnChainSgt = hasSgt,
                        sgtMint = sgtMint,
                        previewModeEnabled = false,
                    ),
                )
            }
        }
    }

    fun requestDevnetAirdrop() {
        if (_uiState.value.isRequestingAirdrop) return
        val address = _uiState.value.walletAddress
        if (address == null) {
            _uiState.update {
                it.copy(
                    airdropStatusMessage = "Connect your wallet first to receive Devnet SOL.",
                    airdropStatusIsError = true,
                )
            }
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isRequestingAirdrop = true,
                    airdropStatusMessage = "Requesting 1 SOL from Solana Devnet...",
                    airdropStatusIsError = false,
                )
            }
            runCatching { rpcClient.requestDevnetAirdrop(address) }
                .onSuccess {
                    HapticEngine.pulseConfirm(getApplication())
                    _uiState.update {
                        it.copy(
                            isRequestingAirdrop = false,
                            airdropStatusMessage = "1 SOL requested on Devnet. Updating balance...",
                            airdropStatusIsError = false,
                        )
                    }
                    delay(1_800L)
                    refreshWalletState(address)
                    scanOwnWalletProtection(address)
                    loadOwnWalletHistory(address = address, loadMore = false)
                }
                .onFailure {
                    _uiState.update {
                        it.copy(
                            isRequestingAirdrop = false,
                            airdropStatusMessage = "Solana public Devnet faucet is rate limited right now. Use the official web faucet below.",
                            airdropStatusIsError = true,
                        )
                    }
                }
        }
    }

    fun signSeekerPassVerification(host: ComponentActivity) = host.lifecycleScope.launch {
        val address = _uiState.value.walletAddress
        if (address == null) {
            connectWallet(host)
            return@launch
        }
        _uiState.update { it.copy(isWalletBusy = true) }
        val now = java.time.Instant.now()
        val cluster = _uiState.value.solanaCluster
        val siwsPayload = SeekerSignInPayload(
            domain = "vigil-coingecko-proxy.mnajwananhardej.workers.dev",
            address = address,
            statement = "Verify wallet ownership for VIGIL Seeker Pass",
            uri = VigilApiClient.DEFAULT_PROXY_URL,
            version = "1",
            chainId = if (cluster == "mainnet") "solana:mainnet" else "solana:devnet",
            nonce = java.util.UUID.randomUUID().toString().replace("-", "").take(16),
            issuedAt = now.toString(),
            expirationTime = now.plusSeconds(300L).toString(),
        )
        try {
            val result = seekerConnect.signIn(host, siwsPayload)
            val sigBase58 = Base58.encodeToString(result.signature)
            HapticEngine.pulseConfirm(getApplication())
            prependActivityReceipt(
                ActivityReceipt(
                    id = "pass_${System.currentTimeMillis()}",
                    type = "PASS_VERIFY",
                    title = "Verified Seeker Pass ownership",
                    subtitle = _uiState.value.walletSkrDomain ?: PriceFormatter.shortAddress(result.address, 6, 4),
                    amountSummary = "Sign-In With Solana verified",
                    feeSummary = "0 SOL",
                    signatureBase58 = sigBase58,
                    explorerUrl = null,
                    cluster = cluster,
                    status = "Signed",
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            showSnackbar("Wallet ownership verified with Sign-In With Solana")
            refreshWalletState(result.address)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = false)
        } catch (e: Exception) {
            showSnackbar("Verification failed", isError = true)
        } finally {
            _uiState.update { it.copy(isWalletBusy = false) }
        }
    }

    // ---- Native Android Home Widget Pinning with Confirmation Callback ----

    fun requestPinHomeWidget(): Boolean {
        val ctx = getApplication<Application>()
        val mgr = AppWidgetManager.getInstance(ctx)
        val provider = ComponentName(ctx, VigilHomeWidgetProvider::class.java)
        HapticEngine.pulseTick(ctx)
        if (mgr.isRequestPinAppWidgetSupported) {
            val callbackIntent = Intent(ctx, VigilHomeWidgetProvider::class.java).apply {
                action = VigilHomeWidgetProvider.ACTION_WIDGET_PINNED
            }
            val successCallback = PendingIntent.getBroadcast(
                ctx,
                4041,
                callbackIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val requested = runCatching { mgr.requestPinAppWidget(provider, null, successCallback) }
                .getOrDefault(false)
            if (requested) {
                showSnackbar("Tap Add to place the widget on your home screen")
            } else {
                showSnackbar("Auto-pin blocked by launcher. Follow the guide below.")
            }
            return requested
        }
        showSnackbar("Add VIGIL from your Android Widgets picker")
        return false
    }

    // ---- Set / Edit Alert Sheet & Full Guard Alert Lifecycle ----

    fun openNewAlertSheet(preset: AlertTokenPreset? = null) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showSetAlertSheet = true,
                alertSheetEditTarget = null,
                alertSheetPresetToken = preset,
                alertSearchResults = emptyList(),
            )
        }
    }

    fun openEditAlertSheet(alert: GuardAlert) {
        HapticEngine.pulseTick(getApplication())
        val tickPrice = livePrices.value[alert.tokenAddress]?.priceUsd
            ?: findKnownPriceForMint(alert.tokenAddress)
            ?: alert.lastValue
        val preset = AlertTokenPreset(
            symbol = alert.symbol,
            name = alert.symbol,
            tokenAddress = alert.tokenAddress,
            currentPriceUsd = tickPrice,
            liquidityUsd = alert.baselineLiquidityUsd,
            imageUrl = alert.imageUrl,
        )
        _uiState.update {
            it.copy(
                showSetAlertSheet = true,
                alertSheetEditTarget = alert,
                alertSheetPresetToken = preset,
                alertSearchResults = emptyList(),
            )
        }
    }

    fun dismissSetAlertSheet() {
        alertSearchJob?.cancel()
        _uiState.update {
            it.copy(
                showSetAlertSheet = false,
                alertSheetEditTarget = null,
                alertSheetPresetToken = null,
                alertSearchResults = emptyList(),
                isSearchingAlertTokens = false,
            )
        }
    }

    fun searchTokensForAlert(query: String) {
        alertSearchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            _uiState.update { it.copy(alertSearchResults = emptyList(), isSearchingAlertTokens = false) }
            return
        }
        alertSearchJob = viewModelScope.launch {
            delay(280L)
            _uiState.update { it.copy(isSearchingAlertTokens = true) }
            runCatching { apiClient.searchPools(_uiState.value.proxyUrl, q) }
                .onSuccess { pools ->
                    _uiState.update { it.copy(alertSearchResults = pools.take(12), isSearchingAlertTokens = false) }
                }
                .onFailure {
                    _uiState.update { it.copy(isSearchingAlertTokens = false) }
                }
        }
    }

    fun saveGuardAlert(
        editId: String?,
        symbol: String,
        tokenAddress: String,
        condition: GuardCondition,
        threshold: Double,
        repeat: Boolean,
        baselineLiquidityUsd: Double,
        imageUrl: String?,
    ) {
        val maxSlots = if (_uiState.value.sgt.isGuardianUnlocked) 16 else 10
        val cleanSymbol = symbol.trim().uppercase(Locale.US)
        val current = _uiState.value.alerts
        if (editId == null && current.size >= maxSlots) {
            showSnackbar("Alert limit reached ($maxSlots active alerts)", isError = true)
            return
        }
        val targetId = editId ?: "guard_${System.currentTimeMillis()}"
        val alert = GuardAlert(
            id = targetId,
            symbol = cleanSymbol,
            tokenAddress = tokenAddress.trim(),
            condition = condition,
            threshold = threshold,
            active = true,
            triggered = false,
            lastValue = livePrices.value[tokenAddress]?.priceUsd ?: findKnownPriceForMint(tokenAddress) ?: 0.0,
            repeat = repeat,
            baselineLiquidityUsd = baselineLiquidityUsd,
            imageUrl = imageUrl,
            createdAtMs = System.currentTimeMillis(),
        )
        val updated = if (editId != null) {
            current.map { if (it.id == editId) alert else it }
        } else {
            listOf(alert) + current
        }
        store.saveAlerts(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                alerts = updated,
                showSetAlertSheet = false,
                alertSheetEditTarget = null,
                alertSheetPresetToken = null,
            )
        }
        syncSubscribedMints()
        showSnackbar(if (editId != null) "Updated $cleanSymbol alert" else "Alert set for $cleanSymbol")
    }

    fun toggleGuardAlert(id: String) {
        var turnedOn = false
        var sym = ""
        val updated = _uiState.value.alerts.map {
            if (it.id == id) {
                turnedOn = !it.active
                sym = it.symbol
                it.copy(active = turnedOn, triggered = false)
            } else it
        }
        store.saveAlerts(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(alerts = updated) }
        showSnackbar(if (turnedOn) "$sym alert active" else "$sym alert paused")
    }

    fun requestDeleteGuardAlert(alert: GuardAlert) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(confirmDeleteAlert = alert) }
    }

    fun dismissDeleteAlertDialog() {
        _uiState.update { it.copy(confirmDeleteAlert = null) }
    }

    fun confirmDeleteGuardAlertNow() {
        val target = _uiState.value.confirmDeleteAlert ?: return
        lastDeletedAlert = target
        val updated = _uiState.value.alerts.filterNot { it.id == target.id }
        store.saveAlerts(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(alerts = updated, confirmDeleteAlert = null) }
        showSnackbar(
            text = "Deleted ${target.symbol} alert",
            actionLabel = "Undo",
            onAction = {
                val restore = lastDeletedAlert ?: return@showSnackbar
                val restored = listOf(restore) + _uiState.value.alerts.filterNot { it.id == restore.id }
                store.saveAlerts(restored)
                _uiState.update { it.copy(alerts = restored) }
                showSnackbar("Restored ${restore.symbol} alert")
            },
        )
    }

    fun runAlertsCheckNow() {
        if (_uiState.value.isCheckingAlertsNow) return
        HapticEngine.pulseTick(getApplication())
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingAlertsNow = true) }
            val alerts = _uiState.value.alerts.filter { it.active }
            if (alerts.isEmpty()) {
                _uiState.update { it.copy(isCheckingAlertsNow = false) }
                showSnackbar("No active alerts to check")
                return@launch
            }
            val mints = alerts.map { it.tokenAddress }.distinct()
            val batch = runCatching { apiClient.fetchBatchPrices(_uiState.value.proxyUrl, mints) }
                .getOrDefault(emptyMap())
            val allKnownPools = _uiState.value.feedStates.values.flatMap { it.items }
            val hitCount = evaluateGuards(_uiState.value.market, allKnownPools, batch)
            AlertMonitorWorker.runOnceNow(getApplication())
            delay(350L)
            _uiState.update { it.copy(isCheckingAlertsNow = false) }
            showSnackbar(
                if (hitCount > 0) "Checked ${alerts.size} alerts, $hitCount triggered"
                else "Checked ${alerts.size} alerts, none triggered",
            )
        }
    }

    fun testGuardNotification() {
        HapticEngine.pulseAlertPreview(getApplication())
        val firstAlert = _uiState.value.alerts.firstOrNull { it.active }
        val liveSol = livePrices.value[SOL_MINT]?.priceUsd ?: _uiState.value.market.solPriceUsd
        val (title, body, mint) = if (firstAlert != null) {
            val curPrice = livePrices.value[firstAlert.tokenAddress]?.priceUsd
                ?: firstAlert.lastValue.takeIf { it > 0.0 }
                ?: firstAlert.threshold
            Triple(
                "VIGIL Alert: ${firstAlert.symbol} ${PriceFormatter.formatUsdPrice(curPrice)}",
                "Alert preview for ${firstAlert.symbol}. Tap Quick Swap to act right away.",
                firstAlert.tokenAddress,
            )
        } else {
            Triple(
                "VIGIL Alert: SOL ${PriceFormatter.formatUsdPrice(liveSol)}",
                "Alert preview. Create an alert on any Solana token to watch prices in the background.",
                "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            )
        }
        val sent = NotificationHelper.sendGuardNotification(
            context = getApplication(),
            id = 9001,
            title = title,
            body = body,
            tokenMint = mint,
        )
        if (sent) {
            showSnackbar("Alert notification preview sent")
        } else {
            showSnackbar("Enable Notifications in Android Settings", isError = true)
        }
    }

    fun updateProxyUrl(url: String) {
        val clean = url.trim().trimEnd('/')
        if (!clean.startsWith("https://")) {
            showSnackbar("Proxy URL must start with https://", isError = true)
            return
        }
        store.saveProxyUrl(clean)
        priceStream.setProxyUrl(clean)
        _uiState.update { it.copy(proxyUrl = clean) }
        showSnackbar("Proxy endpoint updated")
        refreshRadar(fromPull = false)
    }

    fun findKnownPriceForMint(mint: String): Double? {
        livePrices.value[mint]?.priceUsd?.takeIf { it > 0 }?.let { return it }
        if (mint == SOL_MINT) return _uiState.value.market.solPriceUsd.takeIf { it > 0 }
        _uiState.value.feedStates.values.forEach { tab ->
            tab.items.firstOrNull { it.tokenAddress.equals(mint, ignoreCase = true) }?.let { return it.priceUsd }
        }
        return null
    }

    private fun evaluateGuards(
        market: MarketOverview,
        pools: List<PoolRadarItem>,
        batchPrices: Map<String, Pair<Double, Double?>> = emptyMap(),
    ): Int {
        val current = _uiState.value.alerts
        if (current.isEmpty()) return 0
        var triggeredCount = 0
        val ticks = livePrices.value
        val updated = current.map { alert ->
            if (!alert.active) return@map alert
            val matchingPool = pools.firstOrNull {
                it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true) ||
                    it.symbol.equals(alert.symbol, ignoreCase = true)
            }
            val liveP = batchPrices[alert.tokenAddress]?.first
                ?: ticks[alert.tokenAddress]?.priceUsd
                ?: if (alert.tokenAddress == SOL_MINT) market.solPriceUsd.takeIf { it > 0 } else null
            val liveCh24 = batchPrices[alert.tokenAddress]?.second
                ?: ticks[alert.tokenAddress]?.change24h
                ?: if (alert.tokenAddress == SOL_MINT) market.solChange24h else null

            val obs = if (matchingPool != null) {
                AlertEvaluator.observationFromPool(matchingPool, liveP).copy(
                    priceChange24h = liveCh24 ?: matchingPool.priceChange24h,
                )
            } else {
                AlertEvaluator.EvaluationObservation(
                    priceUsd = liveP,
                    priceChange24h = liveCh24,
                    riskScore = if (alert.tokenAddress == SOL_MINT) 0 else null,
                )
            }
            val eval = AlertEvaluator.evaluate(alert, obs)
            val obsVal = eval.observedValue ?: return@map alert
            if (eval.triggered && !alert.triggered) {
                triggeredCount++
                NotificationHelper.sendGuardNotification(
                    context = getApplication(),
                    id = alert.id.hashCode(),
                    title = "VIGIL Alert: ${alert.symbol}",
                    body = eval.humanReason,
                    tokenMint = alert.tokenAddress,
                )
                alert.copy(
                    triggered = true,
                    active = alert.repeat, // Auto-disarm one-time alerts cleanly
                    lastValue = obsVal,
                )
            } else {
                alert.copy(triggered = eval.triggered, lastValue = obsVal)
            }
        }
        if (triggeredCount > 0) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.HIGH)
        }
        store.saveAlerts(updated)
        _uiState.update { it.copy(alerts = updated) }
        return triggeredCount
    }
}
