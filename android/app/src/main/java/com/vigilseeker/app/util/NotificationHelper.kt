package com.vigilseeker.app.util

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.vigilseeker.app.MainActivity
import com.vigilseeker.app.R

object NotificationHelper {

    private const val CHANNEL_ID = "vigil_guard_alerts_v7"
    private const val TRANSFERS_CHANNEL_ID = "vigil_wallet_transfers_v1"
    private const val SIGNAL_VERMILION = 0xFFFF6A2B.toInt()
    private const val EMERALD_SETTLED = 0xFF1FC98E.toInt()
    private const val DANGER_CRIMSON = 0xFFFF4D5E.toInt()
    private val ALERT_VIBRATION_PATTERN = longArrayOf(0, 42, 70, 52, 70, 95)
    private val TRANSFER_VIBRATION_PATTERN = longArrayOf(0, 36, 55, 64)

    const val EXTRA_OPEN_TAB = "vigil_extra_open_tab"
    const val EXTRA_OPEN_MINT = "vigil_extra_open_mint"
    const val EXTRA_OPEN_SWAP_MINT = "vigil_extra_open_swap_mint"
    const val EXTRA_OPEN_SELL_MINT = "vigil_extra_open_sell_mint"
    const val EXTRA_SELL_PERCENT = "vigil_extra_sell_percent"
    const val EXTRA_OPEN_WALLET = "vigil_extra_open_wallet"
    const val EXTRA_OPEN_LINK_URL = "vigil_extra_open_link_url"
    const val EXTRA_OPEN_ALERT_MINT = "vigil_extra_open_alert_mint"
    const val EXTRA_OPEN_ALERT_SYMBOL = "vigil_extra_open_alert_symbol"
    const val EXTRA_OPEN_ALERT_PRICE = "vigil_extra_open_alert_price"
    const val EXTRA_OPEN_ALERT_LIQUIDITY = "vigil_extra_open_alert_liquidity"
    const val EXTRA_OPEN_ALERT_IMAGE = "vigil_extra_open_alert_image"
    const val EXTRA_WATCH_WALLET_ADDRESS = "vigil_extra_watch_wallet_address"

    fun ensureChannel(context: Context) {
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val alertChannel = NotificationChannel(
            CHANNEL_ID,
            "VIGIL Price & Safety Alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts triggered when a watched Solana token crosses a price, liquidity, or safety threshold."
            enableVibration(true)
            vibrationPattern = ALERT_VIBRATION_PATTERN
        }
        val transferChannel = NotificationChannel(
            TRANSFERS_CHANNEL_ID,
            "VIGIL Transfers & Payments",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Instant confirmations when your connected Solana wallet sends or receives funds."
            enableVibration(true)
            vibrationPattern = TRANSFER_VIBRATION_PATTERN
        }
        mgr.createNotificationChannel(alertChannel)
        mgr.createNotificationChannel(transferChannel)
    }

    /**
     * Posts a high-priority heads-up notification whenever the connected wallet sends or receives
     * funds on Solana (Standard Send, Solana Pay QR/NFC Receive, Split Bill settlement, or external incoming transfer).
     */
    fun sendTransferNotification(
        context: Context,
        id: Int,
        title: String,
        body: String,
        isIncoming: Boolean,
        isError: Boolean = false,
        explorerUrl: String? = null,
    ): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "VAULT")
        }
        val tapPi = PendingIntent.getActivity(
            context,
            id xor 0x4747,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val accentColor = when {
            isError -> DANGER_CRIMSON
            isIncoming -> EMERALD_SETTLED
            else -> SIGNAL_VERMILION
        }

        val builder = NotificationCompat.Builder(context, TRANSFERS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vigil)
            .setColor(accentColor)
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(tapPi)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setVibrate(TRANSFER_VIBRATION_PATTERN)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .addAction(0, "Open wallet", tapPi)

        if (!explorerUrl.isNullOrBlank()) {
            val explorerIntent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(explorerUrl)).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            val explorerPi = PendingIntent.getActivity(
                context,
                id xor 0x7171,
                explorerIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Solscan", explorerPi)
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify("vigil_transfer", id, builder.build())
            true
        }.getOrDefault(false)
    }

    fun sendGuardNotification(
        context: Context,
        id: Int,
        title: String,
        body: String,
        tokenMint: String? = null,
    ): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (!tokenMint.isNullOrBlank()) {
                putExtra(EXTRA_OPEN_MINT, tokenMint)
            } else {
                putExtra(EXTRA_OPEN_TAB, "ALERTS")
            }
        }
        val tapPi = PendingIntent.getActivity(
            context,
            id,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vigil)
            .setColor(SIGNAL_VERMILION)
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(tapPi)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setVibrate(ALERT_VIBRATION_PATTERN)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)

        if (!tokenMint.isNullOrBlank() && SolanaMath.isValidBase58Address(tokenMint)) {
            val swapIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_SWAP_MINT, tokenMint)
            }
            val swapPi = PendingIntent.getActivity(
                context,
                id xor 0x55AA,
                swapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, "Quick Swap", swapPi)
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify(id, builder.build())
            true
        }.getOrDefault(false)
    }

    /**
     * Urgent Self-Custody Exit Plan notification with a 1-tap pre-filled Sell -> SOL action.
     * Keys stay 100% inside the user's wallet; tapping opens Jupiter Swap pre-flipped to SELL
     * at the configured percentage (e.g. 50% on Take Profit, 100% on Stop Loss / Rug Guard).
     */
    fun sendExitPlanNotification(
        context: Context,
        id: Int,
        title: String,
        body: String,
        tokenMint: String,
        sellPercent: Int,
        isEmergency: Boolean = false,
    ): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val cleanPct = sellPercent.coerceIn(10, 100)
        val sellIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_SELL_MINT, tokenMint)
            putExtra(EXTRA_SELL_PERCENT, cleanPct)
        }
        val sellPi = PendingIntent.getActivity(
            context,
            id xor 0x3C3C,
            sellIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val inspectIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_MINT, tokenMint)
        }
        val inspectPi = PendingIntent.getActivity(
            context,
            id xor 0x1F1F,
            inspectIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val ctaLabel = if (isEmergency) "Emergency Sell -> SOL" else "Sell $cleanPct% -> SOL"
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vigil)
            .setColor(if (isEmergency) 0xFFFF4D5E.toInt() else SIGNAL_VERMILION)
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(sellPi)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setVibrate(ALERT_VIBRATION_PATTERN)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (isEmergency) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .addAction(0, ctaLabel, sellPi)
            .addAction(0, "Inspect", inspectPi)

        return runCatching {
            NotificationManagerCompat.from(context).notify(id, builder.build())
            true
        }.getOrDefault(false)
    }

    /**
     * Safety-gated Wallet Watch & Copy-Alert notification:
     * - Own-wallet OUTFLOW: Crimson alarm opening Tab 4 (Wallet) to inspect outgoing funds.
     * - Whale BUY (CLEAR / CAUTION): primary tap opens Token Audit + secondary "Quick buy" swap action.
     * - Whale BUY (RISKY / HONEYPOT): primary tap opens Token Audit ONLY ("Audit risk" — never promotes Quick buy).
     */
    fun sendWalletWatchNotification(
        context: Context,
        id: Int,
        title: String,
        body: String,
        targetMint: String?,
        allowQuickBuy: Boolean,
        isOwnOutflowEmergency: Boolean,
        isOwnWalletEvent: Boolean = isOwnOutflowEmergency,
    ): Boolean {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }

        val validMint = targetMint?.takeIf { SolanaMath.isValidBase58Address(it) }
        val primaryIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            when {
                isOwnOutflowEmergency || isOwnWalletEvent -> putExtra(EXTRA_OPEN_TAB, "VAULT")
                validMint != null -> putExtra(EXTRA_OPEN_MINT, validMint)
                else -> putExtra(EXTRA_OPEN_TAB, "ALERTS")
            }
        }
        val primaryPi = PendingIntent.getActivity(
            context,
            id xor 0x2A2A,
            primaryIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, if (isOwnWalletEvent) TRANSFERS_CHANNEL_ID else CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vigil)
            .setColor(
                when {
                    isOwnOutflowEmergency -> DANGER_CRIMSON
                    isOwnWalletEvent -> EMERALD_SETTLED
                    else -> SIGNAL_VERMILION
                },
            )
            .setColorized(false)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(primaryPi)
            .setDefaults(NotificationCompat.DEFAULT_SOUND or NotificationCompat.DEFAULT_LIGHTS)
            .setVibrate(ALERT_VIBRATION_PATTERN)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (isOwnOutflowEmergency) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)

        when {
            isOwnOutflowEmergency -> {
                builder.addAction(0, "Inspect wallet", primaryPi)
            }
            isOwnWalletEvent -> {
                builder.addAction(0, "Open wallet", primaryPi)
            }
            validMint != null && allowQuickBuy -> {
                val buyIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(EXTRA_OPEN_SWAP_MINT, validMint)
                }
                val buyPi = PendingIntent.getActivity(
                    context,
                    id xor 0x6B6B,
                    buyIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                builder.addAction(0, "View activity", primaryPi)
                builder.addAction(0, "Quick buy", buyPi)
            }
            else -> {
                builder.addAction(0, "View feed", primaryPi)
            }
        }

        return runCatching {
            NotificationManagerCompat.from(context).notify("vigil_watch", id, builder.build())
            true
        }.getOrDefault(false)
    }

    fun clearAllDeliveredNotifications(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancelAll()
        }
    }
}
