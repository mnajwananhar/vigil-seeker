package com.vigilseeker.app

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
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
import com.vigilseeker.app.data.GuardAlert
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SgtVerification
import com.vigilseeker.app.data.SignedAttestation
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.VigilTab
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.widget.VigilHomeWidgetProvider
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

enum class RiskFilter(val label: String) {
    ALL("All"),
    SAFE("Safe"),
    CAUTION("Caution"),
    HIGH_RISK("High Risk"),
}

data class VigilUiState(
    val activeTab: VigilTab = VigilTab.RADAR,
    // Radar & CoinGecko data
    val isLoadingRadar: Boolean = true,
    val radarError: String? = null,
    val dataSourceMode: DataSourceMode = DataSourceMode.OFFLINE,
    val market: MarketOverview = MarketOverview(),
    val pools: List<PoolRadarItem> = emptyList(),
    val searchResults: List<PoolRadarItem>? = null,
    val searchQuery: String = "",
    val riskFilter: RiskFilter = RiskFilter.ALL,
    val isSearching: Boolean = false,
    // Token deep audit modal + interactive multi-timeframe OHLCV
    val selectedPool: PoolRadarItem? = null,
    val activeAuditMint: String? = null,
    val auditTimeframe: ChartTimeframe = ChartTimeframe.H24,
    val tokenAudit: TokenAuditResult? = null,
    val isAuditingToken: Boolean = false,
    val auditError: String? = null,
    // Wallet & Seeker Connect
    val walletAddress: String? = null,
    val solBalanceDevnet: Double? = null,
    val isWalletBusy: Boolean = false,
    val walletStatusMessage: String? = null,
    val attestations: List<SignedAttestation> = emptyList(),
    // Mainnet Portfolio X-Ray
    val xrayInputAddress: String = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY",
    val walletXray: WalletXrayResult? = null,
    val isScanningXray: Boolean = false,
    val xrayError: String? = null,
    // Seeker Genesis Token & hardware
    val sgt: SgtVerification = SgtVerification(
        address = "",
        hasOnChainSgt = false,
        sgtMint = null,
        isSeekerHardware = false,
        deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
    ),
    val isCheckingSgt: Boolean = false,
    // Guards & Settings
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

    private fun showBanner(message: String, durationMs: Long = 2600L) {
        bannerJob?.cancel()
        _uiState.update { it.copy(statusBanner = message) }
        bannerJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { state ->
                if (state.statusBanner == message) state.copy(statusBanner = null) else state
            }
        }
    }

    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("VIGIL for Seeker", "https://vigil.seeker.app", "favicon.ico"),
            chain = "solana:devnet",
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val isSeekerHardware: Boolean = run {
        val m = "${Build.MANUFACTURER} ${Build.MODEL} ${Build.DEVICE}".lowercase()
        m.contains("seeker") || m.contains("solana mobile")
    }

    private val _uiState = MutableStateFlow(
        VigilUiState(
            alerts = store.loadAlerts(),
            proxyUrl = store.loadProxyUrl(),
            sgt = SgtVerification(
                address = "",
                hasOnChainSgt = false,
                sgtMint = null,
                isSeekerHardware = isSeekerHardware,
                deviceLabel = "${Build.MANUFACTURER} ${Build.MODEL}",
                previewModeEnabled = store.loadSeekerPreview(),
            ),
        ),
    )
    val uiState: StateFlow<VigilUiState> = _uiState.asStateFlow()

    init {
        NotificationHelper.ensureChannel(application)

        seekerConnect.authorization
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
                    _uiState.update { it.copy(solBalanceDevnet = null) }
                }
            }
            .launchIn(viewModelScope)

        viewModelScope.launch { seekerConnect.restore() }
        refreshRadar(fromShake = false)
    }

    fun selectTab(tab: VigilTab) {
        HapticEngine.pulseTick(getApplication())
        bannerJob?.cancel()
        _uiState.update { it.copy(activeTab = tab, statusBanner = null) }
    }

    fun setRiskFilter(filter: RiskFilter) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update { it.copy(riskFilter = filter) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        if (query.isBlank()) {
            _uiState.update { it.copy(searchResults = null, isSearching = false) }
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
                        it.copy(isSearching = false, radarError = "Search failed: ${err.message}")
                    }
                }
        }
    }

    fun refreshRadar(fromShake: Boolean = false) {
        viewModelScope.launch {
            if (fromShake) {
                HapticEngine.pulseTick(getApplication())
                showBanner("Shake refresh synced")
            }
            _uiState.update {
                it.copy(
                    isLoadingRadar = true,
                    radarError = null,
                )
            }
            runCatching { apiClient.loadRadar(_uiState.value.proxyUrl) }
                .onSuccess { bundle ->
                    _uiState.update {
                        it.copy(
                            isLoadingRadar = false,
                            market = bundle.market,
                            pools = bundle.pools,
                            dataSourceMode = bundle.sourceMode,
                        )
                    }
                    // Keep Home Screen Widget synced with live CoinGecko data
                    VigilHomeWidgetProvider.updateFromApp(getApplication(), bundle.market, bundle.pools)
                    evaluateGuards(bundle.market, bundle.pools)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoadingRadar = false,
                            dataSourceMode = DataSourceMode.OFFLINE,
                            radarError = "Unable to reach CoinGecko feed: ${err.message}",
                        )
                    }
                }
        }
    }

    fun openPoolDetail(pool: PoolRadarItem) {
        HapticEngine.pulseForRisk(getApplication(), pool.riskLevel)
        _uiState.update {
            it.copy(
                selectedPool = pool,
                activeAuditMint = pool.tokenAddress,
                auditTimeframe = ChartTimeframe.H24,
                tokenAudit = null,
                auditError = null,
                isAuditingToken = true,
            )
        }
        fetchAuditForCurrent(pool.tokenAddress, ChartTimeframe.H24)
    }

    fun openTokenAudit(mintAddress: String) {
        HapticEngine.pulseTick(getApplication())
        _uiState.update {
            it.copy(
                selectedPool = null,
                activeAuditMint = mintAddress,
                auditTimeframe = ChartTimeframe.H24,
                tokenAudit = null,
                auditError = null,
                isAuditingToken = true,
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

    private fun fetchAuditForCurrent(mint: String, timeframe: ChartTimeframe) {
        viewModelScope.launch {
            runCatching { apiClient.auditToken(_uiState.value.proxyUrl, mint, timeframe) }
                .onSuccess { audit ->
                    HapticEngine.pulseForRisk(getApplication(), audit.riskLevel)
                    _uiState.update { it.copy(tokenAudit = audit, isAuditingToken = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isAuditingToken = false,
                            auditError = if (it.selectedPool == null) "Token audit failed: ${err.message}" else null,
                        )
                    }
                }
        }
    }

    fun dismissAuditSheet() {
        _uiState.update {
            it.copy(
                selectedPool = null,
                activeAuditMint = null,
                tokenAudit = null,
                auditError = null,
                isAuditingToken = false,
            )
        }
    }

    // ---- Mainnet Portfolio X-Ray ----

    fun updateXrayInput(address: String) {
        _uiState.update { it.copy(xrayInputAddress = address) }
    }

    fun scanWalletXray(address: String = _uiState.value.xrayInputAddress) {
        val clean = address.trim()
        if (!Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$").matches(clean)) {
            _uiState.update { it.copy(xrayError = "Enter a valid Solana base58 wallet address") }
            return
        }
        viewModelScope.launch {
            HapticEngine.pulseTick(getApplication())
            _uiState.update {
                it.copy(
                    xrayInputAddress = clean,
                    isScanningXray = true,
                    xrayError = null,
                )
            }
            runCatching { apiClient.scanWalletXray(_uiState.value.proxyUrl, clean, "mainnet") }
                .onSuccess { res ->
                    HapticEngine.pulseForRisk(
                        getApplication(),
                        if (res.highRiskCount > 0) RiskLevel.HIGH else RiskLevel.LOW,
                    )
                    _uiState.update { it.copy(walletXray = res, isScanningXray = false) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isScanningXray = false, xrayError = "X-Ray scan failed: ${err.message}")
                    }
                }
        }
    }

    // ---- Solana Mobile / Seeker Connect Actions ----

    fun connectWallet(host: ComponentActivity) = host.lifecycleScope.launch {
        _uiState.update { it.copy(isWalletBusy = true, walletStatusMessage = null) }
        try {
            seekerConnect.connect(host)
            HapticEngine.pulseTick(getApplication())
            _uiState.update { it.copy(walletStatusMessage = "Wallet connected via Seeker Connect") }
        } catch (e: SeekerConnectException) {
            _uiState.update { it.copy(walletStatusMessage = "Connect cancelled or failed (${e.code})") }
        } catch (e: Exception) {
            _uiState.update { it.copy(walletStatusMessage = "Connect error: ${e.message}") }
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
                solBalanceDevnet = null,
                walletStatusMessage = "Wallet disconnected",
            )
        }
    }

    fun refreshWalletState(address: String = _uiState.value.walletAddress.orEmpty()) {
        if (address.isBlank()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCheckingSgt = true) }
            val solBal = runCatching { rpcClient.getSolBalance(address, SolanaRpcClient.DEVNET_RPC) }
                .getOrNull()
            val (hasSgt, sgtMint) = rpcClient.checkOnChainSgt(address, SolanaRpcClient.MAINNET_RPC)
            _uiState.update { state ->
                state.copy(
                    solBalanceDevnet = solBal ?: state.solBalanceDevnet,
                    isCheckingSgt = false,
                    sgt = state.sgt.copy(
                        address = address,
                        hasOnChainSgt = hasSgt,
                        sgtMint = sgtMint,
                    ),
                )
            }
        }
    }

    fun requestDevnetAirdrop() {
        val address = _uiState.value.walletAddress ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isWalletBusy = true, walletStatusMessage = "Requesting 1 Devnet SOL...") }
            runCatching { rpcClient.requestDevnetAirdrop(address) }
                .onSuccess { sig ->
                    HapticEngine.pulseTick(getApplication())
                    _uiState.update {
                        it.copy(
                            isWalletBusy = false,
                            walletStatusMessage = "Airdrop requested (${sig.take(10)}...). Syncing balance.",
                        )
                    }
                    refreshWalletState(address)
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isWalletBusy = false,
                            walletStatusMessage = "Devnet faucet busy: ${err.message}",
                        )
                    }
                }
        }
    }

    fun signRiskMessage(host: ComponentActivity, tokenSymbol: String, riskScore: Int, riskLevel: RiskLevel) =
        host.lifecycleScope.launch {
            val address = _uiState.value.walletAddress
            if (address == null) {
                _uiState.update { it.copy(walletStatusMessage = "Connect wallet first to sign attestation") }
                return@launch
            }
            _uiState.update { it.copy(isWalletBusy = true, walletStatusMessage = null) }
            val timestamp = DateTimeFormatter.ISO_INSTANT.format(Instant.now())
            val solPrice = "%.2f".format(_uiState.value.market.solPriceUsd)
            val payload = "VIGIL Risk Attestation\nToken: $tokenSymbol\nRisk Score: $riskScore/100 ($riskLevel)\nSOL/USD (CoinGecko): $$solPrice\nWallet: $address\nTimestamp: $timestamp"
            try {
                val sigBytes = seekerConnect
                    .signMessages(host, listOf(address), listOf(payload.encodeToByteArray()))
                    .single()
                val sigBase58 = Base58.encodeToString(sigBytes)
                HapticEngine.pulseForRisk(getApplication(), riskLevel)
                val record = SignedAttestation(
                    type = "MESSAGE_SIG",
                    summary = "$tokenSymbol · Risk $riskScore ($riskLevel)",
                    signatureBase58 = sigBase58,
                    explorerUrl = null,
                    timestampLabel = timestamp.substring(11, 19) + " UTC",
                )
                _uiState.update {
                    it.copy(
                        attestations = (listOf(record) + it.attestations).take(8),
                        walletStatusMessage = "Signed risk attestation: ${sigBase58.take(14)}...",
                    )
                }
            } catch (e: SeekerConnectException) {
                _uiState.update { it.copy(walletStatusMessage = "Sign failed (${e.code})") }
            } catch (e: Exception) {
                _uiState.update { it.copy(walletStatusMessage = "Sign error: ${e.message}") }
            } finally {
                _uiState.update { it.copy(isWalletBusy = false) }
            }
        }

    fun stampOnChainMemo(host: ComponentActivity, tokenSymbol: String, riskScore: Int, riskLevel: RiskLevel) =
        host.lifecycleScope.launch {
            val address = _uiState.value.walletAddress
            if (address == null) {
                _uiState.update { it.copy(walletStatusMessage = "Connect wallet first to send Devnet tx") }
                return@launch
            }
            _uiState.update { it.copy(isWalletBusy = true, walletStatusMessage = "Fetching Devnet blockhash...") }
            try {
                val blockhash = rpcClient.getLatestBlockhash(SolanaRpcClient.DEVNET_RPC)
                val solPrice = "%.2f".format(_uiState.value.market.solPriceUsd)
                val memo = "VIGIL:v2|$tokenSymbol|RISK:$riskScore:$riskLevel|SOL:$solPrice|CG"
                val txBytes = SolanaRpcClient.buildMemoTransaction(address, blockhash, memo)
                val sigBytes = seekerConnect.signAndSendTransactions(host, listOf(txBytes)).single()
                val sigBase58 = Base58.encodeToString(sigBytes)
                HapticEngine.pulseTick(getApplication())
                val nowStr = DateTimeFormatter.ofPattern("HH:mm:ss 'UTC'")
                    .withZone(ZoneOffset.UTC)
                    .format(Instant.now())
                val record = SignedAttestation(
                    type = "MEMO_TX",
                    summary = "On-Chain Memo: $tokenSymbol ($riskLevel)",
                    signatureBase58 = sigBase58,
                    explorerUrl = "https://explorer.solana.com/tx/$sigBase58?cluster=devnet",
                    timestampLabel = nowStr,
                )
                _uiState.update {
                    it.copy(
                        attestations = (listOf(record) + it.attestations).take(8),
                        walletStatusMessage = "Devnet Memo confirmed: ${sigBase58.take(14)}...",
                    )
                }
                refreshWalletState(address)
            } catch (e: SeekerConnectException) {
                _uiState.update { it.copy(walletStatusMessage = "Tx cancelled or failed (${e.code})") }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(walletStatusMessage = "Devnet tx error (fund wallet via Airdrop first): ${e.message}")
                }
            } finally {
                _uiState.update { it.copy(isWalletBusy = false) }
            }
        }

    // ---- Native Android Home Screen Widget Pinning ----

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

    // ---- Guard Alerts & Seeker Settings ----

    fun addGuardAlert(symbol: String, tokenAddress: String, condition: GuardCondition, threshold: Double) {
        val maxSlots = if (_uiState.value.sgt.isGuardianUnlocked) 12 else 4
        val cleanSymbol = symbol.trim().uppercase()
        val current = _uiState.value.alerts
        val existing = current.firstOrNull {
            it.symbol.equals(cleanSymbol, ignoreCase = true) && it.condition == condition
        }
        if (existing == null && current.size >= maxSlots) {
            showBanner("Slot limit ($maxSlots) · Unlock Seeker pass")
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
        showBanner("Alert saved · ${newAlert.symbol}")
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

    fun testGuardNotification() {
        HapticEngine.pulseForRisk(getApplication(), RiskLevel.CRITICAL)
        val solPrice = "%.2f".format(_uiState.value.market.solPriceUsd)
        val activeCount = _uiState.value.alerts.count { it.active }
        val sent = NotificationHelper.sendGuardNotification(
            context = getApplication(),
            id = 9001,
            title = "VIGIL · SOL $$solPrice",
            body = "Watching $activeCount active price & risk alerts",
        )
        if (sent) {
            // Native heads-up notification already confirms delivery — never fire a redundant bottom toast!
            bannerJob?.cancel()
            _uiState.update { it.copy(statusBanner = null) }
        } else {
            showBanner("Enable notifications in Settings")
        }
    }

    fun toggleSeekerPreview(enabled: Boolean) {
        store.saveSeekerPreview(enabled)
        HapticEngine.pulseTick(getApplication())
        _uiState.update { state ->
            state.copy(sgt = state.sgt.copy(previewModeEnabled = enabled))
        }
        showBanner(
            if (enabled) "Guardian preview on · 12 slots"
            else "Live SGT check restored",
        )
    }

    fun updateProxyUrl(url: String) {
        store.saveProxyUrl(url)
        _uiState.update { it.copy(proxyUrl = url.trim()) }
        showBanner("Proxy endpoint updated")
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
                    body = "Condition ${alert.condition.name} (${alert.threshold}) triggered at value ${"%.4f".format(observedValue)}.",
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
