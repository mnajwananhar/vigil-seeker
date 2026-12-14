package com.vigilseeker.app.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Internal non-exported receiver (android:exported="false") for widget-triggered actions.
 * Only PendingIntents minted by VIGIL itself can invoke this receiver, blocking external
 * apps from spoofing ACTION_REFRESH to drain battery or burn CoinGecko Pro API quota.
 */
class VigilWidgetActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            VigilHomeWidgetProvider.ACTION_REFRESH -> {
                val nowElapsed = SystemClock.elapsedRealtime()
                val shouldFetchNetwork = shouldAllowNetworkRefresh(
                    lastElapsedMs = lastRefreshElapsedMs,
                    nowElapsedMs = nowElapsed,
                )
                if (shouldFetchNetwork) {
                    lastRefreshElapsedMs = nowElapsed
                }
                val pending = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(8_500L) {
                            VigilHomeWidgetProvider.syncAndRenderAll(
                                context.applicationContext,
                                forceNetwork = shouldFetchNetwork,
                            )
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }

            VigilHomeWidgetProvider.ACTION_WIDGET_PINNED -> {
                Toast.makeText(context, "VIGIL widget added to home screen", Toast.LENGTH_SHORT).show()
                val pending = goAsync()
                receiverScope.launch {
                    try {
                        withTimeoutOrNull(8_500L) {
                            VigilHomeWidgetProvider.syncAndRenderAll(
                                context.applicationContext,
                                forceNetwork = true,
                            )
                        }
                    } finally {
                        pending.finish()
                    }
                }
            }
        }
    }

    companion object {
        const val MIN_NETWORK_REFRESH_COOLDOWN_MS = 20_000L
        private val receiverScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        @Volatile
        private var lastRefreshElapsedMs: Long = 0L

        internal fun shouldAllowNetworkRefresh(lastElapsedMs: Long, nowElapsedMs: Long): Boolean {
            if (lastElapsedMs <= 0L) return true
            val delta = nowElapsedMs - lastElapsedMs
            return delta < 0L || delta >= MIN_NETWORK_REFRESH_COOLDOWN_MS
        }
    }
}
