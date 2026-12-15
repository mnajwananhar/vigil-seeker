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
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.vigilseeker.app.data.ActivityReceipt
import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.AppSecurityStore
import com.vigilseeker.app.data.AutoLockTimeout
import com.vigilseeker.app.data.BubbleEntityType
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.CryptoNewsArticle
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.DustTokenAccountItem
import com.vigilseeker.app.data.EmptyTokenAccountItem
import com.vigilseeker.app.data.ExitPlan
import com.vigilseeker.app.data.ExitTriggerKind
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.FullScreenGraphTarget
import com.vigilseeker.app.data.FxRatesBundle
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.JupiterQuoteResult
import com.vigilseeker.app.data.LimitOrderEngine
import com.vigilseeker.app.data.LimitOrderExpiry
import com.vigilseeker.app.data.LinkInspectionReport
import com.vigilseeker.app.data.LivePriceTick
import com.vigilseeker.app.data.LstEarnBundle
import com.vigilseeker.app.data.LstEarnOption
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.NewsScope
import com.vigilseeker.app.data.OnChainLimitOrder
import com.vigilseeker.app.data.OwnWalletGuardCursor
import com.vigilseeker.app.data.PinSetupMode
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.PriceStreamState
import com.vigilseeker.app.data.ReceivedPaymentNotice
import com.vigilseeker.app.data.ResilientSeekerLink
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SafeHavenQuoteItem
import com.vigilseeker.app.data.SafeHavenTarget
import com.vigilseeker.app.data.SendAssetOption
import com.vigilseeker.app.data.SendFirewallEvaluator
import com.vigilseeker.app.data.SendFirewallReport
import com.vigilseeker.app.data.SendFirewallStatus
import com.vigilseeker.app.data.SendTransferReceipt
import com.vigilseeker.app.data.SgtVerification
import com.vigilseeker.app.data.SolanaPayDraft
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SplitBillSession
import com.vigilseeker.app.data.SplitPaymentStatus
import com.vigilseeker.app.data.SwapOrderMode
import com.vigilseeker.app.data.SwapPickerSide
import com.vigilseeker.app.data.SwapReceiptState
import com.vigilseeker.app.data.SwapTokenAsset
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.TokenClusterMapResult
import com.vigilseeker.app.data.TokenDelegateApprovalItem
import com.vigilseeker.app.data.WalletFlowMapResult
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
import com.vigilseeker.app.data.WalletTxKind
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
import com.vigilseeker.app.util.SplitBillMath
import com.vigilseeker.app.util.WalletWatchEvaluator
import com.vigilseeker.app.widget.VigilHomeWidgetProvider
import com.vigilseeker.app.widget.VigilWidgetActionReceiver
import com.vigilseeker.app.worker.AlertMonitorWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.math.BigInteger
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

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
    val isWebLink: Boolean = false,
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
    // Any-to-Any Swap, Pre-Sign Guard & Post-Swap Receipt
    val showBuySheet: Boolean = false,
    val swapIsBuy: Boolean = true,
    val swapPayAsset: SwapTokenAsset = VigilViewModel.DEFAULT_SOL_ASSET,
    val swapReceiveAsset: SwapTokenAsset = VigilViewModel.DEFAULT_USDC_ASSET,
    val swapReceiveAudit: TokenAuditResult? = null,
    val isAuditingSwapReceive: Boolean = false,
    val swapPickerSide: SwapPickerSide? = null,
    val swapPickerQuery: String = "",
    val swapPickerSearchResults: List<PoolRadarItem> = emptyList(),
    val isSearchingSwapTokens: Boolean = false,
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
    // Jupiter Trigger On-Chain Limit Orders (Mainnet)
    val swapOrderMode: SwapOrderMode = SwapOrderMode.MARKET,
    val limitTargetPriceInput: String = "",
    val limitOrderExpiry: LimitOrderExpiry = LimitOrderExpiry.D7,
    val activeLimitOrders: List<OnChainLimitOrder> = emptyList(),
    val limitOrdersHistory: List<OnChainLimitOrder> = emptyList(),
    val isLoadingLimitOrders: Boolean = false,
    val limitOrdersError: String? = null,
    val cancellingLimitOrderKey: String? = null,
    val confirmCancelLimitOrder: OnChainLimitOrder? = null,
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
    val cleanupActiveSection: Int = 0, // 0 = Empty, 1 = Burn dust, 2 = Approvals
    val selectedEmptyAccountAddresses: Set<String> = emptySet(),
    val selectedDustAccountAddresses: Set<String> = emptySet(),
    // Phase N: Safe-Haven Multi-Token Sweep, Live SOL Earn & Link/Blink Firewall
    val safeHavenTarget: SafeHavenTarget = SafeHavenTarget.USDC,
    val safeHavenSelectedMints: Set<String> = emptySet(),
    val safeHavenQuotes: Map<String, SafeHavenQuoteItem> = emptyMap(),
    val isLoadingSafeHavenQuotes: Boolean = false,
    val safeHavenProgressLabel: String? = null,
    val lstEarnBundle: LstEarnBundle? = null,
    val isLoadingLstEarn: Boolean = false,
    val lstEarnError: String? = null,
    val activeLinkInspectionUrl: String = "",
    val linkInspectionReport: LinkInspectionReport? = null,
    val isInspectingLink: Boolean = false,
    val linkInspectionError: String? = null,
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
    val watchedWalletPortfolios: Map<String, WalletXrayResult> = emptyMap(),
    val loadingWatchedPortfolios: Set<String> = emptySet(),
    val watchedPortfolioErrors: Map<String, String> = emptyMap(),
    val activeWatchedWalletDetailAddress: String? = null,
    val watchedDetailHistory: List<WalletHistoryItem> = emptyList(),
    val watchedDetailHistoryNextBefore: String? = null,
    val watchedDetailHistoryHasMore: Boolean = false,
    val isLoadingWatchedDetailHistory: Boolean = false,
    val isLoadingMoreWatchedDetailHistory: Boolean = false,
    val watchedDetailHistoryError: String? = null,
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
    val splitBillSessions: List<SplitBillSession> = emptyList(),
    val activeSplitBillId: String? = null,
    val isCheckingSplitPayments: Boolean = false,
    val lastSplitPaymentCheckMs: Long = 0L,
    val showOnboarding: Boolean = false,
    val pendingTxAuthSummary: String? = null,
    val sendPreselectedMint: String? = null,
    val sendTransferReceipt: SendTransferReceipt? = null,
    val isCheckingRecipientAta: Boolean = false,
    val recipientNeedsAtaCreation: Boolean = false,
    val sendFirewallReport: SendFirewallReport? = null,
    val isCheckingSendFirewall: Boolean = false,
    val sendFirewallAckAddress: String? = null,
    val lastReceivedPaymentNotice: ReceivedPaymentNotice? = null,
    // Interactive On-Chain Bubble Forensics (Wallet Flow Map + Token Holder Cluster Map + Full-Screen Studio)
    val walletFlowMaps: Map<String, WalletFlowMapResult> = emptyMap(),
    val loadingWalletFlowKeys: Set<String> = emptySet(),
    val expandingWalletFlowNodes: Set<String> = emptySet(),
    val walletFlowErrors: Map<String, String> = emptyMap(),
    val tokenClusterMaps: Map<String, TokenClusterMapResult> = emptyMap(),
    val loadingTokenClusterMints: Set<String> = emptySet(),
    val tokenClusterErrors: Map<String, String> = emptyMap(),
    val inspectorInitialTab: Int = 0,
    val fullScreenGraphStack: List<FullScreenGraphTarget> = emptyList(),
) {
    val activeFullScreenGraph: FullScreenGraphTarget?
        get() = fullScreenGraphStack.lastOrNull()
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
        get() = 1.0
}

class VigilViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        const val SOL_MINT = "So11111111111111111111111111111111111111112"
        const val USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
        const val USDT_MINT = "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB"
        const val JUP_MINT = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN"
        const val BONK_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263"
        const val SKR_MINT = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
        const val WIF_MINT = "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm"
        const val JITOSOL_MINT = "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn"
        const val JUPSOL_MINT = "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v"

        val SAFE_SETTLEMENT_MINTS = setOf(
            SOL_MINT,
            USDC_MINT,
            USDT_MINT,
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
            "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
            "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG
            "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", // EURC
            JITOSOL_MINT,
            JUPSOL_MINT,
            "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So", // mSOL
            "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1", // bSOL
        )

        val KNOWN_TOKEN_DECIMALS = mapOf(
            SOL_MINT to 9,
            USDC_MINT to 6,
            USDT_MINT to 6,
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo" to 6,
            "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA" to 6,
            "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH" to 6,
            "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr" to 6,
            JUP_MINT to 6,
            BONK_MINT to 5,
            SKR_MINT to 6,
            WIF_MINT to 6,
            JITOSOL_MINT to 9,
            JUPSOL_MINT to 9,
            "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So" to 9,
            "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1" to 9,
            "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R" to 6, // RAY
            "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE" to 6, // ORCA
            "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL" to 9, // JTO
            "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3" to 6, // PYTH
            "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh" to 8, // WBTC
            "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij" to 8, // cbBTC
            "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs" to 8, // WETH
        )

        val DEFAULT_SOL_ASSET = SwapTokenAsset(
            mint = SOL_MINT,
            symbol = "SOL",
            name = "Solana",
            decimals = 9,
            imageUrl = "https://coin-images.coingecko.com/coins/images/4128/large/solana.png",
            priceUsd = 0.0,
            riskLevel = RiskLevel.LOW,
            isVerified = true,
        )

        val DEFAULT_USDC_ASSET = SwapTokenAsset(
            mint = USDC_MINT,
            symbol = "USDC",
            name = "USD Coin",
            decimals = 6,
            imageUrl = "https://coin-images.coingecko.com/coins/images/6319/large/usdc.png",
            priceUsd = 1.0,
            riskLevel = RiskLevel.LOW,
            isVerified = true,
        )

        val QUICK_SWAP_ASSETS = listOf(
            DEFAULT_SOL_ASSET,
            DEFAULT_USDC_ASSET,
            SwapTokenAsset(
                mint = USDT_MINT,
                symbol = "USDT",
                name = "Tether USD",
                decimals = 6,
                imageUrl = "https://coin-images.coingecko.com/coins/images/325/large/Tether.png",
                priceUsd = 1.0,
                riskLevel = RiskLevel.LOW,
                isVerified = true,
            ),
            SwapTokenAsset(
                mint = JUP_MINT,
                symbol = "JUP",
                name = "Jupiter",
                decimals = 6,
                imageUrl = "https://coin-images.coingecko.com/coins/images/34188/large/jup.png",
                priceUsd = 0.0,
                riskLevel = RiskLevel.LOW,
                isVerified = true,
            ),
            SwapTokenAsset(
                mint = BONK_MINT,
                symbol = "BONK",
                name = "Bonk",
                decimals = 5,
                imageUrl = "https://coin-images.coingecko.com/coins/images/28600/large/bonk.jpg",
                priceUsd = 0.0,
                riskLevel = RiskLevel.LOW,
                isVerified = true,
            ),
            SwapTokenAsset(
                mint = SKR_MINT,
                symbol = "SKR",
                name = "Seeker",
                decimals = 6,
                imageUrl = null,
                priceUsd = 0.0,
                riskLevel = RiskLevel.LOW,
                isVerified = true,
            ),
        )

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
    private var pendingAuthorizedAction: ((ComponentActivity?) -> Unit)? = null
    private val networkMonitor = NetworkMonitor(application)
    private val priceStream = VigilPriceStreamClient(viewModelScope, apiClient)

    val livePrices: StateFlow<Map<String, LivePriceTick>> = priceStream.livePrices
    val streamState: StateFlow<PriceStreamState> = priceStream.streamState
    private val _quoteSecondsLeft = MutableStateFlow(QUOTE_REFRESH_SECONDS)
    val quoteSecondsLeft: StateFlow<Int> = _quoteSecondsLeft.asStateFlow()

    private var snackbarJob: Job? = null
    private var snackbarActionCallback: (() -> Unit)? = null
    private var lastDeletedAlert: GuardAlert? = null
    private var lastDeletedExitPlan: ExitPlan? = null
    private var lastDeletedWatchedWallet: WatchedWallet? = null
    private var lastRemovedWatchlistMint: String? = null
    private var dismissedClipboardValue: String? = null
    private var canonicalWalletAddress: String? = store.loadConnectedWalletAddress()
    private val recentlyBoughtMints = mutableSetOf<String>()
    private val dismissedReceiveSignatures = HashSet<String>()
    private var lastWalletWatchFetchedMs: Long = 0L
    private var lastLimitOrdersFetchedMs: Long = 0L
    private var lastBootstrappedWalletKey: String? = null

    private var radarJob: Job? = null
    private var activeTxJob: Job? = null
    private var searchJob: Job? = null
    private var alertSearchJob: Job? = null
    private var splitBillCheckJob: Job? = null
    private var standardReceivePollJob: Job? = null
    private var foregroundWalletPulseJob: Job? = null
    private var lastObservedHeadSigKey: String? = null
    private var widgetSearchJob: Job? = null
    private var auditJob: Job? = null
    private var feedJob: Job? = null
    private var newsJob: Job? = null
    private var tokenNewsJob: Job? = null
    private var quoteJob: Job? = null
    private var quoteCountdownJob: Job? = null
    private var swapPickerSearchJob: Job? = null
    private var swapReceiveAuditJob: Job? = null
    private var safeHavenQuoteJob: Job? = null
    private var lstEarnJob: Job? = null
    private var linkInspectJob: Job? = null
    private var authCollectorJob: Job? = null
    private var walletWatchJob: Job? = null
    private var watchedPortfoliosJob: Job? = null
    private var watchedDetailHistoryJob: Job? = null
    private var lastWatchedPortfoliosFetchedMs: Long = 0L
    private var walletStateJob: Job? = null
    private var ownWalletScanJob: Job? = null
    private var ownHistoryJob: Job? = null
    private var cleanupScanJob: Job? = null
    private var ownGuardSeedJob: Job? = null
    private var ataCheckJob: Job? = null
    private var sendFirewallJob: Job? = null
    private var limitOrdersJob: Job? = null
    private var skrResolveJob: Job? = null
    private var watchlistHydrationJob: Job? = null
    private var walletFlowJob: Job? = null
    private var tokenClusterJob: Job? = null
    private var watchlistSnapshotPools: Map<String, PoolRadarItem> = emptyMap()
    private val lastKnownMinContextSlot = ConcurrentHashMap<String, Int>()

    private fun buildSeekerConnect(cluster: String): SeekerConnect<ComponentActivity> {
        val app = getApplication<Application>()
        val chainId = if (cluster == "mainnet") "solana:mainnet" else "solana:devnet"
        return SeekerConnect(
            SeekerConnectConfig(
                identity = DappIdentity(
                    "VIGIL",
                    VigilApiClient.DEFAULT_PROXY_URL,
                    "/vex-icon.png",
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
        val m = "${Build.BRAND} ${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".lowercase()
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
                displayCurrency = DisplayCurrency.USD,
                usdToFiatRates = mapOf("USD" to 1.0),
                addressBookContacts = store.loadAddressBookContacts(),
                splitBillSessions = store.loadSplitBillSessions(),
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

    override fun onCleared() {
        super.onCleared()
        pendingAuthorizedAction = null
        snackbarActionCallback = null
        cancelClusterScopedJobs()
        stopQuoteLoop()
        foregroundWalletPulseJob?.cancel()
        radarJob?.cancel()
        searchJob?.cancel()
        alertSearchJob?.cancel()
        widgetSearchJob?.cancel()
        auditJob?.cancel()
        feedJob?.cancel()
        newsJob?.cancel()
        tokenNewsJob?.cancel()
        swapPickerSearchJob?.cancel()
        lstEarnJob?.cancel()
        linkInspectJob?.cancel()
        authCollectorJob?.cancel()
        walletWatchJob?.cancel()
        watchedPortfoliosJob?.cancel()
        watchedDetailHistoryJob?.cancel()
        watchlistHydrationJob?.cancel()
        walletFlowJob?.cancel()
        tokenClusterJob?.cancel()
        activeTxJob?.cancel()
        com.vigilseeker.app.nfc.SolanaPayNfcService.setActiveSolanaPayUri(null)
        priceStream.destroy()
        networkMonitor.stop()
    }

    // ---- App Lifecycle Hooks (Battery & WebSocket Hygiene) ----

    fun onAppForegroundStart() {
        networkMonitor.start()
        priceStream.setOnline(networkMonitor.isOnline.value)
        priceStream.onStart()
        syncSubscribedMints()
        // Reconcile any state mutated in the background by AlertMonitorWorker
        val freshAlerts = store.loadAlerts()
        val freshPlans = store.loadExitPlans()
        val freshWatched = store.loadWatchedWallets()
        _uiState.update { s ->
            if (s.alerts != freshAlerts || s.exitPlans != freshPlans || s.watchedWallets != freshWatched) {
                s.copy(
                    alerts = freshAlerts,
                    exitPlans = freshPlans,
                    watchedWallets = freshWatched,
                )
            } else {
                s
            }
        }
        val current = _uiState.value
        val wasBackgrounded = lastBackgroundedAtMs > 0L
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
        // Resume live Swap quote loop if Swap sheet stayed open in MARKET mode
        if (current.showBuySheet &&
            current.swapOrderMode == SwapOrderMode.MARKET &&
            current.swapReceipt == null &&
            !current.txInFlight &&
            !shouldLock
        ) {
            requestSwapQuote(
                payAsset = current.swapPayAsset,
                receiveAsset = current.swapReceiveAsset,
                amountStr = current.buySolInput,
                slippageBps = current.swapSlippageBps,
            )
        }
        // Automatically detect any incoming Split Bill payments received while app was in background
        if (current.walletAddress != null && current.splitBillSessions.any {
                it.hostWalletAddress == current.walletAddress &&
                    it.cluster == current.solanaCluster &&
                    !it.isFullySettled
            }
        ) {
            checkSplitBillPaymentsNow()
        }
        startForegroundWalletPulse(checkImmediatelyOnResume = wasBackgrounded)
        if (current.activeTab == VigilTab.ALERTS &&
            current.alertsActiveSection == 0 &&
            current.watchedWallets.isNotEmpty() &&
            System.currentTimeMillis() - lastWatchedPortfoliosFetchedMs > 60_000L
        ) {
            refreshWatchedWalletPortfolios(force = false)
        }
    }

    fun onAppForegroundStop(isConfigChange: Boolean = false) {
        foregroundWalletPulseJob?.cancel()
        foregroundWalletPulseJob = null
        stopQuoteLoop()
        priceStream.onStop()
        networkMonitor.stop()
        if (!isConfigChange) {
            lastBackgroundedAtMs = System.currentTimeMillis()
        }
        val s = _uiState.value
        externalWalletHandoffActive = s.isWalletBusy || s.txInFlight
    }

    /**
     * Lightweight Solana-RPC-only head-signature pulse while VIGIL is visible in the foreground
     * (0 CoinGecko calls). Automatically refreshes balance/history and posts an Android transfer
     * notification whenever a new incoming or external transaction lands on the connected wallet.
     */
    private fun startForegroundWalletPulse(checkImmediatelyOnResume: Boolean) {
        foregroundWalletPulseJob?.cancel()
        foregroundWalletPulseJob = viewModelScope.launch {
            if (checkImmediatelyOnResume) {
                delay(900L)
            } else {
                delay(12_000L)
            }
            while (isActive) {
                val cur = _uiState.value
                val wallet = cur.walletAddress
                val cluster = cur.solanaCluster
                if (!wallet.isNullOrBlank() && cur.isOnline && !cur.txInFlight && !cur.isWalletBusy) {
                    val headSig = runCatching {
                        rpcClient.fetchLatestWalletHeadSignature(wallet, cluster)
                    }.getOrNull()
                    if (!headSig.isNullOrBlank()) {
                        val key = "$cluster:$wallet:$headSig"
                        val prevKey = lastObservedHeadSigKey
                        val cursor = store.loadOwnWalletGuardCursor(wallet, cluster)
                        val unseenComparedToCursor = cursor.baselineSeeded &&
                            headSig != cursor.lastNotifiedSignature &&
                            !store.hasNotifiedTransfer(wallet, "LOCAL_TX", headSig) &&
                            !store.hasNotifiedTransfer(wallet, "RECEIVE", headSig) &&
                            !store.hasNotifiedTransfer(wallet, "OUTFLOW", headSig)
                        lastObservedHeadSigKey = key
                        if ((prevKey != null && prevKey != key) || unseenComparedToCursor) {
                            refreshWalletState(wallet)
                            scanOwnWalletProtection(wallet)
                        }
                    }
                }
                delay(14_000L)
            }
        }
    }

    private fun observeNetworkConnectivity() {
        networkMonitor.isOnline
            .onEach { online ->
                val wasOffline = !_uiState.value.isOnline
                _uiState.update { it.copy(isOnline = online) }
                priceStream.setOnline(online)
                if (online && wasOffline) {
                    showSnackbar("Back online, refreshing data")
                    refreshRadar(fromPull = false)
                    val cur = _uiState.value
                    if (cur.newsArticles.isEmpty() || cur.newsError != null) {
                        loadNewsFeed(loadMore = false)
                    }
                    if (cur.lstEarnBundle == null && cur.lstEarnError != null) {
                        loadLstEarnOptions()
                    }
                    cur.walletAddress?.let { addr ->
                        refreshWalletState(addr)
                        scanOwnWalletProtection(addr)
                        if (cur.solanaCluster == "mainnet") {
                            loadLimitOrders(silent = true)
                        }
                        if (cur.showWalletCleanupSheet && cur.cleanupError != null) {
                            scanOwnWalletCleanup(addr)
                        }
                    }
                    if (cur.watchedWallets.isNotEmpty()) {
                        _uiState.update { it.copy(watchedPortfolioErrors = emptyMap()) }
                        refreshWatchedWalletPortfolios(force = true)
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    private fun observeLiveTicksForExitPlans() {
        priceStream.livePrices
            .onEach { ticks ->
                if (ticks.isEmpty()) return@onEach
                val state = _uiState.value
                val activeWallet = state.walletAddress
                val activePlans = state.exitPlans.filter { plan ->
                    plan.active && !plan.isTriggered &&
                        plan.cluster.equals(state.solanaCluster, ignoreCase = true) &&
                        (plan.walletAddress.isBlank() || (activeWallet != null && plan.walletAddress.equals(activeWallet, ignoreCase = true)))
                }
                if (activePlans.isEmpty()) return@onEach
                val pools = state.activePools
                withContext(Dispatchers.Default) {
                    val priceMap = ticks.mapValues { it.value.priceUsd to it.value.change24h }
                    evaluateExitPlans(
                        pools = pools,
                        batchPrices = priceMap,
                        snapshots = emptyMap(),
                        persistOnlyOnTrigger = true,
                    )
                }
            }
            .launchIn(viewModelScope)
    }

    private fun refreshWalletAvailability() {
        val avail = runCatching { seekerConnect.walletAvailability().name }.getOrDefault("OTHER")
        _uiState.update { it.copy(walletAvailability = avail) }
    }

    // ---- Top-Layer Snackbar with Optional Undo / Retry ----

    private fun sanitizeUserMessage(raw: String): String {
        val t = raw.trim()
        return when {
            t.contains("Unable to resolve host", ignoreCase = true) ||
                t.contains("UnknownHostException", ignoreCase = true) ||
                t.contains("No address associated with hostname", ignoreCase = true) ||
                t.contains("Failed to connect to", ignoreCase = true) ||
                t.contains("ECONNREFUSED", ignoreCase = true) ||
                t.contains("Network is unreachable", ignoreCase = true) ->
                "Network unreachable. Check your internet connection and try again."
            t.contains("SocketTimeoutException", ignoreCase = true) ||
                t.contains("SSLHandshakeException", ignoreCase = true) ->
                "Connection timed out. Please try again."
            else -> t
        }
    }

    fun showSnackbar(
        text: String,
        actionLabel: String? = null,
        isError: Boolean = false,
        durationMs: Long = if (actionLabel != null) 4_800L else 3_000L,
        onAction: (() -> Unit)? = null,
    ) {
        snackbarJob?.cancel()
        snackbarActionCallback = onAction
        val cleanText = sanitizeUserMessage(text)
        val msg = SnackbarMessage(
            id = System.currentTimeMillis(),
            text = cleanText,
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
            is ParsedSolanaTarget.WebOrBlinkUrl -> {
                val hostLabel = runCatching { java.net.URI(parsed.url.removePrefix("solana-action:").removePrefix("solana:")).host }
                    .getOrNull()?.takeIf { it.isNotBlank() } ?: parsed.url.take(28)
                ClipboardSuggestion(
                    rawValue = parsed.url,
                    displayLabel = hostLabel,
                    isSkrDomain = false,
                    isWebLink = true,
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
        when {
            s.isWebLink -> openLinkInspector(s.rawValue)
            s.isSkrDomain -> {
                _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = s.rawValue) }
                scanWalletXray(s.rawValue)
            }
            else -> openTokenAudit(s.rawValue)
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
        openLinkUrl: String? = null,
        openAlertMint: String? = null,
        openAlertSymbol: String? = null,
        openAlertPriceUsd: Double = 0.0,
        openAlertLiquidityUsd: Double = 0.0,
        openAlertImageUrl: String? = null,
        watchWalletAddress: String? = null,
    ) {
        // Clear any stale foreground overlay sheets and stop running quote/audit jobs so deep links always land cleanly
        auditJob?.cancel()
        stopQuoteLoop()
        if (!openTab.equals("WIDGET_CONFIG", ignoreCase = true)) {
            clearSubScreens()
        }
        _uiState.update {
            it.copy(
                showWalletCleanupSheet = false,
                showBuySheet = false,
                showWalletInspectorSheet = false,
                selectedPool = null,
                activeAuditMint = null,
                tokenAudit = null,
                isAuditingToken = false,
                auditDetectedWallet = false,
                auditError = null,
            )
        }
        when (openTab?.uppercase(Locale.US)) {
            "NEWS" -> selectTab(VigilTab.NEWS)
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
        if (!watchWalletAddress.isNullOrBlank()) {
            clearSubScreens()
            selectTab(VigilTab.ALERTS)
            selectAlertsSection(0)
            openAddWatchedWalletSheet(prefillAddress = watchWalletAddress.trim())
            return
        }
        if (!openAlertMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openAlertMint)) {
            clearSubScreens()
            selectTab(VigilTab.ALERTS)
            selectAlertsSection(2)
            val sym = openAlertSymbol?.trim()?.takeIf { it.isNotBlank() } ?: openAlertMint.take(4).uppercase(Locale.US)
            val price = openAlertPriceUsd.takeIf { it.isFinite() && it > 0.0 }
                ?: livePrices.value[openAlertMint]?.priceUsd
                ?: findKnownPriceForMint(openAlertMint)
                ?: 0.0
            openNewAlertSheet(
                preset = AlertTokenPreset(
                    symbol = sym,
                    name = sym,
                    tokenAddress = openAlertMint,
                    currentPriceUsd = price,
                    liquidityUsd = openAlertLiquidityUsd.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
                    imageUrl = openAlertImageUrl?.takeIf { it.isNotBlank() },
                ),
            )
            return
        }
        if (!openLinkUrl.isNullOrBlank()) {
            openLinkInspector(openLinkUrl)
            return
        }
        if (!openWallet.isNullOrBlank()) {
            clearSubScreens()
            _uiState.update { it.copy(showWalletInspectorSheet = true, xrayInputAddress = openWallet) }
            scanWalletXray(openWallet)
            return
        }
        if (!openSellMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openSellMint)) {
            clearSubScreens()
            openSellSheet(
                mint = openSellMint,
                sellPercent = sellPercent,
                bannerLabel = "Exit plan: selling ${sellPercent.coerceIn(10, 100)}% to SOL",
            )
            return
        }
        if (!openSwapMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openSwapMint)) {
            clearSubScreens()
            openTokenAudit(openSwapMint)
            viewModelScope.launch {
                delay(280L)
                openBuySheet(openSwapMint)
            }
        } else if (!openMint.isNullOrBlank() && SolanaMath.isValidBase58Address(openMint)) {
            clearSubScreens()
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
                    val activeCluster = _uiState.value.solanaCluster
                    val bootKey = "$activeCluster:$effectiveAddr"
                    seedOwnWalletGuardBaselineQuietly(effectiveAddr, activeCluster)
                    if (effectiveAddr != prevAddr || lastBootstrappedWalletKey != bootKey || _uiState.value.ownWalletXray == null) {
                        bootstrapConnectedWallet(effectiveAddr, activeCluster)
                    } else if (_uiState.value.walletCleanupReport == null && !_uiState.value.isScanningCleanup) {
                        scanOwnWalletCleanup(effectiveAddr)
                    }
                } else {
                    lastBootstrappedWalletKey = null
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
                            selectedDustAccountAddresses = emptySet(),
                            safeHavenSelectedMints = emptySet(),
                            safeHavenQuotes = emptyMap(),
                            confirmReclaimRent = false,
                            confirmRevokeApproval = null,
                            confirmRevokeAllApprovals = false,
                            ownWalletHistory = emptyList(),
                            ownHistoryNextBefore = null,
                            ownHistoryHasMore = false,
                            ownHistoryError = null,
                            activeLimitOrders = emptyList(),
                            limitOrdersHistory = emptyList(),
                            limitOrdersError = null,
                            sendFirewallReport = null,
                            sendFirewallAckAddress = null,
                            sendTransferReceipt = null,
                            activePayDraft = null,
                            swapReceipt = null,
                            lastReceivedPaymentNotice = null,
                            pendingTxAuthSummary = null,
                        )
                    }
                }
            }
            .launchIn(viewModelScope)
    }

    private fun bootstrapConnectedWallet(address: String, cluster: String) {
        lastBootstrappedWalletKey = "$cluster:$address"
        refreshWalletState(address)
        scanOwnWalletProtection(address)
        scanOwnWalletCleanup(address)
    }

    private fun cancelClusterScopedJobs() {
        walletStateJob?.cancel()
        ownWalletScanJob?.cancel()
        ownHistoryJob?.cancel()
        cleanupScanJob?.cancel()
        ownGuardSeedJob?.cancel()
        standardReceivePollJob?.cancel()
        splitBillCheckJob?.cancel()
        safeHavenQuoteJob?.cancel()
        ataCheckJob?.cancel()
        sendFirewallJob?.cancel()
        limitOrdersJob?.cancel()
        skrResolveJob?.cancel()
        swapReceiveAuditJob?.cancel()
        pendingAuthorizedAction = null
        recentlyBoughtMints.clear()
        lastObservedHeadSigKey = null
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

    private fun seedOwnWalletGuardBaselineQuietly(address: String, cluster: String) {
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val existing = store.loadOwnWalletGuardCursor(address, cleanCluster)
        if (existing.baselineSeeded) return
        ownGuardSeedJob?.cancel()
        ownGuardSeedJob = viewModelScope.launch {
            val headSig = runCatching {
                rpcClient.fetchLatestWalletHeadSignature(address, cleanCluster)
            }.getOrNull()
            // Re-check in case loadOwnWalletHistory already seeded while RPC was in flight
            if (store.loadOwnWalletGuardCursor(address, cleanCluster).baselineSeeded) return@launch
            if (!headSig.isNullOrBlank()) {
                lastObservedHeadSigKey = "$cleanCluster:$address:$headSig"
            }
            store.saveOwnWalletGuardCursor(
                OwnWalletGuardCursor(
                    address = address,
                    cluster = cleanCluster,
                    baselineSeeded = true,
                    lastNotifiedSignature = headSig,
                    // Subtract 12s clock-skew margin so a transfer confirmed right after connecting is never dropped
                    lastNotifiedBlockTimeMs = (System.currentTimeMillis() - 12_000L).coerceAtLeast(0L),
                ),
            )
        }
    }

    fun requestClusterSwitch(cluster: String) {
        val clean = if (cluster == "devnet") "devnet" else "mainnet"
        if (clean == _uiState.value.solanaCluster) return
        if (_uiState.value.txInFlight || _uiState.value.isWalletBusy) {
            showSnackbar("Wait for the current transaction to finish before switching network", isError = true)
            return
        }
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
        lastBootstrappedWalletKey = null
        lastLimitOrdersFetchedMs = 0L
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
                selectedDustAccountAddresses = emptySet(),
                safeHavenSelectedMints = emptySet(),
                safeHavenQuotes = emptyMap(),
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
                swapReceipt = null,
                sendTransferReceipt = null,
                activePayDraft = null,
                lastReceivedPaymentNotice = null,
                pendingTxAuthSummary = null,
                activeLimitOrders = emptyList(),
                limitOrdersHistory = emptyList(),
                limitOrdersError = null,
                sendFirewallReport = null,
                sendFirewallAckAddress = null,
                isCheckingSendFirewall = false,
                recipientNeedsAtaCreation = false,
                isCheckingRecipientAta = false,
                airdropStatusMessage = null,
                airdropStatusIsError = false,
            )
        }
        if (clean == "mainnet" && keepWallet != null) {
            loadLimitOrders(silent = false)
        }
        seekerConnect = buildSeekerConnect(clean)
        bindSeekerAuthFlow()
        viewModelScope.launch {
            refreshWalletAvailability()
            seekerConnect.restore()
            if (keepWallet != null) {
                seedOwnWalletGuardBaselineQuietly(keepWallet, clean)
                bootstrapConnectedWallet(keepWallet, clean)
            }
            VigilHomeWidgetProvider.triggerImmediateSync(getApplication(), forceNetwork = false)
            val after = _uiState.value
            if (after.showBuySheet && after.swapOrderMode == SwapOrderMode.MARKET && after.swapReceipt == null) {
                requestSwapQuote(
                    payAsset = after.swapPayAsset,
                    receiveAsset = after.swapReceiveAsset,
                    amountStr = after.buySolInput,
                    slippageBps = after.swapSlippageBps,
                )
            }
        }
        showSnackbar(if (clean == "mainnet") "Switched to Solana Mainnet" else "Switched to Solana Devnet")
    }

    // ---- Navigation & Modals ----

    fun selectTab(tab: VigilTab) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(activeTab = tab) }
        if (tab == VigilTab.NEWS &&
            _uiState.value.newsArticles.isEmpty() &&
            !_uiState.value.isLoadingNews
        ) {
            loadNewsFeed(loadMore = false)
        }
        if (tab == VigilTab.SCAN && _uiState.value.fxRates.tokens.isEmpty()) {
            loadFxRates()
        }
        if (tab == VigilTab.ALERTS && _uiState.value.watchedWallets.isNotEmpty()) {
            val s = _uiState.value
            if (System.currentTimeMillis() - lastWalletWatchFetchedMs > 25_000L) {
                refreshWalletWatchFeed(showSpinner = s.walletWatchEvents.isEmpty(), notifyNew = false)
            }
            val missingNotLoading = s.watchedWallets.any {
                !s.watchedWalletPortfolios.containsKey(it.address) &&
                    it.address !in s.loadingWatchedPortfolios
            }
            val staleAndIdle = s.loadingWatchedPortfolios.isEmpty() &&
                System.currentTimeMillis() - lastWatchedPortfoliosFetchedMs > 60_000L
            if (missingNotLoading || staleAndIdle) {
                refreshWatchedWalletPortfolios(force = staleAndIdle)
            }
        }
        if (tab == VigilTab.ALERTS &&
            _uiState.value.solanaCluster == "mainnet" &&
            !_uiState.value.walletAddress.isNullOrBlank()
        ) {
            loadLimitOrders(silent = _uiState.value.activeLimitOrders.isNotEmpty())
        }
        if (tab == VigilTab.VAULT &&
            _uiState.value.lstEarnBundle == null &&
            !_uiState.value.isLoadingLstEarn
        ) {
            loadLstEarnOptions()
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
            VigilSubScreen.SAFE_HAVEN_SWEEP -> safeHavenQuoteJob?.cancel()
            VigilSubScreen.LINK_INSPECTOR -> linkInspectJob?.cancel()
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
        if (!enabled && _uiState.value.isPinEnabled && _uiState.value.requireAuthForTransactions) {
            gateTransaction("Turn off pre-transaction PIN verification", host = null) { _ ->
                securityStore.setRequireAuthForTransactions(false)
                _uiState.update { it.copy(requireAuthForTransactions = false) }
            }
            return
        }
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

    fun setDisplayCurrency(@Suppress("UNUSED_PARAMETER") currency: DisplayCurrency) {
        securityStore.saveDisplayCurrency(DisplayCurrency.USD)
        _uiState.update { it.copy(displayCurrency = DisplayCurrency.USD, usdToFiatRates = mapOf("USD" to 1.0)) }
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
     * runs after the user re-authenticates with PIN or biometrics. Never captures a stale Activity reference:
     * the live [ComponentActivity] is supplied fresh on [onTransactionAuthenticated].
     */
    fun gateTransaction(
        summary: String,
        host: ComponentActivity? = null,
        action: (ComponentActivity?) -> Unit,
    ) {
        val s = _uiState.value
        if (s.isPinEnabled && s.requireAuthForTransactions) {
            pendingAuthorizedAction = action
            _uiState.update { it.copy(pendingTxAuthSummary = summary) }
        } else {
            action(host)
        }
    }

    fun onTransactionAuthenticated(host: ComponentActivity? = null) {
        val action = pendingAuthorizedAction
        pendingAuthorizedAction = null
        _uiState.update { it.copy(pendingTxAuthSummary = null) }
        action?.invoke(host)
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
                if (it.id == editId) {
                    val targetChanged = !it.addressOrDomain.equals(cleanTarget, ignoreCase = true)
                    it.copy(
                        name = cleanName,
                        addressOrDomain = cleanTarget,
                        resolvedAddress = if (targetChanged) {
                            cleanTarget.takeIf { addr -> SolanaMath.isValidBase58Address(addr) }
                        } else {
                            it.resolvedAddress
                        },
                        note = note.trim(),
                    )
                } else {
                    it
                }
            }
        } else {
            existing + AddressBookContact(
                id = "ct_${System.currentTimeMillis()}",
                name = cleanName,
                addressOrDomain = cleanTarget,
                resolvedAddress = cleanTarget.takeIf { SolanaMath.isValidBase58Address(it) },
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
        dismissAuditSheet()
        stopQuoteLoop()
        _uiState.update {
            it.copy(
                showBuySheet = false,
                showWalletCleanupSheet = false,
                showWalletInspectorSheet = true,
                xrayInputAddress = addressOrDomain,
            )
        }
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

    private fun refreshWatchlistPools(forceNetwork: Boolean = false) {
        val state = _uiState.value
        val mints = state.watchlistMints
        if (mints.isEmpty()) {
            _uiState.update { it.copy(watchlistPools = emptyList()) }
            return
        }

        val knownPools = buildList {
            state.feedStates.values.forEach { addAll(it.items) }
            state.searchResults?.let { addAll(it) }
            state.selectedPool?.let { add(it) }
        }.associateBy { it.tokenAddress }

        fun resolveCurrent(snapshotMap: Map<String, PoolRadarItem>): List<PoolRadarItem> {
            val cur = _uiState.value
            val curKnown = buildList {
                cur.feedStates.values.forEach { addAll(it.items) }
                cur.searchResults?.let { addAll(it) }
                cur.selectedPool?.let { add(it) }
            }.associateBy { it.tokenAddress }
            return cur.watchlistMints.mapNotNull { m ->
                val pool = curKnown[m]
                    ?: snapshotMap[m]
                    ?: if (m == SOL_MINT && cur.market.solPriceUsd > 0.0) buildLiveSolWatchlistPool(cur.market) else null
                if (pool != null && m == SOL_MINT && cur.market.solMarketCapUsd > 0.0) {
                    pool.copy(name = "Solana", fdvUsd = cur.market.solMarketCapUsd)
                } else {
                    pool
                }
            }
        }

        _uiState.update { it.copy(watchlistPools = resolveCurrent(watchlistSnapshotPools)) }

        val toHydrate = mints.filter { m ->
            m != SOL_MINT && SolanaMath.isValidBase58Address(m) &&
                (forceNetwork || (knownPools[m] == null && watchlistSnapshotPools[m] == null))
        }
        if (toHydrate.isEmpty()) return

        watchlistHydrationJob?.cancel()
        watchlistHydrationJob = viewModelScope.launch {
            val snaps = runCatching {
                apiClient.fetchMultiTokenSnapshots(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    mints = toHydrate,
                    network = "mainnet",
                )
            }.getOrDefault(emptyMap())
            if (snaps.isEmpty()) return@launch
            val hydrated = watchlistSnapshotPools.toMutableMap()
            snaps.forEach { (mint, snap) ->
                hydrated[mint] = PoolRadarItem(
                    id = "wl_$mint",
                    poolAddress = mint,
                    tokenAddress = mint,
                    symbol = snap.symbol ?: mint.take(4).uppercase(),
                    name = snap.name ?: snap.symbol ?: PriceFormatter.shortAddress(mint, 4, 4),
                    dexName = "Solana",
                    priceUsd = snap.priceUsd,
                    priceChange5m = 0.0,
                    priceChange1h = 0.0,
                    priceChange24h = snap.priceChange24h,
                    liquidityUsd = snap.liquidityUsd,
                    volume24hUsd = snap.volume24hUsd,
                    fdvUsd = snap.fdvUsd,
                    buys1h = 0,
                    sells1h = 0,
                    poolAgeHours = null,
                    sparkline = emptyList(),
                    riskScore = snap.riskScore,
                    healthScore = snap.healthScore,
                    riskLevel = snap.riskLevel,
                    signals = emptyList(),
                    imageUrl = snap.imageUrl,
                )
            }
            watchlistSnapshotPools = hydrated
            _uiState.update { it.copy(watchlistPools = resolveCurrent(watchlistSnapshotPools)) }
        }
    }

    private fun buildLiveSolWatchlistPool(market: MarketOverview): PoolRadarItem =
        PoolRadarItem(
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
            poolAgeHours = null,
            sparkline = market.solSparkline7d,
            riskScore = 0,
            healthScore = 100,
            riskLevel = RiskLevel.LOW,
            signals = emptyList(),
            coingeckoCoinId = "solana",
            imageUrl = market.solImageUrl,
        )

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
            is ParsedSolanaTarget.WebOrBlinkUrl -> {
                openLinkInspector(parsed.url)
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
                    if (err is CancellationException) throw err
                    _uiState.update {
                        it.copy(isSearching = false, radarError = sanitizeUserMessage(err.message ?: "Search unavailable"))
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
        if (!fromPull && radarJob?.isActive == true) return
        radarJob?.cancel()
        radarJob = viewModelScope.launch {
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
                    refreshWatchlistPools(forceNetwork = fromPull)
                    syncSubscribedMints()
                    VigilHomeWidgetProvider.updateFromApp(getApplication(), bundle.market, bundle.pools)
                    evaluateGuards(bundle.market, bundle.pools)
                    evaluateExitPlans(bundle.pools)
                    val activeFeed = _uiState.value.activeFeedTab
                    if (_uiState.value.activeTab == VigilTab.NEWS) {
                        loadNewsFeed(loadMore = false)
                    }
                    if (activeFeed == FeedTab.TOP_VOLUME || activeFeed == FeedTab.NEW_POOLS || activeFeed == FeedTab.STOCKS) {
                        fetchPaginatedFeed(activeFeed, page = 1, append = false)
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
        clearSubScreens()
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
                showWalletCleanupSheet = false,
                swapReceipt = null,
            )
        }
        syncSubscribedMints()
        fetchAuditForCurrent(pool.tokenAddress, ChartTimeframe.H24)
    }

    fun openTokenAudit(mintAddress: String, fromScan: Boolean = false) {
        val clean = mintAddress.trim()
        HapticEngine.pulseTick(getApplication())
        clearSubScreens()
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
                showWalletCleanupSheet = false,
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

    // ---- Any-to-Any Swap, Live 8s Auto-Refresh, Pre-Sign Safety & Post-Swap Receipt ----

    private fun resolveSwapAsset(
        mint: String,
        fallbackSymbol: String? = null,
        fallbackName: String? = null,
        fallbackImageUrl: String? = null,
        fallbackPriceUsd: Double? = null,
    ): SwapTokenAsset {
        val clean = mint.trim()
        val state = _uiState.value
        val ticks = livePrices.value

        if (clean == SOL_MINT) {
            val solPrice = ticks[SOL_MINT]?.priceUsd?.takeIf { it > 0.0 }
                ?: state.market.solPriceUsd.takeIf { it > 0.0 }
                ?: fallbackPriceUsd?.takeIf { it > 0.0 }
                ?: 0.0
            return DEFAULT_SOL_ASSET.copy(
                imageUrl = state.market.solImageUrl ?: DEFAULT_SOL_ASSET.imageUrl,
                priceUsd = solPrice,
            )
        }

        val holding = state.ownWalletXray?.holdings?.firstOrNull { it.mint.equals(clean, ignoreCase = true) }
        val auditMatch = state.swapReceiveAudit?.takeIf { it.tokenAddress.equals(clean, ignoreCase = true) }
            ?: state.tokenAudit?.takeIf { it.tokenAddress.equals(clean, ignoreCase = true) }
        val poolMatch = state.selectedPool?.takeIf { it.tokenAddress.equals(clean, ignoreCase = true) }
            ?: state.feedStates.values.asSequence().flatMap { it.items.asSequence() }
                .firstOrNull { it.tokenAddress.equals(clean, ignoreCase = true) }
            ?: state.swapPickerSearchResults.firstOrNull { it.tokenAddress.equals(clean, ignoreCase = true) }
            ?: state.searchResults.orEmpty().firstOrNull { it.tokenAddress.equals(clean, ignoreCase = true) }
        val quickMatch = QUICK_SWAP_ASSETS.firstOrNull { it.mint.equals(clean, ignoreCase = true) }

        val resolvedDecimals = holding?.decimals
            ?: auditMatch?.security?.decimals
            ?: KNOWN_TOKEN_DECIMALS[clean]
            ?: quickMatch?.decimals
            ?: 6

        val resolvedPrice = ticks[clean]?.priceUsd?.takeIf { it > 0.0 }
            ?: auditMatch?.priceUsd?.takeIf { it > 0.0 }
            ?: holding?.priceUsd?.takeIf { it > 0.0 }
            ?: poolMatch?.priceUsd?.takeIf { it > 0.0 }
            ?: (if (clean == SKR_MINT) state.market.skrPriceUsd?.takeIf { it > 0.0 } else null)
            ?: (if (clean == USDC_MINT || clean == USDT_MINT) 1.0 else null)
            ?: fallbackPriceUsd?.takeIf { it > 0.0 }
            ?: quickMatch?.priceUsd
            ?: 0.0

        val resolvedSymbol = (
            quickMatch?.symbol
                ?: auditMatch?.symbol?.takeIf { it.isNotBlank() }
                ?: holding?.symbol?.takeIf { it.isNotBlank() }
                ?: poolMatch?.symbol?.takeIf { it.isNotBlank() }
                ?: fallbackSymbol?.takeIf { it.isNotBlank() }
                ?: clean.take(4).uppercase()
            )
        val resolvedName = (
            quickMatch?.name
                ?: auditMatch?.name?.takeIf { it.isNotBlank() }
                ?: holding?.name?.takeIf { it.isNotBlank() }
                ?: poolMatch?.name?.takeIf { it.isNotBlank() }
                ?: fallbackName?.takeIf { it.isNotBlank() }
                ?: resolvedSymbol
            )
        val resolvedImage = holding?.imageUrl
            ?: auditMatch?.imageUrl
            ?: poolMatch?.imageUrl
            ?: fallbackImageUrl
            ?: quickMatch?.imageUrl

        val resolvedRisk = if (clean in SAFE_SETTLEMENT_MINTS) {
            RiskLevel.LOW
        } else {
            auditMatch?.riskLevel ?: holding?.riskLevel ?: poolMatch?.riskLevel ?: quickMatch?.riskLevel
        }

        return SwapTokenAsset(
            mint = clean,
            symbol = resolvedSymbol,
            name = resolvedName,
            decimals = resolvedDecimals.coerceIn(0, 18),
            imageUrl = resolvedImage,
            priceUsd = resolvedPrice,
            riskLevel = resolvedRisk,
            isVerified = clean in SAFE_SETTLEMENT_MINTS || holding?.isVerified == true || quickMatch?.isVerified == true,
        )
    }

    private fun defaultSwapAmountForPayAsset(payAsset: SwapTokenAsset): String {
        return when (payAsset.mint) {
            SOL_MINT -> "0.1"
            USDC_MINT, USDT_MINT -> {
                val held = swapAssetBalance(payAsset.mint)
                if (held != null && held > 0.0 && held < 10.0) {
                    BigDecimal.valueOf(held * 0.5).setScale(2, RoundingMode.DOWN).stripTrailingZeros().toPlainString()
                        .takeIf { it != "0" } ?: "1"
                } else {
                    "10"
                }
            }
            else -> {
                val held = swapAssetBalance(payAsset.mint)
                if (held != null && held > 0.0) {
                    BigDecimal.valueOf(held * 0.5)
                        .setScale(minOf(payAsset.decimals, 4), RoundingMode.DOWN)
                        .stripTrailingZeros()
                        .toPlainString()
                        .takeIf { it != "0" } ?: "1"
                } else {
                    "10"
                }
            }
        }
    }

    fun swapAssetBalance(mint: String): Double? {
        return if (mint.equals(SOL_MINT, ignoreCase = true)) {
            _uiState.value.solBalanceCluster
        } else {
            connectedTokenBalance(mint)
        }
    }

    fun openSwapHub() {
        HapticEngine.pulseTick(getApplication())
        val state = _uiState.value
        val solBal = state.solBalanceCluster ?: 0.0
        val usdcBal = connectedTokenBalance(USDC_MINT) ?: 0.0
        val topHeldNonSol = state.ownWalletXray?.holdings
            ?.firstOrNull { !it.isNativeSol && !it.isSpamOrDust && it.balance > 0.0 && it.valueUsd >= 0.25 }

        val payAsset = when {
            solBal >= 0.005 || (usdcBal <= 0.0 && topHeldNonSol == null) -> resolveSwapAsset(SOL_MINT)
            usdcBal >= 1.0 -> resolveSwapAsset(USDC_MINT)
            topHeldNonSol != null -> resolveSwapAsset(topHeldNonSol.mint)
            else -> resolveSwapAsset(SOL_MINT)
        }
        val receiveAsset = if (payAsset.mint == SOL_MINT) {
            resolveSwapAsset(USDC_MINT)
        } else {
            resolveSwapAsset(SOL_MINT)
        }
        val initialAmt = defaultSwapAmountForPayAsset(payAsset)
        openSwapPair(payAsset, receiveAsset, initialAmt, activeSellExitBanner = null)
    }

    fun openBuySheet(explicitMint: String? = null) {
        val targetMint = explicitMint ?: _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress
        if (targetMint.isNullOrBlank()) {
            openSwapHub()
            return
        }
        HapticEngine.pulseTick(getApplication())
        val solBal = _uiState.value.solBalanceCluster ?: 0.0
        val usdcBal = connectedTokenBalance(USDC_MINT) ?: 0.0

        val (payAsset, receiveAsset) = when (targetMint) {
            SOL_MINT -> resolveSwapAsset(SOL_MINT) to resolveSwapAsset(USDC_MINT)
            USDC_MINT -> {
                if (solBal < 0.01 && usdcBal >= 1.0) {
                    resolveSwapAsset(USDC_MINT) to resolveSwapAsset(SOL_MINT)
                } else {
                    resolveSwapAsset(SOL_MINT) to resolveSwapAsset(USDC_MINT)
                }
            }
            else -> {
                val pay = if (solBal < 0.01 && usdcBal >= 1.0) {
                    resolveSwapAsset(USDC_MINT)
                } else {
                    resolveSwapAsset(SOL_MINT)
                }
                pay to resolveSwapAsset(targetMint)
            }
        }
        val initialAmt = defaultSwapAmountForPayAsset(payAsset)
        openSwapPair(payAsset, receiveAsset, initialAmt, activeSellExitBanner = null)
    }

    /**
     * Opens Swap Sheet pre-configured to sell a held token with the exact Exit Plan percentage.
     * Users can switch the receive output between SOL, USDC, or any token in 1 tap.
     */
    fun openSellSheet(
        mint: String,
        sellPercent: Int = 100,
        bannerLabel: String? = null,
    ) {
        val cleanMint = mint.trim()
        if (!SolanaMath.isValidBase58Address(cleanMint)) return
        HapticEngine.pulseTick(getApplication())
        if (cleanMint != SOL_MINT && _uiState.value.activeAuditMint != cleanMint) {
            openTokenAudit(cleanMint)
        }
        val cleanPct = sellPercent.coerceIn(10, 100)
        val payAsset = resolveSwapAsset(cleanMint)
        val receiveAsset = if (cleanMint == SOL_MINT) resolveSwapAsset(USDC_MINT) else resolveSwapAsset(SOL_MINT)
        val held = swapAssetBalance(cleanMint)
        val sellAmountStr = if (held != null && held > 0.0) {
            val maxSpend = if (cleanMint == SOL_MINT) {
                (BigDecimal.valueOf(held) - SolanaMath.FEE_BUFFER_SOL).max(BigDecimal.ZERO)
            } else {
                BigDecimal.valueOf(held)
            }
            val rawAmt = maxSpend
                .multiply(BigDecimal.valueOf(cleanPct / 100.0))
                .setScale(minOf(payAsset.decimals, 6), RoundingMode.DOWN)
                .stripTrailingZeros()
                .toPlainString()
            if (rawAmt == "0") "" else rawAmt
        } else {
            ""
        }
        openSwapPair(
            payAsset = payAsset,
            receiveAsset = receiveAsset,
            amountStr = sellAmountStr,
            activeSellExitBanner = bannerLabel ?: "Exit plan: selling $cleanPct% (tap output to switch SOL / USDC)",
        )
    }

    private fun openSwapPair(
        payAsset: SwapTokenAsset,
        receiveAsset: SwapTokenAsset,
        amountStr: String,
        activeSellExitBanner: String?,
    ) {
        // Clear any pushed sub-screen (e.g. SOL_EARN) so BuyTokenSheet ALWAYS renders cleanly on top
        clearSubScreens()
        val matchingAudit = _uiState.value.tokenAudit?.takeIf {
            it.tokenAddress.equals(receiveAsset.mint, ignoreCase = true)
        } ?: _uiState.value.swapReceiveAudit?.takeIf {
            it.tokenAddress.equals(receiveAsset.mint, ignoreCase = true)
        }
        _uiState.update {
            it.copy(
                showBuySheet = true,
                showWalletCleanupSheet = false,
                swapPayAsset = payAsset,
                swapReceiveAsset = receiveAsset,
                swapReceiveAudit = if (receiveAsset.mint in SAFE_SETTLEMENT_MINTS) null else matchingAudit,
                isAuditingSwapReceive = false,
                swapPickerSide = null,
                swapPickerQuery = "",
                swapPickerSearchResults = emptyList(),
                isSearchingSwapTokens = false,
                swapIsBuy = receiveAsset.mint !in SAFE_SETTLEMENT_MINTS || payAsset.mint == SOL_MINT,
                buySolInput = amountStr,
                activeSellExitBanner = activeSellExitBanner,
                jupiterQuote = null,
                quoteError = null,
                quoteSecondsLeft = QUOTE_REFRESH_SECONDS,
                swapReceipt = null,
                swapProgressLabel = null,
                confirmHoneypotSwap = false,
                swapOrderMode = SwapOrderMode.MARKET,
                limitTargetPriceInput = "",
            )
        }
        requestSwapQuote(payAsset, receiveAsset, amountStr, _uiState.value.swapSlippageBps)
        maybeAuditSwapReceiveToken(receiveAsset.mint, existingAudit = matchingAudit)
    }

    fun dismissBuySheet() {
        stopQuoteLoop()
        swapPickerSearchJob?.cancel()
        swapReceiveAuditJob?.cancel()
        _uiState.update {
            it.copy(
                showBuySheet = false,
                swapPickerSide = null,
                swapPickerQuery = "",
                swapPickerSearchResults = emptyList(),
                isSearchingSwapTokens = false,
                activeSellExitBanner = null,
                isFetchingQuote = false,
                quoteError = null,
                swapReceipt = null,
                swapProgressLabel = null,
                confirmHoneypotSwap = false,
                swapOrderMode = SwapOrderMode.MARKET,
                limitTargetPriceInput = "",
            )
        }
    }

    fun openSwapTokenPicker(side: SwapPickerSide) {
        HapticEngine.pulseTick(getApplication())
        swapPickerSearchJob?.cancel()
        _uiState.update {
            it.copy(
                swapPickerSide = side,
                swapPickerQuery = "",
                swapPickerSearchResults = emptyList(),
                isSearchingSwapTokens = false,
            )
        }
    }

    fun closeSwapTokenPicker() {
        swapPickerSearchJob?.cancel()
        _uiState.update {
            it.copy(
                swapPickerSide = null,
                swapPickerQuery = "",
                swapPickerSearchResults = emptyList(),
                isSearchingSwapTokens = false,
            )
        }
    }

    fun updateSwapPickerQuery(rawQuery: String) {
        val clean = rawQuery.take(64)
        _uiState.update { it.copy(swapPickerQuery = clean) }
        swapPickerSearchJob?.cancel()
        val trimmed = clean.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(swapPickerSearchResults = emptyList(), isSearchingSwapTokens = false) }
            return
        }
        swapPickerSearchJob = viewModelScope.launch {
            delay(240L)
            _uiState.update { it.copy(isSearchingSwapTokens = true) }
            runCatching {
                val pools = apiClient.searchPools(_uiState.value.proxyUrl, trimmed).toMutableList()
                // If user pasted a direct Solana mint CA not returned by search, resolve it via /tokens/multi
                if (SolanaMath.isValidBase58Address(trimmed) &&
                    pools.none { it.tokenAddress.equals(trimmed, ignoreCase = true) }
                ) {
                    val snaps = apiClient.fetchMultiTokenSnapshots(_uiState.value.proxyUrl, listOf(trimmed))
                    snaps[trimmed]?.let { snap ->
                        val sym = snap.symbol?.takeIf { it.isNotBlank() } ?: trimmed.take(4).uppercase()
                        val nm = snap.name?.takeIf { it.isNotBlank() } ?: sym
                        pools.add(
                            0,
                            PoolRadarItem(
                                id = trimmed,
                                poolAddress = trimmed,
                                tokenAddress = trimmed,
                                symbol = sym,
                                name = nm,
                                dexName = "Solana",
                                imageUrl = snap.imageUrl,
                                priceUsd = snap.priceUsd,
                                priceChange5m = 0.0,
                                priceChange1h = 0.0,
                                priceChange6h = 0.0,
                                priceChange24h = snap.priceChange24h,
                                volume24hUsd = snap.volume24hUsd,
                                liquidityUsd = snap.liquidityUsd,
                                fdvUsd = snap.fdvUsd,
                                buys1h = 0,
                                sells1h = 0,
                                poolAgeHours = null,
                                sparkline = emptyList(),
                                riskScore = snap.riskScore,
                                healthScore = snap.healthScore,
                                riskLevel = snap.riskLevel,
                                signals = emptyList(),
                            ),
                        )
                    }
                }
                pools.distinctBy { it.tokenAddress }.take(20)
            }.onSuccess { pools ->
                _uiState.update {
                    it.copy(
                        swapPickerSearchResults = pools,
                        isSearchingSwapTokens = false,
                    )
                }
            }.onFailure {
                if (it is CancellationException) throw it
                _uiState.update { s -> s.copy(isSearchingSwapTokens = false) }
            }
        }
    }

    fun selectSwapToken(side: SwapPickerSide, candidate: SwapTokenAsset) {
        HapticEngine.pulseTick(getApplication())
        val state = _uiState.value
        val resolved = resolveSwapAsset(
            mint = candidate.mint,
            fallbackSymbol = candidate.symbol,
            fallbackName = candidate.name,
            fallbackImageUrl = candidate.imageUrl,
            fallbackPriceUsd = candidate.priceUsd,
        )
        val other = if (side == SwapPickerSide.PAY) state.swapReceiveAsset else state.swapPayAsset

        // Picking the exact asset on the opposite side cleanly flips the swap pair!
        if (resolved.mint.equals(other.mint, ignoreCase = true)) {
            closeSwapTokenPicker()
            flipSwapDirection()
            return
        }

        val nextPay = if (side == SwapPickerSide.PAY) resolved else state.swapPayAsset
        val nextReceive = if (side == SwapPickerSide.RECEIVE) resolved else state.swapReceiveAsset
        val nextAmount = if (side == SwapPickerSide.PAY) {
            val cur = state.buySolInput
            if (SolanaMath.parsePositiveDecimal(cur) == null) {
                defaultSwapAmountForPayAsset(nextPay)
            } else {
                cur
            }
        } else {
            state.buySolInput
        }
        val matchingAudit = state.tokenAudit?.takeIf {
            it.tokenAddress.equals(nextReceive.mint, ignoreCase = true)
        } ?: state.swapReceiveAudit?.takeIf {
            it.tokenAddress.equals(nextReceive.mint, ignoreCase = true)
        }

        swapPickerSearchJob?.cancel()
        _uiState.update {
            it.copy(
                swapPickerSide = null,
                swapPickerQuery = "",
                swapPickerSearchResults = emptyList(),
                isSearchingSwapTokens = false,
                swapPayAsset = nextPay,
                swapReceiveAsset = nextReceive,
                swapReceiveAudit = if (nextReceive.mint in SAFE_SETTLEMENT_MINTS) null else matchingAudit,
                swapIsBuy = nextReceive.mint !in SAFE_SETTLEMENT_MINTS || nextPay.mint == SOL_MINT,
                buySolInput = nextAmount,
                activeSellExitBanner = null,
                jupiterQuote = null,
                quoteError = null,
                confirmHoneypotSwap = false,
                limitTargetPriceInput = if (state.swapOrderMode == SwapOrderMode.LIMIT) {
                    LimitOrderEngine.defaultTargetPriceInput(
                        payMint = nextPay.mint,
                        receiveMint = nextReceive.mint,
                        payPriceUsd = resolveEffectiveUsdPrice(nextPay),
                        receivePriceUsd = resolveEffectiveUsdPrice(nextReceive),
                    )
                } else {
                    ""
                },
            )
        }
        if (_uiState.value.swapOrderMode == SwapOrderMode.MARKET) {
            requestSwapQuote(nextPay, nextReceive, nextAmount, state.swapSlippageBps)
        }
        if (side == SwapPickerSide.RECEIVE) {
            maybeAuditSwapReceiveToken(nextReceive.mint, existingAudit = matchingAudit)
        }
    }

    fun flipSwapDirection() {
        val state = _uiState.value
        val nextPay = state.swapReceiveAsset
        val nextReceive = state.swapPayAsset
        HapticEngine.pulseTick(getApplication())

        val currentBd = SolanaMath.parsePositiveDecimal(state.buySolInput)
        val newPayBal = swapAssetBalance(nextPay.mint)
        val nextAmount = when {
            currentBd == null -> defaultSwapAmountForPayAsset(nextPay)
            newPayBal != null && newPayBal > 0.0 && currentBd.toDouble() > newPayBal ->
                defaultSwapAmountForPayAsset(nextPay)
            else -> state.buySolInput
        }
        val matchingAudit = state.tokenAudit?.takeIf {
            it.tokenAddress.equals(nextReceive.mint, ignoreCase = true)
        } ?: state.swapReceiveAudit?.takeIf {
            it.tokenAddress.equals(nextReceive.mint, ignoreCase = true)
        }

        _uiState.update {
            it.copy(
                swapPayAsset = nextPay,
                swapReceiveAsset = nextReceive,
                swapReceiveAudit = if (nextReceive.mint in SAFE_SETTLEMENT_MINTS) null else matchingAudit,
                swapIsBuy = nextReceive.mint !in SAFE_SETTLEMENT_MINTS || nextPay.mint == SOL_MINT,
                buySolInput = nextAmount,
                activeSellExitBanner = null,
                jupiterQuote = null,
                quoteError = null,
                confirmHoneypotSwap = false,
                limitTargetPriceInput = if (state.swapOrderMode == SwapOrderMode.LIMIT) {
                    LimitOrderEngine.defaultTargetPriceInput(
                        payMint = nextPay.mint,
                        receiveMint = nextReceive.mint,
                        payPriceUsd = resolveEffectiveUsdPrice(nextPay),
                        receivePriceUsd = resolveEffectiveUsdPrice(nextReceive),
                    )
                } else {
                    ""
                },
            )
        }
        if (state.swapOrderMode == SwapOrderMode.MARKET) {
            requestSwapQuote(nextPay, nextReceive, nextAmount, state.swapSlippageBps)
        }
        maybeAuditSwapReceiveToken(nextReceive.mint, existingAudit = matchingAudit)
    }

    fun setSwapSlippageBps(bps: Int) {
        val clean = bps.coerceIn(10, 1500)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(swapSlippageBps = clean) }
        val state = _uiState.value
        if (state.swapOrderMode == SwapOrderMode.MARKET) {
            requestSwapQuote(state.swapPayAsset, state.swapReceiveAsset, state.buySolInput, clean)
        }
    }

    fun applySwapPercentagePreset(fraction: Double) {
        val state = _uiState.value
        val pay = state.swapPayAsset
        HapticEngine.pulseTick(getApplication())
        val amountBd = if (pay.mint == SOL_MINT) {
            val avail = state.solBalanceCluster ?: 0.0
            if (avail <= 0.0) {
                showSnackbar("Connect a funded wallet or enter an amount manually")
                return
            }
            val spendable = (BigDecimal.valueOf(avail) - SolanaMath.FEE_BUFFER_SOL).max(BigDecimal.ZERO)
            spendable.multiply(BigDecimal.valueOf(fraction)).setScale(4, RoundingMode.DOWN)
        } else {
            val held = swapAssetBalance(pay.mint) ?: 0.0
            if (held <= 0.0) {
                showSnackbar("You don't hold ${pay.symbol} in your connected wallet")
                return
            }
            val scale = minOf(pay.decimals, 6).coerceAtLeast(2)
            BigDecimal.valueOf(held).multiply(BigDecimal.valueOf(fraction)).setScale(scale, RoundingMode.DOWN)
        }
        val str = amountBd.stripTrailingZeros().toPlainString()
        updateBuySolAmount(if (amountBd > BigDecimal.ZERO) str else "0")
    }

    fun updateBuySolAmount(raw: String) {
        if (!raw.all { it.isDigit() || it == '.' } || raw.count { it == '.' } > 1 || raw.length > 12) return
        _uiState.update { it.copy(buySolInput = raw) }
        val state = _uiState.value
        if (state.swapOrderMode == SwapOrderMode.MARKET) {
            requestSwapQuote(state.swapPayAsset, state.swapReceiveAsset, raw, state.swapSlippageBps)
        }
    }

    fun connectedTokenBalance(mint: String): Double? {
        return _uiState.value.ownWalletXray?.holdings
            ?.firstOrNull { it.mint.equals(mint, ignoreCase = true) }
            ?.balance
    }

    private fun stopQuoteLoop() {
        quoteJob?.cancel()
        quoteCountdownJob?.cancel()
        _uiState.update { if (it.isFetchingQuote) it.copy(isFetchingQuote = false) else it }
    }

    private fun maybeAuditSwapReceiveToken(mint: String, existingAudit: TokenAuditResult?) {
        swapReceiveAuditJob?.cancel()
        if (mint in SAFE_SETTLEMENT_MINTS || existingAudit != null) {
            _uiState.update { it.copy(isAuditingSwapReceive = false) }
            return
        }
        swapReceiveAuditJob = viewModelScope.launch {
            _uiState.update { it.copy(isAuditingSwapReceive = true) }
            runCatching {
                apiClient.auditToken(_uiState.value.proxyUrl, mint, ChartTimeframe.H24)
            }.onSuccess { audit ->
                if (_uiState.value.swapReceiveAsset.mint.equals(mint, ignoreCase = true)) {
                    val realDec = audit.security?.decimals
                    _uiState.update { s ->
                        s.copy(
                            swapReceiveAudit = audit,
                            isAuditingSwapReceive = false,
                            swapReceiveAsset = s.swapReceiveAsset.copy(
                                decimals = realDec ?: s.swapReceiveAsset.decimals,
                                priceUsd = audit.priceUsd.takeIf { it > 0.0 } ?: s.swapReceiveAsset.priceUsd,
                                imageUrl = audit.imageUrl ?: s.swapReceiveAsset.imageUrl,
                                riskLevel = audit.riskLevel,
                            ),
                        )
                    }
                }
            }.onFailure {
                if (it is CancellationException) throw it
                _uiState.update { s -> s.copy(isAuditingSwapReceive = false) }
            }
        }
    }

    private fun needsOnChainDecimalsLookup(asset: SwapTokenAsset): Boolean {
        if (asset.mint in KNOWN_TOKEN_DECIMALS) return false
        val state = _uiState.value
        if (state.ownWalletXray?.holdings?.any { it.mint.equals(asset.mint, ignoreCase = true) && it.decimals != null } == true) {
            return false
        }
        if (state.tokenAudit?.takeIf { it.tokenAddress.equals(asset.mint, ignoreCase = true) }?.security?.decimals != null) {
            return false
        }
        if (state.swapReceiveAudit?.takeIf { it.tokenAddress.equals(asset.mint, ignoreCase = true) }?.security?.decimals != null) {
            return false
        }
        return true
    }

    private fun requestSwapQuote(
        payAsset: SwapTokenAsset,
        receiveAsset: SwapTokenAsset,
        amountStr: String,
        slippageBps: Int,
    ) {
        stopQuoteLoop()
        if (_uiState.value.swapOrderMode != SwapOrderMode.MARKET) return
        if (payAsset.mint.equals(receiveAsset.mint, ignoreCase = true)) {
            _uiState.update {
                it.copy(
                    isFetchingQuote = false,
                    jupiterQuote = null,
                    quoteError = "Select two different tokens to swap.",
                )
            }
            return
        }
        val bd = SolanaMath.parsePositiveDecimal(amountStr)
        if (bd == null) {
            _uiState.update { it.copy(isFetchingQuote = false, jupiterQuote = null, quoteError = null) }
            return
        }

        quoteJob = viewModelScope.launch {
            delay(220L)
            // Guarantee exact on-chain SPL/Token-2022 decimals for obscure tokens before quoting
            var resolvedPay = payAsset
            var resolvedReceive = receiveAsset
            if (needsOnChainDecimalsLookup(resolvedPay)) {
                val dec = rpcClient.fetchMintDecimals(resolvedPay.mint, SolanaRpcClient.MAINNET_RPC)
                if (dec != null && dec != resolvedPay.decimals) {
                    resolvedPay = resolvedPay.copy(decimals = dec)
                    _uiState.update { s ->
                        if (s.swapPayAsset.mint == resolvedPay.mint) s.copy(swapPayAsset = resolvedPay) else s
                    }
                }
            }
            if (needsOnChainDecimalsLookup(resolvedReceive)) {
                val dec = rpcClient.fetchMintDecimals(resolvedReceive.mint, SolanaRpcClient.MAINNET_RPC)
                if (dec != null && dec != resolvedReceive.decimals) {
                    resolvedReceive = resolvedReceive.copy(decimals = dec)
                    _uiState.update { s ->
                        if (s.swapReceiveAsset.mint == resolvedReceive.mint) s.copy(swapReceiveAsset = resolvedReceive) else s
                    }
                }
            }

            val rawAmt = if (resolvedPay.mint == SOL_MINT) {
                val lamports = SolanaMath.solToLamports(bd)
                if (lamports < 100_000L) {
                    _uiState.update {
                        it.copy(
                            isFetchingQuote = false,
                            jupiterQuote = null,
                            quoteError = "Minimum swap amount is 0.0001 SOL.",
                        )
                    }
                    return@launch
                }
                lamports.toString()
            } else {
                SolanaMath.uiToRawUnits(bd, resolvedPay.decimals).toString()
            }
            if (rawAmt == "0") {
                _uiState.update { it.copy(isFetchingQuote = false, jupiterQuote = null, quoteError = null) }
                return@launch
            }

            fetchSingleQuote(resolvedPay.mint, resolvedReceive.mint, rawAmt, slippageBps)
            // Start 8-second live quote auto-refresh ticker (isolated StateFlow avoids root recomposition at 1Hz)
            quoteCountdownJob = viewModelScope.launch {
                while (isActive &&
                    _uiState.value.showBuySheet &&
                    _uiState.value.swapOrderMode == SwapOrderMode.MARKET &&
                    _uiState.value.swapReceipt == null
                ) {
                    for (sec in QUOTE_REFRESH_SECONDS downTo 1) {
                        _quoteSecondsLeft.value = sec
                        delay(1_000L)
                        val cur = _uiState.value
                        if (!cur.showBuySheet || cur.swapOrderMode != SwapOrderMode.MARKET || cur.swapReceipt != null) {
                            return@launch
                        }
                    }
                    val s = _uiState.value
                    if (!s.txInFlight && s.isOnline && s.swapPickerSide == null) {
                        fetchSingleQuote(resolvedPay.mint, resolvedReceive.mint, rawAmt, slippageBps)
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
        try {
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
                val current = _uiState.value
                if (current.solanaCluster != targetCluster ||
                    current.swapOrderMode != SwapOrderMode.MARKET ||
                    !current.swapPayAsset.mint.equals(inputMint, ignoreCase = true) ||
                    !current.swapReceiveAsset.mint.equals(outputMint, ignoreCase = true)
                ) {
                    return@onSuccess
                }
                _quoteSecondsLeft.value = QUOTE_REFRESH_SECONDS
                _uiState.update {
                    it.copy(
                        jupiterQuote = quote,
                        isFetchingQuote = false,
                        quoteError = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (_uiState.value.solanaCluster != targetCluster) return@onFailure
                _uiState.update {
                    it.copy(
                        isFetchingQuote = false,
                        jupiterQuote = null,
                        quoteError = "No active swap route for this pair and amount right now",
                    )
                }
            }
        } finally {
            _uiState.update { if (it.isFetchingQuote) it.copy(isFetchingQuote = false) else it }
        }
    }

    fun activeSwapReceiveAudit(): TokenAuditResult? {
        val state = _uiState.value
        val targetMint = state.swapReceiveAsset.mint
        if (targetMint in SAFE_SETTLEMENT_MINTS) return null
        return state.swapReceiveAudit?.takeIf { it.tokenAddress.equals(targetMint, ignoreCase = true) }
            ?: state.tokenAudit?.takeIf { it.tokenAddress.equals(targetMint, ignoreCase = true) }
    }

    fun isCurrentTokenHighExitDanger(): Boolean {
        val audit = activeSwapReceiveAudit() ?: return false
        val sim = audit.roundTripSim
        val sec = audit.security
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
        val pay = state.swapPayAsset
        val receive = state.swapReceiveAsset
        val quote = state.jupiterQuote
        if (quote == null || state.isFetchingQuote) {
            showSnackbar("Wait for live quote to refresh")
            return
        }
        if (System.currentTimeMillis() - quote.fetchedAtMs > QUOTE_STALE_MS) {
            showSnackbar("Quote expired, refreshing now")
            requestSwapQuote(pay, receive, state.buySolInput, state.swapSlippageBps)
            return
        }
        val bd = SolanaMath.parsePositiveDecimal(state.buySolInput)
        if (bd == null) {
            showSnackbar("Enter a valid positive amount", isError = true)
            return
        }
        if (pay.mint == SOL_MINT) {
            if (!SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, bd)) {
                val avail = state.solBalanceCluster ?: 0.0
                showSnackbar(
                    "Insufficient SOL (${String.format(Locale.US, "%.4f", avail)} SOL available, keep 0.005 SOL for gas)",
                    isError = true,
                )
                return
            }
        } else {
            val held = swapAssetBalance(pay.mint) ?: 0.0
            if (held <= 0.0 || bd.toDouble() > held + 1e-6) {
                showSnackbar(
                    "Insufficient ${pay.symbol} balance (${PriceFormatter.formatTokenQty(held)} ${pay.symbol} available)",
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
        // Risk-calibrated inverted-safety guard whenever swapping into a suspected honeypot / >=25% exit loss
        if (isCurrentTokenHighExitDanger()) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.CRITICAL)
            _uiState.update { it.copy(confirmHoneypotSwap = true) }
            return
        }
        val summary = "Swap ${state.buySolInput} ${pay.symbol} to ${receive.symbol}"
        gateTransaction(summary, host) { liveHost ->
            if (liveHost != null) executeInAppBuy(liveHost)
        }
    }

    fun dismissHoneypotSwapDialog() {
        _uiState.update { it.copy(confirmHoneypotSwap = false) }
    }

    fun confirmHoneypotSwapOverride(host: ComponentActivity) {
        val state = _uiState.value
        val pay = state.swapPayAsset
        val receive = state.swapReceiveAsset
        _uiState.update { it.copy(confirmHoneypotSwap = false) }
        gateTransaction("Swap ${state.buySolInput} ${pay.symbol} to ${receive.symbol}", host) { liveHost ->
            if (liveHost != null) executeInAppBuy(liveHost)
        }
    }

    fun executeInAppBuy(host: ComponentActivity) {
        activeTxJob = viewModelScope.launch {
        val state = _uiState.value
        if (state.txInFlight) return@launch
        val wallet = state.walletAddress ?: return@launch
        val quote = state.jupiterQuote ?: return@launch
        val pay = state.swapPayAsset
        val receive = state.swapReceiveAsset
        val receiveAudit = activeSwapReceiveAudit()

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
            if (!isMainnet && !built.devnetMint.isNullOrBlank() && !built.mainnetMint.isNullOrBlank()) {
                store.rememberDevnetMirror(built.devnetMint, built.mainnetMint)
            }
            val txBytes: ByteArray = Base64.decode(built.swapTransactionBase64, Base64.DEFAULT)

            _uiState.update { it.copy(swapProgressLabel = "Opening wallet to approve...") }
            val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
            val sigBase58 = Base58.encodeToString(sigBytes)
            store.tryClaimTransferNotification(wallet, "LOCAL_TX", sigBase58)
            lastObservedHeadSigKey = "${state.solanaCluster}:$wallet:$sigBase58"
            HapticEngine.pulseConfirm(getApplication())

            val uiOut = if (receive.mint == SOL_MINT) {
                SolanaMath.lamportsToSol(quote.outAmountRaw.toLongOrNull() ?: 0L)
            } else {
                SolanaMath.rawUnitsToUi(quote.outAmountRaw, receive.decimals)
            }
            val outHuman = "${PriceFormatter.formatTokenQty(uiOut.toDouble())} ${receive.symbol}"
            val inHuman = "${state.buySolInput} ${pay.symbol}"
            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
            val routeText = quote.routeLabels.take(2).joinToString(" -> ").ifBlank { "Jupiter" }

            val boughtVolatile = receive.mint !in SAFE_SETTLEMENT_MINTS
            if (boughtVolatile) {
                recentlyBoughtMints += receive.mint
            }
            if (pay.mint !in SAFE_SETTLEMENT_MINTS) {
                recentlyBoughtMints.remove(pay.mint)
            }
            val entryPriceForReceipt = receiveAudit?.priceUsd?.takeIf { it > 0.0 }
                ?: livePrices.value[receive.mint]?.priceUsd?.takeIf { it > 0.0 }
                ?: receive.priceUsd
            val liqForReceipt = receiveAudit?.totalLiquidityUsd?.takeIf { it > 0.0 } ?: 0.0
            val pendingReceipt = SwapReceiptState(
                isBuy = boughtVolatile,
                inputLabel = inHuman,
                outputLabel = outHuman,
                rateSummary = "Route: $routeText",
                feeSummary = "~0.000005 SOL network fee",
                cluster = if (isMainnet) "Mainnet" else "Devnet",
                signatureBase58 = sigBase58,
                explorerUrl = solscanUrl,
                status = "Confirming on Solana...",
                isConfirmed = false,
                tokenAddress = receive.mint,
                tokenSymbol = receive.symbol,
                tokenName = receive.name,
                tokenImageUrl = receive.imageUrl,
                entryPriceUsd = entryPriceForReceipt,
                baselineLiquidityUsd = liqForReceipt,
                paySymbol = pay.symbol,
                receiveSymbol = receive.symbol,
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
                title = "Swapped ${pay.symbol} -> ${receive.symbol}",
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: SeekerConnectException) {
            handleSeekerException(e, isTransaction = true)
        } catch (e: Exception) {
            val detail = sanitizeUserMessage(e.message.orEmpty()).takeIf { it.isNotBlank() && it.length <= 96 }
            showSnackbar(
                detail ?: if (state.solanaCluster == "mainnet") {
                    "Swap failed: check ${pay.symbol} balance or route liquidity"
                } else {
                    "Devnet swap failed: check balance or request test SOL in Settings"
                },
                isError = true,
            )
        } finally {
            _uiState.update { it.copy(txInFlight = false, isWalletBusy = false, swapProgressLabel = null) }
            // Keep the swap sheet live with a fresh quote & countdown if the swap did not complete
            val after = _uiState.value
            if (after.showBuySheet && after.swapOrderMode == SwapOrderMode.MARKET && after.swapReceipt == null) {
                requestSwapQuote(after.swapPayAsset, after.swapReceiveAsset, after.buySolInput, after.swapSlippageBps)
            }
        }
        }
    }

    // ---- Jupiter Trigger On-Chain Limit Orders (Mainnet) ----

    private fun resolveEffectiveUsdPrice(asset: SwapTokenAsset): Double {
        val live = livePrices.value[asset.mint]?.priceUsd?.takeIf { it > 0.0 && it.isFinite() }
        if (live != null) return live
        if (asset.priceUsd > 0.0 && asset.priceUsd.isFinite()) return asset.priceUsd
        return when (asset.mint) {
            SOL_MINT -> _uiState.value.market.solPriceUsd
            USDC_MINT, USDT_MINT,
            "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH",
            "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo",
            "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA" -> 1.0
            SKR_MINT -> _uiState.value.market.skrPriceUsd ?: 0.0
            else -> 0.0
        }
    }

    fun setSwapOrderMode(mode: SwapOrderMode) {
        HapticEngine.pulseTick(getApplication())
        val state = _uiState.value
        val nextTarget = if (mode == SwapOrderMode.LIMIT && state.limitTargetPriceInput.isBlank()) {
            LimitOrderEngine.defaultTargetPriceInput(
                payMint = state.swapPayAsset.mint,
                receiveMint = state.swapReceiveAsset.mint,
                payPriceUsd = resolveEffectiveUsdPrice(state.swapPayAsset),
                receivePriceUsd = resolveEffectiveUsdPrice(state.swapReceiveAsset),
            )
        } else {
            state.limitTargetPriceInput
        }
        _uiState.update {
            it.copy(
                swapOrderMode = mode,
                limitTargetPriceInput = nextTarget,
            )
        }
        if (mode == SwapOrderMode.LIMIT) {
            stopQuoteLoop()
            if (state.solanaCluster == "mainnet" && !state.walletAddress.isNullOrBlank()) {
                loadLimitOrders(silent = state.activeLimitOrders.isNotEmpty())
            }
        } else {
            requestSwapQuote(state.swapPayAsset, state.swapReceiveAsset, state.buySolInput, state.swapSlippageBps)
        }
    }

    fun onLimitTargetPriceChange(raw: String) {
        val cleaned = raw.replace(",", ".").filter { it.isDigit() || it == '.' }
        val parts = cleaned.split('.')
        val normalized = if (parts.size <= 2) cleaned else "${parts[0]}.${parts.drop(1).joinToString("")}"
        _uiState.update { it.copy(limitTargetPriceInput = normalized.take(14)) }
    }

    fun applyLimitPresetPct(pct: Double) {
        HapticEngine.pulseTick(getApplication())
        val state = _uiState.value
        val next = LimitOrderEngine.defaultTargetPriceInput(
            payMint = state.swapPayAsset.mint,
            receiveMint = state.swapReceiveAsset.mint,
            payPriceUsd = resolveEffectiveUsdPrice(state.swapPayAsset),
            receivePriceUsd = resolveEffectiveUsdPrice(state.swapReceiveAsset),
            presetPct = pct,
        )
        if (next.isNotBlank()) {
            _uiState.update { it.copy(limitTargetPriceInput = next) }
        }
    }

    fun selectLimitExpiry(expiry: LimitOrderExpiry) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(limitOrderExpiry = expiry) }
    }

    fun loadLimitOrders(silent: Boolean = false) {
        val state = _uiState.value
        val wallet = state.walletAddress?.trim()
        if (wallet.isNullOrBlank() || state.solanaCluster != "mainnet") {
            _uiState.update {
                it.copy(
                    activeLimitOrders = emptyList(),
                    limitOrdersHistory = emptyList(),
                    isLoadingLimitOrders = false,
                    limitOrdersError = null,
                )
            }
            return
        }
        val now = System.currentTimeMillis()
        if (silent && now - lastLimitOrdersFetchedMs < 20_000L) {
            return
        }
        val targetCluster = state.solanaCluster
        limitOrdersJob?.cancel()
        limitOrdersJob = viewModelScope.launch {
            if (!silent) {
                _uiState.update { it.copy(isLoadingLimitOrders = true, limitOrdersError = null) }
            }
            val activeRes = runCatching {
                apiClient.fetchLimitOrders(state.proxyUrl, wallet, status = "active")
            }
            val historyRes = runCatching {
                apiClient.fetchLimitOrders(state.proxyUrl, wallet, status = "history")
            }
            if (_uiState.value.walletAddress != wallet || _uiState.value.solanaCluster != targetCluster) {
                return@launch
            }
            if (activeRes.isSuccess) {
                lastLimitOrdersFetchedMs = System.currentTimeMillis()
                _uiState.update {
                    it.copy(
                        activeLimitOrders = activeRes.getOrThrow(),
                        limitOrdersHistory = historyRes.getOrDefault(it.limitOrdersHistory).take(15),
                        isLoadingLimitOrders = false,
                        limitOrdersError = null,
                    )
                }
            } else {
                val err = activeRes.exceptionOrNull()
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isLoadingLimitOrders = false,
                        limitOrdersError = sanitizeUserMessage(err?.message ?: "Could not load on-chain limit orders"),
                    )
                }
            }
        }
    }

    private suspend fun signAndSubmitTriggerTxWithAuthRecovery(
        host: ComponentActivity,
        txBytes: ByteArray,
        requestId: String,
    ): String {
        val proxyUrl = _uiState.value.proxyUrl
        val activeCluster = _uiState.value.solanaCluster
        val rpcUrl = if (activeCluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        val expectedWallet = canonicalWalletAddress ?: _uiState.value.walletAddress
        UnifiedClusterAuthorizationCache.clearRejectedAccountMismatch()
        val cachedClusterAddr = seekerConnect.authorization.value?.accounts?.firstOrNull()?.address
        if (expectedWallet != null && cachedClusterAddr != null && !cachedClusterAddr.equals(expectedWallet, ignoreCase = false)) {
            store.clearClusterAuthCache(getApplication(), activeCluster)
            seekerConnect.restore()
        }
        val (minContextSlot, preHeadSig) = coroutineScope {
            val slotDef = async { resolveMinContextSlot(activeCluster) }
            val headDef = async {
                expectedWallet?.let { w ->
                    withTimeoutOrNull(2_000L) { rpcClient.getLatestWalletSignature(w, rpcUrl) }
                }
            }
            slotDef.await() to headDef.await()
        }
        val signAndSendOptions = SeekerSignAndSendOptions(minContextSlot = minContextSlot)
        val startedAt = System.currentTimeMillis()

        suspend fun runSignOnce(): Pair<Boolean, ByteArray> =
            seekerConnect.transact(host) { _ ->
                val caps = runCatching { getCapabilities() }.getOrNull()
                val supportsSignOnly = caps == null ||
                    !caps.supportsSignAndSendTransactions ||
                    caps.features.isEmpty() ||
                    caps.features.any { it.contains("signTransactions", ignoreCase = true) }
                if (supportsSignOnly) {
                    try {
                        false to signTransactions(listOf(txBytes)).single()
                    } catch (e: SeekerConnectException) {
                        val msg = e.message.orEmpty().lowercase(Locale.US)
                        val unsupported = e.code == SeekerConnectException.Code.WALLET_ERROR && (
                            msg.contains("unsupported") || msg.contains("not supported") ||
                                msg.contains("-32601") || msg.contains("method not found")
                            )
                        if (unsupported) {
                            true to signAndSendTransactions(listOf(txBytes), signAndSendOptions).single()
                        } else {
                            throw e
                        }
                    }
                } else {
                    true to signAndSendTransactions(listOf(txBytes), signAndSendOptions).single()
                }
            }

        suspend fun finalize(alreadySent: Boolean, payloadOrSig: ByteArray): String {
            if (alreadySent) return Base58.encodeToString(payloadOrSig)
            _uiState.update { it.copy(swapProgressLabel = "Submitting order to Jupiter...") }
            delay(180L)
            val signedB64 = Base64.encodeToString(payloadOrSig, Base64.NO_WRAP)
            val execRes = if (requestId.isNotBlank()) {
                runCatching { apiClient.executeLimitOrderTx(proxyUrl, signedB64, requestId) }.getOrNull()
            } else {
                null
            }
            if (execRes != null && !execRes.signature.isNullOrBlank()) {
                return execRes.signature
            }
            val sigBytes = rpcClient.sendRawTransaction(payloadOrSig, rpcUrl)
            return Base58.encodeToString(sigBytes)
        }

        return try {
            val (sent, data) = runSignOnce()
            finalize(sent, data)
        } catch (e: SeekerConnectException) {
            val elapsed = System.currentTimeMillis() - startedAt
            val isFastBounce = expectedWallet != null && elapsed < 5_500L && (
                e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED ||
                    e.code == SeekerConnectException.Code.SESSION_CLOSED ||
                    e.code == SeekerConnectException.Code.ASSOCIATION_FAILED
                )
            if (isFastBounce) {
                if (e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED) {
                    store.clearClusterAuthCache(getApplication(), activeCluster)
                    seekerConnect.restore()
                }
                delay(350L)
                val (sent, data) = runSignOnce()
                return finalize(sent, data)
            }
            if (expectedWallet != null && elapsed >= 2_200L &&
                (e.code == SeekerConnectException.Code.SESSION_CLOSED || e.code == SeekerConnectException.Code.WALLET_ERROR)
            ) {
                val recovered = rpcClient.findRecentConfirmedSignatureSince(
                    address = expectedWallet,
                    rpcUrl = rpcUrl,
                    previousHeadSig = preHeadSig,
                    sinceEpochSec = (startedAt / 1000L) - 10L,
                )
                if (recovered != null) return Base58.encodeToString(recovered)
            }
            throw e
        }
    }

    fun executeCreateLimitOrder(host: ComponentActivity) {
        val state = _uiState.value
        if (state.txInFlight) return
        val pay = state.swapPayAsset
        val receive = state.swapReceiveAsset
        if (isCurrentTokenHighExitDanger()) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.CRITICAL)
            showSnackbar("Blocked: ${receive.symbol} has high exit loss or honeypot risk", isError = true)
            return
        }
        if (state.walletAddress != null) {
            gateTransaction("Place ${pay.symbol} to ${receive.symbol} limit order", host) { liveHost ->
                if (liveHost != null) executeCreateLimitOrderInternal(liveHost)
            }
        } else {
            executeCreateLimitOrderInternal(host)
        }
    }

    private fun executeCreateLimitOrderInternal(host: ComponentActivity) {
        activeTxJob = viewModelScope.launch {
            val state = _uiState.value
            if (state.txInFlight) return@launch
            val wallet = state.walletAddress
            if (wallet == null) {
                showSnackbar("Connect your wallet first to place a limit order", isError = true)
                connectWallet(host)
                return@launch
            }
            val pay = state.swapPayAsset
            val receive = state.swapReceiveAsset
            if (isCurrentTokenHighExitDanger()) {
                showSnackbar("Blocked: ${receive.symbol} has high exit loss or honeypot risk", isError = true)
                return@launch
            }
            val eval = LimitOrderEngine.evaluate(
                cluster = state.solanaCluster,
                payAsset = pay,
                receiveAsset = receive,
                payAmountText = state.buySolInput,
                targetPriceText = state.limitTargetPriceInput,
                payPriceUsd = resolveEffectiveUsdPrice(pay),
                receivePriceUsd = resolveEffectiveUsdPrice(receive),
                payBalance = swapAssetBalance(pay.mint),
                solBalance = state.solBalanceCluster,
                walletConnected = true,
                isPayingSol = pay.mint == SOL_MINT,
            )
            if (!eval.canSubmit) {
                showSnackbar(eval.validationError ?: "Check your limit order details", isError = true)
                return@launch
            }

            val expiredAtSec = state.limitOrderExpiry.durationSec?.let { dur ->
                (System.currentTimeMillis() / 1000L) + dur
            }

            _uiState.update {
                it.copy(
                    txInFlight = true,
                    isWalletBusy = true,
                    swapProgressLabel = "Building Jupiter limit order...",
                )
            }
            try {
                val built = apiClient.createLimitOrderTx(
                    proxyBaseUrl = state.proxyUrl,
                    inputMint = pay.mint,
                    outputMint = receive.mint,
                    maker = wallet,
                    makingAmountRaw = eval.makingAmountRaw,
                    takingAmountRaw = eval.takingAmountRaw,
                    expiredAtSec = expiredAtSec,
                )
                val txBytes = Base64.decode(built.transactionBase64, Base64.DEFAULT)
                _uiState.update { it.copy(swapProgressLabel = "Approve limit order in wallet...") }
                val sigBase58 = signAndSubmitTriggerTxWithAuthRecovery(host, txBytes, built.requestId)
                store.tryClaimTransferNotification(wallet, "LOCAL_TX", sigBase58)
                lastObservedHeadSigKey = "mainnet:$wallet:$sigBase58"
                HapticEngine.pulseConfirm(getApplication())

                val solscanUrl = "https://solscan.io/tx/$sigBase58"
                val inHuman = "${state.buySolInput} ${pay.symbol}"
                val outHuman = "${PriceFormatter.formatTokenQty(eval.expectedReceiveUi)} ${receive.symbol}"
                val activityId = "limit_${System.currentTimeMillis()}"
                prependActivityReceipt(
                    ActivityReceipt(
                        id = activityId,
                        type = "LIMIT_ORDER",
                        title = "Limit order ${pay.symbol} to ${receive.symbol}",
                        subtitle = "Jupiter Trigger (${state.limitOrderExpiry.label})",
                        amountSummary = "$inHuman to $outHuman",
                        feeSummary = "On-chain escrow",
                        signatureBase58 = sigBase58,
                        explorerUrl = solscanUrl,
                        cluster = "mainnet",
                        status = "Submitted",
                        timestampMs = System.currentTimeMillis(),
                        walletAddress = wallet,
                    ),
                )
                showSnackbar("Limit order submitted on Solana (${pay.symbol} to ${receive.symbol})")
                _uiState.update {
                    it.copy(
                        txInFlight = false,
                        isWalletBusy = false,
                        swapProgressLabel = null,
                        showBuySheet = false,
                        swapOrderMode = SwapOrderMode.MARKET,
                        limitTargetPriceInput = "",
                    )
                }
                val conf = rpcClient.pollSignatureConfirmation(sigBase58, SolanaRpcClient.MAINNET_RPC, timeoutMs = 28_000L)
                val finalStatus = when (conf) {
                    SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                    SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                    SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
                }
                updateActivityReceiptStatus(activityId, finalStatus)
                if (conf == SolanaRpcClient.TxConfirmation.FAILED) {
                    showSnackbar("Limit order failed on-chain", isError = true)
                }
                lastLimitOrdersFetchedMs = 0L
                refreshWalletState(wallet)
                scanOwnWalletProtection(wallet)
                loadLimitOrders(silent = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeekerConnectException) {
                handleSeekerException(e, isTransaction = true)
            } catch (e: Exception) {
                showSnackbar(sanitizeUserMessage(e.message ?: "Could not place limit order"), isError = true)
            } finally {
                _uiState.update { it.copy(txInFlight = false, isWalletBusy = false, swapProgressLabel = null) }
            }
        }
    }

    fun requestCancelLimitOrder(order: OnChainLimitOrder) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(confirmCancelLimitOrder = order) }
    }

    fun dismissCancelLimitOrder() {
        _uiState.update { it.copy(confirmCancelLimitOrder = null) }
    }

    fun confirmCancelLimitOrder(host: ComponentActivity) {
        val order = _uiState.value.confirmCancelLimitOrder ?: return
        if (_uiState.value.walletAddress == null || _uiState.value.txInFlight) return
        gateTransaction("Cancel ${order.inputSymbol} to ${order.outputSymbol} limit order", host) { liveHost ->
            if (liveHost != null) confirmCancelLimitOrderInternal(liveHost, order)
        }
    }

    private fun confirmCancelLimitOrderInternal(
        host: ComponentActivity,
        order: OnChainLimitOrder,
    ) {
        activeTxJob = viewModelScope.launch {
            val state = _uiState.value
            val wallet = state.walletAddress ?: return@launch
            if (state.txInFlight) return@launch

            _uiState.update {
                it.copy(
                    confirmCancelLimitOrder = null,
                    txInFlight = true,
                    isWalletBusy = true,
                    cancellingLimitOrderKey = order.orderKey,
                )
            }
            try {
                val built = apiClient.cancelLimitOrderTx(
                    proxyBaseUrl = state.proxyUrl,
                    maker = wallet,
                    orderKey = order.orderKey,
                )
                val txBytes = Base64.decode(built.transactionBase64, Base64.DEFAULT)
                val sigBase58 = signAndSubmitTriggerTxWithAuthRecovery(host, txBytes, built.requestId)
                store.tryClaimTransferNotification(wallet, "LOCAL_TX", sigBase58)
                lastObservedHeadSigKey = "mainnet:$wallet:$sigBase58"
                HapticEngine.pulseConfirm(getApplication())
                _uiState.update { s ->
                    s.copy(
                        activeLimitOrders = s.activeLimitOrders.filterNot { it.orderKey == order.orderKey },
                    )
                }
                val activityId = "cancel_limit_${System.currentTimeMillis()}"
                prependActivityReceipt(
                    ActivityReceipt(
                        id = activityId,
                        type = "LIMIT_CANCEL",
                        title = "Cancelled ${order.inputSymbol} to ${order.outputSymbol} limit",
                        subtitle = "Jupiter Trigger refund",
                        amountSummary = "${PriceFormatter.formatTokenQty(order.remainingMakingAmountUi)} ${order.inputSymbol} returned",
                        feeSummary = "~0.000005 SOL",
                        signatureBase58 = sigBase58,
                        explorerUrl = "https://solscan.io/tx/$sigBase58",
                        cluster = "mainnet",
                        status = "Submitted",
                        timestampMs = System.currentTimeMillis(),
                        walletAddress = wallet,
                    ),
                )
                showSnackbar("Limit order cancellation submitted")
                val conf = rpcClient.pollSignatureConfirmation(sigBase58, SolanaRpcClient.MAINNET_RPC, timeoutMs = 28_000L)
                val finalStatus = when (conf) {
                    SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                    SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                    SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
                }
                updateActivityReceiptStatus(activityId, finalStatus)
                if (conf == SolanaRpcClient.TxConfirmation.FAILED) {
                    showSnackbar("Limit order cancel failed on-chain", isError = true)
                } else if (conf == SolanaRpcClient.TxConfirmation.CONFIRMED) {
                    showSnackbar("Limit order cancelled, funds returned to wallet")
                }
                lastLimitOrdersFetchedMs = 0L
                refreshWalletState(wallet)
                scanOwnWalletProtection(wallet)
                loadLimitOrders(silent = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeekerConnectException) {
                handleSeekerException(e, isTransaction = true)
            } catch (e: Exception) {
                showSnackbar(sanitizeUserMessage(e.message ?: "Could not cancel limit order"), isError = true)
            } finally {
                _uiState.update {
                    it.copy(
                        txInFlight = false,
                        isWalletBusy = false,
                        cancellingLimitOrderKey = null,
                        swapProgressLabel = null,
                    )
                }
            }
        }
    }

    private suspend fun resolveMinContextSlot(cluster: String): Int {
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val rpcUrl = if (cleanCluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        val fetched = runCatching {
            withTimeoutOrNull(2_500L) { rpcClient.getSlot(rpcUrl) }
        }.getOrNull()
        val resolved = SolanaRpcClient.computeSafeMinContextSlot(
            currentSlot = fetched,
            cachedSlot = lastKnownMinContextSlot[cleanCluster],
        )
        if (fetched != null && fetched > 0L) {
            lastKnownMinContextSlot[cleanCluster] = resolved
        }
        return resolved
    }

    private suspend fun signAndSendWithAuthRecovery(
        host: ComponentActivity,
        txBytes: ByteArray,
    ): ByteArray = signAndSendBatchWithAuthRecovery(host, listOf(txBytes)).single()

    private suspend fun signAndSendBatchWithAuthRecovery(
        host: ComponentActivity,
        txBytesList: List<ByteArray>,
    ): List<ByteArray> {
        require(txBytesList.isNotEmpty()) { "At least one transaction is required" }
        val activeCluster = _uiState.value.solanaCluster
        val rpcUrl = if (activeCluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        val expectedWallet = canonicalWalletAddress ?: _uiState.value.walletAddress
        val hadWallet = expectedWallet != null
        UnifiedClusterAuthorizationCache.clearRejectedAccountMismatch()
        val cachedClusterAddr = seekerConnect.authorization.value?.accounts?.firstOrNull()?.address
        if (expectedWallet != null && cachedClusterAddr != null && !cachedClusterAddr.equals(expectedWallet, ignoreCase = false)) {
            store.clearClusterAuthCache(getApplication(), activeCluster)
            seekerConnect.restore()
        }
        // Snapshot current slot + latest wallet head signature in parallel BEFORE opening the wallet app
        // so network I/O never stalls while the wallet is foregrounded.
        val (minContextSlot, preHeadSig) = coroutineScope {
            val slotDef = async { resolveMinContextSlot(activeCluster) }
            val headDef = async {
                expectedWallet?.let { w ->
                    withTimeoutOrNull(2_000L) { rpcClient.getLatestWalletSignature(w, rpcUrl) }
                }
            }
            slotDef.await() to headDef.await()
        }
        val signAndSendOptions = SeekerSignAndSendOptions(minContextSlot = minContextSlot)
        val startedAt = System.currentTimeMillis()

        suspend fun runWalletSigningOnce(): Pair<Boolean, List<ByteArray>> =
            seekerConnect.transact(host) { _ ->
                val caps = runCatching { getCapabilities() }.getOrNull()
                val supportsSignOnly = caps == null ||
                    !caps.supportsSignAndSendTransactions ||
                    caps.features.isEmpty() ||
                    caps.features.any { it.contains("signTransactions", ignoreCase = true) }
                if (supportsSignOnly) {
                    try {
                        // Prefer local signTransactions + VIGIL direct RPC broadcast so Phantom never
                        // hangs on its internal confirmation UI or shows false "Failed to confirm".
                        false to signTransactions(txBytesList)
                    } catch (e: SeekerConnectException) {
                        val msg = e.message.orEmpty().lowercase(Locale.US)
                        val methodUnsupported = e.code == SeekerConnectException.Code.WALLET_ERROR && (
                            msg.contains("unsupported") ||
                                msg.contains("not supported") ||
                                msg.contains("-32601") ||
                                msg.contains("method not found") ||
                                msg.contains("deprecated")
                            )
                        if (methodUnsupported) {
                            Log.i("VIGIL_MWA", "Wallet does not support signTransactions; falling back to signAndSendTransactions")
                            true to signAndSendTransactions(txBytesList, signAndSendOptions)
                        } else {
                            throw e
                        }
                    }
                } else {
                    true to signAndSendTransactions(txBytesList, signAndSendOptions)
                }
            }

        suspend fun finalizeSignedResult(alreadyBroadcast: Boolean, payloadsOrSigs: List<ByteArray>): List<ByteArray> {
            val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
            if (mismatch != null && expectedWallet != null && !mismatch.equals(expectedWallet, ignoreCase = false)) {
                store.clearClusterAuthCache(getApplication(), activeCluster)
                seekerConnect.restore()
            }
            if (alreadyBroadcast) return payloadsOrSigs
            if (_uiState.value.swapProgressLabel != null) {
                _uiState.update { it.copy(swapProgressLabel = "Broadcasting to Solana...") }
            }
            // Brief grace window for Android 15+ ConnectivityService to restore UID network after MWA wallet handoff
            delay(180L)
            val broadcasted = ArrayList<ByteArray>(payloadsOrSigs.size)
            for (signedTx in payloadsOrSigs) {
                broadcasted += rpcClient.sendRawTransaction(signedTx, rpcUrl)
            }
            return broadcasted
        }

        return try {
            Log.i(
                "VIGIL_MWA",
                "signTransactions/broadcast cluster=$activeCluster count=${txBytesList.size} minContextSlot=$minContextSlot hadWallet=$hadWallet",
            )
            val (alreadyBroadcast, payloadsOrSigs) = runWalletSigningOnce()
            finalizeSignedResult(alreadyBroadcast, payloadsOrSigs)
        } catch (e: SeekerConnectException) {
            val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
            if (mismatch != null && expectedWallet != null) {
                store.clearClusterAuthCache(getApplication(), activeCluster)
                seekerConnect.restore()
                throw IllegalStateException(
                    "Wallet app is active on ${PriceFormatter.shortAddress(mismatch, 4, 4)}. Switch to ${PriceFormatter.shortAddress(expectedWallet, 4, 4)} or reconnect in Settings.",
                )
            }
            val elapsed = System.currentTimeMillis() - startedAt
            Log.w("VIGIL_MWA", "signAndSend error code=${e.code} elapsedMs=$elapsed msg=${e.message}", e)
            val isFastColdStartBounce = elapsed < 5_500L && (
                (hadWallet && e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED) ||
                    e.code == SeekerConnectException.Code.SESSION_CLOSED ||
                    e.code == SeekerConnectException.Code.ASSOCIATION_FAILED
                )
            if (isFastColdStartBounce) {
                if (e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED) {
                    store.clearClusterAuthCache(getApplication(), activeCluster)
                    seekerConnect.restore()
                }
                Log.i("VIGIL_MWA", "Recovering from fast wallet cold-start bounce (${e.code}, ${elapsed}ms); retrying once")
                delay(350L)
                val (alreadyBroadcast, payloadsOrSigs) = runWalletSigningOnce()
                return finalizeSignedResult(alreadyBroadcast, payloadsOrSigs)
            }
            val mayHaveAlreadyBroadcast = expectedWallet != null &&
                txBytesList.size == 1 &&
                elapsed >= 2_200L &&
                (e.code == SeekerConnectException.Code.SESSION_CLOSED || e.code == SeekerConnectException.Code.WALLET_ERROR)
            if (mayHaveAlreadyBroadcast) {
                if (_uiState.value.swapProgressLabel != null) {
                    _uiState.update { it.copy(swapProgressLabel = "Checking Solana status...") }
                }
                val recovered = rpcClient.findRecentConfirmedSignatureSince(
                    address = expectedWallet,
                    rpcUrl = rpcUrl,
                    previousHeadSig = preHeadSig,
                    sinceEpochSec = (startedAt / 1000L) - 10L,
                )
                if (recovered != null) {
                    Log.i("VIGIL_MWA", "Recovered already-confirmed on-chain tx after wallet return: ${Base58.encodeToString(recovered)}")
                    return listOf(recovered)
                }
            }
            throw e
        }
    }

    private suspend fun signAndSendBatchPartialWithAuthRecovery(
        host: ComponentActivity,
        txBytesList: List<ByteArray>,
    ): List<Result<ByteArray>> {
        require(txBytesList.isNotEmpty()) { "At least one transaction is required" }
        val activeCluster = _uiState.value.solanaCluster
        val rpcUrl = if (activeCluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        val expectedWallet = canonicalWalletAddress ?: _uiState.value.walletAddress
        val hadWallet = expectedWallet != null
        UnifiedClusterAuthorizationCache.clearRejectedAccountMismatch()
        val cachedClusterAddr = seekerConnect.authorization.value?.accounts?.firstOrNull()?.address
        if (expectedWallet != null && cachedClusterAddr != null && !cachedClusterAddr.equals(expectedWallet, ignoreCase = false)) {
            store.clearClusterAuthCache(getApplication(), activeCluster)
            seekerConnect.restore()
        }
        val (minContextSlot, preHeadSig) = coroutineScope {
            val slotDef = async { resolveMinContextSlot(activeCluster) }
            val headDef = async {
                expectedWallet?.let { w ->
                    withTimeoutOrNull(2_000L) { rpcClient.getLatestWalletSignature(w, rpcUrl) }
                }
            }
            slotDef.await() to headDef.await()
        }
        val signAndSendOptions = SeekerSignAndSendOptions(minContextSlot = minContextSlot)
        val startedAt = System.currentTimeMillis()

        suspend fun runWalletSigningOnce(): Pair<Boolean, List<ByteArray>> =
            seekerConnect.transact(host) { _ ->
                val caps = runCatching { getCapabilities() }.getOrNull()
                val supportsSignOnly = caps == null ||
                    !caps.supportsSignAndSendTransactions ||
                    caps.features.isEmpty() ||
                    caps.features.any { it.contains("signTransactions", ignoreCase = true) }
                if (supportsSignOnly) {
                    try {
                        false to signTransactions(txBytesList)
                    } catch (e: SeekerConnectException) {
                        val msg = e.message.orEmpty().lowercase(Locale.US)
                        val methodUnsupported = e.code == SeekerConnectException.Code.WALLET_ERROR && (
                            msg.contains("unsupported") ||
                                msg.contains("not supported") ||
                                msg.contains("-32601") ||
                                msg.contains("method not found") ||
                                msg.contains("deprecated")
                            )
                        if (methodUnsupported) {
                            true to signAndSendTransactions(txBytesList, signAndSendOptions)
                        } else {
                            throw e
                        }
                    }
                } else {
                    true to signAndSendTransactions(txBytesList, signAndSendOptions)
                }
            }

        suspend fun finalizePartial(alreadyBroadcast: Boolean, payloadsOrSigs: List<ByteArray>): List<Result<ByteArray>> {
            val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
            if (mismatch != null && expectedWallet != null && !mismatch.equals(expectedWallet, ignoreCase = false)) {
                store.clearClusterAuthCache(getApplication(), activeCluster)
                seekerConnect.restore()
            }
            if (alreadyBroadcast) return payloadsOrSigs.map { Result.success(it) }
            if (_uiState.value.safeHavenProgressLabel != null) {
                _uiState.update { it.copy(safeHavenProgressLabel = "Broadcasting batch to Solana...") }
            }
            delay(180L)
            return payloadsOrSigs.map { signedTx ->
                try {
                    Result.success(rpcClient.sendRawTransaction(signedTx, rpcUrl))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
        }

        return try {
            val (alreadyBroadcast, payloadsOrSigs) = runWalletSigningOnce()
            finalizePartial(alreadyBroadcast, payloadsOrSigs)
        } catch (e: SeekerConnectException) {
            val mismatch = UnifiedClusterAuthorizationCache.consumeRejectedAccountMismatch()
            if (mismatch != null && expectedWallet != null) {
                store.clearClusterAuthCache(getApplication(), activeCluster)
                seekerConnect.restore()
                throw IllegalStateException(
                    "Wallet app is active on ${PriceFormatter.shortAddress(mismatch, 4, 4)}. Switch to ${PriceFormatter.shortAddress(expectedWallet, 4, 4)} or reconnect in Settings.",
                )
            }
            val elapsed = System.currentTimeMillis() - startedAt
            val isFastColdStartBounce = elapsed < 5_500L && (
                (hadWallet && e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED) ||
                    e.code == SeekerConnectException.Code.SESSION_CLOSED ||
                    e.code == SeekerConnectException.Code.ASSOCIATION_FAILED
                )
            if (isFastColdStartBounce) {
                if (e.code == SeekerConnectException.Code.AUTHORIZATION_DECLINED) {
                    store.clearClusterAuthCache(getApplication(), activeCluster)
                    seekerConnect.restore()
                }
                delay(350L)
                val (alreadyBroadcast, payloadsOrSigs) = runWalletSigningOnce()
                return finalizePartial(alreadyBroadcast, payloadsOrSigs)
            }
            val mayHaveAlreadyBroadcast = expectedWallet != null &&
                txBytesList.size == 1 &&
                elapsed >= 2_200L &&
                (e.code == SeekerConnectException.Code.SESSION_CLOSED || e.code == SeekerConnectException.Code.WALLET_ERROR)
            if (mayHaveAlreadyBroadcast) {
                val recovered = rpcClient.findRecentConfirmedSignatureSince(
                    address = expectedWallet,
                    rpcUrl = rpcUrl,
                    previousHeadSig = preHeadSig,
                    sinceEpochSec = (startedAt / 1000L) - 10L,
                )
                if (recovered != null) {
                    return listOf(Result.success(recovered))
                }
            }
            throw e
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
                val netLabel = if (_uiState.value.solanaCluster == "mainnet") "Mainnet" else "Devnet"
                showSnackbar("Wallet closed before approving. Make sure your wallet network matches $netLabel.")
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
                val requestedCluster = parsed.cluster
                if (requestedCluster != null && requestedCluster != _uiState.value.solanaCluster) {
                    if (_uiState.value.txInFlight) {
                        showSnackbar("Wait for the current transaction before switching networks", isError = true)
                        return
                    }
                    applySolanaCluster(requestedCluster)
                    val netLabel = if (requestedCluster == "devnet") "Devnet" else "Mainnet"
                    showSnackbar("Switched to Solana $netLabel for this payment request")
                }
                val requestedMint = parsed.splToken?.takeIf { SolanaMath.isValidBase58Address(it) }
                val resolvedPayAsset = requestedMint?.let { resolveSwapAsset(it) }
                val solPrice = _uiState.value.market.solPriceUsd.takeIf { it > 0.0 } ?: 0.0
                val unitUsd = resolvedPayAsset?.priceUsd?.takeIf { it > 0.0 }
                    ?: if (requestedMint == USDC_MINT || requestedMint == USDT_MINT) 1.0 else solPrice
                val amtToken = parsed.amountSol?.takeIf { it.isFinite() && it > 0.0 && it <= 1_000_000_000.0 } ?: 0.0
                val draft = SolanaPayDraft(
                    recipientAddress = parsed.recipient,
                    recipientDomain = if (parsed.recipient.endsWith(".skr", ignoreCase = true)) parsed.recipient else null,
                    fiatCurrency = "USD",
                    fiatAmount = (amtToken * unitUsd).takeIf { it.isFinite() } ?: 0.0,
                    tokenSymbol = resolvedPayAsset?.symbol ?: "SOL",
                    tokenAmount = amtToken,
                    label = parsed.label ?: "Solana Pay Request",
                    memo = parsed.memo.orEmpty(),
                    splTokenMint = requestedMint,
                    referencePubkey = parsed.reference,
                    cluster = requestedCluster,
                )
                if (parsed.recipient.endsWith(".skr", ignoreCase = true)) {
                    _uiState.update { it.copy(sendPreselectedMint = requestedMint) }
                    resolveSkrAndPreparePay(parsed.recipient, draft)
                } else {
                    if (_uiState.value.fxRates.tokens.isEmpty()) loadFxRates()
                    _uiState.update {
                        it.copy(
                            showPaySheet = true,
                            showReceiveSheet = false,
                            activePayDraft = draft,
                            sendPreselectedMint = requestedMint,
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

            is ParsedSolanaTarget.WebOrBlinkUrl -> {
                HapticEngine.pulseApertureLock(getApplication())
                openLinkInspector(parsed.url)
            }

            null -> {
                showSnackbar("Not a valid Solana token, .skr name, Blink, or Pay QR", isError = true)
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
        _uiState.update {
            it.copy(
                showReceiveSheet = true,
                showPaySheet = false,
                lastReceivedPaymentNotice = null,
            )
        }
        pushSubScreen(VigilSubScreen.RECEIVE_FLOW)
    }

    fun dismissReceiveSheet() {
        standardReceivePollJob?.cancel()
        _uiState.update { it.copy(lastReceivedPaymentNotice = null) }
        popSubScreenOf(VigilSubScreen.RECEIVE_FLOW)
    }

    fun clearReceivedPaymentNotice() {
        _uiState.value.lastReceivedPaymentNotice?.signatureBase58?.let { sig ->
            if (sig.isNotBlank()) dismissedReceiveSignatures.add(sig)
        }
        _uiState.update { it.copy(lastReceivedPaymentNotice = null) }
    }

    /**
     * Live Dual-Layer Incoming Payment Detector for Standard Receive QR & NFC Tap (0 CoinGecko calls):
     *   Layer 1: Exact Solana Pay `reference` pubkey match via `findConfirmedSignatureForReference`.
     *   Layer 2: Direct incoming SOL / USDC transfer after `sinceMs` (catches raw address sends & wallets that omit `reference`).
     */
    fun pollStandardReceivePayment(
        referencePubkey: String,
        sinceMs: Long,
        expectedSymbol: String,
    ) {
        if (standardReceivePollJob?.isActive == true) return
        val snapshot = _uiState.value
        val wallet = snapshot.walletAddress ?: return
        if (snapshot.lastReceivedPaymentNotice?.referencePubkey == referencePubkey) return
        val cluster = snapshot.solanaCluster
        val rpcUrl = if (cluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC

        standardReceivePollJob = viewModelScope.launch {
            val knownLocal = snapshot.activityReceipts
                .mapNotNull { it.signatureBase58.takeIf { s -> s.isNotBlank() } }
                .toHashSet()

            // Layer 1: Exact Solana Pay reference pubkey hit
            var matchedSig = runCatching {
                rpcClient.findConfirmedSignatureForReference(referencePubkey, rpcUrl)
            }.getOrNull()?.takeIf { it !in knownLocal && !store.hasNotifiedTransfer(wallet, "LOCAL_TX", it) }

            // Layer 2: Direct incoming wallet / USDC ATA transfer confirmed since QR was opened
            if (matchedSig == null) {
                val recentIn = runCatching {
                    rpcClient.fetchRecentIncomingTransfersForSplit(
                        hostWalletAddress = wallet,
                        tokenSymbol = expectedSymbol,
                        cluster = cluster,
                        sinceMs = sinceMs,
                        excludeSignatures = knownLocal,
                    )
                }.getOrDefault(emptyList())
                matchedSig = recentIn
                    .lastOrNull { tx ->
                        (tx.blockTimeMs == 0L || tx.blockTimeMs >= sinceMs - 8_000L) &&
                            !store.hasNotifiedTransfer(wallet, "LOCAL_TX", tx.signature) &&
                            tx.signature !in dismissedReceiveSignatures
                    }
                    ?.signature
            }

            if (matchedSig.isNullOrBlank()) return@launch

            val knownSymbols = buildKnownTokenMetaMap().mapValues { it.value.first }
            val inspected = runCatching {
                rpcClient.inspectConfirmedTransactionForRecipient(
                    signature = matchedSig,
                    recipientOwner = wallet,
                    cluster = cluster,
                    knownTokenSymbols = knownSymbols,
                )
            }.getOrNull() ?: return@launch

            val clusterLabel = if (cluster == "devnet") "Devnet" else "Mainnet"
            val clusterParam = if (cluster == "devnet") "?cluster=devnet" else ""
            val solscanUrl = "https://solscan.io/tx/$matchedSig$clusterParam"
            val senderLabel = resolveAddressOrContactLabel(inspected.senderAddress)
            val qtyText = PriceFormatter.formatTokenQty(inspected.amount)

            lastObservedHeadSigKey = "$cluster:$wallet:$matchedSig"
            advanceOwnGuardCursorAfterHandledTx(wallet, cluster, matchedSig, inspected.blockTimeMs)

            _uiState.update { s ->
                s.copy(
                    lastReceivedPaymentNotice = ReceivedPaymentNotice(
                        signatureBase58 = matchedSig,
                        referencePubkey = referencePubkey,
                        assetSymbol = inspected.assetSymbol,
                        amount = inspected.amount,
                        senderLabel = senderLabel,
                        memo = inspected.memo,
                        explorerUrl = solscanUrl,
                        cluster = "Solana $clusterLabel",
                    ),
                )
            }
            HapticEngine.pulseConfirm(getApplication())
            showSnackbar("Payment received: +$qtyText ${inspected.assetSymbol}")

            if (store.tryClaimTransferNotification(wallet, "RECEIVE", matchedSig)) {
                NotificationHelper.sendTransferNotification(
                    context = getApplication(),
                    id = ("RECEIVE:$matchedSig").hashCode(),
                    title = "Payment received: +$qtyText ${inspected.assetSymbol}",
                    body = "From $senderLabel on Solana $clusterLabel.",
                    isIncoming = true,
                    isError = false,
                    explorerUrl = solscanUrl,
                )
            }

            refreshWalletState(wallet)
            scanOwnWalletProtection(wallet)
        }
    }

    private fun resolveAddressOrContactLabel(rawAddress: String?): String {
        val clean = rawAddress?.trim()?.takeIf { it.isNotEmpty() } ?: return "Solana wallet"
        val contact = _uiState.value.addressBookContacts.firstOrNull {
            it.addressOrDomain.equals(clean, ignoreCase = false) ||
                it.resolvedAddress.equals(clean, ignoreCase = false)
        }
        return contact?.name ?: PriceFormatter.shortAddress(clean, 6, 4)
    }

    private fun advanceOwnGuardCursorAfterHandledTx(
        wallet: String,
        cluster: String,
        signature: String,
        blockTimeMs: Long,
    ) {
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val cur = store.loadOwnWalletGuardCursor(wallet, cleanCluster)
        val safeTs = maxOf(cur.lastNotifiedBlockTimeMs, blockTimeMs.takeIf { it > 0L } ?: System.currentTimeMillis())
        store.saveOwnWalletGuardCursor(
            OwnWalletGuardCursor(
                address = wallet,
                cluster = cleanCluster,
                baselineSeeded = true,
                lastNotifiedSignature = signature,
                lastNotifiedBlockTimeMs = safeTs,
            ),
        )
    }

    fun createSplitBillSession(session: SplitBillSession) {
        val next = (listOf(session) + _uiState.value.splitBillSessions.filterNot { it.id == session.id }).take(20)
        store.saveSplitBillSessions(next)
        _uiState.update {
            it.copy(
                splitBillSessions = next,
                activeSplitBillId = session.id,
            )
        }
    }

    fun selectSplitBillSession(sessionId: String?) {
        _uiState.update { it.copy(activeSplitBillId = sessionId) }
        if (!sessionId.isNullOrBlank()) {
            checkSplitBillPaymentsNow(sessionId = sessionId)
        }
    }

    /**
     * Dual-Layer On-Chain Split Bill Auto-Detection:
     *   Layer 1: Exact Solana Pay `reference` pubkey lookup per unpaid participant.
     *   Layer 2: Direct incoming SOL / USDC ATA transfer scan on host wallet (catches Phantom,
     *            Solflare, Backpack, exchange, and manual transfers that omit `reference`).
     */
    fun checkSplitBillPaymentsNow(
        sessionId: String? = null,
        preferredReference: String? = null,
    ) {
        if (splitBillCheckJob?.isActive == true) return
        val snapshot = _uiState.value
        val wallet = snapshot.walletAddress ?: return
        val cluster = snapshot.solanaCluster
        val targets = snapshot.splitBillSessions.filter { s ->
            s.hostWalletAddress == wallet &&
                s.cluster == cluster &&
                !s.isFullySettled &&
                (sessionId == null || s.id == sessionId)
        }
        if (targets.isEmpty()) return

        splitBillCheckJob = viewModelScope.launch {
            _uiState.update { it.copy(isCheckingSplitPayments = true) }
            try {
                val rpcUrl = if (cluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
                val claimedAcrossAll = _uiState.value.splitBillSessions
                    .flatMap { it.participants }
                    .mapNotNull { it.signature?.takeIf { sig -> sig.isNotBlank() } }
                    .toMutableSet()

                var detectedAny = false
                for (session in targets) {
                    val unpaid = session.collectableParticipants.filter { !it.isPaid && it.referencePubkey.length >= 32 }
                    if (unpaid.isEmpty()) continue

                    // Layer 1: Solana Pay exact reference pubkey check
                    val refHits = LinkedHashMap<String, String>()
                    for (slot in unpaid) {
                        val hitSig = runCatching {
                            rpcClient.findConfirmedSignatureForReference(slot.referencePubkey, rpcUrl)
                        }.getOrNull()
                        if (!hitSig.isNullOrBlank() && hitSig !in claimedAcrossAll) {
                            refHits[slot.referencePubkey] = hitSig
                        }
                    }

                    // Layer 2: Direct incoming SOL / USDC ATA transfer fallback for still-unpaid slots
                    val incomingTransfers = if (refHits.size < unpaid.size) {
                        runCatching {
                            rpcClient.fetchRecentIncomingTransfersForSplit(
                                hostWalletAddress = session.hostWalletAddress,
                                tokenSymbol = session.tokenSymbol,
                                cluster = session.cluster,
                                sinceMs = session.createdAtMs,
                                excludeSignatures = claimedAcrossAll,
                            )
                        }.getOrDefault(emptyList())
                    } else {
                        emptyList()
                    }

                    val matches = SplitBillMath.matchIncomingTransfersToUnpaid(
                        session = session,
                        referenceHits = refHits,
                        incomingTransfers = incomingTransfers,
                        alreadyClaimedSignatures = claimedAcrossAll,
                        preferredReference = preferredReference,
                    )

                    matches.forEach { (ref, sig) ->
                        claimedAcrossAll += sig
                        val matchedSlot = session.participants.firstOrNull { it.referencePubkey == ref }
                        markSplitParticipantPaidOnChain(session.id, ref, sig)
                        detectedAny = true
                        HapticEngine.pulseConfirm(getApplication())
                        advanceOwnGuardCursorAfterHandledTx(wallet, cluster, sig, System.currentTimeMillis())
                        if (matchedSlot != null) {
                            val qty = PriceFormatter.formatTokenQty(matchedSlot.tokenAmount)
                            showSnackbar("Auto-detected: ${matchedSlot.label} paid $qty ${session.tokenSymbol}")
                            if (store.tryClaimTransferNotification(wallet, "RECEIVE", sig)) {
                                val clusterParam = if (cluster == "devnet") "?cluster=devnet" else ""
                                val solscanUrl = "https://solscan.io/tx/$sig$clusterParam"
                                NotificationHelper.sendTransferNotification(
                                    context = getApplication(),
                                    id = ("RECEIVE:$sig").hashCode(),
                                    title = "Split bill paid: +$qty ${session.tokenSymbol}",
                                    body = "${matchedSlot.label} settled their share for ${session.title}.",
                                    isIncoming = true,
                                    isError = false,
                                    explorerUrl = solscanUrl,
                                )
                            }
                        }
                    }
                }

                if (detectedAny) {
                    refreshWalletState(wallet)
                    scanOwnWalletProtection(wallet)
                }
            } finally {
                _uiState.update {
                    it.copy(
                        isCheckingSplitPayments = false,
                        lastSplitPaymentCheckMs = System.currentTimeMillis(),
                    )
                }
            }
        }
    }

    fun markSplitParticipantPaidOnChain(sessionId: String, referencePubkey: String, signature: String) {
        val now = System.currentTimeMillis()
        var changed = false
        val next = _uiState.value.splitBillSessions.map { s ->
            if (s.id != sessionId) return@map s
            val updatedParticipants = s.participants.map { p ->
                if (!p.isHost && p.referencePubkey == referencePubkey && p.status != SplitPaymentStatus.ON_CHAIN) {
                    changed = true
                    p.copy(
                        status = SplitPaymentStatus.ON_CHAIN,
                        isPaid = true,
                        signature = signature,
                        paidAtMs = now,
                    )
                } else {
                    p
                }
            }
            s.copy(participants = updatedParticipants)
        }
        if (changed) {
            store.saveSplitBillSessions(next)
            _uiState.update { it.copy(splitBillSessions = next) }
        }
    }

    fun toggleSplitParticipantCashPaid(sessionId: String, referencePubkey: String) {
        val now = System.currentTimeMillis()
        var changed = false
        val next = _uiState.value.splitBillSessions.map { s ->
            if (s.id != sessionId) return@map s
            val updatedParticipants = s.participants.map { p ->
                if (!p.isHost && p.referencePubkey == referencePubkey && p.status != SplitPaymentStatus.ON_CHAIN) {
                    changed = true
                    val markPaid = p.status != SplitPaymentStatus.CASH
                    p.copy(
                        status = if (markPaid) SplitPaymentStatus.CASH else SplitPaymentStatus.UNPAID,
                        isPaid = markPaid,
                        paidAtMs = if (markPaid) now else null,
                    )
                } else {
                    p
                }
            }
            s.copy(participants = updatedParticipants)
        }
        if (changed) {
            HapticEngine.pulseConfirm(getApplication())
            store.saveSplitBillSessions(next)
            _uiState.update { it.copy(splitBillSessions = next) }
        }
    }

    fun deleteSplitBillSession(sessionId: String) {
        val next = _uiState.value.splitBillSessions.filterNot { it.id == sessionId }
        store.saveSplitBillSessions(next)
        _uiState.update { s ->
            s.copy(
                splitBillSessions = next,
                activeSplitBillId = if (s.activeSplitBillId == sessionId) null else s.activeSplitBillId,
            )
        }
        showSnackbar("Split bill removed")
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
        _uiState.update { it.copy(showWalletInspectorSheet = false, inspectorInitialTab = 0) }
    }

    fun clearPaymentDraft() {
        _uiState.update { it.copy(activePayDraft = null, skrLookupFeedback = null) }
    }

    fun openScannedAddressInWalletCheck(address: String) {
        clearSubScreens()
        dismissAuditSheet()
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showBuySheet = false,
                showWalletCleanupSheet = false,
                showWalletInspectorSheet = true,
                xrayInputAddress = address,
            )
        }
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
            .toMutableList()
        val preselected = state.sendPreselectedMint
        if (!preselected.isNullOrBlank() &&
            !preselected.equals(SOL_MINT, ignoreCase = true) &&
            splOptions.none { it.mint.equals(preselected, ignoreCase = true) }
        ) {
            val resolved = resolveSwapAsset(preselected)
            splOptions.add(
                0,
                SendAssetOption(
                    mint = resolved.mint,
                    symbol = resolved.symbol,
                    name = resolved.name,
                    imageUrl = resolved.imageUrl,
                    balance = connectedTokenBalance(resolved.mint) ?: 0.0,
                    priceUsd = resolved.priceUsd.takeIf { it > 0.0 } ?: if (resolved.mint == USDC_MINT || resolved.mint == USDT_MINT) 1.0 else 0.0,
                    isNativeSol = false,
                ),
            )
        }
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

    fun inspectSendRecipient(rawInput: String) {
        sendFirewallJob?.cancel()
        val clean = rawInput.trim()
        if (!SolanaMath.isValidBase58Address(clean)) {
            _uiState.update {
                it.copy(
                    sendFirewallReport = null,
                    isCheckingSendFirewall = false,
                    sendFirewallAckAddress = null,
                )
            }
            return
        }
        val state = _uiState.value
        val trusted = SendFirewallEvaluator.buildTrustedReferences(
            ownWallet = state.walletAddress,
            contacts = state.addressBookContacts,
            watchedWallets = state.watchedWallets,
            ownHistory = state.ownWalletHistory,
        )
        // Instant 0ms local check first (Self-Send + Address Poisoning work even offline!)
        val instantLocal = SendFirewallEvaluator.evaluate(
            targetAddress = clean,
            ownWallet = state.walletAddress,
            trusted = trusted,
            probe = null,
        )
        val keepAck = state.sendFirewallAckAddress == clean
        if (instantLocal.isHardBlocked) {
            _uiState.update {
                it.copy(
                    sendFirewallReport = instantLocal,
                    isCheckingSendFirewall = false,
                    sendFirewallAckAddress = null,
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                sendFirewallReport = if (instantLocal.status == SendFirewallStatus.DANGER_ADDRESS_POISONING ||
                    instantLocal.status == SendFirewallStatus.SAFE_CONTACT
                ) instantLocal else null,
                isCheckingSendFirewall = true,
                sendFirewallAckAddress = if (keepAck) clean else null,
            )
        }
        val rpcUrl = if (state.solanaCluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        sendFirewallJob = viewModelScope.launch {
            delay(220L)
            val probe = rpcClient.inspectRecipientAccount(clean, rpcUrl)
            val latest = _uiState.value
            val freshTrusted = SendFirewallEvaluator.buildTrustedReferences(
                ownWallet = latest.walletAddress,
                contacts = latest.addressBookContacts,
                watchedWallets = latest.watchedWallets,
                ownHistory = latest.ownWalletHistory,
            )
            val finalReport = SendFirewallEvaluator.evaluate(
                targetAddress = clean,
                ownWallet = latest.walletAddress,
                trusted = freshTrusted,
                probe = probe,
            )
            _uiState.update { cur ->
                cur.copy(
                    sendFirewallReport = finalReport,
                    isCheckingSendFirewall = false,
                    sendFirewallAckAddress = if (cur.sendFirewallAckAddress == clean) clean else null,
                )
            }
        }
    }

    fun acknowledgeSendFirewallWarning(address: String) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(sendFirewallAckAddress = address.trim()) }
    }

    fun clearSendFirewall() {
        sendFirewallJob?.cancel()
        _uiState.update {
            it.copy(
                sendFirewallReport = null,
                isCheckingSendFirewall = false,
                sendFirewallAckAddress = null,
            )
        }
    }

    fun clearSendTransferReceipt() {
        clearSendFirewall()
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
        val fw = state.sendFirewallReport
        if (fw != null && fw.targetAddress == trimmed) {
            if (fw.isHardBlocked) {
                showSnackbar(fw.title, isError = true)
                return
            }
            if (fw.requiresExplicitAck && state.sendFirewallAckAddress != trimmed) {
                showSnackbar("Confirm the address poisoning warning before sending", isError = true)
                return
            }
        }
        if (!tokenAmount.isFinite() || tokenAmount <= 0.0) {
            showSnackbar("Enter a positive amount to send", isError = true)
            return
        }
        val bdAmount = BigDecimal.valueOf(tokenAmount)
        if (bdAmount <= BigDecimal.ZERO) {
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
        gateTransaction(summary, host) { liveHost ->
            if (liveHost != null) executeAssetTransferInternal(liveHost, asset, trimmed, tokenAmount, memoNote)
        }
    }

    private fun executeAssetTransferInternal(
        host: ComponentActivity,
        asset: SendAssetOption,
        recipientInput: String,
        tokenAmount: Double,
        memoNote: String,
    ) {
        activeTxJob = viewModelScope.launch {
            val state = _uiState.value
            if (state.txInFlight) return@launch
            val sender = state.walletAddress ?: return@launch
            if (!tokenAmount.isFinite() || tokenAmount <= 0.0) {
                showSnackbar("Enter a positive amount to send", isError = true)
                return@launch
            }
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

                // Always enforce Send Firewall on the resolved base58 address (closes .skr bypass & race)
                val existingFw = _uiState.value.sendFirewallReport
                    ?.takeIf { it.targetAddress == resolvedRecipient && !_uiState.value.isCheckingSendFirewall }
                val enforcedFw = existingFw ?: run {
                    val probe = rpcClient.inspectRecipientAccount(resolvedRecipient, rpcUrl)
                    val latest = _uiState.value
                    val trusted = SendFirewallEvaluator.buildTrustedReferences(
                        ownWallet = latest.walletAddress,
                        contacts = latest.addressBookContacts,
                        watchedWallets = latest.watchedWallets,
                        ownHistory = latest.ownWalletHistory,
                    )
                    SendFirewallEvaluator.evaluate(
                        targetAddress = resolvedRecipient,
                        ownWallet = latest.walletAddress,
                        trusted = trusted,
                        probe = probe,
                    )
                }
                if (enforcedFw.isHardBlocked) {
                    _uiState.update {
                        it.copy(
                            sendFirewallReport = enforcedFw,
                            isCheckingSendFirewall = false,
                        )
                    }
                    showSnackbar(enforcedFw.title, isError = true)
                    return@launch
                }
                if (enforcedFw.requiresExplicitAck && _uiState.value.sendFirewallAckAddress != resolvedRecipient) {
                    _uiState.update {
                        it.copy(
                            sendFirewallReport = enforcedFw,
                            isCheckingSendFirewall = false,
                        )
                    }
                    showSnackbar("Confirm the address poisoning warning before sending", isError = true)
                    return@launch
                }

                val cleanMemo = memoNote.trim()
                val activeReferencePubkey = state.activePayDraft
                    ?.takeIf { d ->
                        d.recipientAddress.equals(resolvedRecipient, ignoreCase = true) ||
                            (d.recipientDomain != null && d.recipientDomain.equals(trimmed, ignoreCase = true))
                    }
                    ?.referencePubkey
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
                        referencePubkeyBase58 = activeReferencePubkey,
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
                        referencePubkeyBase58 = activeReferencePubkey,
                    )
                }

                val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
                val sigBase58 = Base58.encodeToString(sigBytes)
                store.tryClaimTransferNotification(sender, "LOCAL_TX", sigBase58)
                lastObservedHeadSigKey = "${state.solanaCluster}:$sender:$sigBase58"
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
                val qtyFormatted = PriceFormatter.formatTokenQty(tokenAmount)
                val clusterDisplay = if (isMainnet) "Mainnet" else "Devnet"
                advanceOwnGuardCursorAfterHandledTx(sender, state.solanaCluster, sigBase58, System.currentTimeMillis())
                when (conf) {
                    SolanaRpcClient.TxConfirmation.CONFIRMED -> {
                        if (store.tryClaimTransferNotification(sender, "SEND", sigBase58)) {
                            NotificationHelper.sendTransferNotification(
                                context = getApplication(),
                                id = ("SEND:$sigBase58").hashCode(),
                                title = "Transfer confirmed: -$qtyFormatted ${asset.symbol}",
                                body = "Sent to $recipientLabel on Solana $clusterDisplay.",
                                isIncoming = false,
                                isError = false,
                                explorerUrl = solscanUrl,
                            )
                        }
                    }
                    SolanaRpcClient.TxConfirmation.FAILED -> {
                        if (store.tryClaimTransferNotification(sender, "SEND_FAIL", sigBase58)) {
                            NotificationHelper.sendTransferNotification(
                                context = getApplication(),
                                id = ("SEND_FAIL:$sigBase58").hashCode(),
                                title = "Transfer failed on-chain",
                                body = "Could not send $qtyFormatted ${asset.symbol} to $recipientLabel.",
                                isIncoming = false,
                                isError = true,
                                explorerUrl = solscanUrl,
                            )
                        }
                    }
                    SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> Unit
                }
                refreshWalletState(sender)
                scanOwnWalletProtection(sender)
                scanOwnWalletCleanup(sender)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeekerConnectException) {
                handleSeekerException(e, isTransaction = true)
            } catch (e: Exception) {
                showSnackbar(
                    sanitizeUserMessage(e.message ?: "Transfer failed: check balance and network"),
                    isError = true,
                )
            } finally {
                _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
            }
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

                // Enrich ALL dustAccounts mints (never truncate dust pricing!) + up to 30 approval/empty mints
                val allDustMints = baseReport.dustAccounts.map { it.mint }.distinct()
                val dustMintSet = allDustMints.toHashSet()
                val extraMetaMints = buildList {
                    baseReport.activeApprovals.forEach { a ->
                        if ((a.priceUsd <= 0.0 || a.imageUrl == null) && a.mint !in dustMintSet) add(a.mint)
                    }
                    baseReport.emptyAccounts.forEach { e ->
                        if (e.imageUrl == null && e.mint !in dustMintSet) add(e.mint)
                    }
                }.distinct().take(30)
                val mintsToEnrich = (allDustMints + extraMetaMints).distinct()

                val devnetMirrorMap = if (cluster == "devnet" && mintsToEnrich.isNotEmpty()) {
                    runCatching {
                        val savedMirrors = store.loadDevnetMirrorMap()
                        rpcClient.resolveDevnetMirrorMints(
                            devnetMints = mintsToEnrich,
                            rpcUrl = SolanaRpcClient.DEVNET_RPC,
                            localKnownMirrors = savedMirrors,
                            candidateMainnetMints = collectCandidateMainnetMints(),
                        ).also { resolved ->
                            resolved.forEach { (d, m) ->
                                if (savedMirrors[d] != m) store.rememberDevnetMirror(d, m)
                            }
                        }
                    }.getOrDefault(emptyMap())
                } else {
                    emptyMap()
                }
                val lookupMints = mintsToEnrich.map { devnetMirrorMap[it] ?: it }.distinct()

                val failedLookupMints = HashSet<String>()
                val rawSnapshots = HashMap<String, TokenLiquiditySnapshot>()
                for (chunk in lookupMints.chunked(30)) {
                    val res = runCatching {
                        apiClient.fetchMultiTokenSnapshots(
                            proxyBaseUrl = _uiState.value.proxyUrl,
                            mints = chunk,
                            network = "mainnet",
                        )
                    }
                    if (res.isSuccess) {
                        rawSnapshots.putAll(res.getOrThrow())
                    } else {
                        val err = res.exceptionOrNull()
                        if (err is CancellationException) throw err
                        failedLookupMints.addAll(chunk)
                    }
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

                val enrichedEmpty = baseReport.emptyAccounts.map { item ->
                    val snap = snapshots[item.mint] ?: return@map item
                    item.copy(
                        symbol = snap.symbol?.uppercase(Locale.US) ?: item.symbol,
                        name = snap.name ?: item.name,
                        imageUrl = snap.imageUrl ?: item.imageUrl,
                    )
                }
                val enrichedDust = baseReport.dustAccounts.mapNotNull { item ->
                    val canonicalMint = devnetMirrorMap[item.mint] ?: item.mint
                    if (canonicalMint in SolanaRpcClient.PROTECTED_NEVER_BURN_MINTS) return@mapNotNull null
                    val snap = snapshots[item.mint]
                    // If we had no local price AND live price enrichment failed for this mint, never show as burnable dust!
                    if (snap == null && item.valueUsd <= 0.0 && canonicalMint in failedLookupMints) return@mapNotNull null
                    val resolvedPrice = snap?.priceUsd?.takeIf { it > 0.0 }
                    val resolvedUsd = if (resolvedPrice != null) item.uiBalance * resolvedPrice else item.valueUsd
                    if (resolvedUsd >= 1.00) return@mapNotNull null
                    item.copy(
                        symbol = snap?.symbol?.uppercase(Locale.US) ?: item.symbol,
                        name = snap?.name ?: item.name,
                        imageUrl = snap?.imageUrl ?: item.imageUrl,
                        valueUsd = resolvedUsd,
                    )
                }.sortedWith(
                    compareBy<DustTokenAccountItem> { it.valueUsd }
                        .thenByDescending { it.lamports }
                        .thenBy { it.symbol },
                )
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
                    dustAccounts = enrichedDust,
                    activeApprovals = enrichedApprovals,
                    totalDustReclaimableLamports = enrichedDust.sumOf { it.lamports },
                    totalExposedNowUsd = enrichedApprovals.sumOf { it.exposedNowUsd },
                )
            }.onSuccess { report ->
                if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != cluster) {
                    return@onSuccess
                }
                _uiState.update { prev ->
                    val availableIds = report.emptyAccounts.map { it.tokenAccountAddress }.toSet()
                    val availableDustIds = report.dustAccounts.map { it.tokenAccountAddress }.toSet()
                    val retainedDust = prev.selectedDustAccountAddresses.intersect(availableDustIds)
                        .take(SolanaRpcClient.MAX_DUST_BURN_BATCH)
                        .toSet()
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
                        selectedDustAccountAddresses = retainedDust,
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
            showSnackbar("Connect your wallet first to manage token accounts")
            return
        }
        HapticEngine.pulseTick(getApplication())
        val report = state.walletCleanupReport
        val defaultTab = when {
            preferApprovals -> 2
            report != null && report.emptyAccounts.isNotEmpty() -> 0
            report != null && report.activeApprovals.isNotEmpty() -> 2
            report != null && report.dustAccounts.isNotEmpty() -> 1
            else -> 0
        }
        _uiState.update {
            it.copy(
                showWalletCleanupSheet = true,
                cleanupActiveSection = defaultTab,
            )
        }
        val isStale = report == null || (System.currentTimeMillis() - report.scannedAtMs > 20_000L)
        if (isStale && !state.isScanningCleanup) {
            scanOwnWalletCleanup(state.walletAddress)
        }
    }

    fun dismissWalletCleanupSheet() {
        _uiState.update { it.copy(showWalletCleanupSheet = false) }
    }

    fun selectCleanupSection(section: Int) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(cleanupActiveSection = section.coerceIn(0, 2)) }
    }

    fun toggleEmptyAccountSelection(tokenAccountAddress: String) {
        val state = _uiState.value
        val current = state.selectedEmptyAccountAddresses
        if (tokenAccountAddress in current) {
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(selectedEmptyAccountAddresses = current - tokenAccountAddress) }
        } else {
            if (current.size >= SolanaRpcClient.MAX_CLEANUP_BATCH) {
                showSnackbar("Up to ${SolanaRpcClient.MAX_CLEANUP_BATCH} empty accounts can be closed per transaction")
                return
            }
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(selectedEmptyAccountAddresses = current + tokenAccountAddress) }
        }
    }

    fun toggleDustAccountSelection(tokenAccountAddress: String) {
        val state = _uiState.value
        val current = state.selectedDustAccountAddresses
        if (tokenAccountAddress in current) {
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(selectedDustAccountAddresses = current - tokenAccountAddress) }
        } else {
            if (current.size >= SolanaRpcClient.MAX_DUST_BURN_BATCH) {
                showSnackbar("Up to ${SolanaRpcClient.MAX_DUST_BURN_BATCH} dust tokens can be burned & closed per transaction")
                return
            }
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(selectedDustAccountAddresses = current + tokenAccountAddress) }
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

    fun toggleSelectBatchDustAccounts() {
        val report = _uiState.value.walletCleanupReport ?: return
        val topBatch = report.dustAccounts
            .take(SolanaRpcClient.MAX_DUST_BURN_BATCH)
            .map { it.tokenAccountAddress }
            .toSet()
        HapticEngine.pulseTick(getApplication())
        _uiState.update { prev ->
            val next = if (prev.selectedDustAccountAddresses == topBatch && topBatch.isNotEmpty()) {
                emptySet()
            } else {
                topBatch
            }
            prev.copy(selectedDustAccountAddresses = next)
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
        val isBurnTab = state.cleanupActiveSection == 1
        if (isBurnTab) {
            val selectedDust = report.dustAccounts.filter { it.tokenAccountAddress in state.selectedDustAccountAddresses }
            if (selectedDust.isEmpty()) {
                showSnackbar("Select at least one dust token to burn & close")
                return
            }
        } else {
            val selectedEmpty = report.emptyAccounts.filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
            if (selectedEmpty.isEmpty()) {
                showSnackbar("Select at least one empty account to close")
                return
            }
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
        val isBurnTab = state.cleanupActiveSection == 1
        val dustBatch = if (isBurnTab) {
            report.dustAccounts
                .filter { it.tokenAccountAddress in state.selectedDustAccountAddresses }
                .take(SolanaRpcClient.MAX_DUST_BURN_BATCH)
        } else {
            emptyList()
        }
        val emptyBatch = if (!isBurnTab) {
            report.emptyAccounts
                .filter { it.tokenAccountAddress in state.selectedEmptyAccountAddresses }
                .take(SolanaRpcClient.MAX_CLEANUP_BATCH)
        } else {
            emptyList()
        }
        if (emptyBatch.isEmpty() && dustBatch.isEmpty()) return
        val totalLamports = emptyBatch.sumOf { it.lamports } + dustBatch.sumOf { it.lamports }
        val totalCount = emptyBatch.size + dustBatch.size
        val solStr = String.format(Locale.US, "%.4f", totalLamports.toDouble() / 1_000_000_000.0)
        val summary = if (isBurnTab) {
            "Burn & close ${dustBatch.size} dust ${if (dustBatch.size == 1) "token" else "tokens"} (+$solStr SOL rent)"
        } else {
            "Close $totalCount empty ${if (totalCount == 1) "account" else "accounts"} (+$solStr SOL rent)"
        }
        gateTransaction(summary, host) { liveHost ->
            if (liveHost != null) {
                executeReclaimSolRentInternal(
                    host = liveHost,
                    isBurnTab = isBurnTab,
                    emptyBatch = emptyBatch,
                    dustBatch = dustBatch,
                )
            }
        }
    }

    private fun executeReclaimSolRentInternal(
        host: ComponentActivity,
        isBurnTab: Boolean,
        emptyBatch: List<EmptyTokenAccountItem>,
        dustBatch: List<DustTokenAccountItem>,
    ) {
        activeTxJob = viewModelScope.launch {
            val state = _uiState.value
            if (state.txInFlight) return@launch
            val wallet = state.walletAddress ?: return@launch
            if (emptyBatch.isEmpty() && dustBatch.isEmpty()) return@launch

            _uiState.update { it.copy(txInFlight = true, isWalletBusy = true) }
            try {
                delay(150L)
                val isMainnet = state.solanaCluster == "mainnet"
                val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC

                // Refresh live on-chain rawAmount/frozen/withheld state right before signing so stale
                // cached dust balances NEVER fail BurnChecked (InsufficientFunds) or CloseAccount (NonNativeHasBalance).
                val allAddrs = (dustBatch.map { it.tokenAccountAddress } + emptyBatch.map { it.tokenAccountAddress }).distinct()
                val liveStates = runCatching { rpcClient.fetchFreshTokenAccountStates(allAddrs, rpcUrl) }.getOrNull()
                val liveEmpty = ArrayList<EmptyTokenAccountItem>(emptyBatch.size)
                val liveDust = ArrayList<DustTokenAccountItem>(dustBatch.size)
                var skippedFrozen = false
                var skippedWithheld = false

                for (empty in emptyBatch) {
                    if (liveStates != null && liveStates.containsKey(empty.tokenAccountAddress)) {
                        val st = liveStates[empty.tokenAccountAddress] ?: continue // already closed on-chain
                        if (st.isFrozen) {
                            skippedFrozen = true
                            continue
                        }
                        if (st.hasNonZeroWithheldFee) {
                            skippedWithheld = true
                            continue
                        }
                        if (st.rawAmount != "0") continue
                    }
                    liveEmpty += empty
                }
                for (dust in dustBatch) {
                    if (liveStates != null && liveStates.containsKey(dust.tokenAccountAddress)) {
                        val st = liveStates[dust.tokenAccountAddress] ?: continue // already closed on-chain
                        if (st.isFrozen) {
                            skippedFrozen = true
                            continue
                        }
                        if (st.hasNonZeroWithheldFee) {
                            skippedWithheld = true
                            continue
                        }
                        val liveBig = st.rawAmount.toBigIntegerOrNull() ?: BigInteger.ZERO
                        if (liveBig <= BigInteger.ZERO) {
                            // Dust was already emptied on-chain: close directly without BurnChecked!
                            liveEmpty += EmptyTokenAccountItem(
                                tokenAccountAddress = dust.tokenAccountAddress,
                                mint = dust.mint,
                                programId = dust.programId,
                                lamports = dust.lamports,
                                symbol = dust.symbol,
                                name = dust.name,
                                imageUrl = dust.imageUrl,
                            )
                        } else {
                            liveDust += dust.copy(
                                rawAmount = st.rawAmount,
                                decimals = st.decimals,
                            )
                        }
                    } else {
                        liveDust += dust
                    }
                }

                if (liveEmpty.isEmpty() && liveDust.isEmpty()) {
                    val reason = when {
                        skippedFrozen -> "Selected token account is frozen by its issuer and cannot be burned or closed."
                        skippedWithheld -> "Selected Token-2022 account has withheld transfer fees and cannot be closed directly."
                        else -> "Selected token accounts are already closed or changed on-chain. Refreshing list..."
                    }
                    showSnackbar(reason, isError = true)
                    scanOwnWalletCleanup(wallet)
                    return@launch
                }

                val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
                val txBytes = SolanaRpcClient.buildBurnAndCloseAccountsTransaction(
                    feePayerBase58 = wallet,
                    emptyAccounts = liveEmpty,
                    dustAccounts = liveDust,
                    recentBlockhashBase58 = blockhash,
                )
                val simError = rpcClient.simulateUnsignedTransaction(txBytes, rpcUrl)
                if (simError != null) {
                    showSnackbar(simError, isError = true)
                    scanOwnWalletCleanup(wallet)
                    return@launch
                }
                val totalCount = liveEmpty.size + liveDust.size
                Log.i("VIGIL_MWA", "Account close/burn simulated OK tx=${txBytes.size}B empty=${liveEmpty.size} dust=${liveDust.size}")
                val sigBytes = signAndSendWithAuthRecovery(host, txBytes)
                val sigBase58 = Base58.encodeToString(sigBytes)
                store.tryClaimTransferNotification(wallet, "LOCAL_TX", sigBase58)
                lastObservedHeadSigKey = "${state.solanaCluster}:$wallet:$sigBase58"
                HapticEngine.pulseConfirm(getApplication())

                val reclaimedLamports = liveEmpty.sumOf { it.lamports } + liveDust.sumOf { it.lamports }
                val reclaimedSol = reclaimedLamports.toDouble() / 1_000_000_000.0
                val formattedSol = String.format(Locale.US, "%.4f", reclaimedSol)
                val clusterParam = if (isMainnet) "" else "?cluster=devnet"
                val solscanUrl = "https://solscan.io/tx/$sigBase58$clusterParam"
                val closedSymbols = (liveDust.map { it.symbol } + liveEmpty.map { it.symbol }).distinct().take(3).joinToString(", ")

                val activityId = "rent_${System.currentTimeMillis()}"
                prependActivityReceipt(
                    ActivityReceipt(
                        id = activityId,
                        type = "RENT_CLAIM",
                        title = if (isBurnTab && liveDust.isNotEmpty()) {
                            "Burned & closed ${liveDust.size} dust ${if (liveDust.size == 1) "account" else "accounts"}"
                        } else {
                            "Closed $totalCount empty ${if (totalCount == 1) "account" else "accounts"}"
                        },
                        subtitle = closedSymbols.ifBlank { "Rent deposit returned" },
                        amountSummary = "+$formattedSol SOL",
                        feeSummary = "~0.000005 SOL",
                        signatureBase58 = sigBase58,
                        explorerUrl = solscanUrl,
                        cluster = state.solanaCluster,
                        status = "Submitted",
                        timestampMs = System.currentTimeMillis(),
                        walletAddress = wallet,
                    ),
                )
                _uiState.update { prev ->
                    if (isBurnTab) {
                        prev.copy(selectedDustAccountAddresses = emptySet())
                    } else {
                        prev.copy(selectedEmptyAccountAddresses = emptySet())
                    }
                }
                showSnackbar(
                    if (isBurnTab) {
                        "Burning ${dustBatch.size} dust ${if (dustBatch.size == 1) "token" else "tokens"} on Solana..."
                    } else {
                        "Closing $totalCount empty ${if (totalCount == 1) "account" else "accounts"} on Solana..."
                    },
                )

                val conf = rpcClient.pollSignatureConfirmation(sigBase58, rpcUrl, timeoutMs = 25_000L)
                val finalStatus = when (conf) {
                    SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                    SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                    SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
                }
                updateActivityReceiptStatus(activityId, finalStatus)
                if (conf == SolanaRpcClient.TxConfirmation.FAILED) {
                    showSnackbar(
                        if (isBurnTab) "Burn & close failed on-chain" else "Account close failed on-chain",
                        isError = true,
                    )
                } else {
                    showSnackbar(
                        if (isBurnTab) {
                            "Burned ${dustBatch.size} dust, +$formattedSol SOL rent returned"
                        } else {
                            "Closed $totalCount ${if (totalCount == 1) "account" else "accounts"}, +$formattedSol SOL rent returned"
                        },
                    )
                }
                refreshWalletState(wallet)
                scanOwnWalletCleanup(wallet)
                scanOwnWalletProtection(wallet)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeekerConnectException) {
                handleSeekerException(e, isTransaction = true)
            } catch (e: Exception) {
                Log.e("VIGIL_MWA", "Account cleanup failed msg=${e.message}", e)
                showSnackbar(
                    sanitizeUserMessage(e.message ?: "Could not update token accounts right now"),
                    isError = true,
                )
            } finally {
                _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
            }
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
        gateTransaction(summary, host) { liveHost ->
            if (liveHost != null) executeRevokeApprovalsInternal(liveHost, batch)
        }
    }

    private fun executeRevokeApprovalsInternal(
        host: ComponentActivity,
        batch: List<TokenDelegateApprovalItem>,
    ) {
        activeTxJob = viewModelScope.launch {
            val state = _uiState.value
            if (state.txInFlight) return@launch
            val wallet = state.walletAddress ?: return@launch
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
                store.tryClaimTransferNotification(wallet, "LOCAL_TX", sigBase58)
                lastObservedHeadSigKey = "${state.solanaCluster}:$wallet:$sigBase58"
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
                        walletAddress = wallet,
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeekerConnectException) {
                handleSeekerException(e, isTransaction = true)
            } catch (e: Exception) {
                Log.e("VIGIL_MWA", "Revoke approval failed msg=${e.message}", e)
                showSnackbar(
                    sanitizeUserMessage(e.message ?: "Could not revoke approval right now"),
                    isError = true,
                )
            } finally {
                _uiState.update { it.copy(txInFlight = false, isWalletBusy = false) }
            }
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
            val savedMirrors = if (targetCluster == "devnet") store.loadDevnetMirrorMap() else emptyMap()
            val candidateMainnets = if (targetCluster == "devnet") collectCandidateMainnetMints() else emptySet()
            val localTokenMeta = buildKnownTokenMetaMap()
            runCatching {
                apiClient.scanWalletXray(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    address = clean,
                    network = targetCluster,
                    localDevnetMirrors = savedMirrors,
                    candidateMainnetMints = candidateMainnets,
                    knownTokenMeta = localTokenMeta,
                    onLearnedDevnetMirror = { devMint, mainMint ->
                        store.rememberDevnetMirror(devMint, mainMint)
                    },
                )
            }
                .onSuccess { res ->
                    if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                        return@onSuccess
                    }
                    _uiState.update { it.copy(ownWalletXray = res, isScanningOwnWallet = false, ownWalletError = null) }
                    reconcileExitPlansWithWallet(res)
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

    fun openWalletFlowInspector(address: String) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        clearSubScreens()
        dismissAuditSheet()
        HapticEngine.pulseTick(getApplication())
        stopQuoteLoop()
        _uiState.update {
            val sameWallet = it.walletXray?.address.equals(clean, ignoreCase = true)
            it.copy(
                showBuySheet = false,
                showWalletCleanupSheet = false,
                showWalletInspectorSheet = true,
                xrayInputAddress = clean,
                walletXray = if (sameWallet) it.walletXray else null,
                inspectorInitialTab = 1,
            )
        }
        scanWalletXray(clean)
        loadWalletFlowMap(address = clean, network = "mainnet", force = false)
    }

    fun consumeInspectorInitialTab() {
        if (_uiState.value.inspectorInitialTab != 0) {
            _uiState.update { it.copy(inspectorInitialTab = 0) }
        }
    }

    fun openFullScreenWalletFlow(
        address: String,
        network: String = "mainnet",
        title: String? = null,
    ) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val net = if (network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
        HapticEngine.pulseTick(getApplication())
        val target = FullScreenGraphTarget.WalletFlow(address = clean, network = net, title = title)
        _uiState.update { s ->
            val next = s.fullScreenGraphStack.filterNot {
                it is FullScreenGraphTarget.WalletFlow && it.address.equals(clean, ignoreCase = true) && it.network == net
            } + target
            s.copy(fullScreenGraphStack = next.takeLast(6))
        }
        loadWalletFlowMap(address = clean, network = net, force = false)
    }

    fun openFullScreenTokenClusters(
        mint: String,
        symbol: String,
        name: String,
    ) {
        val clean = mint.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        HapticEngine.pulseTick(getApplication())
        val target = FullScreenGraphTarget.TokenClusters(mint = clean, symbol = symbol, name = name)
        _uiState.update { s ->
            val next = s.fullScreenGraphStack.filterNot {
                it is FullScreenGraphTarget.TokenClusters && it.mint.equals(clean, ignoreCase = true)
            } + target
            s.copy(fullScreenGraphStack = next.takeLast(6))
        }
        loadTokenClusterMap(mint = clean, force = false)
    }

    fun popFullScreenGraph() {
        _uiState.update { s ->
            if (s.fullScreenGraphStack.isEmpty()) s
            else s.copy(fullScreenGraphStack = s.fullScreenGraphStack.dropLast(1))
        }
    }

    /**
     * Live Arkham-style in-place node expansion: fetches 1-hop neighbors of [nodeAddress]
     * and merges brand-new nodes + cross-edges directly into the live graph for [rootAddress].
     */
    fun expandWalletFlowNode(
        rootAddress: String,
        nodeAddress: String,
        network: String = "mainnet",
    ) {
        val cleanRoot = rootAddress.trim()
        val cleanNode = nodeAddress.trim()
        if (!SolanaMath.isValidBase58Address(cleanRoot) || !SolanaMath.isValidBase58Address(cleanNode)) return
        val net = if (network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
        val rootKey = "$net:$cleanRoot"
        val expandKey = "$net:$cleanNode"
        if (expandKey in _uiState.value.expandingWalletFlowNodes) return

        viewModelScope.launch {
            _uiState.update { it.copy(expandingWalletFlowNodes = it.expandingWalletFlowNodes + expandKey) }
            runCatching {
                apiClient.fetchWalletFlowMap(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    address = cleanNode,
                    network = net,
                    depth = 1,
                )
            }.onSuccess { subMap ->
                var addedNodes = 0
                var addedEdges = 0
                _uiState.update { s ->
                    val existing = s.walletFlowMaps[rootKey] ?: return@update s.copy(
                        expandingWalletFlowNodes = s.expandingWalletFlowNodes - expandKey,
                    )
                    val parentHop = existing.nodes.firstOrNull { it.id == cleanNode }?.hop ?: 1
                    val nextHop = (parentHop + 1).coerceAtMost(4)
                    val mergedNodes = existing.nodes.toMutableList()
                    val nodeIds = mergedNodes.map { it.id }.toHashSet()
                    val mergedEdges = existing.edges.toMutableList()
                    val edgeKeys = mergedEdges.map { "${it.fromId}->${it.toId}" }.toHashSet()

                    val candidates = subMap.nodes
                        .filter { it.id != cleanNode && it.id != cleanRoot && it.entityType != BubbleEntityType.DEX }
                        .sortedByDescending { (if (it.isPrimaryFunder) 10f else 0f) + it.weight }
                        .take(6)

                    for (cand in candidates) {
                        if (cand.id !in nodeIds && mergedNodes.size < 46) {
                            mergedNodes += cand.copy(
                                hop = nextHop,
                                parentId = cleanNode,
                                weight = cand.weight.coerceIn(0.22f, 0.65f),
                                isPrimaryFunder = false,
                            )
                            nodeIds += cand.id
                            addedNodes++
                        }
                    }

                    for (edge in subMap.edges) {
                        if (edge.fromId in nodeIds && edge.toId in nodeIds) {
                            val ek = "${edge.fromId}->${edge.toId}"
                            if (ek !in edgeKeys) {
                                mergedEdges += edge.copy(hop = nextHop)
                                edgeKeys += ek
                                addedEdges++
                            }
                        }
                    }

                    val updated = existing.copy(
                        nodes = mergedNodes,
                        edges = mergedEdges,
                        depth = maxOf(existing.depth, nextHop),
                        hop2NodeCount = mergedNodes.count { it.hop >= 2 },
                        fetchedAtMs = System.currentTimeMillis(),
                    )
                    val nextMaps = LinkedHashMap(s.walletFlowMaps).apply { put(rootKey, updated) }
                    s.copy(
                        walletFlowMaps = nextMaps,
                        expandingWalletFlowNodes = s.expandingWalletFlowNodes - expandKey,
                    )
                }
                when {
                    addedNodes > 0 -> showSnackbar(
                        "Added $addedNodes more connected ${if (addedNodes == 1) "wallet" else "wallets"}",
                    )
                    addedEdges > 0 -> showSnackbar(
                        "Found $addedEdges more wallet ${if (addedEdges == 1) "connection" else "connections"}",
                    )
                    else -> showSnackbar("No earlier funding sources found for this wallet")
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { it.copy(expandingWalletFlowNodes = it.expandingWalletFlowNodes - expandKey) }
                showSnackbar("Could not trace deeper right now", isError = true)
            }
        }
    }

    fun loadWalletFlowMap(
        address: String,
        network: String = "mainnet",
        force: Boolean = false,
    ) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val net = if (network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
        val key = "$net:$clean"
        val cur = _uiState.value
        if (!force && cur.walletFlowMaps[key] != null) return
        if (key in cur.loadingWalletFlowKeys) return

        walletFlowJob?.cancel()
        walletFlowJob = viewModelScope.launch {
            _uiState.update { s ->
                s.copy(
                    loadingWalletFlowKeys = s.loadingWalletFlowKeys + key,
                    walletFlowErrors = s.walletFlowErrors - key,
                )
            }
            runCatching {
                apiClient.fetchWalletFlowMap(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    address = clean,
                    network = net,
                )
            }.onSuccess { map ->
                _uiState.update { s ->
                    val nextMaps = LinkedHashMap(s.walletFlowMaps).apply {
                        put(key, map)
                        while (size > 20) {
                            val oldest = keys.firstOrNull() ?: break
                            remove(oldest)
                        }
                    }
                    s.copy(
                        walletFlowMaps = nextMaps,
                        loadingWalletFlowKeys = s.loadingWalletFlowKeys - key,
                        walletFlowErrors = s.walletFlowErrors - key,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { s ->
                    s.copy(
                        loadingWalletFlowKeys = s.loadingWalletFlowKeys - key,
                        walletFlowErrors = s.walletFlowErrors + (key to sanitizeUserMessage(err.message ?: "Could not load wallet flow map")),
                    )
                }
            }
        }
    }

    fun loadTokenClusterMap(
        mint: String,
        force: Boolean = false,
    ) {
        val clean = mint.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val cur = _uiState.value
        if (!force && cur.tokenClusterMaps[clean] != null) return
        if (clean in cur.loadingTokenClusterMints) return

        tokenClusterJob?.cancel()
        tokenClusterJob = viewModelScope.launch {
            _uiState.update { s ->
                s.copy(
                    loadingTokenClusterMints = s.loadingTokenClusterMints + clean,
                    tokenClusterErrors = s.tokenClusterErrors - clean,
                )
            }
            runCatching {
                apiClient.fetchTokenClusterMap(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    tokenAddress = clean,
                )
            }.onSuccess { map ->
                _uiState.update { s ->
                    val nextMaps = LinkedHashMap(s.tokenClusterMaps).apply {
                        put(clean, map)
                        while (size > 16) {
                            val oldest = keys.firstOrNull() ?: break
                            remove(oldest)
                        }
                    }
                    s.copy(
                        tokenClusterMaps = nextMaps,
                        loadingTokenClusterMints = s.loadingTokenClusterMints - clean,
                        tokenClusterErrors = s.tokenClusterErrors - clean,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update { s ->
                    s.copy(
                        loadingTokenClusterMints = s.loadingTokenClusterMints - clean,
                        tokenClusterErrors = s.tokenClusterErrors + (clean to sanitizeUserMessage(err.message ?: "Could not analyze holder clusters")),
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

    private fun collectCandidateMainnetMints(): Set<String> {
        val state = _uiState.value
        val set = LinkedHashSet<String>()
        state.feedStates.values.forEach { tab ->
            tab.items.forEach { p -> if (p.tokenAddress.length in 32..44) set += p.tokenAddress }
            tab.stocks.forEach { s -> s.tokenAddress?.takeIf { it.length in 32..44 }?.let { set += it } }
        }
        state.watchlistMints.forEach { if (it.length in 32..44) set += it }
        recentlyBoughtMints.forEach { if (it.length in 32..44) set += it }
        state.exitPlans.forEach { if (it.tokenAddress.length in 32..44) set += it.tokenAddress }
        state.alerts.forEach { if (it.tokenAddress.length in 32..44) set += it.tokenAddress }
        state.ownWalletXray?.holdings?.forEach { if (it.mint.length in 32..44) set += it.mint }
        state.walletWatchEvents.forEach { if (it.targetMint.length in 32..44) set += it.targetMint }
        state.activeAuditMint?.takeIf { it.length in 32..44 }?.let { set += it }
        state.swapReceiveAsset.mint.takeIf { it.length in 32..44 }?.let { set += it }
        state.swapPayAsset.mint.takeIf { it.length in 32..44 }?.let { set += it }
        return set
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
                    localKnownMirrors = if (network == "devnet") store.loadDevnetMirrorMap() else emptyMap(),
                    candidateMainnetMints = if (network == "devnet") collectCandidateMainnetMints() else emptySet(),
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
                if (!loadMore) {
                    page.items.firstOrNull()?.signature?.let { topSig ->
                        lastObservedHeadSigKey = "$targetCluster:$clean:$topSig"
                    }
                    evaluateOwnWalletHistoryNotifications(
                        walletAddress = clean,
                        cluster = targetCluster,
                        items = page.items,
                    )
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

    /**
     * Evaluates fresh page-1 wallet history items against [OwnWalletGuardCursor] so incoming
     * transfers (`RECEIVE`) and unexpected external outflows (`SEND` signed outside VIGIL) fire
     * crisp Android notifications on BOTH Mainnet and Devnet without historical spam or duplicates.
     */
    private fun evaluateOwnWalletHistoryNotifications(
        walletAddress: String,
        cluster: String,
        items: List<WalletHistoryItem>,
    ) {
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val cursor = store.loadOwnWalletGuardCursor(walletAddress, cleanCluster)
        val sorted = items.sortedByDescending { it.blockTimeMs }
        val newest = sorted.firstOrNull()

        if (!cursor.baselineSeeded) {
            store.saveOwnWalletGuardCursor(
                OwnWalletGuardCursor(
                    address = walletAddress,
                    cluster = cleanCluster,
                    baselineSeeded = true,
                    lastNotifiedSignature = newest?.signature,
                    lastNotifiedBlockTimeMs = newest?.blockTimeMs?.takeIf { it > 0L }
                        ?: (System.currentTimeMillis() - 12_000L).coerceAtLeast(0L),
                ),
            )
            return
        }

        if (sorted.isEmpty()) return

        val knownLocalSigs = _uiState.value.activityReceipts
            .mapNotNull { it.signatureBase58.takeIf { s -> s.isNotBlank() } }
            .toHashSet()

        val unseen = ArrayList<WalletHistoryItem>(4)
        for (item in sorted) {
            if (item.signature == cursor.lastNotifiedSignature) break
            // Allow 6s Solana blockTime rounding slack when signature is genuinely unseen
            if (cursor.lastNotifiedBlockTimeMs > 0L &&
                item.blockTimeMs > 0L &&
                item.blockTimeMs < cursor.lastNotifiedBlockTimeMs - 6_000L
            ) {
                continue
            }
            if (item.status.equals("Failed", ignoreCase = true)) continue
            if (item.signature in knownLocalSigs || store.hasNotifiedTransfer(walletAddress, "LOCAL_TX", item.signature)) {
                continue
            }
            if (item.kind == WalletTxKind.RECEIVE || item.kind == WalletTxKind.SEND) {
                unseen += item
            }
            if (unseen.size >= 2) break
        }

        val clusterLabel = if (cleanCluster == "devnet") "Devnet" else "Mainnet"
        unseen.asReversed().forEach { item ->
            val absAmt = kotlin.math.abs(item.primaryDelta)
            if (absAmt <= 0.0) return@forEach
            val qty = PriceFormatter.formatTokenQty(absAmt)
            val peer = resolveAddressOrContactLabel(item.counterparty)
            val isIncoming = item.kind == WalletTxKind.RECEIVE
            val claimDir = if (isIncoming) "RECEIVE" else "OUTFLOW"
            if (store.tryClaimTransferNotification(walletAddress, claimDir, item.signature)) {
                val title = if (isIncoming) {
                    "Received +$qty ${item.primarySymbol}"
                } else {
                    "Wallet outflow: -$qty ${item.primarySymbol}"
                }
                val body = if (isIncoming) {
                    "From $peer on Solana $clusterLabel."
                } else {
                    "Sent to $peer on Solana $clusterLabel."
                }
                NotificationHelper.sendTransferNotification(
                    context = getApplication(),
                    id = ("$claimDir:${item.signature}").hashCode(),
                    title = title,
                    body = body,
                    isIncoming = isIncoming,
                    isError = !isIncoming,
                    explorerUrl = item.explorerUrl,
                )
                if (isIncoming) {
                    HapticEngine.pulseConfirm(getApplication())
                }
            }
        }

        if (newest != null) {
            val nextTs = maxOf(
                cursor.lastNotifiedBlockTimeMs,
                newest.blockTimeMs.takeIf { it > 0L } ?: cursor.lastNotifiedBlockTimeMs,
            )
            store.saveOwnWalletGuardCursor(
                OwnWalletGuardCursor(
                    address = walletAddress,
                    cluster = cleanCluster,
                    baselineSeeded = true,
                    lastNotifiedSignature = newest.signature,
                    lastNotifiedBlockTimeMs = nextTs,
                ),
            )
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

    fun connectWallet(host: ComponentActivity) = viewModelScope.launch {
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
                bootstrapConnectedWallet(connectedAddr, _uiState.value.solanaCluster)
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
        lastBootstrappedWalletKey = null
        lastLimitOrdersFetchedMs = 0L
        pendingAuthorizedAction = null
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
                selectedDustAccountAddresses = emptySet(),
                safeHavenSelectedMints = emptySet(),
                safeHavenQuotes = emptyMap(),
                confirmReclaimRent = false,
                confirmRevokeApproval = null,
                confirmRevokeAllApprovals = false,
                activeLimitOrders = emptyList(),
                limitOrdersHistory = emptyList(),
                isLoadingLimitOrders = false,
                limitOrdersError = null,
                sendFirewallReport = null,
                isCheckingSendFirewall = false,
                sendFirewallAckAddress = null,
                sendTransferReceipt = null,
                activePayDraft = null,
                swapReceipt = null,
                lastReceivedPaymentNotice = null,
                pendingTxAuthSummary = null,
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
        if (_uiState.value.splitBillSessions.any {
                it.hostWalletAddress == clean && it.cluster == targetCluster && !it.isFullySettled
            }
        ) {
            checkSplitBillPaymentsNow()
        }
        walletStateJob?.cancel()
        walletStateJob = viewModelScope.launch {
            _uiState.update { it.copy(isCheckingSgt = true) }
            val rpcUrl = if (targetCluster == "mainnet") {
                SolanaRpcClient.MAINNET_RPC
            } else {
                SolanaRpcClient.DEVNET_RPC
            }
            val solBal = runCatching { rpcClient.getSolBalance(clean, rpcUrl) }.getOrNull()
            // Prefer carrier-proof Worker SGT verifier (works even when mobile ISPs block/429 api.mainnet-beta.solana.com),
            // falling back to direct on-chain Token-2022 RPC inspection if proxy is unreachable.
            val sgtCheck = apiClient.fetchWalletSgt(_uiState.value.proxyUrl, clean)
                ?: rpcClient.checkOnChainSgt(clean, SolanaRpcClient.MAINNET_RPC)
            val skrDomain = runCatching {
                apiClient.resolveSkrReverse(_uiState.value.proxyUrl, clean)
            }.getOrNull()
            if (_uiState.value.walletAddress != clean || _uiState.value.solanaCluster != targetCluster) {
                return@launch
            }
            _uiState.update { state ->
                val sameAddr = state.sgt.address == clean
                val hasSgt = sgtCheck?.first ?: if (sameAddr) state.sgt.hasOnChainSgt else false
                val sgtMint = sgtCheck?.second ?: if (sameAddr) state.sgt.sgtMint else null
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

    // ---- Native Android Home Widget Pinning with Confirmation Callback ----

    fun requestPinHomeWidget(): Boolean {
        val ctx = getApplication<Application>()
        val mgr = AppWidgetManager.getInstance(ctx)
        val provider = ComponentName(ctx, VigilHomeWidgetProvider::class.java)
        HapticEngine.pulseTick(ctx)
        if (mgr.isRequestPinAppWidgetSupported) {
            val callbackIntent = Intent(ctx, VigilWidgetActionReceiver::class.java).apply {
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
        if (clean == 0 && _uiState.value.watchedWallets.isNotEmpty()) {
            if (System.currentTimeMillis() - lastWalletWatchFetchedMs > 25_000L) {
                refreshWalletWatchFeed(showSpinner = _uiState.value.walletWatchEvents.isEmpty(), notifyNew = false)
            }
            if (System.currentTimeMillis() - lastWatchedPortfoliosFetchedMs > 45_000L ||
                _uiState.value.watchedWalletPortfolios.size < _uiState.value.watchedWallets.size
            ) {
                refreshWatchedWalletPortfolios(force = false)
            }
        }
    }

    /**
     * Automatically keeps Exit Plans strictly synchronized with the connected wallet's live holdings.
     * Whenever a guarded token is sold or transferred out (balance hits 0), its stale Exit Plan is removed
     * so users never see ghost exit plans for tokens they no longer hold.
     */
    private fun reconcileExitPlansWithWallet(xray: WalletXrayResult) {
        val currentPlans = _uiState.value.exitPlans
        if (currentPlans.isEmpty()) return
        val scannedCluster = if (xray.network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
        val heldMintsLower = xray.holdings
            .asSequence()
            .filter { !it.isNativeSol && it.balance > 0.0 }
            .map { it.mint.lowercase(Locale.US) }
            .toSet()
        // Once a recently bought mint is confirmed on-chain in holdings, clear the temporary grace entry
        recentlyBoughtMints.removeAll { it.lowercase(Locale.US) in heldMintsLower }
        val keptPlans = currentPlans.filter { plan ->
            // Never wipe plans that belong to a different Solana cluster or a different wallet address
            if (!plan.cluster.equals(scannedCluster, ignoreCase = true)) return@filter true
            if (plan.walletAddress.isNotBlank() && !plan.walletAddress.equals(xray.address, ignoreCase = false)) {
                return@filter true
            }
            val lower = plan.tokenAddress.lowercase(Locale.US)
            lower in heldMintsLower || recentlyBoughtMints.any { it.equals(plan.tokenAddress, ignoreCase = true) }
        }
        if (keptPlans.size != currentPlans.size) {
            store.saveExitPlans(keptPlans)
            _uiState.update { it.copy(exitPlans = keptPlans) }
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
        referencePriceUsd: Double,
        baselineLiquidityUsd: Double,
        takeProfitPriceUsd: Double?,
        takeProfitSellPct: Int,
        stopLossPriceUsd: Double?,
        rugLiquidityDropPct: Double?,
    ) {
        val activeWallet = _uiState.value.walletAddress?.trim().orEmpty()
        if (activeWallet.isEmpty()) {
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
        val activeCluster = _uiState.value.solanaCluster
        val existingByMint = if (editId == null) {
            current.firstOrNull {
                it.tokenAddress.equals(cleanMint, ignoreCase = true) &&
                    it.cluster.equals(activeCluster, ignoreCase = true) &&
                    (it.walletAddress.isBlank() || it.walletAddress.equals(activeWallet, ignoreCase = false))
            }
        } else null
        val targetId = editId ?: existingByMint?.id ?: "exit_${System.currentTimeMillis()}"
        val liveP = livePrices.value[cleanMint]?.priceUsd?.takeIf { it > 0.0 }
            ?: findKnownPriceForMint(cleanMint)?.takeIf { it > 0.0 }
            ?: referencePriceUsd
        val refPrice = liveP.takeIf { it > 0.0 } ?: referencePriceUsd
        val validTpPrice = takeProfitPriceUsd?.takeIf { it.isFinite() && it > 0.0 }
        val validSlPrice = stopLossPriceUsd?.takeIf { it.isFinite() && it > 0.0 }
        val derivedTpPct = if (validTpPrice != null && refPrice > 0.0 && validTpPrice > refPrice) {
            ((validTpPrice - refPrice) / refPrice) * 100.0
        } else null
        val derivedSlPct = if (validSlPrice != null && refPrice > 0.0 && validSlPrice < refPrice) {
            ((validSlPrice - refPrice) / refPrice) * 100.0
        } else null
        val plan = ExitPlan(
            id = targetId,
            tokenAddress = cleanMint,
            symbol = cleanSymbol,
            name = name.ifBlank { cleanSymbol },
            imageUrl = imageUrl,
            entryPriceUsd = refPrice,
            baselineLiquidityUsd = baselineLiquidityUsd,
            takeProfitPriceUsd = validTpPrice,
            takeProfitPct = derivedTpPct,
            takeProfitSellPct = takeProfitSellPct.coerceIn(10, 100),
            stopLossPriceUsd = validSlPrice,
            stopLossPct = derivedSlPct,
            rugLiquidityDropPct = rugLiquidityDropPct?.takeIf { it > 0.0 },
            active = true,
            triggeredKind = null,
            triggeredReason = null,
            triggeredSellPct = null,
            triggeredAtMs = null,
            lastObservedPriceUsd = liveP,
            lastObservedLiquidityUsd = baselineLiquidityUsd,
            createdAtMs = System.currentTimeMillis(),
            cluster = activeCluster,
            walletAddress = activeWallet,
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

            val initialList = _uiState.value.watchedWallets
            val targetExisting = editId?.let { id -> initialList.firstOrNull { it.id == id } }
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
                    } else if (targetExisting != null &&
                        targetExisting.skrDomain.equals(parsed.domain, ignoreCase = true) &&
                        SolanaMath.isValidBase58Address(targetExisting.address)
                    ) {
                        resolvedAddr = targetExisting.address
                        resolvedSkr = targetExisting.skrDomain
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
                        } else if (targetExisting != null &&
                            targetExisting.skrDomain.equals(cleanInput, ignoreCase = true) &&
                            SolanaMath.isValidBase58Address(targetExisting.address)
                        ) {
                            resolvedAddr = targetExisting.address
                            resolvedSkr = targetExisting.skrDomain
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

            val addressChanged = targetExisting != null && !targetExisting.address.equals(finalAddr, ignoreCase = false)
            val saved = WatchedWallet(
                id = targetExisting?.id ?: "watch_${System.currentTimeMillis()}",
                address = finalAddr,
                label = smartDefaultLabel,
                skrDomain = if (addressChanged) resolvedSkr else (resolvedSkr ?: targetExisting?.skrDomain),
                mode = mode,
                minUsd = minUsd.coerceAtLeast(0.0),
                isOwnWallet = false,
                active = targetExisting?.active ?: true,
                notifyEnabled = notifyEnabled ?: targetExisting?.notifyEnabled ?: false,
                baselineSeeded = if (addressChanged) false else (targetExisting?.baselineSeeded ?: false),
                lastNotifiedSignature = if (addressChanged) null else targetExisting?.lastNotifiedSignature,
                lastNotifiedBlockTimeMs = if (addressChanged) 0L else (targetExisting?.lastNotifiedBlockTimeMs ?: 0L),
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
                watchedWalletPortfolios = it.watchedWalletPortfolios.filterKeys { addr ->
                    !addr.equals(target.address, ignoreCase = true)
                },
                activeWatchedWalletDetailAddress = it.activeWatchedWalletDetailAddress?.takeUnless { addr ->
                    addr.equals(target.address, ignoreCase = true)
                },
                confirmDeleteWatchedWallet = null,
                selectedWatchFilterAddress = it.selectedWatchFilterAddress?.takeUnless { sel ->
                    sel.equals(target.address, ignoreCase = true)
                },
            )
        }
        if (_uiState.value.activeWatchedWalletDetailAddress == null) {
            popSubScreenOf(VigilSubScreen.WATCHED_WALLET_DETAIL)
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

    fun refreshWatchedWalletPortfolios(force: Boolean = false) {
        val wallets = _uiState.value.watchedWallets
        if (wallets.isEmpty()) {
            _uiState.update {
                it.copy(
                    watchedWalletPortfolios = emptyMap(),
                    loadingWatchedPortfolios = emptySet(),
                    watchedPortfolioErrors = emptyMap(),
                )
            }
            return
        }
        val existing = _uiState.value.watchedWalletPortfolios
        val toScan = wallets
            .filter { w -> force || !existing.containsKey(w.address) }
            .take(15)
        if (toScan.isEmpty()) return

        watchedPortfoliosJob?.cancel()
        watchedPortfoliosJob = viewModelScope.launch {
            val proxyUrl = _uiState.value.proxyUrl
            val targetAddresses = toScan.map { w -> w.address }.toSet()
            _uiState.update {
                it.copy(
                    loadingWatchedPortfolios = it.loadingWatchedPortfolios + targetAddresses,
                    watchedPortfolioErrors = it.watchedPortfolioErrors - targetAddresses,
                )
            }
            try {
                coroutineScope {
                    toScan.map { wallet ->
                        async {
                            var res = runCatching {
                                apiClient.scanWalletXray(
                                    proxyBaseUrl = proxyUrl,
                                    address = wallet.address,
                                    network = "mainnet",
                                )
                            }.getOrNull()
                            if (res == null) {
                                delay(900L)
                                res = runCatching {
                                    apiClient.scanWalletXray(
                                        proxyBaseUrl = proxyUrl,
                                        address = wallet.address,
                                        network = "mainnet",
                                    )
                                }.getOrNull()
                            }
                            _uiState.update { st ->
                                val nextMap = if (res != null) {
                                    st.watchedWalletPortfolios + (wallet.address to res)
                                } else {
                                    st.watchedWalletPortfolios
                                }
                                val nextErrs = if (res != null) {
                                    st.watchedPortfolioErrors - wallet.address
                                } else {
                                    st.watchedPortfolioErrors + (wallet.address to "Could not reach Solana right now. Pull down to refresh.")
                                }
                                st.copy(
                                    watchedWalletPortfolios = nextMap,
                                    loadingWatchedPortfolios = st.loadingWatchedPortfolios - wallet.address,
                                    watchedPortfolioErrors = nextErrs,
                                )
                            }
                        }
                    }.forEach { it.await() }
                }
                lastWatchedPortfoliosFetchedMs = System.currentTimeMillis()
            } finally {
                _uiState.update { it.copy(loadingWatchedPortfolios = it.loadingWatchedPortfolios - targetAddresses) }
            }
        }
    }

    fun openWatchedWalletDetail(wallet: WatchedWallet) {
        HapticEngine.pulseTick(getApplication())
        val isSame = _uiState.value.activeWatchedWalletDetailAddress.equals(wallet.address, ignoreCase = true)
        _uiState.update {
            it.copy(
                activeWatchedWalletDetailAddress = wallet.address,
                watchedDetailHistory = if (isSame) it.watchedDetailHistory else emptyList(),
                watchedDetailHistoryNextBefore = if (isSame) it.watchedDetailHistoryNextBefore else null,
                watchedDetailHistoryHasMore = if (isSame) it.watchedDetailHistoryHasMore else false,
                watchedDetailHistoryError = null,
            )
        }
        pushSubScreen(VigilSubScreen.WATCHED_WALLET_DETAIL)
        refreshSingleWatchedPortfolio(wallet.address)
        loadWatchedDetailHistory(address = wallet.address, loadMore = false)
    }

    fun refreshSingleWatchedPortfolio(address: String) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        if (clean in _uiState.value.loadingWatchedPortfolios) return
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    loadingWatchedPortfolios = it.loadingWatchedPortfolios + clean,
                    watchedPortfolioErrors = it.watchedPortfolioErrors - clean,
                )
            }
            try {
                var res = runCatching {
                    apiClient.scanWalletXray(
                        proxyBaseUrl = _uiState.value.proxyUrl,
                        address = clean,
                        network = "mainnet",
                    )
                }.getOrNull()
                if (res == null) {
                    delay(900L)
                    res = runCatching {
                        apiClient.scanWalletXray(
                            proxyBaseUrl = _uiState.value.proxyUrl,
                            address = clean,
                            network = "mainnet",
                        )
                    }.getOrNull()
                }
                _uiState.update { st ->
                    st.copy(
                        watchedWalletPortfolios = if (res != null) st.watchedWalletPortfolios + (clean to res) else st.watchedWalletPortfolios,
                        loadingWatchedPortfolios = st.loadingWatchedPortfolios - clean,
                        watchedPortfolioErrors = if (res != null) {
                            st.watchedPortfolioErrors - clean
                        } else {
                            st.watchedPortfolioErrors + (clean to "Could not reach Solana right now. Pull down to refresh.")
                        },
                    )
                }
            } finally {
                _uiState.update { it.copy(loadingWatchedPortfolios = it.loadingWatchedPortfolios - clean) }
            }
        }
    }

    fun loadWatchedDetailHistory(
        address: String = _uiState.value.activeWatchedWalletDetailAddress.orEmpty(),
        loadMore: Boolean = false,
    ) {
        val clean = address.trim()
        if (!SolanaMath.isValidBase58Address(clean)) return
        val before = if (loadMore) _uiState.value.watchedDetailHistoryNextBefore else null
        if (loadMore && (before.isNullOrBlank() || _uiState.value.isLoadingMoreWatchedDetailHistory)) return

        if (!loadMore) watchedDetailHistoryJob?.cancel()
        watchedDetailHistoryJob = viewModelScope.launch {
            _uiState.update {
                if (loadMore) {
                    it.copy(isLoadingMoreWatchedDetailHistory = true, watchedDetailHistoryError = null)
                } else {
                    it.copy(isLoadingWatchedDetailHistory = true, watchedDetailHistoryError = null)
                }
            }
            runCatching {
                fetchMergedArchivalHistoryPage(
                    address = clean,
                    network = "mainnet",
                    limit = 25,
                    before = before,
                )
            }.onSuccess { page ->
                if (!_uiState.value.activeWatchedWalletDetailAddress.equals(clean, ignoreCase = true)) {
                    return@onSuccess
                }
                _uiState.update { st ->
                    val merged = if (loadMore) {
                        val existingSigs = st.watchedDetailHistory.map { it.signature }.toHashSet()
                        st.watchedDetailHistory + page.items.filterNot { it.signature in existingSigs }
                    } else {
                        page.items
                    }
                    st.copy(
                        watchedDetailHistory = merged,
                        watchedDetailHistoryNextBefore = page.nextBefore,
                        watchedDetailHistoryHasMore = page.hasMore,
                        isLoadingWatchedDetailHistory = false,
                        isLoadingMoreWatchedDetailHistory = false,
                        watchedDetailHistoryError = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (!_uiState.value.activeWatchedWalletDetailAddress.equals(clean, ignoreCase = true)) {
                    return@onFailure
                }
                _uiState.update {
                    it.copy(
                        isLoadingWatchedDetailHistory = false,
                        isLoadingMoreWatchedDetailHistory = false,
                        watchedDetailHistoryError = "Could not load transactions right now",
                    )
                }
            }
        }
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
                    watchedWalletPortfolios = emptyMap(),
                    loadingWatchedPortfolios = emptySet(),
                    isLoadingWalletWatch = false,
                    walletWatchError = null,
                )
            }
            return
        }
        // Portfolios load on-demand when the user selects a specific wallet (scales cleanly to 100+ wallets
        // without spamming bulk portfolio scans). Still refresh background watch events for push alerts.
        walletWatchJob?.cancel()
        walletWatchJob = viewModelScope.launch {
            if (showSpinner) {
                _uiState.update { it.copy(isLoadingWalletWatch = true, walletWatchError = null) }
            }
            val res = runCatching {
                apiClient.fetchWalletWatchFeed(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    wallets = wallets,
                    network = "mainnet",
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
            val stateNow = _uiState.value
            val activeAlerts = stateNow.alerts.filter { it.active }
            val activeWallet = stateNow.walletAddress.orEmpty()
            val activePlans = stateNow.exitPlans.filter { plan ->
                plan.active && !plan.isTriggered &&
                    plan.cluster.equals(stateNow.solanaCluster, ignoreCase = true) &&
                    (plan.walletAddress.isBlank() || activeWallet.isBlank() || plan.walletAddress.equals(activeWallet, ignoreCase = false))
            }
            val activeWatches = stateNow.watchedWallets
            // Always refresh own wallet holdings on pull-to-refresh so Exit Plans stay live
            stateNow.walletAddress?.let { addr -> scanOwnWalletProtection(addr) }
            if (activeWatches.isNotEmpty()) {
                refreshWatchedWalletPortfolios(force = true)
            }
            if (activeAlerts.isEmpty() && activePlans.isEmpty() && activeWatches.isEmpty()) {
                _uiState.update { it.copy(isCheckingAlertsNow = false) }
                return@launch
            }
            var hitWatches = 0
            if (activeWatches.isNotEmpty()) {
                runCatching {
                    apiClient.fetchWalletWatchFeed(
                        proxyBaseUrl = _uiState.value.proxyUrl,
                        wallets = activeWatches,
                        network = "mainnet",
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
                    outcome.notifications.forEach { n ->
                        if (store.tryClaimTransferNotification(n.walletAddress, "WATCH", n.signature)) {
                            hitWatches++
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
                it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true)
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
        persistOnlyOnTrigger: Boolean = false,
    ): Int {
        val state = _uiState.value
        val current = state.exitPlans
        if (current.isEmpty()) return 0
        val activeCluster = state.solanaCluster
        val activeWallet = state.walletAddress.orEmpty()
        var triggeredCount = 0
        val ticks = livePrices.value
        val updated = current.map { plan ->
            if (!plan.active || plan.isTriggered) return@map plan
            if (!plan.cluster.equals(activeCluster, ignoreCase = true)) return@map plan
            if (plan.walletAddress.isNotBlank() && activeWallet.isNotBlank() &&
                !plan.walletAddress.equals(activeWallet, ignoreCase = false)
            ) {
                return@map plan
            }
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
        if (persistOnlyOnTrigger && triggeredCount == 0) {
            return 0
        }
        if (updated != current) {
            store.saveExitPlans(updated)
            _uiState.update { it.copy(exitPlans = updated) }
        }
        return triggeredCount
    }

    // ---- Phase N: 1-Tap Safe-Haven Multi-Token Sweep (MWA Batch), Live SOL Liquid Staking & Link Firewall ----

    fun swappableSafeHavenHoldings(target: SafeHavenTarget = _uiState.value.safeHavenTarget): List<com.vigilseeker.app.data.WalletHoldingXray> {
        return _uiState.value.ownWalletXray?.holdings
            .orEmpty()
            .filter { h ->
                !h.isNativeSol &&
                    !h.mint.equals(SOL_MINT, ignoreCase = true) &&
                    !h.mint.equals(target.mint, ignoreCase = true) &&
                    h.balance > 0.0 &&
                    h.valueUsd >= 0.20
            }
            .sortedByDescending { it.valueUsd }
    }

    fun openSafeHavenSweep(defaultTarget: SafeHavenTarget = SafeHavenTarget.USDC) {
        val state = _uiState.value
        if (state.walletAddress == null) {
            showSnackbar("Connect your wallet first", isError = true)
            return
        }
        HapticEngine.pulseTick(getApplication())
        val candidates = swappableSafeHavenHoldings(defaultTarget)
        // Pre-select volatile non-stable tokens (up to 4) for quick evacuation
        val preselected = candidates
            .filter { it.mint !in SAFE_SETTLEMENT_MINTS }
            .ifEmpty { candidates }
            .take(4)
            .map { it.mint }
            .toSet()
        _uiState.update {
            it.copy(
                safeHavenTarget = defaultTarget,
                safeHavenSelectedMints = preselected,
                safeHavenQuotes = emptyMap(),
                safeHavenProgressLabel = null,
            )
        }
        pushSubScreen(VigilSubScreen.SAFE_HAVEN_SWEEP)
        refreshSafeHavenQuotes()
    }

    fun setSafeHavenTarget(target: SafeHavenTarget) {
        if (_uiState.value.safeHavenTarget == target) return
        HapticEngine.pulseTick(getApplication())
        val candidates = swappableSafeHavenHoldings(target)
        val validMints = candidates.map { it.mint }.toSet()
        val kept = _uiState.value.safeHavenSelectedMints.intersect(validMints)
        val nextSelected = kept.ifEmpty {
            candidates.filter { it.mint !in SAFE_SETTLEMENT_MINTS }.ifEmpty { candidates }.take(4).map { it.mint }.toSet()
        }
        _uiState.update {
            it.copy(
                safeHavenTarget = target,
                safeHavenSelectedMints = nextSelected,
                safeHavenQuotes = emptyMap(),
            )
        }
        refreshSafeHavenQuotes()
    }

    fun toggleSafeHavenMint(mint: String) {
        val cur = _uiState.value.safeHavenSelectedMints
        HapticEngine.pulseTick(getApplication())
        if (mint in cur) {
            _uiState.update { it.copy(safeHavenSelectedMints = cur - mint) }
        } else {
            if (cur.size >= 4) {
                showSnackbar("Up to 4 tokens can be swept in one batch signature")
                return
            }
            _uiState.update { it.copy(safeHavenSelectedMints = cur + mint) }
        }
        refreshSafeHavenQuotes()
    }

    fun refreshSafeHavenQuotes() {
        safeHavenQuoteJob?.cancel()
        val state = _uiState.value
        val target = state.safeHavenTarget
        val selectedHoldings = swappableSafeHavenHoldings(target)
            .filter { it.mint in state.safeHavenSelectedMints }
            .take(4)
        if (selectedHoldings.isEmpty()) {
            _uiState.update { it.copy(safeHavenQuotes = emptyMap(), isLoadingSafeHavenQuotes = false) }
            return
        }
        val cluster = state.solanaCluster
        val slippage = state.swapSlippageBps
        safeHavenQuoteJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingSafeHavenQuotes = true) }
            val results = coroutineScope {
                selectedHoldings.map { h ->
                    async {
                        val dec = h.decimals
                            ?: KNOWN_TOKEN_DECIMALS[h.mint]
                            ?: rpcClient.fetchMintDecimals(h.mint, SolanaRpcClient.MAINNET_RPC)
                            ?: 6
                        val rawIn = SolanaMath.uiToRawUnits(
                            BigDecimal.valueOf(h.balance).setScale(minOf(dec, 6), RoundingMode.DOWN),
                            dec,
                        ).toString()
                        if (rawIn == "0") {
                            return@async h.mint to SafeHavenQuoteItem(
                                mint = h.mint,
                                symbol = h.symbol,
                                name = h.name,
                                imageUrl = h.imageUrl,
                                decimals = dec,
                                heldBalance = h.balance,
                                heldValueUsd = h.valueUsd,
                                error = "Balance too small to route",
                            )
                        }
                        runCatching {
                            apiClient.fetchJupiterQuoteRaw(
                                proxyBaseUrl = state.proxyUrl,
                                inputMint = h.mint,
                                outputMint = target.mint,
                                rawAmount = rawIn,
                                slippageBps = slippage,
                                cluster = cluster,
                            )
                        }.fold(
                            onSuccess = { q ->
                                val outUi = if (target == SafeHavenTarget.SOL) {
                                    SolanaMath.lamportsToSol(q.outAmountRaw.toLongOrNull() ?: 0L).toDouble()
                                } else {
                                    SolanaMath.rawUnitsToUi(q.outAmountRaw, target.decimals).toDouble()
                                }
                                h.mint to SafeHavenQuoteItem(
                                    mint = h.mint,
                                    symbol = h.symbol,
                                    name = h.name,
                                    imageUrl = h.imageUrl,
                                    decimals = dec,
                                    heldBalance = h.balance,
                                    heldValueUsd = h.valueUsd,
                                    quote = q,
                                    estimatedOutUi = outUi,
                                )
                            },
                            onFailure = {
                                h.mint to SafeHavenQuoteItem(
                                    mint = h.mint,
                                    symbol = h.symbol,
                                    name = h.name,
                                    imageUrl = h.imageUrl,
                                    decimals = dec,
                                    heldBalance = h.balance,
                                    heldValueUsd = h.valueUsd,
                                    error = "No liquid route",
                                )
                            },
                        )
                    }
                }.map { it.await() }.toMap()
            }
            _uiState.update {
                it.copy(
                    safeHavenQuotes = results,
                    isLoadingSafeHavenQuotes = false,
                )
            }
        }
    }

    fun requestExecuteSafeHavenSweep(host: ComponentActivity) {
        val state = _uiState.value
        if (state.txInFlight) return
        val wallet = state.walletAddress
        if (wallet == null) {
            connectWallet(host)
            return
        }
        val actionable = state.safeHavenSelectedMints
            .mapNotNull { state.safeHavenQuotes[it] }
            .filter { it.quote != null && it.estimatedOutUi > 0.0 }
            .take(4)
        if (actionable.isEmpty()) {
            showSnackbar("Wait for live quotes or select routable tokens", isError = true)
            return
        }
        val nowMs = System.currentTimeMillis()
        if (actionable.any { (nowMs - (it.quote?.fetchedAtMs ?: 0L)) > QUOTE_STALE_MS }) {
            showSnackbar("Quotes expired, refreshing now")
            refreshSafeHavenQuotes()
            return
        }
        val solBal = state.solBalanceCluster ?: 0.0
        if (solBal < 0.00005) {
            showSnackbar("Need at least 0.00005 SOL for batch network fees", isError = true)
            return
        }
        val target = state.safeHavenTarget
        val totalOut = actionable.sumOf { it.estimatedOutUi }
        val summary = "Sweep ${actionable.size} ${if (actionable.size == 1) "token" else "tokens"} to ~${PriceFormatter.formatTokenQty(totalOut)} ${target.symbol}"
        gateTransaction(summary, host) { liveHost ->
            if (liveHost != null) executeSafeHavenSweepInternal(liveHost, actionable, target)
        }
    }

    private fun executeSafeHavenSweepInternal(
        host: ComponentActivity,
        items: List<SafeHavenQuoteItem>,
        target: SafeHavenTarget,
    ) {
        activeTxJob = viewModelScope.launch {
            val state = _uiState.value
            if (state.txInFlight) return@launch
            val wallet = state.walletAddress ?: return@launch
            val isMainnet = state.solanaCluster == "mainnet"
            _uiState.update {
                it.copy(
                    txInFlight = true,
                    isWalletBusy = true,
                    safeHavenProgressLabel = "Building ${items.size} swap ${if (items.size == 1) "transaction" else "transactions"}...",
                )
            }
            try {
                val builtPairs = coroutineScope {
                    items.map { item ->
                        async {
                            val q = item.quote ?: error("Missing quote for ${item.symbol}")
                            val built = apiClient.buildJupiterSwapTx(
                                proxyBaseUrl = state.proxyUrl,
                                rawQuoteJson = q.rawQuoteJson,
                                userPublicKey = wallet,
                                cluster = state.solanaCluster,
                            )
                            if (!isMainnet && !built.devnetMint.isNullOrBlank() && !built.mainnetMint.isNullOrBlank()) {
                                store.rememberDevnetMirror(built.devnetMint, built.mainnetMint)
                            }
                            item to Base64.decode(built.swapTransactionBase64, Base64.DEFAULT)
                        }
                    }.map { it.await() }
                }

                _uiState.update { it.copy(safeHavenProgressLabel = "Approve batch in your wallet...") }
                val sigResults = signAndSendBatchPartialWithAuthRecovery(host, builtPairs.map { it.second })
                val succeeded = ArrayList<Pair<SafeHavenQuoteItem, ByteArray>>(sigResults.size)
                var failedCount = 0
                sigResults.forEachIndexed { idx, res ->
                    val item = builtPairs.getOrNull(idx)?.first ?: return@forEachIndexed
                    val sig = res.getOrNull()
                    if (sig != null) {
                        succeeded += item to sig
                    } else {
                        failedCount++
                    }
                }
                if (succeeded.isEmpty()) {
                    val firstErr = sigResults.firstOrNull { it.isFailure }?.exceptionOrNull()
                    showSnackbar(
                        sanitizeUserMessage(firstErr?.message ?: "Batch sweep could not complete"),
                        isError = true,
                    )
                    return@launch
                }
                HapticEngine.pulseConfirm(getApplication())

                val clusterParam = if (isMainnet) "" else "?cluster=devnet"
                val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
                val receiptIds = ArrayList<Pair<String, String>>(succeeded.size)

                succeeded.forEachIndexed { idx, (item, sigBytes) ->
                    val sigBase58 = Base58.encodeToString(sigBytes)
                    store.tryClaimTransferNotification(wallet, "LOCAL_TX", sigBase58)
                    lastObservedHeadSigKey = "${state.solanaCluster}:$wallet:$sigBase58"
                    val actId = "sweep_${System.currentTimeMillis()}_$idx"
                    receiptIds += actId to sigBase58
                    prependActivityReceipt(
                        ActivityReceipt(
                            id = actId,
                            type = "SWAP",
                            title = "Swept ${item.symbol} to ${target.symbol}",
                            subtitle = "Safe-Haven Batch Sweep",
                            amountSummary = "${PriceFormatter.formatTokenQty(item.heldBalance)} ${item.symbol} to ~${PriceFormatter.formatTokenQty(item.estimatedOutUi)} ${target.symbol}",
                            feeSummary = "~0.000005 SOL",
                            signatureBase58 = sigBase58,
                            explorerUrl = "https://solscan.io/tx/$sigBase58$clusterParam",
                            cluster = state.solanaCluster,
                            status = "Submitted",
                            timestampMs = System.currentTimeMillis(),
                            walletAddress = wallet,
                        ),
                    )
                }

                _uiState.update {
                    it.copy(
                        txInFlight = false,
                        isWalletBusy = false,
                        safeHavenProgressLabel = null,
                        safeHavenSelectedMints = emptySet(),
                        safeHavenQuotes = emptyMap(),
                    )
                }
                popSubScreen()
                val totalEst = succeeded.sumOf { it.first.estimatedOutUi }
                if (failedCount > 0) {
                    showSnackbar(
                        "Swept ${succeeded.size} of ${builtPairs.size} tokens ($failedCount failed to broadcast)",
                        isError = true,
                    )
                } else {
                    showSnackbar("Swept ${succeeded.size} ${if (succeeded.size == 1) "token" else "tokens"} to ~${PriceFormatter.formatTokenQty(totalEst)} ${target.symbol}")
                }

                coroutineScope {
                    receiptIds.map { (actId, sig) ->
                        async {
                            val conf = rpcClient.pollSignatureConfirmation(sig, rpcUrl, timeoutMs = 28_000L)
                            val finalStatus = when (conf) {
                                SolanaRpcClient.TxConfirmation.CONFIRMED -> "Confirmed"
                                SolanaRpcClient.TxConfirmation.FAILED -> "Failed on-chain"
                                SolanaRpcClient.TxConfirmation.SUBMITTED_PENDING -> "Submitted"
                            }
                            updateActivityReceiptStatus(actId, finalStatus)
                        }
                    }.forEach { it.await() }
                }
                refreshWalletState(wallet)
                scanOwnWalletProtection(wallet)
                scanOwnWalletCleanup(wallet)
            } catch (e: CancellationException) {
                throw e
            } catch (e: SeekerConnectException) {
                handleSeekerException(e, isTransaction = true)
            } catch (e: Exception) {
                showSnackbar(
                    sanitizeUserMessage(e.message ?: "Batch sweep could not complete"),
                    isError = true,
                )
            } finally {
                _uiState.update { it.copy(txInFlight = false, isWalletBusy = false, safeHavenProgressLabel = null) }
            }
        }
    }

    // ---- Live SOL Liquid Staking ("Earn") ----

    fun openSolEarnScreen() {
        HapticEngine.pulseTick(getApplication())
        pushSubScreen(VigilSubScreen.SOL_EARN)
        if (_uiState.value.lstEarnBundle == null && !_uiState.value.isLoadingLstEarn) {
            loadLstEarnOptions()
        }
    }

    fun loadLstEarnOptions() {
        lstEarnJob?.cancel()
        lstEarnJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingLstEarn = true, lstEarnError = null) }
            runCatching {
                apiClient.fetchLstEarnOptions(_uiState.value.proxyUrl)
            }.onSuccess { bundle ->
                _uiState.update {
                    it.copy(
                        lstEarnBundle = bundle,
                        isLoadingLstEarn = false,
                        lstEarnError = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isLoadingLstEarn = false,
                        lstEarnError = "Could not load live staking yields right now",
                    )
                }
            }
        }
    }

    fun stakeSolIntoLst(option: LstEarnOption, solAmountStr: String? = null) {
        HapticEngine.pulseTick(getApplication())
        val paySol = resolveSwapAsset(SOL_MINT)
        val receiveLst = SwapTokenAsset(
            mint = option.mint,
            symbol = option.symbol,
            name = option.name,
            decimals = 9,
            imageUrl = option.imageUrl,
            priceUsd = option.priceUsd,
            riskLevel = RiskLevel.LOW,
            isVerified = true,
        )
        val amt = solAmountStr?.takeIf { SolanaMath.parsePositiveDecimal(it) != null } ?: defaultSwapAmountForPayAsset(paySol)
        openSwapPair(
            payAsset = paySol,
            receiveAsset = receiveLst,
            amountStr = amt,
            activeSellExitBanner = "Liquid staking: earning ${String.format(Locale.US, "%.2f%%", option.apyPct)} APY with ${option.symbol}",
        )
    }

    fun unstakeLstToSol(option: LstEarnOption) {
        HapticEngine.pulseTick(getApplication())
        val held = connectedTokenBalance(option.mint) ?: 0.0
        val payLst = SwapTokenAsset(
            mint = option.mint,
            symbol = option.symbol,
            name = option.name,
            decimals = 9,
            imageUrl = option.imageUrl,
            priceUsd = option.priceUsd,
            riskLevel = RiskLevel.LOW,
            isVerified = true,
        )
        val receiveSol = resolveSwapAsset(SOL_MINT)
        val amt = if (held > 0.0) {
            val raw = BigDecimal.valueOf(held).setScale(6, RoundingMode.DOWN).stripTrailingZeros().toPlainString()
            if (raw == "0") "" else raw
        } else {
            "1"
        }
        openSwapPair(
            payAsset = payLst,
            receiveAsset = receiveSol,
            amountStr = amt,
            activeSellExitBanner = "Instant unstake: converting ${option.symbol} back to native SOL",
        )
    }

    // ---- Solana Link, Blink & Phishing Drainer Firewall ----

    fun openLinkInspector(rawUrl: String) {
        val clean = rawUrl.trim()
        if (clean.isBlank()) return
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                activeAuditMint = null,
                selectedPool = null,
                activeLinkInspectionUrl = clean,
                linkInspectionReport = null,
                linkInspectionError = null,
                isInspectingLink = true,
            )
        }
        if (_uiState.value.currentSubScreen != VigilSubScreen.LINK_INSPECTOR) {
            pushSubScreen(VigilSubScreen.LINK_INSPECTOR)
        }
        runLinkInspection(clean)
    }

    fun retryLinkInspection() {
        val url = _uiState.value.activeLinkInspectionUrl
        if (url.isNotBlank()) runLinkInspection(url)
    }

    private fun runLinkInspection(url: String) {
        linkInspectJob?.cancel()
        linkInspectJob = viewModelScope.launch {
            _uiState.update { it.copy(isInspectingLink = true, linkInspectionError = null) }
            runCatching {
                apiClient.inspectSolanaLink(
                    proxyBaseUrl = _uiState.value.proxyUrl,
                    targetUrl = url,
                    walletAddress = _uiState.value.walletAddress,
                )
            }.onSuccess { report ->
                HapticEngine.pulseForRisk(getApplication(), report.riskLevel)
                _uiState.update {
                    it.copy(
                        linkInspectionReport = report,
                        isInspectingLink = false,
                        linkInspectionError = null,
                    )
                }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                _uiState.update {
                    it.copy(
                        isInspectingLink = false,
                        linkInspectionError = "Could not inspect this link right now. Check your connection.",
                    )
                }
            }
        }
    }
}
