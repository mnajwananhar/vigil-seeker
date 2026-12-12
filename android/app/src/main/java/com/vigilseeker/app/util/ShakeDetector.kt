package com.vigilseeker.app.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import kotlin.math.sqrt

/**
 * Hardware-fused double-shake detector calibrated for natural wrist shakes
 * across any app (Telegram, X, WhatsApp, Chrome) while ignoring walking,
 * scrolling, and single desk taps.
 *
 * Uses Sensor.TYPE_LINEAR_ACCELERATION (gyro-fused gravity removal) at 50 Hz
 * when available, falling back to gravity-filtered TYPE_ACCELEROMETER.
 */
class ShakeDetector(
    context: Context,
    private val minPeakGapMs: Long = 90L,
    private val maxDoubleShakeWindowMs: Long = 800L,
    private val cooldownMs: Long = 2_200L,
    private val onShake: () -> Unit,
) : SensorEventListener {

    companion object {
        private const val TAG = "VigilShake"
    }

    private val sensorManager =
        context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val linearSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
    private val rawAccelSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val activeSensor: Sensor? = linearSensor ?: rawAccelSensor
    private val usesLinearSensor: Boolean = linearSensor != null
    private val peakThresholdMs2: Float = if (usesLinearSensor) 8.5f else 9.5f
    private val valleyThresholdMs2: Float = peakThresholdMs2 * 0.58f

    @Volatile
    private var isListening = false
    private var gravityInitialized = false
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f

    private var firstPeakAtMs = 0L
    private var sawValleyAfterFirstPeak = false
    private var lastTriggerAtMs = 0L

    val active: Boolean
        get() = isListening

    fun start(): Boolean {
        if (isListening) return true
        val sensor = activeSensor ?: run {
            Log.w(TAG, "No accelerometer/linear_acceleration sensor available")
            return false
        }
        reset()
        // 50 Hz sampling (20ms period): fast enough to capture crisp wrist flick crests
        // while staying well below Android 12's 200 Hz HIGH_SAMPLING_RATE_SENSORS cap.
        val registered = runCatching {
            sensorManager?.registerListener(this, sensor, 20_000) == true
        }.getOrDefault(false)
        isListening = registered
        Log.d(TAG, "start() sensor=${sensor.name} linear=$usesLinearSensor registered=$registered")
        return registered
    }

    fun stop() {
        if (!isListening) return
        runCatching { sensorManager?.unregisterListener(this) }
        isListening = false
        reset()
        Log.d(TAG, "stop() sensor unregistered")
    }

    fun reset() {
        gravityInitialized = false
        gx = 0f
        gy = 0f
        gz = 0f
        firstPeakAtMs = 0L
        sawValleyAfterFirstPeak = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]

        val linearAccel = if (usesLinearSensor) {
            sqrt(x * x + y * y + z * z)
        } else {
            if (!gravityInitialized) {
                gx = x
                gy = y
                gz = z
                gravityInitialized = true
                return
            }
            val alpha = 0.85f
            gx = alpha * gx + (1f - alpha) * x
            gy = alpha * gy + (1f - alpha) * y
            gz = alpha * gz + (1f - alpha) * z
            val lx = x - gx
            val ly = y - gy
            val lz = z - gz
            sqrt(lx * lx + ly * ly + lz * lz)
        }

        val now = SystemClock.elapsedRealtime()
        if (now - lastTriggerAtMs < cooldownMs) return

        if (firstPeakAtMs != 0L && now - firstPeakAtMs > maxDoubleShakeWindowMs) {
            firstPeakAtMs = 0L
            sawValleyAfterFirstPeak = false
        }

        if (linearAccel < valleyThresholdMs2) {
            if (firstPeakAtMs != 0L) {
                sawValleyAfterFirstPeak = true
            }
            return
        }

        if (linearAccel < peakThresholdMs2) return

        val sinceFirst = now - firstPeakAtMs
        when {
            firstPeakAtMs == 0L -> {
                firstPeakAtMs = now
                sawValleyAfterFirstPeak = false
            }
            sinceFirst >= minPeakGapMs && (sawValleyAfterFirstPeak || sinceFirst >= 140L) -> {
                Log.d(TAG, "Double shake detected! peak=${"%.2f".format(linearAccel)} m/s2 gap=${sinceFirst}ms")
                firstPeakAtMs = 0L
                sawValleyAfterFirstPeak = false
                lastTriggerAtMs = now
                onShake()
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
}
