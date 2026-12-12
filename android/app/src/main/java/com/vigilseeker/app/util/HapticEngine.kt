package com.vigilseeker.app.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.vigilseeker.app.data.RiskLevel

/**
 * Tactile threat-feedback engine for Solana Seeker / Android hardware.
 * Translates CoinGecko liquidity risk levels into distinct physical pulse signatures
 * so traders can feel critical rug warnings even before reading the screen.
 */
object HapticEngine {

    private fun vibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    fun pulseTick(context: Context) {
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            v.vibrate(VibrationEffect.createOneShot(24L, 120))
        }
    }

    fun pulseConfirm(context: Context) {
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            v.vibrate(
                VibrationEffect.createWaveform(
                    longArrayOf(0, 20, 35, 32),
                    intArrayOf(0, 120, 0, 190),
                    -1,
                ),
            )
        }
    }

    fun pulseForRisk(context: Context, level: RiskLevel) {
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            val effect = when (level) {
                RiskLevel.LOW -> VibrationEffect.createOneShot(28L, 110)
                RiskLevel.MODERATE -> VibrationEffect.createWaveform(
                    longArrayOf(0, 35, 60, 35),
                    intArrayOf(0, 150, 0, 150),
                    -1,
                )
                RiskLevel.HIGH -> VibrationEffect.createWaveform(
                    longArrayOf(0, 65, 55, 85),
                    intArrayOf(0, 210, 0, 240),
                    -1,
                )
                RiskLevel.CRITICAL -> VibrationEffect.createWaveform(
                    longArrayOf(0, 80, 50, 80, 50, 130),
                    intArrayOf(0, 255, 0, 255, 0, 255),
                    -1,
                )
            }
            v.vibrate(effect)
        }
    }
}
