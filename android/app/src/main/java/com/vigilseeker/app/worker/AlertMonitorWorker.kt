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
import com.vigilseeker.app.data.ExitTriggerKind
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.OwnWalletGuardCursor
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.util.AlertEvaluator
import com.vigilseeker.app.util.ExitPlanEvaluator
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.WalletWatchEvaluator
import com.vigilseeker.app.widget.VigilHomeWidgetProvider
import java.util.concurrent.TimeUnit

/**
 * Single unique periodic Android WorkManager background sentinel (15-minute cadence).
 * Evaluates:
 * 1. Automatic Built-In Own-Wallet Outflow & Swap Protection (always active when connected).
 * 2. External Watched Wallets (Smart-Money / Trader Copy-Alerts).
 * 3. Self-Custody Exit Plans (Take Profit, Stop Loss, and Rug Liquidity Guard).
 * 4. Price & Safety Guard Alerts (all 6 GuardCondition types).
 */
class AlertMonitorWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = GuardAlertStore(applicationContext)
        val alerts = store.loadAlerts()
        val exitPlans = store.loadExitPlans()
        val connectedOwn = store.loadConnectedWalletAddress()
        val watchedWallets = store.loadWatchedWallets()
        val activeAlerts = alerts.filter { it.active }
        val activePlans = exitPlans.filter { it.active && !it.isTriggered }
        val hasOwnGuardWork = !connectedOwn.isNullOrBlank()
        val hasWatchWork = watchedWallets.any { (it.active && it.notifyEnabled) || !it.baselineSeeded }
        if (activeAlerts.isEmpty() && activePlans.isEmpty() && !hasWatchWork && !hasOwnGuardWork) {
            return Result.success()
        }

        val proxyUrl = store.loadProxyUrl()
        val cluster = store.loadSolanaCluster()
        val api = VigilApiClient()

        // 0A. Always-On Built-In Protection for Connected Wallet (Real Mainnet Outflows & External Swaps)
        var ownGuardSucceeded = !hasOwnGuardWork
        if (!connectedOwn.isNullOrBlank()) {
            val ownCursor = store.loadOwnWalletGuardCursor(connectedOwn, "mainnet")
            val knownLocalSigs = store.loadActivityReceipts()
                .mapNotNull { it.signatureBase58.takeIf { s -> s.isNotBlank() } }
                .toHashSet()
            val syntheticOwn = WatchedWallet(
                id = "own_guard_$connectedOwn",
                address = connectedOwn,
                label = "Your wallet",
                mode = WalletWatchMode.ALL_MOVES,
                minUsd = 0.0,
                isOwnWallet = true,
                active = true,
                notifyEnabled = true,
                baselineSeeded = ownCursor.baselineSeeded,
                lastNotifiedSignature = ownCursor.lastNotifiedSignature,
                lastNotifiedBlockTimeMs = ownCursor.lastNotifiedBlockTimeMs,
            )
            val ownFeed = runCatching {
                api.fetchWalletWatchFeed(
                    proxyBaseUrl = proxyUrl,
                    wallets = listOf(syntheticOwn),
                    network = "mainnet",
                    limitPerWallet = 8,
                )
            }.getOrNull()
            if (ownFeed != null) {
                ownGuardSucceeded = true
                val filteredOwnEvents = ownFeed.events.filterNot { it.signature in knownLocalSigs }
                val ownOutcome = WalletWatchEvaluator.evaluate(
                    wallets = listOf(syntheticOwn),
                    cursors = ownFeed.cursors,
                    events = filteredOwnEvents,
                    connectedWalletAddress = connectedOwn,
                )
                ownOutcome.notifications.forEach { n ->
                    NotificationHelper.sendWalletWatchNotification(
                        context = applicationContext,
                        id = n.notificationId,
                        title = n.title,
                        body = n.body,
                        targetMint = n.targetMint,
                        allowQuickBuy = false,
                        isOwnOutflowEmergency = n.isOwnOutflowEmergency,
                    )
                }
                val updatedSynthetic = ownOutcome.updatedWallets.firstOrNull() ?: syntheticOwn
                store.saveOwnWalletGuardCursor(
                    OwnWalletGuardCursor(
                        address = connectedOwn,
                        cluster = "mainnet",
                        baselineSeeded = updatedSynthetic.baselineSeeded,
                        lastNotifiedSignature = updatedSynthetic.lastNotifiedSignature,
                        lastNotifiedBlockTimeMs = updatedSynthetic.lastNotifiedBlockTimeMs,
                    ),
                )
            }
        }

        // 0B. Evaluate External Watched Wallets (Smart-Money Copy-Alert)
        var watchSucceeded = !hasWatchWork
        if (hasWatchWork) {
            val feedRes = runCatching {
                api.fetchWalletWatchFeed(
                    proxyBaseUrl = proxyUrl,
                    wallets = watchedWallets,
                    network = cluster,
                    limitPerWallet = 10,
                )
            }.getOrNull()
            if (feedRes != null) {
                watchSucceeded = true
                val outcome = WalletWatchEvaluator.evaluate(
                    wallets = watchedWallets,
                    cursors = feedRes.cursors,
                    events = feedRes.events,
                    connectedWalletAddress = connectedOwn,
                )
                outcome.notifications.forEach { n ->
                    NotificationHelper.sendWalletWatchNotification(
                        context = applicationContext,
                        id = n.notificationId,
                        title = n.title,
                        body = n.body,
                        targetMint = n.targetMint,
                        allowQuickBuy = n.allowQuickBuy,
                        isOwnOutflowEmergency = n.isOwnOutflowEmergency,
                    )
                }
                store.saveWatchedWallets(outcome.updatedWallets)
                if (feedRes.events.isNotEmpty()) {
                    store.saveCachedWatchEvents(feedRes.events)
                }
            }
        }

        if (activeAlerts.isEmpty() && activePlans.isEmpty()) {
            return if (watchSucceeded && ownGuardSucceeded) Result.success() else Result.retry()
        }

        val allMints = (activeAlerts.map { it.tokenAddress } + activePlans.map { it.tokenAddress }).distinct()
        val snapshotMints = activePlans.map { it.tokenAddress }.distinct()
        val batchPrices = runCatching { api.fetchBatchPrices(proxyUrl, allMints) }.getOrDefault(emptyMap())
        val tokenSnapshots = if (snapshotMints.isNotEmpty()) {
            runCatching { api.fetchMultiTokenSnapshots(proxyUrl, snapshotMints) }.getOrDefault(emptyMap())
        } else {
            emptyMap()
        }
        val radarBundle = runCatching { api.loadRadar(proxyUrl) }.getOrNull()

        if (batchPrices.isEmpty() && tokenSnapshots.isEmpty() && radarBundle == null) {
            return if (watchSucceeded && hasWatchWork) Result.success() else Result.retry()
        }

        val solMint = "So11111111111111111111111111111111111111112"

        // 1. Evaluate Self-Custody Exit Plans (TP / SL / Rug Guard)
        if (activePlans.isNotEmpty()) {
            val updatedPlans = exitPlans.map { plan ->
                if (!plan.active || plan.isTriggered) return@map plan
                val snap = tokenSnapshots[plan.tokenAddress]
                val pool = radarBundle?.pools?.firstOrNull {
                    it.tokenAddress.equals(plan.tokenAddress, ignoreCase = true)
                }
                val livePrice = batchPrices[plan.tokenAddress]?.first
                    ?: snap?.priceUsd?.takeIf { it > 0.0 }
                    ?: pool?.priceUsd?.takeIf { it > 0.0 }
                val liveLiq = snap?.liquidityUsd?.takeIf { it > 0.0 }
                    ?: pool?.liquidityUsd?.takeIf { it > 0.0 }
                val liveRisk = snap?.riskScore ?: pool?.riskScore

                val eval = ExitPlanEvaluator.evaluate(
                    plan = plan,
                    obs = ExitPlanEvaluator.ExitObservation(
                        priceUsd = livePrice,
                        liquidityUsd = liveLiq,
                        riskScore = liveRisk,
                    ),
                )
                val nextPrice = livePrice ?: plan.lastObservedPriceUsd
                val nextLiq = liveLiq ?: plan.lastObservedLiquidityUsd
                if (eval.triggered && eval.triggeredKind != null && eval.sellPct != null) {
                    NotificationHelper.sendExitPlanNotification(
                        context = applicationContext,
                        id = plan.id.hashCode(),
                        title = eval.title,
                        body = eval.reason,
                        tokenMint = plan.tokenAddress,
                        sellPercent = eval.sellPct,
                        isEmergency = eval.triggeredKind != ExitTriggerKind.TAKE_PROFIT,
                    )
                    plan.copy(
                        active = false,
                        triggeredKind = eval.triggeredKind,
                        triggeredReason = eval.reason,
                        triggeredSellPct = eval.sellPct,
                        triggeredAtMs = System.currentTimeMillis(),
                        lastObservedPriceUsd = nextPrice,
                        lastObservedLiquidityUsd = nextLiq,
                    )
                } else {
                    plan.copy(
                        lastObservedPriceUsd = nextPrice,
                        lastObservedLiquidityUsd = nextLiq,
                    )
                }
            }
            store.saveExitPlans(updatedPlans)
        }

        // 2. Evaluate Manual Price & Safety Guard Alerts
        if (activeAlerts.isNotEmpty()) {
            val updatedAlerts = alerts.map { alert ->
                if (!alert.active) return@map alert
                val pool = radarBundle?.pools?.firstOrNull {
                    it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true) ||
                        it.symbol.equals(alert.symbol, ignoreCase = true)
                }
                val livePrice = batchPrices[alert.tokenAddress]?.first
                    ?: (if (alert.tokenAddress == solMint) radarBundle?.market?.solPriceUsd?.takeIf { it > 0 } else null)
                    ?: pool?.priceUsd
                val liveCh24 = batchPrices[alert.tokenAddress]?.second
                    ?: (if (alert.tokenAddress == solMint) radarBundle?.market?.solChange24h else null)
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
            store.saveAlerts(updatedAlerts)
        }
        runCatching {
            VigilHomeWidgetProvider.syncAndRenderAll(applicationContext, forceNetwork = true)
        }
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
