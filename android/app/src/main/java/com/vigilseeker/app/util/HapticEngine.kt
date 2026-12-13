package com.vigilseeker.app.util

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import com.vigilseeker.app.data.RiskLevel

/**
 * Tactile threat-feedback engine for Solana Seeker / Android hardware.
 * Translates UI interactions, launch aperture lock-in, push alerts, and CoinGecko
 * liquidity risk levels into distinct multi-pulse physical vibration signatures.
 */
object HapticEngine {

    @Volatile
    var isEnabled: Boolean = true

    private fun vibrator(context: Context): Vibrator? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mgr = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            mgr?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibrateWaveform(
        context: Context,
        timings: LongArray,
        amplitudes: IntArray,
    ) {
        if (!isEnabled) return
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            val effect = if (v.hasAmplitudeControl()) {
                VibrationEffect.createWaveform(timings, amplitudes, -1)
            } else {
                VibrationEffect.createWaveform(timings, -1)
            }
            v.vibrate(effect)
        }
    }

    /** Crisp mechanical micro-tick for light navigation taps and keypad presses. */
    fun pulseTick(context: Context) {
        if (!isEnabled) return
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                v.areAllPrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK)
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.85f)
                    .compose()
                v.vibrate(comp)
                return
            }
            vibrateWaveform(
                context,
                longArrayOf(0, 22),
                intArrayOf(0, 185),
            )
        }
    }

    /** 3-beat mechanical camera-aperture lock-in cadence (splash logo lock & QR capture). */
    fun pulseApertureLock(context: Context) {
        if (!isEnabled) return
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                v.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                )
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f, 0)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.80f, 85)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 95)
                    .compose()
                v.vibrate(comp)
                return
            }
            vibrateWaveform(
                context,
                longArrayOf(0, 22, 70, 28, 75, 46),
                intArrayOf(0, 145, 0, 195, 0, 255),
            )
        }
    }

    /** Confident 2-beat ascending confirmation (alert saved, swap signed, copy, widget pinned). */
    fun pulseConfirm(context: Context) {
        if (!isEnabled) return
        runCatching {
            val v = vibrator(context) ?: return
            if (!v.hasVibrator()) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                v.areAllPrimitivesSupported(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                )
            ) {
                val comp = VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.75f, 0)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 1.0f, 70)
                    .compose()
                v.vibrate(comp)
                return
            }
            vibrateWaveform(
                context,
                longArrayOf(0, 28, 60, 48),
                intArrayOf(0, 175, 0, 245),
            )
        }
    }

    /** 3-beat radar pulse for notification previews and live triggered alerts. */
    fun pulseAlertPreview(context: Context) {
        vibrateWaveform(
            context,
            longArrayOf(0, 42, 70, 52, 70, 95),
            intArrayOf(0, 200, 0, 230, 0, 255),
        )
    }

    /** Crisp double-stutter rejection buzz for wrong PIN or invalid form input. */
    fun pulseError(context: Context) {
        vibrateWaveform(
            context,
            longArrayOf(0, 45, 55, 65),
            intArrayOf(0, 235, 0, 255),
        )
    }

    /** Distinct multi-beat threat signature per safety level (2 beats Clear -> 4 beats Critical). */
    fun pulseForRisk(context: Context, level: RiskLevel) {
        when (level) {
            RiskLevel.LOW -> vibrateWaveform(
                context,
                longArrayOf(0, 24, 58, 36),
                intArrayOf(0, 150, 0, 210),
            )
            RiskLevel.MODERATE -> vibrateWaveform(
                context,
                longArrayOf(0, 40, 72, 54),
                intArrayOf(0, 190, 0, 225),
            )
            RiskLevel.HIGH -> vibrateWaveform(
                context,
                longArrayOf(0, 58, 60, 68, 60, 96),
                intArrayOf(0, 220, 0, 240, 0, 255),
            )
            RiskLevel.CRITICAL -> vibrateWaveform(
                context,
                longArrayOf(0, 72, 54, 72, 54, 88, 54, 138),
                intArrayOf(0, 255, 0, 255, 0, 255, 0, 255),
            )
        }
    }
}
