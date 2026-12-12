package com.vigilseeker.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import android.widget.Toast
import com.vigilseeker.app.MainActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.PriceFormatter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VigilHomeWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = GuardAlertStore(context)
                val bundle = VigilApiClient().loadRadar(store.loadProxyUrl())
                renderAll(context, appWidgetManager, appWidgetIds, bundle.market, bundle.pools)
            } catch (_: Exception) {
                renderCached(context, appWidgetManager, appWidgetIds)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_REFRESH -> {
                val mgr = AppWidgetManager.getInstance(context)
                val ids = mgr.getAppWidgetIds(ComponentName(context, VigilHomeWidgetProvider::class.java))
                if (ids.isNotEmpty()) {
                    onUpdate(context, mgr, ids)
                }
            }
            ACTION_WIDGET_PINNED -> {
                Toast.makeText(context, "VIGIL Widget added to Home Screen", Toast.LENGTH_SHORT).show()
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.vigilseeker.app.widget.ACTION_REFRESH"
        const val ACTION_WIDGET_PINNED = "com.vigilseeker.app.widget.ACTION_WIDGET_PINNED"

        fun updateFromApp(
            context: Context,
            market: MarketOverview,
            pools: List<PoolRadarItem>,
        ) {
            val prefs = context.getSharedPreferences("vigil_widget_cache", Context.MODE_PRIVATE)
            val alertCount = GuardAlertStore(context).loadAlerts().count { it.active }
            val riskiest = pools.maxByOrNull { it.riskScore }
            val highCount = pools.count { it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL }
            val posture = when {
                alertCount > 0 && highCount > 0 -> "$alertCount alerts · $highCount risky"
                alertCount > 0 -> "$alertCount alerts active"
                highCount > 0 -> "$highCount flagged"
                else -> "Markets calm"
            }
            val skrChg = market.skrChange24h ?: 0.0
            prefs.edit()
                .putString("sol_price", PriceFormatter.formatUsdPrice(market.solPriceUsd))
                .putString("sol_change", "${PriceFormatter.formatSignedPct(market.solChange24h)} 24h")
                .putBoolean("sol_up", market.solChange24h >= 0)
                .putString("skr_price", market.skrPriceUsd?.let { PriceFormatter.formatUsdPrice(it) } ?: "--")
                .putString("skr_change", "${PriceFormatter.formatSignedPct(skrChg)} 24h")
                .putBoolean("skr_up", skrChg >= 0)
                .putString(
                    "top_risk",
                    riskiest?.let { "Flagged: ${it.symbol} (${PriceFormatter.formatCompactUsd(it.liquidityUsd)} liq)" }
                        ?: "Tap to inspect Solana pools",
                )
                .putString("posture", posture)
                .apply()

            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, VigilHomeWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                renderAll(context, mgr, ids, market, pools)
            }
        }

        private fun renderAll(
            context: Context,
            mgr: AppWidgetManager,
            ids: IntArray,
            market: MarketOverview,
            pools: List<PoolRadarItem>,
        ) {
            val alertCount = GuardAlertStore(context).loadAlerts().count { it.active }
            val riskiest = pools.maxByOrNull { it.riskScore }
            val highCount = pools.count { it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL }
            val posture = when {
                alertCount > 0 && highCount > 0 -> "$alertCount alerts · $highCount risky"
                alertCount > 0 -> "$alertCount alerts active"
                highCount > 0 -> "$highCount flagged"
                else -> "Markets calm"
            }
            val solStr = PriceFormatter.formatUsdPrice(market.solPriceUsd)
            val solChange = "${PriceFormatter.formatSignedPct(market.solChange24h)} 24h"
            val solUp = market.solChange24h >= 0
            val skrStr = market.skrPriceUsd?.let { PriceFormatter.formatUsdPrice(it) } ?: "--"
            val skrChgVal = market.skrChange24h ?: 0.0
            val skrChange = "${PriceFormatter.formatSignedPct(skrChgVal)} 24h"
            val skrUp = skrChgVal >= 0
            val topRisk = riskiest?.let { "Flagged: ${it.symbol} (${PriceFormatter.formatCompactUsd(it.liquidityUsd)} liq)" }
                ?: "Tap to inspect Solana pools"

            ids.forEach { widgetId ->
                mgr.updateAppWidget(
                    widgetId,
                    buildViews(context, solStr, solChange, solUp, skrStr, skrChange, skrUp, topRisk, posture),
                )
            }
        }

        private fun renderCached(context: Context, mgr: AppWidgetManager, ids: IntArray) {
            val prefs = context.getSharedPreferences("vigil_widget_cache", Context.MODE_PRIVATE)
            val views = buildViews(
                context = context,
                solStr = prefs.getString("sol_price", "$57.80") ?: "$57.80",
                solChange = prefs.getString("sol_change", "↗ 0.40% 24h") ?: "↗ 0.40% 24h",
                solUp = prefs.getBoolean("sol_up", true),
                skrStr = prefs.getString("skr_price", "$0.0082") ?: "$0.0082",
                skrChange = prefs.getString("skr_change", "↗ 0.20% 24h") ?: "↗ 0.20% 24h",
                skrUp = prefs.getBoolean("skr_up", true),
                topRisk = prefs.getString("top_risk", "Tap to open Markets") ?: "Tap to open Markets",
                posture = prefs.getString("posture", "CoinGecko live") ?: "CoinGecko live",
            )
            ids.forEach { mgr.updateAppWidget(it, views) }
        }

        private fun buildViews(
            context: Context,
            solStr: String,
            solChange: String,
            solUp: Boolean,
            skrStr: String,
            skrChange: String,
            skrUp: Boolean,
            topRisk: String,
            posture: String,
        ): RemoteViews {
            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationHelper.EXTRA_OPEN_TAB, "MARKETS")
            }
            val launchPi = PendingIntent.getActivity(
                context,
                100,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val alertsIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(NotificationHelper.EXTRA_OPEN_TAB, "ALERTS")
            }
            val alertsPi = PendingIntent.getActivity(
                context,
                102,
                alertsIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val refreshIntent = Intent(context, VigilHomeWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPi = PendingIntent.getBroadcast(
                context,
                101,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            return RemoteViews(context.packageName, R.layout.widget_vigil_home).apply {
                setTextViewText(R.id.widget_sol_price, solStr)
                setTextViewText(R.id.widget_sol_change, solChange)
                setTextColor(
                    R.id.widget_sol_change,
                    if (solUp) Color.parseColor("#2DD48F") else Color.parseColor("#F25C69"),
                )
                setTextViewText(R.id.widget_skr_price, skrStr)
                setTextViewText(R.id.widget_skr_change, skrChange)
                setTextColor(
                    R.id.widget_skr_change,
                    if (skrUp) Color.parseColor("#2DD48F") else Color.parseColor("#F25C69"),
                )
                setTextViewText(R.id.widget_top_risk, topRisk)
                setTextViewText(R.id.widget_posture, posture)
                setOnClickPendingIntent(R.id.widget_root, launchPi)
                setOnClickPendingIntent(R.id.widget_top_risk, alertsPi)
                setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)
            }
        }
    }
}
