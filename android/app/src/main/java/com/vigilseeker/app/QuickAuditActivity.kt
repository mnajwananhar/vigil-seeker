package com.vigilseeker.app

import android.Manifest
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.core.content.ContextCompat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.vigilseeker.app.assist.AssistScreenScanner
import com.vigilseeker.app.assist.VigilFullScreenScanView
import com.vigilseeker.app.assist.VigilScreenReaderService
import com.vigilseeker.app.assist.VigilVoiceInteractionService
import com.vigilseeker.app.assist.VoiceCommandIntent
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.vigilseeker.app.data.ChartTimeframe
import com.vigilseeker.app.data.DomainTrustStatus
import com.vigilseeker.app.data.GuardAlertStore
import com.vigilseeker.app.data.LinkInspectionReport
import com.vigilseeker.app.data.RiskLevel
import com.vigilseeker.app.data.SecurityCheckItem
import com.vigilseeker.app.data.SecurityCheckStatus
import com.vigilseeker.app.data.TokenAuditResult
import com.vigilseeker.app.data.VigilApiClient
import com.vigilseeker.app.data.WalletXrayResult
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilSafetySealImage
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilTheme
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.NotificationHelper
import com.vigilseeker.app.util.ParsedSolanaTarget
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaInputParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Android OS-Exclusive Cross-App Safety Overlay ("VIGIL Quick Audit").
 * Triggered from ANY app (Telegram, X, WhatsApp, Discord, Chrome) via native Android
 * Share Sheet ("Check with VIGIL") or text selection ("Check with VIGIL").
 * - Stage 1 (Shazam): Translucent Warm Carbon resolving pill.
 * - Stage 2 (<= 62% viewport): Compact dark bottom sheet with bespoke CNC metallic Safety Seal,
 *   Jupiter Round-Trip Exit simulation, borderless diff-tinted checks, and sticky Quick buy | Open | Alert bar.
 */
class QuickAuditActivity : ComponentActivity() {

    companion object {
        const val EXTRA_DEMO_TEXT = "vigil_extra_demo_text"
        const val ACTION_VIGIL_ASSIST = "com.vigilseeker.app.ACTION_VIGIL_ASSIST"
        const val ACTION_VIGIL_TILE = "com.vigilseeker.app.ACTION_VIGIL_TILE"
        const val EXTRA_ASSIST_MODE = "vigil_extra_assist_mode"
        const val EXTRA_SHOW_SCAN_SWEEP = "vigil_extra_show_scan_sweep"
        const val EXTRA_ASSIST_CANDIDATES = "vigil_extra_assist_candidates"
        const val EXTRA_AUTO_READ_CLIPBOARD = "vigil_extra_auto_read_clipboard"
    }

    private val activeRawTextState = mutableStateOf("")
    private val activeSharedImageUriState = mutableStateOf<Uri?>(null)
    private val assistModeState = mutableStateOf(false)
    private val showScanSweepState = mutableStateOf(false)
    private val assistCandidatesState = mutableStateOf<List<String>>(emptyList())
    private val requestNonceState = mutableStateOf(0L)
    private val isVoiceListeningState = mutableStateOf(false)
    private val voiceTranscriptState = mutableStateOf("")
    private val voiceStatusErrorState = mutableStateOf<String?>(null)
    private val pendingVoiceQueryState = mutableStateOf<String?>(null)
    private val pendingAutoClipboardRead = mutableStateOf(false)
    private var speechRecognizer: SpeechRecognizer? = null

    private val recordAudioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceListeningInternal()
        } else {
            voiceStatusErrorState.value = "Microphone permission is needed for voice scan."
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        consumeIntent(intent)

        val apiClient = VigilApiClient()
        val store = GuardAlertStore(this)

        setContent {
            VigilTheme {
                QuickAuditOverlayScreen(
                    rawText = activeRawTextState.value,
                    sharedImageUri = activeSharedImageUriState.value,
                    isAssistMode = assistModeState.value,
                    showScanSweep = showScanSweepState.value,
                    assistCandidates = assistCandidatesState.value,
                    isVoiceListening = isVoiceListeningState.value,
                    voiceTranscript = voiceTranscriptState.value,
                    voiceError = voiceStatusErrorState.value,
                    pendingVoiceQuery = pendingVoiceQueryState.value,
                    requestNonce = requestNonceState.value,
                    proxyUrl = store.loadProxyUrl(),
                    connectedWalletAddress = store.loadConnectedWalletAddress(),
                    apiClient = apiClient,
                    onManualSubmit = { manual ->
                        stopVoiceListening()
                        pendingVoiceQueryState.value = null
                        voiceStatusErrorState.value = null
                        activeSharedImageUriState.value = null
                        activeRawTextState.value = manual.trim()
                        requestNonceState.value = SystemClock.elapsedRealtime()
                    },
                    onSelectCandidate = { candidate ->
                        stopVoiceListening()
                        pendingVoiceQueryState.value = null
                        activeSharedImageUriState.value = null
                        activeRawTextState.value = candidate
                        requestNonceState.value = SystemClock.elapsedRealtime()
                    },
                    onToggleVoice = {
                        if (isVoiceListeningState.value) {
                            stopVoiceListening()
                        } else {
                            requestAndStartVoiceListening()
                        }
                    },
                    onRescanScreen = {
                        stopVoiceListening()
                        val appCtx = applicationContext
                        finish()
                        window.decorView.postDelayed(
                            { VigilVoiceInteractionService.triggerFullScreenScan(appCtx, "overlay_rescan") },
                            180L,
                        )
                    },
                    onOpenAssistantSettings = {
                        val settingsIntent = if (!VigilScreenReaderService.isEnabled(this)) {
                            Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        } else {
                            Intent(android.provider.Settings.ACTION_VOICE_INPUT_SETTINGS)
                        }.apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        runCatching { startActivity(settingsIntent) }.onFailure {
                            runCatching {
                                startActivity(
                                    Intent(android.provider.Settings.ACTION_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    },
                                )
                            }
                        }
                        finish()
                    },
                    onVoiceQueryConsumed = {
                        pendingVoiceQueryState.value = null
                    },
                    onDismiss = {
                        stopVoiceListening()
                        finish()
                    },
                    onOpenFullDossier = { mint ->
                        openMainDeepLink(openMint = mint)
                    },
                    onQuickSwap = { mint ->
                        openMainDeepLink(openSwapMint = mint)
                    },
                    onOpenWalletXray = { addressOrSkr ->
                        openMainDeepLink(openWallet = addressOrSkr)
                    },
                    onWatchWallet = { address ->
                        openMainDeepLink(watchWalletAddress = address)
                    },
                    onOpenLinkFirewall = { url ->
                        openMainDeepLink(openLinkUrl = url)
                    },
                    onOpenScanner = {
                        openMainDeepLink(openTab = "SCAN")
                    },
                    onOpenAlerts = { auditResult ->
                        openMainDeepLink(
                            openAlertMint = auditResult.tokenAddress,
                            openAlertSymbol = auditResult.symbol,
                            openAlertPriceUsd = auditResult.priceUsd,
                            openAlertLiquidityUsd = auditResult.totalLiquidityUsd,
                            openAlertImageUrl = auditResult.imageUrl,
                        )
                    },
                    onOpenSolanaPayUri = { rawUri ->
                        val payIntent = Intent(this, MainActivity::class.java).apply {
                            action = Intent.ACTION_VIEW
                            data = Uri.parse(rawUri)
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(payIntent)
                        finish()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && pendingAutoClipboardRead.value) {
            pendingAutoClipboardRead.value = false
            tryAutoReadClipboard()
        }
    }

    override fun onDestroy() {
        stopVoiceListening()
        super.onDestroy()
    }

    private fun tryAutoReadClipboard() {
        if (activeRawTextState.value.isNotBlank() || activeSharedImageUriState.value != null) return
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clipText = runCatching {
            cm.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString()
                ?.trim()
        }.getOrNull().orEmpty()
        if (clipText.isEmpty()) return

        // Extract prioritized CAs / .skr / dApp links from messy WA/Telegram/X chat copies
        val extracted = AssistScreenScanner.extractTargetsFromStrings(listOf(clipText))
        if (extracted.isNotEmpty()) {
            if (extracted.size > 1) {
                assistCandidatesState.value = extracted
            }
            activeRawTextState.value = extracted.first()
            requestNonceState.value = SystemClock.elapsedRealtime()
        } else if (SolanaInputParser.parse(clipText) != null) {
            activeRawTextState.value = clipText
            requestNonceState.value = SystemClock.elapsedRealtime()
        }
    }

    private fun resolveExternalRecognitionComponent(): ComponentName? {
        val services = runCatching {
            packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0)
        }.getOrDefault(emptyList())
        val external = services
            .mapNotNull { it.serviceInfo }
            .filter { it.packageName != packageName }
        if (external.isEmpty()) return null
        val preferredOrder = listOf(
            "com.google.android.tts",
            "com.google.android.as",
            "com.google.android.googlequicksearchbox",
        )
        val picked = preferredOrder.firstNotNullOfOrNull { pkg ->
            external.firstOrNull { it.packageName == pkg }
        } ?: external.first()
        return ComponentName(picked.packageName, picked.name)
    }

    private fun requestAndStartVoiceListening() {
        voiceStatusErrorState.value = null
        val externalComp = resolveExternalRecognitionComponent()
        if (externalComp == null && !SpeechRecognizer.isRecognitionAvailable(this)) {
            voiceStatusErrorState.value = "Speech recognition service is not installed on this phone."
            return
        }
        val hasAudio = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasAudio) {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            startVoiceListeningInternal()
        }
    }

    private fun startVoiceListeningInternal() {
        stopVoiceListening()
        val externalComp = resolveExternalRecognitionComponent()
        val recognizer = runCatching {
            if (externalComp != null) {
                SpeechRecognizer.createSpeechRecognizer(this, externalComp)
            } else {
                SpeechRecognizer.createSpeechRecognizer(this)
            }
        }.getOrNull()
        if (recognizer == null) {
            voiceStatusErrorState.value = "Could not start voice recognition."
            return
        }
        speechRecognizer = recognizer
        voiceTranscriptState.value = ""
        voiceStatusErrorState.value = null
        isVoiceListeningState.value = true
        HapticEngine.pulseTick(this)

        recognizer.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    if (partial.isNotEmpty()) {
                        voiceTranscriptState.value = partial
                    }
                }

                override fun onResults(results: Bundle?) {
                    isVoiceListeningState.value = false
                    val spoken = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    voiceTranscriptState.value = spoken
                    handleSpokenCommand(spoken)
                }

                override fun onError(error: Int) {
                    isVoiceListeningState.value = false
                    voiceStatusErrorState.value = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't catch that. Try saying: cek BONK or check JUP."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission denied."
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Voice needs a network connection."
                        else -> "Voice input stopped. Tap Mic to try again."
                    }
                }
            },
        )

        val speechIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
        }
        runCatching { recognizer.startListening(speechIntent) }.onFailure {
            isVoiceListeningState.value = false
            voiceStatusErrorState.value = "Could not start microphone listening."
        }
    }

    private fun stopVoiceListening() {
        isVoiceListeningState.value = false
        speechRecognizer?.let { r ->
            runCatching { r.stopListening() }
            runCatching { r.cancel() }
            runCatching { r.destroy() }
        }
        speechRecognizer = null
    }

    private fun handleSpokenCommand(spoken: String) {
        val cmd = AssistScreenScanner.parseVoiceCommand(spoken)
        when (cmd) {
            is VoiceCommandIntent.Dismiss -> finish()
            is VoiceCommandIntent.ScanClipboard -> {
                activeRawTextState.value = ""
                activeSharedImageUriState.value = null
                tryAutoReadClipboard()
                if (activeRawTextState.value.isBlank()) {
                    voiceStatusErrorState.value = "No Solana CA, link, or wallet found in clipboard."
                }
            }
            is VoiceCommandIntent.AuditMint -> {
                activeSharedImageUriState.value = null
                activeRawTextState.value = cmd.mint
                requestNonceState.value = SystemClock.elapsedRealtime()
            }
            is VoiceCommandIntent.InspectSkrDomain -> {
                activeSharedImageUriState.value = null
                activeRawTextState.value = cmd.domain
                requestNonceState.value = SystemClock.elapsedRealtime()
            }
            is VoiceCommandIntent.SearchTokenQuery -> {
                pendingVoiceQueryState.value = cmd.query
                requestNonceState.value = SystemClock.elapsedRealtime()
            }
            null -> {
                voiceStatusErrorState.value = "Try saying a token name like: cek BONK, audit JUP, or scan clipboard."
            }
        }
    }

    private fun consumeIntent(incoming: Intent?) {
        stopVoiceListening()
        pendingVoiceQueryState.value = null
        voiceStatusErrorState.value = null
        voiceTranscriptState.value = ""

        val isAssist = incoming?.getBooleanExtra(EXTRA_ASSIST_MODE, false) == true ||
            incoming?.action == Intent.ACTION_ASSIST ||
            incoming?.action == ACTION_VIGIL_ASSIST ||
            incoming?.action == ACTION_VIGIL_TILE
        val candidates = incoming?.getStringArrayListExtra(EXTRA_ASSIST_CANDIDATES)
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()
        val imageUri = extractSharedImageUri(incoming)
        val explicit = extractSharedText(incoming).ifBlank { candidates.firstOrNull().orEmpty() }
        val autoClip = incoming?.getBooleanExtra(EXTRA_AUTO_READ_CLIPBOARD, false) == true ||
            (incoming?.action == Intent.ACTION_ASSIST && explicit.isBlank() && imageUri == null)

        val showSweep = incoming?.getBooleanExtra(EXTRA_SHOW_SCAN_SWEEP, false) == true

        assistModeState.value = isAssist
        showScanSweepState.value = showSweep
        assistCandidatesState.value = candidates
        activeSharedImageUriState.value = imageUri
        activeRawTextState.value = explicit
        pendingAutoClipboardRead.value = autoClip && explicit.isBlank() && imageUri == null
        requestNonceState.value = SystemClock.elapsedRealtime()
        if (pendingAutoClipboardRead.value && hasWindowFocus()) {
            pendingAutoClipboardRead.value = false
            tryAutoReadClipboard()
        }
    }

    private fun extractSharedImageUri(incoming: Intent?): Uri? {
        if (incoming?.action != Intent.ACTION_SEND) return null
        val mime = incoming.type?.lowercase(Locale.US).orEmpty()
        if (!mime.startsWith("image/")) return null
        @Suppress("DEPRECATION")
        val streamUri = incoming.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
        if (streamUri != null) return streamUri
        val clip = incoming.clipData
        if (clip != null && clip.itemCount > 0) {
            return clip.getItemAt(0)?.uri
        }
        return null
    }

    private fun extractSharedText(incoming: Intent?): String {
        if (incoming == null) return ""
        val candidates = listOfNotNull(
            incoming.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString(),
            incoming.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString(),
            incoming.getStringExtra(Intent.EXTRA_TEXT),
            incoming.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString(),
            incoming.getStringExtra(Intent.EXTRA_SUBJECT),
            incoming.getStringExtra(EXTRA_DEMO_TEXT),
            incoming.clipData
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.coerceToText(this)
                ?.toString(),
        ).map { it.trim() }.filter { it.isNotEmpty() }

        if (candidates.isEmpty()) return ""
        // Prefer any candidate that immediately parses as a Solana target; otherwise join distinct non-empty parts
        candidates.firstOrNull { SolanaInputParser.parse(it) != null }?.let { return it }
        return candidates.distinct().joinToString("\n")
    }

    private fun openMainDeepLink(
        openTab: String? = null,
        openMint: String? = null,
        openSwapMint: String? = null,
        openWallet: String? = null,
        openLinkUrl: String? = null,
        openAlertMint: String? = null,
        openAlertSymbol: String? = null,
        openAlertPriceUsd: Double = 0.0,
        openAlertLiquidityUsd: Double = 0.0,
        openAlertImageUrl: String? = null,
        watchWalletAddress: String? = null,
    ) {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            openTab?.let { putExtra(NotificationHelper.EXTRA_OPEN_TAB, it) }
            openMint?.let { putExtra(NotificationHelper.EXTRA_OPEN_MINT, it) }
            openSwapMint?.let { putExtra(NotificationHelper.EXTRA_OPEN_SWAP_MINT, it) }
            openWallet?.let { putExtra(NotificationHelper.EXTRA_OPEN_WALLET, it) }
            openLinkUrl?.let { putExtra(NotificationHelper.EXTRA_OPEN_LINK_URL, it) }
            openAlertMint?.let {
                putExtra(NotificationHelper.EXTRA_OPEN_ALERT_MINT, it)
                openAlertSymbol?.let { sym -> putExtra(NotificationHelper.EXTRA_OPEN_ALERT_SYMBOL, sym) }
                putExtra(NotificationHelper.EXTRA_OPEN_ALERT_PRICE, openAlertPriceUsd)
                putExtra(NotificationHelper.EXTRA_OPEN_ALERT_LIQUIDITY, openAlertLiquidityUsd)
                openAlertImageUrl?.let { img -> putExtra(NotificationHelper.EXTRA_OPEN_ALERT_IMAGE, img) }
            }
            watchWalletAddress?.let { putExtra(NotificationHelper.EXTRA_WATCH_WALLET_ADDRESS, it) }
        }
        startActivity(intent)
        finish()
    }
}

@Composable
private fun QuickAuditOverlayScreen(
    rawText: String,
    sharedImageUri: Uri?,
    isAssistMode: Boolean,
    showScanSweep: Boolean,
    assistCandidates: List<String>,
    isVoiceListening: Boolean,
    voiceTranscript: String,
    voiceError: String?,
    pendingVoiceQuery: String?,
    requestNonce: Long,
    proxyUrl: String,
    connectedWalletAddress: String?,
    apiClient: VigilApiClient,
    onManualSubmit: (String) -> Unit,
    onSelectCandidate: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleVoice: () -> Unit,
    onRescanScreen: () -> Unit,
    onOpenAssistantSettings: () -> Unit,
    onVoiceQueryConsumed: () -> Unit,
    onDismiss: () -> Unit,
    onOpenFullDossier: (String) -> Unit,
    onQuickSwap: (String) -> Unit,
    onOpenWalletXray: (String) -> Unit,
    onWatchWallet: (String) -> Unit,
    onOpenLinkFirewall: (String) -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAlerts: (TokenAuditResult) -> Unit,
    onOpenSolanaPayUri: (String) -> Unit,
) {
    BackHandler { onDismiss() }

    val ctx = LocalContext.current
    var decodedQrText by remember(sharedImageUri, requestNonce) { mutableStateOf<String?>(null) }
    var isDecodingImage by remember(sharedImageUri, requestNonce) { mutableStateOf(sharedImageUri != null) }
    var imageDecodeError by remember(sharedImageUri, requestNonce) { mutableStateOf<String?>(null) }
    var isResolvingVoice by remember(pendingVoiceQuery, requestNonce) { mutableStateOf(!pendingVoiceQuery.isNullOrBlank()) }
    var voiceLookupError by remember(pendingVoiceQuery, requestNonce) { mutableStateOf<String?>(null) }

    LaunchedEffect(pendingVoiceQuery, requestNonce) {
        val q = pendingVoiceQuery?.trim().orEmpty()
        if (q.isEmpty()) return@LaunchedEffect
        isResolvingVoice = true
        voiceLookupError = null
        val pools = withContext(Dispatchers.IO) {
            runCatching { apiClient.searchPools(proxyUrl, q) }.getOrDefault(emptyList())
        }
        val top = pools.firstOrNull { it.tokenAddress.length in 32..44 }
        isResolvingVoice = false
        onVoiceQueryConsumed()
        if (top != null) {
            onManualSubmit(top.tokenAddress)
        } else {
            voiceLookupError = "Could not find a Solana token matching \"$q\"."
        }
    }

    LaunchedEffect(sharedImageUri, requestNonce) {
        val uri = sharedImageUri ?: return@LaunchedEffect
        isDecodingImage = true
        imageDecodeError = null
        val decoded = withContext(Dispatchers.IO) {
            decodeQrFromImageUri(ctx, uri)
        }
        if (!decoded.isNullOrBlank()) {
            decodedQrText = decoded
            HapticEngine.pulseTick(ctx)
        } else {
            imageDecodeError = "No QR code found in that image. Share a Solana Pay QR, token QR, or paste a CA below."
        }
        isDecodingImage = false
    }

    val effectiveRawText = decodedQrText ?: rawText
    val parsed = remember(effectiveRawText) { SolanaInputParser.parse(effectiveRawText) }
    val targetPayUri = remember(parsed) {
        (parsed as? ParsedSolanaTarget.SolanaPayUri)?.rawUri
    }
    LaunchedEffect(targetPayUri) {
        val pay = targetPayUri ?: return@LaunchedEffect
        onOpenSolanaPayUri(pay)
    }

    val targetMint = remember(parsed) {
        when (parsed) {
            is ParsedSolanaTarget.Address -> parsed.base58
            else -> null
        }
    }
    val targetSkrDomain = remember(parsed) {
        (parsed as? ParsedSolanaTarget.SkrDomain)?.domain
    }
    val targetLinkUrl = remember(parsed) {
        (parsed as? ParsedSolanaTarget.WebOrBlinkUrl)?.url
    }

    var isLoading by remember(targetMint, requestNonce) { mutableStateOf(targetMint != null) }
    var audit by remember(targetMint, requestNonce) { mutableStateOf<TokenAuditResult?>(null) }
    var walletPeek by remember(targetMint, targetSkrDomain, requestNonce) { mutableStateOf<WalletXrayResult?>(null) }
    var isInspectingLink by remember(targetLinkUrl, requestNonce) { mutableStateOf(targetLinkUrl != null) }
    var linkReport by remember(targetLinkUrl, requestNonce) { mutableStateOf<LinkInspectionReport?>(null) }
    var errorMsg by remember(targetMint, targetLinkUrl, imageDecodeError, requestNonce) { mutableStateOf(imageDecodeError) }
    var detectedAsWallet by remember(targetMint, requestNonce) { mutableStateOf(false) }
    var manualInput by remember(requestNonce) { mutableStateOf("") }

    LaunchedEffect(targetMint, requestNonce) {
        val mint = targetMint ?: return@LaunchedEffect
        isLoading = true
        errorMsg = null
        detectedAsWallet = false
        walletPeek = null
        val res = withContext(Dispatchers.IO) {
            runCatching { apiClient.auditToken(proxyUrl, mint, ChartTimeframe.H24) }
                .onFailure { if (it is CancellationException) throw it }
        }
        res.onSuccess { loaded ->
            HapticEngine.pulseForRisk(ctx, loaded.riskLevel)
            audit = loaded
            isLoading = false
        }.onFailure { err ->
            val notPool = err.message.orEmpty().contains("404") ||
                err.message.orEmpty().contains("No active Solana pool", ignoreCase = true)
            detectedAsWallet = notPool
            if (notPool) {
                // Auto-fetch a live wallet portfolio preview right inside the floating overlay!
                val peek = withContext(Dispatchers.IO) {
                    runCatching { apiClient.scanWalletXray(proxyUrl, mint, "mainnet") }.getOrNull()
                }
                walletPeek = peek
                if (peek != null) HapticEngine.pulseTick(ctx)
                errorMsg = if (peek == null) {
                    "Not an active Solana token pool. This address may be a wallet."
                } else {
                    null
                }
            } else {
                errorMsg = "Could not reach VIGIL right now."
            }
            isLoading = false
        }
    }

    LaunchedEffect(targetLinkUrl, requestNonce) {
        val url = targetLinkUrl ?: return@LaunchedEffect
        isInspectingLink = true
        errorMsg = null
        val res = withContext(Dispatchers.IO) {
            runCatching { apiClient.inspectSolanaLink(proxyUrl, url, connectedWalletAddress) }
                .onFailure { if (it is CancellationException) throw it }
        }
        res.onSuccess { loaded ->
            HapticEngine.pulseForRisk(ctx, loaded.riskLevel)
            linkReport = loaded
            isInspectingLink = false
        }.onFailure {
            errorMsg = "Could not inspect this link right now. Check your connection."
            isInspectingLink = false
        }
    }

    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp * 0.62f).dp

    val combinedError = errorMsg ?: voiceLookupError ?: voiceError
    val showGlow = isAssistMode || isVoiceListening || isResolvingVoice
    var sweepIntroActive by remember(requestNonce, showScanSweep) { mutableStateOf(showScanSweep) }
    LaunchedEffect(requestNonce, showScanSweep) {
        if (showScanSweep) {
            sweepIntroActive = true
            delay(760L)
            sweepIntroActive = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (sweepIntroActive) {
            AndroidView(
                factory = { viewCtx ->
                    VigilFullScreenScanView(viewCtx).apply {
                        setStatusLabel(
                            if (targetMint != null || targetLinkUrl != null || targetSkrDomain != null) {
                                "Found on screen, auditing..."
                            } else {
                                "VIGIL scanning screen..."
                            },
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            return@Box
        }

        if (showGlow) {
            AssistScreenEdgeGlow(isListening = isVoiceListening || isResolvingVoice)
        }

        if (isDecodingImage || isResolvingVoice || (isLoading && targetMint != null) || (isInspectingLink && targetLinkUrl != null)) {
            // Stage 1 (Shazam / Gemini-style pill): Translucent Warm Carbon resolving pill floating over any Android app
            Surface(
                modifier = Modifier
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .navigationBarsPadding()
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(999.dp),
                color = VigilPalette.SurfaceLow.copy(alpha = 0.96f),
                border = if (showGlow) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.55f)) else null,
                shadowElevation = 14.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 18.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VexMascot(
                        mood = VexMood.SCAN,
                        size = 34.dp,
                        interactive = false,
                        showShadow = false,
                    )
                    Text(
                        text = when {
                            isDecodingImage -> "Reading QR from image..."
                            isResolvingVoice -> "Looking up \"${pendingVoiceQuery.orEmpty()}\"..."
                            targetMint != null -> "Scanning ${PriceFormatter.shortAddress(targetMint, 6, 4)}..."
                            else -> "Inspecting link & dry-running..."
                        },
                        color = VigilPalette.InkPrimary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }
        } else {
            // Stage 2: Compact Warm Carbon Safety Sheet (<= 62% viewport)
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .heightIn(max = maxSheetHeight)
                    .clickable(enabled = false) {},
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = VigilPalette.Canvas,
                border = if (showGlow) {
                    BorderStroke(
                        width = 1.dp,
                        brush = Brush.horizontalGradient(
                            listOf(
                                VigilPalette.Volt.copy(alpha = 0.72f),
                                Color(0xFFFFB547).copy(alpha = 0.65f),
                                VigilPalette.Volt.copy(alpha = 0.72f),
                            ),
                        ),
                    )
                } else {
                    null
                },
                shadowElevation = 24.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(if (showGlow) VigilPalette.Volt.copy(alpha = 0.75f) else VigilPalette.BorderSubtle),
                    )
                    Spacer(Modifier.height(10.dp))

                    // Multi-target screen switcher when Assistant detects 2+ addresses/links on screen
                    if (assistCandidates.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "On screen:",
                                color = VigilPalette.InkMuted,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            assistCandidates.forEach { cand ->
                                val selected = cand.equals(effectiveRawText.trim(), ignoreCase = true)
                                val shortLabel = if (cand.startsWith("http", ignoreCase = true)) {
                                    cand.substringAfter("://").substringBefore('/').take(18)
                                } else if (cand.length > 16) {
                                    PriceFormatter.shortAddress(cand, 4, 4)
                                } else {
                                    cand
                                }
                                Surface(
                                    onClick = { onSelectCandidate(cand) },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                                    border = if (selected) BorderStroke(0.8.dp, VigilPalette.Volt.copy(alpha = 0.6f)) else null,
                                ) {
                                    Text(
                                        text = shortLabel,
                                        color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Live Voice Listening Banner (active whenever user taps Mic)
                    if (isVoiceListening) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VigilPalette.VoltContainer,
                            border = BorderStroke(0.9.dp, VigilPalette.Volt.copy(alpha = 0.65f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_mic),
                                        contentDescription = null,
                                        tint = VigilPalette.Volt,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = voiceTranscript.ifBlank { "Listening... say \"cek BONK\" or \"audit JUP\"" },
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "Stop",
                                    color = VigilPalette.Volt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onToggleVoice() }
                                        .padding(horizontal = 6.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }

                    val data = audit
                    val inspectedLink = linkReport
                    when {
                        data != null -> {
                            OverlayAuditContent(
                                audit = data,
                                onDismiss = onDismiss,
                                onQuickSwap = { onQuickSwap(data.tokenAddress) },
                                onOpenAlerts = { onOpenAlerts(data) },
                                onOpenFull = { onOpenFullDossier(data.tokenAddress) },
                                onOpenOfficialMint = onOpenFullDossier,
                            )
                        }
                        inspectedLink != null -> {
                            OverlayLinkFirewallContent(
                                report = inspectedLink,
                                onDismiss = onDismiss,
                                onOpenInVigil = { onOpenLinkFirewall(inspectedLink.targetUrl) },
                            )
                        }
                        targetSkrDomain != null -> {
                            OverlayHeaderRow(
                                title = targetSkrDomain,
                                onDismiss = onDismiss,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Seeker domain detected. Inspect wallet holdings, 24h change, and safety in VIGIL.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Spacer(Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onOpenWalletXray(targetSkrDomain) },
                                    modifier = Modifier
                                        .weight(1.2f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    Text("Inspect wallet", fontWeight = FontWeight.Bold)
                                }
                                Surface(
                                    onClick = onDismiss,
                                    shape = RoundedCornerShape(14.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(0.8f)
                                        .height(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Close", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                        detectedAsWallet && targetMint != null -> {
                            OverlayWalletPeekContent(
                                address = targetMint,
                                xray = walletPeek,
                                fallbackMessage = errorMsg,
                                onDismiss = onDismiss,
                                onInspectWallet = { onOpenWalletXray(targetMint) },
                                onWatchWallet = { onWatchWallet(targetMint) },
                            )
                        }
                        else -> {
                            // Zero dead-end fallback: Quick Paste & Audit bar right over Telegram / X / Chrome
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState()),
                            ) {
                            OverlayHeaderRow(
                                title = if (isAssistMode) "VIGIL Screen Radar" else "VIGIL Quick Audit",
                                onDismiss = onDismiss,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = combinedError ?: "No Solana CA, link, or QR spotted on screen. Paste a chat or scan again.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                            )
                            Spacer(Modifier.height(12.dp))
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = VigilPalette.SurfaceLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(start = 14.dp, end = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        if (manualInput.isEmpty()) {
                                            Text(
                                                text = "Paste Solana CA, link, or .skr",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 14.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        BasicTextField(
                                            value = manualInput,
                                            onValueChange = { manualInput = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Body,
                                                fontSize = 14.sp,
                                            ),
                                            cursorBrush = SolidColor(VigilPalette.Volt),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(
                                                onSearch = {
                                                    if (manualInput.isNotBlank()) onManualSubmit(manualInput)
                                                },
                                            ),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            val clip = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                            if (clip.isNotBlank()) {
                                                manualInput = clip
                                                onManualSubmit(clip)
                                            }
                                        },
                                        modifier = Modifier.size(38.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_v_paste),
                                            contentDescription = "Paste",
                                            tint = VigilPalette.Volt,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (manualInput.isNotBlank()) {
                                            onManualSubmit(manualInput)
                                        } else {
                                            onRescanScreen()
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1.25f)
                                        .height(48.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.Volt,
                                        contentColor = VigilPalette.OnVolt,
                                    ),
                                ) {
                                    if (manualInput.isBlank()) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_action_scan),
                                            contentDescription = null,
                                            modifier = Modifier.size(17.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(
                                        text = if (manualInput.isNotBlank()) "Audit token" else "Scan screen",
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Surface(
                                    onClick = onOpenScanner,
                                    shape = RoundedCornerShape(14.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier
                                        .weight(0.75f)
                                        .height(48.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("Scan QR", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                            if (isAssistMode && !VigilScreenReaderService.isEnabled(ctx)) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = "Enable VIGIL Screen Radar in Android Accessibility settings",
                                    color = VigilPalette.Volt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onOpenAssistantSettings() }
                                        .padding(vertical = 4.dp),
                                )
                            }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AssistScreenEdgeGlow(isListening: Boolean) {
    val transition = rememberInfiniteTransition(label = "assist_glow")
    val pulse by transition.animateFloat(
        initialValue = if (isListening) 0.55f else 0.34f,
        targetValue = if (isListening) 0.95f else 0.62f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (isListening) 700 else 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "assist_glow_alpha",
    )
    Canvas(modifier = Modifier.fillMaxSize()) {
        val outerStroke = if (isListening) 26f else 20f
        val innerStroke = if (isListening) 9f else 6f
        val outerBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFF6A2B).copy(alpha = pulse * 0.28f),
                Color(0xFFFFB547).copy(alpha = pulse * 0.24f),
                Color(0xFFFF4D1A).copy(alpha = pulse * 0.42f),
            ),
        )
        val innerBrush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFFF6A2B).copy(alpha = pulse * 0.72f),
                Color(0xFFFFB547).copy(alpha = pulse * 0.65f),
                Color(0xFFFF6A2B).copy(alpha = pulse * 0.92f),
            ),
        )
        drawRoundRect(
            brush = outerBrush,
            cornerRadius = CornerRadius(48f, 48f),
            style = Stroke(width = outerStroke),
        )
        drawRoundRect(
            brush = innerBrush,
            cornerRadius = CornerRadius(44f, 44f),
            style = Stroke(width = innerStroke),
        )
        // Soft bottom upward aura (signature Gemini-style screen activation)
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    Color(0xFFFF6A2B).copy(alpha = pulse * 0.20f),
                ),
                startY = size.height * 0.62f,
                endY = size.height,
            ),
        )
    }
}

@Composable
private fun OverlayHeaderRow(
    title: String,
    onDismiss: () -> Unit,
    onToggleVoice: (() -> Unit)? = null,
    isVoiceListening: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Display,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (onToggleVoice != null) {
                Surface(
                    onClick = onToggleVoice,
                    shape = CircleShape,
                    color = if (isVoiceListening) VigilPalette.Volt else VigilPalette.SurfaceMid,
                    modifier = Modifier.size(34.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_mic),
                            contentDescription = "Voice command",
                            tint = if (isVoiceListening) VigilPalette.OnVolt else VigilPalette.Volt,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = VigilPalette.SurfaceMid,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun OverlayAuditContent(
    audit: TokenAuditResult,
    onDismiss: () -> Unit,
    onQuickSwap: () -> Unit,
    onOpenAlerts: () -> Unit,
    onOpenFull: () -> Unit,
    onOpenOfficialMint: (String) -> Unit,
) {
    val isHoneypot = audit.roundTripSim?.honeypotSuspected == true ||
        audit.roundTripSim?.verdict == "HONEYPOT" ||
        audit.roundTripSim?.verdict == "HIGH_EXIT_LOSS" ||
        (audit.roundTripSim?.roundTripLossPct ?: 0.0) >= 25.0 ||
        audit.security?.isHoneypot?.equals("yes", ignoreCase = true) == true

    val (verdictLabel, verdictColor) = when {
        audit.roundTripSim?.honeypotSuspected == true ||
            audit.roundTripSim?.verdict == "HONEYPOT" ||
            audit.security?.isHoneypot?.equals("yes", ignoreCase = true) == true -> "Honeypot" to VigilPalette.Danger
        isHoneypot -> "High Exit Tax" to VigilPalette.Danger
        audit.riskLevel == RiskLevel.LOW -> "Clear" to VigilPalette.Safe
        audit.riskLevel == RiskLevel.MODERATE -> "Caution" to VigilPalette.Caution
        else -> "Risky" to VigilPalette.Danger
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Header Row: Real Squircle Token Logo + Symbol + Price/Liq + Bespoke Metallic Safety Seal + Close
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VigilTokenAvatar(
                symbol = audit.symbol,
                imageUrl = audit.imageUrl,
                size = 40.dp,
                shape = RoundedCornerShape(12.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = audit.symbol,
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = verdictLabel,
                        color = verdictColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = PriceFormatter.formatUsdPrice(audit.priceUsd),
                        color = VigilPalette.InkPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = PriceFormatter.formatSignedPct(audit.priceChange24h),
                        color = if (audit.priceChange24h >= 0) VigilPalette.Safe else VigilPalette.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "Liq ${PriceFormatter.formatCompactUsd(audit.totalLiquidityUsd)}",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            VigilSafetySealImage(
                riskLevel = if (isHoneypot) RiskLevel.CRITICAL else audit.riskLevel,
                size = 42.dp,
            )
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = VigilPalette.SurfaceMid,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close overlay",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Scrollable compact body: Non-Truncated Exit Simulation + Borderless Diff-Tinted Checks
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            audit.impersonatorOf?.let { imp ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = VigilPalette.DangerDiffTint,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Fake ${imp.symbol} clone detected",
                                color = VigilPalette.Danger,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Official ${imp.symbol} has ${PriceFormatter.formatCompactUsd(imp.liquidityUsd)} liquidity vs ${PriceFormatter.formatCompactUsd(audit.totalLiquidityUsd)} here.",
                                color = VigilPalette.InkPrimary,
                                fontSize = 11.5.sp,
                                lineHeight = 15.sp,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            onClick = { onOpenOfficialMint(imp.officialMint) },
                            shape = RoundedCornerShape(9.dp),
                            color = VigilPalette.Volt,
                        ) {
                            Text(
                                text = "Official",
                                color = VigilPalette.OnVolt,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }

            audit.roundTripSim?.let { sim ->
                val simColor = when (sim.verdict) {
                    "CLEAN" -> VigilPalette.Safe
                    "ELEVATED_COST" -> VigilPalette.Caution
                    "HIGH_EXIT_LOSS", "HONEYPOT" -> VigilPalette.Danger
                    else -> VigilPalette.InkMuted
                }
                val simBg = when (sim.verdict) {
                    "CLEAN" -> VigilPalette.SafeDiffTint
                    "ELEVATED_COST" -> VigilPalette.CautionDiffTint
                    "HIGH_EXIT_LOSS", "HONEYPOT" -> VigilPalette.DangerDiffTint
                    else -> VigilPalette.SurfaceLow
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = simBg,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Exit simulation (0.1 SOL)",
                                color = VigilPalette.InkMuted,
                                fontSize = 11.sp,
                            )
                            val cleanSummary = sim.summary
                                .replace(Regex("\\s*\\([^)]*round-trip cost\\)\\.?"), "")
                                .trim()
                                .ifBlank { if (sim.canSell) "Exit route verified" else "Sell route blocked" }
                            Text(
                                text = cleanSummary,
                                color = VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                lineHeight = 17.sp,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = sim.roundTripLossPct?.let {
                                "${String.format(Locale.US, "%.2f", it)}% loss"
                            } ?: if (sim.canSell) "OK" else "Blocked",
                            color = simColor,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            val checksToDisplay = if (audit.roundTripSim != null) {
                audit.securityChecks.filterNot {
                    it.id.equals("route", ignoreCase = true) ||
                        it.title.contains("route", ignoreCase = true)
                }.take(3)
            } else {
                audit.securityChecks.take(4)
            }
            checksToDisplay.forEach { chk ->
                OverlayDiffCheckRow(chk)
            }
        }

        Spacer(Modifier.height(14.dp))

        // Sticky Action Bar: Quick buy | Open | Alert (or Inverted Safety Block & close on Honeypot)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isHoneypot) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.DangerSurface,
                        contentColor = VigilPalette.Danger,
                    ),
                ) {
                    Text("Block & close", fontWeight = FontWeight.Bold)
                }
                Surface(
                    onClick = onOpenFull,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Open details", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = onQuickSwap,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_swap),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Buy ${audit.symbol}",
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 13.5.sp,
                    )
                }
                Surface(
                    onClick = onOpenFull,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(0.75f)
                        .height(48.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_external),
                            contentDescription = null,
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Text("Open", color = VigilPalette.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                }
                Surface(
                    onClick = onOpenAlerts,
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            painter = painterResource(R.drawable.ic_bell_ping),
                            contentDescription = "Alerts",
                            tint = VigilPalette.InkPrimary,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "Data by CoinGecko and Jupiter",
            color = VigilPalette.InkMuted,
            fontSize = 10.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun OverlayLinkFirewallContent(
    report: LinkInspectionReport,
    onDismiss: () -> Unit,
    onOpenInVigil: () -> Unit,
) {
    val ctx = LocalContext.current
    val isDangerous = report.riskLevel == RiskLevel.HIGH ||
        report.riskLevel == RiskLevel.CRITICAL ||
        report.domainStatus == DomainTrustStatus.LOOKALIKE_PHISHING ||
        report.domainStatus == DomainTrustStatus.INSECURE ||
        report.txInspection?.hasSetAuthority == true ||
        report.txInspection?.hasTokenApprove == true

    val mood = when {
        isDangerous -> VexMood.ALERT
        report.domainStatus == DomainTrustStatus.VERIFIED_OFFICIAL -> VexMood.SAFE
        else -> VexMood.CALM
    }
    val statusColor = when {
        isDangerous -> VigilPalette.Danger
        report.domainStatus == DomainTrustStatus.VERIFIED_OFFICIAL -> VigilPalette.Safe
        else -> VigilPalette.Caution
    }
    val statusLabel = when (report.domainStatus) {
        DomainTrustStatus.VERIFIED_OFFICIAL -> "Official ${report.matchedOfficialBrand ?: "Solana"}"
        DomainTrustStatus.LOOKALIKE_PHISHING -> "Phishing Clone"
        DomainTrustStatus.INSECURE -> "Insecure Host"
        DomainTrustStatus.UNVERIFIED_EXTERNAL -> "Unverified Site"
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VexMascot(mood = mood, size = 44.dp, interactive = false, showShadow = false)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Text(
                        text = report.hostname.ifBlank { "Solana Link" },
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = statusLabel,
                        color = statusColor,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    text = report.verdictTitle,
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(6.dp))
            Surface(
                onClick = onDismiss,
                shape = CircleShape,
                color = VigilPalette.SurfaceMid,
                modifier = Modifier.size(34.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close overlay",
                        tint = VigilPalette.InkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Text(
                text = report.verdictSummary,
                color = VigilPalette.InkPrimary,
                fontSize = 12.5.sp,
                lineHeight = 17.sp,
            )
            report.checks.take(3).forEach { chk ->
                OverlayDiffCheckRow(chk)
            }
        }

        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isDangerous) {
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .weight(1.25f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, VigilPalette.Danger.copy(alpha = 0.52f)),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.DangerSurface,
                        contentColor = VigilPalette.Danger,
                    ),
                ) {
                    Text("Block & close", fontWeight = FontWeight.Bold)
                }
                Surface(
                    onClick = onOpenInVigil,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Full report", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            } else {
                Button(
                    onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(report.targetUrl))) }
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1.15f)
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text("Continue to site", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                Surface(
                    onClick = onOpenInVigil,
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(0.95f)
                        .height(48.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text("Full report", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayDiffCheckRow(check: SecurityCheckItem) {
    val (bg, tint, iconRes) = when (check.status) {
        SecurityCheckStatus.PASS -> Triple(VigilPalette.SafeDiffTint, VigilPalette.Safe, R.drawable.ic_check_circle)
        SecurityCheckStatus.WARN -> Triple(VigilPalette.CautionDiffTint, VigilPalette.Caution, R.drawable.ic_risk_warning)
        SecurityCheckStatus.FAIL -> Triple(VigilPalette.DangerDiffTint, VigilPalette.Danger, R.drawable.ic_risk_warning)
        SecurityCheckStatus.UNKNOWN -> Triple(VigilPalette.SurfaceLow, VigilPalette.InkMuted, R.drawable.ic_risk_warning)
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(9.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = check.title,
                    color = VigilPalette.InkPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = check.detail,
                    color = VigilPalette.InkSecondary,
                    fontSize = 11.sp,
                    maxLines = 2,
                    lineHeight = 15.sp,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun OverlayWalletPeekContent(
    address: String,
    xray: WalletXrayResult?,
    fallbackMessage: String?,
    onDismiss: () -> Unit,
    onInspectWallet: () -> Unit,
    onWatchWallet: () -> Unit,
) {
    val topClean = remember(xray) {
        xray?.holdings.orEmpty().filterNot { it.isSpamOrDust }.take(3)
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        OverlayHeaderRow(
            title = PriceFormatter.shortAddress(address, 6, 6),
            onDismiss = onDismiss,
        )
        Spacer(Modifier.height(6.dp))

        if (xray != null) {
            val deltaPos = xray.change24hPct >= 0.0
            val deltaColor = if (deltaPos) VigilPalette.Safe else VigilPalette.Danger
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = PriceFormatter.formatUsdPrice(xray.totalValueUsd),
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 26.sp,
                    letterSpacing = (-0.6).sp,
                )
                Text(
                    text = "${PriceFormatter.formatSignedPct(xray.change24hPct)} (24h)",
                    color = deltaColor,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "${xray.tokenCount} ${if (xray.tokenCount == 1) "token" else "tokens"} on Solana Mainnet",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.sp,
                )
                if (xray.highRiskCount > 0) {
                    Text(
                        text = "${xray.highRiskCount} risky",
                        color = VigilPalette.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            if (topClean.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    topClean.forEach { h ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = VigilPalette.SurfaceLow,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    VigilTokenAvatar(
                                        symbol = h.symbol,
                                        imageUrl = h.imageUrl,
                                        size = 30.dp,
                                        shape = CircleShape,
                                    )
                                    Column {
                                        Text(
                                            text = h.symbol,
                                            color = VigilPalette.InkPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${PriceFormatter.formatTokenQty(h.balance)} ${h.symbol}",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Text(
                                    text = PriceFormatter.formatCompactUsd(h.valueUsd),
                                    color = VigilPalette.InkPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = fallbackMessage ?: "Solana wallet address detected. Inspect holdings, flow map, and history in VIGIL.",
                color = VigilPalette.InkSecondary,
                fontSize = 13.sp,
                lineHeight = 18.sp,
            )
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = onInspectWallet,
                modifier = Modifier
                    .weight(1.25f)
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                ),
            ) {
                Text("Inspect wallet", fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
            }
            Surface(
                onClick = onWatchWallet,
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier
                    .weight(0.85f)
                    .height(48.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_bell_ping),
                        contentDescription = null,
                        tint = VigilPalette.Volt,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(5.dp))
                    Text("Watch", color = VigilPalette.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

private suspend fun decodeQrFromImageUri(context: Context, uri: Uri): String? {
    // Decode safely to ARGB_8888 Bitmap so 1-bit palette PNGs, WebP, and Screenshots all work
    val bitmap: Bitmap? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val raw = BitmapFactory.decodeStream(stream, null, opts) ?: return@use null
            if (raw.config == Bitmap.Config.ARGB_8888) raw else raw.copy(Bitmap.Config.ARGB_8888, false)
        }
    }.getOrNull()

    val inputImage = bitmap?.let { InputImage.fromBitmap(it, 0) }
        ?: runCatching { InputImage.fromFilePath(context, uri) }.getOrNull()

    if (inputImage != null) {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
            .build()
        val scanner = BarcodeScanning.getClient(options)
        val mlkitRes = try {
            suspendCancellableCoroutine { cont ->
                scanner.process(inputImage)
                    .addOnSuccessListener { barcodes ->
                        val raw = barcodes.firstNotNullOfOrNull { it.rawValue?.trim()?.takeIf { s -> s.isNotEmpty() } }
                        if (cont.isActive) cont.resume(raw)
                    }
                    .addOnFailureListener {
                        if (cont.isActive) cont.resume(null)
                    }
            }
        } finally {
            runCatching { scanner.close() }
        }
        if (!mlkitRes.isNullOrBlank()) return mlkitRes
    }

    // Pure-CPU ZXing fallback if MLKit misses a tiny/crisp 1-bit QR screenshot
    if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) {
        val zxing = runCatching {
            val w = bitmap.width
            val h = bitmap.height
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binary = BinaryBitmap(HybridBinarizer(source))
            val hints = mapOf(DecodeHintType.TRY_HARDER to true)
            QRCodeReader().decode(binary, hints)?.text?.trim()?.takeIf { it.isNotEmpty() }
        }.getOrNull()
        if (!zxing.isNullOrBlank()) return zxing
    }
    return null
}
