package com.vigilseeker.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

/**
 * Fetches live CoinGecko & GeckoTerminal Solana market intelligence.
 *
 * Security Architecture: ZERO API keys are ever stored in this APK.
 * Calls route first through the configurable VIGIL backend proxy (holding any
 * CoinGecko Analyst/Demo key server-side) and fall back cleanly to keyless public
 * CoinGecko / GeckoTerminal endpoints when sideloaded standalone.
 */
class VigilApiClient {

    data class RadarBundle(
        val market: MarketOverview,
        val pools: List<PoolRadarItem>,
        val sourceMode: DataSourceMode,
    )

    companion object {
        const val DEFAULT_PROXY_URL = "http://127.0.0.1:3001"
        private const val EMULATOR_HOST_PROXY = "http://10.0.2.2:3001"
        private const val COINGECKO_PUBLIC = "https://api.coingecko.com/api/v3"
        private const val GECKOTERMINAL_PUBLIC = "https://api.geckoterminal.com/api/v2"
        private const val ATTRIBUTION =
            "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal"
    }

    private fun candidateProxies(proxyBaseUrl: String): List<String> {
        val clean = proxyBaseUrl.trim().trimEnd('/')
        return buildList {
            if (clean.isNotEmpty()) add(clean)
            if (clean == DEFAULT_PROXY_URL) add(EMULATOR_HOST_PROXY)
            else if (clean == EMULATOR_HOST_PROXY) add(DEFAULT_PROXY_URL)
        }
    }

    suspend fun loadRadar(proxyBaseUrl: String): RadarBundle = withContext(Dispatchers.IO) {
        for (proxy in candidateProxies(proxyBaseUrl)) {
            runCatching {
                val raw = httpGet("$proxy/api/v1/radar", timeoutMs = 2_500)
                val json = JSONObject(raw)
                val market = parseProxyMarket(json.getJSONObject("market"))
                val pools = parseProxyPools(json.getJSONArray("pools"))
                return@withContext RadarBundle(market, pools, DataSourceMode.PROXY_CONNECTED)
            }
        }
        val market = fetchPublicMarket()
        val pools = fetchPublicTrendingPools()
        RadarBundle(market, pools, DataSourceMode.DIRECT_PUBLIC_FALLBACK)
    }

    suspend fun searchPools(proxyBaseUrl: String, query: String): List<PoolRadarItem> =
        withContext(Dispatchers.IO) {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            for (proxy in candidateProxies(proxyBaseUrl)) {
                runCatching {
                    val raw = httpGet("$proxy/api/v1/search?q=$encoded", timeoutMs = 3_000)
                    return@withContext parseProxyPools(JSONObject(raw).getJSONArray("pools"))
                }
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
    ): WalletXrayResult = withContext(Dispatchers.IO) {
        val cleanAddr = address.trim()
        val encoded = URLEncoder.encode(cleanAddr, "UTF-8")
        for (proxy in candidateProxies(proxyBaseUrl)) {
            runCatching {
                val raw = httpGet("$proxy/api/v1/wallet/$encoded/xray?network=$network", timeoutMs = 10_000)
                val j = JSONObject(raw)
                val arr = j.optJSONArray("holdings") ?: JSONArray()
                val holdings = mutableListOf<WalletHoldingXray>()
                for (i in 0 until arr.length()) {
                    val h = arr.getJSONObject(i)
                    holdings += WalletHoldingXray(
                        mint = h.optString("mint"),
                        symbol = h.optString("symbol", "TOKEN"),
                        name = h.optString("name", "Solana Token"),
                        imageUrl = cleanImageUrl(h.optString("imageUrl")),
                        balance = h.optDouble("balance", 0.0),
                        priceUsd = h.optDouble("priceUsd", 0.0),
                        valueUsd = h.optDouble("valueUsd", 0.0),
                        liquidityUsd = h.optDouble("liquidityUsd", 0.0),
                        riskScore = h.optInt("riskScore", 0),
                        healthScore = h.optInt("healthScore", 100),
                        riskLevel = parseRiskLevel(h.optString("riskLevel", "LOW")),
                        isNativeSol = h.optBoolean("isNativeSol", false),
                    )
                }
                return@withContext WalletXrayResult(
                    address = j.optString("address", cleanAddr),
                    network = j.optString("network", network),
                    solBalance = j.optDouble("solBalance", 0.0),
                    solValueUsd = j.optDouble("solValueUsd", 0.0),
                    totalValueUsd = j.optDouble("totalValueUsd", 0.0),
                    portfolioHealthScore = j.optInt("portfolioHealthScore", 100),
                    highRiskCount = j.optInt("highRiskCount", 0),
                    tokenCount = j.optInt("tokenCount", holdings.size),
                    holdings = holdings,
                    attribution = j.optString("attribution", ATTRIBUTION),
                )
            }
        }
        // Direct standalone fallback: query Solana Mainnet SOL balance + CoinGecko SOL price
        val rpc = SolanaRpcClient()
        val solBal = rpc.getSolBalance(cleanAddr, SolanaRpcClient.MAINNET_RPC)
        val market = fetchPublicMarket()
        val solVal = solBal * market.solPriceUsd
        val holdings = if (solBal > 0) {
            listOf(
                WalletHoldingXray(
                    mint = "So11111111111111111111111111111111111111112",
                    symbol = "SOL",
                    name = "Solana",
                    balance = solBal,
                    priceUsd = market.solPriceUsd,
                    valueUsd = solVal,
                    liquidityUsd = market.solVolume24hUsd,
                    riskScore = 0,
                    healthScore = 100,
                    riskLevel = RiskLevel.LOW,
                    isNativeSol = true,
                ),
            )
        } else {
            emptyList()
        }
        WalletXrayResult(
            address = cleanAddr,
            network = network,
            solBalance = solBal,
            solValueUsd = solVal,
            totalValueUsd = solVal,
            portfolioHealthScore = 100,
            highRiskCount = 0,
            tokenCount = holdings.size,
            holdings = holdings,
            attribution = ATTRIBUTION,
        )
    }

    suspend fun auditToken(
        proxyBaseUrl: String,
        tokenAddress: String,
        timeframe: ChartTimeframe = ChartTimeframe.H24,
    ): TokenAuditResult = withContext(Dispatchers.IO) {
        val cleanAddr = tokenAddress.trim()
        val encoded = URLEncoder.encode(cleanAddr, "UTF-8")
        for (proxy in candidateProxies(proxyBaseUrl)) {
            runCatching {
                val raw = httpGet(
                    "$proxy/api/v1/token/$encoded?tf=${timeframe.apiValue}",
                    timeoutMs = 5_000,
                )
                val j = JSONObject(raw)
                val pts = parseOhlcvPoints(j.optJSONArray("ohlcvPoints"))
                val closeList = parseDoubleList(j.optJSONArray("ohlcvClose"))
                return@withContext TokenAuditResult(
                    tokenAddress = j.optString("tokenAddress", cleanAddr),
                    symbol = j.optString("symbol", "TOKEN"),
                    name = j.optString("name", cleanAddr),
                    imageUrl = cleanImageUrl(j.optString("imageUrl")),
                    priceUsd = j.optDouble("priceUsd", 0.0),
                    coingeckoGlobalPriceUsd = if (j.isNull("coingeckoGlobalPriceUsd")) null else j.optDouble("coingeckoGlobalPriceUsd"),
                    dexSpreadPct = if (j.isNull("dexSpreadPct")) null else j.optDouble("dexSpreadPct"),
                    priceChange24h = j.optDouble("priceChange24h", 0.0),
                    totalLiquidityUsd = j.optDouble("totalLiquidityUsd", 0.0),
                    volume24hUsd = j.optDouble("volume24hUsd", 0.0),
                    fdvUsd = j.optDouble("fdvUsd", 0.0),
                    riskScore = j.optInt("riskScore", 0),
                    healthScore = j.optInt("healthScore", 100),
                    riskLevel = parseRiskLevel(j.optString("riskLevel", "LOW")),
                    signals = parseSignals(j.optJSONArray("signals")),
                    topPools = parseProxyPools(j.optJSONArray("topPools") ?: JSONArray()),
                    timeframe = timeframe,
                    ohlcvClose = closeList,
                    ohlcvPoints = pts,
                    attribution = j.optString("attribution", ATTRIBUTION),
                )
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
                priceChange24h = p.optDouble("priceChange24h", 0.0),
                liquidityUsd = p.optDouble("liquidityUsd", 0.0),
                volume24hUsd = p.optDouble("volume24hUsd", 0.0),
                fdvUsd = p.optDouble("fdvUsd", 0.0),
                buys1h = p.optInt("buys1h", 0),
                sells1h = p.optInt("sells1h", 0),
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

    private fun httpGet(urlString: String, timeoutMs: Int): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "VIGIL-Seeker-Android/2.0")
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it)).use { br -> br.readText() }
            }.orEmpty()
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: ${body.take(160)}")
            }
            body
        } finally {
            conn.disconnect()
        }
    }
}
