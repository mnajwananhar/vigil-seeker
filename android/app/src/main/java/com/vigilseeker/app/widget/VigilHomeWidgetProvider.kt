package com.vigilseeker.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.widget.RemoteViews
import com.vigilseeker.app.MainActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.MarketOverview
import com.vigilseeker.app.data.PoolRadarItem
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.ui.components.Formatters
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
        if (intent.action == ACTION_REFRESH) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, VigilHomeWidgetProvider::class.java))
            if (ids.isNotEmpty()) {
                onUpdate(context, mgr, ids)
            }
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.vigilseeker.app.widget.ACTION_REFRESH"

        fun updateFromApp(
            context: Context,
            market: MarketOverview,
            pools: List<PoolRadarItem>,
        ) {
            val prefs = context.getSharedPreferences("vigil_widget_cache", Context.MODE_PRIVATE)
            val riskiest = pools.maxByOrNull { it.riskScore }
            val highCount = pools.count { it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL }
            val posture = when {
                highCount >= 5 -> "$highCount high-risk"
                highCount >= 1 -> "$highCount flagged"
                else -> "All calm"
            }
            val skrChg = market.skrChange24h ?: 0.0
            prefs.edit()
                .putString("sol_price", Formatters.price(market.solPriceUsd))
                .putString("sol_change", "${Formatters.pct(market.solChange24h)} today")
                .putBoolean("sol_up", market.solChange24h >= 0)
                .putString("skr_price", market.skrPriceUsd?.let { Formatters.price(it) } ?: "—")
                .putString("skr_change", "${Formatters.pct(skrChg)} today")
                .putBoolean("skr_up", skrChg >= 0)
                .putString(
                    "top_risk",
                    riskiest?.let { "Top risk · ${it.symbol} · Safety ${it.healthScore}" } ?: "Monitoring Solana DEX",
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
            val riskiest = pools.maxByOrNull { it.riskScore }
            val highCount = pools.count { it.riskLevel == RiskLevel.HIGH || it.riskLevel == RiskLevel.CRITICAL }
            val posture = when {
                highCount >= 5 -> "$highCount high-risk"
                highCount >= 1 -> "$highCount flagged"
                else -> "All calm"
            }
            val solStr = Formatters.price(market.solPriceUsd)
            val solChange = "${Formatters.pct(market.solChange24h)} today"
            val solUp = market.solChange24h >= 0
            val skrStr = market.skrPriceUsd?.let { Formatters.price(it) } ?: "—"
            val skrChgVal = market.skrChange24h ?: 0.0
            val skrChange = "${Formatters.pct(skrChgVal)} today"
            val skrUp = skrChgVal >= 0
            val topRisk = riskiest?.let { "Top risk · ${it.symbol} · Safety ${it.healthScore}" } ?: "Monitoring Solana DEX"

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
                solStr = prefs.getString("sol_price", "$58.20") ?: "$58.20",
                solChange = prefs.getString("sol_change", "-5.5% today") ?: "-5.5% today",
                solUp = prefs.getBoolean("sol_up", false),
                skrStr = prefs.getString("skr_price", "$0.00817") ?: "$0.00817",
                skrChange = prefs.getString("skr_change", "-5.2% today") ?: "-5.2% today",
                skrUp = prefs.getBoolean("skr_up", false),
                topRisk = prefs.getString("top_risk", "Tap to open Markets") ?: "Tap to open Markets",
                posture = prefs.getString("posture", "4 flagged") ?: "4 flagged",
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
            }
            val launchPi = PendingIntent.getActivity(
                context,
                100,
                launchIntent,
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
                    if (solUp) Color.parseColor("#00A854") else Color.parseColor("#E11D48"),
                )
                setTextViewText(R.id.widget_skr_price, skrStr)
                setTextViewText(R.id.widget_skr_change, skrChange)
                setTextColor(
                    R.id.widget_skr_change,
                    if (skrUp) Color.parseColor("#00A854") else Color.parseColor("#E11D48"),
                )
                setTextViewText(R.id.widget_top_risk, topRisk)
                setTextViewText(R.id.widget_posture, posture)
                setOnClickPendingIntent(R.id.widget_root, launchPi)
                setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPi)
            }
        }
    }
}
