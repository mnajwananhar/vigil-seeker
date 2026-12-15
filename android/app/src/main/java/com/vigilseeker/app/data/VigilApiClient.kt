package com.vigilseeker.app.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.util.Locale

/**
 * Fetches live CoinGecko Analyst Pro & GeckoTerminal Solana market intelligence.
 *
 * Security Architecture: ZERO API keys are ever stored in this APK.
 * All requests route through the hosted Cloudflare Workers proxy where COINGECKO_API_KEY
 * is stored strictly as an encrypted server-side secret, with keyless public fallback.
 */
class VigilApiClient {

    data class RadarBundle(
        val market: MarketOverview,
        val pools: List<PoolRadarItem>,
        val sourceMode: DataSourceMode,
        val rawJson: String? = null,
    )

    data class FeedBundle(
        val tab: FeedTab,
        val pools: List<PoolRadarItem>,
        val stocks: List<TokenizedStockItem>,
    )

    companion object {
        const val DEFAULT_PROXY_URL = "https://vigil.dejanmna.my.id"
        const val LEGACY_WORKERS_PROXY_URL = "https://vigil-coingecko-proxy.mnajwananhardej.workers.dev"
        private const val LOCALHOST_PROXY = "http://127.0.0.1:3001"
        private const val EMULATOR_HOST_PROXY = "http://10.0.2.2:3001"
        private const val COINGECKO_PUBLIC = "https://api.coingecko.com/api/v3"
        private const val GECKOTERMINAL_PUBLIC = "https://api.geckoterminal.com/api/v2"
        private const val ATTRIBUTION = "Data by CoinGecko and GeckoTerminal"
        private val PRIORITY_SPL_MINTS = setOf(
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
            "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
            "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R",
            "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
            "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",
            "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn",
            "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
        )
    }

    class ProxyHttpStatusException(
        val statusCode: Int,
        val rawBody: String,
    ) : IllegalStateException("HTTP $statusCode: ${rawBody.take(160)}")

    private fun isNonRetryableClientError(err: Throwable?): Boolean {
        if (err is CancellationException) throw err
        return err is ProxyHttpStatusException &&
            err.statusCode in 400..499 &&
            err.statusCode != 408 &&
            err.statusCode != 429
    }

    private fun candidateProxies(proxyBaseUrl: String): List<String> {
        val clean = proxyBaseUrl.trim().trimEnd('/')
        return buildList {
            if (clean.isNotEmpty()) add(clean)
            if (clean == LOCALHOST_PROXY) add(EMULATOR_HOST_PROXY)
            else if (clean == EMULATOR_HOST_PROXY) add(LOCALHOST_PROXY)
            if (clean != DEFAULT_PROXY_URL) add(DEFAULT_PROXY_URL)
            if (clean != LEGACY_WORKERS_PROXY_URL) add(LEGACY_WORKERS_PROXY_URL)
        }
    }

    fun parseCachedRadar(rawJson: String): RadarBundle? = runCatching {
        val json = JSONObject(rawJson)
        val market = parseProxyMarket(json.getJSONObject("market"))
        val pools = parseProxyPools(json.getJSONArray("pools"))
        RadarBundle(market, pools, DataSourceMode.PROXY_CONNECTED, rawJson)
    }.getOrNull()

    suspend fun loadRadar(proxyBaseUrl: String): RadarBundle = withContext(Dispatchers.IO) {
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 2_500 else 9_000
                val raw = httpGet("$proxy/api/v1/radar", timeoutMs = timeout)
                val json = JSONObject(raw)
                val market = parseProxyMarket(json.getJSONObject("market"))
                val pools = parseProxyPools(json.getJSONArray("pools"))
                RadarBundle(market, pools, DataSourceMode.PROXY_CONNECTED, raw)
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        val market = fetchPublicMarket()
        val pools = fetchPublicTrendingPools()
        RadarBundle(market, pools, DataSourceMode.DIRECT_PUBLIC_FALLBACK, null)
    }

    suspend fun fetchJupiterQuote(
        proxyBaseUrl: String,
        outputMint: String,
        solAmount: Double,
        slippageBps: Int = 50,
    ): JupiterQuoteResult {
        val lamports = com.vigilseeker.app.util.SolanaMath.solToLamports(solAmount).coerceAtLeast(100_000L)
        return fetchJupiterQuoteRaw(
            proxyBaseUrl = proxyBaseUrl,
            inputMint = "So11111111111111111111111111111111111111112",
            outputMint = outputMint,
            rawAmount = lamports.toString(),
            slippageBps = slippageBps,
        )
    }

    suspend fun fetchJupiterQuoteRaw(
        proxyBaseUrl: String,
        inputMint: String,
        outputMint: String,
        rawAmount: String,
        slippageBps: Int = 50,
        cluster: String = "mainnet",
    ): JupiterQuoteResult = withContext(Dispatchers.IO) {
        val inEnc = URLEncoder.encode(inputMint.trim(), "UTF-8")
        val outEnc = URLEncoder.encode(outputMint.trim(), "UTF-8")
        val amtEnc = URLEncoder.encode(rawAmount.trim(), "UTF-8")
        val cleanSlippage = slippageBps.coerceIn(10, 1500)
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val endpoint = if (cleanCluster == "devnet") "/api/v1/devnet/swap/quote" else "/api/v1/swap/quote"
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpGet(
                    "$proxy$endpoint?inputMint=$inEnc&outputMint=$outEnc&amount=$amtEnc&slippageBps=$cleanSlippage&cluster=$cleanCluster",
                    timeoutMs = 10_000,
                )
                val j = JSONObject(raw)
                val routesArr = j.optJSONArray("routeLabels") ?: JSONArray()
                val routes = buildList {
                    for (i in 0 until routesArr.length()) {
                        val s = routesArr.optString(i)
                        if (s.isNotBlank()) add(s)
                    }
                }
                val rawQuote = j.optJSONObject("rawQuote")?.toString() ?: raw
                val parsedInRaw = j.optString("inAmount", rawAmount).ifBlank { rawAmount }
                JupiterQuoteResult(
                    inputMint = j.optString("inputMint", inputMint),
                    outputMint = j.optString("outputMint", outputMint),
                    inAmountRaw = parsedInRaw,
                    inAmountLamports = parsedInRaw.toLongOrNull() ?: 0L,
                    outAmountRaw = j.optString("outAmount", "0"),
                    priceImpactPct = j.optString("priceImpactPct", "0").toDoubleOrNull() ?: 0.0,
                    slippageBps = j.optInt("slippageBps", cleanSlippage),
                    routeLabels = routes,
                    rawQuoteJson = rawQuote,
                    fetchedAtMs = System.currentTimeMillis(),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Jupiter quote unavailable")
    }

    suspend fun simulateRoundTrip(
        proxyBaseUrl: String,
        mint: String,
        solAmount: Double = 0.1,
    ): RoundTripSimResult = withContext(Dispatchers.IO) {
        val enc = URLEncoder.encode(mint.trim(), "UTF-8")
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpGet(
                    "$proxy/api/v1/simulate-roundtrip?mint=$enc&sol=$solAmount",
                    timeoutMs = 10_000,
                )
                parseRoundTripSim(JSONObject(raw))
                    ?: throw IllegalStateException("Invalid simulation response")
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Round-trip simulation unavailable")
    }

    suspend fun loadPaginatedMarkets(
        proxyBaseUrl: String,
        tab: FeedTab,
        page: Int = 1,
        duration: TrendingDuration = TrendingDuration.H24,
    ): PaginatedMarketsPage = withContext(Dispatchers.IO) {
        val safePage = page.coerceIn(1, 10)
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 3_500 else 10_000
                val raw = httpGet(
                    "$proxy/api/v1/markets?tab=${tab.apiValue}&page=$safePage&duration=${duration.apiValue}",
                    timeoutMs = timeout,
                )
                val j = JSONObject(raw)
                val items = parseProxyPools(j.optJSONArray("items") ?: JSONArray())
                val stocks = parseStocks(j.optJSONArray("stocks"))
                PaginatedMarketsPage(
                    tab = tab,
                    duration = duration,
                    page = j.optInt("page", safePage),
                    hasMore = j.optBoolean("hasMore", false),
                    items = items,
                    stocks = stocks,
                    fetchedAt = j.optString("fetchedAt", Instant.now().toString()),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        // Public GeckoTerminal fallback if proxy unreachable
        if (tab == FeedTab.NEW_POOLS) {
            val raw = httpGet("$GECKOTERMINAL_PUBLIC/networks/solana/new_pools?include=base_token,dex&page=$safePage", 10_000)
            val pools = parseGeckoTerminalPoolList(JSONObject(raw))
            return@withContext PaginatedMarketsPage(tab, duration, safePage, pools.size >= 15 && safePage < 10, pools, emptyList(), Instant.now().toString())
        }
        if (tab == FeedTab.TOP_VOLUME) {
            val raw = httpGet("$GECKOTERMINAL_PUBLIC/networks/solana/pools?include=base_token,dex&sort=h24_volume_usd_desc&page=$safePage", 10_000)
            val pools = parseGeckoTerminalPoolList(JSONObject(raw))
            return@withContext PaginatedMarketsPage(tab, duration, safePage, pools.size >= 15 && safePage < 10, pools, emptyList(), Instant.now().toString())
        }
        val pools = fetchPublicTrendingPools()
        PaginatedMarketsPage(tab, duration, safePage, false, pools, emptyList(), Instant.now().toString())
    }

    suspend fun fetchBatchPrices(
        proxyBaseUrl: String,
        mints: List<String>,
    ): Map<String, Pair<Double, Double?>> = withContext(Dispatchers.IO) {
        val clean = mints.map { it.trim() }.filter { it.length in 32..44 }.distinct().take(50)
        if (clean.isEmpty()) return@withContext emptyMap()
        val encoded = URLEncoder.encode(clean.joinToString(","), "UTF-8")
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpGet("$proxy/api/v1/prices?mints=$encoded", timeoutMs = 6_000)
                val pricesObj = JSONObject(raw).optJSONObject("prices") ?: return@runCatching emptyMap<String, Pair<Double, Double?>>()
                val out = linkedMapOf<String, Pair<Double, Double?>>()
                val keys = pricesObj.keys()
                while (keys.hasNext()) {
                    val m = keys.next()
                    val item = pricesObj.optJSONObject(m) ?: continue
                    val p = item.optDouble("priceUsd", 0.0)
                    if (p > 0.0 && p.isFinite()) {
                        val c = if (item.isNull("change24h")) null else item.optDouble("change24h").takeIf { it.isFinite() }
                        out[m] = p to c
                    }
                }
                out
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        emptyMap()
    }

    suspend fun fetchMultiTokenSnapshots(
        proxyBaseUrl: String,
        mints: List<String>,
        network: String = "mainnet",
    ): Map<String, TokenLiquiditySnapshot> = withContext(Dispatchers.IO) {
        val clean = mints.map { it.trim() }.filter { it.length in 32..44 }.distinct().take(30)
        if (clean.isEmpty()) return@withContext emptyMap()
        val encoded = URLEncoder.encode(clean.joinToString(","), "UTF-8")
        val cleanNet = if (network == "devnet") "devnet" else "mainnet"
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpGet("$proxy/api/v1/tokens/multi?mints=$encoded&network=$cleanNet", timeoutMs = 8_000)
                val arr = JSONObject(raw).optJSONArray("tokens") ?: return@runCatching emptyMap<String, TokenLiquiditySnapshot>()
                val out = linkedMapOf<String, TokenLiquiditySnapshot>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val m = o.optString("mint").trim()
                    if (m.isBlank()) continue
                    val riskScore = o.optInt("riskScore", 0).coerceIn(0, 100)
                    val parsedLevel = runCatching {
                        RiskLevel.valueOf(o.optString("riskLevel", "").trim().uppercase())
                    }.getOrElse {
                        when {
                            riskScore >= 75 -> RiskLevel.CRITICAL
                            riskScore >= 50 -> RiskLevel.HIGH
                            riskScore >= 25 -> RiskLevel.MODERATE
                            else -> RiskLevel.LOW
                        }
                    }
                    out[m] = TokenLiquiditySnapshot(
                        mint = m,
                        priceUsd = o.optDouble("priceUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        liquidityUsd = o.optDouble("liquidityUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        riskScore = riskScore,
                        symbol = o.optString("symbol").trim().takeIf { it.isNotBlank() && it != "null" },
                        name = o.optString("name").trim().takeIf { it.isNotBlank() && it != "null" },
                        imageUrl = cleanImageUrl(o.optString("imageUrl")),
                        priceChange24h = o.optDouble("priceChange24h", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        volume24hUsd = o.optDouble("volume24hUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        fdvUsd = o.optDouble("fdvUsd", o.optDouble("marketCapUsd", 0.0)).takeIf { it.isFinite() } ?: 0.0,
                        healthScore = o.optInt("healthScore", (100 - riskScore).coerceIn(0, 100)).coerceIn(0, 100),
                        riskLevel = parsedLevel,
                    )
                }
                out
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        emptyMap()
    }

    suspend fun buildJupiterSwapTx(
        proxyBaseUrl: String,
        rawQuoteJson: String,
        userPublicKey: String,
        cluster: String = "mainnet",
    ): JupiterSwapTxResult = withContext(Dispatchers.IO) {
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val endpoint = if (cleanCluster == "devnet") "/api/v1/devnet/swap/build" else "/api/v1/swap/build"
        val quoteObj = JSONObject(rawQuoteJson)
        val payloadObj = JSONObject()
            .put("quoteResponse", quoteObj)
            .put("userPublicKey", userPublicKey.trim())
            .put("cluster", cleanCluster)

        if (cleanCluster == "devnet") {
            val rpc = SolanaRpcClient()
            val swapKind = quoteObj.optString("swapKind").trim()
            val devnetMint = quoteObj.optString("devnetMint").trim()
            val inDevnetMint = quoteObj.optString("inDevnetMint").trim()
            val outDevnetMint = quoteObj.optString("outDevnetMint").trim()
            val vaultPub = quoteObj.optString("vaultPublicKey").trim()
            val blockhash = rpc.getLatestBlockhash(SolanaRpcClient.DEVNET_RPC)
            val vaultLamports = rpc.getLamportsBalance(vaultPub, SolanaRpcClient.DEVNET_RPC)
            val devState = JSONObject()
                .put("recentBlockhash", blockhash)
                .put("vaultLamports", vaultLamports.toString())
            if (swapKind == "spl_to_spl" || (inDevnetMint.isNotBlank() && outDevnetMint.isNotBlank())) {
                val inExists = rpc.isSplMintInitialized(inDevnetMint, SolanaRpcClient.DEVNET_RPC)
                val outExists = rpc.isSplMintInitialized(outDevnetMint, SolanaRpcClient.DEVNET_RPC)
                devState
                    .put("inMintExists", inExists)
                    .put("outMintExists", outExists)
                    .put("mintExists", outExists)
            } else {
                val mintExists = rpc.isSplMintInitialized(devnetMint, SolanaRpcClient.DEVNET_RPC)
                devState.put("mintExists", mintExists)
            }
            payloadObj.put("clientDevnetState", devState)
        }
        val payload = payloadObj.toString()
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpPost("$proxy$endpoint", payload, timeoutMs = 14_000)
                val j = JSONObject(raw)
                JupiterSwapTxResult(
                    swapTransactionBase64 = j.getString("swapTransaction"),
                    lastValidBlockHeight = j.optLong("lastValidBlockHeight", 0L),
                    devnetMint = j.optString("devnetMint", "").trim().takeIf { it.length in 32..44 },
                    mainnetMint = j.optString("mainnetMint", "").trim().takeIf { it.length in 32..44 },
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Swap transaction builder unavailable")
    }

    private fun parseImpersonatorComparison(obj: JSONObject?): CanonicalTokenComparison? {
        if (obj == null) return null
        val officialMint = obj.optString("officialMint").trim()
        if (officialMint.isBlank()) return null
        return CanonicalTokenComparison(
            officialMint = officialMint,
            symbol = obj.optString("symbol", "TOKEN"),
            name = obj.optString("name", "Official Token"),
            imageUrl = cleanImageUrl(obj.optString("imageUrl")),
            priceUsd = obj.optDouble("priceUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
            liquidityUsd = obj.optDouble("liquidityUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
            fdvUsd = obj.optDouble("fdvUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
            reason = obj.optString("reason", ""),
        )
    }

    suspend fun fetchLstEarnOptions(proxyBaseUrl: String): LstEarnBundle = withContext(Dispatchers.IO) {
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpGet("$proxy/api/v1/earn/lst", timeoutMs = 10_000)
                val j = JSONObject(raw)
                val arr = j.optJSONArray("options") ?: JSONArray()
                val options = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val mint = o.optString("mint").trim()
                        if (mint.isBlank()) continue
                        add(
                            LstEarnOption(
                                mint = mint,
                                symbol = o.optString("symbol", "LST"),
                                name = o.optString("name", "Staked SOL"),
                                protocol = o.optString("protocol", "Solana Stake Pool"),
                                imageUrl = cleanImageUrl(o.optString("imageUrl")),
                                apyPct = o.optDouble("apyPct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                apySource = o.optString("apySource", "Solana Stake Pool"),
                                priceUsd = o.optDouble("priceUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                solExchangeRate = o.optDouble("solExchangeRate", 1.0).takeIf { it.isFinite() } ?: 1.0,
                                liquidityUsd = o.optDouble("liquidityUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                fdvUsd = o.optDouble("fdvUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                highlight = o.optString("highlight", ""),
                            ),
                        )
                    }
                }
                LstEarnBundle(
                    solPriceUsd = j.optDouble("solPriceUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    options = options,
                    updatedAt = j.optString("updatedAt", ""),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Liquid staking yields unavailable")
    }

    suspend fun inspectSolanaLink(
        proxyBaseUrl: String,
        targetUrl: String,
        walletAddress: String? = null,
    ): LinkInspectionReport = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("url", targetUrl.trim())
            .apply {
                if (!walletAddress.isNullOrBlank()) put("walletAddress", walletAddress.trim())
            }
            .toString()
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpPost("$proxy/api/v1/security/inspect-link", payload, timeoutMs = 12_000)
                val j = JSONObject(raw)
                val statusStr = j.optString("domainStatus", "UNVERIFIED_EXTERNAL")
                val domainStatus = runCatching { DomainTrustStatus.valueOf(statusStr) }
                    .getOrDefault(DomainTrustStatus.UNVERIFIED_EXTERNAL)
                val metaObj = j.optJSONObject("actionMeta")
                val actionMeta = metaObj?.let {
                    LinkActionMetadata(
                        title = it.optString("title", ""),
                        description = it.optString("description", ""),
                        label = it.optString("label", "Action"),
                        iconUrl = cleanImageUrl(it.optString("iconUrl")),
                    )
                }
                val txObj = j.optJSONObject("txInspection")
                val txInspection = txObj?.let { tx ->
                    val progsArr = tx.optJSONArray("programLabels") ?: JSONArray()
                    val unkArr = tx.optJSONArray("unknownProgramIds") ?: JSONArray()
                    LinkTxInspection(
                        programLabels = (0 until progsArr.length()).mapNotNull { idx -> progsArr.optString(idx).takeIf { s -> s.isNotBlank() } },
                        unknownProgramIds = (0 until unkArr.length()).mapNotNull { idx -> unkArr.optString(idx).takeIf { s -> s.isNotBlank() } },
                        hasTokenApprove = tx.optBoolean("hasTokenApprove", false),
                        hasSetAuthority = tx.optBoolean("hasSetAuthority", false),
                        requiredSignatures = tx.optInt("requiredSignatures", 1),
                        simulationSucceeded = if (tx.isNull("simulationSucceeded")) null else tx.optBoolean("simulationSucceeded"),
                        simulationError = if (tx.isNull("simulationError")) null else tx.optString("simulationError").takeIf { s -> s.isNotBlank() },
                    )
                }
                LinkInspectionReport(
                    inputUrl = j.optString("inputUrl", targetUrl),
                    targetUrl = j.optString("targetUrl", targetUrl),
                    hostname = j.optString("hostname", ""),
                    matchedOfficialBrand = if (j.isNull("matchedOfficialBrand")) null else j.optString("matchedOfficialBrand").takeIf { it.isNotBlank() },
                    matchedOfficialDomain = if (j.isNull("matchedOfficialDomain")) null else j.optString("matchedOfficialDomain").takeIf { it.isNotBlank() },
                    domainStatus = domainStatus,
                    isBlinkOrAction = j.optBoolean("isBlinkOrAction", false),
                    riskScore = j.optInt("riskScore", 50),
                    riskLevel = parseRiskLevel(j.optString("riskLevel", "MODERATE")),
                    verdictTitle = j.optString("verdictTitle", "Link inspection complete"),
                    verdictSummary = j.optString("verdictSummary", ""),
                    actionMeta = actionMeta,
                    txInspection = txInspection,
                    checks = parseSecurityChecks(j.optJSONArray("checks")),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Link firewall unavailable")
    }

    suspend fun requestDevnetFaucet(
        proxyBaseUrl: String,
        address: String,
    ): Pair<Double, String> = withContext(Dispatchers.IO) {
        val payload = JSONObject().put("address", address.trim()).toString()
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpPost("$proxy/api/v1/devnet/faucet", payload, timeoutMs = 14_000)
                val j = JSONObject(raw)
                val amt = j.optDouble("amountSol", 1.0).takeIf { it > 0.0 } ?: 0.25
                val sig = j.optString("signature", "")
                amt to sig
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Devnet faucet unavailable")
    }

    suspend fun loadFeed(proxyBaseUrl: String, tab: FeedTab): FeedBundle = withContext(Dispatchers.IO) {
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 3_000 else 10_000
                val raw = httpGet("$proxy/api/v1/feed?tab=${tab.apiValue}", timeoutMs = timeout)
                val j = JSONObject(raw)
                val pools = parseProxyPools(j.optJSONArray("pools") ?: JSONArray())
                val stocks = parseStocks(j.optJSONArray("stocks"))
                FeedBundle(tab, pools, stocks)
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        if (tab == FeedTab.NEW_POOLS) {
            val raw = httpGet("$GECKOTERMINAL_PUBLIC/networks/solana/new_pools?include=base_token,dex&page=1", 10_000)
            return@withContext FeedBundle(tab, parseGeckoTerminalPoolList(JSONObject(raw)), emptyList())
        }
        FeedBundle(tab, fetchPublicTrendingPools(), emptyList())
    }

    suspend fun loadFxRates(proxyBaseUrl: String): FxRatesBundle = withContext(Dispatchers.IO) {
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val raw = httpGet("$proxy/api/v1/fx", timeoutMs = 8_000)
                val j = JSONObject(raw)
                val curArr = j.optJSONArray("currencies") ?: JSONArray()
                val currencies = buildList {
                    for (i in 0 until curArr.length()) add(curArr.getString(i))
                }.ifEmpty { listOf("USD", "IDR", "EUR", "JPY", "SGD", "GBP") }
                val tokArr = j.optJSONArray("tokens") ?: JSONArray()
                val tokens = buildList {
                    for (i in 0 until tokArr.length()) {
                        val t = tokArr.getJSONObject(i)
                        val pObj = t.optJSONObject("prices") ?: JSONObject()
                        val priceMap = linkedMapOf<String, Double>()
                        val keys = pObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            priceMap[k.uppercase()] = pObj.optDouble(k, 0.0)
                        }
                        add(
                            FxTokenRate(
                                coinId = t.optString("coinId"),
                                symbol = t.optString("symbol"),
                                name = t.optString("name"),
                                mint = t.optString("mint"),
                                imageUrl = cleanImageUrl(t.optString("imageUrl")),
                                prices = priceMap,
                                change24hUsd = t.optDouble("change24hUsd", 0.0),
                            ),
                        )
                    }
                }
                FxRatesBundle(
                    currencies = currencies,
                    tokens = tokens,
                    updatedAt = j.optString("updatedAt", ""),
                    attribution = j.optString("attribution", "Data by CoinGecko"),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        FxRatesBundle()
    }

    suspend fun resolveSkrForward(proxyBaseUrl: String, name: String): SkrResolution =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(name.trim(), "UTF-8")
            for (proxy in candidateProxies(proxyBaseUrl)) {
                val res = runCatching {
                    val raw = httpGet("$proxy/api/v1/skr/resolve?name=$encoded", timeoutMs = 8_000)
                    val j = JSONObject(raw)
                    SkrResolution(
                        domain = j.optString("domain", name),
                        address = if (j.isNull("address")) null else j.optString("address").takeIf { it.isNotBlank() },
                        expiresAt = if (j.isNull("expiresAt")) null else j.optString("expiresAt"),
                    )
                }
                if (res.isSuccess) return@withContext res.getOrThrow()
                if (isNonRetryableClientError(res.exceptionOrNull())) break
            }
            SkrResolution(domain = name, address = null)
        }

    suspend fun resolveSkrReverse(proxyBaseUrl: String, address: String): String? =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(address.trim(), "UTF-8")
            for (proxy in candidateProxies(proxyBaseUrl)) {
                val res = runCatching {
                    val raw = httpGet("$proxy/api/v1/skr/reverse?address=$encoded", timeoutMs = 8_000)
                    val j = JSONObject(raw)
                    if (j.isNull("domain")) null else j.optString("domain").takeIf { it.isNotBlank() }
                }
                if (res.isSuccess) return@withContext res.getOrThrow()
                if (isNonRetryableClientError(res.exceptionOrNull())) break
            }
            null
        }

    suspend fun searchPools(proxyBaseUrl: String, query: String): List<PoolRadarItem> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            for (proxy in candidateProxies(proxyBaseUrl)) {
                val res = runCatching {
                    val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 3_000 else 8_000
                    val raw = httpGet("$proxy/api/v1/search?q=$encoded", timeoutMs = timeout)
                    parseProxyPools(JSONObject(raw).getJSONArray("pools"))
                }
                if (res.isSuccess) return@withContext res.getOrThrow()
                if (isNonRetryableClientError(res.exceptionOrNull())) break
            }
            val raw = httpGet(
                "$GECKOTERMINAL_PUBLIC/search/pools?query=$encoded&network=solana&include=base_token,dex",
                timeoutMs = 10_000,
            )
            parseGeckoTerminalPoolList(JSONObject(raw))
        }

    suspend fun scanWalletXray(
        proxyBaseUrl: String,
        address: String,
        network: String = "mainnet",
        localDevnetMirrors: Map<String, String> = emptyMap(),
        candidateMainnetMints: Collection<String> = emptyList(),
        knownTokenMeta: Map<String, Triple<String, Double, String?>> = emptyMap(),
        onLearnedDevnetMirror: ((String, String) -> Unit)? = null,
    ): WalletXrayResult = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        val encoded = URLEncoder.encode(cleanAddr, "UTF-8")
        val proxies = candidateProxies(proxyBaseUrl)

        if (network != "devnet") {
            for (proxy in proxies) {
                val attempt = runCatching {
                    val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 6_000 else 15_000
                    val raw = httpGet("$proxy/api/v1/wallet/$encoded/xray?network=$network", timeoutMs = timeout)
                    parseWalletXrayResponse(JSONObject(raw), cleanAddr, network)
                }
                if (attempt.isSuccess) {
                    return@withContext attempt.getOrThrow()
                }
                if (isNonRetryableClientError(attempt.exceptionOrNull())) break
            }
        }

        val rpc = SolanaRpcClient()
        val rpcUrl = if (network == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
        val solRes = runCatching { rpc.getSolBalance(cleanAddr, rpcUrl) }
        val splRes = runCatching { rpc.getSplTokenBalances(cleanAddr, rpcUrl) }
        // CRITICAL: Never fabricate a fake $0.00 / 0-token wallet when RPC fails!
        if (solRes.isFailure || splRes.isFailure) {
            val cause = solRes.exceptionOrNull() ?: splRes.exceptionOrNull()
            throw IllegalStateException(
                cause?.message?.takeIf { it.isNotBlank() } ?: "Could not load wallet holdings right now",
                cause,
            )
        }
        val solBal = solRes.getOrThrow()
        val rawSplBalances = splRes.getOrThrow()
        val mirrorMap = linkedMapOf<String, String>()
        if (network == "devnet" && rawSplBalances.isNotEmpty()) {
            runCatching {
                mirrorMap.putAll(
                    rpc.resolveDevnetMirrorMints(
                        devnetMints = rawSplBalances.keys,
                        rpcUrl = rpcUrl,
                        localKnownMirrors = localDevnetMirrors,
                        candidateMainnetMints = candidateMainnetMints,
                    ),
                )
            }
            val stillUnresolved = rawSplBalances.keys.filter { it !in mirrorMap }
            if (stillUnresolved.isNotEmpty()) {
                val remoteCandidates = LinkedHashSet<String>()
                for (proxy in proxies) {
                    val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 2_500 else 5_000
                    for (tab in listOf("trending", "top_volume")) {
                        runCatching {
                            val raw = httpGet("$proxy/api/v1/feed?tab=$tab&page=1", timeoutMs = timeout)
                            val arr = JSONObject(raw).optJSONArray("pools") ?: JSONArray()
                            for (i in 0 until arr.length()) {
                                val addr = arr.optJSONObject(i)?.optString("tokenAddress")?.trim().orEmpty()
                                if (addr.length in 32..44) remoteCandidates += addr
                            }
                        }
                    }
                    if (remoteCandidates.isNotEmpty()) break
                }
                if (remoteCandidates.isNotEmpty()) {
                    runCatching {
                        mirrorMap.putAll(
                            rpc.resolveDevnetMirrorMints(
                                devnetMints = stillUnresolved,
                                rpcUrl = rpcUrl,
                                localKnownMirrors = localDevnetMirrors,
                                candidateMainnetMints = remoteCandidates,
                            ),
                        )
                    }
                }
            }
        }
        mirrorMap.forEach { (devMint, mainMint) ->
            if (localDevnetMirrors[devMint] != mainMint) {
                onLearnedDevnetMirror?.invoke(devMint, mainMint)
            }
        }
        val splBalances = linkedMapOf<String, Double>()
        for ((rawMint, bal) in rawSplBalances) {
            val canonical = mirrorMap[rawMint] ?: rawMint
            splBalances[canonical] = (splBalances[canonical] ?: 0.0) + bal
        }

        val prioritizedMints = buildList {
            splBalances.keys.filter { it in PRIORITY_SPL_MINTS }.forEach { add(it) }
            splBalances.keys.filter { it !in PRIORITY_SPL_MINTS }.forEach { add(it) }
        }.take(150)

        var market: MarketOverview? = null
        val multiTokens = linkedMapOf<String, JSONObject>()

        for (proxy in proxies) {
            val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 3_000 else 10_000
            if (market == null) {
                market = runCatching {
                    parseProxyMarket(JSONObject(httpGet("$proxy/api/v1/market", timeoutMs = timeout)))
                }.getOrNull()
            }
            if (prioritizedMints.isNotEmpty() && multiTokens.isEmpty()) {
                for (chunk in prioritizedMints.chunked(30)) {
                    runCatching {
                        val mintsParam = URLEncoder.encode(chunk.joinToString(","), "UTF-8")
                        val raw = httpGet("$proxy/api/v1/tokens/multi?mints=$mintsParam", timeoutMs = timeout)
                        val arr = JSONObject(raw).optJSONArray("tokens") ?: JSONArray()
                        for (i in 0 until arr.length()) {
                            val o = arr.getJSONObject(i)
                            val m = o.optString("mint")
                            if (m.isNotBlank()) multiTokens[m] = o
                        }
                    }
                }
            }
            if (market != null && (prioritizedMints.isEmpty() || multiTokens.isNotEmpty())) break
        }

        val resolvedMarket = market ?: fetchPublicMarket()
        val solVal = solBal * resolvedMarket.solPriceUsd
        val holdings = mutableListOf<WalletHoldingXray>()

        if (solBal > 0.0) {
            holdings += WalletHoldingXray(
                mint = "So11111111111111111111111111111111111111112",
                symbol = "SOL",
                name = "Solana",
                imageUrl = resolvedMarket.solImageUrl,
                decimals = 9,
                balance = solBal,
                priceUsd = resolvedMarket.solPriceUsd,
                valueUsd = solVal,
                priceChange24h = resolvedMarket.solChange24h,
                liquidityUsd = resolvedMarket.solVolume24hUsd,
                riskScore = 0,
                healthScore = 100,
                riskLevel = RiskLevel.LOW,
                isNativeSol = true,
            )
        }

        for ((mint, balance) in splBalances) {
            val t = multiTokens[mint]
            val localMeta = knownTokenMeta[mint]
            val priceUsd = (t?.optDouble("priceUsd", 0.0)?.takeIf { it.isFinite() && it > 0.0 })
                ?: (localMeta?.second?.takeIf { it.isFinite() && it > 0.0 })
                ?: 0.0
            val valueUsd = if (priceUsd > 0.0) balance * priceUsd else 0.0
            if (network != "devnet" && priceUsd > 0.0 && valueUsd < 0.05) continue
            val symbol = t?.optString("symbol")?.takeIf { it.isNotBlank() }
                ?: localMeta?.first?.takeIf { it.isNotBlank() }
                ?: mint.take(4).uppercase(Locale.US)
            val name = t?.optString("name")?.takeIf { it.isNotBlank() }
                ?: if (localMeta != null) localMeta.first else "Solana SPL Token"
            val img = cleanImageUrl(t?.optString("imageUrl")) ?: localMeta?.third
            holdings += WalletHoldingXray(
                mint = mint,
                symbol = symbol,
                name = name,
                imageUrl = img,
                balance = balance,
                priceUsd = priceUsd,
                valueUsd = valueUsd,
                priceChange24h = t?.optDouble("priceChange24h", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
                liquidityUsd = t?.optDouble("liquidityUsd", 0.0)?.takeIf { it.isFinite() } ?: 0.0,
                riskScore = t?.optInt("riskScore", if (priceUsd > 0.0) 0 else 35) ?: if (priceUsd > 0.0) 0 else 35,
                healthScore = t?.optInt("healthScore", if (priceUsd > 0.0) 100 else 65) ?: if (priceUsd > 0.0) 100 else 65,
                riskLevel = parseRiskLevel(t?.optString("riskLevel", if (priceUsd > 0.0) "LOW" else "MODERATE") ?: "MODERATE"),
                isNativeSol = false,
            )
        }

        val topHoldings = holdings.sortedByDescending { it.valueUsd }.take(150)
        val totalValueUsd = topHoldings.sumOf { it.valueUsd }
        val (change24hUsd, change24hPct) = computePortfolioChange24h(topHoldings, totalValueUsd)
        val weightedHealth = if (totalValueUsd > 0.0) {
            kotlin.math.round(topHoldings.sumOf { it.healthScore * (it.valueUsd / totalValueUsd) }).toInt()
        } else {
            100
        }
        val highRiskCount = topHoldings.count {
            it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL
        }
        val finalHealth = when {
            highRiskCount >= 2 -> minOf(weightedHealth, 78)
            highRiskCount == 1 -> minOf(weightedHealth, 86)
            else -> weightedHealth
        }

        WalletXrayResult(
            address = cleanAddr,
            network = network,
            solBalance = solBal,
            solValueUsd = solVal,
            totalValueUsd = totalValueUsd,
            change24hUsd = change24hUsd,
            change24hPct = change24hPct,
            portfolioHealthScore = finalHealth,
            highRiskCount = highRiskCount,
            tokenCount = topHoldings.size,
            holdings = topHoldings,
            attribution = ATTRIBUTION,
        )
    }

    suspend fun fetchWalletHistory(
        proxyBaseUrl: String,
        address: String,
        network: String = "mainnet",
        limit: Int = 12,
        before: String? = null,
    ): WalletHistoryPage = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        val encoded = URLEncoder.encode(cleanAddr, "UTF-8")
        val beforeQuery = if (!before.isNullOrBlank()) "&before=${URLEncoder.encode(before.trim(), "UTF-8")}" else ""
        val proxies = candidateProxies(proxyBaseUrl)

        var lastError: Throwable? = null
        for (proxy in proxies) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 8_000 else 25_000
                val raw = httpGet(
                    "$proxy/api/v1/wallet/$encoded/history?network=$network&limit=$limit$beforeQuery",
                    timeoutMs = timeout,
                )
                val root = JSONObject(raw)
                val arr = root.optJSONArray("items") ?: JSONArray()
                val items = buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        val kind = runCatching {
                            WalletTxKind.valueOf(o.optString("kind", "CONTRACT").uppercase())
                        }.getOrDefault(WalletTxKind.CONTRACT)
                        add(
                            WalletHistoryItem(
                                signature = o.optString("signature"),
                                blockTimeMs = o.optLong("blockTimeMs", System.currentTimeMillis()),
                                status = o.optString("status", "Confirmed"),
                                kind = kind,
                                title = o.optString("title", "Solana transaction"),
                                subtitle = o.optString("subtitle", ""),
                                primarySymbol = o.optString("primarySymbol", "SOL"),
                                primaryMint = o.optString("primaryMint").takeIf { it.isNotBlank() && it != "null" },
                                primaryImageUrl = cleanImageUrl(o.optString("primaryImageUrl")),
                                primaryDelta = o.optDouble("primaryDelta", 0.0),
                                primaryUsdValue = if (o.isNull("primaryUsdValue")) null else o.optDouble("primaryUsdValue"),
                                secondarySymbol = o.optString("secondarySymbol").takeIf { it.isNotBlank() && it != "null" },
                                secondaryMint = o.optString("secondaryMint").takeIf { it.isNotBlank() && it != "null" },
                                secondaryDelta = if (o.isNull("secondaryDelta")) null else o.optDouble("secondaryDelta"),
                                counterparty = o.optString("counterparty").takeIf { it.isNotBlank() && it != "null" },
                                protocol = o.optString("protocol").takeIf { it.isNotBlank() && it != "null" },
                                feeSol = o.optDouble("feeSol", 0.000005),
                                memo = o.optString("memo").takeIf { it.isNotBlank() && it != "null" },
                                network = o.optString("network", network),
                                explorerUrl = o.optString("explorerUrl").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                }
                WalletHistoryPage(
                    address = root.optString("address", cleanAddr),
                    network = root.optString("network", network),
                    items = items,
                    nextBefore = root.optString("nextBefore").takeIf { it.isNotBlank() && it != "null" },
                    hasMore = root.optBoolean("hasMore", false),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastError = res.exceptionOrNull()
            if (isNonRetryableClientError(lastError)) break
        }
        throw lastError ?: IllegalStateException("Could not load wallet history")
    }

    suspend fun fetchWalletWatchFeed(
        proxyBaseUrl: String,
        wallets: List<WatchedWallet>,
        network: String = "mainnet",
        limitPerWallet: Int = 12,
    ): WalletWatchFeedBundle = withContext(Dispatchers.IO) {
        val uniqueWallets = wallets
            .filter { it.address.isNotBlank() }
            .distinctBy { it.address.trim() }
        if (uniqueWallets.isEmpty()) {
            return@withContext WalletWatchFeedBundle(
                network = network,
                cursors = emptyList(),
                events = emptyList(),
            )
        }

        // Chunk arbitrarily large watch lists into batches of 16 so there is no artificial wallet limit
        val allCursors = mutableListOf<WatchedWalletCursor>()
        val allEvents = mutableListOf<WatchedWalletEvent>()
        val seenEventIds = hashSetOf<String>()
        var lastChunkError: Throwable? = null
        var anyChunkSucceeded = false

        for (chunk in uniqueWallets.chunked(16)) {
            val res = runCatching {
                fetchWalletWatchFeedChunk(
                    proxyBaseUrl = proxyBaseUrl,
                    wallets = chunk,
                    network = network,
                    limitPerWallet = limitPerWallet,
                )
            }
            if (res.isSuccess) {
                anyChunkSucceeded = true
                val bundle = res.getOrThrow()
                allCursors += bundle.cursors
                bundle.events.forEach { ev ->
                    val dedupKey = "${ev.walletAddress}_${ev.signature}"
                    if (seenEventIds.add(dedupKey)) {
                        allEvents += ev
                    }
                }
            } else {
                lastChunkError = res.exceptionOrNull()
            }
        }

        if (!anyChunkSucceeded && lastChunkError != null) {
            throw lastChunkError
        }

        allEvents.sortByDescending { it.blockTimeMs }
        WalletWatchFeedBundle(
            network = if (network == "devnet") "devnet" else "mainnet",
            cursors = allCursors,
            events = allEvents.take(120),
        )
    }

    private suspend fun fetchWalletWatchFeedChunk(
        proxyBaseUrl: String,
        wallets: List<WatchedWallet>,
        network: String = "mainnet",
        limitPerWallet: Int = 12,
    ): WalletWatchFeedBundle {
        val walletsArr = JSONArray()
        wallets.forEach { w ->
            walletsArr.put(
                JSONObject()
                    .put("address", w.address.trim())
                    .put("label", w.label.ifBlank { JSONObject.NULL })
                    .put("mode", w.mode.apiValue)
                    .put("minUsd", w.minUsd)
                    .put("isOwnWallet", w.isOwnWallet),
            )
        }
        val payload = JSONObject()
            .put("wallets", walletsArr)
            .put("network", if (network == "devnet") "devnet" else "mainnet")
            .put("limitPerWallet", limitPerWallet.coerceIn(6, 18))
            .toString()

        var lastError: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 8_000 else 22_000
                val raw = httpPost(
                    "$proxy/api/v1/wallets/watch-feed",
                    jsonBody = payload,
                    timeoutMs = timeout,
                )
                val root = JSONObject(raw)
                val cursorsArr = root.optJSONArray("cursors") ?: JSONArray()
                val cursors = buildList {
                    for (i in 0 until cursorsArr.length()) {
                        val c = cursorsArr.optJSONObject(i) ?: continue
                        val addr = c.optString("address").trim()
                        if (addr.isBlank()) continue
                        add(
                            WatchedWalletCursor(
                                address = addr,
                                latestSignature = c.optString("latestSignature").takeIf { it.isNotBlank() && it != "null" },
                                latestBlockTimeMs = c.optLong("latestBlockTimeMs", 0L),
                                eventCount = c.optInt("eventCount", 0),
                            ),
                        )
                    }
                }
                val eventsArr = root.optJSONArray("events") ?: JSONArray()
                val events = buildList {
                    for (i in 0 until eventsArr.length()) {
                        val o = eventsArr.optJSONObject(i) ?: continue
                        val actionKind = runCatching {
                            WatchedActionKind.valueOf(o.optString("actionKind", "BUY").uppercase())
                        }.getOrDefault(WatchedActionKind.BUY)
                        val safetyObj = o.optJSONObject("safety")
                        val safety = safetyObj?.let { s ->
                            WatchedTokenSafety(
                                mint = s.optString("mint"),
                                symbol = s.optString("symbol"),
                                verdict = runCatching {
                                    WatchedSafetyVerdict.valueOf(s.optString("verdict", "CAUTION").uppercase())
                                }.getOrDefault(WatchedSafetyVerdict.CAUTION),
                                riskLevel = runCatching {
                                    RiskLevel.valueOf(s.optString("riskLevel", "MODERATE").uppercase())
                                }.getOrDefault(RiskLevel.MODERATE),
                                riskScore = s.optInt("riskScore", 0),
                                liquidityUsd = s.optDouble("liquidityUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                marketCapUsd = s.optDouble("marketCapUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                canSell = s.optBoolean("canSell", true),
                                roundTripLossPct = if (s.isNull("roundTripLossPct")) null else s.optDouble("roundTripLossPct").takeIf { it.isFinite() },
                                summary = s.optString("summary"),
                            )
                        }
                        add(
                            WatchedWalletEvent(
                                id = o.optString("id"),
                                signature = o.optString("signature"),
                                blockTimeMs = o.optLong("blockTimeMs", 0L),
                                walletAddress = o.optString("walletAddress"),
                                walletLabel = o.optString("walletLabel").takeIf { it.isNotBlank() && it != "null" },
                                isOwnWallet = o.optBoolean("isOwnWallet", false),
                                actionKind = actionKind,
                                headline = o.optString("headline"),
                                detailLine = o.optString("detailLine"),
                                targetMint = o.optString("targetMint"),
                                targetSymbol = o.optString("targetSymbol", "TOKEN"),
                                targetImageUrl = o.optString("targetImageUrl").takeIf { it.isNotBlank() && it != "null" },
                                targetAmount = o.optDouble("targetAmount", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                quoteMint = o.optString("quoteMint").takeIf { it.isNotBlank() && it != "null" },
                                quoteSymbol = o.optString("quoteSymbol").takeIf { it.isNotBlank() && it != "null" },
                                quoteAmount = if (o.isNull("quoteAmount")) null else o.optDouble("quoteAmount").takeIf { it.isFinite() },
                                usdValue = if (o.isNull("usdValue")) null else o.optDouble("usdValue").takeIf { it.isFinite() },
                                protocol = o.optString("protocol").takeIf { it.isNotBlank() && it != "null" },
                                counterparty = o.optString("counterparty").takeIf { it.isNotBlank() && it != "null" },
                                explorerUrl = o.optString("explorerUrl"),
                                safety = safety,
                                allowQuickBuy = o.optBoolean("allowQuickBuy", false),
                            ),
                        )
                    }
                }
                WalletWatchFeedBundle(
                    network = root.optString("network", network),
                    cursors = cursors,
                    events = events,
                )
            }
            if (res.isSuccess) return res.getOrThrow()
            lastError = res.exceptionOrNull()
            if (isNonRetryableClientError(lastError)) break
        }
        throw lastError ?: IllegalStateException("Could not load watched wallet activity")
    }

    suspend fun auditToken(
        proxyBaseUrl: String,
        tokenAddress: String,
        timeframe: ChartTimeframe = ChartTimeframe.H24,
    ): TokenAuditResult = withContext(Dispatchers.IO) {
        val cleanAddr = tokenAddress.trim()
        val encoded = URLEncoder.encode(cleanAddr, "UTF-8")
        var lastProxyErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 6_000 else 12_000
                val raw = httpGet(
                    "$proxy/api/v1/token/$encoded?tf=${timeframe.apiValue}",
                    timeoutMs = timeout,
                )
                val j = JSONObject(raw)
                val pts = parseOhlcvPoints(j.optJSONArray("ohlcvPoints"))
                val closeList = parseDoubleList(j.optJSONArray("ohlcvClose"))
                TokenAuditResult(
                    tokenAddress = j.optString("tokenAddress", cleanAddr),
                    symbol = j.optString("symbol", "TOKEN"),
                    name = j.optString("name", cleanAddr),
                    imageUrl = cleanImageUrl(j.optString("imageUrl")),
                    priceUsd = j.optDouble("priceUsd", 0.0),
                    coingeckoGlobalPriceUsd = if (j.isNull("coingeckoGlobalPriceUsd")) null else j.optDouble("coingeckoGlobalPriceUsd"),
                    dexSpreadPct = if (j.isNull("dexSpreadPct")) null else j.optDouble("dexSpreadPct"),
                    priceChange5m = j.optDouble("priceChange5m", 0.0),
                    priceChange1h = j.optDouble("priceChange1h", 0.0),
                    priceChange6h = j.optDouble("priceChange6h", 0.0),
                    priceChange24h = j.optDouble("priceChange24h", 0.0),
                    totalLiquidityUsd = j.optDouble("totalLiquidityUsd", 0.0),
                    volume24hUsd = j.optDouble("volume24hUsd", 0.0),
                    fdvUsd = j.optDouble("fdvUsd", 0.0),
                    buys1h = j.optInt("buys1h", 0),
                    sells1h = j.optInt("sells1h", 0),
                    buys24h = j.optInt("buys24h", 0),
                    sells24h = j.optInt("sells24h", 0),
                    riskScore = j.optInt("riskScore", 0),
                    healthScore = j.optInt("healthScore", 100),
                    riskLevel = parseRiskLevel(j.optString("riskLevel", "LOW")),
                    signals = parseSignals(j.optJSONArray("signals")),
                    securityChecks = parseSecurityChecks(j.optJSONArray("securityChecks")),
                    sourcesStatus = parseSourcesHealth(j.optJSONObject("sourcesStatus")),
                    roundTripSim = parseRoundTripSim(j.optJSONObject("roundTripSim")),
                    holderDistribution = parseHolderDistribution(j.optJSONObject("holderDistribution")),
                    topPools = parseProxyPools(j.optJSONArray("topPools") ?: JSONArray()),
                    timeframe = timeframe,
                    ohlcvClose = closeList,
                    ohlcvPoints = pts,
                    security = parseSecurityInfo(j.optJSONObject("security")),
                    topHolders = parseTopHolders(j.optJSONArray("topHolders")),
                    holdersChart = parseHoldersChart(j.optJSONArray("holdersChart")),
                    recentTrades = parseRecentTrades(j.optJSONArray("recentTrades")),
                    impersonatorOf = parseImpersonatorComparison(j.optJSONObject("impersonatorOf")),
                    attribution = j.optString("attribution", ATTRIBUTION),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastProxyErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastProxyErr)) {
                // On definitive 404 (not an active token pool — e.g. wallet address), fail fast without retrying legacy worker or public GeckoTerminal
                if (lastProxyErr is ProxyHttpStatusException && lastProxyErr.statusCode == 404) {
                    throw lastProxyErr
                }
                break
            }
        }

        // Keyless public GeckoTerminal fallback
        val raw = httpGet(
            "$GECKOTERMINAL_PUBLIC/networks/solana/tokens/$encoded?include=top_pools",
            timeoutMs = 10_000,
        )
        val root = JSONObject(raw)
        val tokenRes = root.getJSONObject("data")
        val attr = tokenRes.getJSONObject("attributes")
        val tokenMap = mapOf(tokenRes.getString("id") to tokenRes)
        val pools = mutableListOf<PoolRadarItem>()
        val included = root.optJSONArray("included") ?: JSONArray()
        for (i in 0 until included.length()) {
            val item = included.getJSONObject(i)
            if (item.optString("type") == "pool") {
                pools += parseGeckoTerminalPool(item, tokenMap, emptyMap())
            }
        }
        val primary = pools.firstOrNull()
        val ohlcvPoints = mutableListOf<OhlcvPoint>()
        if (primary != null && primary.poolAddress.isNotBlank()) {
            runCatching {
                val tfSpec = when (timeframe) {
                    ChartTimeframe.H1 -> "minute?aggregate=5&limit=14"
                    ChartTimeframe.D7 -> "hour?aggregate=4&limit=42"
                    ChartTimeframe.D30 -> "day?aggregate=1&limit=30"
                    ChartTimeframe.H24 -> "hour?aggregate=1&limit=24"
                }
                val oRaw = httpGet(
                    "$GECKOTERMINAL_PUBLIC/networks/solana/pools/${URLEncoder.encode(primary.poolAddress, "UTF-8")}/ohlcv/$tfSpec",
                    timeoutMs = 8_000,
                )
                val rows = JSONObject(oRaw).optJSONObject("data")
                    ?.optJSONObject("attributes")
                    ?.optJSONArray("ohlcv_list") ?: JSONArray()
                for (i in rows.length() - 1 downTo 0) {
                    val row = rows.optJSONArray(i) ?: continue
                    val ts = row.optLong(0, 0L)
                    val cl = row.optDouble(4, 0.0)
                    if (cl > 0) ohlcvPoints += OhlcvPoint(ts, cl)
                }
            }
        }
        val totalLiq = pools.sumOf { it.liquidityUsd }
        val vol24 = attr.optJSONObject("volume_usd")?.optString("h24")?.toDoubleOrNull()
            ?: pools.sumOf { it.volume24hUsd }
        val price = attr.optString("price_usd").toDoubleOrNull() ?: primary?.priceUsd ?: 0.0
        val fdv = attr.optString("fdv_usd").toDoubleOrNull() ?: primary?.fdvUsd ?: 0.0
        val fallbackSym = attr.optString("symbol", primary?.symbol ?: "TOKEN")
        val assessment = RiskScorer.assess(
            liquidityUsd = if (totalLiq > 0) totalLiq else primary?.liquidityUsd ?: 0.0,
            volume24hUsd = vol24,
            fdvUsd = fdv,
            priceChange1h = primary?.priceChange1h ?: 0.0,
            priceChange24h = primary?.priceChange24h ?: 0.0,
            buys1h = primary?.buys1h ?: 0,
            sells1h = primary?.sells1h ?: 0,
            poolAgeHours = primary?.poolAgeHours,
            hasCoingeckoId = !attr.isNull("coingecko_coin_id") &&
                attr.optString("coingecko_coin_id").isNotBlank(),
            tokenAddress = cleanAddr,
            symbol = fallbackSym,
            priceUsd = price,
        )
        val close = if (ohlcvPoints.size >= 2) ohlcvPoints.map { it.closeUsd } else primary?.sparkline ?: emptyList()
        TokenAuditResult(
            tokenAddress = cleanAddr,
            symbol = attr.optString("symbol", primary?.symbol ?: "TOKEN"),
            name = attr.optString("name", primary?.name ?: cleanAddr),
            imageUrl = cleanImageUrl(attr.optString("image_url")) ?: primary?.imageUrl,
            priceUsd = price,
            priceChange24h = primary?.priceChange24h ?: 0.0,
            totalLiquidityUsd = totalLiq,
            volume24hUsd = vol24,
            fdvUsd = fdv,
            buys1h = pools.sumOf { it.buys1h },
            sells1h = pools.sumOf { it.sells1h },
            riskScore = assessment.riskScore,
            healthScore = assessment.healthScore,
            riskLevel = assessment.riskLevel,
            signals = assessment.signals,
            topPools = pools,
            timeframe = timeframe,
            ohlcvClose = close,
            ohlcvPoints = ohlcvPoints,
            attribution = ATTRIBUTION,
        )
    }

    private fun parseSecurityInfo(s: JSONObject?): TokenSecurityInfo? {
        if (s == null) return null
        val d = s.optJSONObject("gtScoreDetails")
        val details = d?.let {
            GtScoreBreakdown(
                pool = it.optDouble("pool", 0.0),
                transaction = it.optDouble("transaction", 0.0),
                creation = it.optDouble("creation", 0.0),
                info = it.optDouble("info", 0.0),
                holders = it.optDouble("holders", 0.0),
            )
        }
        return TokenSecurityInfo(
            decimals = if (s.isNull("decimals")) null else s.optInt("decimals"),
            bannerImageUrl = cleanImageUrl(s.optString("bannerImageUrl")),
            gtScore = if (s.isNull("gtScore")) null else s.optDouble("gtScore"),
            gtScoreDetails = details,
            mintAuthority = s.optString("mintAuthority", "unknown"),
            freezeAuthority = s.optString("freezeAuthority", "unknown"),
            isHoneypot = s.optString("isHoneypot", "unknown"),
            holdersCount = if (s.isNull("holdersCount")) null else s.optLong("holdersCount"),
            top10HolderPct = if (s.isNull("top10HolderPct")) null else s.optDouble("top10HolderPct"),
            devHoldingPct = if (s.isNull("devHoldingPct")) null else s.optDouble("devHoldingPct"),
            twitterHandle = if (s.isNull("twitterHandle")) null else s.optString("twitterHandle").takeIf { it.isNotBlank() },
            telegramHandle = if (s.isNull("telegramHandle")) null else s.optString("telegramHandle").takeIf { it.isNotBlank() },
            websiteUrl = if (s.isNull("websiteUrl")) null else s.optString("websiteUrl").takeIf { it.isNotBlank() },
            tokenProgram = if (s.isNull("tokenProgram")) null else s.optString("tokenProgram").takeIf { it.isNotBlank() },
            lpLockedPct = if (s.isNull("lpLockedPct")) null else s.optDouble("lpLockedPct").takeIf { it.isFinite() },
            rugcheckScore = if (s.isNull("rugcheckScore")) null else s.optDouble("rugcheckScore").takeIf { it.isFinite() },
        )
    }

    private fun parseSecurityChecks(arr: JSONArray?): List<SecurityCheckItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<SecurityCheckItem>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.optJSONObject(i) ?: continue
            val st = when (c.optString("status", "UNKNOWN").uppercase()) {
                "PASS" -> SecurityCheckStatus.PASS
                "WARN" -> SecurityCheckStatus.WARN
                "FAIL" -> SecurityCheckStatus.FAIL
                else -> SecurityCheckStatus.UNKNOWN
            }
            out += SecurityCheckItem(
                id = c.optString("id", "chk_$i"),
                title = c.optString("title", "Check"),
                status = st,
                detail = c.optString("detail", ""),
                source = c.optString("source", "On-chain"),
            )
        }
        return out
    }

    private fun parseSourcesHealth(o: JSONObject?): SourcesHealth {
        if (o == null) return SourcesHealth()
        return SourcesHealth(
            coingecko = o.optString("coingecko", "ok"),
            rugcheck = o.optString("rugcheck", "unknown"),
            jupiterShield = o.optString("jupiterShield", "unknown"),
            dexscreener = o.optString("dexscreener", "unknown"),
        )
    }

    private fun parseRoundTripSim(o: JSONObject?): RoundTripSimResult? {
        if (o == null) return null
        val routesArr = o.optJSONArray("routeLabels") ?: JSONArray()
        val routes = buildList {
            for (i in 0 until routesArr.length()) {
                val r = routesArr.optString(i)
                if (r.isNotBlank()) add(r)
            }
        }
        return RoundTripSimResult(
            mint = o.optString("mint", ""),
            solIn = o.optDouble("solIn", 0.1),
            tokensOutRaw = o.optString("tokensOutRaw", "0"),
            solBack = o.optDouble("solBack", 0.0),
            roundTripLossPct = if (o.isNull("roundTripLossPct")) null else o.optDouble("roundTripLossPct").takeIf { it.isFinite() },
            buyImpactPct = if (o.isNull("buyImpactPct")) null else o.optDouble("buyImpactPct").takeIf { it.isFinite() },
            sellImpactPct = if (o.isNull("sellImpactPct")) null else o.optDouble("sellImpactPct").takeIf { it.isFinite() },
            canSell = o.optBoolean("canSell", true),
            honeypotSuspected = o.optBoolean("honeypotSuspected", false),
            verdict = o.optString("verdict", "UNAVAILABLE"),
            summary = o.optString("summary", ""),
            routeLabels = routes,
        )
    }

    private fun parseHolderDistribution(o: JSONObject?): HolderDistribution? {
        if (o == null) return null
        return HolderDistribution(
            top10Pct = o.optDouble("top10Pct", 0.0),
            rank11to30Pct = o.optDouble("rank11to30Pct", 0.0),
            rank31to50Pct = o.optDouble("rank31to50Pct", 0.0),
            restPct = o.optDouble("restPct", 0.0),
        )
    }

    private fun parseTopHolders(arr: JSONArray?): List<TopWhaleHolder> {
        if (arr == null) return emptyList()
        val out = ArrayList<TopWhaleHolder>(arr.length())
        for (i in 0 until arr.length()) {
            val h = arr.optJSONObject(i) ?: continue
            out += TopWhaleHolder(
                rank = h.optInt("rank", i + 1),
                address = h.optString("address"),
                label = if (h.isNull("label")) null else h.optString("label").takeIf { it.isNotBlank() },
                percentage = h.optDouble("percentage", 0.0),
                valueUsd = h.optDouble("valueUsd", 0.0),
            )
        }
        return out
    }

    private fun parseHoldersChart(arr: JSONArray?): List<HolderGrowthPoint> {
        if (arr == null) return emptyList()
        val out = ArrayList<HolderGrowthPoint>(arr.length())
        for (i in 0 until arr.length()) {
            val pt = arr.optJSONObject(i) ?: continue
            out += HolderGrowthPoint(
                timestampIso = pt.optString("ts"),
                count = pt.optLong("count", 0L),
            )
        }
        return out
    }

    private fun parseRecentTrades(arr: JSONArray?): List<LiveTokenTrade> {
        if (arr == null) return emptyList()
        val out = ArrayList<LiveTokenTrade>(arr.length())
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            out += LiveTokenTrade(
                id = t.optString("id"),
                kind = t.optString("kind", "buy"),
                usdAmount = t.optDouble("usdAmount", 0.0),
                dex = t.optString("dex", "solana"),
                traderAddress = t.optString("traderAddress"),
                timestampIso = t.optString("timestamp"),
                txHash = t.optString("txHash"),
            )
        }
        return out
    }

    private fun parseStocks(arr: JSONArray?): List<TokenizedStockItem> {
        if (arr == null) return emptyList()
        val out = ArrayList<TokenizedStockItem>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val mint = if (s.isNull("tokenAddress")) null else s.optString("tokenAddress").takeIf { it.isNotBlank() }
            val issuer = if (s.isNull("issuerName")) null else s.optString("issuerName").takeIf { it.isNotBlank() }
            out += TokenizedStockItem(
                id = s.optString("id"),
                symbol = s.optString("symbol"),
                name = s.optString("name"),
                imageUrl = cleanImageUrl(s.optString("imageUrl")),
                priceUsd = s.optDouble("priceUsd", 0.0),
                priceChange24h = s.optDouble("priceChange24h", 0.0),
                marketCapUsd = s.optDouble("marketCapUsd", 0.0),
                volume24hUsd = s.optDouble("volume24hUsd", 0.0),
                tokenAddress = mint,
                issuerName = issuer,
                verified = s.optBoolean("verified", mint != null),
            )
        }
        return out
    }

    private fun parseWalletXrayResponse(
        j: JSONObject,
        cleanAddr: String,
        network: String,
    ): WalletXrayResult {
        val arr = j.optJSONArray("holdings") ?: JSONArray()
        val holdings = mutableListOf<WalletHoldingXray>()
        for (i in 0 until arr.length()) {
            val h = arr.getJSONObject(i)
            val flagsArr = h.optJSONArray("securityFlags")
            val flags = buildList {
                if (flagsArr != null) {
                    for (fi in 0 until flagsArr.length()) {
                        val s = flagsArr.optString(fi)
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            holdings += WalletHoldingXray(
                mint = h.optString("mint"),
                symbol = h.optString("symbol", "TOKEN"),
                name = h.optString("name", "Solana Token"),
                imageUrl = cleanImageUrl(h.optString("imageUrl")),
                decimals = if (h.has("decimals") && !h.isNull("decimals")) h.optInt("decimals").takeIf { it in 0..18 } else null,
                balance = h.optDouble("balance", 0.0),
                priceUsd = h.optDouble("priceUsd", 0.0),
                valueUsd = h.optDouble("valueUsd", 0.0),
                priceChange24h = h.optDouble("priceChange24h", 0.0).takeIf { it.isFinite() } ?: 0.0,
                liquidityUsd = h.optDouble("liquidityUsd", 0.0),
                riskScore = h.optInt("riskScore", 0),
                healthScore = h.optInt("healthScore", 100),
                riskLevel = parseRiskLevel(h.optString("riskLevel", "LOW")),
                isNativeSol = h.optBoolean("isNativeSol", false),
                securityFlags = flags,
                isVerified = h.optBoolean("isVerified", false),
                isSpamOrDust = h.optBoolean("isSpamOrDust", false),
                realizedPnlUsd = if (h.isNull("realizedPnlUsd")) null else h.optDouble("realizedPnlUsd").takeIf { it.isFinite() },
                unrealizedPnlUsd = if (h.isNull("unrealizedPnlUsd")) null else h.optDouble("unrealizedPnlUsd").takeIf { it.isFinite() },
            )
        }
        val totalValueUsd = j.optDouble("totalValueUsd", 0.0)
        val hasApiChange = j.has("change24hUsd") && !j.isNull("change24hUsd") && j.has("change24hPct") && !j.isNull("change24hPct")
        val (computedUsd, computedPct) = computePortfolioChange24h(holdings, totalValueUsd)
        val change24hUsd = if (hasApiChange) j.optDouble("change24hUsd", computedUsd).takeIf { it.isFinite() } ?: computedUsd else computedUsd
        val change24hPct = if (hasApiChange) j.optDouble("change24hPct", computedPct).takeIf { it.isFinite() } ?: computedPct else computedPct
        return WalletXrayResult(
            address = j.optString("address", cleanAddr),
            network = j.optString("network", network),
            solBalance = j.optDouble("solBalance", 0.0),
            solValueUsd = j.optDouble("solValueUsd", 0.0),
            totalValueUsd = totalValueUsd,
            change24hUsd = change24hUsd,
            change24hPct = change24hPct,
            portfolioHealthScore = j.optInt("portfolioHealthScore", 100),
            highRiskCount = j.optInt("highRiskCount", 0),
            tokenCount = j.optInt("tokenCount", holdings.size),
            holdings = holdings,
            pnl = null,
            attribution = j.optString("attribution", ATTRIBUTION),
        )
    }

    private fun computePortfolioChange24h(
        holdings: List<WalletHoldingXray>,
        totalValueUsd: Double,
    ): Pair<Double, Double> {
        if (totalValueUsd <= 0.0) return 0.0 to 0.0
        var prevTotal = 0.0
        for (h in holdings) {
            if (h.valueUsd <= 0.0) continue
            val pct = h.priceChange24h.takeIf { it.isFinite() }?.coerceIn(-95.0, 5000.0) ?: 0.0
            val denom = 1.0 + pct / 100.0
            prevTotal += if (denom > 0.01) h.valueUsd / denom else h.valueUsd
        }
        val deltaUsd = totalValueUsd - prevTotal
        val deltaPct = if (prevTotal > 0.0001) (deltaUsd / prevTotal) * 100.0 else 0.0
        return deltaUsd to deltaPct
    }

    private fun parseWalletPnl(
        j: JSONObject,
        fallbackAddress: String,
        fallbackNetwork: String,
    ): WalletPnlSummary {
        val tokensArr = j.optJSONArray("topTokens")
        val topTokens = buildList {
            if (tokensArr != null) {
                for (i in 0 until tokensArr.length()) {
                    val t = tokensArr.optJSONObject(i) ?: continue
                    val mint = t.optString("mint").trim()
                    if (mint.isBlank()) continue
                    add(
                        WalletTokenPnlItem(
                            mint = mint,
                            symbol = t.optString("symbol", mint.take(4)),
                            name = t.optString("name", t.optString("symbol", "Token")),
                            realizedPnlUsd = t.optDouble("realizedPnlUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            unrealizedPnlUsd = t.optDouble("unrealizedPnlUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            totalPnlUsd = t.optDouble("totalPnlUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                            buyCount = t.optInt("buyCount", 0),
                            sellCount = t.optInt("sellCount", 0),
                        ),
                    )
                }
            }
        }
        return WalletPnlSummary(
            address = j.optString("address", fallbackAddress),
            network = j.optString("network", fallbackNetwork),
            hasData = j.optBoolean("hasData", false),
            realizedPnlUsd = j.optDouble("realizedPnlUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
            unrealizedPnlUsd = j.optDouble("unrealizedPnlUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
            totalPnlUsd = j.optDouble("totalPnlUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
            winRatePct = if (j.isNull("winRatePct")) null else j.optDouble("winRatePct").takeIf { it.isFinite() },
            tradedTokenCount = j.optInt("tradedTokenCount", topTokens.size),
            totalTrades = j.optInt("totalTrades", 0),
            topTokens = topTokens,
        )
    }

    suspend fun fetchCryptoNews(
        proxyBaseUrl: String,
        scope: String = "solana",
        coinId: String? = null,
        page: Int = 1,
        perPage: Int = 15,
    ): CryptoNewsPage = withContext(Dispatchers.IO) {
        val safePage = page.coerceIn(1, 20)
        val safePerPage = perPage.coerceIn(5, 20)
        val qs = buildString {
            append("scope=").append(URLEncoder.encode(scope, "UTF-8"))
            append("&page=").append(safePage)
            append("&perPage=").append(safePerPage)
            if (!coinId.isNullOrBlank()) {
                append("&coinId=").append(URLEncoder.encode(coinId.trim(), "UTF-8"))
            }
        }
        var lastError: Throwable? = null
        for (base in candidateProxies(proxyBaseUrl)) {
            try {
                val raw = httpGet("$base/api/v1/news?$qs", timeoutMs = 15_000)
                val j = JSONObject(raw)
                val arr = j.optJSONArray("items") ?: JSONArray()
                val items = ArrayList<CryptoNewsArticle>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val title = o.optString("title").trim()
                    val url = o.optString("url").trim()
                    if (title.isBlank() || url.isBlank()) continue
                    val relArr = o.optJSONArray("relatedTokens")
                    val related = buildList {
                        if (relArr != null) {
                            for (ri in 0 until relArr.length()) {
                                val r = relArr.optJSONObject(ri) ?: continue
                                val sym = r.optString("symbol").trim()
                                val mint = r.optString("mint").trim()
                                if (sym.isNotBlank() && mint.isNotBlank()) {
                                    add(
                                        NewsRelatedToken(
                                            coinId = r.optString("coinId"),
                                            symbol = sym,
                                            mint = mint,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    items += CryptoNewsArticle(
                        id = o.optString("id", "${safePage}_$i"),
                        title = title,
                        url = url,
                        imageUrl = cleanImageUrl(if (o.isNull("imageUrl")) null else o.optString("imageUrl")),
                        sourceName = o.optString("sourceName", "Crypto News"),
                        author = if (o.isNull("author")) null else o.optString("author").takeIf { it.isNotBlank() },
                        publishedAtMs = o.optLong("publishedAtMs", System.currentTimeMillis()),
                        relatedTokens = related,
                    )
                }
                return@withContext CryptoNewsPage(
                    scope = j.optString("scope", scope),
                    coinId = if (j.isNull("coinId")) null else j.optString("coinId").takeIf { it.isNotBlank() },
                    page = j.optInt("page", safePage),
                    hasMore = j.optBoolean("hasMore", false),
                    items = items,
                    attribution = j.optString("attribution", "News and market data by CoinGecko"),
                )
            } catch (err: Throwable) {
                lastError = err
                if (isNonRetryableClientError(err)) break
            }
        }
        throw lastError ?: IllegalStateException("Could not load CoinGecko news")
    }

    private fun fetchPublicMarket(): MarketOverview {
        return runCatching {
            val raw = httpGet(
                "$COINGECKO_PUBLIC/coins/markets?vs_currency=usd&ids=solana,jupiter-exchange-solana,bonk,seeker&sparkline=true&price_change_percentage=24h",
                timeoutMs = 10_000,
            )
            val arr = JSONArray(raw)
            val byId = mutableMapOf<String, JSONObject>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                byId[obj.optString("id")] = obj
            }
            val sol = byId["solana"]
            val skr = byId["seeker"]
            val jup = byId["jupiter-exchange-solana"]
            val bonk = byId["bonk"]
            val sparkRaw = sol?.optJSONObject("sparkline_in_7d")?.optJSONArray("price")
            val sparkFull = parseDoubleList(sparkRaw)
            val step = maxOf(1, sparkFull.size / 24)
            val spark = sparkFull.filterIndexed { idx, _ -> idx % step == 0 }.takeLast(24)

            MarketOverview(
                solPriceUsd = sol?.optDouble("current_price", 0.0) ?: 0.0,
                solChange24h = sol?.optDouble("price_change_percentage_24h", 0.0) ?: 0.0,
                solMarketCapUsd = sol?.optDouble("market_cap", 0.0) ?: 0.0,
                solVolume24hUsd = sol?.optDouble("total_volume", 0.0) ?: 0.0,
                solSparkline7d = spark,
                skrPriceUsd = skr?.optDouble("current_price")?.takeIf { !it.isNaN() },
                skrChange24h = skr?.optDouble("price_change_percentage_24h")?.takeIf { !it.isNaN() },
                jupPriceUsd = jup?.optDouble("current_price")?.takeIf { !it.isNaN() },
                jupChange24h = jup?.optDouble("price_change_percentage_24h")?.takeIf { !it.isNaN() },
                bonkPriceUsd = bonk?.optDouble("current_price")?.takeIf { !it.isNaN() },
                bonkChange24h = bonk?.optDouble("price_change_percentage_24h")?.takeIf { !it.isNaN() },
                solImageUrl = cleanImageUrl(sol?.optString("image")),
                skrImageUrl = cleanImageUrl(skr?.optString("image")),
                jupImageUrl = cleanImageUrl(jup?.optString("image")),
                bonkImageUrl = cleanImageUrl(bonk?.optString("image")),
                updatedAt = Instant.now().toString(),
                attribution = ATTRIBUTION,
            )
        }.getOrElse {
            MarketOverview(updatedAt = Instant.now().toString(), attribution = ATTRIBUTION)
        }
    }

    private fun fetchPublicTrendingPools(): List<PoolRadarItem> {
        val raw = httpGet(
            "$GECKOTERMINAL_PUBLIC/networks/solana/trending_pools?include=base_token,dex&page=1",
            timeoutMs = 10_000,
        )
        return parseGeckoTerminalPoolList(JSONObject(raw))
    }

    private fun parseGeckoTerminalPoolList(root: JSONObject): List<PoolRadarItem> {
        val included = root.optJSONArray("included") ?: JSONArray()
        val tokenMap = mutableMapOf<String, JSONObject>()
        val dexMap = mutableMapOf<String, JSONObject>()
        for (i in 0 until included.length()) {
            val item = included.getJSONObject(i)
            when (item.optString("type")) {
                "token" -> tokenMap[item.getString("id")] = item
                "dex" -> dexMap[item.getString("id")] = item
            }
        }
        val data = root.optJSONArray("data") ?: JSONArray()
        val result = mutableListOf<PoolRadarItem>()
        for (i in 0 until minOf(18, data.length())) {
            result += parseGeckoTerminalPool(data.getJSONObject(i), tokenMap, dexMap)
        }
        return result
    }

    private fun parseGeckoTerminalPool(
        pool: JSONObject,
        tokenMap: Map<String, JSONObject>,
        dexMap: Map<String, JSONObject>,
    ): PoolRadarItem {
        val attr = pool.optJSONObject("attributes") ?: JSONObject()
        val rels = pool.optJSONObject("relationships")
        val baseTokenId = rels?.optJSONObject("base_token")?.optJSONObject("data")?.optString("id")
        val dexId = rels?.optJSONObject("dex")?.optJSONObject("data")?.optString("id")
        val tokenAttr = baseTokenId?.let { tokenMap[it]?.optJSONObject("attributes") }
        val dexAttr = dexId?.let { dexMap[it]?.optJSONObject("attributes") }

        val tokenAddress = tokenAttr?.optString("address")?.takeIf { it.isNotBlank() }
            ?: baseTokenId?.removePrefix("solana_")
            ?: attr.optString("address", "")
        val rawName = attr.optString("name", "TOKEN / SOL")
        val symbol = tokenAttr?.optString("symbol")?.takeIf { it.isNotBlank() }
            ?: rawName.substringBefore("/").trim()
        val name = tokenAttr?.optString("name")?.takeIf { it.isNotBlank() } ?: rawName
        val dexName = dexAttr?.optString("name")?.takeIf { it.isNotBlank() } ?: dexId ?: "Solana DEX"
        val cgId = tokenAttr?.optString("coingecko_coin_id")?.takeIf { it.isNotBlank() && it != "null" }
        val imgUrl = cleanImageUrl(tokenAttr?.optString("image_url"))

        val priceUsd = attr.optString("base_token_price_usd").toDoubleOrNull() ?: 0.0
        val pc = attr.optJSONObject("price_change_percentage")
        val c5 = pc?.optString("m5")?.toDoubleOrNull() ?: 0.0
        val c1 = pc?.optString("h1")?.toDoubleOrNull() ?: 0.0
        val c24 = pc?.optString("h24")?.toDoubleOrNull() ?: 0.0
        val liq = attr.optString("reserve_in_usd").toDoubleOrNull() ?: 0.0
        val vol = attr.optJSONObject("volume_usd")?.optString("h24")?.toDoubleOrNull() ?: 0.0
        val fdv = attr.optString("fdv_usd").toDoubleOrNull()
            ?: attr.optString("market_cap_usd").toDoubleOrNull()
            ?: 0.0
        val txH1 = attr.optJSONObject("transactions")?.optJSONObject("h1")
        val buys1h = txH1?.optInt("buys", 0) ?: 0
        val sells1h = txH1?.optInt("sells", 0) ?: 0

        val ageHours = attr.optString("pool_created_at").takeIf { it.isNotBlank() && it != "null" }?.let { ts ->
            runCatching {
                val ms = Instant.parse(ts).toEpochMilli()
                maxOf(0.0, (System.currentTimeMillis() - ms) / 3_600_000.0)
            }.getOrNull()
        }

        val assessment = RiskScorer.assess(
            liquidityUsd = liq,
            volume24hUsd = vol,
            fdvUsd = fdv,
            priceChange1h = c1,
            priceChange24h = c24,
            buys1h = buys1h,
            sells1h = sells1h,
            poolAgeHours = ageHours,
            hasCoingeckoId = cgId != null,
            tokenAddress = tokenAddress,
            symbol = symbol,
            priceUsd = priceUsd,
        )

        val p24 = if (1 + c24 / 100.0 != 0.0) priceUsd / (1 + c24 / 100.0) else priceUsd
        val p1 = if (1 + c1 / 100.0 != 0.0) priceUsd / (1 + c1 / 100.0) else priceUsd
        val p5 = if (1 + c5 / 100.0 != 0.0) priceUsd / (1 + c5 / 100.0) else priceUsd
        val spark = listOf(
            p24,
            p24 + (p1 - p24) * 0.3,
            p24 + (p1 - p24) * 0.65,
            p1,
            p1 + (p5 - p1) * 0.5,
            p5,
            priceUsd,
        ).map { if (it.isFinite() && it > 0) it else priceUsd }

        return PoolRadarItem(
            id = pool.optString("id", tokenAddress),
            poolAddress = attr.optString("address", ""),
            tokenAddress = tokenAddress,
            symbol = symbol,
            name = name,
            dexName = dexName,
            priceUsd = priceUsd,
            priceChange5m = c5,
            priceChange1h = c1,
            priceChange24h = c24,
            liquidityUsd = liq,
            volume24hUsd = vol,
            fdvUsd = fdv,
            buys1h = buys1h,
            sells1h = sells1h,
            poolAgeHours = ageHours,
            sparkline = spark,
            riskScore = assessment.riskScore,
            healthScore = assessment.healthScore,
            riskLevel = assessment.riskLevel,
            signals = assessment.signals,
            coingeckoCoinId = cgId,
            imageUrl = imgUrl,
        )
    }

    private fun parseProxyMarket(m: JSONObject): MarketOverview = MarketOverview(
        solPriceUsd = m.optDouble("solPriceUsd", 0.0),
        solChange24h = m.optDouble("solChange24h", 0.0),
        solMarketCapUsd = m.optDouble("solMarketCapUsd", 0.0),
        solVolume24hUsd = m.optDouble("solVolume24hUsd", 0.0),
        solSparkline7d = parseDoubleList(m.optJSONArray("solSparkline7d")),
        skrPriceUsd = if (m.isNull("skrPriceUsd")) null else m.optDouble("skrPriceUsd"),
        skrChange24h = if (m.isNull("skrChange24h")) null else m.optDouble("skrChange24h"),
        jupPriceUsd = if (m.isNull("jupPriceUsd")) null else m.optDouble("jupPriceUsd"),
        jupChange24h = if (m.isNull("jupChange24h")) null else m.optDouble("jupChange24h"),
        bonkPriceUsd = if (m.isNull("bonkPriceUsd")) null else m.optDouble("bonkPriceUsd"),
        bonkChange24h = if (m.isNull("bonkChange24h")) null else m.optDouble("bonkChange24h"),
        solImageUrl = cleanImageUrl(m.optString("solImageUrl")),
        skrImageUrl = cleanImageUrl(m.optString("skrImageUrl")),
        jupImageUrl = cleanImageUrl(m.optString("jupImageUrl")),
        bonkImageUrl = cleanImageUrl(m.optString("bonkImageUrl")),
        updatedAt = m.optString("updatedAt", ""),
        attribution = m.optString("attribution", ATTRIBUTION),
    )

    private fun parseProxyPools(arr: JSONArray): List<PoolRadarItem> {
        val list = mutableListOf<PoolRadarItem>()
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i)
            list += PoolRadarItem(
                id = p.optString("id"),
                poolAddress = p.optString("poolAddress"),
                tokenAddress = p.optString("tokenAddress"),
                symbol = p.optString("symbol", "TOKEN"),
                name = p.optString("name", "Solana Pool"),
                dexName = p.optString("dexName", "Solana DEX"),
                priceUsd = p.optDouble("priceUsd", 0.0),
                priceChange5m = p.optDouble("priceChange5m", 0.0),
                priceChange1h = p.optDouble("priceChange1h", 0.0),
                priceChange6h = p.optDouble("priceChange6h", 0.0),
                priceChange24h = p.optDouble("priceChange24h", 0.0),
                liquidityUsd = p.optDouble("liquidityUsd", 0.0),
                volume24hUsd = p.optDouble("volume24hUsd", 0.0),
                fdvUsd = p.optDouble("fdvUsd", 0.0),
                buys1h = p.optInt("buys1h", 0),
                sells1h = p.optInt("sells1h", 0),
                buys24h = p.optInt("buys24h", 0),
                sells24h = p.optInt("sells24h", 0),
                poolAgeHours = if (p.isNull("poolAgeHours")) null else p.optDouble("poolAgeHours"),
                sparkline = parseDoubleList(p.optJSONArray("sparkline")),
                riskScore = p.optInt("riskScore", 0),
                healthScore = p.optInt("healthScore", 100),
                riskLevel = parseRiskLevel(p.optString("riskLevel", "LOW")),
                signals = parseSignals(p.optJSONArray("signals")),
                coingeckoCoinId = if (p.isNull("coingeckoCoinId")) null else p.optString("coingeckoCoinId"),
                imageUrl = cleanImageUrl(p.optString("imageUrl")),
            )
        }
        return list
    }

    private fun parseOhlcvPoints(arr: JSONArray?): List<OhlcvPoint> {
        if (arr == null) return emptyList()
        val out = ArrayList<OhlcvPoint>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val c = o.optDouble("close", 0.0)
            if (c.isFinite() && c > 0) {
                out += OhlcvPoint(o.optLong("ts", 0L), c)
            }
        }
        return out
    }

    private fun parseSignals(arr: JSONArray?): List<RiskSignal> {
        if (arr == null) return emptyList()
        val list = mutableListOf<RiskSignal>()
        for (i in 0 until arr.length()) {
            val s = arr.getJSONObject(i)
            list += RiskSignal(
                code = s.optString("code"),
                label = s.optString("label"),
                severity = parseRiskLevel(s.optString("severity", "LOW")),
                detail = s.optString("detail"),
                penalty = s.optInt("penalty", 0),
            )
        }
        return list
    }

    private fun parseDoubleList(arr: JSONArray?): List<Double> {
        if (arr == null) return emptyList()
        val out = ArrayList<Double>(arr.length())
        for (i in 0 until arr.length()) {
            val v = arr.optDouble(i)
            if (v.isFinite()) out += v
        }
        return out
    }

    private fun cleanImageUrl(raw: String?): String? {
        val v = raw?.trim().orEmpty()
        return if (v.startsWith("http://") || v.startsWith("https://")) v else null
    }

    private fun parseRiskLevel(raw: String): RiskLevel = when (raw.uppercase()) {
        "CRITICAL" -> RiskLevel.CRITICAL
        "HIGH" -> RiskLevel.HIGH
        "MODERATE" -> RiskLevel.MODERATE
        else -> RiskLevel.LOW
    }

    // ---- Jupiter Trigger On-Chain Limit Orders (Mainnet) ----

    suspend fun fetchLimitOrders(
        proxyBaseUrl: String,
        userAddress: String,
        status: String = "active",
    ): List<OnChainLimitOrder> = withContext(Dispatchers.IO) {
        val cleanAddr = userAddress.trim()
        val encoded = URLEncoder.encode(cleanAddr, "UTF-8")
        val safeStatus = if (status.equals("history", ignoreCase = true)) "history" else "active"
        var lastError: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 4_000 else 12_000
                val raw = httpGet("$proxy/api/v1/limit/orders?user=$encoded&status=$safeStatus", timeoutMs = timeout)
                val root = JSONObject(raw)
                val arr = root.optJSONArray("orders") ?: JSONArray()
                val out = ArrayList<OnChainLimitOrder>(arr.length())
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val orderKey = o.optString("orderKey").trim()
                    val inputMint = o.optString("inputMint").trim()
                    val outputMint = o.optString("outputMint").trim()
                    if (orderKey.isBlank() || inputMint.isBlank() || outputMint.isBlank()) continue
                    out += OnChainLimitOrder(
                        orderKey = orderKey,
                        status = o.optString("status", "Open"),
                        inputMint = inputMint,
                        inputSymbol = o.optString("inputSymbol", inputMint.take(4)),
                        inputImageUrl = cleanImageUrl(o.optString("inputImageUrl")),
                        inputDecimals = o.optInt("inputDecimals", 6),
                        makingAmountRaw = o.optString("makingAmountRaw", "0"),
                        makingAmountUi = o.optDouble("makingAmountUi", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        remainingMakingAmountUi = o.optDouble("remainingMakingAmountUi", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        inputPriceUsd = o.optDouble("inputPriceUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        outputMint = outputMint,
                        outputSymbol = o.optString("outputSymbol", outputMint.take(4)),
                        outputImageUrl = cleanImageUrl(o.optString("outputImageUrl")),
                        outputDecimals = o.optInt("outputDecimals", 6),
                        takingAmountRaw = o.optString("takingAmountRaw", "0"),
                        takingAmountUi = o.optDouble("takingAmountUi", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        remainingTakingAmountUi = o.optDouble("remainingTakingAmountUi", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        outputPriceUsd = o.optDouble("outputPriceUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        filledPct = o.optDouble("filledPct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        triggerRateOutputPerInput = o.optDouble("triggerRateOutputPerInput", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        liveRateOutputPerInput = if (o.isNull("liveRateOutputPerInput")) null else o.optDouble("liveRateOutputPerInput").takeIf { it.isFinite() },
                        distancePct = if (o.isNull("distancePct")) null else o.optDouble("distancePct").takeIf { it.isFinite() },
                        createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                        expiredAtMs = if (o.isNull("expiredAtMs")) null else o.optLong("expiredAtMs").takeIf { it > 0L },
                        openTx = if (o.isNull("openTx")) null else o.optString("openTx").takeIf { it.isNotBlank() },
                        closeTx = if (o.isNull("closeTx")) null else o.optString("closeTx").takeIf { it.isNotBlank() },
                    )
                }
                out
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastError = res.exceptionOrNull()
            if (isNonRetryableClientError(lastError)) break
        }
        throw IllegalStateException(
            extractFriendlyJsonError(lastError?.message) ?: "Could not load on-chain limit orders",
            lastError,
        )
    }

    suspend fun createLimitOrderTx(
        proxyBaseUrl: String,
        inputMint: String,
        outputMint: String,
        maker: String,
        makingAmountRaw: String,
        takingAmountRaw: String,
        expiredAtSec: Long?,
    ): LimitOrderBuildTxResult = withContext(Dispatchers.IO) {
        val bodyObj = JSONObject()
            .put("inputMint", inputMint.trim())
            .put("outputMint", outputMint.trim())
            .put("maker", maker.trim())
            .put("makingAmount", makingAmountRaw.trim())
            .put("takingAmount", takingAmountRaw.trim())
        if (expiredAtSec != null && expiredAtSec > 0L) {
            bodyObj.put("expiredAt", expiredAtSec.toString())
        }
        val payload = bodyObj.toString()
        var lastError: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 5_000 else 15_000
                val raw = httpPost("$proxy/api/v1/limit/create", payload, timeoutMs = timeout)
                val j = JSONObject(raw)
                val tx = j.optString("transaction").trim()
                if (tx.isBlank()) throw IllegalStateException(j.optString("error").ifBlank { "Missing limit order transaction" })
                LimitOrderBuildTxResult(
                    requestId = j.optString("requestId").trim(),
                    orderKey = if (j.isNull("order")) null else j.optString("order").trim().takeIf { it.isNotBlank() },
                    transactionBase64 = tx,
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            val err = res.exceptionOrNull()
            if (isNonRetryableClientError(err)) {
                throw IllegalStateException(extractFriendlyJsonError(err?.message) ?: "Invalid limit order parameters", err)
            }
            lastError = err
        }
        throw IllegalStateException(
            extractFriendlyJsonError(lastError?.message) ?: "Could not build limit order transaction",
            lastError,
        )
    }

    suspend fun cancelLimitOrderTx(
        proxyBaseUrl: String,
        maker: String,
        orderKey: String,
    ): LimitOrderBuildTxResult = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("maker", maker.trim())
            .put("order", orderKey.trim())
            .toString()
        var lastError: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 5_000 else 15_000
                val raw = httpPost("$proxy/api/v1/limit/cancel", payload, timeoutMs = timeout)
                val j = JSONObject(raw)
                val tx = j.optString("transaction").trim()
                if (tx.isBlank()) throw IllegalStateException(j.optString("error").ifBlank { "Missing cancel transaction" })
                LimitOrderBuildTxResult(
                    requestId = j.optString("requestId").trim(),
                    orderKey = orderKey.trim(),
                    transactionBase64 = tx,
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            val err = res.exceptionOrNull()
            if (isNonRetryableClientError(err)) {
                throw IllegalStateException(extractFriendlyJsonError(err?.message) ?: "Order can no longer be cancelled", err)
            }
            lastError = err
        }
        throw IllegalStateException(
            extractFriendlyJsonError(lastError?.message) ?: "Could not build cancel transaction",
            lastError,
        )
    }

    suspend fun executeLimitOrderTx(
        proxyBaseUrl: String,
        signedTxBase64: String,
        requestId: String,
    ): LimitOrderExecuteResult = withContext(Dispatchers.IO) {
        val payload = JSONObject()
            .put("signedTransaction", signedTxBase64.trim())
            .put("requestId", requestId.trim())
            .toString()
        var lastError: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 6_000 else 16_000
                val raw = httpPost("$proxy/api/v1/limit/execute", payload, timeoutMs = timeout)
                val j = JSONObject(raw)
                LimitOrderExecuteResult(
                    signature = if (j.isNull("signature")) null else j.optString("signature").trim().takeIf { it.isNotBlank() },
                    status = j.optString("status", "Success"),
                    error = if (j.isNull("error")) null else j.optString("error").trim().takeIf { it.isNotBlank() },
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastError = res.exceptionOrNull()
            if (isNonRetryableClientError(lastError)) break
        }
        throw IllegalStateException(
            extractFriendlyJsonError(lastError?.message) ?: "Could not execute limit order transaction",
            lastError,
        )
    }

    suspend fun fetchWalletFlowMap(
        proxyBaseUrl: String,
        address: String,
        network: String = "mainnet",
        depth: Int = 2,
    ): WalletFlowMapResult = withContext(Dispatchers.IO) {
        val clean = address.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val net = if (network.equals("devnet", ignoreCase = true)) "devnet" else "mainnet"
        val safeDepth = if (depth == 1) 1 else 2
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 10_000 else 22_000
                val raw = httpGet("$proxy/api/v1/wallet/$encoded/flow-map?network=$net&depth=$safeDepth", timeoutMs = timeout)
                val j = JSONObject(raw)
                val nodesArr = j.optJSONArray("nodes") ?: JSONArray()
                val nodes = buildList {
                    for (i in 0 until nodesArr.length()) {
                        val n = nodesArr.optJSONObject(i) ?: continue
                        val dir = FlowDirectionKind.fromRaw(n.optString("direction"))
                        add(
                            WalletFlowNode(
                                id = n.optString("id"),
                                address = n.optString("address"),
                                label = n.optString("label"),
                                entityType = BubbleEntityType.fromRaw(n.optString("entityType")),
                                direction = dir,
                                inflowUsd = n.optDouble("inflowUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                outflowUsd = n.optDouble("outflowUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                inflowSol = n.optDouble("inflowSol", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                outflowSol = n.optDouble("outflowSol", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                txCount = n.optInt("txCount", 0),
                                weight = n.optDouble("weight", 0.5).toFloat().coerceIn(0.18f, 1.0f),
                                isPrimaryFunder = n.optBoolean("isPrimaryFunder", false),
                                isCircular = n.optBoolean("isCircular", false),
                                lastTxMs = n.optLong("lastTxMs", 0L),
                                sampleSignature = n.optString("sampleSignature").takeIf { it.isNotBlank() && it != "null" },
                                canTrace = n.optBoolean("canTrace", false),
                                hop = n.optInt("hop", if (dir == FlowDirectionKind.TARGET) 0 else 1),
                                parentId = n.optString("parentId").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                }
                val edgesArr = j.optJSONArray("edges") ?: JSONArray()
                val edges = buildList {
                    for (i in 0 until edgesArr.length()) {
                        val e = edgesArr.optJSONObject(i) ?: continue
                        add(
                            WalletFlowEdge(
                                fromId = e.optString("fromId"),
                                toId = e.optString("toId"),
                                direction = e.optString("direction", "OUTFLOW"),
                                usdValue = e.optDouble("usdValue", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                solAmount = e.optDouble("solAmount", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                txCount = e.optInt("txCount", 1),
                                primarySymbol = e.optString("primarySymbol", "SOL"),
                                sampleSignature = e.optString("sampleSignature").takeIf { it.isNotBlank() && it != "null" },
                                hop = e.optInt("hop", 1),
                                weight = e.optDouble("weight", 0.45).toFloat().coerceIn(0.15f, 1.0f),
                            ),
                        )
                    }
                }
                WalletFlowMapResult(
                    address = j.optString("address", clean),
                    network = j.optString("network", net),
                    headline = j.optString("headline", ""),
                    fundingSourceAddress = j.optString("fundingSourceAddress").takeIf { it.isNotBlank() && it != "null" },
                    fundingSourceLabel = j.optString("fundingSourceLabel").takeIf { it.isNotBlank() && it != "null" },
                    totalInflowUsd = j.optDouble("totalInflowUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    totalOutflowUsd = j.optDouble("totalOutflowUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    netFlowUsd = j.optDouble("netFlowUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    circularWalletCount = j.optInt("circularWalletCount", 0),
                    filteredDustCount = j.optInt("filteredDustCount", 0),
                    txAnalyzed = j.optInt("txAnalyzed", 0),
                    nodes = nodes,
                    edges = edges,
                    depth = j.optInt("depth", 1),
                    hop2NodeCount = j.optInt("hop2NodeCount", 0),
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Could not build wallet flow map right now")
    }

    suspend fun fetchTokenClusterMap(
        proxyBaseUrl: String,
        tokenAddress: String,
    ): TokenClusterMapResult = withContext(Dispatchers.IO) {
        val clean = tokenAddress.trim()
        val encoded = URLEncoder.encode(clean, "UTF-8")
        var lastErr: Throwable? = null
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 8_000 else 16_000
                val raw = httpGet("$proxy/api/v1/token/$encoded/cluster-map", timeoutMs = timeout)
                val j = JSONObject(raw)
                val nodesArr = j.optJSONArray("nodes") ?: JSONArray()
                val nodes = buildList {
                    for (i in 0 until nodesArr.length()) {
                        val n = nodesArr.optJSONObject(i) ?: continue
                        add(
                            TokenClusterNode(
                                id = n.optString("id"),
                                rank = n.optInt("rank", i + 1),
                                address = n.optString("address"),
                                tokenAccountAddress = n.optString("tokenAccountAddress").takeIf { it.isNotBlank() && it != "null" },
                                label = n.optString("label"),
                                entityType = BubbleEntityType.fromRaw(n.optString("entityType")),
                                percentage = n.optDouble("percentage", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                valueUsd = n.optDouble("valueUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                weight = n.optDouble("weight", 0.5).toFloat().coerceIn(0.2f, 1.0f),
                                clusterId = if (n.isNull("clusterId")) null else n.optInt("clusterId"),
                                clusterLabel = n.optString("clusterLabel").takeIf { it.isNotBlank() && it != "null" },
                                funderAddress = n.optString("funderAddress").takeIf { it.isNotBlank() && it != "null" },
                                funderLabel = n.optString("funderLabel").takeIf { it.isNotBlank() && it != "null" },
                                excludedFromRisk = n.optBoolean("excludedFromRisk", false),
                            ),
                        )
                    }
                }
                val edgesArr = j.optJSONArray("edges") ?: JSONArray()
                val edges = buildList {
                    for (i in 0 until edgesArr.length()) {
                        val e = edgesArr.optJSONObject(i) ?: continue
                        add(
                            TokenClusterEdge(
                                fromId = e.optString("fromId"),
                                toId = e.optString("toId"),
                                kind = HolderLinkKind.fromRaw(e.optString("kind")),
                                evidence = e.optString("evidence"),
                                sharedFunderAddress = e.optString("sharedFunderAddress").takeIf { it.isNotBlank() && it != "null" },
                                sampleSignature = e.optString("sampleSignature").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                }
                val clustersArr = j.optJSONArray("clusters") ?: JSONArray()
                val clusters = buildList {
                    for (i in 0 until clustersArr.length()) {
                        val c = clustersArr.optJSONObject(i) ?: continue
                        add(
                            TokenHolderClusterSummary(
                                clusterId = c.optInt("clusterId", i + 1),
                                label = c.optString("label", "Cluster ${i + 1}"),
                                walletCount = c.optInt("walletCount", 0),
                                combinedPct = c.optDouble("combinedPct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                combinedUsd = c.optDouble("combinedUsd", 0.0).takeIf { it.isFinite() } ?: 0.0,
                                primaryReason = c.optString("primaryReason"),
                                sharedFunderAddress = c.optString("sharedFunderAddress").takeIf { it.isNotBlank() && it != "null" },
                            ),
                        )
                    }
                }
                TokenClusterMapResult(
                    tokenAddress = j.optString("tokenAddress", clean),
                    clusterRiskLevel = parseRiskLevel(j.optString("clusterRiskLevel", "LOW")),
                    verdictHeadline = j.optString("verdictHeadline", ""),
                    topHoldersSupplyPct = j.optDouble("topHoldersSupplyPct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    walletHoldersAnalyzed = j.optInt("walletHoldersAnalyzed", 0),
                    linkedClusterCount = j.optInt("linkedClusterCount", 0),
                    largestClusterPct = j.optDouble("largestClusterPct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    largestClusterWallets = j.optInt("largestClusterWallets", 0),
                    totalLinkedSupplyPct = j.optDouble("totalLinkedSupplyPct", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    nodes = nodes,
                    edges = edges,
                    clusters = clusters,
                )
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            lastErr = res.exceptionOrNull()
            if (isNonRetryableClientError(lastErr)) break
        }
        throw lastErr ?: IllegalStateException("Could not analyze holder clusters right now")
    }

    /**
     * Queries the carrier-proof Cloudflare Worker `/api/v1/wallet/:address/sgt` endpoint,
     * which verifies genuine Seeker Genesis Token (SGT) ownership on Solana Mainnet using
     * Jupiter Ultra + on-chain Token-2022 mintAuthority/tokenGroupMember/metadataPointer proof.
     * Returns `null` on transient network/503 failure so callers can fall back to direct RPC.
     */
    suspend fun fetchWalletSgt(
        proxyBaseUrl: String,
        address: String,
    ): Pair<Boolean, String?>? = withContext(Dispatchers.IO) {
        val clean = address.trim()
        if (clean.length !in 32..44) return@withContext null
        val encoded = URLEncoder.encode(clean, "UTF-8")
        for (proxy in candidateProxies(proxyBaseUrl)) {
            val res = runCatching {
                val timeout = if (proxy.startsWith("http://127.") || proxy.startsWith("http://10.0.2.2")) 2_500 else 8_000
                val raw = httpGet("$proxy/api/v1/wallet/$encoded/sgt", timeoutMs = timeout)
                val j = JSONObject(raw)
                if (!j.has("hasSgt")) error("Malformed SGT payload")
                val hasSgt = j.optBoolean("hasSgt", false)
                val mint = if (j.isNull("sgtMint")) null else j.optString("sgtMint").trim().takeIf { it.length in 32..44 }
                hasSgt to mint
            }
            if (res.isSuccess) return@withContext res.getOrThrow()
            if (isNonRetryableClientError(res.exceptionOrNull())) break
        }
        null
    }

    private fun extractFriendlyJsonError(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val jsonStart = raw.indexOf('{')
        if (jsonStart >= 0) {
            runCatching {
                val err = JSONObject(raw.substring(jsonStart)).optString("error").trim()
                if (err.isNotBlank()) return err
            }
        }
        return raw.trim().takeIf { it.isNotBlank() }
    }

    private fun httpPost(urlString: String, jsonBody: String, timeoutMs: Int): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VIGIL-Seeker-Android/5.2")
        }
        return try {
            OutputStreamWriter(conn.outputStream).use { it.write(jsonBody) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it)).use { br -> br.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw ProxyHttpStatusException(code, body)
            }
            body
        } finally {
            conn.disconnect()
        }
    }

    private fun httpGet(urlString: String, timeoutMs: Int): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VIGIL-Seeker-Android/5.0")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it)).use { br -> br.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw ProxyHttpStatusException(code, body)
            }
            body
        } finally {
            conn.disconnect()
        }
    }
}
