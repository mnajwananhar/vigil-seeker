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
import androidx.annotation.RequiresApi
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.util.SolanaInputParser
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Android OS Digital Assistant service for VIGIL.
 * Triggered EITHER by:
 * 1. Hands-free offline wake word "VIGIL" / "Hey VIGIL" (via VigilVoiceWakeService -> triggerFullScreenScan)
 * 2. Holding Power 2s / swiping bottom corner over ANY app (WhatsApp, Telegram, X, Discord, Chrome, Messages)
 *
 * Renders an immediate full-screen glowing scanner sweep over the foreground app while scanning
 * 3 layers simultaneously:
 * - Layer 1: Android AssistStructure view hierarchy text across all visible windows
 * - Layer 2: ML Kit on-device OCR on the live screen screenshot (reads wrapped CAs, images, memes, WebViews)
 * - Layer 3: ML Kit QR barcode scanner on the live screen screenshot (reads Solana Pay & wallet QRs)
 * Then floats the live VIGIL safety audit card directly over the current app with zero copying or highlighting.
 */
class VigilVoiceInteractionService : VoiceInteractionService() {

    companion object {
        private const val TAG = "VigilAssist"
        const val EXTRA_TRIGGER_SOURCE = "vigil_trigger_source"

        @Volatile
        private var activeServiceRef: WeakReference<VigilVoiceInteractionService>? = null

        fun isServiceReady(): Boolean = activeServiceRef?.get() != null

        /**
         * Requests Android OS to launch VIGIL's full-screen Assist session with BOTH AssistStructure
         * text AND live Screenshot Bitmap over whatever app is currently on screen.
         * Falls back to QuickAuditActivity auto-clipboard if VIGIL isn't yet the active Digital Assistant.
         */
        fun triggerFullScreenScan(
            context: Context,
            triggerSource: String = "manual",
        ): Boolean {
            // Primary unstoppable path (Android 8-16): on-demand Accessibility screen + screenshot OCR/QR scan.
            // Never blocked by Android 16's "VIS self trigger not allowed" restriction!
            if (VigilScreenReaderService.scanCurrentScreenAndFloatAudit(context, triggerSource)) {
                return true
            }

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

            // Fallback when neither Screen Reader nor Digital Assistant is enabled yet
            Log.w(TAG, "No active screen reader/assistant; launching QuickAuditActivity clipboard fallback")
            val fallbackIntent = Intent(context, QuickAuditActivity::class.java).apply {
                action = QuickAuditActivity.ACTION_VIGIL_TILE
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
                putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, true)
                putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, true)
            }
            runCatching { context.startActivity(fallbackIntent) }
            return false
        }
    }

    override fun onReady() {
        super.onReady()
        activeServiceRef = WeakReference(this)
        // Ensure VIGIL itself never disables assist structure or screenshot delivery
        runCatching { setDisabledShowContext(0) }
        Log.i(TAG, "VigilVoiceInteractionService READY (disabledShowContext=0)")
        // Resume hands-free wake service if user enabled it
        VigilVoiceWakeService.syncWithPreference(this)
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
        private const val MIN_SCAN_SWEEP_MS = 650L
        private const val MAX_SCAN_TIMEOUT_MS = 2800L
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val launched = AtomicBoolean(false)
    private var sessionStartedAtMs = 0L
    private var assistDone = false
    private var screenshotDone = false
    private val foundTargets = LinkedHashSet<String>()
    private var pendingLaunchRunnable: Runnable? = null
    private var timeoutRunnable: Runnable? = null
    private var scanView: VigilFullScreenScanView? = null

    override fun onCreateContentView(): View {
        return VigilFullScreenScanView(context).also { scanView = it }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        val triggerSource = args?.getString(VigilVoiceInteractionService.EXTRA_TRIGGER_SOURCE) ?: "system_assist"
        Log.i(TAG, "onShow source=$triggerSource showFlags=0x${showFlags.toString(16)}")

        clearTimers()
        launched.set(false)
        sessionStartedAtMs = SystemClock.elapsedRealtime()
        // Always wait for BOTH onHandleAssist AND onHandleScreenshot (OCR + QR) up to MAX_SCAN_TIMEOUT_MS.
        // Note: onShow()'s showFlags contains SHOW_SOURCE_* (not SHOW_WITH_ASSIST / SHOW_WITH_SCREENSHOT).
        assistDone = false
        screenshotDone = false
        synchronized(foundTargets) { foundTargets.clear() }

        scanView?.setStatusLabel("VIGIL scanning screen...")
        scanView?.startScanAnimation()

        // Immediately augment with VigilScreenReaderService if enabled (bypasses Android 16 structureNull)
        val fromAccessibility = runCatching {
            VigilScreenReaderService.extractVisibleTextTargetsNow(context)
        }.getOrDefault(emptyList())
        if (fromAccessibility.isNotEmpty()) {
            Log.i(TAG, "onShow instant ScreenReader targets=${fromAccessibility.size}")
            synchronized(foundTargets) { foundTargets.addAll(fromAccessibility) }
            scanView?.setStatusLabel("Found on screen, auditing...")
            scheduleDispatchToQuickAudit()
            return
        }

        // Hard safety timeout so overlay never stalls if an app sets FLAG_SECURE or OS disables context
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
        val rawExtras = mutableListOf<String>()
        content?.webUri?.toString()?.takeIf { it.isNotBlank() }?.let { rawExtras += it }
        content?.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                clip.getItemAt(i)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }?.let { rawExtras += it }
            }
        }

        val fromStructure = runCatching {
            AssistScreenScanner.extractTargetsFromStructure(structure)
        }.getOrDefault(emptyList())
        val fromExtras = runCatching {
            if (rawExtras.isEmpty()) emptyList() else AssistScreenScanner.extractTargetsFromStrings(rawExtras)
        }.getOrDefault(emptyList())

        val combined = LinkedHashSet<String>().apply {
            addAll(fromStructure)
            addAll(fromExtras)
        }
        Log.d(
            TAG,
            "onHandleAssist win=$windowIndex/$windowCount structureNull=${structure == null} windows=${structure?.windowNodeCount ?: 0} extracted=${combined.size}",
        )

        if (combined.isNotEmpty()) {
            synchronized(foundTargets) { foundTargets.addAll(combined) }
            mainHandler.post { scanView?.setStatusLabel("Found on screen, auditing...") }
        }
        if (windowCount <= 1 || windowIndex >= windowCount - 1) {
            assistDone = true
        }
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

        Log.i(TAG, "onHandleScreenshot bitmap=${screenshot.width}x${screenshot.height} config=${screenshot.config}")
        // Convert HARDWARE bitmap to ARGB_8888 so ML Kit QR + OCR never throw on Android 10-16
        val copiedSoft = runCatching {
            if (screenshot.config == Bitmap.Config.HARDWARE) {
                screenshot.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                null
            }
        }.getOrNull()
        val scanBitmap = copiedSoft ?: screenshot

        val remainingTasks = AtomicInteger(2)
        fun onSubtaskDone() {
            if (remainingTasks.decrementAndGet() == 0) {
                runCatching { copiedSoft?.recycle() }
                screenshotDone = true
                checkReadyToDispatch()
            }
        }

        // Layer 2: On-screen QR code scan
        val qrScanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
        runCatching {
            val qrImage = InputImage.fromBitmap(scanBitmap, 0)
            qrScanner.process(qrImage)
                .addOnSuccessListener { barcodes ->
                    val qrRaw = barcodes.firstNotNullOfOrNull { bc ->
                        bc.rawValue?.trim()?.takeIf { s -> s.isNotEmpty() && SolanaInputParser.parse(s) != null }
                    }
                    if (!qrRaw.isNullOrBlank()) {
                        Log.i(TAG, "Screenshot QR decoded target!")
                        synchronized(foundTargets) { foundTargets.add(qrRaw) }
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

        // Layer 3: On-screen ML Kit Text Recognition (OCR) - reads wrapped CAs, screenshots, memes, WebViews!
        val textRecognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        runCatching {
            val ocrImage = InputImage.fromBitmap(scanBitmap, 0)
            textRecognizer.process(ocrImage)
                .addOnSuccessListener { visionText ->
                    val ocrLines = ArrayList<String>(32)
                    if (visionText.text.isNotBlank()) {
                        ocrLines += visionText.text
                    }
                    for (block in visionText.textBlocks) {
                        if (block.text.isNotBlank()) ocrLines += block.text
                        for (line in block.lines) {
                            if (line.text.isNotBlank()) ocrLines += line.text
                        }
                    }
                    val extracted = AssistScreenScanner.extractTargetsFromStrings(ocrLines)
                    Log.i(TAG, "Screenshot OCR blocks=${visionText.textBlocks.size} extracted=${extracted.size}")
                    if (extracted.isNotEmpty()) {
                        synchronized(foundTargets) { foundTargets.addAll(extracted) }
                        mainHandler.post { scanView?.setStatusLabel("Found on screen, auditing...") }
                    }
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

    private fun checkReadyToDispatch() {
        val hasTarget = synchronized(foundTargets) { foundTargets.isNotEmpty() }
        // Fast path: as soon as ANY layer (AssistStructure, OCR, or QR) found a target, finish sweep & open!
        // Empty path: wait until BOTH AssistStructure AND Screenshot (OCR+QR) have completed!
        if (hasTarget || (assistDone && screenshotDone)) {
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
        mainHandler.post { scanView?.stopScanAnimation() }

        val candidates = synchronized(foundTargets) { ArrayList(foundTargets.take(6)) }
        Log.i(TAG, "dispatchToQuickAudit count=${candidates.size} fallbackClipboard=${candidates.isEmpty()}")
        val intent = Intent(context, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_ASSIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putStringArrayListExtra(QuickAuditActivity.EXTRA_ASSIST_CANDIDATES, candidates)
            // If nothing Solana-related was visible on screen, check clipboard automatically on focus
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, candidates.isEmpty())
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
        super.onHide()
    }
}
