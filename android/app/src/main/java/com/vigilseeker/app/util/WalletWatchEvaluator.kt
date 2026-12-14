package com.vigilseeker.app.util

import com.vigilseeker.app.data.WalletWatchMode
import com.vigilseeker.app.data.WatchedActionKind
import com.vigilseeker.app.data.WatchedSafetyVerdict
import com.vigilseeker.app.data.WatchedWallet
import com.vigilseeker.app.data.WatchedWalletCursor
import com.vigilseeker.app.data.WatchedWalletEvent
import kotlin.math.max

/**
 * Pure, deterministic Wallet Watch evaluation engine shared by VigilViewModel (live foreground sync),
 * AlertMonitorWorker (background WorkManager sentinel), and JVM unit tests.
 *
 * Key safety guarantees:
 * 1. Baseline seeding: when a wallet is added (`baselineSeeded == false`), records the current latest
 *    signature & timestamp without firing notifications for historical trades.
 * 2. Anti-spam cap: emits at most 2 notifications per wallet per cycle (summarizing additional moves).
 * 3. Honeypot / High-Risk copy guard: never sets `allowQuickBuy = true` when token safety is RISKY or HONEYPOT.
 * 4. Own-wallet anti-drainer priority: flags outgoing transfers on `isOwnWallet` as urgent outflow alerts.
 */
object WalletWatchEvaluator {

    private const val NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112"
    private const val MAX_NOTIFICATIONS_PER_WALLET_CYCLE = 2

    data class PendingWatchNotification(
        val notificationId: Int,
        val walletAddress: String,
        val signature: String,
        val title: String,
        val body: String,
        val targetMint: String?,
        val allowQuickBuy: Boolean,
        val isOwnOutflowEmergency: Boolean,
        val isOwnWalletEvent: Boolean = isOwnOutflowEmergency,
    )

    data class WatchEvaluationOutcome(
        val updatedWallets: List<WatchedWallet>,
        val notifications: List<PendingWatchNotification>,
    )

    fun evaluate(
        wallets: List<WatchedWallet>,
        cursors: List<WatchedWalletCursor>,
        events: List<WatchedWalletEvent>,
        connectedWalletAddress: String? = null,
    ): WatchEvaluationOutcome {
        val cursorByAddress = cursors.associateBy { it.address }
        val eventsByAddress = events.groupBy { it.walletAddress }
        val notifications = mutableListOf<PendingWatchNotification>()

        val updatedWallets = wallets.map { wallet ->
            val isOwn = wallet.isOwnWallet ||
                (!connectedWalletAddress.isNullOrBlank() && wallet.address.equals(connectedWalletAddress, ignoreCase = true))
            val walletEvents = eventsByAddress[wallet.address]
                .orEmpty()
                .sortedByDescending { it.blockTimeMs }
            val cursor = cursorByAddress[wallet.address]
            val newestSig = cursor?.latestSignature ?: walletEvents.firstOrNull()?.signature
            val newestTs = max(
                cursor?.latestBlockTimeMs ?: 0L,
                walletEvents.firstOrNull()?.blockTimeMs ?: 0L,
            )

            // 1. First-time baseline seed: anchor cursor to current chain tip with 0 historical notification spam
            if (!wallet.baselineSeeded) {
                return@map wallet.copy(
                    isOwnWallet = isOwn,
                    baselineSeeded = true,
                    lastNotifiedSignature = newestSig ?: wallet.lastNotifiedSignature,
                    lastNotifiedBlockTimeMs = max(newestTs, wallet.createdAtMs),
                )
            }

            // 2. Paused or muted wallet: advance cursor quietly with zero push notification spam
            if (!wallet.active || !wallet.notifyEnabled) {
                return@map if (newestSig != null && newestTs > wallet.lastNotifiedBlockTimeMs) {
                    wallet.copy(
                        isOwnWallet = isOwn,
                        lastNotifiedSignature = newestSig,
                        lastNotifiedBlockTimeMs = newestTs,
                    )
                } else {
                    wallet.copy(isOwnWallet = isOwn)
                }
            }

            // 3. Collect strictly unseen events newer than lastNotifiedSignature / lastNotifiedBlockTimeMs
            val unseen = mutableListOf<WatchedWalletEvent>()
            for (ev in walletEvents) {
                if (ev.signature == wallet.lastNotifiedSignature) break
                if (ev.blockTimeMs <= wallet.lastNotifiedBlockTimeMs) continue
                if (wallet.mode == WalletWatchMode.SWAPS_ONLY &&
                    ev.actionKind != WatchedActionKind.BUY &&
                    ev.actionKind != WatchedActionKind.SELL
                ) {
                    continue
                }
                if (wallet.minUsd > 0.0 && (ev.usdValue ?: 0.0) < wallet.minUsd) {
                    continue
                }
                unseen += ev
            }

            if (unseen.isNotEmpty()) {
                val capped = unseen.take(MAX_NOTIFICATIONS_PER_WALLET_CYCLE)
                val extraCount = (unseen.size - capped.size).coerceAtLeast(0)
                capped.forEachIndexed { idx, ev ->
                    val moreSuffix = if (idx == capped.lastIndex && extraCount > 0) {
                        " (+$extraCount more moves)"
                    } else {
                        ""
                    }
                    notifications += buildNotification(wallet, ev, isOwn, moreSuffix)
                }
            }

            val nextSig = newestSig ?: wallet.lastNotifiedSignature
            val nextTs = max(wallet.lastNotifiedBlockTimeMs, newestTs)
            wallet.copy(
                isOwnWallet = isOwn,
                lastNotifiedSignature = nextSig,
                lastNotifiedBlockTimeMs = nextTs,
            )
        }

        return WatchEvaluationOutcome(
            updatedWallets = updatedWallets,
            notifications = notifications,
        )
    }

    private fun buildNotification(
        wallet: WatchedWallet,
        ev: WatchedWalletEvent,
        isOwn: Boolean,
        moreSuffix: String,
    ): PendingWatchNotification {
        val displayLabel = wallet.label.ifBlank {
            PriceFormatter.shortAddress(wallet.address, 4, 4)
        }
        val usdSuffix = ev.usdValue?.takeIf { it >= 0.5 }?.let {
            " (${PriceFormatter.formatCompactUsd(it)})"
        }.orEmpty()

        val isOwnOutflow = isOwn && ev.actionKind == WatchedActionKind.OUTFLOW
        val verdict = ev.safety?.verdict
        val safeQuickBuy = !isOwnOutflow &&
            ev.allowQuickBuy &&
            ev.actionKind == WatchedActionKind.BUY &&
            ev.targetMint != NATIVE_SOL_MINT &&
            verdict != WatchedSafetyVerdict.RISKY &&
            verdict != WatchedSafetyVerdict.HONEYPOT

        val title: String
        val body: String
        when {
            isOwnOutflow -> {
                title = "Wallet outflow: ${PriceFormatter.formatTokenQty(ev.targetAmount)} ${ev.targetSymbol}$usdSuffix"
                body = "${ev.detailLine}. Tap to inspect your wallet activity.$moreSuffix"
            }
            isOwn && ev.actionKind == WatchedActionKind.INFLOW -> {
                title = "Received +${PriceFormatter.formatTokenQty(ev.targetAmount)} ${ev.targetSymbol}$usdSuffix"
                body = "${ev.detailLine}. Tap to open your wallet.$moreSuffix"
            }
            ev.actionKind == WatchedActionKind.BUY -> {
                title = "$displayLabel bought ${ev.targetSymbol}$usdSuffix"
                val safetyPart = ev.safety?.summary?.takeIf { it.isNotBlank() }?.let { " $it." }.orEmpty()
                body = "${ev.detailLine}.$safetyPart$moreSuffix"
            }
            ev.actionKind == WatchedActionKind.SELL -> {
                title = "$displayLabel sold ${ev.targetSymbol}$usdSuffix"
                body = "${ev.detailLine}.$moreSuffix"
            }
            ev.actionKind == WatchedActionKind.OUTFLOW -> {
                title = "$displayLabel sent ${ev.targetSymbol}$usdSuffix"
                body = "${ev.detailLine}.$moreSuffix"
            }
            else -> {
                title = "$displayLabel received ${ev.targetSymbol}$usdSuffix"
                body = "${ev.detailLine}.$moreSuffix"
            }
        }

        val inspectableMint = ev.targetMint.takeIf {
            it != NATIVE_SOL_MINT && SolanaMath.isValidBase58Address(it)
        }

        return PendingWatchNotification(
            notificationId = (wallet.address + "_" + ev.signature).hashCode(),
            walletAddress = wallet.address,
            signature = ev.signature,
            title = title,
            body = body,
            targetMint = inspectableMint,
            allowQuickBuy = safeQuickBuy,
            isOwnOutflowEmergency = isOwnOutflow,
            isOwnWalletEvent = isOwn,
        )
    }
}
