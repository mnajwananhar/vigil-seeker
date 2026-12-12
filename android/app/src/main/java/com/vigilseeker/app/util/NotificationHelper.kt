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
    private const val SIGNAL_VERMILION = 0xFFFF6A2B.toInt()
    private val ALERT_VIBRATION_PATTERN = longArrayOf(0, 42, 70, 52, 70, 95)

    const val EXTRA_OPEN_TAB = "vigil_extra_open_tab"
    const val EXTRA_OPEN_MINT = "vigil_extra_open_mint"
    const val EXTRA_OPEN_SWAP_MINT = "vigil_extra_open_swap_mint"
    const val EXTRA_OPEN_WALLET = "vigil_extra_open_wallet"

    fun ensureChannel(context: Context) {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "VIGIL Price & Safety Alerts",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Alerts triggered when a watched Solana token crosses a price, liquidity, or safety threshold."
            enableVibration(true)
            vibrationPattern = ALERT_VIBRATION_PATTERN
        }
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        mgr?.createNotificationChannel(channel)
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
}
