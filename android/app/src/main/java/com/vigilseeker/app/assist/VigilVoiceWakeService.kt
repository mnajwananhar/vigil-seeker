package com.vigilseeker.app.assist

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import com.vigilseeker.app.MainActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.util.HapticEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Hands-free offline wake-word Foreground Microphone Service ("VIGIL" / "Hey VIGIL").
 * Runs Sherpa-ONNX 3.3M INT8 Zipformer KeywordSpotter 100% locally on-device with zero beeps,
 * zero cloud audio uploads, and zero API keys.
 *
 * The instant the user says "VIGIL" while viewing WhatsApp, Telegram, X, Discord, Chrome, or any
 * other app, it fires VigilVoiceInteractionService.triggerFullScreenScan() -> full-screen glowing
 * scan wave -> automatic AssistStructure + ML Kit OCR + QR scan -> floating VIGIL audit overlay.
 * Automatically pauses microphone capture whenever the screen turns off to preserve battery.
 */
class VigilVoiceWakeService : Service() {

    companion object {
        private const val TAG = "VigilVoiceWake"
        private const val CHANNEL_ID = "vigil_voice_wake_channel"
        private const val NOTIFICATION_ID = 4910
        private const val SAMPLE_RATE = 16000
        private const val TRIGGER_COOLDOWN_MS = 3200L

        const val ACTION_START = "com.vigilseeker.app.assist.ACTION_START_VOICE_WAKE"
        const val ACTION_STOP = "com.vigilseeker.app.assist.ACTION_STOP_VOICE_WAKE"
        const val ACTION_TEST_WAV = "com.vigilseeker.app.assist.ACTION_TEST_VOICE_WAKE_WAV"
        const val EXTRA_TEST_WAV_PATH = "vigil_test_wav_path"
        const val EXTRA_PROJECTION_RESULT_CODE = "vigil_projection_result_code"
        const val EXTRA_PROJECTION_DATA = "vigil_projection_data"

        private val _isListening = MutableStateFlow(false)
        val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

        private val _lastDetected = MutableStateFlow<String?>(null)
        val lastDetected: StateFlow<String?> = _lastDetected.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun start(context: Context, projectionResultCode: Int? = null, projectionData: Intent? = null) {
            val intent = Intent(context, VigilVoiceWakeService::class.java).apply {
                action = ACTION_START
                if (projectionResultCode != null && projectionData != null) {
                    putExtra(EXTRA_PROJECTION_RESULT_CODE, projectionResultCode)
                    putExtra(EXTRA_PROJECTION_DATA, projectionData)
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            GuardAlertStore(context).saveVoiceWakeEnabled(false)
            VigilMediaScreenScanner.release()
            val intent = Intent(context, VigilVoiceWakeService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.stopService(intent) }
            _isListening.value = false
        }

        fun syncWithPreference(context: Context) {
            val enabled = GuardAlertStore(context).loadVoiceWakeEnabled()
            val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (enabled && hasMic && !_isListening.value) {
                runCatching { start(context) }
            }
        }
    }

    private val running = AtomicBoolean(false)
    private val screenInteractive = AtomicBoolean(true)
    private val lastTriggerAtMs = AtomicLong(0L)
    private var workerThread: Thread? = null
    @Volatile
    private var spotter: KeywordSpotter? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive.set(false)
                    Log.d(TAG, "Screen OFF -> pausing wake microphone")
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    screenInteractive.set(true)
                    Log.d(TAG, "Screen ON -> resuming wake microphone")
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        screenInteractive.set(pm?.isInteractive != false)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, screenReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                GuardAlertStore(this).saveVoiceWakeEnabled(false)
                stopListeningLoop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_TEST_WAV -> {
                val wavPath = intent.getStringExtra(EXTRA_TEST_WAV_PATH).orEmpty()
                startForegroundNotification()
                Thread({
                    runWavDetectionSelfTest(wavPath)
                }, "vigil-kws-test").start()
                return START_NOT_STICKY
            }
        }

        val hasMic = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasMic) {
            _lastError.value = "Microphone permission is required for hands-free VIGIL wake."
            GuardAlertStore(this).saveVoiceWakeEnabled(false)
            stopSelf()
            return START_NOT_STICKY
        }

        _lastError.value = null
        GuardAlertStore(this).saveVoiceWakeEnabled(true)
        val projCode = intent?.getIntExtra(EXTRA_PROJECTION_RESULT_CODE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        @Suppress("DEPRECATION")
        val projData = intent?.getParcelableExtra<Intent>(EXTRA_PROJECTION_DATA)
        val hasProjection = projCode != Int.MIN_VALUE && projData != null
        startForegroundNotification(includeMediaProjection = hasProjection || VigilMediaScreenScanner.isReady.value)
        if (hasProjection && projData != null) {
            VigilMediaScreenScanner.attachProjection(this, projCode, projData)
        }
        startListeningLoop()
        return START_STICKY
    }

    override fun onDestroy() {
        stopListeningLoop()
        VigilMediaScreenScanner.release()
        runCatching { unregisterReceiver(screenReceiver) }
        runCatching { spotter?.release() }
        spotter = null
        _isListening.value = false
        super.onDestroy()
    }

    private fun startForegroundNotification(includeMediaProjection: Boolean = false) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "VIGIL Hands-Free Voice Radar",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Listens offline for the wake word VIGIL to scan your screen"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            101,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            102,
            Intent(this, VigilVoiceWakeService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notif: Notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vigil)
            .setContentTitle("VIGIL Voice Radar active")
            .setContentText("Say \"VIGIL\" over any app to scan the screen")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openIntent)
            .addAction(0, "Pause", stopIntent)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val fgTypes = if (includeMediaProjection) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            }
            startForeground(NOTIFICATION_ID, notif, fgTypes)
        } else {
            startForeground(NOTIFICATION_ID, notif)
        }
    }

    private fun ensureSpotter(): KeywordSpotter? {
        spotter?.let { return it }
        return runCatching {
            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(
                    sampleRate = SAMPLE_RATE,
                    featureDim = 80,
                ),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "kws/encoder.int8.onnx",
                        decoder = "kws/decoder.onnx",
                        joiner = "kws/joiner.int8.onnx",
                    ),
                    tokens = "kws/tokens.txt",
                    numThreads = 2,
                    debug = false,
                    provider = "cpu",
                    modelType = "",
                    modelingUnit = "bpe",
                    bpeVocab = "kws/bpe.model",
                ),
                maxActivePaths = 4,
                keywordsFile = "kws/keywords.txt",
                keywordsScore = 1.5f,
                keywordsThreshold = 0.25f,
                numTrailingBlanks = 1,
            )
            KeywordSpotter(assets, config).also {
                spotter = it
                Log.i(TAG, "Sherpa-ONNX offline KWS initialized cleanly (kws/encoder.int8.onnx)")
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to initialize Sherpa-ONNX KWS", err)
            _lastError.value = "Voice wake engine failed to initialize: ${err.message}"
        }.getOrNull()
    }

    private fun startListeningLoop() {
        if (!running.compareAndSet(false, true)) return
        workerThread = Thread({
            val kws = ensureSpotter()
            if (kws == null) {
                running.set(false)
                _isListening.value = false
                stopSelf()
                return@Thread
            }

            _isListening.value = true
            val minBuf = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ).coerceAtLeast(SAMPLE_RATE / 2)
            val chunkSamples = 1600 // 100ms @ 16kHz
            val pcmBuffer = ShortArray(chunkSamples)
            val floatBuffer = FloatArray(chunkSamples)

            while (running.get()) {
                if (!screenInteractive.get()) {
                    try {
                        Thread.sleep(350L)
                    } catch (_: InterruptedException) {
                        break
                    }
                    continue
                }

                var recorder: AudioRecord? = null
                val stream = runCatching { kws.createStream() }.getOrNull()
                if (stream == null) {
                    running.set(false)
                    break
                }
                try {
                    @Suppress("MissingPermission")
                    recorder = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf * 2,
                    )
                    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                        Log.w(TAG, "AudioRecord not initialized; retrying shortly")
                        Thread.sleep(500L)
                        continue
                    }
                    recorder.startRecording()
                    Log.d(TAG, "Microphone wake loop active (16kHz offline KWS)")

                    while (running.get() && screenInteractive.get()) {
                        val read = recorder.read(pcmBuffer, 0, pcmBuffer.size)
                        if (read <= 0) {
                            Thread.sleep(25L)
                            continue
                        }
                        for (i in 0 until read) {
                            floatBuffer[i] = pcmBuffer[i] / 32768.0f
                        }
                        val slice = if (read == floatBuffer.size) floatBuffer else floatBuffer.copyOf(read)
                        stream.acceptWaveform(slice, SAMPLE_RATE)
                        while (kws.isReady(stream)) {
                            kws.decode(stream)
                        }
                        val detected = kws.getResult(stream).keyword.trim()
                        if (detected.isNotEmpty()) {
                            kws.reset(stream)
                            val now = SystemClock.elapsedRealtime()
                            val prev = lastTriggerAtMs.get()
                            if (now - prev >= TRIGGER_COOLDOWN_MS && lastTriggerAtMs.compareAndSet(prev, now)) {
                                Log.i(TAG, "WAKE WORD DETECTED: '$detected' -> triggering full-screen VIGIL scan!")
                                _lastDetected.value = detected
                                HapticEngine.pulseConfirm(this@VigilVoiceWakeService)
                                VigilVoiceInteractionService.triggerFullScreenScan(
                                    context = this@VigilVoiceWakeService,
                                    triggerSource = "voice_wake:$detected",
                                )
                            }
                        }
                    }
                } catch (e: InterruptedException) {
                    break
                } catch (e: Throwable) {
                    Log.e(TAG, "Wake loop error", e)
                    try {
                        Thread.sleep(600L)
                    } catch (_: InterruptedException) {
                        break
                    }
                } finally {
                    runCatching { recorder?.stop() }
                    runCatching { recorder?.release() }
                    runCatching { stream.release() }
                }
            }

            _isListening.value = false
        }, "vigil-voice-wake-loop").apply {
            priority = Thread.NORM_PRIORITY
            start()
        }
    }

    private fun stopListeningLoop() {
        running.set(false)
        workerThread?.interrupt()
        workerThread = null
        _isListening.value = false
    }

    /**
     * Feeds a 16kHz 16-bit mono PCM WAV file directly through the live on-device Sherpa-ONNX
     * KeywordSpotter model to verify end-to-end wake-word detection + full-screen trigger.
     */
    private fun runWavDetectionSelfTest(wavPath: String) {
        val file = File(wavPath)
        if (!file.isFile) {
            Log.w(TAG, "WAV_SELF_TEST missing file: $wavPath")
            return
        }
        val kws = ensureSpotter() ?: return
        val samples = readPcm16MonoWav(file)
        if (samples.isEmpty()) {
            Log.w(TAG, "WAV_SELF_TEST empty PCM: $wavPath")
            return
        }
        val stream = kws.createStream()
        var matched = ""
        try {
            val step = 1600
            var offset = 0
            while (offset < samples.size) {
                val end = (offset + step).coerceAtMost(samples.size)
                stream.acceptWaveform(samples.copyOfRange(offset, end), SAMPLE_RATE)
                while (kws.isReady(stream)) {
                    kws.decode(stream)
                }
                val kw = kws.getResult(stream).keyword.trim()
                if (kw.isNotEmpty()) {
                    matched = kw
                    break
                }
                offset = end
            }
            if (matched.isEmpty()) {
                // Feed 0.4s trailing silence so final syllables flush cleanly
                stream.acceptWaveform(FloatArray(6400), SAMPLE_RATE)
                stream.inputFinished()
                while (kws.isReady(stream)) {
                    kws.decode(stream)
                }
                matched = kws.getResult(stream).keyword.trim()
            }
        } finally {
            runCatching { stream.release() }
        }
        Log.i(TAG, "WAV_SELF_TEST file=${file.name} samples=${samples.size} detected='$matched'")
        if (matched.isNotEmpty()) {
            _lastDetected.value = matched
            HapticEngine.pulseConfirm(this)
            VigilVoiceInteractionService.triggerFullScreenScan(
                context = this,
                triggerSource = "voice_wake:$matched",
            )
        }
    }

    private fun readPcm16MonoWav(file: File): FloatArray {
        return runCatching {
            RandomAccessFile(file, "r").use { raf ->
                val len = raf.length().toInt()
                if (len <= 44) return FloatArray(0)
                val bytes = ByteArray(len)
                raf.readFully(bytes)
                // Locate "data" chunk cleanly (handles standard 44-byte or extended WAV headers)
                var pos = 12
                var dataOffset = 44
                var dataSize = len - 44
                while (pos + 8 <= len) {
                    val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
                    val chunkSize = ByteBuffer.wrap(bytes, pos + 4, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (chunkId == "data") {
                        dataOffset = pos + 8
                        dataSize = chunkSize.coerceAtMost(len - dataOffset).coerceAtLeast(0)
                        break
                    }
                    pos += 8 + chunkSize
                }
                val sampleCount = dataSize / 2
                val out = FloatArray(sampleCount)
                val bb = ByteBuffer.wrap(bytes, dataOffset, sampleCount * 2).order(ByteOrder.LITTLE_ENDIAN)
                for (i in 0 until sampleCount) {
                    out[i] = bb.short / 32768.0f
                }
                out
            }
        }.getOrElse { FloatArray(0) }
    }
}
