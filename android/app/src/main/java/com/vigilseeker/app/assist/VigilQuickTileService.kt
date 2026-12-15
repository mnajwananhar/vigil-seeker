package com.vigilseeker.app.assist

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import com.vigilseeker.app.QuickAuditActivity

/**
 * Android Quick Settings Tile ("VIGIL Scan").
 *
 * Launches cleanly on Android 10-16 (including HyperOS / OneUI / Seeker):
 * - Only wraps in `unlockAndRun` when `isLocked` is true so unlocked clicks execute synchronously
 *   inside the SystemUI click grant without losing BAL privileges.
 * - Uses the standard Android 14+ `startActivityAndCollapse(PendingIntent)` without conflicting
 *   sender-side ActivityOptions flags.
 * - Bridges into frozen-screen scan when VIGIL is active as Digital Assistant (with an automatic
 *   750ms watchdog fallback to the sweep + clipboard overlay if an OEM blocks `showSession`).
 */
class VigilQuickTileService : TileService() {

    companion object {
        private const val TAG = "VigilQuickTile"
    }

    override fun onStartListening() {
        super.onStartListening()
        qsTile?.apply {
            state = Tile.STATE_ACTIVE
            label = "VIGIL Scan"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                subtitle = "Audit copied CA / link"
            }
            updateTile()
        }
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { launchTileScan() }
        } else {
            launchTileScan()
        }
    }

    private fun launchTileScan() {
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
            putExtra(QuickAuditActivity.EXTRA_TILE_BRIDGE_SCAN, false)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                7011,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            runCatching {
                startActivityAndCollapse(pi)
            }.onFailure { err ->
                Log.w(TAG, "startActivityAndCollapse(PendingIntent) failed, falling back: ${err.message}")
                runCatching { startActivity(intent) }
            }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }.onFailure { err ->
                Log.w(TAG, "startActivityAndCollapse(Intent) failed, falling back: ${err.message}")
                runCatching { startActivity(intent) }
            }
        }
    }
}
