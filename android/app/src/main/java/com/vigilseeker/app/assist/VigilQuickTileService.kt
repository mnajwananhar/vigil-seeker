package com.vigilseeker.app.assist

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vigilseeker.app.QuickAuditActivity

/**
 * Android Quick Settings Tile ("VIGIL Scan").
 * Lets users keep Google Gemini as their default assistant while launching VIGIL's glowing
 * full-screen scanner over WhatsApp, Telegram, X, Discord, Chrome, or ANY app in 1 tap:
 * - If MediaProjection Screen Radar is active: scans the screen frame via OCR + QR right after shade collapses!
 * - Otherwise: reads clipboard automatically on focus!
 */
class VigilQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val hasRadar = VigilMediaScreenScanner.isReady.value
        qsTile?.apply {
            state = if (hasRadar) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VIGIL Scan"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (hasRadar) "Scan screen" else "Audit clipboard"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (VigilMediaScreenScanner.isReady.value) {
            val appCtx = applicationContext
            Handler(Looper.getMainLooper()).postDelayed(
                { VigilMediaScreenScanner.scanActiveScreenAndFloatAudit(appCtx, "quick_tile") },
                380L,
            )
        }
        val intent = Intent(this, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_TILE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, true)
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, !VigilMediaScreenScanner.isReady.value)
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
