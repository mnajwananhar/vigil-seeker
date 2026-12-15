package com.vigilseeker.app.assist

import android.app.ActivityOptions
import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.annotation.RequiresApi
import androidx.core.view.WindowCompat
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.util.SolanaInputParser
import java.lang.ref.WeakReference
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Native Hold-Power 2s Digital Assistant for VIGIL (Google Assistant / Circle-to-Search style).
 *
 * Optimizations for near-instant scanning across BOTH standard-View apps (WhatsApp, X, Chrome)
 * AND Canvas-rendered apps (Telegram):
 * 1. Pre-warms singleton ML Kit BarcodeScanner + TextRecognizer in `onReady()` so native TFLite
 *    models stay resident in RAM (~250ms OCR instead of ~3s cold start).
 * 2. Freezes the exact screen bitmap full-bleed behind the Vermilion-Amber scanning wave.
 * 3. Runs bitmap copy/downscale + ZXing QR fallback strictly off the main thread.
 * 4. Ranks all signals: QR > Solana Pay > 32-byte CA/Wallet > .skr > specific dApp URL
 *    (dropping bare launchpad homepages like https://pump.fun and never hijacking stale clipboard
 *    during Hold-Power scans).
 */
class VigilVoiceInteractionService : VoiceInteractionService() {

    companion object {
        private const val TAG = "VigilAssist"
        const val EXTRA_TRIGGER_SOURCE = "vigil_trigger_source"
        const val SOURCE_HOLD_POWER = "hold_power"
        const val SOURCE_QUICK_TILE = "quick_tile"

        @Volatile
        private var activeServiceRef: WeakReference<VigilVoiceInteractionService>? = null

        @Volatile
        private var activeSessionRef: WeakReference<VigilVoiceInteractionSession>? = null

        @Volatile
        internal var lastSessionShownAtMs: Long = 0L

        private val watchdogHandler = Handler(Looper.getMainLooper())

        internal fun registerActiveSession(session: VigilVoiceInteractionSession) {
            activeSessionRef = WeakReference(session)
        }

        internal fun unregisterActiveSession(session: VigilVoiceInteractionSession) {
            if (activeSessionRef?.get() === session) {
                activeSessionRef = null
            }
        }

        /**
         * Called by QuickAuditActivity once it is actually resumed and visible on screen,
         * avoiding Android 14/15 START_ASSISTANT_HIDDEN_SESSION races from calling hide() too early.
         */
        fun dismissActiveSession() {
            watchdogHandler.post {
                activeSessionRef?.get()?.hideAfterActivityReady()
            }
        }

        private val scannerLock = Any()
        @Volatile
        private var sharedQrScanner: BarcodeScanner? = null
        @Volatile
        private var sharedTextRecognizer: TextRecognizer? = null
        @Volatile
        private var warmedUp = false

        internal val bgExecutor: ExecutorService = Executors.newFixedThreadPool(2)

        fun isServiceReady(): Boolean = activeServiceRef?.get() != null

        internal fun getOrCreateQrScanner(): BarcodeScanner {
            sharedQrScanner?.let { return it }
            return synchronized(scannerLock) {
                sharedQrScanner ?: BarcodeScanning.getClient(
                    BarcodeScannerOptions.Builder()
                        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                        .build(),
                ).also { sharedQrScanner = it }
            }
        }

        internal fun getOrCreateTextRecognizer(): TextRecognizer {
            sharedTextRecognizer?.let { return it }
            return synchronized(scannerLock) {
                sharedTextRecognizer ?: TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                    .also { sharedTextRecognizer = it }
            }
        }

        private fun warmUpMlKitModelsAsync() {
            if (warmedUp) return
            bgExecutor.execute {
                runCatching {
                    val tiny = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
                    val img = InputImage.fromBitmap(tiny, 0)
                    val qr = getOrCreateQrScanner()
                    val ocr = getOrCreateTextRecognizer()
                    val latch = AtomicInteger(2)
                    fun doneOne() {
                        if (latch.decrementAndGet() == 0) {
                            runCatching { tiny.recycle() }
                            warmedUp = true
                            Log.i(TAG, "ML Kit QR + OCR models pre-warmed in RAM")
                        }
                    }
                    qr.process(img).addOnCompleteListener { doneOne() }
                    ocr.process(img).addOnCompleteListener { doneOne() }
                }.onFailure { err ->
                    Log.w(TAG, "ML Kit pre-warm skipped: ${err.message}")
                }
            }
        }

        private fun closeSharedScanners() {
            synchronized(scannerLock) {
                runCatching { sharedQrScanner?.close() }
                runCatching { sharedTextRecognizer?.close() }
                sharedQrScanner = null
                sharedTextRecognizer = null
                warmedUp = false
            }
        }

        fun triggerFullScreenScan(
            context: Context,
            triggerSource: String = "manual",
        ): Boolean {
            val svc = activeServiceRef?.get()
            if (svc != null) {
                val prevShownMs = lastSessionShownAtMs
                val args = Bundle().apply {
                    putString(EXTRA_TRIGGER_SOURCE, triggerSource)
                }
                val flags = VoiceInteractionSession.SHOW_WITH_ASSIST or
                    VoiceInteractionSession.SHOW_WITH_SCREENSHOT
                val started = runCatching {
                    svc.showSession(args, flags)
                    Log.i(TAG, "showSession(SHOW_WITH_ASSIST|SHOW_WITH_SCREENSHOT) triggered source=$triggerSource")
                    true
                }.onFailure { err ->
                    Log.e(TAG, "showSession failed", err)
                }.getOrDefault(false)

                if (started) {
                    return true
                }
            }

            launchFallbackOverlay(context.applicationContext, triggerSource)
            return false
        }

        private fun launchFallbackOverlay(
            context: Context,
            triggerSource: String,
        ) {
            val fallbackIntent = Intent(context, QuickAuditActivity::class.java).apply {
                action = if (triggerSource == SOURCE_QUICK_TILE) {
                    QuickAuditActivity.ACTION_VIGIL_TILE
                } else {
                    QuickAuditActivity.ACTION_VIGIL_ASSIST
                }
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
                putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
                putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, true)
                putExtra(QuickAuditActivity.EXTRA_TILE_BRIDGE_SCAN, false)
                putExtra(
                    QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD,
                    triggerSource == SOURCE_QUICK_TILE,
                )
            }
            runCatching { context.startActivity(fallbackIntent) }
        }
    }

    override fun onReady() {
        super.onReady()
        activeServiceRef = WeakReference(this)
        runCatching { setDisabledShowContext(0) }
        warmUpMlKitModelsAsync()
        Log.i(TAG, "VigilVoiceInteractionService READY (disabledShowContext=0)")
    }

    override fun onShutdown() {
        if (activeServiceRef?.get() === this) {
            activeServiceRef = null
        }
        closeSharedScanners()
        Log.i(TAG, "VigilVoiceInteractionService SHUTDOWN")
        super.onShutdown()
    }
}

class VigilVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return VigilVoiceInteractionSession(this)
    }
}

internal class VigilVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    companion object {
        private const val TAG = "VigilAssist"
        // Snappy minimum sweep so scan feels instant yet visibly freezes & scans screen
        private const val MIN_SCAN_SWEEP_MS = 380L
        // Grace period if screenshot OCR/QR finishes but OEM/app never sends AssistStructure
        private const val ASSIST_OPTIONAL_GRACE_MS = 650L
        // Grace period if AssistStructure already found a target or screenshot never arrives
        private const val FAST_TARGET_OCR_GRACE_MS = 450L
        private const val SCREENSHOT_MISSING_GRACE_MS = 750L
        // Ceiling for Telegram Canvas / QR-only OCR so scans never hang for 5s
        private const val MAX_SCAN_TIMEOUT_MS = 2800L
        private const val MAX_OCR_WIDTH_PX = 640
        private const val MAX_ZXING_DIM_PX = 680
        // Backup hide delay after startAssistantActivity in case user presses Back before onResume
        private const val POST_LAUNCH_HIDE_BACKUP_MS = 1400L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val launched = AtomicBoolean(false)
    private var sessionActive = false
    private var sessionStartedAtMs = 0L
    private var currentTriggerSource = VigilVoiceInteractionService.SOURCE_HOLD_POWER
    private var assistDone = false
    private var screenshotDone = false
    private var screenshotArrived = false
    private var screenshotBlocked = false
    private val qrPayloads = LinkedHashSet<String>()
    private val rawScreenTexts = ArrayList<String>(96)
    private var pendingLaunchRunnable: Runnable? = null
    private var timeoutRunnable: Runnable? = null
    private var assistGraceRunnable: Runnable? = null
    private var screenshotMissingRunnable: Runnable? = null
    private var postLaunchHideRunnable: Runnable? = null
    private var scanView: VigilFullScreenScanView? = null

    override fun onCreateContentView(): View {
        runCatching {
            window?.window?.let { win ->
                win.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
                win.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            }
        }
        return VigilFullScreenScanView(context).also { scanView = it }
    }

    override fun onComputeInsets(outInsets: Insets) {
        super.onComputeInsets(outInsets)
        outInsets.touchableInsets = Insets.TOUCHABLE_INSETS_FRAME
        outInsets.contentInsets.set(0, 0, 0, 0)
    }

    override fun onPrepareShow(args: Bundle?, showFlags: Int) {
        super.onPrepareShow(args, showFlags)
        VigilVoiceInteractionService.registerActiveSession(this)
        VigilVoiceInteractionService.lastSessionShownAtMs = SystemClock.elapsedRealtime()
        // Only reset if not already actively collecting callbacks for this session
        beginFreshSessionIfNeeded(args, forceReset = launched.get() || !sessionActive)
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        VigilVoiceInteractionService.registerActiveSession(this)
        VigilVoiceInteractionService.lastSessionShownAtMs = SystemClock.elapsedRealtime()
        // Never wipe data if onHandleAssist/onHandleScreenshot already arrived during this session!
        beginFreshSessionIfNeeded(args, forceReset = false)
        Log.i(TAG, "onShow source=$currentTriggerSource showFlags=0x${showFlags.toString(16)}")

        scanView?.setStatusLabel("Scanning screen...")
        scanView?.startScanAnimation()

        // If callbacks already completed before onShow finished, dispatch immediately
        checkReadyToDispatch()
    }

    private fun beginFreshSessionIfNeeded(args: Bundle?, forceReset: Boolean) {
        if (!forceReset && sessionActive && !launched.get()) {
            args?.getString(VigilVoiceInteractionService.EXTRA_TRIGGER_SOURCE)?.let {
                currentTriggerSource = it
            }
            return
        }
        clearTimers()
        sessionActive = true
        launched.set(false)
        sessionStartedAtMs = SystemClock.elapsedRealtime()
        currentTriggerSource = args?.getString(VigilVoiceInteractionService.EXTRA_TRIGGER_SOURCE)
            ?: VigilVoiceInteractionService.SOURCE_HOLD_POWER
        assistDone = false
        screenshotDone = false
        screenshotArrived = false
        screenshotBlocked = false
        synchronized(qrPayloads) { qrPayloads.clear() }
        synchronized(rawScreenTexts) { rawScreenTexts.clear() }
        scanView?.clearFrozenScreenshot()

        val hardTimeout = Runnable { dispatchToQuickAuditNow() }
        timeoutRunnable = hardTimeout
        mainHandler.postDelayed(hardTimeout, MAX_SCAN_TIMEOUT_MS)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    override fun onHandleAssist(state: AssistState) {
        processAssistPayload(
            structure = state.assistStructure,
            content = state.assistContent,
            windowIndex = state.index,
            windowCount = state.count,
        )
    }

    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onHandleAssist(
        data: Bundle?,
        structure: AssistStructure?,
        content: AssistContent?,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return
        processAssistPayload(structure = structure, content = content, windowIndex = 0, windowCount = 1)
    }

    private fun processAssistPayload(
        structure: AssistStructure?,
        content: AssistContent?,
        windowIndex: Int,
        windowCount: Int,
    ) {
        if (!sessionActive) beginFreshSessionIfNeeded(null, forceReset = true)
        if (launched.get()) return

        val texts = ArrayList<String>(64)
        content?.webUri?.toString()?.takeIf { it.isNotBlank() }?.let { texts += it }
        texts.addAll(
            runCatching { AssistScreenScanner.extractRawStringsFromStructure(structure) }.getOrDefault(emptyList()),
        )

        if (texts.isNotEmpty()) {
            synchronized(rawScreenTexts) { rawScreenTexts.addAll(texts) }
        }
        Log.d(
            TAG,
            "onHandleAssist win=$windowIndex/$windowCount structureNull=${structure == null} rawTexts=${texts.size}",
        )

        if (windowCount <= 1 || windowIndex >= windowCount - 1) {
            assistDone = true
        }
        checkReadyToDispatch()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (!sessionActive) beginFreshSessionIfNeeded(null, forceReset = true)
        if (launched.get()) return
        screenshotArrived = true
        if (screenshot == null || screenshot.isRecycled) {
            Log.d(TAG, "onHandleScreenshot received null/recycled bitmap (likely FLAG_SECURE)")
            screenshotBlocked = true
            screenshotDone = true
            checkReadyToDispatch()
            return
        }

        val srcW = screenshot.width
        val srcH = screenshot.height
        Log.i(TAG, "onHandleScreenshot freezing ${srcW}x${srcH} config=${screenshot.config}")

        // Copy framework screenshot synchronously before onHandleScreenshot returns so Android cannot recycle it under us
        val freezeCopy = runCatching {
            screenshot.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()
        val scanSource = runCatching {
            freezeCopy?.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()

        if (freezeCopy != null) {
            mainHandler.post {
                if (!launched.get()) {
                    scanView?.setFrozenScreenshot(freezeCopy)
                    scanView?.setStatusLabel("Scanning QR, CA & links...")
                } else {
                    runCatching { freezeCopy.recycle() }
                }
            }
        }

        VigilVoiceInteractionService.bgExecutor.execute {
            if (launched.get() || scanSource == null) {
                runCatching { scanSource?.recycle() }
                mainHandler.post {
                    screenshotDone = true
                    checkReadyToDispatch()
                }
                return@execute
            }

            val scanBitmap: Bitmap? = runCatching {
                if (scanSource.width > MAX_OCR_WIDTH_PX) {
                    val scale = MAX_OCR_WIDTH_PX.toFloat() / scanSource.width.toFloat()
                    val dstW = MAX_OCR_WIDTH_PX
                    val dstH = (scanSource.height * scale).toInt().coerceAtLeast(1)
                    val scaled = Bitmap.createScaledBitmap(scanSource, dstW, dstH, true)
                    if (scaled !== scanSource) runCatching { scanSource.recycle() }
                    scaled
                } else {
                    scanSource
                }
            }.getOrNull()

            if (scanBitmap == null || launched.get()) {
                runCatching { scanBitmap?.recycle() }
                mainHandler.post {
                    screenshotDone = true
                    checkReadyToDispatch()
                }
                return@execute
            }

            val inputImage = InputImage.fromBitmap(scanBitmap, 0)
            val qrScanner = VigilVoiceInteractionService.getOrCreateQrScanner()
            val textRecognizer = VigilVoiceInteractionService.getOrCreateTextRecognizer()

            val remainingTasks = AtomicInteger(2)
            fun onSubtaskDone() {
                if (remainingTasks.decrementAndGet() == 0) {
                    runCatching { scanBitmap.recycle() }
                    mainHandler.post {
                        screenshotDone = true
                        checkReadyToDispatch()
                    }
                }
            }

            // Layer 1: Pre-warmed ML Kit QR + background-thread ZXing fallback
            runCatching {
                qrScanner.process(inputImage)
                    .addOnSuccessListener(VigilVoiceInteractionService.bgExecutor) { barcodes ->
                        var foundQr = false
                        for (bc in barcodes) {
                            val raw = bc.rawValue?.trim().orEmpty()
                            if (raw.isNotEmpty() && SolanaInputParser.parse(raw) != null) {
                                synchronized(qrPayloads) { qrPayloads.add(raw) }
                                foundQr = true
                            }
                        }
                        if (!foundQr && !launched.get()) {
                            decodeQrWithZxing(scanBitmap)?.let { raw ->
                                if (SolanaInputParser.parse(raw) != null) {
                                    synchronized(qrPayloads) { qrPayloads.add(raw) }
                                    foundQr = true
                                }
                            }
                        }
                        if (foundQr) {
                            Log.i(TAG, "Frozen screenshot decoded QR target!")
                            mainHandler.post { scanView?.setStatusLabel("QR detected, auditing...") }
                        }
                        onSubtaskDone()
                    }
                    .addOnFailureListener(VigilVoiceInteractionService.bgExecutor) {
                        if (!launched.get()) {
                            decodeQrWithZxing(scanBitmap)?.let { raw ->
                                if (SolanaInputParser.parse(raw) != null) {
                                    synchronized(qrPayloads) { qrPayloads.add(raw) }
                                }
                            }
                        }
                        onSubtaskDone()
                    }
            }.onFailure {
                onSubtaskDone()
            }

            // Layer 2: Pre-warmed ML Kit Text Recognition (OCR) for Telegram Canvas bubbles, images, wrapped CAs
            runCatching {
                textRecognizer.process(inputImage)
                    .addOnSuccessListener(VigilVoiceInteractionService.bgExecutor) { visionText ->
                        val ocrLines = ArrayList<String>(64)
                        for (block in visionText.textBlocks) {
                            if (block.text.isNotBlank()) ocrLines += block.text
                            for (line in block.lines) {
                                if (line.text.isNotBlank()) ocrLines += line.text
                            }
                        }
                        if (visionText.text.isNotBlank()) ocrLines += visionText.text
                        if (ocrLines.isNotEmpty()) {
                            synchronized(rawScreenTexts) { rawScreenTexts.addAll(ocrLines) }
                        }
                        Log.i(
                            TAG,
                            "Frozen screenshot OCR (${scanBitmap.width}x${scanBitmap.height}) blocks=${visionText.textBlocks.size} lines=${ocrLines.size}",
                        )
                        onSubtaskDone()
                    }
                    .addOnFailureListener(VigilVoiceInteractionService.bgExecutor) { err ->
                        Log.w(TAG, "ML Kit OCR failed: ${err.message}")
                        onSubtaskDone()
                    }
            }.onFailure {
                onSubtaskDone()
            }
        }
    }

    private fun decodeQrWithZxing(bitmap: Bitmap): String? {
        return runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val scale = if (w > MAX_ZXING_DIM_PX || h > MAX_ZXING_DIM_PX) {
                MAX_ZXING_DIM_PX.toFloat() / maxOf(w, h).toFloat()
            } else {
                1f
            }
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(
                    bitmap,
                    (w * scale).toInt().coerceAtLeast(1),
                    (h * scale).toInt().coerceAtLeast(1),
                    true,
                )
            } else {
                bitmap
            }
            try {
                val pixels = IntArray(scaled.width * scaled.height)
                scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
                val source = RGBLuminanceSource(scaled.width, scaled.height, pixels)
                val binary = BinaryBitmap(HybridBinarizer(source))
                val hints = mapOf(DecodeHintType.TRY_HARDER to true)
                QRCodeReader().decode(binary, hints)?.text?.trim()?.takeIf { it.isNotEmpty() }
            } finally {
                if (scaled !== bitmap) runCatching { scaled.recycle() }
            }
        }.getOrNull()
    }

    private fun checkReadyToDispatch() {
        if (launched.get()) return
        if (assistDone && screenshotDone) {
            scheduleDispatchToQuickAudit()
            return
        }
        // Fast-path: if AssistStructure already found a Solana CA/wallet/URL, don't block 3-5s on OCR!
        if (assistDone && !screenshotDone) {
            val currentTexts = synchronized(rawScreenTexts) { ArrayList(rawScreenTexts) }
            val currentQrs = synchronized(qrPayloads) { ArrayList(qrPayloads) }
            val fastTargets = AssistScreenScanner.combineAndRankScreenTargets(
                qrPayloads = currentQrs,
                screenTexts = currentTexts,
                maxTargets = 2,
            )
            if (fastTargets.isNotEmpty() && pendingLaunchRunnable == null) {
                val elapsed = SystemClock.elapsedRealtime() - sessionStartedAtMs
                val waitMs = (FAST_TARGET_OCR_GRACE_MS - elapsed).coerceAtLeast(120L)
                val r = Runnable { dispatchToQuickAuditNow() }
                pendingLaunchRunnable = r
                mainHandler.postDelayed(r, waitMs)
                return
            }
            if (!screenshotArrived && screenshotMissingRunnable == null) {
                val elapsed = SystemClock.elapsedRealtime() - sessionStartedAtMs
                val waitMs = (SCREENSHOT_MISSING_GRACE_MS - elapsed).coerceAtLeast(150L)
                val r = Runnable {
                    if (!launched.get() && !screenshotArrived) {
                        Log.d(TAG, "Screenshot callback did not arrive in ${SCREENSHOT_MISSING_GRACE_MS}ms, dispatching early")
                        dispatchToQuickAuditNow()
                    }
                }
                screenshotMissingRunnable = r
                mainHandler.postDelayed(r, waitMs)
            }
        }
        // If screenshot QR+OCR already finished but OS never delivered AssistStructure, don't hang
        if (screenshotDone && !assistDone && assistGraceRunnable == null) {
            val elapsed = SystemClock.elapsedRealtime() - sessionStartedAtMs
            val waitMs = (ASSIST_OPTIONAL_GRACE_MS - elapsed).coerceAtLeast(120L)
            val r = Runnable {
                if (!launched.get() && screenshotDone) {
                    dispatchToQuickAuditNow()
                }
            }
            assistGraceRunnable = r
            mainHandler.postDelayed(r, waitMs)
        }
    }

    private fun scheduleDispatchToQuickAudit() {
        if (launched.get()) return
        val elapsed = SystemClock.elapsedRealtime() - sessionStartedAtMs
        val remainingSweep = (MIN_SCAN_SWEEP_MS - elapsed).coerceAtLeast(0L)
        if (remainingSweep <= 0L) {
            dispatchToQuickAuditNow()
        } else if (pendingLaunchRunnable == null) {
            val r = Runnable { dispatchToQuickAuditNow() }
            pendingLaunchRunnable = r
            mainHandler.postDelayed(r, remainingSweep)
        }
    }

    private fun dispatchToQuickAuditNow() {
        if (!launched.compareAndSet(false, true)) return
        clearTimers()
        sessionActive = false

        val qrs = synchronized(qrPayloads) { ArrayList(qrPayloads) }
        val texts = synchronized(rawScreenTexts) { ArrayList(rawScreenTexts) }
        val ranked = AssistScreenScanner.combineAndRankScreenTargets(
            qrPayloads = qrs,
            screenTexts = texts,
            maxTargets = 6,
        )
        val allowTileClipboardFallback =
            currentTriggerSource == VigilVoiceInteractionService.SOURCE_QUICK_TILE && ranked.isEmpty()

        Log.i(
            TAG,
            "dispatchToQuickAudit src=$currentTriggerSource qrs=${qrs.size} rawTexts=${texts.size} ranked=${ranked.size} blocked=$screenshotBlocked top=${ranked.firstOrNull()?.take(24)}",
        )

        mainHandler.post {
            scanView?.stopScanAnimation()
            scanView?.clearFrozenScreenshot()
        }

        // CRITICAL: Never call hide() synchronously right after startAssistantActivity(intent)!
        // On Android 14/15/16, calling hide() immediately tears down the session token and causes
        // START_ASSISTANT_HIDDEN_SESSION / BAL deferral (activity never appears over the foreground app).
        // QuickAuditActivity.onResume() calls dismissActiveSession() once visible; backup timer guards Back press.
        val intent = Intent(context, QuickAuditActivity::class.java).apply {
            action = if (currentTriggerSource == VigilVoiceInteractionService.SOURCE_QUICK_TILE) {
                QuickAuditActivity.ACTION_VIGIL_TILE
            } else {
                QuickAuditActivity.ACTION_VIGIL_ASSIST
            }
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP or
                    Intent.FLAG_ACTIVITY_NO_ANIMATION,
            )
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putExtra(QuickAuditActivity.EXTRA_TILE_BRIDGE_SCAN, false)
            putStringArrayListExtra(QuickAuditActivity.EXTRA_ASSIST_CANDIDATES, ArrayList(ranked))
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, allowTileClipboardFallback)
            putExtra(QuickAuditActivity.EXTRA_SCREENSHOT_BLOCKED, screenshotBlocked && ranked.isEmpty())
        }
        val launchedViaSession = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startAssistantActivity(intent, ActivityOptions.makeBasic().toBundle())
            } else {
                startAssistantActivity(intent)
            }
            true
        }.onFailure { err ->
            Log.w(TAG, "startAssistantActivity failed, falling back: ${err.message}")
            runCatching { context.startActivity(intent) }
        }.getOrDefault(false)

        if (!launchedViaSession) {
            runCatching { hide() }
        } else {
            val backupHide = Runnable { hideAfterActivityReady() }
            postLaunchHideRunnable = backupHide
            mainHandler.postDelayed(backupHide, POST_LAUNCH_HIDE_BACKUP_MS)
        }
    }

    internal fun hideAfterActivityReady() {
        postLaunchHideRunnable?.let { mainHandler.removeCallbacks(it) }
        postLaunchHideRunnable = null
        runCatching { hide() }
    }

    private fun clearTimers() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        pendingLaunchRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingLaunchRunnable = null
        assistGraceRunnable?.let { mainHandler.removeCallbacks(it) }
        assistGraceRunnable = null
        screenshotMissingRunnable?.let { mainHandler.removeCallbacks(it) }
        screenshotMissingRunnable = null
        postLaunchHideRunnable?.let { mainHandler.removeCallbacks(it) }
        postLaunchHideRunnable = null
    }

    override fun onHide() {
        clearTimers()
        sessionActive = false
        scanView?.stopScanAnimation()
        scanView?.clearFrozenScreenshot()
        VigilVoiceInteractionService.unregisterActiveSession(this)
        super.onHide()
    }
}
