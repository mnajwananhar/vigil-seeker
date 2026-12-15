package com.vigilseeker.app.assist

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.vigilseeker.app.QuickAuditActivity

/**
 * Android Quick Settings Tile ("VIGIL Scan").
 *
 * Always exits/collapses the Quick Settings control panel cleanly (including Android 14+ / HyperOS)
 * via `unlockAndRun` + `startActivityAndCollapse(PendingIntent)` with explicit BAL opt-in:
 * - When VIGIL is active as Digital Assistant: collapses the control panel and immediately runs the
 *   frozen-screen scan wave (QR + OCR + text) over WhatsApp, Telegram, X, Chrome, or Gallery,
 *   falling back to clipboard if the app blocks screen capture (`FLAG_SECURE`).
 * - When another app (e.g. Gemini) is Digital Assistant: collapses the control panel, plays the
 *   full-screen Vermilion-Amber scan sweep animation, and reads copied text with focus-settle retries.
 */
class VigilQuickTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val assistReady = VigilVoiceInteractionService.isServiceReady()
        qsTile?.apply {
            state = if (assistReady) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
            label = "VIGIL Scan"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = if (assistReady) "Scan screen" else "Scan copied text"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        val assistReady = VigilVoiceInteractionService.isServiceReady()
        val intent = Intent(this, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_TILE
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, true)
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, true)
            putExtra(QuickAuditActivity.EXTRA_TILE_BRIDGE_SCAN, assistReady)
        }

        unlockAndRun {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                val balOpts = ActivityOptions.makeBasic().apply {
                    pendingIntentBackgroundActivityStartMode =
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }.toBundle()
                val reqCode = 7000 + ((SystemClock.elapsedRealtime() % 900L).toInt())
                val pi = PendingIntent.getActivity(
                    this,
                    reqCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    balOpts,
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        }
    }
}
