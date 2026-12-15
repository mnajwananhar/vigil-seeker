package com.vigilseeker.app.assist

import android.app.assist.AssistContent
import android.app.assist.AssistStructure
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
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
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.util.SolanaInputParser
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Native Hold-Power 2s Digital Assistant for VIGIL (Google Assistant / Circle-to-Search style).
 *
 * When the user holds the Power button for 2 seconds (or swipes up from the bottom corner) over ANY
 * app (WhatsApp, Telegram, X, Discord, Chrome, Gallery, Messages):
 * 1. Freezes the live screen bitmap directly behind VIGIL's glowing Vermilion-Amber scanning wave
 * 2. Waits for BOTH AssistStructure (live UI text) AND Screenshot (ML Kit QR + ZXing QR + ML Kit OCR)
 * 3. Strictly ranks every detected signal: QR > Solana Pay > 32-byte Token CA/Wallet > .skr > specific URL
 *    (ignoring bare launchpad homepages like https://pump.fun and NEVER hijacking stale clipboard text!)
 * 4. Launches the floating VIGIL safety audit card directly over the current app.
 */
class VigilVoiceInteractionService : VoiceInteractionService() {

    companion object {
        private const val TAG = "VigilAssist"
        const val EXTRA_TRIGGER_SOURCE = "vigil_trigger_source"

        @Volatile
        private var activeServiceRef: WeakReference<VigilVoiceInteractionService>? = null

        fun isServiceReady(): Boolean = activeServiceRef?.get() != null

        fun triggerFullScreenScan(
            context: Context,
            triggerSource: String = "manual",
        ): Boolean {
            val svc = activeServiceRef?.get()
            if (svc != null) {
                val args = Bundle().apply {
                    putString(EXTRA_TRIGGER_SOURCE, triggerSource)
                }
                val flags = VoiceInteractionSession.SHOW_WITH_ASSIST or
                    VoiceInteractionSession.SHOW_WITH_SCREENSHOT
                return runCatching {
                    svc.showSession(args, flags)
                    Log.i(TAG, "showSession(SHOW_WITH_ASSIST|SHOW_WITH_SCREENSHOT) triggered source=$triggerSource")
                    true
                }.onFailure { err ->
                    Log.e(TAG, "showSession failed", err)
                }.getOrDefault(false)
            }

            val fallbackIntent = Intent(context, QuickAuditActivity::class.java).apply {
                action = QuickAuditActivity.ACTION_VIGIL_ASSIST
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
                putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, true)
                putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, false)
            }
            runCatching { context.startActivity(fallbackIntent) }
            return false
        }
    }

    override fun onReady() {
        super.onReady()
        activeServiceRef = WeakReference(this)
        runCatching { setDisabledShowContext(0) }
        Log.i(TAG, "VigilVoiceInteractionService READY (disabledShowContext=0)")
    }

    override fun onShutdown() {
        if (activeServiceRef?.get() === this) {
            activeServiceRef = null
        }
        Log.i(TAG, "VigilVoiceInteractionService SHUTDOWN")
        super.onShutdown()
    }
}

class VigilVoiceInteractionSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession {
        return VigilVoiceInteractionSession(this)
    }
}

private class VigilVoiceInteractionSession(context: Context) : VoiceInteractionSession(context) {

    companion object {
        private const val TAG = "VigilAssist"
        private const val MIN_SCAN_SWEEP_MS = 680L
        private const val MAX_SCAN_TIMEOUT_MS = 2600L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val launched = AtomicBoolean(false)
    private var sessionStartedAtMs = 0L
    private var assistDone = false
    private var screenshotDone = false
    private val qrPayloads = LinkedHashSet<String>()
    private val rawScreenTexts = ArrayList<String>(64)
    private var pendingLaunchRunnable: Runnable? = null
    private var timeoutRunnable: Runnable? = null
    private var scanView: VigilFullScreenScanView? = null

    override fun onCreateContentView(): View {
        // Make session window edge-to-edge so frozen screenshot aligns pixel-for-pixel with display
        runCatching {
            window?.window?.let { win ->
                WindowCompat.setDecorFitsSystemWindows(win, false)
                win.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            }
        }
        return VigilFullScreenScanView(context).also { scanView = it }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val triggerSource = args?.getString(VigilVoiceInteractionService.EXTRA_TRIGGER_SOURCE) ?: "hold_power"
        Log.i(TAG, "onShow source=$triggerSource showFlags=0x${showFlags.toString(16)}")

        clearTimers()
        launched.set(false)
        sessionStartedAtMs = SystemClock.elapsedRealtime()
        assistDone = false
        screenshotDone = false
        synchronized(qrPayloads) { qrPayloads.clear() }
        synchronized(rawScreenTexts) { rawScreenTexts.clear() }

        scanView?.clearFrozenScreenshot()
        scanView?.setStatusLabel("Scanning screen...")
        scanView?.startScanAnimation()

        // Hard safety timeout so overlay never hangs even on FLAG_SECURE screens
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
        val texts = ArrayList<String>(48)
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
        // NEVER abort early before onHandleScreenshot (QR + OCR) finishes — prevents stale URLs from beating QR/CA!
        checkReadyToDispatch()
    }

    override fun onHandleScreenshot(screenshot: Bitmap?) {
        super.onHandleScreenshot(screenshot)
        if (launched.get()) return
        if (screenshot == null || screenshot.isRecycled) {
            Log.d(TAG, "onHandleScreenshot received null/recycled bitmap")
            screenshotDone = true
            checkReadyToDispatch()
            return
        }

        Log.i(TAG, "onHandleScreenshot freezing ${screenshot.width}x${screenshot.height} config=${screenshot.config}")
        // Copy to software ARGB_8888 so we can BOTH freeze it visually on Canvas AND run ML Kit OCR + QR safely
        val softForScan = runCatching {
            screenshot.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()
        val softForFreeze = runCatching {
            softForScan?.copy(Bitmap.Config.ARGB_8888, false)
        }.getOrNull()

        if (softForFreeze != null) {
            mainHandler.post {
                scanView?.setFrozenScreenshot(softForFreeze)
                scanView?.setStatusLabel("Scanning QR, CA & links...")
            }
        }

        val scanBitmap = softForScan ?: screenshot
        val remainingTasks = AtomicInteger(2)
        fun onSubtaskDone() {
            if (remainingTasks.decrementAndGet() == 0) {
                runCatching { softForScan?.recycle() }
                screenshotDone = true
                checkReadyToDispatch()
            }
        }

        // Layer 1: On-screen QR code scan (ML Kit + ZXing fallback for dense Solana Pay QRs)
        val qrScanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
        runCatching {
            qrScanner.process(InputImage.fromBitmap(scanBitmap, 0))
                .addOnSuccessListener { barcodes ->
                    var foundQr = false
                    for (bc in barcodes) {
                        val raw = bc.rawValue?.trim().orEmpty()
                        if (raw.isNotEmpty() && SolanaInputParser.parse(raw) != null) {
                            synchronized(qrPayloads) { qrPayloads.add(raw) }
                            foundQr = true
                        }
                    }
                    if (!foundQr) {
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
                }
                .addOnCompleteListener {
                    runCatching { qrScanner.close() }
                    onSubtaskDone()
                }
        }.onFailure {
            runCatching { qrScanner.close() }
            onSubtaskDone()
        }

        // Layer 2: On-screen ML Kit Text Recognition (OCR) — reads wrapped 44-char CAs, wallet addresses, images, chats
        val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        runCatching {
            textRecognizer.process(InputImage.fromBitmap(scanBitmap, 0))
                .addOnSuccessListener { visionText ->
                    val ocrLines = ArrayList<String>(48)
                    if (visionText.text.isNotBlank()) ocrLines += visionText.text
                    for (block in visionText.textBlocks) {
                        if (block.text.isNotBlank()) ocrLines += block.text
                        for (line in block.lines) {
                            if (line.text.isNotBlank()) ocrLines += line.text
                        }
                    }
                    if (ocrLines.isNotEmpty()) {
                        synchronized(rawScreenTexts) { rawScreenTexts.addAll(ocrLines) }
                    }
                    Log.i(TAG, "Frozen screenshot OCR blocks=${visionText.textBlocks.size} lines=${ocrLines.size}")
                }
                .addOnCompleteListener {
                    runCatching { textRecognizer.close() }
                    onSubtaskDone()
                }
        }.onFailure {
            runCatching { textRecognizer.close() }
            onSubtaskDone()
        }
    }

    private fun decodeQrWithZxing(bitmap: Bitmap): String? {
        return runCatching {
            val maxDim = 960
            val w = bitmap.width
            val h = bitmap.height
            val scale = if (w > maxDim || h > maxDim) maxDim.toFloat() / maxOf(w, h) else 1f
            val scaled = if (scale < 1f) {
                Bitmap.createScaledBitmap(bitmap, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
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
        // Wait for BOTH AssistStructure AND Screenshot (QR + OCR) so priority ranking is 100% accurate
        if (assistDone && screenshotDone) {
            scheduleDispatchToQuickAudit()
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

        val qrs = synchronized(qrPayloads) { ArrayList(qrPayloads) }
        val texts = synchronized(rawScreenTexts) { ArrayList(rawScreenTexts) }
        val ranked = AssistScreenScanner.combineAndRankScreenTargets(
            qrPayloads = qrs,
            screenTexts = texts,
            maxTargets = 6,
        )
        Log.i(TAG, "dispatchToQuickAudit qrs=${qrs.size} rawTexts=${texts.size} ranked=${ranked.size} top=${ranked.firstOrNull()?.take(24)}")

        mainHandler.post {
            scanView?.stopScanAnimation()
            scanView?.clearFrozenScreenshot()
        }

        // CRITICAL: EXTRA_AUTO_READ_CLIPBOARD = false so Hold Power NEVER hijacks screen scan with stale clipboard!
        val intent = Intent(context, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_ASSIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putStringArrayListExtra(QuickAuditActivity.EXTRA_ASSIST_CANDIDATES, ArrayList(ranked))
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, false)
        }
        runCatching { startAssistantActivity(intent) }.onFailure {
            runCatching { context.startActivity(intent) }
        }
        runCatching { hide() }
    }

    private fun clearTimers() {
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        pendingLaunchRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingLaunchRunnable = null
    }

    override fun onHide() {
        clearTimers()
        scanView?.stopScanAnimation()
        scanView?.clearFrozenScreenshot()
        super.onHide()
    }
}
