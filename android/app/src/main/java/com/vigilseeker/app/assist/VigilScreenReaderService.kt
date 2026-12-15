package com.vigilseeker.app.assist

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.util.SolanaInputParser
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicInteger

/**
 * On-demand cross-app Screen Radar service for VIGIL.
 * Does ZERO background scraping or event streaming: it only inspects visible UI text (and on
 * Android 11+, an on-demand screenshot for OCR & QR codes) at the exact moment the user says
 * "VIGIL" / "Hey VIGIL", holds Power / swipes corner, or taps the VIGIL Quick Settings tile.
 *
 * Works reliably across WhatsApp, Telegram, X, Discord, Chrome, Google Messages, and every Android
 * app on Android 8-16 without requiring manual text selection, copying, or replacing Gemini.
 */
class VigilScreenReaderService : AccessibilityService() {

    companion object {
        private const val TAG = "VigilScreenRadar"

        @Volatile
        private var activeRef: WeakReference<VigilScreenReaderService>? = null

        fun isConnected(): Boolean = activeRef?.get() != null

        fun isEnabled(context: Context): Boolean {
            if (isConnected()) return true
            val enabled = runCatching {
                Settings.Secure.getString(
                    context.contentResolver,
                    Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
                )
            }.getOrNull().orEmpty()
            val flat = ComponentName(context, VigilScreenReaderService::class.java).flattenToString()
            val shortFlat = ComponentName(context, VigilScreenReaderService::class.java).flattenToShortString()
            return enabled.contains(flat, ignoreCase = true) ||
                enabled.contains(shortFlat, ignoreCase = true)
        }

        /**
         * Synchronously extracts prioritized Solana CAs / .skr domains / links from all currently
         * visible non-VIGIL application windows (takes ~10-20ms).
         */
        fun extractVisibleTextTargetsNow(context: Context): List<String> {
            val svc = activeRef?.get() ?: return emptyList()
            return svc.collectVisibleTargets()
        }

        /**
         * Full on-demand screen scan triggered by hands-free "VIGIL" wake word, Quick Settings tile,
         * or Digital Assistant:
         * 1. Reads all visible chat / browser / app text via AccessibilityNodeInfo (fast 15ms path)
         * 2. If no crypto target is found in view text (e.g. photo, screenshot, meme, or QR code),
         *    captures a single Android 11+ Accessibility screenshot -> runs ML Kit OCR + QR Scanner
         * 3. Launches floating QuickAuditActivity with full-screen glowing scan wave + live audit card.
         */
        fun scanCurrentScreenAndFloatAudit(
            context: Context,
            triggerSource: String = "voice_wake",
        ): Boolean {
            val svc = activeRef?.get() ?: return false
            val textTargets = svc.collectVisibleTargets()
            Log.i(TAG, "scanCurrentScreen source=$triggerSource textTargets=${textTargets.size}")
            if (textTargets.isNotEmpty()) {
                svc.launchFloatingOverlay(textTargets, showScanSweep = true)
                return true
            }

            // No text CA found -> try Android 11+ screenshot OCR + QR scan for images/memes/QRs!
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                svc.captureScreenshotAndScanPixels()
                return true
            }

            svc.launchFloatingOverlay(emptyList(), showScanSweep = true)
            return true
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeRef = WeakReference(this)
        Log.i(TAG, "VigilScreenReaderService CONNECTED")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Intentionally NO-OP: VIGIL only reads the screen on explicit user trigger ("VIGIL" wake / scan).
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (activeRef?.get() === this) {
            activeRef = null
        }
        Log.i(TAG, "VigilScreenReaderService DESTROYED")
        super.onDestroy()
    }

    private fun collectVisibleTargets(): List<String> {
        val collected = ArrayList<String>(64)
        val visited = intArrayOf(0)
        val maxNodes = 900
        val ownPkg = packageName

        val winList = runCatching { windows }.getOrNull().orEmpty()
        for (win in winList) {
            val root = runCatching { win.root }.getOrNull() ?: continue
            val rootPkg = root.packageName?.toString().orEmpty()
            if (rootPkg == ownPkg || rootPkg == "com.android.systemui") {
                recycleCompat(root)
                continue
            }
            walkNodeTree(root, collected, visited, maxNodes)
            recycleCompat(root)
            if (visited[0] >= maxNodes) break
        }

        if (collected.isEmpty()) {
            val activeRoot = runCatching { rootInActiveWindow }.getOrNull()
            if (activeRoot != null) {
                val rootPkg = activeRoot.packageName?.toString().orEmpty()
                if (rootPkg != ownPkg) {
                    walkNodeTree(activeRoot, collected, visited, maxNodes)
                }
                recycleCompat(activeRoot)
            }
        }

        val targets = AssistScreenScanner.extractTargetsFromStrings(collected, maxTargets = 6)
        Log.d(TAG, "collectVisibleTargets nodes=${visited[0]} rawStrings=${collected.size} targets=${targets.size}")
        return targets
    }

    private fun walkNodeTree(
        node: AccessibilityNodeInfo,
        out: MutableList<String>,
        visited: IntArray,
        maxNodes: Int,
    ) {
        if (visited[0] >= maxNodes) return
        visited[0]++

        if (!node.isVisibleToUser) return

        node.text?.toString()?.trim()?.takeIf { it.length >= 4 }?.let { out += it }
        node.contentDescription?.toString()?.trim()?.takeIf { it.length >= 4 }?.let { out += it }

        val count = node.childCount
        for (i in 0 until count) {
            if (visited[0] >= maxNodes) return
            val child = runCatching { node.getChild(i) }.getOrNull() ?: continue
            walkNodeTree(child, out, visited, maxNodes)
            recycleCompat(child)
        }
    }

    @Suppress("DEPRECATION")
    private fun recycleCompat(node: AccessibilityNodeInfo) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            runCatching { node.recycle() }
        }
    }

    private fun captureScreenshotAndScanPixels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            launchFloatingOverlay(emptyList(), showScanSweep = true)
            return
        }
        runCatching {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                mainExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        val hwBuffer = screenshot.hardwareBuffer
                        val softBitmap = runCatching {
                            val hwBmp = Bitmap.wrapHardwareBuffer(hwBuffer, screenshot.colorSpace)
                            val copy = hwBmp?.copy(Bitmap.Config.ARGB_8888, false)
                            hwBmp?.recycle()
                            copy
                        }.getOrNull()
                        runCatching { hwBuffer.close() }

                        if (softBitmap == null) {
                            Log.w(TAG, "takeScreenshot copy failed")
                            launchFloatingOverlay(emptyList(), showScanSweep = true)
                            return
                        }
                        scanBitmapWithQrAndOcr(softBitmap)
                    }

                    override fun onFailure(errorCode: Int) {
                        Log.w(TAG, "takeScreenshot failed code=$errorCode")
                        launchFloatingOverlay(emptyList(), showScanSweep = true)
                    }
                },
            )
        }.onFailure { err ->
            Log.e(TAG, "takeScreenshot threw", err)
            launchFloatingOverlay(emptyList(), showScanSweep = true)
        }
    }

    private fun scanBitmapWithQrAndOcr(bitmap: Bitmap) {
        val found = LinkedHashSet<String>()
        val remaining = AtomicInteger(2)

        fun finishSubtask() {
            if (remaining.decrementAndGet() == 0) {
                runCatching { bitmap.recycle() }
                val targets = synchronized(found) { found.take(6) }
                Log.i(TAG, "Pixel OCR+QR scan complete targets=${targets.size}")
                launchFloatingOverlay(targets, showScanSweep = true)
            }
        }

        // Layer A: QR Barcode Scan
        val qrScanner = BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
        runCatching {
            qrScanner.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { barcodes ->
                    val qrRaw = barcodes.firstNotNullOfOrNull { bc ->
                        bc.rawValue?.trim()?.takeIf { s -> s.isNotEmpty() && SolanaInputParser.parse(s) != null }
                    }
                    if (!qrRaw.isNullOrBlank()) {
                        synchronized(found) { found.add(qrRaw) }
                    }
                }
                .addOnCompleteListener {
                    runCatching { qrScanner.close() }
                    finishSubtask()
                }
        }.onFailure {
            runCatching { qrScanner.close() }
            finishSubtask()
        }

        // Layer B: ML Kit Text Recognition OCR (reads wrapped CAs inside images, memes, WebViews!)
        val ocr = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        runCatching {
            ocr.process(InputImage.fromBitmap(bitmap, 0))
                .addOnSuccessListener { visionText ->
                    val lines = ArrayList<String>(32)
                    if (visionText.text.isNotBlank()) lines += visionText.text
                    for (block in visionText.textBlocks) {
                        if (block.text.isNotBlank()) lines += block.text
                        for (line in block.lines) {
                            if (line.text.isNotBlank()) lines += line.text
                        }
                    }
                    val extracted = AssistScreenScanner.extractTargetsFromStrings(lines)
                    if (extracted.isNotEmpty()) {
                        synchronized(found) { found.addAll(extracted) }
                    }
                }
                .addOnCompleteListener {
                    runCatching { ocr.close() }
                    finishSubtask()
                }
        }.onFailure {
            runCatching { ocr.close() }
            finishSubtask()
        }
    }

    private fun launchFloatingOverlay(targets: List<String>, showScanSweep: Boolean) {
        val intent = Intent(this, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_ASSIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, showScanSweep)
            putStringArrayListExtra(QuickAuditActivity.EXTRA_ASSIST_CANDIDATES, ArrayList(targets))
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, targets.isEmpty())
        }
        runCatching { startActivity(intent) }.onFailure { err ->
            Log.e(TAG, "Failed to launch QuickAuditActivity", err)
        }
    }
}
