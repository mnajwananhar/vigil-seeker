package com.vigilseeker.app.assist

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.util.SolanaInputParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicInteger

/**
 * Play-Protect-safe on-demand screen scanner backed by Android's standard MediaProjection API.
 * Uses ZERO BIND_ACCESSIBILITY_SERVICE (so sideloaded APKs are never blocked by Google Play Protect
 * Enhanced Fraud Protection).
 *
 * Keeps a single lightweight VirtualDisplay + ImageReader attached only while the user's Voice Radar
 * session is active (100% compliant with Android 14/15/16 single-VirtualDisplay MediaProjection rules),
 * performing ZERO background OCR until the user explicitly says "VIGIL" or triggers a scan.
 */
object VigilMediaScreenScanner {

    private const val TAG = "VigilMediaScan"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    @Volatile
    private var projection: MediaProjection? = null
    @Volatile
    private var virtualDisplay: VirtualDisplay? = null
    @Volatile
    private var imageReader: ImageReader? = null
    private var captureWidth = 0
    private var captureHeight = 0

    fun attachProjection(context: Context, resultCode: Int, data: Intent): Boolean {
        release()
        val mpm = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
            ?: return false
        val mp = runCatching { mpm.getMediaProjection(resultCode, data) }.onFailure { err ->
            Log.e(TAG, "getMediaProjection failed", err)
        }.getOrNull() ?: return false

        val dm = context.resources.displayMetrics
        // Cap width at 1080px for ultra-fast ML Kit OCR & QR decoding with crisp text clarity
        val scale = if (dm.widthPixels > 1080) 1080f / dm.widthPixels else 1f
        val w = (dm.widthPixels * scale).toInt().coerceAtLeast(360)
        val h = (dm.heightPixels * scale).toInt().coerceAtLeast(640)
        val density = dm.densityDpi

        val callback = object : MediaProjection.Callback() {
            override fun onStop() {
                Log.i(TAG, "MediaProjection stopped by system/user")
                release()
            }
        }

        return runCatching {
            // Android 14+ requires registerCallback BEFORE createVirtualDisplay
            mp.registerCallback(callback, mainHandler)
            val reader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
            val vd = mp.createVirtualDisplay(
                "VigilScreenRadar",
                w,
                h,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler,
            )
            projection = mp
            imageReader = reader
            virtualDisplay = vd
            captureWidth = w
            captureHeight = h
            _isReady.value = true
            Log.i(TAG, "MediaProjection screen radar attached (${w}x${h})")
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed to create VirtualDisplay", err)
            runCatching { mp.stop() }
            release()
        }.getOrDefault(false)
    }

    fun release() {
        _isReady.value = false
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        runCatching { imageReader?.close() }
        imageReader = null
        runCatching { projection?.stop() }
        projection = null
    }

    /**
     * Grabs one live frame from the active MediaProjection on demand, runs ML Kit OCR + QR
     * decoding in parallel, and launches QuickAuditActivity with full-screen glowing scan sweep.
     */
    fun scanActiveScreenAndFloatAudit(context: Context, triggerSource: String = "voice_wake"): Boolean {
        val reader = imageReader ?: return false
        if (!_isReady.value) return false

        val bitmap = grabSingleFrameBitmap(reader)
        if (bitmap == null) {
            Log.w(TAG, "No frame available yet on ImageReader; falling back to clipboard scan")
            launchFloatingOverlay(context, emptyList(), showScanSweep = true)
            return true
        }

        Log.i(TAG, "Captured live frame (${bitmap.width}x${bitmap.height}) source=$triggerSource -> running OCR + QR")
        scanBitmapAndLaunch(context.applicationContext, bitmap)
        return true
    }

    private fun grabSingleFrameBitmap(reader: ImageReader): Bitmap? {
        val image = runCatching { reader.acquireLatestImage() }.getOrNull() ?: return null
        return try {
            val plane = image.planes.firstOrNull() ?: return null
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * image.width
            val paddedW = image.width + rowPadding / pixelStride
            val fullBmp = Bitmap.createBitmap(paddedW, image.height, Bitmap.Config.ARGB_8888)
            fullBmp.copyPixelsFromBuffer(buffer)
            if (paddedW != image.width) {
                val cropped = Bitmap.createBitmap(fullBmp, 0, 0, image.width, image.height)
                fullBmp.recycle()
                cropped
            } else {
                fullBmp
            }
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to copy ImageReader frame", e)
            null
        } finally {
            runCatching { image.close() }
        }
    }

    private fun scanBitmapAndLaunch(appContext: Context, bitmap: Bitmap) {
        val found = LinkedHashSet<String>()
        val remaining = AtomicInteger(2)

        fun finishSubtask() {
            if (remaining.decrementAndGet() == 0) {
                runCatching { bitmap.recycle() }
                val targets = synchronized(found) { found.take(6) }
                Log.i(TAG, "MediaProjection OCR+QR complete targets=${targets.size}")
                launchFloatingOverlay(appContext, targets, showScanSweep = true)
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

        // Layer B: ML Kit Text Recognition OCR (reads wrapped 44-char CAs, links, memes, screenshots!)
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
                    Log.d(TAG, "OCR blocks=${visionText.textBlocks.size} extracted=${extracted.size}")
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

    private fun launchFloatingOverlay(context: Context, targets: List<String>, showScanSweep: Boolean) {
        val intent = Intent(context, QuickAuditActivity::class.java).apply {
            action = QuickAuditActivity.ACTION_VIGIL_ASSIST
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(QuickAuditActivity.EXTRA_ASSIST_MODE, true)
            putExtra(QuickAuditActivity.EXTRA_SHOW_SCAN_SWEEP, showScanSweep)
            putStringArrayListExtra(QuickAuditActivity.EXTRA_ASSIST_CANDIDATES, ArrayList(targets))
            putExtra(QuickAuditActivity.EXTRA_AUTO_READ_CLIPBOARD, targets.isEmpty())
        }
        runCatching { context.startActivity(intent) }.onFailure { err ->
            Log.e(TAG, "Failed to launch QuickAuditActivity", err)
        }
    }
}
