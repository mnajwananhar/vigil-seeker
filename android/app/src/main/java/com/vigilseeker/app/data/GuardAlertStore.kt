package com.vigilseeker.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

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

    // Instant cold-start disk cache for live CoinGecko radar snapshot (<80ms first paint!)
    fun loadCachedRadarJson(): String? = prefs.getString("cached_radar_json_v5", null)

    fun saveCachedRadarJson(rawJson: String) {
        prefs.edit().putString("cached_radar_json_v5", rawJson).apply()
    }

    fun loadAlerts(): List<GuardAlert> {
        val raw = prefs.getString("guard_alerts_json", null)
        if (raw.isNullOrBlank()) {
            return defaultAlerts()
        }
        return runCatching {
            val arr = JSONArray(raw)
            val seen = mutableSetOf<String>()
            val deduped = mutableListOf<GuardAlert>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val sym = o.getString("symbol").uppercase()
                val cond = GuardCondition.valueOf(o.getString("condition"))
                val key = "${sym}_${cond.name}"
                if (seen.add(key)) {
                    deduped += GuardAlert(
                        id = o.getString("id"),
                        symbol = sym,
                        tokenAddress = o.getString("tokenAddress"),
                        condition = cond,
                        threshold = o.getDouble("threshold"),
                        active = o.optBoolean("active", true),
                        triggered = o.optBoolean("triggered", false),
                        lastValue = o.optDouble("lastValue", 0.0),
                    )
                }
            }
            deduped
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
                    .put("lastValue", a.lastValue),
            )
        }
        prefs.edit().putString("guard_alerts_json", arr.toString()).apply()
    }

    private fun defaultAlerts(): List<GuardAlert> = listOf(
        GuardAlert(
            id = "guard_sol_drop",
            symbol = "SOL",
            tokenAddress = "So11111111111111111111111111111111111111112",
            condition = GuardCondition.PRICE_BELOW,
            threshold = 55.0,
            active = true,
        ),
        GuardAlert(
            id = "guard_jup_risk",
            symbol = "JUP",
            tokenAddress = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
            condition = GuardCondition.RISK_ABOVE,
            threshold = 50.0,
            active = true,
        ),
    )
}
