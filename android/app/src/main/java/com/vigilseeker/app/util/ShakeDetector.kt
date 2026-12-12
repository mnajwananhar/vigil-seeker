package com.vigilseeker.app.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.sqrt

/**
 * High-pass gravity-filtered double-shake detector calibrated for intentional
 * wrist shakes across any app (Telegram, X, WhatsApp, Chrome) while ignoring
 * walking, scrolling, and single desk taps.
 */
class ShakeDetector(
    context: Context,
    private val thresholdMs2: Float = 12.6f,
    private val minPeakGapMs: Long = 85L,
    private val maxDoubleShakeWindowMs: Long = 560L,
    private val cooldownMs: Long = 2_600L,
    private val onShake: () -> Unit,
) : SensorEventListener {

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val accelerometer: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var isListening = false
    private var gravityInitialized = false
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f

    private var firstPeakAtMs = 0L
    private var lastTriggerAtMs = 0L

    fun start() {
        if (isListening) return
        val sensor = accelerometer ?: return
        reset()
        // 25 Hz sampling (40ms period): snappy double-shake detection with minimal battery cost
        sensorManager?.registerListener(this, sensor, 40_000)
        isListening = true
    }

    fun stop() {
        if (!isListening) return
        sensorManager?.unregisterListener(this)
        isListening = false
        reset()
    }

    fun reset() {
        gravityInitialized = false
        gx = 0f
        gy = 0f
        gz = 0f
        firstPeakAtMs = 0L
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        if (!gravityInitialized) {
            gx = x
            gy = y
            gz = z
            gravityInitialized = true
            return
        }

        // Low-pass filter isolates static Earth gravity (~9.81 m/s^2)
        val alpha = 0.8f
        gx = alpha * gx + (1f - alpha) * x
        gy = alpha * gy + (1f - alpha) * y
        gz = alpha * gz + (1f - alpha) * z

        // High-pass linear acceleration magnitude (pure hand motion)
        val lx = x - gx
        val ly = y - gy
        val lz = z - gz
        val linearAccel = sqrt(lx * lx + ly * ly + lz * lz)

        if (linearAccel < thresholdMs2) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerAtMs < cooldownMs) return

        val sinceFirst = now - firstPeakAtMs
        when {
            firstPeakAtMs == 0L || sinceFirst > maxDoubleShakeWindowMs -> {
                firstPeakAtMs = now
            }
            sinceFirst >= minPeakGapMs -> {
                firstPeakAtMs = 0L
                lastTriggerAtMs = now
                onShake()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
