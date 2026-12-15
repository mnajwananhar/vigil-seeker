package com.vigilseeker.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Persistent local storage for VIGIL v6:
 * - GuardAlerts (all 5+ conditions, repeat mode, liquidity baseline)
 * - Personal Watchlist (mints + cached metadata)
 * - Persistent ActivityReceipts (survives restarts & Android process death)
 * - Cluster, Proxy URL, and cold-start cached radar snapshot
 */
class GuardAlertStore(context: Context) {

    companion object {
        private val TRANSFER_NOTIF_LOCK = Any()
    }

    private val prefs = context.getSharedPreferences("vigil_seeker_prefs", Context.MODE_PRIVATE)

    fun loadProxyUrl(): String {
        val saved = prefs.getString("proxy_url", VigilApiClient.DEFAULT_PROXY_URL)
            ?.trim()
            ?.trimEnd('/')
            .orEmpty()
        if (saved.isBlank() || saved.equals(VigilApiClient.LEGACY_WORKERS_PROXY_URL, ignoreCase = true)) {
            if (saved.equals(VigilApiClient.LEGACY_WORKERS_PROXY_URL, ignoreCase = true)) {
                prefs.edit().putString("proxy_url", VigilApiClient.DEFAULT_PROXY_URL).apply()
            }
            return VigilApiClient.DEFAULT_PROXY_URL
        }
        return saved
    }

    fun saveProxyUrl(url: String) {
        prefs.edit().putString("proxy_url", url.trim()).apply()
    }

    fun loadSolanaCluster(): String =
        prefs.getString("solana_cluster", "mainnet") ?: "mainnet"

    fun saveSolanaCluster(cluster: String) {
        val clean = if (cluster == "devnet") "devnet" else "mainnet"
        prefs.edit().putString("solana_cluster", clean).apply()
    }

    /**
     * Canonical unified Solana Ed25519 wallet identity shared across BOTH Mainnet and Devnet.
     * On Solana, one public key represents the user's single wallet across clusters; only RPC state changes.
     */
    fun loadConnectedWalletAddress(): String? =
        prefs.getString("connected_wallet_address_v1", null)
            ?.trim()
            ?.takeIf { it.length in 32..44 }

    fun hasExplicitlyDisconnectedWallet(): Boolean =
        prefs.getBoolean("wallet_explicitly_disconnected_v1", false)

    fun saveConnectedWalletAddress(address: String) {
        val clean = address.trim()
        if (clean.length !in 32..44) return
        prefs.edit()
            .putString("connected_wallet_address_v1", clean)
            .putBoolean("wallet_explicitly_disconnected_v1", false)
            .commit()
        // Auto-strip own connected wallet from external Wallet Watch list if previously added
        val existingWatched = loadWatchedWallets()
        if (existingWatched.any { it.isOwnWallet || it.address.equals(clean, ignoreCase = true) }) {
            saveWatchedWallets(
                existingWatched.filterNot { it.isOwnWallet || it.address.equals(clean, ignoreCase = true) },
            )
        }
    }

    fun clearClusterAuthCache(context: Context, cluster: String) {
        val clean = if (cluster == "devnet") "devnet" else "mainnet"
        context.getSharedPreferences("vigil_auth_v4_$clean", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
        context.getSharedPreferences("vigil_auth_v3_$clean", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    fun clearConnectedWalletSession(context: Context) {
        prefs.edit()
            .remove("connected_wallet_address_v1")
            .putBoolean("wallet_explicitly_disconnected_v1", true)
            .remove("own_wallet_guard_cursors_v1")
            .remove("cached_wallet_widget_snapshot_v1")
            .remove("notified_transfers_v1")
            .commit()
        clearClusterAuthCache(context, "mainnet")
        clearClusterAuthCache(context, "devnet")
    }

    fun loadOwnWalletGuardCursor(address: String, cluster: String): OwnWalletGuardCursor {
        val cleanAddr = address.trim()
        val cleanCluster = if (cluster == "devnet") "devnet" else "mainnet"
        val key = "$cleanCluster:$cleanAddr"
        val raw = prefs.getString("own_wallet_guard_cursors_v1", null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val root = JSONObject(raw)
                val entry = root.optJSONObject(key)
                if (entry != null) {
                    return OwnWalletGuardCursor(
                        address = cleanAddr,
                        cluster = cleanCluster,
                        baselineSeeded = entry.optBoolean("baselineSeeded", false),
                        lastNotifiedSignature = entry.optString("lastNotifiedSignature")
                            .takeIf { it.isNotBlank() && it != "null" },
                        lastNotifiedBlockTimeMs = entry.optLong("lastNotifiedBlockTimeMs", 0L),
                    )
                }
            }
        }
        return OwnWalletGuardCursor(
            address = cleanAddr,
            cluster = cleanCluster,
            baselineSeeded = false,
            lastNotifiedSignature = null,
            lastNotifiedBlockTimeMs = 0L,
        )
    }

    fun saveOwnWalletGuardCursor(cursor: OwnWalletGuardCursor) {
        val cleanAddr = cursor.address.trim()
        if (cleanAddr.length !in 32..44) return
        val cleanCluster = if (cursor.cluster == "devnet") "devnet" else "mainnet"
        val key = "$cleanCluster:$cleanAddr"
        val root = runCatching {
            val existing = prefs.getString("own_wallet_guard_cursors_v1", null)
            if (existing.isNullOrBlank()) JSONObject() else JSONObject(existing)
        }.getOrElse { JSONObject() }
        root.put(
            key,
            JSONObject()
                .put("baselineSeeded", cursor.baselineSeeded)
                .put("lastNotifiedSignature", cursor.lastNotifiedSignature ?: JSONObject.NULL)
                .put("lastNotifiedBlockTimeMs", cursor.lastNotifiedBlockTimeMs),
        )
        prefs.edit().putString("own_wallet_guard_cursors_v1", root.toString()).apply()
    }

    /**
     * Atomically records `(walletAddress, direction, signature)` as notified and returns `true`
     * ONLY the first time it is claimed across live Standard QR polling, Split Bill polling,
     * foreground wallet history sync, and background WorkManager monitoring.
     */
    fun tryClaimTransferNotification(
        walletAddress: String,
        direction: String,
        signature: String,
    ): Boolean {
        val cleanAddr = walletAddress.trim()
        val cleanDir = direction.trim().uppercase()
        val cleanSig = signature.trim()
        if (cleanAddr.length !in 32..44 || cleanDir.isEmpty() || cleanSig.length < 32) return false
        val key = "$cleanAddr|$cleanDir|$cleanSig"
        synchronized(TRANSFER_NOTIF_LOCK) {
            val existing = loadNotifiedTransferKeysInternal()
            if (key in existing) return false
            existing.add(key)
            val capped = if (existing.size > 160) {
                existing.toList().takeLast(160)
            } else {
                existing.toList()
            }
            val arr = JSONArray()
            capped.forEach { arr.put(it) }
            prefs.edit().putString("notified_transfers_v1", arr.toString()).commit()
            return true
        }
    }

    fun hasNotifiedTransfer(
        walletAddress: String,
        direction: String,
        signature: String,
    ): Boolean {
        val key = "${walletAddress.trim()}|${direction.trim().uppercase()}|${signature.trim()}"
        synchronized(TRANSFER_NOTIF_LOCK) {
            return key in loadNotifiedTransferKeysInternal()
        }
    }

    private fun loadNotifiedTransferKeysInternal(): LinkedHashSet<String> {
        val raw = prefs.getString("notified_transfers_v1", null) ?: return LinkedHashSet()
        return runCatching {
            val arr = JSONArray(raw)
            val set = LinkedHashSet<String>(arr.length() + 4)
            for (i in 0 until arr.length()) {
                val item = arr.optString(i, "").trim()
                if (item.isNotEmpty()) set.add(item)
            }
            set
        }.getOrElse { LinkedHashSet() }
    }

    fun loadExitPlans(): List<ExitPlan> {
        val raw = prefs.getString("exit_plans_json_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<ExitPlan>()
            val seenIds = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                if (!seenIds.add(id)) continue
                val triggeredKindStr = o.optString("triggeredKind").takeIf { it.isNotBlank() && it != "null" }
                val triggeredKind = triggeredKindStr?.let {
                    runCatching { ExitTriggerKind.valueOf(it) }.getOrNull()
                }
                list += ExitPlan(
                    id = id,
                    tokenAddress = o.getString("tokenAddress"),
                    symbol = o.getString("symbol").uppercase(),
                    name = o.optString("name", o.getString("symbol")),
                    imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
                    entryPriceUsd = o.optDouble("entryPriceUsd", 0.0),
                    baselineLiquidityUsd = o.optDouble("baselineLiquidityUsd", 0.0),
                    takeProfitPriceUsd = if (o.isNull("takeProfitPriceUsd")) null else o.optDouble("takeProfitPriceUsd").takeIf { it > 0.0 },
                    takeProfitPct = if (o.isNull("takeProfitPct")) null else o.optDouble("takeProfitPct"),
                    takeProfitSellPct = o.optInt("takeProfitSellPct", 50).coerceIn(10, 100),
                    stopLossPriceUsd = if (o.isNull("stopLossPriceUsd")) null else o.optDouble("stopLossPriceUsd").takeIf { it > 0.0 },
                    stopLossPct = if (o.isNull("stopLossPct")) null else o.optDouble("stopLossPct"),
                    rugLiquidityDropPct = if (o.isNull("rugLiquidityDropPct")) null else o.optDouble("rugLiquidityDropPct"),
                    active = o.optBoolean("active", true),
                    triggeredKind = triggeredKind,
                    triggeredReason = o.optString("triggeredReason").takeIf { it.isNotBlank() && it != "null" },
                    triggeredSellPct = if (o.isNull("triggeredSellPct")) null else o.optInt("triggeredSellPct"),
                    triggeredAtMs = if (o.isNull("triggeredAtMs")) null else o.optLong("triggeredAtMs"),
                    lastObservedPriceUsd = o.optDouble("lastObservedPriceUsd", 0.0),
                    lastObservedLiquidityUsd = o.optDouble("lastObservedLiquidityUsd", 0.0),
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                    cluster = o.optString("cluster", "mainnet").takeIf { it == "devnet" } ?: "mainnet",
                    walletAddress = o.optString("walletAddress", "").trim(),
                )
            }
            list
        }.getOrElse { emptyList() }
    }

    fun saveExitPlans(plans: List<ExitPlan>) {
        val arr = JSONArray()
        plans.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("tokenAddress", p.tokenAddress)
                    .put("symbol", p.symbol)
                    .put("name", p.name)
                    .put("imageUrl", p.imageUrl ?: JSONObject.NULL)
                    .put("entryPriceUsd", p.entryPriceUsd)
                    .put("baselineLiquidityUsd", p.baselineLiquidityUsd)
                    .put("takeProfitPriceUsd", p.takeProfitPriceUsd ?: JSONObject.NULL)
                    .put("takeProfitPct", p.takeProfitPct ?: JSONObject.NULL)
                    .put("takeProfitSellPct", p.takeProfitSellPct)
                    .put("stopLossPriceUsd", p.stopLossPriceUsd ?: JSONObject.NULL)
                    .put("stopLossPct", p.stopLossPct ?: JSONObject.NULL)
                    .put("rugLiquidityDropPct", p.rugLiquidityDropPct ?: JSONObject.NULL)
                    .put("active", p.active)
                    .put("triggeredKind", p.triggeredKind?.name ?: JSONObject.NULL)
                    .put("triggeredReason", p.triggeredReason ?: JSONObject.NULL)
                    .put("triggeredSellPct", p.triggeredSellPct ?: JSONObject.NULL)
                    .put("triggeredAtMs", p.triggeredAtMs ?: JSONObject.NULL)
                    .put("lastObservedPriceUsd", p.lastObservedPriceUsd)
                    .put("lastObservedLiquidityUsd", p.lastObservedLiquidityUsd)
                    .put("createdAtMs", p.createdAtMs)
                    .put("cluster", p.cluster)
                    .put("walletAddress", p.walletAddress),
            )
        }
        prefs.edit().putString("exit_plans_json_v1", arr.toString()).apply()
    }

    fun loadWatchedWallets(): List<WatchedWallet> {
        val raw = prefs.getString("watched_wallets_json_v1", null) ?: return emptyList()
        val connectedOwn = loadConnectedWalletAddress()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<WatchedWallet>()
            val seenAddresses = mutableSetOf<String>()
            var droppedOwnEntries = false
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val address = o.optString("address").trim()
                if (address.length !in 32..44 || !seenAddresses.add(address)) continue
                val isOwnWallet = o.optBoolean("isOwnWallet", false) ||
                    (connectedOwn != null && address.equals(connectedOwn, ignoreCase = true))
                if (isOwnWallet) {
                    // Own connected wallet is protected automatically; Wallet Watch is strictly external.
                    droppedOwnEntries = true
                    continue
                }
                val mode = runCatching {
                    WalletWatchMode.valueOf(o.optString("mode", WalletWatchMode.SWAPS_ONLY.name))
                }.getOrDefault(WalletWatchMode.SWAPS_ONLY)
                val notifyEnabled = o.optBoolean("notifyEnabled", false)
                list += WatchedWallet(
                    id = o.optString("id").ifBlank { "watch_$address" },
                    address = address,
                    label = o.optString("label").ifBlank { "${address.take(4)}...${address.takeLast(4)}" },
                    skrDomain = o.optString("skrDomain").takeIf { it.isNotBlank() && it != "null" },
                    mode = mode,
                    minUsd = o.optDouble("minUsd", 0.0).takeIf { it.isFinite() && it >= 0.0 } ?: 0.0,
                    isOwnWallet = false,
                    active = o.optBoolean("active", true),
                    notifyEnabled = notifyEnabled,
                    baselineSeeded = o.optBoolean("baselineSeeded", false),
                    lastNotifiedSignature = o.optString("lastNotifiedSignature").takeIf { it.isNotBlank() && it != "null" },
                    lastNotifiedBlockTimeMs = o.optLong("lastNotifiedBlockTimeMs", 0L),
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                )
            }
            if (droppedOwnEntries) {
                saveWatchedWallets(list)
            }
            list
        }.getOrElse { emptyList() }
    }

    fun saveWatchedWallets(wallets: List<WatchedWallet>) {
        val arr = JSONArray()
        wallets.distinctBy { it.address }.forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("address", w.address)
                    .put("label", w.label)
                    .put("skrDomain", w.skrDomain ?: JSONObject.NULL)
                    .put("mode", w.mode.name)
                    .put("minUsd", w.minUsd)
                    .put("isOwnWallet", w.isOwnWallet)
                    .put("active", w.active)
                    .put("notifyEnabled", w.notifyEnabled)
                    .put("baselineSeeded", w.baselineSeeded)
                    .put("lastNotifiedSignature", w.lastNotifiedSignature ?: JSONObject.NULL)
                    .put("lastNotifiedBlockTimeMs", w.lastNotifiedBlockTimeMs)
                    .put("createdAtMs", w.createdAtMs),
            )
        }
        prefs.edit().putString("watched_wallets_json_v1", arr.toString()).apply()
    }

    fun loadCachedWatchEvents(): List<WatchedWalletEvent> {
        val raw = prefs.getString("cached_watch_events_v1", null) ?: return emptyList()
        val connectedOwn = loadConnectedWalletAddress()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val evAddr = o.optString("walletAddress")
                    val evIsOwn = o.optBoolean("isOwnWallet", false) ||
                        (connectedOwn != null && evAddr.equals(connectedOwn, ignoreCase = true))
                    if (evIsOwn) continue
                    val actionKind = runCatching {
                        WatchedActionKind.valueOf(o.optString("actionKind", "BUY"))
                    }.getOrDefault(WatchedActionKind.BUY)
                    val safetyObj = o.optJSONObject("safety")
                    val safety = safetyObj?.let { s ->
                        WatchedTokenSafety(
                            mint = s.optString("mint"),
                            symbol = s.optString("symbol"),
                            verdict = runCatching {
                                WatchedSafetyVerdict.valueOf(s.optString("verdict", "CAUTION"))
                            }.getOrDefault(WatchedSafetyVerdict.CAUTION),
                            riskLevel = runCatching {
                                RiskLevel.valueOf(s.optString("riskLevel", "MODERATE"))
                            }.getOrDefault(RiskLevel.MODERATE),
                            riskScore = s.optInt("riskScore", 0),
                            liquidityUsd = s.optDouble("liquidityUsd", 0.0),
                            marketCapUsd = s.optDouble("marketCapUsd", 0.0),
                            canSell = s.optBoolean("canSell", true),
                            roundTripLossPct = if (s.isNull("roundTripLossPct")) null else s.optDouble("roundTripLossPct"),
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
                            targetSymbol = o.optString("targetSymbol"),
                            targetImageUrl = o.optString("targetImageUrl").takeIf { it.isNotBlank() && it != "null" },
                            targetAmount = o.optDouble("targetAmount", 0.0),
                            quoteMint = o.optString("quoteMint").takeIf { it.isNotBlank() && it != "null" },
                            quoteSymbol = o.optString("quoteSymbol").takeIf { it.isNotBlank() && it != "null" },
                            quoteAmount = if (o.isNull("quoteAmount")) null else o.optDouble("quoteAmount"),
                            usdValue = if (o.isNull("usdValue")) null else o.optDouble("usdValue"),
                            protocol = o.optString("protocol").takeIf { it.isNotBlank() && it != "null" },
                            counterparty = o.optString("counterparty").takeIf { it.isNotBlank() && it != "null" },
                            explorerUrl = o.optString("explorerUrl"),
                            safety = safety,
                            allowQuickBuy = o.optBoolean("allowQuickBuy", false),
                        ),
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    fun saveCachedWatchEvents(events: List<WatchedWalletEvent>) {
        val arr = JSONArray()
        events.take(40).forEach { ev ->
            val safetyJson = ev.safety?.let { s ->
                JSONObject()
                    .put("mint", s.mint)
                    .put("symbol", s.symbol)
                    .put("verdict", s.verdict.name)
                    .put("riskLevel", s.riskLevel.name)
                    .put("riskScore", s.riskScore)
                    .put("liquidityUsd", s.liquidityUsd)
                    .put("marketCapUsd", s.marketCapUsd)
                    .put("canSell", s.canSell)
                    .put("roundTripLossPct", s.roundTripLossPct ?: JSONObject.NULL)
                    .put("summary", s.summary)
            } ?: JSONObject.NULL
            arr.put(
                JSONObject()
                    .put("id", ev.id)
                    .put("signature", ev.signature)
                    .put("blockTimeMs", ev.blockTimeMs)
                    .put("walletAddress", ev.walletAddress)
                    .put("walletLabel", ev.walletLabel ?: JSONObject.NULL)
                    .put("isOwnWallet", ev.isOwnWallet)
                    .put("actionKind", ev.actionKind.name)
                    .put("headline", ev.headline)
                    .put("detailLine", ev.detailLine)
                    .put("targetMint", ev.targetMint)
                    .put("targetSymbol", ev.targetSymbol)
                    .put("targetImageUrl", ev.targetImageUrl ?: JSONObject.NULL)
                    .put("targetAmount", ev.targetAmount)
                    .put("quoteMint", ev.quoteMint ?: JSONObject.NULL)
                    .put("quoteSymbol", ev.quoteSymbol ?: JSONObject.NULL)
                    .put("quoteAmount", ev.quoteAmount ?: JSONObject.NULL)
                    .put("usdValue", ev.usdValue ?: JSONObject.NULL)
                    .put("protocol", ev.protocol ?: JSONObject.NULL)
                    .put("counterparty", ev.counterparty ?: JSONObject.NULL)
                    .put("explorerUrl", ev.explorerUrl)
                    .put("safety", safetyJson)
                    .put("allowQuickBuy", ev.allowQuickBuy),
            )
        }
        prefs.edit().putString("cached_watch_events_v1", arr.toString()).apply()
    }

    fun loadCachedRadarJson(): String? = prefs.getString("cached_radar_json_v6", null)
        ?: prefs.getString("cached_radar_json_v5", null)

    fun saveCachedRadarJson(rawJson: String) {
        prefs.edit().putString("cached_radar_json_v6", rawJson).apply()
    }

    fun loadWatchlistMints(): Set<String> {
        val raw = prefs.getString("watchlist_mints_v6", null)
        if (raw.isNullOrBlank()) {
            return linkedSetOf(
                "So11111111111111111111111111111111111111112",
                "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
                "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
            )
        }
        return runCatching {
            val arr = JSONArray(raw)
            val set = linkedSetOf<String>()
            for (i in 0 until arr.length()) {
                val m = arr.optString(i).trim()
                if (m.length in 32..44) set += m
            }
            set
        }.getOrElse { emptySet() }
    }

    fun saveWatchlistMints(mints: Set<String>) {
        val arr = JSONArray()
        mints.forEach { arr.put(it) }
        prefs.edit().putString("watchlist_mints_v6", arr.toString()).apply()
    }

    fun loadAlerts(): List<GuardAlert> {
        val raw = prefs.getString("guard_alerts_json_v6", null)
            ?: prefs.getString("guard_alerts_json", null)
        if (raw.isNullOrBlank()) {
            return defaultAlerts()
        }
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<GuardAlert>()
            val seenIds = mutableSetOf<String>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.getString("id")
                if (!seenIds.add(id)) continue
                val cond = runCatching { GuardCondition.valueOf(o.getString("condition")) }
                    .getOrDefault(GuardCondition.PRICE_BELOW)
                list += GuardAlert(
                    id = id,
                    symbol = o.getString("symbol").uppercase(),
                    tokenAddress = o.getString("tokenAddress"),
                    condition = cond,
                    threshold = o.getDouble("threshold"),
                    active = o.optBoolean("active", true),
                    triggered = o.optBoolean("triggered", false),
                    lastValue = o.optDouble("lastValue", 0.0),
                    repeat = o.optBoolean("repeat", false),
                    baselineLiquidityUsd = o.optDouble("baselineLiquidityUsd", 0.0),
                    imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                )
            }
            list
        }.getOrElse { defaultAlerts() }
    }

    fun saveAlerts(alerts: List<GuardAlert>) {
        val arr = JSONArray()
        alerts.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("symbol", a.symbol)
                    .put("tokenAddress", a.tokenAddress)
                    .put("condition", a.condition.name)
                    .put("threshold", a.threshold)
                    .put("active", a.active)
                    .put("triggered", a.triggered)
                    .put("lastValue", a.lastValue)
                    .put("repeat", a.repeat)
                    .put("baselineLiquidityUsd", a.baselineLiquidityUsd)
                    .put("imageUrl", a.imageUrl ?: JSONObject.NULL)
                    .put("createdAtMs", a.createdAtMs),
            )
        }
        prefs.edit().putString("guard_alerts_json_v6", arr.toString()).apply()
    }

    fun loadActivityReceipts(): List<ActivityReceipt> {
        val raw = prefs.getString("activity_receipts_v6", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        ActivityReceipt(
                            id = o.getString("id"),
                            type = o.optString("type", "SWAP"),
                            title = o.optString("title", "Solana Transaction"),
                            subtitle = o.optString("subtitle", ""),
                            amountSummary = o.optString("amountSummary", ""),
                            feeSummary = o.optString("feeSummary", ""),
                            signatureBase58 = o.optString("signatureBase58", ""),
                            explorerUrl = o.optString("explorerUrl").takeIf { it.isNotBlank() && it != "null" },
                            cluster = o.optString("cluster", "mainnet"),
                            status = o.optString("status", "Confirmed"),
                            timestampMs = o.optLong("timestampMs", System.currentTimeMillis()),
                            walletAddress = o.optString("walletAddress", ""),
                        ),
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    fun saveActivityReceipts(receipts: List<ActivityReceipt>) {
        val arr = JSONArray()
        receipts.take(30).forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("type", r.type)
                    .put("title", r.title)
                    .put("subtitle", r.subtitle)
                    .put("amountSummary", r.amountSummary)
                    .put("feeSummary", r.feeSummary)
                    .put("signatureBase58", r.signatureBase58)
                    .put("explorerUrl", r.explorerUrl ?: JSONObject.NULL)
                    .put("cluster", r.cluster)
                    .put("status", r.status)
                    .put("timestampMs", r.timestampMs)
                    .put("walletAddress", r.walletAddress),
            )
        }
        prefs.edit().putString("activity_receipts_v6", arr.toString()).apply()
    }

    fun loadWidgetMode(): WidgetDisplayMode {
        val raw = prefs.getString("widget_display_mode_v1", WidgetDisplayMode.AUTO.name)
            ?: WidgetDisplayMode.AUTO.name
        return runCatching { WidgetDisplayMode.valueOf(raw) }.getOrDefault(WidgetDisplayMode.AUTO)
    }

    fun saveWidgetMode(mode: WidgetDisplayMode) {
        prefs.edit().putString("widget_display_mode_v1", mode.name).apply()
    }

    fun loadWidgetCustomMints(): List<String> {
        val raw = prefs.getString("widget_custom_mints_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                val seen = HashSet<String>()
                for (i in 0 until arr.length()) {
                    val m = arr.optString(i).trim()
                    if (m.length in 32..44 && seen.add(m)) {
                        add(m)
                    }
                    if (size >= 4) break
                }
            }
        }.getOrElse { emptyList() }
    }

    fun saveWidgetCustomMints(mints: List<String>) {
        val arr = JSONArray()
        mints.map { it.trim() }
            .filter { it.length in 32..44 }
            .distinct()
            .take(4)
            .forEach { arr.put(it) }
        prefs.edit().putString("widget_custom_mints_v1", arr.toString()).apply()
    }

    fun hasCustomWidgetMints(): Boolean = prefs.contains("widget_custom_mints_v1")

    fun clearWidgetCustomMints() {
        prefs.edit().remove("widget_custom_mints_v1").apply()
    }

    /**
     * Resolves the 1..4 token mints monitored in Watchlist widget mode:
     * 1. Explicit user-configured widget token pins (if customized, even if temporarily empty while editing)
     * 2. Otherwise dynamically derived from active Exit Plans -> Starred Watchlist -> Active Price Alerts -> Wallet Holdings.
     */
    fun resolveEffectiveWidgetWatchMints(): List<String> {
        if (hasCustomWidgetMints()) return loadWidgetCustomMints()

        val ordered = LinkedHashSet<String>()
        loadExitPlans().filter { it.active }.forEach { p ->
            if (p.tokenAddress.length in 32..44) ordered += p.tokenAddress
        }
        loadWatchlistMints().forEach { m ->
            if (m.length in 32..44) ordered += m
        }
        loadAlerts().filter { it.active }.forEach { a ->
            if (a.tokenAddress.length in 32..44) ordered += a.tokenAddress
        }
        loadCachedWalletWidgetSnapshot()?.holdings?.forEach { h ->
            if (h.mint.length in 32..44) ordered += h.mint
        }
        if (ordered.isEmpty()) {
            ordered += "So11111111111111111111111111111111111111112"
        }
        return ordered.take(4)
    }

    fun saveCachedWalletWidgetSnapshot(snapshot: CachedWalletWidgetSnapshot) {
        val holdingsArr = JSONArray()
        snapshot.holdings.take(8).forEach { h ->
            holdingsArr.put(
                JSONObject()
                    .put("mint", h.mint)
                    .put("symbol", h.symbol)
                    .put("name", h.name)
                    .put("imageUrl", h.imageUrl ?: JSONObject.NULL)
                    .put("priceUsd", h.priceUsd)
                    .put("change24hPct", h.change24hPct)
                    .put("balance", h.balance ?: 0.0)
                    .put("valueUsd", h.valueUsd ?: 0.0),
            )
        }
        val root = JSONObject()
            .put("address", snapshot.address)
            .put("cluster", snapshot.cluster)
            .put("skrDomain", snapshot.skrDomain ?: JSONObject.NULL)
            .put("totalValueUsd", snapshot.totalValueUsd)
            .put("change24hUsd", snapshot.change24hUsd)
            .put("change24hPct", snapshot.change24hPct)
            .put("totalHoldingCount", snapshot.totalHoldingCount)
            .put("updatedAtMs", snapshot.updatedAtMs)
            .put("holdings", holdingsArr)
        prefs.edit().putString("cached_wallet_widget_snapshot_v1", root.toString()).apply()
        saveWidgetTokenCatalog(snapshot.holdings)
    }

    fun loadCachedWalletWidgetSnapshot(
        expectedAddress: String? = loadConnectedWalletAddress(),
        expectedCluster: String? = loadSolanaCluster(),
    ): CachedWalletWidgetSnapshot? {
        val raw = prefs.getString("cached_wallet_widget_snapshot_v1", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            val addr = o.optString("address").trim()
            val cluster = o.optString("cluster", "mainnet").trim()
            if (addr.length !in 32..44) return null
            if (!expectedAddress.isNullOrBlank() && !addr.equals(expectedAddress, ignoreCase = true)) {
                return null
            }
            if (!expectedCluster.isNullOrBlank() && !cluster.equals(expectedCluster, ignoreCase = true)) {
                return null
            }
            val arr = o.optJSONArray("holdings") ?: JSONArray()
            val holdings = buildList {
                for (i in 0 until arr.length()) {
                    val h = arr.optJSONObject(i) ?: continue
                    add(
                        WidgetTokenEntry(
                            mint = h.optString("mint"),
                            symbol = h.optString("symbol"),
                            name = h.optString("name"),
                            imageUrl = h.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
                            priceUsd = h.optDouble("priceUsd", 0.0),
                            change24hPct = h.optDouble("change24hPct", 0.0),
                            balance = h.optDouble("balance", 0.0),
                            valueUsd = h.optDouble("valueUsd", 0.0),
                        ),
                    )
                }
            }
            CachedWalletWidgetSnapshot(
                address = addr,
                cluster = cluster,
                skrDomain = o.optString("skrDomain").takeIf { it.isNotBlank() && it != "null" },
                totalValueUsd = o.optDouble("totalValueUsd", 0.0),
                change24hUsd = o.optDouble("change24hUsd", 0.0),
                change24hPct = o.optDouble("change24hPct", 0.0),
                totalHoldingCount = o.optInt("totalHoldingCount", holdings.size),
                holdings = holdings,
                updatedAtMs = o.optLong("updatedAtMs", 0L),
            )
        }.getOrNull()
    }

    fun saveWidgetTokenCatalog(entries: List<WidgetTokenEntry>) {
        if (entries.isEmpty()) return
        val merged = LinkedHashMap(loadWidgetTokenCatalog())
        entries.forEach { e ->
            if (e.mint.length in 32..44 && e.symbol.isNotBlank()) {
                val prev = merged[e.mint]
                merged[e.mint] = e.copy(
                    imageUrl = e.imageUrl ?: prev?.imageUrl,
                    priceUsd = if (e.priceUsd > 0.0) e.priceUsd else (prev?.priceUsd ?: 0.0),
                )
            }
        }
        val arr = JSONArray()
        merged.values.take(60).forEach { e ->
            arr.put(
                JSONObject()
                    .put("mint", e.mint)
                    .put("symbol", e.symbol)
                    .put("name", e.name)
                    .put("imageUrl", e.imageUrl ?: JSONObject.NULL)
                    .put("priceUsd", e.priceUsd)
                    .put("change24hPct", e.change24hPct),
            )
        }
        prefs.edit().putString("widget_token_catalog_v1", arr.toString()).apply()
    }

    fun loadWidgetTokenCatalog(): Map<String, WidgetTokenEntry> {
        val raw = prefs.getString("widget_token_catalog_v1", null) ?: return emptyMap()
        return runCatching {
            val arr = JSONArray(raw)
            val map = LinkedHashMap<String, WidgetTokenEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val mint = o.optString("mint").trim()
                if (mint.length !in 32..44) continue
                map[mint] = WidgetTokenEntry(
                    mint = mint,
                    symbol = o.optString("symbol", mint.take(4).uppercase()),
                    name = o.optString("name", o.optString("symbol", "Token")),
                    imageUrl = o.optString("imageUrl").takeIf { it.isNotBlank() && it != "null" },
                    priceUsd = o.optDouble("priceUsd", 0.0),
                    change24hPct = o.optDouble("change24hPct", 0.0),
                )
            }
            map
        }.getOrElse { emptyMap() }
    }

    fun loadAddressBookContacts(): List<AddressBookContact> {
        val raw = prefs.getString("address_book_contacts_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<AddressBookContact>(arr.length())
            val seenIds = HashSet<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val name = o.optString("name").trim()
                val addr = o.optString("addressOrDomain").trim()
                if (id.isBlank() || name.isBlank() || addr.isBlank() || !seenIds.add(id)) continue
                list += AddressBookContact(
                    id = id,
                    name = name,
                    addressOrDomain = addr,
                    resolvedAddress = o.optString("resolvedAddress").takeIf { it.isNotBlank() && it != "null" },
                    note = o.optString("note", ""),
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    lastUsedAtMs = o.optLong("lastUsedAtMs", 0L),
                )
            }
            list.sortedWith(
                compareByDescending<AddressBookContact> { it.lastUsedAtMs }
                    .thenBy { it.name.lowercase() },
            )
        }.getOrElse { emptyList() }
    }

    fun saveAddressBookContacts(contacts: List<AddressBookContact>) {
        val arr = JSONArray()
        val seenTargets = HashSet<String>()
        for (c in contacts) {
            val key = c.addressOrDomain.trim().lowercase()
            if (key.isBlank() || !seenTargets.add(key)) continue
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("name", c.name.trim())
                    .put("addressOrDomain", c.addressOrDomain.trim())
                    .put("resolvedAddress", c.resolvedAddress ?: JSONObject.NULL)
                    .put("note", c.note.trim())
                    .put("createdAtMs", c.createdAtMs)
                    .put("lastUsedAtMs", c.lastUsedAtMs),
            )
        }
        prefs.edit().putString("address_book_contacts_v1", arr.toString()).apply()
    }

    fun loadSplitBillSessions(): List<SplitBillSession> {
        val raw = prefs.getString("split_bill_sessions_v1", null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<SplitBillSession>(arr.length())
            val seenIds = HashSet<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val hostAddr = o.optString("hostWalletAddress").trim()
                if (id.isBlank() || hostAddr.isBlank() || !seenIds.add(id)) continue
                val pArr = o.optJSONArray("participants") ?: JSONArray()
                val participants = ArrayList<SplitBillParticipant>(pArr.length())
                for (j in 0 until pArr.length()) {
                    val po = pArr.optJSONObject(j) ?: continue
                    val ref = po.optString("referencePubkey").trim()
                    val label = po.optString("label").trim().ifBlank { "Person ${j + 1}" }
                    val isHost = po.optBoolean("isHost", false)
                    val parsedStatus = runCatching {
                        SplitPaymentStatus.valueOf(po.optString("status", "UNPAID"))
                    }.getOrElse {
                        if (po.optBoolean("isPaid", false)) SplitPaymentStatus.ON_CHAIN else SplitPaymentStatus.UNPAID
                    }
                    val paid = isHost || parsedStatus != SplitPaymentStatus.UNPAID || po.optBoolean("isPaid", false)
                    participants += SplitBillParticipant(
                        index = po.optInt("index", j + 1),
                        label = label,
                        referencePubkey = ref,
                        isHost = isHost,
                        fiatAmount = po.optDouble("fiatAmount", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        tokenAmount = po.optDouble("tokenAmount", 0.0).takeIf { it.isFinite() } ?: 0.0,
                        status = parsedStatus,
                        isPaid = paid,
                        signature = po.optString("signature").takeIf { it.isNotBlank() && it != "null" },
                        paidAtMs = if (po.has("paidAtMs") && !po.isNull("paidAtMs")) po.optLong("paidAtMs") else null,
                    )
                }
                if (participants.isEmpty()) continue
                val mode = runCatching {
                    SplitBillMode.valueOf(o.optString("splitMode", "EQUAL"))
                }.getOrDefault(SplitBillMode.EQUAL)
                list += SplitBillSession(
                    id = id,
                    title = o.optString("title", "Split bill").ifBlank { "Split bill" },
                    hostWalletAddress = hostAddr,
                    cluster = if (o.optString("cluster") == "devnet") "devnet" else "mainnet",
                    currencyCode = o.optString("currencyCode", "USD").ifBlank { "USD" },
                    subtotalFiat = o.optDouble("subtotalFiat", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    tipPercent = o.optInt("tipPercent", 0).coerceIn(0, 50),
                    totalFiat = o.optDouble("totalFiat", 0.0).takeIf { it.isFinite() } ?: 0.0,
                    tokenSymbol = if (o.optString("tokenSymbol") == "SOL") "SOL" else "USDC",
                    splitMode = mode,
                    includeHostShare = o.optBoolean("includeHostShare", true),
                    participants = participants,
                    createdAtMs = o.optLong("createdAtMs", System.currentTimeMillis()),
                )
            }
            list.sortedByDescending { it.createdAtMs }.take(20)
        }.getOrElse { emptyList() }
    }

    fun saveSplitBillSessions(sessions: List<SplitBillSession>) {
        val arr = JSONArray()
        sessions.take(20).forEach { s ->
            val pArr = JSONArray()
            s.participants.forEach { p ->
                pArr.put(
                    JSONObject()
                        .put("index", p.index)
                        .put("label", p.label)
                        .put("referencePubkey", p.referencePubkey)
                        .put("isHost", p.isHost)
                        .put("fiatAmount", p.fiatAmount)
                        .put("tokenAmount", p.tokenAmount)
                        .put("status", p.status.name)
                        .put("isPaid", p.isPaid)
                        .put("signature", p.signature ?: JSONObject.NULL)
                        .put("paidAtMs", p.paidAtMs ?: JSONObject.NULL),
                )
            }
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("title", s.title)
                    .put("hostWalletAddress", s.hostWalletAddress)
                    .put("cluster", s.cluster)
                    .put("currencyCode", s.currencyCode)
                    .put("subtotalFiat", s.subtotalFiat)
                    .put("tipPercent", s.tipPercent)
                    .put("totalFiat", s.totalFiat)
                    .put("tokenSymbol", s.tokenSymbol)
                    .put("splitMode", s.splitMode.name)
                    .put("includeHostShare", s.includeHostShare)
                    .put("participants", pArr)
                    .put("createdAtMs", s.createdAtMs),
            )
        }
        prefs.edit().putString("split_bill_sessions_v1", arr.toString()).apply()
    }

    fun saveUsdToFiatRates(rates: Map<String, Double>) {
        if (rates.isEmpty()) return
        val current = LinkedHashMap(loadUsdToFiatRates())
        rates.forEach { (k, v) ->
            if (v.isFinite() && v > 0.0) {
                current[k.uppercase()] = v
            }
        }
        val obj = JSONObject()
        current.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("usd_to_fiat_rates_v1", obj.toString()).apply()
    }

    fun loadUsdToFiatRates(): Map<String, Double> {
        val defaults = linkedMapOf(
            "USD" to 1.0,
            "IDR" to 16350.0,
            "EUR" to 0.92,
            "SGD" to 1.34,
            "JPY" to 154.0,
            "GBP" to 0.79,
        )
        val raw = prefs.getString("usd_to_fiat_rates_v1", null) ?: return defaults
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next().uppercase()
                val v = obj.optDouble(k, 0.0)
                if (v.isFinite() && v > 0.0) {
                    defaults[k] = v
                }
            }
        }
        defaults["USD"] = 1.0
        return defaults
    }

    fun loadDevnetMirrorMap(): Map<String, String> {
        val raw = prefs.getString("devnet_mirror_map_v1", null) ?: return emptyMap()
        val out = LinkedHashMap<String, String>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val dev = keys.next().trim()
                val main = obj.optString(dev, "").trim()
                if (dev.length in 32..44 && main.length in 32..44) {
                    out[dev] = main
                }
            }
        }
        return out
    }

    fun rememberDevnetMirror(devnetMint: String, mainnetMint: String) {
        val dev = devnetMint.trim()
        val main = mainnetMint.trim()
        if (dev.length !in 32..44 || main.length !in 32..44) return
        val current = loadDevnetMirrorMap().toMutableMap()
        if (current[dev] == main) return
        current[dev] = main
        val trimmed = current.entries.toList().takeLast(200)
        val obj = JSONObject()
        trimmed.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString("devnet_mirror_map_v1", obj.toString()).apply()
    }

    fun loadVoiceWakeEnabled(): Boolean {
        return prefs.getBoolean("voice_wake_enabled_v1", false)
    }

    fun saveVoiceWakeEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("voice_wake_enabled_v1", enabled).apply()
    }

    fun clearCachedMarketSnapshots() {
        prefs.edit()
            .remove("cached_radar_json_v6")
            .remove("cached_radar_json_v5")
            .remove("cached_radar_json")
            .remove("cached_watch_events_v1")
            .remove("cached_wallet_watch_events_v1")
            .apply()
    }

    private fun defaultAlerts(): List<GuardAlert> = listOf(
        GuardAlert(
            id = "guard_sol_drop",
            symbol = "SOL",
            tokenAddress = "So11111111111111111111111111111111111111112",
            condition = GuardCondition.PRICE_BELOW,
            threshold = 55.0,
            active = true,
            repeat = false,
        ),
        GuardAlert(
            id = "guard_jup_liq",
            symbol = "JUP",
            tokenAddress = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            condition = GuardCondition.LIQUIDITY_DROP,
            threshold = 25.0,
            active = true,
            repeat = false,
            baselineLiquidityUsd = 1_500_000.0,
        ),
    )
}
