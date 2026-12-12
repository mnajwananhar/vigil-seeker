package com.vigilseeker.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.util.AlertEvaluator
import com.vigilseeker.app.util.NotificationHelper
import java.util.concurrent.TimeUnit

/**
 * Single unique periodic Android WorkManager background sentinel (15-minute cadence).
 * Fetches both live batch prices (/api/v1/prices for any of 51M+ Solana tokens) and
 * trending pool metrics, evaluates all 6 GuardCondition types via AlertEvaluator,
 * respects one-time vs repeat alerts, and fires actionable Quick Swap notifications.
 */
class AlertMonitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = GuardAlertStore(applicationContext)
        val alerts = store.loadAlerts()
        val activeAlerts = alerts.filter { it.active }
        if (activeAlerts.isEmpty()) return Result.success()

        val proxyUrl = store.loadProxyUrl()
        val api = VigilApiClient()

        val mints = activeAlerts.map { it.tokenAddress }.distinct()
        val batchPrices = runCatching { api.fetchBatchPrices(proxyUrl, mints) }.getOrDefault(emptyMap())
        val radarBundle = runCatching { api.loadRadar(proxyUrl) }.getOrNull()

        if (batchPrices.isEmpty() && radarBundle == null) {
            return Result.retry()
        }

        val solMint = "So11111111111111111111111111111111111111112"
        val updated = alerts.map { alert ->
            if (!alert.active) return@map alert
            val pool = radarBundle?.pools?.firstOrNull {
                it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true) ||
                    it.symbol.equals(alert.symbol, ignoreCase = true)
            }
            val livePrice = batchPrices[alert.tokenAddress]?.first
                ?: if (alert.tokenAddress == solMint) radarBundle?.market?.solPriceUsd?.takeIf { it > 0 } else null
                ?: pool?.priceUsd
            val liveCh24 = batchPrices[alert.tokenAddress]?.second
                ?: if (alert.tokenAddress == solMint) radarBundle?.market?.solChange24h else null
                ?: pool?.priceChange24h

            val obs = if (pool != null) {
                AlertEvaluator.observationFromPool(pool, livePrice).copy(
                    priceChange24h = liveCh24 ?: pool.priceChange24h,
                )
            } else {
                AlertEvaluator.EvaluationObservation(
                    priceUsd = livePrice,
                    priceChange24h = liveCh24,
                    riskScore = if (alert.tokenAddress == solMint) 0 else null,
                )
            }

            val eval = AlertEvaluator.evaluate(alert, obs)
            val observedVal = eval.observedValue ?: return@map alert

            if (eval.triggered && !alert.triggered) {
                NotificationHelper.sendGuardNotification(
                    context = applicationContext,
                    id = alert.id.hashCode(),
                    title = "VIGIL Alert: ${alert.symbol}",
                    body = eval.humanReason,
                    tokenMint = alert.tokenAddress,
                )
                alert.copy(
                    triggered = true,
                    active = alert.repeat,
                    lastValue = observedVal,
                )
            } else {
                alert.copy(triggered = eval.triggered, lastValue = observedVal)
            }
        }
        store.saveAlerts(updated)
        return Result.success()
    }

    companion object {
        private const val UNIQUE_PERIODIC_NAME = "vigil_background_alert_monitor"
        private const val UNIQUE_ONEOFF_NAME = "vigil_background_alert_now"

        fun schedule(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<AlertMonitorWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        fun runOnceNow(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = OneTimeWorkRequestBuilder<AlertMonitorWorker>()
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                UNIQUE_ONEOFF_NAME,
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
