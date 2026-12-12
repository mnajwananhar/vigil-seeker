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

    private val prefs = context.getSharedPreferences("vigil_seeker_prefs", Context.MODE_PRIVATE)

    fun loadProxyUrl(): String =
        prefs.getString("proxy_url", VigilApiClient.DEFAULT_PROXY_URL)
            ?: VigilApiClient.DEFAULT_PROXY_URL

    fun saveProxyUrl(url: String) {
        prefs.edit().putString("proxy_url", url.trim()).apply()
    }

    fun loadSolanaCluster(): String =
        prefs.getString("solana_cluster", "mainnet") ?: "mainnet"

    fun saveSolanaCluster(cluster: String) {
        val clean = if (cluster == "devnet") "devnet" else "mainnet"
        prefs.edit().putString("solana_cluster", clean).apply()
    }

    fun loadShakeAuditEnabled(): Boolean =
        prefs.getBoolean("shake_audit_enabled_v1", false)

    fun saveShakeAuditEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("shake_audit_enabled_v1", enabled).apply()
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
                    .put("timestampMs", r.timestampMs),
            )
        }
        prefs.edit().putString("activity_receipts_v6", arr.toString()).apply()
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
