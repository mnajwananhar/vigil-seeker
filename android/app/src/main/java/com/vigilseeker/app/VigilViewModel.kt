package com.vigilseeker.app

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.util.Base64
import android.util.Log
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
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.AutoLockTimeout
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.CryptoNewsArticle
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.EmptyTokenAccountItem
import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.data.ExitTriggerKind
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.FxRatesBundle
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.JupiterQuoteResult
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.NewsScope
import com.vigilseeker.app.data.OwnWalletGuardCursor
import com.vigilseeker.app.data.PinSetupMode
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.PriceStreamState
import com.vigilseeker.app.data.ResilientSeekerLink
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SendAssetOption
import com.vigilseeker.app.data.SendTransferReceipt
import com.vigilseeker.app.data.SgtVerification
import com.vigilseeker.app.data.SolanaPayDraft
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SwapReceiptState
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.TokenDelegateApprovalItem
import com.vigilseeker.app.data.TokenLiquiditySnapshot
import com.vigilseeker.app.data.TokenizedStockItem
import com.vigilseeker.app.data.TrendingDuration
import com.vigilseeker.app.data.UnifiedClusterAuthorizationCache
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.VigilPriceStreamClient
import com.vigilseeker.app.data.VigilSubScreen
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.data.WalletCleanupReport
import com.vigilseeker.app.data.WalletHistoryItem
import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletEvent
import com.vigilseeker.app.data.WidgetDisplayMode
import com.vigilseeker.app.data.WidgetTokenEntry
import com.vigilseeker.app.util.AlertEvaluator
import com.vigilseeker.app.util.ExitPlanEvaluator
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NetworkMonitor
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaInputParser
import com.vigilseeker.app.util.SolanaMath
import com.vigilseeker.app.util.WalletWatchEvaluator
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
    val widgetMode: WidgetDisplayMode = WidgetDisplayMode.AUTO,
    val widgetWatchMints: List<String> = emptyList(),
    val widgetWatchEntries: List<WidgetTokenEntry> = emptyList(),
    val widgetHasCustomPins: Boolean = false,
    val widgetSearchResults: List<PoolRadarItem> = emptyList(),
    val isSearchingWidgetTokens: Boolean = false,
    val solanaCluster: String = "mainnet",
    // Top-layer Feedback & Confirmation Dialogs
    val snackbar: SnackbarMessage? = null,
    val confirmDeleteAlert: GuardAlert? = null,
    val confirmDeleteExitPlan: ExitPlan? = null,
    val confirmDeleteWatchedWallet: WatchedWallet? = null,
    val confirmDisconnectWallet: Boolean = false,
    val confirmSwitchCluster: String? = null,
    val confirmHoneypotSwap: Boolean = false,
    val confirmReclaimRent: Boolean = false,
    val confirmRevokeApproval: TokenDelegateApprovalItem? = null,
    val confirmRevokeAllApprovals: Boolean = false,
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
    val activeSellExitBanner: String? = null,
    val swapSlippageBps: Int = 100, // 1.0% default
    val jupiterQuote: JupiterQuoteResult? = null,
    val quoteSecondsLeft: Int = 8,
    val isFetchingQuote: Boolean = false,
    val quoteError: String? = null,
    val txInFlight: Boolean = false,
    val swapProgressLabel: String? = null,
    val swapReceipt: SwapReceiptState? = null,
    // Set / Edit Alert, Self-Custody Exit Plan & Wallet Watch Sheets
    val alertsActiveSection: Int = 0, // 0 = Wallet Watch, 1 = Exit Plans, 2 = Price Alerts
    val showSetAlertSheet: Boolean = false,
    val alertSheetEditTarget: GuardAlert? = null,
    val alertSheetPresetToken: AlertTokenPreset? = null,
    val showExitPlanSheet: Boolean = false,
    val exitPlanEditTarget: ExitPlan? = null,
    val exitPlanPresetToken: AlertTokenPreset? = null,
    val showAddWatchWalletSheet: Boolean = false,
    val watchWalletEditTarget: WatchedWallet? = null,
    val watchWalletPrefillAddress: String? = null,
    val watchWalletPrefillLabel: String? = null,
    val isSavingWatchedWallet: Boolean = false,
    val watchWalletInputError: String? = null,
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
    // Auto-Scanned Connected Wallet Protection, Wallet Cleanup & On-Chain History
    val ownWalletXray: WalletXrayResult? = null,
    val isScanningOwnWallet: Boolean = false,
    val ownWalletError: String? = null,
    val walletCleanupReport: WalletCleanupReport? = null,
    val isScanningCleanup: Boolean = false,
    val cleanupError: String? = null,
    val showWalletCleanupSheet: Boolean = false,
    val cleanupActiveSection: Int = 0, // 0 = Locked rent, 1 = Approvals
    val selectedEmptyAccountAddresses: Set<String> = emptySet(),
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
    // Alerts, Self-Custody Exit Plans, Wallet Watch & Settings
    val alerts: List<GuardAlert> = emptyList(),
    val exitPlans: List<ExitPlan> = emptyList(),
    val watchedWallets: List<WatchedWallet> = emptyList(),
    val walletWatchEvents: List<WatchedWalletEvent> = emptyList(),
    val isLoadingWalletWatch: Boolean = false,
    val walletWatchError: String? = null,
    val selectedWatchFilterAddress: String? = null,
    val isCheckingAlertsNow: Boolean = false,
    val proxyUrl: String = VigilApiClient.DEFAULT_PROXY_URL,
    // Phase J: Full-Screen Spatial Navigation Stack, Security, Currency & Contacts
    val subScreenStack: List<VigilSubScreen> = emptyList(),
    val subScreenIsPush: Boolean = true,
    val pinSetupMode: PinSetupMode = PinSetupMode.CREATE,
    val isAppLocked: Boolean = false,
    val isPinEnabled: Boolean = false,
    val isBiometricEnabled: Boolean = false,
    val autoLockTimeout: AutoLockTimeout = AutoLockTimeout.SECONDS_30,
    val requireAuthForTransactions: Boolean = true,
    val hideScreenInRecents: Boolean = false,
    val hideBalances: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val displayCurrency: DisplayCurrency = DisplayCurrency.USD,
    val usdToFiatRates: Map<String, Double> = mapOf("USD" to 1.0),
    val addressBookContacts: List<AddressBookContact> = emptyList(),
    val showOnboarding: Boolean = false,
    val pendingTxAuthSummary: String? = null,
    val sendPreselectedMint: String? = null,
    val sendTransferReceipt: SendTransferReceipt? = null,
    val isCheckingRecipientAta: Boolean = false,
    val recipientNeedsAtaCreation: Boolean = false,
) {
    val activePools: List<PoolRadarItem>
        get() = when (activeFeedTab) {
            FeedTab.WATCHLIST -> watchlistPools
            else -> feedStates[activeFeedTab]?.items.orEmpty()
        }

    val activeTabState: TabFeedState
        get() = feedStates[activeFeedTab] ?: TabFeedState()

    val currentSubScreen: VigilSubScreen?
        get() = subScreenStack.lastOrNull()

    val usdToDisplayRate: Double
        get() = usdToFiatRates[displayCurrency.code]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
}

class VigilViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val SOL_MINT = "So11111111111111111111111111111111111111112"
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
    private val securityStore = AppSecurityStore(application)
    private var lastBackgroundedAtMs: Long = 0L
    private var externalWalletHandoffActive: Boolean = false
    private var pendingAuthorizedAction: (() -> Unit)? = null
    private val networkMonitor = NetworkMonitor(application)
    private val priceStream = VigilPriceStreamClient(viewModelScope, apiClient)

    val livePrices: StateFlow<Map<String, LivePriceTick>> = priceStream.livePrices
    val streamState: StateFlow<PriceStreamState> = priceStream.streamState

    private var snackbarJob: Job? = null
    private var snackbarActionCallback: (() -> Unit)? = null
    private var lastDeletedAlert: GuardAlert? = null
    private var lastDeletedExitPlan: ExitPlan? = null
    private var lastDeletedWatchedWallet: WatchedWallet? = null
    private var lastRemovedWatchlistMint: String? = null
    private var dismissedClipboardValue: String? = null
    private var canonicalWalletAddress: String? = store.loadConnectedWalletAddress()
    private val recentlyBoughtMints = mutableSetOf<String>()
    private var lastWalletWatchFetchedMs: Long = 0L

    private var searchJob: Job? = null
    private var alertSearchJob: Job? = null
    private var widgetSearchJob: Job? = null
    private var auditJob: Job? = null
    private var feedJob: Job? = null
    private var newsJob: Job? = null
    private var tokenNewsJob: Job? = null
    private var quoteJob: Job? = null
    private var quoteCountdownJob: Job? = null
    private var authCollectorJob: Job? = null
    private var walletWatchJob: Job? = null
    private var walletStateJob: Job? = null
    private var ownWalletScanJob: Job? = null
    private var ownHistoryJob: Job? = null
    private var cleanupScanJob: Job? = null
    private var ownGuardSeedJob: Job? = null
    private var ataCheckJob: Job? = null
    private var skrResolveJob: Job? = null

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
            ResilientSeekerLink(app),
            UnifiedClusterAuthorizationCache(app, cluster, store),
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
            val savedWallet = store.loadConnectedWalletAddress()
            val cached = store.loadCachedRadarJson()?.let { apiClient.parseCachedRadar(it) }
            val initialTrending = cached?.pools.orEmpty()
            val initialWidgetMints = store.resolveEffectiveWidgetWatchMints()
            val initialCatalog = store.loadWidgetTokenCatalog()
            VigilUiState(
                solanaCluster = savedCluster,
                walletAddress = savedWallet,
                widgetMode = store.loadWidgetMode(),
                widgetWatchMints = initialWidgetMints,
                widgetWatchEntries = initialWidgetMints.mapNotNull { initialCatalog[it] },
                widgetHasCustomPins = store.hasCustomWidgetMints(),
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
                exitPlans = store.loadExitPlans(),
                watchedWallets = store.loadWatchedWallets(),
                walletWatchEvents = store.loadCachedWatchEvents(),
                activityReceipts = store.loadActivityReceipts(),
                proxyUrl = savedProxy,
                isPinEnabled = securityStore.isPinEnabled(),
                isAppLocked = securityStore.isPinEnabled(),
                isBiometricEnabled = securityStore.isBiometricEnabled(),
                autoLockTimeout = securityStore.loadAutoLockTimeout(),
                requireAuthForTransactions = securityStore.isRequireAuthForTransactions(),
                hideScreenInRecents = securityStore.isHideScreenInRecents(),
                hideBalances = securityStore.isHideBalances(),
                hapticsEnabled = securityStore.isHapticsEnabled(),
                displayCurrency = securityStore.loadDisplayCurrency(),
                usdToFiatRates = store.loadUsdToFiatRates(),
                addressBookContacts = store.loadAddressBookContacts(),
                showOnboarding = !securityStore.hasCompletedOnboarding(),
                swapSlippageBps = securityStore.loadDefaultSlippageBps(),
                sgt = SgtVerification(
                    address = savedWallet.orEmpty(),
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
        HapticEngine.isEnabled = securityStore.isHapticsEnabled()
        NotificationHelper.ensureChannel(application)
        AlertMonitorWorker.schedule(application)
        priceStream.setProxyUrl(_uiState.value.proxyUrl)
        bindSeekerAuthFlow()
        observeNetworkConnectivity()
        observeLiveTicksForExitPlans()

        viewModelScope.launch {
            refreshWalletAvailability()
            seekerConnect.restore()
        }
        refreshRadar(fromPull = false)
        loadFxRates()
        if (_uiState.value.watchedWallets.isNotEmpty()) {
            refreshWalletWatchFeed(showSpinner = _uiState.value.walletWatchEvents.isEmpty(), notifyNew = false)
        }
    }

    // ---- App Lifecycle Hooks (Battery & WebSocket Hygiene) ----

    fun onAppForegroundStart() {
        networkMonitor.start()
        priceStream.setOnline(networkMonitor.isOnline.value)
        priceStream.onStart()
        syncSubscribedMints()
        val current = _uiState.value
        val shouldLock = AppSecurityStore.shouldLockOnForeground(
            isPinEnabled = securityStore.isPinEnabled(),
            currentlyLocked = current.isAppLocked,
            isExternalWalletHandoffActive = externalWalletHandoffActive,
            lastBackgroundedAtMs = lastBackgroundedAtMs,
            nowMs = System.currentTimeMillis(),
            timeoutMs = securityStore.loadAutoLockTimeout().millis,
        )
        externalWalletHandoffActive = false
        if (shouldLock && !current.isAppLocked) {
            pendingAuthorizedAction = null
            _uiState.update { it.copy(isAppLocked = true, pendingTxAuthSummary = null) }
        }
    }

    fun onAppForegroundStop() {
        priceStream.onStop()
        networkMonitor.stop()
        lastBackgroundedAtMs = System.currentTimeMillis()
        val s = _uiState.value
        externalWalletHandoffActive = s.isWalletBusy || s.txInFlight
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

    private fun observeLiveTicksForExitPlans() {
        priceStream.livePrices
            .onEach { ticks ->
                if (ticks.isEmpty()) return@onEach
                val activePlans = _uiState.value.exitPlans.filter { it.active && !it.isTriggered }
                if (activePlans.isEmpty()) return@onEach
                val priceMap = ticks.mapValues { it.value.priceUsd to it.value.change24h }
                evaluateExitPlans(
                    pools = _uiState.value.activePools,
                    batchPrices = priceMap,
                    snapshots = emptyMap(),
                )
            }
            .launchIn(viewModelScope)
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
        openSellMint: String? = null,
        sellPercent: Int = 100,
    ) {
        when (openTab?.uppercase(Locale.US)) {
            "SCAN" -> selectTab(VigilTab.SCAN)
            "ALERTS", "WALLET_WATCH" -> {
                selectTab(VigilTab.ALERTS)
                selectAlertsSection(0)
            }
            "EXIT_PLANS" -> {
                selectTab(VigilTab.ALERTS)
                selectAlertsSection(1)
            }
            "WALLET", "VAULT" -> selectTab(VigilTab.VAULT)
            "MARKETS", "PULSE" -> selectTab(VigilTab.PULSE)
            "WIDGET_CONFIG" -> openWidgetPreviewSheet()
        }
        if (!openWallet.isNullOrBlank()) {
            _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = openWallet) }
            scanWalletXray(openWallet)
            return
        }
        if (!openSellMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openSellMint)) {
            openSellSheet(
                mint = openSellMint,
                sellPercent = sellPercent,
                bannerLabel = "Exit plan: selling ${sellPercent.coerceIn(10, 100)}% to SOL",
            )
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
                val authAddr = auth?.accounts?.firstOrNull()?.address?.trim()?.takeIf { it.isNotEmpty() }
                if (authAddr != null && !store.hasExplicitlyDisconnectedWallet()) {
                    if (UnifiedClusterAuthorizationCache.explicitConnectInProgress || canonicalWalletAddress == null) {
                        canonicalWalletAddress = authAddr
                        store.saveConnectedWalletAddress(authAddr)
                        purgeOwnWalletFromWatchState(authAddr)
                    }
                }
                val effectiveAddr = canonicalWalletAddress ?: store.loadConnectedWalletAddress()
                if (effectiveAddr != null) {
                    canonicalWalletAddress = effectiveAddr
                }
                val prevAddr = _uiState.value.walletAddress
                _uiState.update { state ->
                    state.copy(
                        walletAddress = effectiveAddr,
                        sgt = state.sgt.copy(address = effectiveAddr.orEmpty()),
                    )
                }
                if (effectiveAddr != null) {
                    seedOwnWalletGuardBaselineQuietly(effectiveAddr, _uiState.value.solanaCluster)
                    if (effectiveAddr != prevAddr || _uiState.value.ownWalletXray == null) {
                        refreshWalletState(effectiveAddr)
                        scanOwnWalletProtection(effectiveAddr)
                        scanOwnWalletCleanup(effectiveAddr)
                        loadOwnWalletHistory(address = effectiveAddr, loadMore = false)
                    } else if (_uiState.value.walletCleanupReport == null && !_uiState.value.isScanningCleanup) {
                        scanOwnWalletCleanup(effectiveAddr)
                    }
                } else {
                    cancelClusterScopedJobs()
                    _uiState.update {
                        it.copy(
                            solBalanceCluster = null,
                            walletSkrDomain = null,
                            ownWalletXray = null,
                            ownWalletError = null,
                            walletCleanupReport = null,
                            isScanningCleanup = false,
                            cleanupError = null,
                            showWalletCleanupSheet = false,
                            selectedEmptyAccountAddresses = emptySet(),
                            confirmReclaimRent = false,
                            confirmRevokeApproval = null,
                            confirmRevokeAllApprovals = false,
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

    private fun cancelClusterScopedJobs() {
        walletStateJob?.cancel()
        ownWalletScanJob?.cancel()
        ownHistoryJob?.cancel()
        cleanupScanJob?.cancel()
        ownGuardSeedJob?.cancel()
    }

    private fun purgeOwnWalletFromWatchState(ownAddress: String) {
        val currentWatched = _uiState.value.watchedWallets
        if (currentWatched.none { it.isOwnWallet || it.address.equals(ownAddress, ignoreCase = true) }) return
        val filteredWatched = currentWatched.filterNot {
            it.isOwnWallet || it.address.equals(ownAddress, ignoreCase = true)
        }
        val filteredEvents = _uiState.value.walletWatchEvents.filterNot {
            it.isOwnWallet || it.walletAddress.equals(ownAddress, ignoreCase = true)
        }
        store.saveWatchedWallets(filteredWatched)
        store.saveCachedWatchEvents(filteredEvents)
        _uiState.update {
            it.copy(
                watchedWallets = filteredWatched,
                walletWatchEvents = filteredEvents,
                selectedWatchFilterAddress = it.selectedWatchFilterAddress?.takeUnless { sel ->
                    sel.equals(ownAddress, ignoreCase = true)
                },
            )
        }
    }

    private fun seedOwnWalletGuardBaselineQuietly(address: String, @Suppress("UNUSED_PARAMETER") cluster: String) {
        val existing = store.loadOwnWalletGuardCursor(address, "mainnet")
        if (existing.baselineSeeded) return
        ownGuardSeedJob?.cancel()
        ownGuardSeedJob = viewModelScope.launch {
            val probe = WatchedWallet(
                id = "own_guard_$address",
                address = address,
                label = "Connected wallet",
                mode = WalletWatchMode.ALL_MOVES,
                minUsd = 0.0,
                isOwnWallet = true,
                active = true,
                notifyEnabled = true,
            )
            val feed = runCatching {
                apiClient.fetchWalletWatchFeed(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    wallets = listOf(probe),
                    network = "mainnet",
                    limitPerWallet = 5,
                )
            }.getOrNull() ?: return@launch
            val cursor = feed.cursors.firstOrNull { it.address.equals(address, ignoreCase = true) }
            val latestTs = maxOf(
                cursor?.latestBlockTimeMs ?: 0L,
                feed.events.maxOfOrNull { it.blockTimeMs } ?: 0L,
                System.currentTimeMillis(),
            )
            store.saveOwnWalletGuardCursor(
                OwnWalletGuardCursor(
                    address = address,
                    cluster = "mainnet",
                    baselineSeeded = true,
                    lastNotifiedSignature = cursor?.latestSignature,
                    lastNotifiedBlockTimeMs = latestTs,
                ),
            )
        }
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
        val keepWallet = canonicalWalletAddress ?: _uiState.value.walletAddress ?: store.loadConnectedWalletAddress()
        canonicalWalletAddress = keepWallet
        if (keepWallet != null) {
            store.saveConnectedWalletAddress(keepWallet)
        }
        cancelClusterScopedJobs()
        stopQuoteLoop()
        _uiState.update {
            it.copy(
                solanaCluster = clean,
                walletAddress = keepWallet,
                solBalanceCluster = null,
                isScanningOwnWallet = keepWallet != null,
                ownWalletXray = null,
                ownWalletError = null,
                walletCleanupReport = null,
                isScanningCleanup = keepWallet != null,
                cleanupError = null,
                selectedEmptyAccountAddresses = emptySet(),
                confirmReclaimRent = false,
                confirmRevokeApproval = null,
                confirmRevokeAllApprovals = false,
                ownWalletHistory = emptyList(),
                ownHistoryNextBefore = null,
                ownHistoryHasMore = false,
                isLoadingOwnHistory = keepWallet != null,
                isLoadingMoreOwnHistory = false,
                ownHistoryError = null,
                jupiterQuote = null,
                quoteError = null,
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
                seedOwnWalletGuardBaselineQuietly(keepWallet, clean)
                refreshWalletState(keepWallet)
                scanOwnWalletProtection(keepWallet)
                scanOwnWalletCleanup(keepWallet)
                loadOwnWalletHistory(address = keepWallet, loadMore = false)
            }
            VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
            if (_uiState.value.showBuySheet) {
                val activeMint = _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress
                if (!activeMint.isNullOrBlank()) {
                    requestSwapQuote(
                        tokenMint = activeMint,
                        isBuy = _uiState.value.swapIsBuy,
                        amountStr = _uiState.value.buySolInput,
                        slippageBps = _uiState.value.swapSlippageBps,
                    )
                }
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
        if (tab == VigilTab.ALERTS &&
            _uiState.value.watchedWallets.isNotEmpty() &&
            System.currentTimeMillis() - lastWalletWatchFetchedMs > 25_000L
        ) {
            refreshWalletWatchFeed(showSpinner = _uiState.value.walletWatchEvents.isEmpty(), notifyNew = false)
        }
    }

    fun openSettingsSheet() {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(showSettingsSheet = true) }
        pushSubScreen(VigilSubScreen.SETTINGS_HUB)
    }

    fun dismissSettingsSheet() {
        clearSubScreens()
    }

    // ---- Full-Screen Sub-Page Navigation Stack ----

    fun pushSubScreen(screen: VigilSubScreen) {
        _uiState.update { s ->
            if (s.subScreenStack.lastOrNull() == screen) s
            else s.copy(subScreenStack = s.subScreenStack + screen, subScreenIsPush = true)
        }
    }

    fun popSubScreen() {
        val top = _uiState.value.subScreenStack.lastOrNull() ?: return
        popSubScreenOf(top)
    }

    fun popSubScreenOf(screen: VigilSubScreen) {
        when (screen) {
            VigilSubScreen.WIDGET_CONFIG -> widgetSearchJob?.cancel()
            VigilSubScreen.SET_ALERT, VigilSubScreen.SET_EXIT_PLAN -> alertSearchJob?.cancel()
            VigilSubScreen.SEND_FLOW -> {
                ataCheckJob?.cancel()
                skrResolveJob?.cancel()
            }
            else -> Unit
        }
        _uiState.update { s ->
            val idx = s.subScreenStack.lastIndexOf(screen)
            val nextStack = if (idx >= 0) {
                s.subScreenStack.toMutableList().apply { removeAt(idx) }
            } else {
                s.subScreenStack
            }
            val base = s.copy(subScreenStack = nextStack, subScreenIsPush = false)
            when (screen) {
                VigilSubScreen.SETTINGS_HUB -> base.copy(showSettingsSheet = false)
                VigilSubScreen.WIDGET_CONFIG -> base.copy(
                    showWidgetPreviewSheet = false,
                    widgetSearchResults = emptyList(),
                    isSearchingWidgetTokens = false,
                )
                VigilSubScreen.ADD_WATCHED_WALLET -> base.copy(
                    showAddWatchWalletSheet = false,
                    watchWalletEditTarget = null,
                    watchWalletPrefillAddress = null,
                    watchWalletPrefillLabel = null,
                    watchWalletInputError = null,
                    isSavingWatchedWallet = false,
                )
                VigilSubScreen.SET_ALERT -> base.copy(
                    showSetAlertSheet = false,
                    alertSheetEditTarget = null,
                    alertSheetPresetToken = null,
                    alertSearchResults = emptyList(),
                    isSearchingAlertTokens = false,
                )
                VigilSubScreen.SET_EXIT_PLAN -> base.copy(
                    showExitPlanSheet = false,
                    exitPlanEditTarget = null,
                    exitPlanPresetToken = null,
                    alertSearchResults = emptyList(),
                    isSearchingAlertTokens = false,
                )
                VigilSubScreen.SEND_FLOW -> base.copy(
                    showPaySheet = false,
                    activePayDraft = null,
                    skrLookupFeedback = null,
                    sendPreselectedMint = null,
                    sendTransferReceipt = null,
                    isCheckingRecipientAta = false,
                    recipientNeedsAtaCreation = false,
                )
                VigilSubScreen.RECEIVE_FLOW -> base.copy(showReceiveSheet = false)
                else -> base
            }
        }
    }

    fun clearSubScreens() {
        widgetSearchJob?.cancel()
        alertSearchJob?.cancel()
        ataCheckJob?.cancel()
        skrResolveJob?.cancel()
        _uiState.update { s ->
            s.copy(
                subScreenStack = emptyList(),
                subScreenIsPush = false,
                showSettingsSheet = false,
                showWidgetPreviewSheet = false,
                showAddWatchWalletSheet = false,
                showSetAlertSheet = false,
                showExitPlanSheet = false,
                showPaySheet = false,
                showReceiveSheet = false,
                widgetSearchResults = emptyList(),
                isSearchingWidgetTokens = false,
                alertSearchResults = emptyList(),
                isSearchingAlertTokens = false,
                isCheckingRecipientAta = false,
                recipientNeedsAtaCreation = false,
            )
        }
    }

    fun openWatchedWalletsDirectory() {
        HapticEngine.pulseTick(getApplication())
        pushSubScreen(VigilSubScreen.WATCHED_WALLETS)
    }

    // ---- Production Security: PIN, Biometrics, Auto-Lock, Privacy, Display Preferences ----

    fun startPinFlow(mode: PinSetupMode) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(pinSetupMode = mode) }
        pushSubScreen(VigilSubScreen.PIN_SETUP)
    }

    fun verifyPin(pin: String): AppSecurityStore.PinVerifyResult = securityStore.verifyPin(pin)

    fun currentLockoutRemainingMs(): Long = securityStore.getLockoutRemainingMs()

    fun onPinUnlockSucceeded() {
        lastBackgroundedAtMs = 0L
        _uiState.update { it.copy(isAppLocked = false) }
    }

    fun onBiometricUnlocked() {
        securityStore.resetLockoutOnBiometricSuccess()
        onPinUnlockSucceeded()
    }

    fun lockAppNow() {
        if (!securityStore.isPinEnabled()) return
        pendingAuthorizedAction = null
        _uiState.update { it.copy(isAppLocked = true, pendingTxAuthSummary = null) }
    }

    fun commitNewPin(newPin: String, enableBiometric: Boolean) {
        val mode = _uiState.value.pinSetupMode
        val keepBiometric = if (mode == PinSetupMode.CHANGE) securityStore.isBiometricEnabled() else enableBiometric
        runCatching { securityStore.setPin(newPin) }.onFailure {
            showSnackbar("Could not save PIN", isError = true)
            return
        }
        securityStore.setBiometricEnabled(keepBiometric)
        lastBackgroundedAtMs = System.currentTimeMillis()
        _uiState.update {
            it.copy(
                isPinEnabled = true,
                isBiometricEnabled = securityStore.isBiometricEnabled(),
                requireAuthForTransactions = securityStore.isRequireAuthForTransactions(),
                isAppLocked = false,
            )
        }
        popSubScreen()
        showSnackbar(if (mode == PinSetupMode.CHANGE) "PIN updated" else "App Lock is on")
    }

    fun confirmDisablePin() {
        securityStore.clearPinAndLock()
        pendingAuthorizedAction = null
        _uiState.update {
            it.copy(
                isPinEnabled = false,
                isBiometricEnabled = false,
                isAppLocked = false,
                pendingTxAuthSummary = null,
            )
        }
        popSubScreen()
        showSnackbar("App Lock turned off")
    }

    fun setBiometricEnabled(enabled: Boolean) {
        securityStore.setBiometricEnabled(enabled)
        _uiState.update { it.copy(isBiometricEnabled = securityStore.isBiometricEnabled()) }
    }

    fun setAutoLockTimeout(timeout: AutoLockTimeout) {
        securityStore.saveAutoLockTimeout(timeout)
        _uiState.update { it.copy(autoLockTimeout = timeout) }
    }

    fun setRequireAuthForTransactions(enabled: Boolean) {
        securityStore.setRequireAuthForTransactions(enabled)
        _uiState.update { it.copy(requireAuthForTransactions = enabled) }
    }

    fun setHideScreenInRecents(enabled: Boolean) {
        securityStore.setHideScreenInRecents(enabled)
        _uiState.update { it.copy(hideScreenInRecents = enabled) }
    }

    fun setHideBalances(enabled: Boolean) {
        securityStore.setHideBalances(enabled)
        _uiState.update { it.copy(hideBalances = enabled) }
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = false)
    }

    fun toggleHideBalances() {
        HapticEngine.pulseTick(getApplication())
        setHideBalances(!_uiState.value.hideBalances)
    }

    fun setHapticsEnabled(enabled: Boolean) {
        securityStore.setHapticsEnabled(enabled)
        HapticEngine.isEnabled = enabled
        _uiState.update { it.copy(hapticsEnabled = enabled) }
        if (enabled) HapticEngine.pulseConfirm(getApplication())
    }

    fun setDisplayCurrency(currency: DisplayCurrency) {
        securityStore.saveDisplayCurrency(currency)
        _uiState.update { it.copy(displayCurrency = currency) }
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = false)
    }

    fun setDefaultSlippageBps(bps: Int) {
        securityStore.saveDefaultSlippageBps(bps)
        _uiState.update { it.copy(swapSlippageBps = bps) }
    }

    fun clearMarketCache() {
        store.clearCachedMarketSnapshots()
        showSnackbar("Cached market data cleared")
        refreshRadar(fromPull = false)
    }

    fun completeOnboarding() {
        securityStore.setCompletedOnboarding(true)
        _uiState.update { it.copy(showOnboarding = false) }
    }

    fun replayOnboarding() {
        clearSubScreens()
        _uiState.update { it.copy(showOnboarding = true) }
    }

    /**
     * Real-case transaction gate: when App Lock and "unlock before transactions" are on, the action only
     * runs after the user re-authenticates with PIN or biometrics. Otherwise it runs immediately.
     */
    fun gateTransaction(summary: String, action: () -> Unit) {
        val s = _uiState.value
        if (s.isPinEnabled && s.requireAuthForTransactions) {
            pendingAuthorizedAction = action
            _uiState.update { it.copy(pendingTxAuthSummary = summary) }
        } else {
            action()
        }
    }

    fun onTransactionAuthenticated() {
        val action = pendingAuthorizedAction
        pendingAuthorizedAction = null
        _uiState.update { it.copy(pendingTxAuthSummary = null) }
        action?.invoke()
    }

    fun cancelTransactionAuth() {
        pendingAuthorizedAction = null
        _uiState.update { it.copy(pendingTxAuthSummary = null) }
    }

    // ---- Address Book ----

    /** Returns a user-facing error, or null when the contact was saved. */
    fun saveAddressBookContact(editId: String?, name: String, addressOrDomain: String, note: String): String? {
        val cleanName = name.trim()
        val cleanTarget = addressOrDomain.trim()
        if (cleanName.isBlank()) return "Enter a contact name"
        val isSkr = cleanTarget.endsWith(".skr", ignoreCase = true) && cleanTarget.length > 4
        if (!isSkr && !SolanaMath.isValidBase58Address(cleanTarget)) {
            return "Enter a valid Solana address or .skr name"
        }
        val own = _uiState.value.walletAddress
        if (own != null && cleanTarget == own) return "That is your own connected wallet"
        val existing = _uiState.value.addressBookContacts
        val duplicate = existing.firstOrNull {
            it.addressOrDomain.equals(cleanTarget, ignoreCase = true) && it.id != editId
        }
        if (duplicate != null) return "Already saved as ${duplicate.name}"
        val updated = if (editId != null) {
            existing.map {
                if (it.id == editId) it.copy(name = cleanName, addressOrDomain = cleanTarget, note = note.trim()) else it
            }
        } else {
            existing + AddressBookContact(
                id = "ct_${System.currentTimeMillis()}",
                name = cleanName,
                addressOrDomain = cleanTarget,
                note = note.trim(),
            )
        }
        store.saveAddressBookContacts(updated)
        _uiState.update { it.copy(addressBookContacts = store.loadAddressBookContacts()) }
        showSnackbar(if (editId != null) "Contact updated" else "Saved $cleanName to Address Book")
        return null
    }

    fun saveCounterpartyAsContact(address: String) {
        val clean = address.trim()
        if (clean.isBlank()) return
        val existing = _uiState.value.addressBookContacts.firstOrNull {
            it.addressOrDomain.equals(clean, ignoreCase = true)
        }
        if (existing != null) {
            showSnackbar("Already saved as ${existing.name}")
            return
        }
        val suggestedName = "Contact ${PriceFormatter.shortAddress(clean, 4, 4)}"
        saveAddressBookContact(null, suggestedName, clean, "")
    }

    fun deleteAddressBookContact(id: String) {
        val removed = _uiState.value.addressBookContacts.firstOrNull { it.id == id } ?: return
        val remaining = _uiState.value.addressBookContacts.filterNot { it.id == id }
        store.saveAddressBookContacts(remaining)
        _uiState.update { it.copy(addressBookContacts = remaining) }
        showSnackbar("Removed ${removed.name}", actionLabel = "Undo") {
            val restored = _uiState.value.addressBookContacts + removed
            store.saveAddressBookContacts(restored)
            _uiState.update { it.copy(addressBookContacts = store.loadAddressBookContacts()) }
        }
    }

    fun sendToContact(contact: AddressBookContact) {
        clearSubScreens()
        _uiState.update {
            it.copy(
                activePayDraft = SolanaPayDraft(
                    recipientAddress = contact.resolvedAddress ?: contact.addressOrDomain,
                    recipientDomain = contact.addressOrDomain.takeIf { d -> d.endsWith(".skr", ignoreCase = true) },
                ),
            )
        }
        openPaySheet()
    }

    fun inspectContactWallet(addressOrDomain: String) {
        clearSubScreens()
        _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = addressOrDomain) }
        scanWalletXray(addressOrDomain)
    }

    fun openWidgetPreviewSheet() {
        HapticEngine.pulseTick(getApplication())
        val watchMints = store.resolveEffectiveWidgetWatchMints()
        val catalog = store.loadWidgetTokenCatalog()
        _uiState.update {
            it.copy(
                showWidgetPreviewSheet = true,
                widgetMode = store.loadWidgetMode(),
                widgetWatchMints = watchMints,
                widgetWatchEntries = watchMints.mapNotNull { m -> catalog[m] },
                widgetHasCustomPins = store.hasCustomWidgetMints(),
                widgetSearchResults = emptyList(),
                isSearchingWidgetTokens = false,
            )
        }
        pushSubScreen(VigilSubScreen.WIDGET_CONFIG)
        refreshWidgetWatchEntries()
    }

    fun dismissWidgetPreviewSheet() {
        popSubScreenOf(VigilSubScreen.WIDGET_CONFIG)
    }

    fun setWidgetDisplayMode(mode: WidgetDisplayMode) {
        HapticEngine.pulseTick(getApplication())
        store.saveWidgetMode(mode)
        _uiState.update { it.copy(widgetMode = mode) }
        if (mode == WidgetDisplayMode.WATCHLIST) {
            refreshWidgetWatchEntries()
        }
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
    }

    fun addWidgetWatchToken(
        mint: String,
        symbol: String,
        name: String,
        imageUrl: String?,
        priceUsd: Double,
        change24hPct: Double,
    ) {
        val clean = mint.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val current = store.resolveEffectiveWidgetWatchMints().toMutableList()
        if (current.any { it.equals(clean, ignoreCase = true) }) {
            showSnackbar("$symbol is already on your widget")
            return
        }
        if (current.size >= 4) {
            showSnackbar("Widget holds up to 4 tokens. Remove one first.", isError = true)
            return
        }
        HapticEngine.pulseTick(getApplication())
        store.saveWidgetTokenCatalog(
            listOf(
                WidgetTokenEntry(
                    mint = clean,
                    symbol = symbol.ifBlank { clean.take(4).uppercase() },
                    name = name.ifBlank { symbol },
                    imageUrl = imageUrl,
                    priceUsd = priceUsd,
                    change24hPct = change24hPct,
                ),
            ),
        )
        current += clean
        store.saveWidgetCustomMints(current)
        val catalog = store.loadWidgetTokenCatalog()
        _uiState.update {
            it.copy(
                widgetWatchMints = current,
                widgetWatchEntries = current.mapNotNull { m -> catalog[m] },
                widgetHasCustomPins = true,
                widgetSearchResults = emptyList(),
                isSearchingWidgetTokens = false,
            )
        }
        refreshWidgetWatchEntries()
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
    }

    fun removeWidgetWatchToken(mint: String) {
        val clean = mint.trim()
        val next = store.resolveEffectiveWidgetWatchMints()
            .filterNot { it.equals(clean, ignoreCase = true) }
        HapticEngine.pulseTick(getApplication())
        store.saveWidgetCustomMints(next)
        val catalog = store.loadWidgetTokenCatalog()
        _uiState.update {
            it.copy(
                widgetWatchMints = next,
                widgetWatchEntries = next.mapNotNull { m -> catalog[m] },
                widgetHasCustomPins = true,
            )
        }
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = false)
    }

    fun moveWidgetWatchTokenUp(mint: String) {
        val clean = mint.trim()
        val list = store.resolveEffectiveWidgetWatchMints().toMutableList()
        val idx = list.indexOfFirst { it.equals(clean, ignoreCase = true) }
        if (idx <= 0) return
        HapticEngine.pulseTick(getApplication())
        val tmp = list[idx - 1]
        list[idx - 1] = list[idx]
        list[idx] = tmp
        store.saveWidgetCustomMints(list)
        val catalog = store.loadWidgetTokenCatalog()
        _uiState.update {
            it.copy(
                widgetWatchMints = list,
                widgetWatchEntries = list.mapNotNull { m -> catalog[m] },
                widgetHasCustomPins = true,
            )
        }
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = false)
    }

    fun resetWidgetWatchToAuto() {
        HapticEngine.pulseTick(getApplication())
        store.clearWidgetCustomMints()
        val autoMints = store.resolveEffectiveWidgetWatchMints()
        val catalog = store.loadWidgetTokenCatalog()
        _uiState.update {
            it.copy(
                widgetWatchMints = autoMints,
                widgetWatchEntries = autoMints.mapNotNull { m -> catalog[m] },
                widgetHasCustomPins = false,
            )
        }
        refreshWidgetWatchEntries()
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
    }

    fun searchTokensForWidget(query: String) {
        widgetSearchJob?.cancel()
        val q = query.trim()
        if (q.length < 2) {
            _uiState.update { it.copy(widgetSearchResults = emptyList(), isSearchingWidgetTokens = false) }
            return
        }
        widgetSearchJob = viewModelScope.launch {
            delay(260L)
            _uiState.update { it.copy(isSearchingWidgetTokens = true) }
            runCatching { apiClient.searchPools(_uiState.value.proxyUrl, q) }
                .onSuccess { pools ->
                    _uiState.update {
                        it.copy(
                            widgetSearchResults = pools.distinctBy { p -> p.tokenAddress }.take(10),
                            isSearchingWidgetTokens = false,
                        )
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isSearchingWidgetTokens = false) }
                }
        }
    }

    fun syncHomeWidgetNow() {
        HapticEngine.pulseConfirm(getApplication())
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
        showSnackbar("Home screen widget synced")
    }

    private fun refreshWidgetWatchEntries() {
        val mints = store.resolveEffectiveWidgetWatchMints()
        if (mints.isEmpty()) {
            _uiState.update { it.copy(widgetWatchMints = emptyList(), widgetWatchEntries = emptyList()) }
            return
        }
        viewModelScope.launch {
            val snaps = runCatching {
                apiClient.fetchMultiTokenSnapshots(_uiState.value.proxyUrl, mints, "mainnet")
            }.getOrDefault(emptyMap())
            val catalogBefore = store.loadWidgetTokenCatalog()
            if (snaps.isNotEmpty()) {
                val fresh = snaps.values.map { s ->
                    val prev = catalogBefore[s.mint]
                    WidgetTokenEntry(
                        mint = s.mint,
                        symbol = s.symbol ?: prev?.symbol ?: s.mint.take(4).uppercase(),
                        name = s.name ?: prev?.name ?: s.symbol ?: "Solana Token",
                        imageUrl = s.imageUrl ?: prev?.imageUrl,
                        priceUsd = s.priceUsd,
                        change24hPct = s.priceChange24h,
                    )
                }
                store.saveWidgetTokenCatalog(fresh)
            }
            val catalogAfter = store.loadWidgetTokenCatalog()
            val latestMints = store.resolveEffectiveWidgetWatchMints()
            val entries = latestMints.map { m ->
                catalogAfter[m] ?: WidgetTokenEntry(
                    mint = m,
                    symbol = if (m == "So11111111111111111111111111111111111111112") "SOL" else m.take(4).uppercase(),
                    name = if (m == "So11111111111111111111111111111111111111112") "Solana" else m.take(6),
                    imageUrl = null,
                    priceUsd = if (m == "So11111111111111111111111111111111111111112") _uiState.value.market.solPriceUsd else 0.0,
                    change24hPct = if (m == "So11111111111111111111111111111111111111112") _uiState.value.market.solChange24h else 0.0,
                )
            }
            _uiState.update {
                it.copy(
                    widgetWatchMints = latestMints,
                    widgetWatchEntries = entries,
                    widgetHasCustomPins = store.hasCustomWidgetMints(),
                )
            }
        }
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
            if (!store.hasCustomWidgetMints()) {
                refreshWidgetWatchEntries()
                VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
            }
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
                    if (!store.hasCustomWidgetMints()) {
                        refreshWidgetWatchEntries()
                        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
                    }
                },
            )
        } else {
            if (!store.hasCustomWidgetMints()) {
                refreshWidgetWatchEntries()
                VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = true)
            }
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
            state.exitPlans.forEach { add(it.tokenAddress) }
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
                    evaluateExitPlans(bundle.pools)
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
                        val solRow = bundle.tokens.firstOrNull { it.symbol.equals("SOL", ignoreCase = true) }
                        val solUsd = solRow?.prices?.get("USD")
                        if (solRow != null && solUsd != null && solUsd > 0.0) {
                            val derived = DisplayCurrency.entries.mapNotNull { cur ->
                                solRow.prices[cur.code]?.takeIf { it > 0.0 }?.let { cur.code to it / solUsd }
                            }.toMap()
                            store.saveUsdToFiatRates(derived)
                        }
                        _uiState.update { it.copy(fxRates = bundle, usdToFiatRates = store.loadUsdToFiatRates()) }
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
                activeSellExitBanner = null,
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

    /**
     * Opens Swap Sheet pre-flipped into SELL mode (TOKEN -> SOL) with the exact Exit Plan
     * sell percentage pre-filled from the user's connected wallet balance.
     */
    fun openSellSheet(
        mint: String,
        sellPercent: Int = 100,
        bannerLabel: String? = null,
    ) {
        val cleanMint = mint.trim()
        if (!SolanaMath.isValidBase58Address(cleanMint) || cleanMint == SOL_MINT) return
        HapticEngine.pulseTick(getApplication())
        if (_uiState.value.activeAuditMint != cleanMint) {
            openTokenAudit(cleanMint)
        }
        val cleanPct = sellPercent.coerceIn(10, 100)
        val held = connectedTokenBalance(cleanMint)
        val sellAmountStr = if (held != null && held > 0.0) {
            val rawAmt = BigDecimal.valueOf(held)
                .multiply(BigDecimal.valueOf(cleanPct / 100.0))
                .setScale(4, RoundingMode.DOWN)
                .stripTrailingZeros()
                .toPlainString()
            if (rawAmt == "0") "10" else rawAmt
        } else {
            "10"
        }
        _uiState.update {
            it.copy(
                showBuySheet = true,
                swapIsBuy = false,
                buySolInput = sellAmountStr,
                activeSellExitBanner = bannerLabel ?: "Exit plan: selling $cleanPct% to SOL",
                jupiterQuote = null,
                quoteError = null,
                quoteSecondsLeft = QUOTE_REFRESH_SECONDS,
                swapReceipt = null,
                swapProgressLabel = null,
                confirmHoneypotSwap = false,
            )
        }
        requestSwapQuote(cleanMint, isBuy = false, amountStr = sellAmountStr, slippageBps = _uiState.value.swapSlippageBps)
    }

    fun dismissBuySheet() {
        stopQuoteLoop()
        _uiState.update {
            it.copy(
                showBuySheet = false,
                activeSellExitBanner = null,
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
                activeSellExitBanner = null,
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
        val targetCluster = _uiState.value.solanaCluster
        _uiState.update { it.copy(isFetchingQuote = true, quoteError = null) }
        runCatching {
            apiClient.fetchJupiterQuoteRaw(
                proxyBaseUrl = _uiState.value.proxyUrl,
                inputMint = inputMint,
                outputMint = outputMint,
                rawAmount = rawAmt,
                slippageBps = slippageBps,
                cluster = targetCluster,
            )
        }.onSuccess { quote ->
            if (_uiState.value.solanaCluster != targetCluster) return@onSuccess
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
            if (_uiState.value.solanaCluster != targetCluster) return@onFailure
            _uiState.update {
                it.copy(
                    isFetchingQuote = false,
                    jupiterQuote = null,
                    quoteError = "No active swap route for this amount right now",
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
        if (!state.swapIsBuy) {
            val mint = state.tokenAudit?.tokenAddress ?: state.selectedPool?.tokenAddress ?: return
            val sym = state.tokenAudit?.symbol ?: state.selectedPool?.symbol ?: "token"
            val held = connectedTokenBalance(mint) ?: 0.0
            if (held <= 0.0 || bd.toDouble() > held + 1e-6) {
                showSnackbar(
                    "Insufficient $sym balance (${PriceFormatter.formatTokenQty(held)} $sym available)",
                    isError = true,
                )
                return
            }
            val solBal = state.solBalanceCluster ?: 0.0
            if (solBal < 0.00001) {
                showSnackbar("Need at least 0.00001 SOL to pay the Solana network fee", isError = true)
                return
            }
        }
        // Risk-calibrated inverted-safety guard for suspected honeypot / >=25% exit loss
        if (state.swapIsBuy && isCurrentTokenHighExitDanger()) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.CRITICAL)
            _uiState.update { it.copy(confirmHoneypotSwap = true) }
            return
        }
        val sym = state.tokenAudit?.symbol ?: state.selectedPool?.symbol ?: "token"
        val summary = if (state.swapIsBuy) {
            "Swap ${state.buySolInput} SOL to $sym"
        } else {
            "Swap ${state.buySolInput} $sym to SOL"
        }
        gateTransaction(summary) {
            executeInAppBuy(host)
        }
    }

    fun dismissHoneypotSwapDialog() {
        _uiState.update { it.copy(confirmHoneypotSwap = false) }
    }

    fun confirmHoneypotSwapOverride(host: ComponentActivity) {
        val state = _uiState.value
        val sym = state.tokenAudit?.symbol ?: state.selectedPool?.symbol ?: "token"
        _uiState.update { it.copy(confirmHoneypotSwap = false) }
        gateTransaction("Swap ${state.buySolInput} SOL to $sym") {
            executeInAppBuy(host)
        }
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
                swapProgressLabel = if (state.solanaCluster == "mainnet") {
                    "Building Jupiter transaction..."
                } else {
                    "Building Devnet swap transaction..."
                },
            )
        }
        try {
            val isMainnet = state.solanaCluster == "mainnet"
            val built = apiClient.buildJupiterSwapTx(
                proxyBaseUrl = state.proxyUrl,
                rawQuoteJson = quote.rawQuoteJson,
                userPublicKey = wallet,
                cluster = state.solanaCluster,
            )
            val txBytes: ByteArray = Base64.decode(built.swapTransactionBase64, Base64.DEFAULT)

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
            val tokenMintForReceipt = state.tokenAudit?.tokenAddress ?: state.selectedPool?.tokenAddress
            if (isBuy && !tokenMintForReceipt.isNullOrBlank()) {
                recentlyBoughtMints += tokenMintForReceipt
            }
            val tokenNameForReceipt = state.tokenAudit?.name ?: state.selectedPool?.name ?: symbol
            val tokenImgForReceipt = state.tokenAudit?.imageUrl ?: state.selectedPool?.imageUrl
            val entryPriceForReceipt = state.tokenAudit?.priceUsd?.takeIf { it > 0.0 }
                ?: state.selectedPool?.priceUsd?.takeIf { it > 0.0 }
                ?: livePrices.value[tokenMintForReceipt.orEmpty()]?.priceUsd
                ?: 0.0
            val liqForReceipt = state.tokenAudit?.totalLiquidityUsd?.takeIf { it > 0.0 }
                ?: state.selectedPool?.liquidityUsd
                ?: 0.0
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
                tokenAddress = tokenMintForReceipt,
                tokenSymbol = symbol,
                tokenName = tokenNameForReceipt,
                tokenImageUrl = tokenImgForReceipt,
                entryPriceUsd = entryPriceForReceipt,
                baselineLiquidityUsd = liqForReceipt,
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
                type = "SWAP",
                title = if (isBuy) "Swapped SOL -> $symbol" else "Swapped $symbol -> SOL",
                subtitle = if (isMainnet) "Jupiter ($routeText)" else routeText,
                amountSummary = "$inHuman -> $outHuman",
                feeSummary = "~0.000005 SOL",
                signatureBase58 = sigBase58,
                explorerUrl = solscanUrl,
                cluster = state.solanaCluster,
                status = "Submitted",
                timestampMs = System.currentTimeMillis(),
                walletAddress = wallet,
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
            scanOwnWalletCleanup(wallet)
            loadOwnWalletHistory(loadMore = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            val detail = e.message?.trim()?.takeIf { it.isNotBlank() && it.length <= 96 }
            showSnackbar(
                detail ?: if (state.solanaCluster == "mainnet") {
                    "Swap failed: check SOL balance or liquidity"
                } else {
                    "Devnet swap failed: request test SOL in Settings"
                },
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
        val expectedWallet = canonicalWalletAddress ?: _uiState.value.walletAddress
        val hadWallet = expectedWallet != null
        UnifiedClusterAuthorizationCache.clearRejectedAccountMismatch()
        val cachedClusterAddr = seekerConnect.authorization.value?.accounts?.firstOrNull()?.address
        if (expectedWallet != null && cachedClusterAddr != null && !cachedClusterAddr.equals(expectedWallet, ignoreCase = false)) {
            store.clearClusterAuthCache(getApplication(), _uiState.value.solanaCluster)
            seekerConnect.restore()
        }
        val startedAt = System.currentTimeMillis()
        return try {
            Log.i("VIGIL_MWA", "signAndSendTransactions bytes=${txBytes.size} hadWallet=$hadWallet")
            val sig = seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
            val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
            if (mismatch != null && expectedWallet != null && !mismatch.equals(expectedWallet, ignoreCase = false)) {
                store.clearClusterAuthCache(getApplication(), _uiState.value.solanaCluster)
                seekerConnect.restore()
            }
            sig
        } catch (e: SeekerConnectException) {
            val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
            if (mismatch != null && expectedWallet != null) {
                store.clearClusterAuthCache(getApplication(), _uiState.value.solanaCluster)
                seekerConnect.restore()
                throw IllegalStateException(
                    "Wallet app is active on ${PriceFormatter.shortAddress(mismatch, 4, 4)}. Switch to ${PriceFormatter.shortAddress(expectedWallet, 4, 4)} or reconnect in Settings.",
                )
            }
            val elapsed = System.currentTimeMillis() - startedAt
            Log.w("VIGIL_MWA", "signAndSend error code=${e.code} elapsedMs=$elapsed msg=${e.message}", e)
            val isStaleAuth = hadWallet &&
                e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED &&
                elapsed < 5_000L
            if (isStaleAuth) {
                // Wallet rejected an expired auth_token; SeekerConnect cleared it,
                // so retry once cleanly to open a fresh approval prompt instead of failing.
                Log.i("VIGIL_MWA", "Retrying signAndSendTransactions after stale auth clearance")
                seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
            } else {
                throw e
            }
        }
    }

    private fun handleSeekerException(e: SeekerConnectException, isTransaction: Boolean) {
        val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
        val expected = canonicalWalletAddress ?: _uiState.value.walletAddress
        if (mismatch != null && expected != null && !mismatch.equals(expected, ignoreCase = false)) {
            showSnackbar(
                "Wallet app is on ${PriceFormatter.shortAddress(mismatch, 4, 4)}. Switch to ${PriceFormatter.shortAddress(expected, 4, 4)} or reconnect in Settings.",
                isError = true,
            )
            return
        }
        val codeName = e.code.toString().uppercase(Locale.US)
        Log.e("VIGIL_MWA", "SeekerConnectException code=$codeName isTx=$isTransaction msg=${e.message}", e)
        when {
            codeName.contains("CANCEL") -> {
                // Per Seeker Connect spec: CANCELLED is normal user intent, stays silent.
            }
            codeName.contains("ASSOCIATION_FAILED") -> {
                showSnackbar(
                    if (isTransaction) {
                        "Could not connect to your wallet app. Unlock Phantom or Solflare and try again."
                    } else {
                        "Wallet connection timed out. Open Phantom or Solflare and retry."
                    },
                    isError = true,
                )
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
        val activeWallet = canonicalWalletAddress ?: _uiState.value.walletAddress.orEmpty()
        val stamped = if (receipt.walletAddress.isNotBlank()) receipt else receipt.copy(walletAddress = activeWallet)
        val next = (listOf(stamped) + _uiState.value.activityReceipts).take(30)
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
                            sendTransferReceipt = null,
                        )
                    }
                    pushSubScreen(VigilSubScreen.SEND_FLOW)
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
                                sendTransferReceipt = null,
                                skrLookupFeedback = "Resolved to ${PriceFormatter.shortAddress(res.address, 6, 6)}",
                                activePayDraft = baseDraft.copy(
                                    recipientAddress = res.address,
                                    recipientDomain = res.domain,
                                ),
                            )
                        }
                        pushSubScreen(VigilSubScreen.SEND_FLOW)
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
        _uiState.update {
            it.copy(
                showPaySheet = true,
                showReceiveSheet = false,
                sendTransferReceipt = null,
                recipientNeedsAtaCreation = false,
                isCheckingRecipientAta = false,
            )
        }
        pushSubScreen(VigilSubScreen.SEND_FLOW)
    }

    fun openSendFlowForMint(mint: String) {
        _uiState.update { it.copy(sendPreselectedMint = mint) }
        openPaySheet()
    }

    fun dismissPaySheet() {
        popSubScreenOf(VigilSubScreen.SEND_FLOW)
    }

    fun openReceiveSheet() {
        HapticEngine.pulseTick(getApplication())
        if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
        _uiState.update { it.copy(showReceiveSheet = true, showPaySheet = false) }
        pushSubScreen(VigilSubScreen.RECEIVE_FLOW)
    }

    fun dismissReceiveSheet() {
        popSubScreenOf(VigilSubScreen.RECEIVE_FLOW)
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
                sendTransferReceipt = null,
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
        pushSubScreen(VigilSubScreen.SEND_FLOW)
    }

    /**
     * Returns Native SOL plus all non-spam SPL / Token-2022 tokens held in the connected wallet
     * so SendFlowScreen supports full multi-asset transfers on Mainnet and Devnet.
     */
    fun availableSendAssets(): List<SendAssetOption> {
        val state = _uiState.value
        val ticks = livePrices.value
        val solPrice = ticks[SOL_MINT]?.priceUsd?.takeIf { it > 0.0 } ?: state.market.solPriceUsd
        val solBal = state.solBalanceCluster
            ?: state.ownWalletXray?.holdings?.firstOrNull { it.isNativeSol }?.balance
            ?: 0.0
        val solOption = SendAssetOption(
            mint = SOL_MINT,
            symbol = "SOL",
            name = "Solana",
            imageUrl = state.market.solImageUrl,
            balance = solBal,
            priceUsd = solPrice,
            isNativeSol = true,
        )
        val splOptions = state.ownWalletXray?.holdings
            .orEmpty()
            .filter { !it.isNativeSol && !it.isSpamOrDust && it.balance > 0.0 }
            .map { h ->
                val liveP = ticks[h.mint]?.priceUsd?.takeIf { it > 0.0 } ?: h.priceUsd
                SendAssetOption(
                    mint = h.mint,
                    symbol = h.symbol.ifBlank { h.mint.take(4).uppercase(Locale.US) },
                    name = h.name.ifBlank { h.symbol },
                    imageUrl = h.imageUrl,
                    balance = h.balance,
                    priceUsd = liveP,
                    isNativeSol = false,
                )
            }
            .sortedWith(compareByDescending<SendAssetOption> { it.valueUsd }.thenByDescending { it.balance })
        return listOf(solOption) + splOptions
    }

    fun resolveRecipientSkrInSend(domain: String, onResolved: (String?) -> Unit = {}) {
        val clean = domain.trim().lowercase(Locale.US)
        if (!clean.endsWith(".skr") || clean.length <= 4) {
            onResolved(null)
            return
        }
        skrResolveJob?.cancel()
        skrResolveJob = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingSkr = true, skrLookupFeedback = "Looking up $clean...") }
            val resolved = runCatching { apiClient.resolveSkrForward(_uiState.value.proxyUrl, clean) }.getOrNull()
            if (resolved?.address != null && SolanaMath.isValidBase58Address(resolved.address)) {
                _uiState.update {
                    it.copy(
                        isResolvingSkr = false,
                        skrLookupFeedback = "Resolved to ${PriceFormatter.shortAddress(resolved.address, 6, 6)}",
                    )
                }
                onResolved(resolved.address)
            } else {
                _uiState.update {
                    it.copy(
                        isResolvingSkr = false,
                        skrLookupFeedback = "$clean is not registered on Solana",
                    )
                }
                onResolved(null)
            }
        }
    }

    fun checkRecipientAtaStatus(recipientInput: String, asset: SendAssetOption) {
        ataCheckJob?.cancel()
        val state = _uiState.value
        val sender = state.walletAddress
        val cleanInput = recipientInput.trim()
        if (asset.isNativeSol || sender == null || cleanInput.isBlank()) {
            _uiState.update { it.copy(isCheckingRecipientAta = false, recipientNeedsAtaCreation = false) }
            return
        }
        val isSkr = cleanInput.endsWith(".skr", ignoreCase = true) && cleanInput.length > 4
        if (!isSkr && !SolanaMath.isValidBase58Address(cleanInput)) {
            _uiState.update { it.copy(isCheckingRecipientAta = false, recipientNeedsAtaCreation = false) }
            return
        }
        val cluster = state.solanaCluster
        val isDevnet = cluster == "devnet"
        val rpcUrl = if (isDevnet) SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        ataCheckJob = viewModelScope.launch {
            _uiState.update { it.copy(isCheckingRecipientAta = true) }
            val needsAta = runCatching {
                val targetOwner = if (isSkr) {
                    apiClient.resolveSkrForward(state.proxyUrl, cleanInput).address
                } else {
                    cleanInput
                } ?: return@runCatching false
                if (!SolanaMath.isValidBase58Address(targetOwner) || targetOwner == sender) return@runCatching false
                val senderAcct = rpcClient.resolveSenderSplAccount(sender, asset.mint, rpcUrl, isDevnet)
                    ?: return@runCatching false
                val recipientAta = SolanaRpcClient.findAssociatedTokenAddress(
                    ownerBase58 = targetOwner,
                    mintBase58 = senderAcct.onChainMint,
                    tokenProgramBase58 = senderAcct.tokenProgramId,
                )
                !rpcClient.accountExists(recipientAta, rpcUrl)
            }.getOrDefault(false)
            _uiState.update {
                it.copy(
                    isCheckingRecipientAta = false,
                    recipientNeedsAtaCreation = needsAta,
                )
            }
        }
    }

    fun clearSendTransferReceipt() {
        _uiState.update { it.copy(sendTransferReceipt = null) }
    }

    private fun touchContactLastUsed(rawInput: String, resolvedAddress: String) {
        val now = System.currentTimeMillis()
        val existing = _uiState.value.addressBookContacts
        var changed = false
        val updated = existing.map { c ->
            val matches = c.addressOrDomain.equals(rawInput, ignoreCase = true) ||
                c.addressOrDomain.equals(resolvedAddress, ignoreCase = false) ||
                c.resolvedAddress.equals(resolvedAddress, ignoreCase = false)
            if (matches) {
                changed = true
                c.copy(resolvedAddress = resolvedAddress, lastUsedAtMs = now)
            } else {
                c
            }
        }
        if (changed) {
            store.saveAddressBookContacts(updated)
            _uiState.update { it.copy(addressBookContacts = store.loadAddressBookContacts()) }
        }
    }

    fun executeAssetTransfer(
        host: ComponentActivity,
        asset: SendAssetOption,
        recipientInput: String,
        tokenAmount: Double,
        memoNote: String,
    ) {
        val state = _uiState.value
        if (state.txInFlight) return
        val sender = state.walletAddress
        if (sender == null) {
            showSnackbar("Connect your wallet first to send", isError = true)
            connectWallet(host)
            return
        }
        val trimmed = recipientInput.trim()
        val isSkr = trimmed.endsWith(".skr", ignoreCase = true) && trimmed.length > 4
        if (!isSkr && !SolanaMath.isValidBase58Address(trimmed)) {
            showSnackbar("Enter a valid Solana wallet address or .skr name", isError = true)
            return
        }
        if (trimmed == sender) {
            showSnackbar("Cannot send to your own connected wallet address", isError = true)
            return
        }
        val bdAmount = BigDecimal.valueOf(tokenAmount)
        if (!tokenAmount.isFinite() || bdAmount <= BigDecimal.ZERO) {
            showSnackbar("Enter a positive amount to send", isError = true)
            return
        }
        if (asset.isNativeSol) {
            if (SolanaMath.isBelowRentExempt(bdAmount)) {
                showSnackbar("Minimum transfer is 0.00089 SOL (Solana rent-exempt floor)", isError = true)
                return
            }
            if (!SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, bdAmount)) {
                showSnackbar("Insufficient SOL balance (keep 0.005 SOL for network fee)", isError = true)
                return
            }
        } else {
            if (tokenAmount > asset.balance * 1.000001 + 1e-8) {
                showSnackbar("Insufficient ${asset.symbol} balance", isError = true)
                return
            }
            val solBal = state.solBalanceCluster ?: 0.0
            val minSolNeeded = if (state.recipientNeedsAtaCreation) 0.00206 else 0.00001
            if (solBal < minSolNeeded) {
                showSnackbar(
                    if (state.recipientNeedsAtaCreation) {
                        "Need at least 0.0021 SOL to create recipient's ${asset.symbol} token account"
                    } else {
                        "Need at least 0.00001 SOL to pay the Solana network fee"
                    },
                    isError = true,
                )
                return
            }
        }

        val recLabel = if (isSkr) trimmed else PriceFormatter.shortAddress(trimmed, 4, 4)
        val summary = "Send ${PriceFormatter.formatTokenQty(tokenAmount)} ${asset.symbol} to $recLabel"
        gateTransaction(summary) {
            executeAssetTransferInternal(host, asset, trimmed, tokenAmount, memoNote)
        }
    }

    private fun executeAssetTransferInternal(
        host: ComponentActivity,
        asset: SendAssetOption,
        recipientInput: String,
        tokenAmount: Double,
        memoNote: String,
    ) = host.lifecycleScope.launch {
        val state = _uiState.value
        if (state.txInFlight) return@launch
        val sender = state.walletAddress ?: return@launch
        val bdAmount = BigDecimal.valueOf(tokenAmount)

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
                showSnackbar("Cannot send to your own connected wallet address", isError = true)
                return@launch
            }

            val isMainnet = state.solanaCluster == "mainnet"
            val isDevnet = !isMainnet
            val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
            val cleanMemo = memoNote.trim()
            val feeSummary: String

            val txBytes: ByteArray = if (asset.isNativeSol) {
                val lamports = SolanaMath.solToLamports(bdAmount)
                val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
                feeSummary = "~0.000005 SOL network fee"
                SolanaRpcClient.buildSolTransferWithMemoTransaction(
                    feePayerBase58 = sender,
                    recipientBase58 = resolvedRecipient,
                    lamports = lamports,
                    recentBlockhashBase58 = blockhash,
                    memoText = cleanMemo.ifBlank { "VIGIL Seeker Pay" },
                )
            } else {
                val senderAcct = rpcClient.resolveSenderSplAccount(sender, asset.mint, rpcUrl, isDevnet)
                    ?: run {
                        showSnackbar(
                            "No funded ${asset.symbol} token account found on ${if (isMainnet) "Mainnet" else "Devnet"}",
                            isError = true,
                        )
                        return@launch
                    }
                val computedRaw = SolanaMath.uiToRawUnits(bdAmount, senderAcct.decimals)
                val rawToSend = when {
                    computedRaw <= java.math.BigInteger.ZERO -> {
                        showSnackbar("Amount is smaller than 1 base unit of ${asset.symbol}", isError = true)
                        return@launch
                    }
                    computedRaw <= senderAcct.rawAmount -> computedRaw
                    // Allow clean "Max" rounding tolerance within 0.001% without failing on-chain
                    computedRaw.subtract(senderAcct.rawAmount).multiply(java.math.BigInteger.valueOf(100_000L)) <= senderAcct.rawAmount ->
                        senderAcct.rawAmount
                    else -> {
                        showSnackbar("Insufficient on-chain ${asset.symbol} balance", isError = true)
                        return@launch
                    }
                }
                val recipientAta = SolanaRpcClient.findAssociatedTokenAddress(
                    ownerBase58 = resolvedRecipient,
                    mintBase58 = senderAcct.onChainMint,
                    tokenProgramBase58 = senderAcct.tokenProgramId,
                )
                val needsAta = !rpcClient.accountExists(recipientAta, rpcUrl)
                if (needsAta) {
                    val liveSol = runCatching { rpcClient.getSolBalance(sender, rpcUrl) }.getOrNull()
                        ?: (state.solBalanceCluster ?: 0.0)
                    if (liveSol < 0.00205) {
                        showSnackbar(
                            "Recipient needs a new ${asset.symbol} token account (~0.00204 SOL rent)",
                            isError = true,
                        )
                        return@launch
                    }
                }
                feeSummary = if (needsAta) {
                    "~0.00204 SOL recipient token account + network fee"
                } else {
                    "~0.000005 SOL network fee"
                }
                val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
                SolanaRpcClient.buildSplTokenTransferTransaction(
                    senderBase58 = sender,
                    recipientOwnerBase58 = resolvedRecipient,
                    mintBase58 = senderAcct.onChainMint,
                    sourceTokenAccountBase58 = senderAcct.tokenAccount,
                    tokenProgramBase58 = senderAcct.tokenProgramId,
                    rawAmount = rawToSend,
                    decimals = senderAcct.decimals,
                    createRecipientAta = needsAta,
                    recentBlockhashBase58 = blockhash,
                    memoText = cleanMemo.takeIf { it.isNotEmpty() },
                )
            }

            val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseConfirm(getApplication())

            touchContactLastUsed(trimmed, resolvedRecipient)

            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
            val matchedContact = _uiState.value.addressBookContacts.firstOrNull {
                it.addressOrDomain.equals(trimmed, ignoreCase = true) ||
                    it.addressOrDomain.equals(resolvedRecipient, ignoreCase = false) ||
                    it.resolvedAddress.equals(resolvedRecipient, ignoreCase = false)
            }
            val recipientLabel = when {
                matchedContact != null -> matchedContact.name
                trimmed.endsWith(".skr", ignoreCase = true) -> trimmed
                else -> PriceFormatter.shortAddress(resolvedRecipient, 6, 4)
            }
            val fiatValUsd = tokenAmount * asset.priceUsd
            val fiatFormatted = if (fiatValUsd > 0.0) {
                PriceFormatter.formatDisplayPrice(
                    usdPrice = fiatValUsd,
                    currency = state.displayCurrency,
                    usdToFiatRate = state.usdToDisplayRate,
                )
            } else {
                ""
            }

            val receipt = SendTransferReceipt(
                assetSymbol = asset.symbol,
                assetName = asset.name,
                assetImageUrl = asset.imageUrl,
                isNativeSol = asset.isNativeSol,
                tokenAmount = tokenAmount,
                fiatFormatted = fiatFormatted,
                recipientLabel = recipientLabel,
                recipientAddress = resolvedRecipient,
                memo = cleanMemo,
                feeSummary = feeSummary,
                cluster = if (isMainnet) "Mainnet" else "Devnet",
                signatureBase58 = sigBase58,
                explorerUrl = solscanUrl,
                status = "Confirming on Solana...",
                isConfirmed = false,
            )

            val activityId = "pay_${System.currentTimeMillis()}"
            prependActivityReceipt(
                ActivityReceipt(
                    id = activityId,
                    type = "PAY",
                    title = "Sent ${asset.symbol} to $recipientLabel",
                    subtitle = cleanMemo.ifBlank { if (asset.isNativeSol) "Solana Transfer" else "${asset.name} Transfer" },
                    amountSummary = "-${PriceFormatter.formatTokenQty(tokenAmount)} ${asset.symbol}",
                    feeSummary = feeSummary,
                    signatureBase58 = sigBase58,
                    explorerUrl = solscanUrl,
                    cluster = state.solanaCluster,
                    status = "Submitted",
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            _uiState.update {
                it.copy(
                    activePayDraft = null,
                    sendTransferReceipt = receipt,
                    txInFlight = false,
                    isWalletBusy = false,
                )
            }

            val conf = rpcClient.pollSignatureConfirmation(sigBase58, rpcUrl, timeoutMs = 28_000L)
            val finalStatus = when (conf) {
                SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
            }
            updateActivityReceiptStatus(activityId, finalStatus)
            _uiState.update { s ->
                val updated = s.sendTransferReceipt?.takeIf { it.signatureBase58 == sigBase58 }?.copy(
                    status = finalStatus,
                    isConfirmed = conf == SolanaRpcClient.TxConfirmation.CONFIRMED,
                )
                s.copy(sendTransferReceipt = updated ?: s.sendTransferReceipt)
            }
            refreshWalletState(sender)
            scanOwnWalletProtection(sender)
            scanOwnWalletCleanup(sender)
            loadOwnWalletHistory(loadMore = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            val detail = e.message?.trim()?.takeIf { it.isNotBlank() && it.length <= 96 }
            showSnackbar(detail ?: "Transfer failed: check balance and network", isError = true)
        } finally {
            _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
        }
    }

    fun executeSolanaPayment(
        host: ComponentActivity,
        recipientInput: String,
        solAmount: Double,
        memoNote: String,
    ) {
        val solAsset = availableSendAssets().first()
        executeAssetTransfer(
            host = host,
            asset = solAsset,
            recipientInput = recipientInput,
            tokenAmount = solAmount,
            memoNote = memoNote,
        )
    }

    // ---- Wallet Cleanup: Native SOL Rent Reclaimer & SPL Approval Revoker ----

    private fun buildCleanupKnownMetaMap(): Map<String, SolanaRpcClient.CleanupTokenMeta> {
        val state = _uiState.value
        val ticks = livePrices.value
        val map = HashMap<String, SolanaRpcClient.CleanupTokenMeta>()
        state.feedStates.values.forEach { tab ->
            tab.items.forEach { p ->
                if (p.tokenAddress.isNotBlank()) {
                    val liveP = ticks[p.tokenAddress]?.priceUsd?.takeIf { it > 0.0 } ?: p.priceUsd
                    map[p.tokenAddress] = SolanaRpcClient.CleanupTokenMeta(
                        symbol = p.symbol.uppercase(Locale.US),
                        name = p.name,
                        priceUsd = liveP,
                        imageUrl = p.imageUrl,
                    )
                }
            }
            tab.stocks.forEach { s ->
                val m = s.tokenAddress
                if (!m.isNullOrBlank()) {
                    val liveP = ticks[m]?.priceUsd?.takeIf { it > 0.0 } ?: s.priceUsd
                    map[m] = SolanaRpcClient.CleanupTokenMeta(
                        symbol = s.symbol.uppercase(Locale.US),
                        name = s.name,
                        priceUsd = liveP,
                        imageUrl = s.imageUrl,
                    )
                }
            }
        }
        state.ownWalletXray?.holdings?.forEach { h ->
            if (h.mint.isNotBlank()) {
                val liveP = ticks[h.mint]?.priceUsd?.takeIf { it > 0.0 } ?: h.priceUsd
                map[h.mint] = SolanaRpcClient.CleanupTokenMeta(
                    symbol = h.symbol.uppercase(Locale.US),
                    name = h.name,
                    priceUsd = liveP,
                    imageUrl = h.imageUrl,
                )
            }
        }
        val solPrice = ticks[SOL_MINT]?.priceUsd?.takeIf { it > 0.0 } ?: state.market.solPriceUsd
        map[SOL_MINT] = SolanaRpcClient.CleanupTokenMeta(
            symbol = "SOL",
            name = "Wrapped SOL",
            priceUsd = solPrice,
            imageUrl = state.market.solImageUrl,
        )
        return map
    }

    fun scanOwnWalletCleanup(address: String = _uiState.value.walletAddress.orEmpty()) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val cluster = _uiState.value.solanaCluster
        val rpcUrl = if (cluster == "mainnet") SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
        cleanupScanJob?.cancel()
        cleanupScanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningCleanup = true, cleanupError = null) }
            runCatching {
                val knownMeta = buildCleanupKnownMetaMap()
                val baseReport = rpcClient.scanWalletCleanup(
                    address = clean,
                    rpcUrl = rpcUrl,
                    network = cluster,
                    knownMeta = knownMeta,
                )

                // Enrich unknown mints on Mainnet with CoinGecko Pro symbol, name, logo & priceUsd
                val mintsToEnrich = buildList {
                    baseReport.activeApprovals.forEach { a ->
                        if (a.priceUsd <= 0.0 || a.imageUrl == null) add(a.mint)
                    }
                    baseReport.emptyAccounts.forEach { e ->
                        if (e.imageUrl == null) add(e.mint)
                    }
                }.distinct().take(30)

                val devnetMirrorMap = if (cluster == "devnet" && mintsToEnrich.isNotEmpty()) {
                    runCatching {
                        rpcClient.resolveDevnetMirrorMints(mintsToEnrich, SolanaRpcClient.DEVNET_RPC)
                    }.getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
                val lookupMints = mintsToEnrich.map { devnetMirrorMap[it] ?: it }.distinct()

                val rawSnapshots = if (lookupMints.isNotEmpty()) {
                    runCatching {
                        apiClient.fetchMultiTokenSnapshots(
                            proxyBaseUrl = _uiState.value.proxyUrl,
                            mints = lookupMints,
                            network = "mainnet",
                        )
                    }.getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
                val snapshots = if (devnetMirrorMap.isEmpty()) {
                    rawSnapshots
                } else {
                    buildMap {
                        putAll(rawSnapshots)
                        for ((devnetMint, mainnetMint) in devnetMirrorMap) {
                            rawSnapshots[mainnetMint]?.let { put(devnetMint, it) }
                        }
                    }
                }

                if (snapshots.isEmpty()) {
                    baseReport
                } else {
                    val enrichedEmpty = baseReport.emptyAccounts.map { item ->
                        val snap = snapshots[item.mint] ?: return@map item
                        item.copy(
                            symbol = snap.symbol?.uppercase(Locale.US) ?: item.symbol,
                            name = snap.name ?: item.name,
                            imageUrl = snap.imageUrl ?: item.imageUrl,
                        )
                    }
                    val enrichedApprovals = baseReport.activeApprovals.map { item ->
                        val snap = snapshots[item.mint] ?: return@map item
                        val resolvedPrice = snap.priceUsd.takeIf { it > 0.0 } ?: item.priceUsd
                        val exposedUsd = minOf(item.delegatedUiAmount, item.heldUiBalance) * resolvedPrice
                        item.copy(
                            symbol = snap.symbol?.uppercase(Locale.US) ?: item.symbol,
                            name = snap.name ?: item.name,
                            imageUrl = snap.imageUrl ?: item.imageUrl,
                            priceUsd = resolvedPrice,
                            exposedNowUsd = exposedUsd,
                        )
                    }.sortedWith(
                        compareByDescending<TokenDelegateApprovalItem> { it.exposedNowUsd }
                            .thenByDescending { it.heldUiBalance }
                            .thenBy { it.symbol },
                    )
                    baseReport.copy(
                        emptyAccounts = enrichedEmpty,
                        activeApprovals = enrichedApprovals,
                        totalExposedNowUsd = enrichedApprovals.sumOf { it.exposedNowUsd },
                    )
                }
            }.onSuccess { report ->
                if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != cluster) {
                    return@onSuccess
                }
                _uiState.update { prev ->
                    val availableIds = report.emptyAccounts.map { it.tokenAccountAddress }.toSet()
                    val retainedSelection = prev.selectedEmptyAccountAddresses.intersect(availableIds)
                    val nextSelection = if (retainedSelection.isNotEmpty()) {
                        retainedSelection.take(SolanaRpcClient.MAX_CLEANUP_BATCH).toSet()
                    } else {
                        report.emptyAccounts
                            .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
                            .map { it.tokenAccountAddress }
                            .toSet()
                    }
                    prev.copy(
                        walletCleanupReport = report,
                        isScanningCleanup = false,
                        cleanupError = null,
                        selectedEmptyAccountAddresses = nextSelection,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != cluster) {
                    return@onFailure
                }
                _uiState.update {
                    it.copy(
                        isScanningCleanup = false,
                        cleanupError = "Could not scan token accounts right now",
                    )
                }
            }
        }
    }

    fun openWalletCleanupSheet(preferApprovals: Boolean = false) {
        val state = _uiState.value
        if (state.walletAddress == null) {
            showSnackbar("Connect your wallet first to scan accounts")
            return
        }
        HapticEngine.pulseTick(getApplication())
        val report = state.walletCleanupReport
        val defaultTab = when {
            preferApprovals -> 1
            report != null && report.emptyAccounts.isEmpty() && report.activeApprovals.isNotEmpty() -> 1
            else -> 0
        }
        _uiState.update {
            it.copy(
                showWalletCleanupSheet = true,
                cleanupActiveSection = defaultTab,
            )
        }
        if (report == null && !state.isScanningCleanup) {
            scanOwnWalletCleanup(state.walletAddress)
        }
    }

    fun dismissWalletCleanupSheet() {
        _uiState.update { it.copy(showWalletCleanupSheet = false) }
    }

    fun selectCleanupSection(section: Int) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(cleanupActiveSection = section.coerceIn(0, 1)) }
    }

    fun toggleEmptyAccountSelection(tokenAccountAddress: String) {
        val current = _uiState.value.selectedEmptyAccountAddresses
        if (tokenAccountAddress in current) {
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(selectedEmptyAccountAddresses = current - tokenAccountAddress) }
        } else {
            if (current.size >= SolanaRpcClient.MAX_CLEANUP_BATCH) {
                showSnackbar("Up to ${SolanaRpcClient.MAX_CLEANUP_BATCH} accounts can be closed per Solana transaction")
                return
            }
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(selectedEmptyAccountAddresses = current + tokenAccountAddress) }
        }
    }

    fun toggleSelectBatchEmptyAccounts() {
        val report = _uiState.value.walletCleanupReport ?: return
        val topBatch = report.emptyAccounts
            .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
            .map { it.tokenAccountAddress }
            .toSet()
        HapticEngine.pulseTick(getApplication())
        _uiState.update { prev ->
            val next = if (prev.selectedEmptyAccountAddresses == topBatch && topBatch.isNotEmpty()) {
                emptySet()
            } else {
                topBatch
            }
            prev.copy(selectedEmptyAccountAddresses = next)
        }
    }

    fun requestReclaimSelectedRent() {
        val state = _uiState.value
        if (state.txInFlight) return
        if (state.walletAddress == null) {
            showSnackbar("Connect your wallet first", isError = true)
            return
        }
        val report = state.walletCleanupReport ?: return
        val selected = report.emptyAccounts.filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
        if (selected.isEmpty()) {
            showSnackbar("Select at least one empty account to close")
            return
        }
        val solBal = state.solBalanceCluster
        if (solBal != null && solBal < 0.00001) {
            showSnackbar("Need at least 0.00001 SOL to pay the Solana network fee", isError = true)
            return
        }
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(confirmReclaimRent = true) }
    }

    fun dismissReclaimRentDialog() {
        _uiState.update { it.copy(confirmReclaimRent = false) }
    }

    fun requestRevokeSingleApproval(item: TokenDelegateApprovalItem) {
        val state = _uiState.value
        if (state.txInFlight) return
        if (item.isFrozen) {
            showSnackbar("This token account is frozen by its issuer and cannot be modified", isError = true)
            return
        }
        val solBal = state.solBalanceCluster
        if (solBal != null && solBal < 0.00001) {
            showSnackbar("Need at least 0.00001 SOL to pay the Solana network fee", isError = true)
            return
        }
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(confirmRevokeApproval = item) }
    }

    fun dismissRevokeApprovalDialog() {
        _uiState.update { it.copy(confirmRevokeApproval = null) }
    }

    fun requestRevokeAllApprovals() {
        val state = _uiState.value
        if (state.txInFlight) return
        val revocable = state.walletCleanupReport?.revocableApprovals.orEmpty()
        if (revocable.isEmpty()) return
        val solBal = state.solBalanceCluster
        if (solBal != null && solBal < 0.00001) {
            showSnackbar("Need at least 0.00001 SOL to pay the Solana network fee", isError = true)
            return
        }
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(confirmRevokeAllApprovals = true) }
    }

    fun dismissRevokeAllApprovalsDialog() {
        _uiState.update { it.copy(confirmRevokeAllApprovals = false) }
    }

    fun executeReclaimSolRent(host: ComponentActivity) {
        val state = _uiState.value
        _uiState.update { it.copy(confirmReclaimRent = false) }
        if (state.txInFlight) return
        val report = state.walletCleanupReport ?: return
        val batch = report.emptyAccounts
            .filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
            .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
        if (batch.isEmpty()) return
        val solStr = String.format(Locale.US, "%.4f", batch.sumOf { it.lamports }.toDouble() / 1_000_000_000.0)
        gateTransaction("Claim +$solStr SOL rent (${batch.size} accounts)") {
            executeReclaimSolRentInternal(host)
        }
    }

    private fun executeReclaimSolRentInternal(host: ComponentActivity) = host.lifecycleScope.launch {
        val state = _uiState.value
        if (state.txInFlight) return@launch
        val wallet = state.walletAddress ?: return@launch
        val report = state.walletCleanupReport ?: return@launch
        val batch = report.emptyAccounts
            .filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
            .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
        if (batch.isEmpty()) return@launch

        _uiState.update { it.copy(txInFlight = true, isWalletBusy = true) }
        try {
            // Allow AlertDialog window to fully finish dismissing so MWA intent launcher keeps focus
            delay(150L)
            val isMainnet = state.solanaCluster == "mainnet"
            val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
            val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
            val txBytes = SolanaRpcClient.buildCloseEmptyAccountsTransaction(
                feePayerBase58 = wallet,
                accounts = batch,
                recentBlockhashBase58 = blockhash,
            )
            Log.i("VIGIL_MWA", "Claim rent built tx=${txBytes.size}B accounts=${batch.size} blockhash=${blockhash.take(8)}")
            val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseConfirm(getApplication())

            val reclaimedLamports = batch.sumOf { it.lamports }
            val reclaimedSol = reclaimedLamports.toDouble() / 1_000_000_000.0
            val formattedSol = String.format(Locale.US, "%.4f", reclaimedSol)
            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
            val closedSymbols = batch.map { it.symbol }.distinct().take(3).joinToString(", ")

            val activityId = "rent_${System.currentTimeMillis()}"
            prependActivityReceipt(
                ActivityReceipt(
                    id = activityId,
                    type = "RENT_CLAIM",
                    title = "Claimed SOL rent (${batch.size} ${if (batch.size == 1) "account" else "accounts"})",
                    subtitle = closedSymbols.ifBlank { "Closed empty token accounts" },
                    amountSummary = "+$formattedSol SOL",
                    feeSummary = "~0.000005 SOL",
                    signatureBase58 = sigBase58,
                    explorerUrl = solscanUrl,
                    cluster = state.solanaCluster,
                    status = "Submitted",
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            showSnackbar("Claiming +$formattedSol SOL on Solana...")

            val conf = rpcClient.pollSignatureConfirmation(sigBase58, rpcUrl, timeoutMs = 25_000L)
            val finalStatus = when (conf) {
                SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
            }
            updateActivityReceiptStatus(activityId, finalStatus)
            if (conf == SolanaRpcClient.TxConfirmation.FAILED) {
                showSnackbar("Rent claim failed on-chain", isError = true)
            } else {
                showSnackbar("Reclaimed +$formattedSol SOL directly to your wallet")
            }
            refreshWalletState(wallet)
            scanOwnWalletCleanup(wallet)
            scanOwnWalletProtection(wallet)
            loadOwnWalletHistory(loadMore = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            Log.e("VIGIL_MWA", "Claim rent failed msg=${e.message}", e)
            val shortReason = e.message?.trim()?.take(48)?.takeIf { it.isNotBlank() }
            showSnackbar(
                if (shortReason != null) "Claim rent error: $shortReason"
                else "Could not reclaim rent right now",
                isError = true,
            )
        } finally {
            _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
        }
    }

    fun executeRevokeApprovals(
        host: ComponentActivity,
        singleTarget: TokenDelegateApprovalItem? = null,
    ) {
        val state = _uiState.value
        val resolvedSingle = singleTarget ?: state.confirmRevokeApproval
        _uiState.update {
            it.copy(
                confirmRevokeApproval = null,
                confirmRevokeAllApprovals = false,
            )
        }
        if (state.txInFlight) return
        val report = state.walletCleanupReport ?: return
        val batch = if (resolvedSingle != null) {
            listOf(resolvedSingle).filterNot { it.isFrozen }
        } else {
            report.revocableApprovals.take(SolanaRpcClient.MAX_CLEANUP_BATCH)
        }
        if (batch.isEmpty()) return
        val summary = if (batch.size == 1) {
            "Revoke ${batch.first().symbol} delegate approval"
        } else {
            "Revoke ${batch.size} token delegate approvals"
        }
        gateTransaction(summary) {
            executeRevokeApprovalsInternal(host, resolvedSingle)
        }
    }

    private fun executeRevokeApprovalsInternal(
        host: ComponentActivity,
        resolvedSingle: TokenDelegateApprovalItem?,
    ) = host.lifecycleScope.launch {
        val state = _uiState.value
        if (state.txInFlight) return@launch
        val wallet = state.walletAddress ?: return@launch
        val report = state.walletCleanupReport ?: return@launch
        val batch = if (resolvedSingle != null) {
            listOf(resolvedSingle).filterNot { it.isFrozen }
        } else {
            report.revocableApprovals.take(SolanaRpcClient.MAX_CLEANUP_BATCH)
        }
        if (batch.isEmpty()) return@launch

        _uiState.update { it.copy(txInFlight = true, isWalletBusy = true) }
        try {
            delay(150L)
            val isMainnet = state.solanaCluster == "mainnet"
            val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
            val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
            val txBytes = SolanaRpcClient.buildRevokeApprovalsTransaction(
                feePayerBase58 = wallet,
                approvals = batch,
                recentBlockhashBase58 = blockhash,
            )
            Log.i("VIGIL_MWA", "Revoke approvals built tx=${txBytes.size}B count=${batch.size}")
            val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseConfirm(getApplication())

            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
            val titleText = if (batch.size == 1) {
                "Revoked ${batch.first().symbol} approval"
            } else {
                "Revoked ${batch.size} token approvals"
            }
            val subText = batch.map { it.symbol }.distinct().take(3).joinToString(", ")

            val activityId = "revoke_${System.currentTimeMillis()}"
            prependActivityReceipt(
                ActivityReceipt(
                    id = activityId,
                    type = "REVOKE",
                    title = titleText,
                    subtitle = subText,
                    amountSummary = "Delegate access removed",
                    feeSummary = "~0.000005 SOL",
                    signatureBase58 = sigBase58,
                    explorerUrl = solscanUrl,
                    cluster = state.solanaCluster,
                    status = "Submitted",
                    timestampMs = System.currentTimeMillis(),
                ),
            )
            showSnackbar("Revoking delegate access on Solana...")

            val conf = rpcClient.pollSignatureConfirmation(sigBase58, rpcUrl, timeoutMs = 25_000L)
            val finalStatus = when (conf) {
                SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
            }
            updateActivityReceiptStatus(activityId, finalStatus)
            if (conf == SolanaRpcClient.TxConfirmation.FAILED) {
                showSnackbar("Approval revoke failed on-chain", isError = true)
            } else {
                showSnackbar(titleText)
            }
            refreshWalletState(wallet)
            scanOwnWalletCleanup(wallet)
            loadOwnWalletHistory(loadMore = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            Log.e("VIGIL_MWA", "Revoke approval failed msg=${e.message}", e)
            showSnackbar("Could not revoke approval right now", isError = true)
        } finally {
            _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
        }
    }

    // ---- Connected Wallet Auto-Scan & External Wallet Lookup ----

    fun scanOwnWalletProtection(address: String = _uiState.value.walletAddress.orEmpty()) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val targetCluster = _uiState.value.solanaCluster
        ownWalletScanJob?.cancel()
        ownWalletScanJob = viewModelScope.launch {
            _uiState.update { it.copy(isScanningOwnWallet = true, ownWalletError = null) }
            runCatching { apiClient.scanWalletXray(_uiState.value.proxyUrl, clean, targetCluster) }
                .onSuccess { res ->
                    if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                        return@onSuccess
                    }
                    _uiState.update { it.copy(ownWalletXray = res, isScanningOwnWallet = false, ownWalletError = null) }
                    VigilHomeWidgetProvider.syncOwnWalletToWidget(
                        context = getApplication(),
                        address = clean,
                        cluster = targetCluster,
                        skrDomain = _uiState.value.walletSkrDomain,
                        xray = res,
                    )
                    syncSubscribedMints()
                }
                .onFailure { err ->
                    if (err is CancellationException) throw err
                    if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                        return@onFailure
                    }
                    _uiState.update {
                        it.copy(
                            isScanningOwnWallet = false,
                            ownWalletError = "Could not scan wallet holdings right now",
                        )
                    }
                }
        }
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
        val targetCluster = current.solanaCluster
        if (loadMore && (current.isLoadingMoreOwnHistory || !current.ownHistoryHasMore || current.ownHistoryNextBefore.isNullOrBlank())) {
            return
        }
        val beforeCursor = if (loadMore) current.ownHistoryNextBefore else null
        if (!loadMore) {
            ownHistoryJob?.cancel()
        }
        ownHistoryJob = viewModelScope.launch {
            _uiState.update {
                if (loadMore) it.copy(isLoadingMoreOwnHistory = true, ownHistoryError = null)
                else it.copy(isLoadingOwnHistory = true, ownHistoryError = null)
            }
            runCatching {
                fetchMergedArchivalHistoryPage(
                    address = clean,
                    network = targetCluster,
                    limit = 20,
                    before = beforeCursor,
                )
            }.onSuccess { page ->
                if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                    return@onSuccess
                }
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
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                    return@onFailure
                }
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
        UnifiedClusterAuthorizationCache.explicitConnectInProgress = true
        UnifiedClusterAuthorizationCache.clearRejectedAccountMismatch()
        try {
            seekerConnect.connect(host)
            val connectedAddr = seekerConnect.authorization.value
                ?.accounts
                ?.firstOrNull()
                ?.address
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            if (connectedAddr != null) {
                canonicalWalletAddress = connectedAddr
                store.saveConnectedWalletAddress(connectedAddr)
                purgeOwnWalletFromWatchState(connectedAddr)
                _uiState.update {
                    it.copy(
                        walletAddress = connectedAddr,
                        sgt = it.sgt.copy(address = connectedAddr),
                    )
                }
                seedOwnWalletGuardBaselineQuietly(connectedAddr, _uiState.value.solanaCluster)
                refreshWalletState(connectedAddr)
                scanOwnWalletProtection(connectedAddr)
                scanOwnWalletCleanup(connectedAddr)
            }
            HapticEngine.pulseTick(getApplication())
            showSnackbar("Wallet connected")
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = false)
        } catch (e: Exception) {
            showSnackbar("Could not connect wallet", isError = true)
        } finally {
            UnifiedClusterAuthorizationCache.explicitConnectInProgress = false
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
        cancelClusterScopedJobs()
        stopQuoteLoop()
        canonicalWalletAddress = null
        _uiState.update { it.copy(confirmDisconnectWallet = false, isWalletBusy = true) }
        runCatching { seekerConnect.disconnect() }
        store.clearConnectedWalletSession(getApplication())
        VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = false)
        _uiState.update {
            it.copy(
                isWalletBusy = false,
                walletAddress = null,
                walletSkrDomain = null,
                solBalanceCluster = null,
                isScanningOwnWallet = false,
                ownWalletXray = null,
                ownWalletError = null,
                walletCleanupReport = null,
                isScanningCleanup = false,
                cleanupError = null,
                showWalletCleanupSheet = false,
                selectedEmptyAccountAddresses = emptySet(),
                confirmReclaimRent = false,
                confirmRevokeApproval = null,
                confirmRevokeAllApprovals = false,
                ownWalletHistory = emptyList(),
                ownHistoryNextBefore = null,
                ownHistoryHasMore = false,
                isLoadingOwnHistory = false,
                isLoadingMoreOwnHistory = false,
                ownHistoryError = null,
                airdropStatusMessage = null,
                airdropStatusIsError = false,
                sgt = it.sgt.copy(address = "", hasOnChainSgt = false, sgtMint = null),
            )
        }
        showSnackbar("Wallet disconnected")
    }

    fun refreshWalletState(address: String = _uiState.value.walletAddress.orEmpty()) {
        val clean = address.trim()
        if (clean.isBlank()) return
        val targetCluster = _uiState.value.solanaCluster
        loadOwnWalletHistory(address = clean, loadMore = false)
        walletStateJob?.cancel()
        walletStateJob = viewModelScope.launch {
            _uiState.update { it.copy(isCheckingSgt = true) }
            val rpcUrl = if (targetCluster == "mainnet") {
                SolanaRpcClient.MAINNET_RPC
            } else {
                SolanaRpcClient.DEVNET_RPC
            }
            val solBal = runCatching { rpcClient.getSolBalance(clean, rpcUrl) }.getOrNull()
            val (hasSgt, sgtMint) = rpcClient.checkOnChainSgt(clean, SolanaRpcClient.MAINNET_RPC)
            val skrDomain = runCatching {
                apiClient.resolveSkrReverse(_uiState.value.proxyUrl, clean)
            }.getOrNull()
            if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                return@launch
            }
            _uiState.update { state ->
                state.copy(
                    solBalanceCluster = solBal ?: state.solBalanceCluster,
                    walletSkrDomain = skrDomain,
                    isCheckingSgt = false,
                    sgt = state.sgt.copy(
                        address = clean,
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
            runCatching {
                runCatching {
                    rpcClient.requestDevnetAirdrop(address)
                    1.0
                }.getOrElse {
                    val (amt, _) = apiClient.requestDevnetFaucet(_uiState.value.proxyUrl, address)
                    amt
                }
            }
                .onSuccess { receivedSol ->
                    val labelSol = String.format(Locale.US, "%.2f", receivedSol).trimEnd('0').trimEnd('.')
                    HapticEngine.pulseConfirm(getApplication())
                    _uiState.update {
                        it.copy(
                            isRequestingAirdrop = false,
                            airdropStatusMessage = "$labelSol SOL sent on Devnet. Updating balance...",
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
        UnifiedClusterAuthorizationCache.clearRejectedAccountMismatch()
        try {
            val result = seekerConnect.signIn(host, siwsPayload)
            if (!result.address.equals(address, ignoreCase = false)) {
                store.clearClusterAuthCache(getApplication(), cluster)
                seekerConnect.restore()
                showSnackbar(
                    "Wallet app signed with ${PriceFormatter.shortAddress(result.address, 4, 4)}. Switch to ${PriceFormatter.shortAddress(address, 4, 4)} or reconnect in Settings.",
                    isError = true,
                )
                return@launch
            }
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
                    walletAddress = address,
                ),
            )
            showSnackbar("Wallet ownership verified with Sign-In With Solana")
            refreshWalletState(address)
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

    // ---- Self-Custody Exit Plans (TP / SL / Rug Guard -> 1-Tap Sell to SOL) ----

    fun selectAlertsSection(section: Int) {
        HapticEngine.pulseTick(getApplication())
        val clean = section.coerceIn(0, 2)
        _uiState.update { it.copy(alertsActiveSection = clean) }
        if (clean == 0 &&
            _uiState.value.watchedWallets.isNotEmpty() &&
            System.currentTimeMillis() - lastWalletWatchFetchedMs > 25_000L
        ) {
            refreshWalletWatchFeed(showSpinner = _uiState.value.walletWatchEvents.isEmpty(), notifyNew = false)
        }
    }

    fun openNewExitPlanSheet(preset: AlertTokenPreset? = null) {
        val state = _uiState.value
        if (state.walletAddress == null) {
            showSnackbar("Connect your wallet first to set an exit plan")
            return
        }
        val hasSplHoldings = state.ownWalletXray?.holdings
            .orEmpty()
            .any { !it.isNativeSol && !it.isSpamOrDust && it.balance > 0.0 && it.priceUsd > 0.0 }
        if (preset == null && !hasSplHoldings) {
            showSnackbar("Buy or hold an SPL token first to set an exit plan")
            return
        }
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showExitPlanSheet = true,
                exitPlanEditTarget = null,
                exitPlanPresetToken = preset,
                alertSearchResults = emptyList(),
            )
        }
        pushSubScreen(VigilSubScreen.SET_EXIT_PLAN)
    }

    fun openEditExitPlanSheet(plan: ExitPlan) {
        HapticEngine.pulseTick(getApplication())
        val liveP = livePrices.value[plan.tokenAddress]?.priceUsd
            ?: findKnownPriceForMint(plan.tokenAddress)
            ?: plan.lastObservedPriceUsd.takeIf { it > 0.0 }
            ?: plan.entryPriceUsd
        val preset = AlertTokenPreset(
            symbol = plan.symbol,
            name = plan.name,
            tokenAddress = plan.tokenAddress,
            currentPriceUsd = liveP,
            liquidityUsd = plan.baselineLiquidityUsd,
            imageUrl = plan.imageUrl,
        )
        _uiState.update {
            it.copy(
                showExitPlanSheet = true,
                exitPlanEditTarget = plan,
                exitPlanPresetToken = preset,
                alertSearchResults = emptyList(),
            )
        }
        pushSubScreen(VigilSubScreen.SET_EXIT_PLAN)
    }

    fun dismissExitPlanSheet() {
        popSubScreenOf(VigilSubScreen.SET_EXIT_PLAN)
    }

    fun saveExitPlan(
        editId: String?,
        symbol: String,
        name: String,
        tokenAddress: String,
        imageUrl: String?,
        entryPriceUsd: Double,
        baselineLiquidityUsd: Double,
        takeProfitPct: Double?,
        takeProfitSellPct: Int,
        stopLossPct: Double?,
        rugLiquidityDropPct: Double?,
    ) {
        if (_uiState.value.walletAddress == null) {
            showSnackbar("Connect your wallet first to arm an exit plan", isError = true)
            return
        }
        val cleanMint = tokenAddress.trim()
        if (!SolanaMath.isValidBase58Address(cleanMint) || cleanMint == SOL_MINT) {
            showSnackbar("Select an SPL token held in your wallet", isError = true)
            return
        }
        val heldQty = connectedTokenBalance(cleanMint) ?: 0.0
        if (editId == null && heldQty <= 0.0 && cleanMint !in recentlyBoughtMints) {
            showSnackbar("Exit plans only protect SPL tokens held in your wallet", isError = true)
            return
        }
        val cleanSymbol = symbol.trim().uppercase(Locale.US)
        val current = _uiState.value.exitPlans
        val existingByMint = if (editId == null) {
            current.firstOrNull { it.tokenAddress.equals(cleanMint, ignoreCase = true) }
        } else null
        val targetId = editId ?: existingByMint?.id ?: "exit_${System.currentTimeMillis()}"
        val liveP = livePrices.value[cleanMint]?.priceUsd ?: findKnownPriceForMint(cleanMint) ?: entryPriceUsd
        val plan = ExitPlan(
            id = targetId,
            tokenAddress = cleanMint,
            symbol = cleanSymbol,
            name = name.ifBlank { cleanSymbol },
            imageUrl = imageUrl,
            entryPriceUsd = entryPriceUsd,
            baselineLiquidityUsd = baselineLiquidityUsd,
            takeProfitPct = takeProfitPct?.takeIf { it > 0.0 },
            takeProfitSellPct = takeProfitSellPct.coerceIn(10, 100),
            stopLossPct = stopLossPct?.takeIf { it < 0.0 },
            rugLiquidityDropPct = rugLiquidityDropPct?.takeIf { it > 0.0 },
            active = true,
            triggeredKind = null,
            triggeredReason = null,
            triggeredSellPct = null,
            triggeredAtMs = null,
            lastObservedPriceUsd = liveP,
            lastObservedLiquidityUsd = baselineLiquidityUsd,
            createdAtMs = System.currentTimeMillis(),
        )
        val updated = if (editId != null || existingByMint != null) {
            current.map { if (it.id == targetId) plan else it }
        } else {
            listOf(plan) + current
        }
        store.saveExitPlans(updated)
        HapticEngine.pulseConfirm(getApplication())
        _uiState.update { it.copy(exitPlans = updated) }
        popSubScreenOf(VigilSubScreen.SET_EXIT_PLAN)
        syncSubscribedMints()
        showSnackbar(if (editId != null) "Updated $cleanSymbol exit plan" else "Exit plan armed for $cleanSymbol")
    }

    fun toggleExitPlan(id: String) {
        var turnedOn = false
        var sym = ""
        val updated = _uiState.value.exitPlans.map { p ->
            if (p.id == id) {
                turnedOn = !p.active
                sym = p.symbol
                p.copy(
                    active = turnedOn,
                    triggeredKind = if (turnedOn) null else p.triggeredKind,
                    triggeredReason = if (turnedOn) null else p.triggeredReason,
                    triggeredSellPct = if (turnedOn) null else p.triggeredSellPct,
                )
            } else p
        }
        store.saveExitPlans(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(exitPlans = updated) }
        showSnackbar(if (turnedOn) "$sym exit plan armed" else "$sym exit plan paused")
    }

    fun requestDeleteExitPlan(plan: ExitPlan) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(confirmDeleteExitPlan = plan) }
    }

    fun dismissDeleteExitPlanDialog() {
        _uiState.update { it.copy(confirmDeleteExitPlan = null) }
    }

    fun confirmDeleteExitPlanNow() {
        val target = _uiState.value.confirmDeleteExitPlan ?: return
        lastDeletedExitPlan = target
        val updated = _uiState.value.exitPlans.filterNot { it.id == target.id }
        store.saveExitPlans(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(exitPlans = updated, confirmDeleteExitPlan = null) }
        showSnackbar(
            text = "Removed ${target.symbol} exit plan",
            actionLabel = "Undo",
            onAction = {
                val restore = lastDeletedExitPlan ?: return@showSnackbar
                val restored = listOf(restore) + _uiState.value.exitPlans.filterNot { it.id == restore.id }
                store.saveExitPlans(restored)
                _uiState.update { it.copy(exitPlans = restored) }
                showSnackbar("Restored ${restore.symbol} exit plan")
            },
        )
    }

    // ---- Wallet Watch & Safe Copy-Alert Lifecycle ----

    fun isAddressWatched(address: String?): Boolean {
        val clean = address?.trim().orEmpty()
        if (clean.isEmpty()) return false
        return _uiState.value.watchedWallets.any { it.address.equals(clean, ignoreCase = true) }
    }

    fun openAddWatchedWalletSheet(prefillAddress: String? = null, prefillLabel: String? = null) {
        val cleanPrefill = prefillAddress?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanPrefill != null &&
            !_uiState.value.walletAddress.isNullOrBlank() &&
            cleanPrefill.equals(_uiState.value.walletAddress, ignoreCase = true)
        ) {
            showSnackbar("Your connected wallet already has built-in outflow and swap alerts")
            return
        }
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showAddWatchWalletSheet = true,
                watchWalletEditTarget = null,
                watchWalletPrefillAddress = cleanPrefill,
                watchWalletPrefillLabel = prefillLabel?.trim()?.takeIf { s -> s.isNotEmpty() },
                watchWalletInputError = null,
                isSavingWatchedWallet = false,
            )
        }
        pushSubScreen(VigilSubScreen.ADD_WATCHED_WALLET)
    }

    fun openEditWatchedWalletSheet(wallet: WatchedWallet) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showAddWatchWalletSheet = true,
                watchWalletEditTarget = wallet,
                watchWalletPrefillAddress = null,
                watchWalletPrefillLabel = null,
                watchWalletInputError = null,
                isSavingWatchedWallet = false,
            )
        }
        pushSubScreen(VigilSubScreen.ADD_WATCHED_WALLET)
    }

    fun dismissAddWatchedWalletSheet() {
        popSubScreenOf(VigilSubScreen.ADD_WATCHED_WALLET)
    }

    fun clearWatchWalletInputError() {
        if (_uiState.value.watchWalletInputError != null) {
            _uiState.update { it.copy(watchWalletInputError = null) }
        }
    }

    fun selectWatchFilter(address: String?) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(selectedWatchFilterAddress = address) }
    }

    fun saveWatchedWallet(
        editId: String?,
        rawAddressOrSkr: String,
        label: String,
        mode: WalletWatchMode,
        minUsd: Double,
        notifyEnabled: Boolean? = null,
    ) {
        val cleanInput = rawAddressOrSkr.trim()
        if (cleanInput.isEmpty()) {
            _uiState.update { it.copy(watchWalletInputError = "Enter a Solana wallet address or .skr name") }
            return
        }
        if (_uiState.value.isSavingWatchedWallet) return

        viewModelScope.launch {
            _uiState.update { it.copy(isSavingWatchedWallet = true, watchWalletInputError = null) }

            val parsed = SolanaInputParser.parse(cleanInput)
            var resolvedAddr: String? = null
            var resolvedSkr: String? = null

            when (parsed) {
                is ParsedSolanaTarget.Address -> {
                    resolvedAddr = parsed.base58
                }
                is ParsedSolanaTarget.SolanaPayUri -> {
                    resolvedAddr = parsed.recipient
                }
                is ParsedSolanaTarget.SkrDomain -> {
                    val res = runCatching {
                        apiClient.resolveSkrForward(_uiState.value.proxyUrl, parsed.domain)
                    }.getOrNull()
                    if (res?.address != null && SolanaMath.isValidBase58Address(res.address)) {
                        resolvedAddr = res.address
                        resolvedSkr = res.domain
                    } else {
                        _uiState.update {
                            it.copy(
                                isSavingWatchedWallet = false,
                                watchWalletInputError = "Could not resolve ${parsed.domain} on Solana",
                            )
                        }
                        return@launch
                    }
                }
                else -> {
                    if (SolanaMath.isValidBase58Address(cleanInput)) {
                        resolvedAddr = cleanInput
                    } else if (cleanInput.endsWith(".skr", ignoreCase = true)) {
                        val res = runCatching {
                            apiClient.resolveSkrForward(_uiState.value.proxyUrl, cleanInput.lowercase(Locale.US))
                        }.getOrNull()
                        if (res?.address != null && SolanaMath.isValidBase58Address(res.address)) {
                            resolvedAddr = res.address
                            resolvedSkr = res.domain
                        }
                    }
                }
            }

            val finalAddr = resolvedAddr?.takeIf { SolanaMath.isValidBase58Address(it) }
            if (finalAddr == null) {
                _uiState.update {
                    it.copy(
                        isSavingWatchedWallet = false,
                        watchWalletInputError = "Invalid Solana wallet address or .skr domain",
                    )
                }
                return@launch
            }

            val current = _uiState.value.watchedWallets
            val isOwn = !_uiState.value.walletAddress.isNullOrBlank() &&
                finalAddr.equals(_uiState.value.walletAddress, ignoreCase = true)
            if (isOwn) {
                _uiState.update {
                    it.copy(
                        isSavingWatchedWallet = false,
                        watchWalletInputError = "Your connected wallet is already protected automatically. Enter an external wallet to watch.",
                    )
                }
                return@launch
            }
            val existingByAddr = current.firstOrNull { it.address.equals(finalAddr, ignoreCase = true) }

            if (editId == null && existingByAddr != null) {
                popSubScreenOf(VigilSubScreen.ADD_WATCHED_WALLET)
                showSnackbar("Already watching ${existingByAddr.label}")
                return@launch
            }

            val smartDefaultLabel = when {
                label.trim().isNotEmpty() -> label.trim()
                !resolvedSkr.isNullOrBlank() -> resolvedSkr
                else -> PriceFormatter.shortAddress(finalAddr, 4, 4)
            }

            val targetExisting = editId?.let { id -> current.firstOrNull { it.id == id } }
            val saved = WatchedWallet(
                id = targetExisting?.id ?: "watch_${System.currentTimeMillis()}",
                address = finalAddr,
                label = smartDefaultLabel,
                skrDomain = resolvedSkr ?: targetExisting?.skrDomain,
                mode = mode,
                minUsd = minUsd.coerceAtLeast(0.0),
                isOwnWallet = false,
                active = targetExisting?.active ?: true,
                notifyEnabled = notifyEnabled ?: targetExisting?.notifyEnabled ?: false,
                baselineSeeded = targetExisting?.baselineSeeded ?: false,
                lastNotifiedSignature = targetExisting?.lastNotifiedSignature,
                lastNotifiedBlockTimeMs = targetExisting?.lastNotifiedBlockTimeMs ?: 0L,
                createdAtMs = targetExisting?.createdAtMs ?: System.currentTimeMillis(),
            )

            val updated = if (targetExisting != null) {
                current.map { if (it.id == targetExisting.id) saved else it }
            } else {
                listOf(saved) + current
            }

            store.saveWatchedWallets(updated)
            HapticEngine.pulseConfirm(getApplication())
            _uiState.update { it.copy(watchedWallets = updated) }
            popSubScreenOf(VigilSubScreen.ADD_WATCHED_WALLET)
            showSnackbar(
                if (targetExisting != null) "Updated ${saved.label}"
                else "Watching ${saved.label}",
            )
            refreshWalletWatchFeed(showSpinner = true, notifyNew = false)
        }
    }

    fun toggleWatchedWallet(id: String) {
        var turnedOn = false
        var label = ""
        val updated = _uiState.value.watchedWallets.map { w ->
            if (w.id == id) {
                turnedOn = !w.active
                label = w.label
                w.copy(active = turnedOn)
            } else w
        }
        store.saveWatchedWallets(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(watchedWallets = updated) }
        showSnackbar(if (turnedOn) "Resumed watching $label" else "Paused $label")
    }

    fun toggleWatchedWalletNotify(id: String) {
        var turnedOn = false
        var label = ""
        val updated = _uiState.value.watchedWallets.map { w ->
            if (w.id == id) {
                turnedOn = !w.notifyEnabled
                label = w.label
                w.copy(notifyEnabled = turnedOn)
            } else w
        }
        store.saveWatchedWallets(updated)
        if (!turnedOn) {
            NotificationHelper.clearAllDeliveredNotifications(getApplication())
        }
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(watchedWallets = updated) }
        showSnackbar(
            if (turnedOn) "Push notifications enabled for $label"
            else "Muted notifications for $label (still in feed)",
        )
    }

    fun requestDeleteWatchedWallet(wallet: WatchedWallet) {
        HapticEngine.pulseTick(getApplication())
        popSubScreenOf(VigilSubScreen.ADD_WATCHED_WALLET)
        _uiState.update { it.copy(confirmDeleteWatchedWallet = wallet) }
    }

    fun dismissDeleteWatchedWalletDialog() {
        _uiState.update { it.copy(confirmDeleteWatchedWallet = null) }
    }

    fun confirmDeleteWatchedWalletNow() {
        val target = _uiState.value.confirmDeleteWatchedWallet ?: return
        lastDeletedWatchedWallet = target
        val updated = _uiState.value.watchedWallets.filterNot { it.id == target.id }
        val filteredEvents = _uiState.value.walletWatchEvents.filterNot {
            it.walletAddress.equals(target.address, ignoreCase = true)
        }
        store.saveWatchedWallets(updated)
        store.saveCachedWatchEvents(filteredEvents)
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                watchedWallets = updated,
                walletWatchEvents = filteredEvents,
                confirmDeleteWatchedWallet = null,
                selectedWatchFilterAddress = it.selectedWatchFilterAddress?.takeUnless { sel ->
                    sel.equals(target.address, ignoreCase = true)
                },
            )
        }
        showSnackbar(
            text = "Stopped watching ${target.label}",
            actionLabel = "Undo",
            onAction = {
                val restore = lastDeletedWatchedWallet ?: return@showSnackbar
                val restored = listOf(restore) + _uiState.value.watchedWallets.filterNot { it.id == restore.id }
                store.saveWatchedWallets(restored)
                _uiState.update { it.copy(watchedWallets = restored) }
                showSnackbar("Restored ${restore.label}")
                refreshWalletWatchFeed(showSpinner = true, notifyNew = false)
            },
        )
    }

    fun refreshWalletWatchFeed(
        showSpinner: Boolean = true,
        notifyNew: Boolean = true,
    ) {
        val wallets = _uiState.value.watchedWallets
        if (wallets.isEmpty()) {
            _uiState.update {
                it.copy(
                    walletWatchEvents = emptyList(),
                    isLoadingWalletWatch = false,
                    walletWatchError = null,
                )
            }
            return
        }
        walletWatchJob?.cancel()
        walletWatchJob = viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isLoadingWalletWatch = true, walletWatchError = null) }
            }
            val res = runCatching {
                apiClient.fetchWalletWatchFeed(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    wallets = wallets,
                    network = _uiState.value.solanaCluster,
                    limitPerWallet = 12,
                )
            }
            res.onSuccess { bundle ->
                lastWalletWatchFetchedMs = System.currentTimeMillis()
                val ownLower = _uiState.value.walletAddress?.lowercase(Locale.US)
                val labelByAddr = _uiState.value.watchedWallets.associateBy { it.address }
                val syncedEvents = bundle.events
                    .filterNot { ev ->
                        ev.isOwnWallet || (ownLower != null && ev.walletAddress.lowercase(Locale.US) == ownLower)
                    }
                    .map { ev ->
                        val currentWallet = labelByAddr[ev.walletAddress]
                        if (currentWallet != null) {
                            ev.copy(
                                walletLabel = currentWallet.label,
                                isOwnWallet = false,
                            )
                        } else ev
                    }
                val outcome = WalletWatchEvaluator.evaluate(
                    wallets = _uiState.value.watchedWallets,
                    cursors = bundle.cursors,
                    events = syncedEvents,
                    connectedWalletAddress = _uiState.value.walletAddress,
                )
                if (notifyNew) {
                    outcome.notifications.forEach { n ->
                        NotificationHelper.sendWalletWatchNotification(
                            context = getApplication(),
                            id = n.notificationId,
                            title = n.title,
                            body = n.body,
                            targetMint = n.targetMint,
                            allowQuickBuy = n.allowQuickBuy,
                            isOwnOutflowEmergency = n.isOwnOutflowEmergency,
                        )
                    }
                }
                store.saveWatchedWallets(outcome.updatedWallets)
                store.saveCachedWatchEvents(syncedEvents)
                _uiState.update {
                    it.copy(
                        watchedWallets = outcome.updatedWallets,
                        walletWatchEvents = syncedEvents,
                        isLoadingWalletWatch = false,
                        walletWatchError = null,
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        isLoadingWalletWatch = false,
                        walletWatchError = if (it.walletWatchEvents.isEmpty()) {
                            "Could not load watched wallet activity right now"
                        } else null,
                    )
                }
            }
        }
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
        pushSubScreen(VigilSubScreen.SET_ALERT)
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
        pushSubScreen(VigilSubScreen.SET_ALERT)
    }

    fun dismissSetAlertSheet() {
        popSubScreenOf(VigilSubScreen.SET_ALERT)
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
        _uiState.update { it.copy(alerts = updated) }
        popSubScreenOf(VigilSubScreen.SET_ALERT)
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
            val activeAlerts = _uiState.value.alerts.filter { it.active }
            val activePlans = _uiState.value.exitPlans.filter { it.active && !it.isTriggered }
            val activeWatches = _uiState.value.watchedWallets
            if (activeAlerts.isEmpty() && activePlans.isEmpty() && activeWatches.isEmpty()) {
                _uiState.update { it.copy(isCheckingAlertsNow = false) }
                showSnackbar("No watched wallets, exit plans, or alerts yet")
                return@launch
            }
            var hitWatches = 0
            if (activeWatches.isNotEmpty()) {
                runCatching {
                    apiClient.fetchWalletWatchFeed(
                        proxyBaseUrl = _uiState.value.proxyUrl,
                        wallets = activeWatches,
                        network = _uiState.value.solanaCluster,
                        limitPerWallet = 12,
                    )
                }.onSuccess { bundle ->
                    lastWalletWatchFetchedMs = System.currentTimeMillis()
                    val outcome = WalletWatchEvaluator.evaluate(
                        wallets = _uiState.value.watchedWallets,
                        cursors = bundle.cursors,
                        events = bundle.events,
                        connectedWalletAddress = _uiState.value.walletAddress,
                    )
                    hitWatches = outcome.notifications.size
                    outcome.notifications.forEach { n ->
                        NotificationHelper.sendWalletWatchNotification(
                            context = getApplication(),
                            id = n.notificationId,
                            title = n.title,
                            body = n.body,
                            targetMint = n.targetMint,
                            allowQuickBuy = n.allowQuickBuy,
                            isOwnOutflowEmergency = n.isOwnOutflowEmergency,
                        )
                    }
                    store.saveWatchedWallets(outcome.updatedWallets)
                    store.saveCachedWatchEvents(bundle.events)
                    _uiState.update {
                        it.copy(
                            watchedWallets = outcome.updatedWallets,
                            walletWatchEvents = bundle.events,
                            walletWatchError = null,
                        )
                    }
                }
            }

            var hitAlerts = 0
            var hitPlans = 0
            if (activeAlerts.isNotEmpty() || activePlans.isNotEmpty()) {
                val mints = (activeAlerts.map { it.tokenAddress } + activePlans.map { it.tokenAddress }).distinct()
                val planMints = activePlans.map { it.tokenAddress }.distinct()
                val batch = runCatching { apiClient.fetchBatchPrices(_uiState.value.proxyUrl, mints) }
                    .getOrDefault(emptyMap())
                val snapshots = if (planMints.isNotEmpty()) {
                    runCatching { apiClient.fetchMultiTokenSnapshots(_uiState.value.proxyUrl, planMints) }
                        .getOrDefault(emptyMap())
                } else emptyMap()
                val allKnownPools = _uiState.value.feedStates.values.flatMap { it.items }
                hitAlerts = evaluateGuards(_uiState.value.market, allKnownPools, batch)
                hitPlans = evaluateExitPlans(allKnownPools, batch, snapshots)
            }
            AlertMonitorWorker.runOnceNow(getApplication())
            delay(320L)
            _uiState.update { it.copy(isCheckingAlertsNow = false) }
            val totalChecked = activeWatches.count { it.active } + activeAlerts.size + activePlans.size
            val totalHits = hitWatches + hitAlerts + hitPlans
            showSnackbar(
                if (totalHits > 0) "Synced, $totalHits new triggers found"
                else "Synced $totalChecked active monitors, all up to date",
            )
        }
    }

    fun testGuardNotification() {
        HapticEngine.pulseAlertPreview(getApplication())
        val firstPlan = _uiState.value.exitPlans.firstOrNull { it.active } ?: _uiState.value.exitPlans.firstOrNull()
        val sent = if (firstPlan != null) {
            val sellPct = firstPlan.takeProfitSellPct.coerceIn(10, 100)
            val liveP = livePrices.value[firstPlan.tokenAddress]?.priceUsd
                ?: findKnownPriceForMint(firstPlan.tokenAddress)
                ?: firstPlan.entryPriceUsd
            NotificationHelper.sendExitPlanNotification(
                context = getApplication(),
                id = 9001,
                title = "Exit Plan Preview: ${firstPlan.symbol}",
                body = "Live ${PriceFormatter.formatUsdPrice(liveP)} (entry ${PriceFormatter.formatUsdPrice(firstPlan.entryPriceUsd)}). Tap Sell $sellPct% -> SOL to test 1-tap exit.",
                tokenMint = firstPlan.tokenAddress,
                sellPercent = sellPct,
                isEmergency = false,
            )
        } else {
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
                    "Alert preview. Create a price alert or connect a wallet with SPL tokens to arm Exit Plans.",
                    "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
                )
            }
            NotificationHelper.sendGuardNotification(
                context = getApplication(),
                id = 9001,
                title = title,
                body = body,
                tokenMint = mint,
            )
        }
        if (sent) {
            showSnackbar(if (firstPlan != null) "Exit plan notification preview sent" else "Alert notification preview sent")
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

    private fun evaluateExitPlans(
        pools: List<PoolRadarItem>,
        batchPrices: Map<String, Pair<Double, Double?>> = emptyMap(),
        snapshots: Map<String, TokenLiquiditySnapshot> = emptyMap(),
    ): Int {
        val current = _uiState.value.exitPlans
        if (current.isEmpty()) return 0
        var triggeredCount = 0
        val ticks = livePrices.value
        val updated = current.map { plan ->
            if (!plan.active || plan.isTriggered) return@map plan
            val snap = snapshots[plan.tokenAddress]
            val pool = pools.firstOrNull { it.tokenAddress.equals(plan.tokenAddress, ignoreCase = true) }
            val liveP = batchPrices[plan.tokenAddress]?.first
                ?: ticks[plan.tokenAddress]?.priceUsd
                ?: snap?.priceUsd?.takeIf { it > 0.0 }
                ?: pool?.priceUsd?.takeIf { it > 0.0 }
            val liveLiq = snap?.liquidityUsd?.takeIf { it > 0.0 }
                ?: pool?.liquidityUsd?.takeIf { it > 0.0 }
            val liveRisk = snap?.riskScore ?: pool?.riskScore

            val eval = ExitPlanEvaluator.evaluate(
                plan = plan,
                obs = ExitPlanEvaluator.ExitObservation(
                    priceUsd = liveP,
                    liquidityUsd = liveLiq,
                    riskScore = liveRisk,
                ),
            )
            val obsPrice = liveP ?: plan.lastObservedPriceUsd
            val obsLiq = liveLiq ?: plan.lastObservedLiquidityUsd
            if (eval.triggered && eval.triggeredKind != null && eval.sellPct != null) {
                triggeredCount++
                NotificationHelper.sendExitPlanNotification(
                    context = getApplication(),
                    id = plan.id.hashCode(),
                    title = eval.title,
                    body = eval.reason,
                    tokenMint = plan.tokenAddress,
                    sellPercent = eval.sellPct,
                    isEmergency = eval.triggeredKind != ExitTriggerKind.TAKE_PROFIT,
                )
                plan.copy(
                    active = false,
                    triggeredKind = eval.triggeredKind,
                    triggeredReason = eval.reason,
                    triggeredSellPct = eval.sellPct,
                    triggeredAtMs = System.currentTimeMillis(),
                    lastObservedPriceUsd = obsPrice,
                    lastObservedLiquidityUsd = obsLiq,
                )
            } else {
                plan.copy(
                    lastObservedPriceUsd = obsPrice,
                    lastObservedLiquidityUsd = obsLiq,
                )
            }
        }
        if (triggeredCount > 0) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.HIGH)
        }
        if (updated != current) {
            store.saveExitPlans(updated)
            _uiState.update { it.copy(exitPlans = updated) }
        }
        return triggeredCount
    }
}
