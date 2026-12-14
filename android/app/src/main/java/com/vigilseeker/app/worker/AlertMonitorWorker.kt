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
import com.vigilseeker.app.data.GuardCondition
import com.vigilseeker.app.data.OwnWalletGuardCursor
import com.vigilseeker.app.data.SolanaRpcClient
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
        val hasOwnGuardWork = !connectedOwn.isNullOrBlank()
        val activePlans = if (hasOwnGuardWork) {
            exitPlans.filter { plan ->
                plan.active && !plan.isTriggered &&
                    plan.cluster.equals(store.loadSolanaCluster(), ignoreCase = true) &&
                    (plan.walletAddress.isBlank() || plan.walletAddress.equals(connectedOwn, ignoreCase = true))
            }
        } else {
            emptyList()
        }
        val hasWatchWork = watchedWallets.any { (it.active && it.notifyEnabled) || !it.baselineSeeded }
        if (activeAlerts.isEmpty() && activePlans.isEmpty() && !hasWatchWork && !hasOwnGuardWork) {
            return Result.success()
        }

        val proxyUrl = store.loadProxyUrl()
        val cluster = store.loadSolanaCluster()
        val api = VigilApiClient()
        val rpc = SolanaRpcClient()

        // 0A. Always-On Built-In Protection for Connected Wallet (Incoming & Outgoing Transfers on Active Cluster)
        var ownGuardSucceeded = !hasOwnGuardWork
        if (!connectedOwn.isNullOrBlank()) {
            val activeCluster = if (cluster == "devnet") "devnet" else "mainnet"
            val ownCursor = store.loadOwnWalletGuardCursor(connectedOwn, activeCluster)
            val rpcUrl = if (activeCluster == "devnet") SolanaRpcClient.DEVNET_RPC else SolanaRpcClient.MAINNET_RPC
            // Zero-CoinGecko lightweight tip probe: if chain head hasn't moved since last cursor, skip proxy feed completely
            val latestTipSig = if (ownCursor.baselineSeeded && !ownCursor.lastNotifiedSignature.isNullOrBlank()) {
                rpc.getLatestWalletSignature(connectedOwn, rpcUrl)
            } else {
                null
            }
            if (latestTipSig != null && latestTipSig == ownCursor.lastNotifiedSignature) {
                ownGuardSucceeded = true
            } else {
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
                        network = activeCluster,
                        limitPerWallet = 8,
                    )
                }.getOrNull()
                if (ownFeed != null) {
                    ownGuardSucceeded = true
                    val filteredOwnEvents = ownFeed.events.filterNot {
                        it.signature in knownLocalSigs ||
                            store.hasNotifiedTransfer(connectedOwn, "LOCAL_TX", it.signature)
                    }
                    val ownOutcome = WalletWatchEvaluator.evaluate(
                        wallets = listOf(syntheticOwn),
                        cursors = ownFeed.cursors,
                        events = filteredOwnEvents,
                        connectedWalletAddress = connectedOwn,
                    )
                    ownOutcome.notifications.forEach { n ->
                        val claimDir = if (n.isOwnOutflowEmergency) "OUTFLOW" else "RECEIVE"
                        if (store.tryClaimTransferNotification(connectedOwn, claimDir, n.signature)) {
                            NotificationHelper.sendWalletWatchNotification(
                                context = applicationContext,
                                id = n.notificationId,
                                title = n.title,
                                body = n.body,
                                targetMint = n.targetMint,
                                allowQuickBuy = false,
                                isOwnOutflowEmergency = n.isOwnOutflowEmergency,
                                isOwnWalletEvent = true,
                            )
                        }
                    }
                    val updatedSynthetic = ownOutcome.updatedWallets.firstOrNull() ?: syntheticOwn
                    store.saveOwnWalletGuardCursor(
                        OwnWalletGuardCursor(
                            address = connectedOwn,
                            cluster = activeCluster,
                            baselineSeeded = updatedSynthetic.baselineSeeded,
                            lastNotifiedSignature = updatedSynthetic.lastNotifiedSignature,
                            lastNotifiedBlockTimeMs = updatedSynthetic.lastNotifiedBlockTimeMs,
                        ),
                    )
                }
            }
        }

        // 0B. Evaluate External Watched Wallets (Smart-Money Copy-Alert)
        var watchSucceeded = !hasWatchWork
        if (hasWatchWork) {
            val feedRes = runCatching {
                api.fetchWalletWatchFeed(
                    proxyBaseUrl = proxyUrl,
                    wallets = watchedWallets,
                    network = "mainnet",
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
                    if (store.tryClaimTransferNotification(n.walletAddress, "WATCH", n.signature)) {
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
                }
                // Re-read latest stored watched wallets before saving so concurrent foreground edits/deletes are never clobbered
                val evaluatedById = outcome.updatedWallets.associateBy { it.id }
                val latestWallets = store.loadWatchedWallets().map { latest ->
                    val eval = evaluatedById[latest.id] ?: return@map latest
                    latest.copy(
                        baselineSeeded = latest.baselineSeeded || eval.baselineSeeded,
                        lastNotifiedSignature = eval.lastNotifiedSignature ?: latest.lastNotifiedSignature,
                        lastNotifiedBlockTimeMs = maxOf(latest.lastNotifiedBlockTimeMs, eval.lastNotifiedBlockTimeMs),
                    )
                }
                store.saveWatchedWallets(latestWallets)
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
        val needsRadarForAlerts = activeAlerts.any { alert ->
            alert.condition == GuardCondition.LIQUIDITY_DROP ||
                alert.condition == GuardCondition.WHALE_SELL_SPIKE ||
                alert.condition == GuardCondition.RISK_ABOVE ||
                batchPrices[alert.tokenAddress] == null
        }
        val needsRadarForPlans = activePlans.any { plan ->
            batchPrices[plan.tokenAddress] == null && tokenSnapshots[plan.tokenAddress] == null
        }
        val radarBundle = if (needsRadarForAlerts || needsRadarForPlans) {
            runCatching { api.loadRadar(proxyUrl) }.getOrNull()
        } else {
            null
        }

        if (batchPrices.isEmpty() && tokenSnapshots.isEmpty() && radarBundle == null) {
            return if (watchSucceeded && hasWatchWork) Result.success() else Result.retry()
        }

        val solMint = "So11111111111111111111111111111111111111112"

        // 1. Evaluate Self-Custody Exit Plans (TP / SL / Rug Guard)
        if (activePlans.isNotEmpty()) {
            val evaluatedPlansById = HashMap<String, com.vigilseeker.app.data.ExitPlan>()
            activePlans.forEach { plan ->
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
                evaluatedPlansById[plan.id] = if (eval.triggered && eval.triggeredKind != null && eval.sellPct != null) {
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
            // Merge into latest stored plans so concurrent foreground edits/deletes are never clobbered
            val mergedPlans = store.loadExitPlans().map { latest ->
                val eval = evaluatedPlansById[latest.id] ?: return@map latest
                if (!latest.active || latest.isTriggered) return@map latest
                latest.copy(
                    active = eval.active,
                    triggeredKind = eval.triggeredKind,
                    triggeredReason = eval.triggeredReason,
                    triggeredSellPct = eval.triggeredSellPct,
                    triggeredAtMs = eval.triggeredAtMs,
                    lastObservedPriceUsd = eval.lastObservedPriceUsd,
                    lastObservedLiquidityUsd = eval.lastObservedLiquidityUsd,
                )
            }
            store.saveExitPlans(mergedPlans)
        }

        // 2. Evaluate Manual Price & Safety Guard Alerts
        if (activeAlerts.isNotEmpty()) {
            val evaluatedAlertsById = HashMap<String, com.vigilseeker.app.data.GuardAlert>()
            activeAlerts.forEach { alert ->
                // Strict mint match only — prevents spoofed scam tickers from triggering real token alerts
                val pool = radarBundle?.pools?.firstOrNull {
                    it.tokenAddress.equals(alert.tokenAddress, ignoreCase = true)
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
                val observedVal = eval.observedValue ?: return@forEach

                evaluatedAlertsById[alert.id] = if (eval.triggered && !alert.triggered) {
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
            // Merge into latest stored alerts so concurrent foreground edits/deletes are never clobbered
            val mergedAlerts = store.loadAlerts().map { latest ->
                val eval = evaluatedAlertsById[latest.id] ?: return@map latest
                if (!latest.active) return@map latest
                latest.copy(
                    triggered = eval.triggered,
                    active = eval.active,
                    lastValue = eval.lastValue,
                )
            }
            store.saveAlerts(mergedAlerts)
        }
        runCatching {
            VigilHomeWidgetProvider.syncAndRenderAll(applicationContext, forceNetwork = false)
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
