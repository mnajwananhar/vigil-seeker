package com.vigilseeker.app

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import com.funkatronics.encoders.Base58
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.DataSourceMode
import com.vigilseeker.app.data.FeedTab
import com.vigilseeker.app.data.FxRatesBundle
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.JupiterQuoteResult
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SgtVerification
import com.vigilseeker.app.data.SignedAttestation
import com.vigilseeker.app.data.SolanaPayDraft
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.TokenizedStockItem
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.ScannedPayload
import com.vigilseeker.app.widget.VigilHomeWidgetProvider
import com.vigilseeker.app.worker.AlertMonitorWorker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class RiskFilter(val label: String) {
    ALL("All"),
    SAFE("Clear"),
    CAUTION("Caution"),
    HIGH_RISK("Risky"),
}

data class VigilUiState(
    val activeTab: VigilTab = VigilTab.PULSE,
    val showSettingsSheet: Boolean = false,
    val solanaCluster: String = "mainnet", // Mainnet default for Phantom/Seeker; Devnet available in Preferences
    // Markets & Feeds
    val activeFeedTab: FeedTab = FeedTab.TRENDING,
    val isLoadingRadar: Boolean = true,
    val isLoadingFeed: Boolean = false,
    val radarError: String? = null,
    val dataSourceMode: DataSourceMode = DataSourceMode.OFFLINE,
    val market: MarketOverview = MarketOverview(),
    val pools: List<PoolRadarItem> = emptyList(),
    val newPools: List<PoolRadarItem> = emptyList(),
    val tokenizedStocks: List<TokenizedStockItem> = emptyList(),
    val searchResults: List<PoolRadarItem>? = null,
    val searchQuery: String = "",
    val riskFilter: RiskFilter = RiskFilter.ALL,
    val isSearching: Boolean = false,
    // Deep Token Dossier
    val selectedPool: PoolRadarItem? = null,
    val activeAuditMint: String? = null,
    val auditOpenedFromScan: Boolean = false,
    val auditTimeframe: ChartTimeframe = ChartTimeframe.H24,
    val tokenAudit: TokenAuditResult? = null,
    val isAuditingToken: Boolean = false,
    val auditError: String? = null,
    val auditDetectedWallet: Boolean = false,
    // In-App Jupiter Swap / MWA Buy Sheet
    val showBuySheet: Boolean = false,
    val buySolInput: String = "0.1",
    val jupiterQuote: JupiterQuoteResult? = null,
    val isFetchingQuote: Boolean = false,
    val quoteError: String? = null,
    // Scan, Tap-to-Pay & Multi-Fiat FX
    val fxRates: FxRatesBundle = FxRatesBundle(),
    val activePayDraft: SolanaPayDraft? = null,
    val isResolvingSkr: Boolean = false,
    val skrLookupFeedback: String? = null,
    // Wallet, Seeker Connect & .skr Identity
    val walletAddress: String? = null,
    val walletSkrDomain: String? = null,
    val solBalanceCluster: Double? = null,
    val isWalletBusy: Boolean = false,
    val walletStatusMessage: String? = null,
    val attestations: List<SignedAttestation> = emptyList(),
    // Mainnet Wallet Checker
    val xrayInputAddress: String = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY",
    val walletXray: WalletXrayResult? = null,
    val isScanningXray: Boolean = false,
    val xrayError: String? = null,
    // Genuine On-Chain Seeker Genesis Token (Token-2022) & hardware detection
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
    val proxyUrl: String = VigilApiClient.DEFAULT_PROXY_URL,
    val statusBanner: String? = null,
)

class VigilViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    private val apiClient = VigilApiClient()
    private val rpcClient = SolanaRpcClient()
    private val store = GuardAlertStore(application)
    private var bannerJob: Job? = null
    private var quoteJob: Job? = null
    private var searchJob: Job? = null
    private var authCollectorJob: Job? = null

    private fun buildSeekerConnect(cluster: String): SeekerConnect<ComponentActivity> {
        val app = getApplication<Application>()
        val chainId = if (cluster == "mainnet") "solana:mainnet" else "solana:devnet"
        return SeekerConnect(
            SeekerConnectConfig(
                identity = DappIdentity(
                    "VIGIL",
                    "https://vigilseeker.app",
                    "/favicon.ico",
                ),
                chain = chainId,
            ),
            MwaSeekerLink(app),
            SharedPreferencesAuthorizationCache(app, "vigil_auth_v2_$cluster"),
            dialogs,
        )
    }

    private var seekerConnect: SeekerConnect<ComponentActivity> = buildSeekerConnect(store.loadSolanaCluster())

    private fun showBanner(message: String, durationMs: Long = 2800L) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { state ->
                if (state.statusBanner == message) state.copy(statusBanner = null) else state
            }
        }
    }

    private val isSeekerHardware: Boolean = run {
        val m = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".lowercase()
        m.contains("seeker") || m.contains("solana mobile")
    }

    private val _uiState = MutableStateFlow(
        run {
            val savedCluster = store.loadSolanaCluster()
            val cached = store.loadCachedRadarJson()?.let { apiClient.parseCachedRadar(it) }
            VigilUiState(
                solanaCluster = savedCluster,
                isLoadingRadar = cached == null,
                market = cached?.market ?: MarketOverview(),
                pools = cached?.pools ?: emptyList(),
                dataSourceMode = cached?.sourceMode ?: DataSourceMode.OFFLINE,
                alerts = store.loadAlerts(),
                proxyUrl = store.loadProxyUrl(),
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
        bindSeekerAuthFlow()

        viewModelScope.launch { seekerConnect.restore() }
        refreshRadar(fromShake = false)
        loadFxRates()
    }

    private fun bindSeekerAuthFlow() {
        authCollectorJob?.cancel()
        authCollectorJob = seekerConnect.authorization
            .onEach { auth ->
                val addr = auth?.accounts?.firstOrNull()?.address
                _uiState.update { state ->
                    state.copy(
                        walletAddress = addr,
                        sgt = state.sgt.copy(address = addr.orEmpty()),
                    )
                }
                if (addr != null) {
                    refreshWalletState(addr)
                } else {
                    _uiState.update { it.copy(solBalanceCluster = null, walletSkrDomain = null) }
                }
            }
            .launchIn(viewModelScope)
    }

    fun setSolanaCluster(cluster: String) {
        val clean = if (cluster == "devnet") "devnet" else "mainnet"
        if (clean == _uiState.value.solanaCluster) return
        store.saveSolanaCluster(clean)
        HapticEngine.pulseTick(getApplication())
        // Reset in-memory wallet session and swap to cluster-isolated auth cache so
        // Devnet and Mainnet auth tokens never cross-contaminate Phantom / Seeker Wallet.
        _uiState.update {
            it.copy(
                solanaCluster = clean,
                walletAddress = null,
                walletSkrDomain = null,
                solBalanceCluster = null,
                sgt = it.sgt.copy(address = "", hasOnChainSgt = false, sgtMint = null),
            )
        }
        seekerConnect = buildSeekerConnect(clean)
        bindSeekerAuthFlow()
        viewModelScope.launch { seekerConnect.restore() }
        showBanner(if (clean == "mainnet") "Switched to Solana Mainnet" else "Switched to Solana Devnet")
    }

    fun selectTab(tab: VigilTab) {
        HapticEngine.pulseTick(getApplication())
        bannerJob?.cancel()
        _uiState.update { it.copy(activeTab = tab, statusBanner = null) }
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

    fun selectFeedTab(tab: FeedTab) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(activeFeedTab = tab) }
        when (tab) {
            FeedTab.TRENDING -> {
                if (_uiState.value.pools.isEmpty()) refreshRadar(fromShake = false)
            }
            FeedTab.NEW_POOLS -> {
                if (_uiState.value.newPools.isEmpty()) fetchFeedTab(FeedTab.NEW_POOLS)
            }
            FeedTab.STOCKS -> {
                if (_uiState.value.tokenizedStocks.isEmpty()) fetchFeedTab(FeedTab.STOCKS)
            }
        }
    }

    private fun fetchFeedTab(tab: FeedTab) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingFeed = true) }
            runCatching { apiClient.loadFeed(_uiState.value.proxyUrl, tab) }
                .onSuccess { res ->
                    _uiState.update { state ->
                        when (tab) {
                            FeedTab.NEW_POOLS -> state.copy(newPools = res.pools, isLoadingFeed = false)
                            FeedTab.STOCKS -> state.copy(tokenizedStocks = res.stocks, isLoadingFeed = false)
                            FeedTab.TRENDING -> state.copy(pools = res.pools, isLoadingFeed = false)
                        }
                    }
                }
                .onFailure {
                    _uiState.update { it.copy(isLoadingFeed = false) }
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

    fun setRiskFilter(filter: RiskFilter) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(riskFilter = filter) }
    }

    fun updateSearchQuery(query: String) {
        searchJob?.cancel()
        _uiState.update { it.copy(searchQuery = query) }
        val trimmed = query.trim()
        if (trimmed.isBlank()) {
            _uiState.update { it.copy(searchResults = null, isSearching = false) }
            return
        }
        if (trimmed.length >= 2 && !Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(trimmed)) {
            searchJob = viewModelScope.launch {
                delay(360L)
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

    fun submitSearch() {
        val q = _uiState.value.searchQuery.trim()
        if (q.length < 2) return
        if (Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(q)) {
            openTokenAudit(q)
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, radarError = null) }
            runCatching { apiClient.searchPools(_uiState.value.proxyUrl, q) }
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

    fun inspectStockSymbol(symbol: String) {
        HapticEngine.pulseTick(getApplication())
        viewModelScope.launch {
            showBanner("Finding $symbol pool on Solana")
            runCatching { apiClient.searchPools(_uiState.value.proxyUrl, symbol) }
                .onSuccess { pools ->
                    val hit = pools.firstOrNull()
                    if (hit != null) {
                        openPoolDetail(hit)
                    } else {
                        showBanner("$symbol tracks CoinGecko global RWA price")
                    }
                }
                .onFailure { showBanner("Pool lookup unavailable") }
        }
    }

    fun refreshRadar(fromShake: Boolean = false) {
        viewModelScope.launch {
            if (fromShake) {
                HapticEngine.pulseTick(getApplication())
                showBanner("Market prices refreshed")
            }
            if (_uiState.value.pools.isEmpty()) {
                _uiState.update { it.copy(isLoadingRadar = true, radarError = null) }
            }
            runCatching { apiClient.loadRadar(_uiState.value.proxyUrl) }
                .onSuccess { bundle ->
                    bundle.rawJson?.let { store.saveCachedRadarJson(it) }
                    _uiState.update {
                        it.copy(
                            isLoadingRadar = false,
                            radarError = null,
                            market = bundle.market,
                            pools = bundle.pools,
                            dataSourceMode = bundle.sourceMode,
                        )
                    }
                    VigilHomeWidgetProvider.updateFromApp(getApplication(), bundle.market, bundle.pools)
                    evaluateGuards(bundle.market, bundle.pools)
                    if (_uiState.value.activeFeedTab == FeedTab.NEW_POOLS) fetchFeedTab(FeedTab.NEW_POOLS)
                    if (_uiState.value.activeFeedTab == FeedTab.STOCKS) fetchFeedTab(FeedTab.STOCKS)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingRadar = false,
                            dataSourceMode = if (it.pools.isEmpty()) DataSourceMode.OFFLINE else it.dataSourceMode,
                            radarError = if (it.pools.isEmpty()) "Unable to reach CoinGecko feed: ${err.message}" else null,
                        )
                    }
                }
        }
    }

    // ---- In-App Buy / Jupiter Swap via Mobile Wallet Adapter ----

    fun openBuySheet() {
        val mint = _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress ?: return
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                showBuySheet = true,
                buySolInput = "0.1",
                jupiterQuote = null,
                quoteError = null,
            )
        }
        requestBuyQuote(mint, 0.1)
    }

    fun dismissBuySheet() {
        quoteJob?.cancel()
        _uiState.update { it.copy(showBuySheet = false, isFetchingQuote = false, quoteError = null) }
    }

    fun updateBuySolAmount(raw: String) {
        if (!raw.all { it.isDigit() || it == '.' } || raw.length > 10) return
        _uiState.update { it.copy(buySolInput = raw) }
        val amt = raw.toDoubleOrNull()
        val mint = _uiState.value.tokenAudit?.tokenAddress ?: _uiState.value.selectedPool?.tokenAddress
        if (amt != null && amt > 0.0 && !mint.isNullOrBlank()) {
            requestBuyQuote(mint, amt)
        }
    }

    fun requestBuyQuote(outputMint: String, solAmount: Double) {
        quoteJob?.cancel()
        if (outputMint == "So11111111111111111111111111111111111111112") {
            _uiState.update {
                it.copy(
                    isFetchingQuote = false,
                    jupiterQuote = null,
                    quoteError = "Select an SPL token (such as JUP, BONK, or SKR) to swap from SOL.",
                )
            }
            return
        }
        quoteJob = viewModelScope.launch {
            delay(220L)
            _uiState.update { it.copy(isFetchingQuote = true, quoteError = null) }
            runCatching {
                apiClient.fetchJupiterQuote(_uiState.value.proxyUrl, outputMint, solAmount, 50)
            }.onSuccess { quote ->
                _uiState.update { it.copy(jupiterQuote = quote, isFetchingQuote = false, quoteError = null) }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isFetchingQuote = false,
                        jupiterQuote = null,
                        quoteError = "No active Jupiter route for this amount (${err.message?.take(60)})",
                    )
                }
            }
        }
    }

    fun executeInAppBuy(host: ComponentActivity) = host.lifecycleScope.launch {
        val state = _uiState.value
        val wallet = state.walletAddress
        val quote = state.jupiterQuote
        val symbol = state.tokenAudit?.symbol ?: state.selectedPool?.symbol ?: "TOKEN"
        val riskLevel = state.tokenAudit?.riskLevel ?: state.selectedPool?.riskLevel ?: RiskLevel.LOW

        if (wallet == null) {
            connectWallet(host)
            return@launch
        }
        if (quote == null) {
            showBanner("Wait for live Jupiter quote first")
            return@launch
        }

        _uiState.update { it.copy(isWalletBusy = true) }
        try {
            val isMainnet = state.solanaCluster == "mainnet"
            val txBytes: ByteArray = if (isMainnet) {
                val built = apiClient.buildJupiterSwapTx(state.proxyUrl, quote.rawQuoteJson, wallet)
                Base64.decode(built.swapTransactionBase64, Base64.DEFAULT)
            } else {
                // On Devnet (Fake Wallet), build a genuine Devnet SPL Memo transaction recording
                // the live Jupiter quote & CoinGecko safety check so judges can verify full MWA tx flow.
                val blockhash = rpcClient.getLatestBlockhash(SolanaRpcClient.DEVNET_RPC)
                val solAmt = state.buySolInput
                val memo = "VIGIL:BUY|$solAmt SOL->$symbol|OUT:${quote.outAmountRaw}|RISK:$riskLevel|JUP+CG"
                SolanaRpcClient.buildMemoTransaction(wallet, blockhash, memo)
            }

            val sigBytes = seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseTick(getApplication())

            val nowStr = DateTimeFormatter.ofPattern("HH:mm:ss 'UTC'")
                .withZone(ZoneOffset.UTC)
                .format(Instant.now())
            val explorerCluster = if (isMainnet) "" else "?cluster=devnet"
            val summary = if (isMainnet) {
                "Swapped ${state.buySolInput} SOL for $symbol via Jupiter"
            } else {
                "Signed Devnet order quote: ${state.buySolInput} SOL -> $symbol"
            }
            val record = SignedAttestation(
                type = if (isMainnet) "JUPITER_SWAP" else "DEVNET_ORDER",
                summary = summary,
                signatureBase58 = sigBase58,
                explorerUrl = "https://explorer.solana.com/tx/$sigBase58$explorerCluster",
                timestampLabel = nowStr,
            )
            _uiState.update {
                it.copy(
                    showBuySheet = false,
                    attestations = (listOf(record) + it.attestations).take(10),
                )
            }
            showBanner(if (isMainnet) "Swap submitted on Mainnet" else "Order signed on Devnet")
            refreshWalletState(wallet)
        } catch (e: SeekerConnectException) {
            showBanner("Transaction cancelled (${e.code})")
        } catch (e: Exception) {
            showBanner(
                if (state.solanaCluster == "mainnet") "Swap failed: check SOL balance"
                else "Devnet tx failed: request test SOL in Preferences",
            )
        } finally {
            _uiState.update { it.copy(isWalletBusy = false) }
        }
    }

    // ---- Optical Scan, Solana Pay URI & .skr Domain Handler ----

    fun handleScannedInput(rawText: String) {
        val parsed = QrCodeGenerator.parseScannedText(rawText)
        when (parsed) {
            is ScannedPayload.SolanaPayUri -> {
                HapticEngine.pulseTick(getApplication())
                val solPrice = _uiState.value.market.solPriceUsd.takeIf { it > 0 } ?: 60.0
                val amtSol = parsed.amountSol ?: 0.05
                val draft = SolanaPayDraft(
                    recipientAddress = parsed.recipient,
                    recipientDomain = if (parsed.recipient.endsWith(".skr")) parsed.recipient else null,
                    fiatCurrency = "USD",
                    fiatAmount = amtSol * solPrice,
                    tokenSymbol = "SOL",
                    tokenAmount = amtSol,
                    label = parsed.label ?: "Solana Pay Request",
                    memo = parsed.message.orEmpty(),
                )
                if (parsed.recipient.endsWith(".skr")) {
                    resolveSkrAndPreparePay(parsed.recipient, draft)
                } else {
                    _uiState.update { it.copy(activeTab = VigilTab.SCAN, activePayDraft = draft) }
                }
            }

            is ScannedPayload.SkrDomain -> {
                val solPrice = _uiState.value.market.solPriceUsd.takeIf { it > 0 } ?: 60.0
                val draft = SolanaPayDraft(
                    recipientAddress = "",
                    recipientDomain = parsed.domain,
                    fiatCurrency = "USD",
                    fiatAmount = 10.0,
                    tokenSymbol = "SOL",
                    tokenAmount = 10.0 / solPrice,
                    label = parsed.domain,
                )
                resolveSkrAndPreparePay(parsed.domain, draft)
            }

            is ScannedPayload.SolanaAddress -> {
                openTokenAudit(parsed.address, fromScan = true)
            }

            is ScannedPayload.Unknown -> {
                showBanner("Not a Solana token or payment QR")
            }
        }
    }

    private fun resolveSkrAndPreparePay(domain: String, baseDraft: SolanaPayDraft) {
        viewModelScope.launch {
            _uiState.update { it.copy(isResolvingSkr = true, skrLookupFeedback = "Looking up $domain on Mainnet") }
            runCatching { apiClient.resolveSkrForward(_uiState.value.proxyUrl, domain) }
                .onSuccess { res ->
                    if (res.address != null) {
                        HapticEngine.pulseTick(getApplication())
                        _uiState.update {
                            it.copy(
                                isResolvingSkr = false,
                                skrLookupFeedback = "Resolved to ${res.address.take(6)}...${res.address.takeLast(4)}",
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
                        it.copy(isResolvingSkr = false, skrLookupFeedback = "Lookup failed: ${err.message}")
                    }
                }
        }
    }

    fun clearPaymentDraft() {
        _uiState.update { it.copy(activePayDraft = null, skrLookupFeedback = null) }
    }

    fun executeSolanaPayment(
        host: ComponentActivity,
        recipientAddress: String,
        solAmount: Double,
        memoNote: String,
    ) = host.lifecycleScope.launch {
        val sender = _uiState.value.walletAddress
        if (sender == null) {
            showBanner("Connect wallet first in Wallet tab")
            return@launch
        }
        val cleanRecipient = recipientAddress.trim()
        if (!Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(cleanRecipient)) {
            showBanner("Enter a valid Solana recipient address")
            return@launch
        }
        val lamports = (solAmount * 1_000_000_000.0).toLong().coerceAtLeast(1000L)
        val isMainnet = _uiState.value.solanaCluster == "mainnet"
        val rpcUrl = if (isMainnet) SolanaRpcClient.MAINNET_RPC else SolanaRpcClient.DEVNET_RPC
        _uiState.update { it.copy(isWalletBusy = true) }
        try {
            val blockhash = rpcClient.getLatestBlockhash(rpcUrl)
            val txBytes = SolanaRpcClient.buildSolTransferWithMemoTransaction(
                feePayerBase58 = sender,
                recipientBase58 = cleanRecipient,
                lamports = lamports,
                recentBlockhashBase58 = blockhash,
                memoText = memoNote.ifBlank { "VIGIL Seeker Pay" },
            )
            val sigBytes = seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
            val sigBase58 = Base58.encodeToString(sigBytes)
            HapticEngine.pulseTick(getApplication())
            val nowStr = DateTimeFormatter.ofPattern("HH:mm:ss 'UTC'")
                .withZone(ZoneOffset.UTC)
                .format(Instant.now())
            val clusterParam = if (isMainnet) "" else "?cluster=devnet"
            val record = SignedAttestation(
                type = "SOL_PAY",
                summary = "Sent ${String.format(Locale.US, "%.4f", solAmount)} SOL to ${cleanRecipient.take(6)}...${cleanRecipient.takeLast(4)}",
                signatureBase58 = sigBase58,
                explorerUrl = "https://explorer.solana.com/tx/$sigBase58$clusterParam",
                timestampLabel = nowStr,
            )
            _uiState.update {
                it.copy(
                    attestations = (listOf(record) + it.attestations).take(10),
                    activePayDraft = null,
                )
            }
            showBanner("Sent ${String.format(Locale.US, "%.4f", solAmount)} SOL")
            refreshWalletState(sender)
        } catch (e: SeekerConnectException) {
            showBanner("Payment cancelled (${e.code})")
        } catch (e: Exception) {
            showBanner("Transfer failed: check SOL balance")
        } finally {
            _uiState.update { it.copy(isWalletBusy = false) }
        }
    }

    // ---- Deep Token Dossier ----

    fun openPoolDetail(pool: PoolRadarItem) {
        HapticEngine.pulseForRisk(getApplication(), pool.riskLevel)
        _uiState.update {
            it.copy(
                selectedPool = pool,
                activeAuditMint = pool.tokenAddress,
                auditOpenedFromScan = false,
                auditTimeframe = ChartTimeframe.H24,
                tokenAudit = null,
                auditError = null,
                isAuditingToken = true,
                showBuySheet = false,
            )
        }
        fetchAuditForCurrent(pool.tokenAddress, ChartTimeframe.H24)
    }

    fun openTokenAudit(mintAddress: String, fromScan: Boolean = false) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                selectedPool = null,
                activeAuditMint = mintAddress,
                auditOpenedFromScan = fromScan,
                auditTimeframe = ChartTimeframe.H24,
                tokenAudit = null,
                auditError = null,
                isAuditingToken = true,
                showBuySheet = false,
            )
        }
        fetchAuditForCurrent(mintAddress, ChartTimeframe.H24)
    }

    fun switchAuditTimeframe(timeframe: ChartTimeframe) {
        val mint = _uiState.value.activeAuditMint ?: _uiState.value.selectedPool?.tokenAddress ?: return
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(auditTimeframe = timeframe, isAuditingToken = true) }
        fetchAuditForCurrent(mint, timeframe)
    }

    fun openScannedAddressInWalletCheck(address: String) {
        dismissAuditSheet()
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                activeTab = VigilTab.VAULT,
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
        _uiState.update {
            it.copy(
                activeTab = VigilTab.SCAN,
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

    private fun friendlyLookupMessage(err: Throwable): String {
        val msg = err.message.orEmpty()
        return when {
            msg.contains("404") || msg.contains("Not Found", ignoreCase = true) ->
                "This address isn't indexed as an active Solana coin pool on CoinGecko yet."
            msg.contains("429") ->
                "CoinGecko rate limit reached briefly. Please try again in a few seconds."
            msg.contains("Unable to resolve host", ignoreCase = true) || msg.contains("timeout", ignoreCase = true) ->
                "Could not reach CoinGecko right now. Check your internet connection."
            else -> "Could not load coin data right now. Please try again."
        }
    }

    private fun fetchAuditForCurrent(mint: String, timeframe: ChartTimeframe) {
        viewModelScope.launch {
            runCatching { apiClient.auditToken(_uiState.value.proxyUrl, mint, timeframe) }
                .onSuccess { audit ->
                    HapticEngine.pulseForRisk(getApplication(), audit.riskLevel)
                    _uiState.update {
                        it.copy(
                            tokenAudit = audit,
                            isAuditingToken = false,
                            auditError = null,
                            auditDetectedWallet = false,
                        )
                    }
                }
                .onFailure { err ->
                    val isNotFound = err.message.orEmpty().contains("404") ||
                        err.message.orEmpty().contains("Not Found", ignoreCase = true)
                    val isWallet = if (isNotFound && Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(mint)) {
                        rpcClient.isLikelyWalletAddress(mint)
                    } else false
                    _uiState.update {
                        it.copy(
                            isAuditingToken = false,
                            auditDetectedWallet = isWallet,
                            auditError = if (it.selectedPool == null) friendlyLookupMessage(err) else null,
                        )
                    }
                }
        }
    }

    fun dismissAuditSheet() {
        quoteJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPool = null,
                activeAuditMint = null,
                auditOpenedFromScan = false,
                tokenAudit = null,
                auditError = null,
                auditDetectedWallet = false,
                isAuditingToken = false,
                showBuySheet = false,
            )
        }
    }

    // ---- Mainnet Wallet Checker ----

    fun updateXrayInput(address: String) {
        _uiState.update { it.copy(xrayInputAddress = address) }
    }

    fun scanWalletXray(input: String = _uiState.value.xrayInputAddress) {
        val clean = input.trim()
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

            if (!Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(resolvedAddr)) {
                _uiState.update {
                    it.copy(isScanningXray = false, xrayError = "Enter a valid Solana address or .skr name")
                }
                return@launch
            }

            runCatching { apiClient.scanWalletXray(_uiState.value.proxyUrl, resolvedAddr, "mainnet") }
                .onSuccess { res ->
                    HapticEngine.pulseForRisk(
                        getApplication(),
                        if (res.highRiskCount > 0) RiskLevel.HIGH else RiskLevel.LOW,
                    )
                    _uiState.update { it.copy(walletXray = res, isScanningXray = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isScanningXray = false, xrayError = "Wallet check failed: ${err.message}")
                    }
                }
        }
    }

    // ---- Seeker Connect Wallet & On-Chain SGT ----

    fun connectWallet(host: ComponentActivity) = host.lifecycleScope.launch {
        _uiState.update { it.copy(isWalletBusy = true) }
        try {
            seekerConnect.connect(host)
            HapticEngine.pulseTick(getApplication())
            showBanner("Wallet connected")
        } catch (e: SeekerConnectException) {
            showBanner("Connect cancelled (${e.code})")
        } catch (e: Exception) {
            showBanner("Connect error: ${e.message}")
        } finally {
            _uiState.update { it.copy(isWalletBusy = false) }
        }
    }

    fun disconnectWallet() = viewModelScope.launch {
        _uiState.update { it.copy(isWalletBusy = true) }
        runCatching { seekerConnect.disconnect() }
        _uiState.update {
            it.copy(
                isWalletBusy = false,
                walletAddress = null,
                walletSkrDomain = null,
                solBalanceCluster = null,
                sgt = it.sgt.copy(address = "", hasOnChainSgt = false, sgtMint = null),
            )
        }
        showBanner("Wallet disconnected")
    }

    fun refreshWalletState(address: String = _uiState.value.walletAddress.orEmpty()) {
        if (address.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingSgt = true) }
            val rpcUrl = if (_uiState.value.solanaCluster == "mainnet") {
                SolanaRpcClient.MAINNET_RPC
            } else {
                SolanaRpcClient.DEVNET_RPC
            }
            val solBal = runCatching { rpcClient.getSolBalance(address, rpcUrl) }.getOrNull()
            // Genuine on-chain Token-2022 Seeker Genesis Token check on Solana Mainnet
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
        val address = _uiState.value.walletAddress ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWalletBusy = true) }
            runCatching { rpcClient.requestDevnetAirdrop(address) }
                .onSuccess {
                    HapticEngine.pulseTick(getApplication())
                    _uiState.update { it.copy(isWalletBusy = false) }
                    showBanner("Devnet 1 SOL requested")
                    refreshWalletState(address)
                }
                .onFailure {
                    _uiState.update { it.copy(isWalletBusy = false) }
                    showBanner("Devnet faucet rate limited")
                }
        }
    }

    fun signRiskMessage(host: ComponentActivity, tokenSymbol: String, riskScore: Int, riskLevel: RiskLevel) =
        host.lifecycleScope.launch {
            val address = _uiState.value.walletAddress
            if (address == null) {
                connectWallet(host)
                return@launch
            }
            _uiState.update { it.copy(isWalletBusy = true) }
            val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
            val solPrice = String.format(Locale.US, "%.2f", _uiState.value.market.solPriceUsd)
            val statusLabel = when (riskLevel) {
                RiskLevel.LOW -> "Clear"
                RiskLevel.MODERATE -> "Caution"
                RiskLevel.HIGH, RiskLevel.CRITICAL -> "Risky"
            }
            val payload = "VIGIL Safety Check\nCoin: $tokenSymbol\nStatus: $statusLabel\nSOL (CoinGecko): \$$solPrice\nWallet: $address\nTime: $timestamp"
            try {
                val sigBytes = seekerConnect
                    .signMessages(host, listOf(address), listOf(payload.encodeToByteArray()))
                    .single()
                val sigBase58 = Base58.encodeToString(sigBytes)
                HapticEngine.pulseForRisk(getApplication(), riskLevel)
                val record = SignedAttestation(
                    type = "SIGNED_CHECK",
                    summary = "Signed $tokenSymbol safety check",
                    signatureBase58 = sigBase58,
                    explorerUrl = null,
                    timestampLabel = timestamp.substring(11, 19) + " UTC",
                )
                _uiState.update {
                    it.copy(attestations = (listOf(record) + it.attestations).take(10))
                }
                showBanner("Signed check via MWA")
            } catch (e: SeekerConnectException) {
                showBanner("Signing cancelled (${e.code})")
            } catch (e: Exception) {
                showBanner("Sign error: ${e.message}")
            } finally {
                _uiState.update { it.copy(isWalletBusy = false) }
            }
        }

    // ---- Native Android Home Widget Pinning ----

    fun requestPinHomeWidget() {
        val ctx = getApplication<Application>()
        val mgr = AppWidgetManager.getInstance(ctx)
        val provider = ComponentName(ctx, VigilHomeWidgetProvider::class.java)
        HapticEngine.pulseTick(ctx)
        if (mgr.isRequestPinAppWidgetSupported) {
            mgr.requestPinAppWidget(provider, null, null)
            showBanner("Confirm widget on home screen")
        } else {
            showBanner("Add VIGIL from Android Widgets")
        }
    }

    // ---- Background Alerts & Settings ----

    fun addGuardAlert(symbol: String, tokenAddress: String, condition: GuardCondition, threshold: Double) {
        val maxSlots = if (_uiState.value.sgt.isGuardianUnlocked) 12 else 6
        val cleanSymbol = symbol.trim().uppercase()
        val current = _uiState.value.alerts
        val existing = current.firstOrNull {
            it.symbol.equals(cleanSymbol, ignoreCase = true) && it.condition == condition
        }
        if (existing == null && current.size >= maxSlots) {
            showBanner("Alert limit reached ($maxSlots slots)")
            return
        }
        val newAlert = GuardAlert(
            id = existing?.id ?: "guard_${System.currentTimeMillis()}",
            symbol = cleanSymbol,
            tokenAddress = tokenAddress,
            condition = condition,
            threshold = threshold,
            active = true,
        )
        val updated = listOf(newAlert) + current.filterNot { it.id == newAlert.id }
        store.saveAlerts(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(alerts = updated) }
        showBanner("Alert active for ${newAlert.symbol}")
    }

    fun toggleGuardAlert(id: String) {
        val updated = _uiState.value.alerts.map {
            if (it.id == id) it.copy(active = !it.active, triggered = false) else it
        }
        store.saveAlerts(updated)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(alerts = updated) }
    }

    fun deleteGuardAlert(id: String) {
        val updated = _uiState.value.alerts.filterNot { it.id == id }
        store.saveAlerts(updated)
        _uiState.update { it.copy(alerts = updated) }
    }

    fun runAlertsCheckNow() {
        AlertMonitorWorker.runOnceNow(getApplication())
        HapticEngine.pulseTick(getApplication())
        showBanner("Running background alert check")
    }

    fun testGuardNotification() {
        HapticEngine.pulseForRisk(getApplication(), RiskLevel.CRITICAL)
        val solPrice = String.format(Locale.US, "%.2f", _uiState.value.market.solPriceUsd)
        val activeCount = _uiState.value.alerts.count { it.active }
        val sent = NotificationHelper.sendGuardNotification(
            context = getApplication(),
            id = 9001,
            title = "VIGIL Alert: SOL \$$solPrice",
            body = "Watching $activeCount Solana price and safety alerts",
        )
        if (sent) {
            bannerJob?.cancel()
            _uiState.update { it.copy(statusBanner = null) }
        } else {
            showBanner("Allow notifications in Android Settings")
        }
    }

    fun updateProxyUrl(url: String) {
        store.saveProxyUrl(url)
        _uiState.update { it.copy(proxyUrl = url.trim()) }
        showBanner("Proxy endpoint saved")
        refreshRadar(fromShake = false)
    }

    private fun evaluateGuards(market: MarketOverview, pools: List<PoolRadarItem>) {
        val current = _uiState.value.alerts
        if (current.isEmpty()) return
        var anyTriggered = false
        val updated = current.map { alert ->
            if (!alert.active) return@map alert
            val matchingPool = pools.firstOrNull {
                it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true) ||
                    it.symbol.equals(alert.symbol, ignoreCase = true)
            }
            val observedValue: Double? = when {
                alert.symbol.equals("SOL", ignoreCase = true) && market.solPriceUsd > 0 ->
                    if (alert.condition == GuardCondition.RISK_ABOVE) 5.0 else market.solPriceUsd
                matchingPool != null -> when (alert.condition) {
                    GuardCondition.RISK_ABOVE -> matchingPool.riskScore.toDouble()
                    else -> matchingPool.priceUsd
                }
                else -> null
            }
            if (observedValue == null) return@map alert
            val hit = when (alert.condition) {
                GuardCondition.PRICE_BELOW -> observedValue <= alert.threshold
                GuardCondition.PRICE_ABOVE -> observedValue >= alert.threshold
                GuardCondition.RISK_ABOVE -> observedValue >= alert.threshold
            }
            if (hit && !alert.triggered) {
                anyTriggered = true
                NotificationHelper.sendGuardNotification(
                    context = getApplication(),
                    id = alert.id.hashCode(),
                    title = "VIGIL Alert: ${alert.symbol}",
                    body = "Current value ${String.format(Locale.US, "%.4f", observedValue)} crossed your threshold",
                )
            }
            alert.copy(triggered = hit, lastValue = observedValue)
        }
        if (anyTriggered) {
            HapticEngine.pulseForRisk(getApplication(), RiskLevel.HIGH)
        }
        store.saveAlerts(updated)
        _uiState.update { it.copy(alerts = updated) }
    }
}
