package com.vigilseeker.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.util.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * Periodic Android WorkManager background sentinel.
 * Polls the VIGIL CoinGecko Analyst Pro proxy every 15 minutes even when the app is closed,
 * evaluates active price and liquidity risk guards, and fires Android heads-up alerts.
 */
class AlertMonitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = GuardAlertStore(applicationContext)
        val alerts = store.loadAlerts()
        if (alerts.none { it.active }) return Result.success()

        val api = VigilApiClient()
        val bundle = runCatching { api.loadRadar(store.loadProxyUrl()) }.getOrNull()
            ?: return Result.retry()

        val updated = alerts.map { alert ->
            if (!alert.active) return@map alert
            val pool = bundle.pools.firstOrNull {
                it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true) ||
                    it.symbol.equals(alert.symbol, ignoreCase = true)
            }
            val currentVal = when (alert.condition) {
                GuardCondition.RISK_ABOVE -> pool?.riskScore?.toDouble() ?: 0.0
                GuardCondition.PRICE_BELOW, GuardCondition.PRICE_ABOVE -> {
                    when (alert.symbol.uppercase()) {
                        "SOL" -> bundle.market.solPriceUsd
                        "JUP" -> bundle.market.jupPriceUsd ?: pool?.priceUsd ?: 0.0
                        "BONK" -> bundle.market.bonkPriceUsd ?: pool?.priceUsd ?: 0.0
                        "SKR" -> bundle.market.skrPriceUsd ?: pool?.priceUsd ?: 0.0
                        else -> pool?.priceUsd ?: 0.0
                    }
                }
            }
            if (currentVal <= 0.0) return@map alert

            val hit = when (alert.condition) {
                GuardCondition.PRICE_BELOW -> currentVal <= alert.threshold
                GuardCondition.PRICE_ABOVE -> currentVal >= alert.threshold
                GuardCondition.RISK_ABOVE -> currentVal >= alert.threshold
            }

            if (hit && !alert.triggered) {
                val title = when (alert.condition) {
                    GuardCondition.RISK_ABOVE -> "${alert.symbol} Risk Score ${currentVal.toInt()}"
                    GuardCondition.PRICE_BELOW -> "${alert.symbol} dropped to \$${String.format("%.4f", currentVal)}"
                    GuardCondition.PRICE_ABOVE -> "${alert.symbol} reached \$${String.format("%.4f", currentVal)}"
                }
                val body = "Threshold crossed on live CoinGecko Solana feed. Tap to open VIGIL dossier."
                NotificationHelper.sendGuardNotification(
                    context = applicationContext,
                    id = alert.id.hashCode(),
                    title = title,
                    body = body,
                )
            }
            alert.copy(triggered = hit, lastValue = currentVal)
        }
        store.saveAlerts(updated)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_WORK_NAME = "vigil_background_alert_monitor"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<AlertMonitorWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        fun runOnceNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = androidx.work.OneTimeWorkRequestBuilder<AlertMonitorWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueue(req)
        }
    }
}
