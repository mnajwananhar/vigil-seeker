package com.vigilseeker.app.assist

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vigilseeker.app.QuickAuditActivity

/**
 * Android Quick Settings Tile ("VIGIL Scan").
 * Lets users keep Google Gemini as their default assistant while launching VIGIL's glowing
 * full-screen scanner over WhatsApp, Telegram, X, Discord, Chrome, or ANY app in 1 tap:
 * - If Screen Reader Access is enabled: reads visible screen CAs, links & QRs directly!
 * - Otherwise: reads clipboard automatically on focus!
 *
 * Uses the Android 14+ (API 34+) `PendingIntent` overload of `startActivityAndCollapse`.
 */
class VigilQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val hasReader = VigilScreenReaderService.isEnabled(this)
        qsTile?.apply {
            state = if (hasReader) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VIGIL Scan"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (hasReader) "Scan screen" else "Audit clipboard"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val screenTargets = if (VigilScreenReaderService.isConnected()) {
            ArrayList(VigilScreenReaderService.extractVisibleTextTargetsNow(this))
        } else {
            ArrayList()
        }
        val intent = Intent(this, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_TILE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, true)
            if (screenTargets.isNotEmpty()) {
                putStringArrayListExtra(QuickAuditActivity.EXTRA_ASSIST_CANDIDATES, screenTargets)
                putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, false)
            } else {
                putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, true)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                7011,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}
