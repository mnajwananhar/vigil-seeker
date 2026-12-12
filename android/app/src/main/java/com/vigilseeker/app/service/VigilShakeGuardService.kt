package com.vigilseeker.app.service

import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.vigilseeker.app.MainActivity
import com.vigilseeker.app.QuickAuditActivity
import com.vigilseeker.app.R
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.ShakeDetector
import com.vigilseeker.app.util.SolanaInputParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Zero-clutter system-wide Shake-to-Audit service.
 * - Keeps 0 pixels on screen while idle (never blocks Telegram, X, WhatsApp, or Chrome).
 * - Automatically suspends the accelerometer whenever the screen turns off (0% sleep battery drain).
 * - On an intentional double wrist shake, opens QuickAuditActivity to legally read the clipboard
 *   and audit any copied Solana CA, DEX URL, or .skr domain right over the current app.
 * - Includes an automatic TYPE_APPLICATION_OVERLAY Warm Carbon fallback card for strict OEM ROMs
 *   (such as Xiaomi HyperOS) that silently block background Activity launches.
 */
class VigilShakeGuardService : Service() {

    companion object {
        private const val TAG = "VigilShake"
        private const val CHANNEL_ID = "vigil_shake_radar_v1"
        private const val NOTIF_ID = 4401
        private const val ACTION_START = "com.vigilseeker.app.action.SHAKE_START"
        private const val ACTION_ENSURE = "com.vigilseeker.app.action.SHAKE_ENSURE"
        private const val ACTION_STOP = "com.vigilseeker.app.action.SHAKE_STOP"
        private const val ACTION_AUDIT_NOW = "com.vigilseeker.app.action.SHAKE_AUDIT_NOW"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context): Boolean {
            val intent = Intent(context, VigilShakeGuardService::class.java).apply {
                action = ACTION_START
            }
            return runCatching {
                ContextCompat.startForegroundService(context, intent)
                true
            }.getOrDefault(false)
        }

        fun ensureListening(context: Context) {
            val intent = Intent(context, VigilShakeGuardService::class.java).apply {
                action = ACTION_ENSURE
            }
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, VigilShakeGuardService::class.java))
            }
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val apiClient = VigilApiClient()

    private lateinit var store: GuardAlertStore
    private lateinit var shakeDetector: ShakeDetector

    private var screenReceiverRegistered = false
    private var fallbackOverlayView: View? = null
    private var fallbackAuditJob: Job? = null
    private var pendingFallbackCheck: Runnable? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    shakeDetector.stop()
                    dismissFallbackOverlay()
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT,
                -> {
                    // Always re-arm sensor immediately when the screen wakes (even if biometric unlock
                    // takes another 200ms). Lockscreen shakes are safely ignored in onDoubleShakeDetected().
                    if (isScreenInteractive()) {
                        shakeDetector.start()
                    }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = GuardAlertStore(this)
        shakeDetector = ShakeDetector(this) {
            mainHandler.post { onDoubleShakeDetected() }
        }
        registerScreenReceiver()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureSilentChannel()
        startForegroundCompat(buildSilentNotification())

        when (intent?.action) {
            ACTION_STOP -> {
                store.saveShakeAuditEnabled(false)
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_AUDIT_NOW -> {
                mainHandler.post { triggerClipboardAudit(fromShake = false) }
            }
        }

        _isRunning.value = true
        if (isScreenInteractive()) {
            shakeDetector.start()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        _isRunning.value = false
        pendingFallbackCheck?.let { mainHandler.removeCallbacks(it) }
        pendingFallbackCheck = null
        dismissFallbackOverlay()
        shakeDetector.stop()
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            filter,
            ContextCompat.RECEIVER_EXPORTED,
        )
        screenReceiverRegistered = true
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        return pm?.isInteractive ?: true
    }

    private fun isDeviceInteractiveAndUnlocked(): Boolean {
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val locked = km?.isKeyguardLocked ?: false
        return isScreenInteractive() && !locked
    }

    private fun onDoubleShakeDetected() {
        if (!isDeviceInteractiveAndUnlocked()) {
            Log.d(TAG, "Ignoring shake while screen is off or locked")
            return
        }
        triggerClipboardAudit(fromShake = true)
    }

    private fun triggerClipboardAudit(fromShake: Boolean) {
        if (fromShake) {
            HapticEngine.pulseConfirm(this)
        }
        dismissFallbackOverlay()
        pendingFallbackCheck?.let { mainHandler.removeCallbacks(it) }

        // Instant zero-latency path: when Display-over-other-apps is granted, draw the focusable
        // Warm Carbon TYPE_APPLICATION_OVERLAY card immediately (<20ms). This completely bypasses
        // Xiaomi HyperOS / Android 14+ background activity start (BAL) blocks in Telegram, X, and Chrome!
        if (Settings.canDrawOverlays(this)) {
            Log.d(TAG, "Opening instant Warm Carbon overlay (fromShake=$fromShake)")
            showNativeWarmCarbonOverlay()
            return
        }

        val triggerAtMs = SystemClock.elapsedRealtime()
        val overlayIntent = Intent(this, QuickAuditActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(QuickAuditActivity.EXTRA_FROM_CLIPBOARD, true)
            putExtra(QuickAuditActivity.EXTRA_TRIGGER_TS, triggerAtMs)
        }

        val startedOk = runCatching {
            startActivity(overlayIntent)
            true
        }.getOrDefault(false)

        val checkRunnable = Runnable {
            pendingFallbackCheck = null
            val activityReachedForeground = QuickAuditActivity.lastResumedElapsedMs >= triggerAtMs
            if (!startedOk || !activityReachedForeground) {
                NotificationHelper.sendGuardNotification(
                    context = this,
                    id = 4409,
                    title = "VIGIL Ready to Audit",
                    body = "Tap to audit the Solana address on your clipboard.",
                )
            }
        }
        pendingFallbackCheck = checkRunnable
        mainHandler.postDelayed(checkRunnable, 420L)
    }

    // ---- Xiaomi HyperOS / Strict OEM Rescue: Focusable Warm Carbon TYPE_APPLICATION_OVERLAY ----

    private fun showNativeWarmCarbonOverlay() {
        dismissFallbackOverlay()
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return

        val carbonCanvas = Color.parseColor("#0B0A09")
        val surfaceLow = Color.parseColor("#141311")
        val surfaceMid = Color.parseColor("#1C1A18")
        val vermilion = Color.parseColor("#FF6A2B")
        val onVermilion = Color.parseColor("#140802")
        val inkPrimary = Color.parseColor("#F4EFEA")
        val inkSecondary = Color.parseColor("#A9A29B")
        val inkMuted = Color.parseColor("#78716A")
        val hairline = Color.parseColor("#2A2724")

        val container = object : FrameLayout(this) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismissFallbackOverlay()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.action == MotionEvent.ACTION_OUTSIDE) {
                    dismissFallbackOverlay()
                    return true
                }
                return super.onTouchEvent(event)
            }
        }.apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedRect(carbonCanvas, dp(24).toFloat(), dp(1), hairline)
            setPadding(dp(18), dp(12), dp(18), dp(18))
            elevation = dp(16).toFloat()
        }

        // Top drag handle
        val handle = View(this).apply {
            background = roundedRect(hairline, dp(4).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                bottomMargin = dp(12)
            }
        }
        card.addView(handle)

        // Header row: Title + Verdict + Close button
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }

        val headerLeft = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val titleText = TextView(this).apply {
            text = "VIGIL Quick Audit"
            setTextColor(inkPrimary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setTypeface(Typeface.DEFAULT_BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }

        val verdictText = TextView(this).apply {
            text = ""
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setTypeface(Typeface.DEFAULT_BOLD)
            setPadding(dp(8), 0, 0, 0)
            visibility = View.GONE
        }

        titleRow.addView(titleText)
        titleRow.addView(verdictText)

        val subtitleText = TextView(this).apply {
            text = "Reading copied Solana address..."
            setTextColor(inkSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(0, dp(3), 0, 0)
        }

        headerLeft.addView(titleRow)
        headerLeft.addView(subtitleText)

        val closeBtn = TextView(this).apply {
            text = "✕"
            gravity = Gravity.CENTER
            setTextColor(inkSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            background = roundedRect(surfaceMid, dp(18).toFloat())
            layoutParams = LinearLayout.LayoutParams(dp(34), dp(34)).apply {
                marginStart = dp(10)
            }
            setOnClickListener { dismissFallbackOverlay() }
        }

        headerRow.addView(headerLeft)
        headerRow.addView(closeBtn)
        card.addView(headerRow)

        // Dynamic body container (exit simulation & key checks)
        val bodyContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(12)
            }
        }
        card.addView(bodyContainer)

        // Action bar
        val actionsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(14)
            }
            visibility = View.GONE
        }
        card.addView(actionsRow)

        // CoinGecko attribution footer
        val footerText = TextView(this).apply {
            text = "Data by CoinGecko and Jupiter"
            setTextColor(inkMuted)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(10)
            }
        }
        card.addView(footerText)

        container.addView(
            card,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_DIM_BEHIND or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM
            dimAmount = 0.54f
        }

        val added = runCatching {
            wm.addView(container, params)
            true
        }.getOrElse { err ->
            Log.e(TAG, "addView TYPE_APPLICATION_OVERLAY failed", err)
            false
        }
        if (!added) return

        fallbackOverlayView = container
        container.requestFocus()

        // Read clipboard legally once this overlay window receives Android OS focus
        var clipboardHandled = false
        fun readAndAudit(attempt: Int) {
            if (clipboardHandled || fallbackOverlayView !== container) return
            val clip = readClipboardSafely()
            if (clip.isNullOrBlank() && attempt < 2) {
                mainHandler.postDelayed({ readAndAudit(attempt + 1) }, if (attempt == 0) 140L else 220L)
                return
            }
            clipboardHandled = true
            populateFallbackOverlay(
                rawClipboard = clip.orEmpty(),
                titleText = titleText,
                verdictText = verdictText,
                subtitleText = subtitleText,
                bodyContainer = bodyContainer,
                actionsRow = actionsRow,
                vermilion = vermilion,
                onVermilion = onVermilion,
                surfaceLow = surfaceLow,
                surfaceMid = surfaceMid,
                inkPrimary = inkPrimary,
                inkSecondary = inkSecondary,
            )
        }

        container.viewTreeObserver.addOnWindowFocusChangeListener(
            object : ViewTreeObserver.OnWindowFocusChangeListener {
                override fun onWindowFocusChanged(hasFocus: Boolean) {
                    if (hasFocus) {
                        container.viewTreeObserver.removeOnWindowFocusChangeListener(this)
                        readAndAudit(0)
                    }
                }
            },
        )
        // Safety net if focus listener fired before attach
        mainHandler.postDelayed({
            if (!clipboardHandled && fallbackOverlayView === container) {
                readAndAudit(0)
            }
        }, 280L)
    }

    private fun populateFallbackOverlay(
        rawClipboard: String,
        titleText: TextView,
        verdictText: TextView,
        subtitleText: TextView,
        bodyContainer: LinearLayout,
        actionsRow: LinearLayout,
        vermilion: Int,
        onVermilion: Int,
        surfaceLow: Int,
        surfaceMid: Int,
        inkPrimary: Int,
        inkSecondary: Int,
    ) {
        val parsed = SolanaInputParser.parse(rawClipboard)
        when (parsed) {
            is ParsedSolanaTarget.SkrDomain -> {
                titleText.text = parsed.domain
                subtitleText.text = "Seeker domain detected on clipboard"
                actionsRow.visibility = View.VISIBLE
                actionsRow.removeAllViews()
                actionsRow.addView(
                    buildActionButton("Inspect wallet", vermilion, onVermilion, 1.2f) {
                        launchMainDeepLink(openWallet = parsed.domain)
                    },
                )
                actionsRow.addView(spaceView(dp(8)))
                actionsRow.addView(
                    buildActionButton("Close", surfaceMid, inkPrimary, 0.8f) {
                        dismissFallbackOverlay()
                    },
                )
                return
            }
            null -> {
                titleText.text = "No Solana CA copied"
                subtitleText.text = "Copy any token CA or DEX link in Telegram, X, or Chrome, then tap Paste or shake."
                actionsRow.visibility = View.VISIBLE
                actionsRow.removeAllViews()
                actionsRow.addView(
                    buildActionButton("Paste & check", vermilion, onVermilion, 1.15f) {
                        val retryClip = readClipboardSafely().orEmpty()
                        if (retryClip.isNotBlank() && SolanaInputParser.parse(retryClip) != null) {
                            populateFallbackOverlay(
                                rawClipboard = retryClip,
                                titleText = titleText,
                                verdictText = verdictText,
                                subtitleText = subtitleText,
                                bodyContainer = bodyContainer,
                                actionsRow = actionsRow,
                                vermilion = vermilion,
                                onVermilion = onVermilion,
                                surfaceLow = surfaceLow,
                                surfaceMid = surfaceMid,
                                inkPrimary = inkPrimary,
                                inkSecondary = inkSecondary,
                            )
                        } else {
                            subtitleText.text = "Clipboard still has no Solana address. Copy a token CA first."
                        }
                    },
                )
                actionsRow.addView(spaceView(dp(8)))
                actionsRow.addView(
                    buildActionButton("Scan", surfaceMid, inkPrimary, 0.7f) {
                        launchMainDeepLink(openTab = "SCAN")
                    },
                )
                actionsRow.addView(spaceView(dp(8)))
                actionsRow.addView(
                    buildActionButton("Close", surfaceMid, inkPrimary, 0.65f) {
                        dismissFallbackOverlay()
                    },
                )
                return
            }
            is ParsedSolanaTarget.Address,
            is ParsedSolanaTarget.SolanaPayUri,
            -> {
                val targetMint = when (parsed) {
                    is ParsedSolanaTarget.Address -> parsed.base58
                    is ParsedSolanaTarget.SolanaPayUri -> parsed.splToken ?: parsed.recipient
                    else -> return
                }
                titleText.text = PriceFormatter.shortAddress(targetMint, 6, 4)
                subtitleText.text = "Auditing on CoinGecko and Jupiter..."

                fallbackAuditJob?.cancel()
                fallbackAuditJob = serviceScope.launch {
                    val result = withContext(Dispatchers.IO) {
                        runCatching {
                            apiClient.auditToken(store.loadProxyUrl(), targetMint, ChartTimeframe.H24)
                        }
                    }
                    result.onSuccess { audit ->
                        HapticEngine.pulseForRisk(this@VigilShakeGuardService, audit.riskLevel)
                        renderFallbackAuditResult(
                            audit = audit,
                            titleText = titleText,
                            verdictText = verdictText,
                            subtitleText = subtitleText,
                            bodyContainer = bodyContainer,
                            actionsRow = actionsRow,
                            vermilion = vermilion,
                            onVermilion = onVermilion,
                            surfaceLow = surfaceLow,
                            surfaceMid = surfaceMid,
                            inkPrimary = inkPrimary,
                            inkSecondary = inkSecondary,
                        )
                    }.onFailure { err ->
                        val isNotPool = err.message.orEmpty().contains("404")
                        titleText.text = PriceFormatter.shortAddress(targetMint, 6, 4)
                        subtitleText.text = if (isNotPool) {
                            "Not an active token pool. Check it as a Solana wallet instead?"
                        } else {
                            "Could not reach VIGIL right now."
                        }
                        actionsRow.visibility = View.VISIBLE
                        actionsRow.removeAllViews()
                        if (isNotPool) {
                            actionsRow.addView(
                                buildActionButton("Check as wallet", vermilion, onVermilion, 1.2f) {
                                    launchMainDeepLink(openWallet = targetMint)
                                },
                            )
                            actionsRow.addView(spaceView(dp(8)))
                        }
                        actionsRow.addView(
                            buildActionButton("Close", surfaceMid, inkPrimary, 0.8f) {
                                dismissFallbackOverlay()
                            },
                        )
                    }
                }
            }
        }
    }

    private fun renderFallbackAuditResult(
        audit: TokenAuditResult,
        titleText: TextView,
        verdictText: TextView,
        subtitleText: TextView,
        bodyContainer: LinearLayout,
        actionsRow: LinearLayout,
        vermilion: Int,
        onVermilion: Int,
        surfaceLow: Int,
        surfaceMid: Int,
        inkPrimary: Int,
        inkSecondary: Int,
    ) {
        val safeColor = Color.parseColor("#3AD29F")
        val cautionColor = Color.parseColor("#F5B841")
        val dangerColor = Color.parseColor("#FF4D5E")
        val safeBg = Color.parseColor("#13261F")
        val cautionBg = Color.parseColor("#282012")
        val dangerBg = Color.parseColor("#2A1317")

        val isHoneypot = audit.roundTripSim?.honeypotSuspected == true ||
            audit.roundTripSim?.verdict == "HONEYPOT" ||
            audit.security?.isHoneypot?.equals("yes", ignoreCase = true) == true

        val (verdictLabel, verdictColor) = when {
            isHoneypot -> "Honeypot" to dangerColor
            audit.riskLevel == RiskLevel.LOW -> "Clear" to safeColor
            audit.riskLevel == RiskLevel.MODERATE -> "Caution" to cautionColor
            else -> "Risky" to dangerColor
        }

        titleText.text = audit.symbol
        verdictText.text = verdictLabel
        verdictText.setTextColor(verdictColor)
        verdictText.visibility = View.VISIBLE

        subtitleText.text =
            "${PriceFormatter.formatUsdPrice(audit.priceUsd)}   ${PriceFormatter.formatSignedPct(audit.priceChange24h)}   Liq ${PriceFormatter.formatCompactUsd(audit.totalLiquidityUsd)}"

        bodyContainer.removeAllViews()

        audit.roundTripSim?.let { sim ->
            val bg = when (sim.verdict) {
                "CLEAN" -> safeBg
                "ELEVATED_COST" -> cautionBg
                "HIGH_EXIT_LOSS", "HONEYPOT" -> dangerBg
                else -> surfaceLow
            }
            val rightColor = when (sim.verdict) {
                "CLEAN" -> safeColor
                "ELEVATED_COST" -> cautionColor
                "HIGH_EXIT_LOSS", "HONEYPOT" -> dangerColor
                else -> inkSecondary
            }
            val cleanSummary = sim.summary
                .replace(Regex("\\s*\\([^)]*round-trip cost\\)\\.?"), "")
                .trim()
                .ifBlank { if (sim.canSell) "Exit route verified" else "Sell route blocked" }
            val lossLabel = sim.roundTripLossPct?.let {
                "${String.format(Locale.US, "%.2f", it)}% loss"
            } ?: if (sim.canSell) "OK" else "Blocked"

            bodyContainer.addView(
                buildTintedRow(
                    title = "Exit simulation (0.1 SOL)",
                    detail = cleanSummary,
                    trailing = lossLabel,
                    bgColor = bg,
                    trailingColor = rightColor,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                ),
            )
        }

        val checks = audit.securityChecks
            .filterNot { it.id.equals("route", ignoreCase = true) || it.title.contains("route", ignoreCase = true) }
            .take(2)
        checks.forEach { chk ->
            val bg = when (chk.status.name) {
                "PASS" -> safeBg
                "WARN" -> cautionBg
                "FAIL" -> dangerBg
                else -> surfaceLow
            }
            bodyContainer.addView(
                buildTintedRow(
                    title = chk.title,
                    detail = chk.detail,
                    trailing = null,
                    bgColor = bg,
                    trailingColor = inkSecondary,
                    inkPrimary = inkPrimary,
                    inkSecondary = inkSecondary,
                ),
            )
        }

        actionsRow.visibility = View.VISIBLE
        actionsRow.removeAllViews()
        if (isHoneypot) {
            actionsRow.addView(
                buildActionButton("Block & close", dangerColor, Color.WHITE, 1.2f) {
                    dismissFallbackOverlay()
                },
            )
            actionsRow.addView(spaceView(dp(8)))
            actionsRow.addView(
                buildActionButton("Open details", surfaceMid, inkPrimary, 0.9f) {
                    launchMainDeepLink(openMint = audit.tokenAddress)
                },
            )
        } else {
            actionsRow.addView(
                buildActionButton("Quick buy 0.1 SOL", vermilion, onVermilion, 1.25f) {
                    launchMainDeepLink(openSwapMint = audit.tokenAddress)
                },
            )
            actionsRow.addView(spaceView(dp(8)))
            actionsRow.addView(
                buildActionButton("Open", surfaceMid, inkPrimary, 0.75f) {
                    launchMainDeepLink(openMint = audit.tokenAddress)
                },
            )
        }
    }

    private fun buildTintedRow(
        title: String,
        detail: String,
        trailing: String?,
        bgColor: Int,
        trailingColor: Int,
        inkPrimary: Int,
        inkSecondary: Int,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedRect(bgColor, dp(12).toFloat())
            setPadding(dp(12), dp(9), dp(12), dp(9))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                bottomMargin = dp(7)
            }
        }
        val left = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        left.addView(
            TextView(this).apply {
                text = title
                setTextColor(inkPrimary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setTypeface(Typeface.DEFAULT_BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            },
        )
        left.addView(
            TextView(this).apply {
                text = detail
                setTextColor(inkSecondary)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            },
        )
        row.addView(left)
        if (!trailing.isNullOrBlank()) {
            row.addView(
                TextView(this).apply {
                    text = trailing
                    setTextColor(trailingColor)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTypeface(Typeface.DEFAULT_BOLD)
                    setPadding(dp(10), 0, 0, 0)
                },
            )
        }
        return row
    }

    private fun buildActionButton(
        label: String,
        bgColor: Int,
        textColor: Int,
        weight: Float,
        onClick: () -> Unit,
    ): TextView = TextView(this).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(textColor)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
        setTypeface(Typeface.DEFAULT_BOLD)
        background = roundedRect(bgColor, dp(14).toFloat())
        layoutParams = LinearLayout.LayoutParams(0, dp(46), weight)
        setOnClickListener {
            HapticEngine.pulseTick(this@VigilShakeGuardService)
            onClick()
        }
    }

    private fun spaceView(widthPx: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(widthPx, 1)
    }

    private fun roundedRect(
        fillColor: Int,
        radiusPx: Float,
        strokePx: Int = 0,
        strokeColor: Int = Color.TRANSPARENT,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fillColor)
        cornerRadius = radiusPx
        if (strokePx > 0) setStroke(strokePx, strokeColor)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun launchMainDeepLink(
        openTab: String? = null,
        openMint: String? = null,
        openSwapMint: String? = null,
        openWallet: String? = null,
    ) {
        dismissFallbackOverlay()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            openTab?.let { putExtra(NotificationHelper.EXTRA_OPEN_TAB, it) }
            openMint?.let { putExtra(NotificationHelper.EXTRA_OPEN_MINT, it) }
            openSwapMint?.let { putExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT, it) }
            openWallet?.let { putExtra(NotificationHelper.EXTRA_OPEN_WALLET, it) }
        }
        val pi = PendingIntent.getActivity(
            this,
            (SystemClock.elapsedRealtime() and 0x7FFF).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val opts = ActivityOptions.makeBasic()
                    .setPendingIntentBackgroundActivityStartMode(
                        ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
                    )
                pi.send(this, 0, null, null, null, null, opts.toBundle())
            } else {
                pi.send()
            }
        }.onFailure {
            runCatching { startActivity(intent) }
        }
    }

    private fun readClipboardSafely(): String? = runCatching {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        cm?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
    }.getOrNull()

    private fun dismissFallbackOverlay() {
        fallbackAuditJob?.cancel()
        fallbackAuditJob = null
        val view = fallbackOverlayView ?: return
        fallbackOverlayView = null
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        runCatching { wm?.removeViewImmediate(view) }
    }

    private fun ensureSilentChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "VIGIL Shake to Audit",
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = "Keeps Shake to Audit active so you can check copied Solana addresses from any app."
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        mgr?.createNotificationChannel(channel)
    }

    private fun buildSilentNotification(): Notification {
        val auditIntent = Intent(this, QuickAuditActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(QuickAuditActivity.EXTRA_FROM_CLIPBOARD, true)
        }
        val auditPi = PendingIntent.getActivity(
            this,
            4402,
            auditIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, VigilShakeGuardService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPi = PendingIntent.getService(
            this,
            4403,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notif_vigil)
            .setColor(0xFFFF6A2B.toInt())
            .setContentTitle("VIGIL Shake to Audit active")
            .setContentText("Copy any Solana CA in any app, then shake phone to check")
            .setContentIntent(auditPi)
            .addAction(0, "Audit now", auditPi)
            .addAction(0, "Turn off", stopPi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }
}
