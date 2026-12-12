package com.vigilseeker.app.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.nfc.NfcAdapter
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.nfc.SolanaPayNfcService
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilNumericKeypad
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SolanaMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.util.Locale
import java.util.concurrent.Executors

private enum class ScanPayTab(val label: String) {
    SCAN("Scan"),
    PAY("Pay"),
    RECEIVE("Receive"),
}

private val CURRENCY_NAMES = mapOf(
    "USD" to "US Dollar",
    "IDR" to "Indonesian Rupiah",
    "EUR" to "Euro",
    "JPY" to "Japanese Yen",
    "SGD" to "Singapore Dollar",
    "GBP" to "British Pound",
)

private val CURRENCY_SYMBOLS = mapOf(
    "USD" to "$",
    "IDR" to "Rp ",
    "EUR" to "€",
    "JPY" to "¥",
    "SGD" to "S$",
    "GBP" to "£",
)

/**
 * Tab 2: Scan & Pay
 * Ground-up redesign grounded in Google Lens, Jupiter Mobile, Wise & Revolut:
 * - Scan: Full-bleed edge-to-edge CameraX viewfinder, floating Warm Carbon pill + Torch,
 *   clean 3-state permission flow, floating borderless manual paste/inspect bar, guaranteed unbindAll().
 * - Pay: ZERO stacked OutlinedTextField boxes. Centered currency picker pill, giant tabular hero
 *   fiat figure, live CoinGecko SOL equivalent, sleek borderless recipient row (with focused
 *   modal for .skr / address / memo + 6+6 anti-poisoning verification), collapsible 1-line Wise
 *   fee rail, built-in borderless 3x4 tactile numeric keypad, solid Signal Vermilion CTA.
 * - Receive: Pure-white 220dp high-contrast optical QR card, modal request-amount editor,
 *   tonal Copy/Share pills, and honest bespoke art_nfc_tap card ONLY when real NFC is active.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanPayScreen(
    state: VigilUiState,
    isScannerActive: Boolean,
    onScannedText: (String) -> Unit,
    onExecutePayment: (recipient: String, solAmount: Double, memo: String) -> Unit,
    onClearPayDraft: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    onOpenVault: () -> Unit,
) {
    val ctx = LocalContext.current
    val activity = ctx as? Activity
    val keyboard = LocalSoftwareKeyboardController.current

    var activeMode by remember { mutableStateOf(ScanPayTab.SCAN) }
    var torchEnabled by remember { mutableStateOf(false) }
    var manualInput by remember { mutableStateOf("") }

    var selectedCurrency by remember { mutableStateOf("USD") }
    var fiatInput by remember { mutableStateOf("15") }
    var recipientInput by remember { mutableStateOf("") }
    var memoInput by remember { mutableStateOf("") }

    var showCurrencySheet by remember { mutableStateOf(false) }
    var showRecipientSheet by remember { mutableStateOf(false) }
    var showReceiveAmountSheet by remember { mutableStateOf(false) }
    var showFeeDetails by remember { mutableStateOf(false) }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionRequestedOnce by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        permissionRequestedOnce = true
    }

    val permanentlyDenied = !hasCameraPermission &&
        permissionRequestedOnce &&
        activity != null &&
        !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

    LaunchedEffect(state.activePayDraft) {
        state.activePayDraft?.let { draft ->
            activeMode = ScanPayTab.PAY
            recipientInput = draft.recipientDomain ?: draft.recipientAddress
            selectedCurrency = draft.fiatCurrency
            fiatInput = String.format(Locale.US, "%.2f", draft.fiatAmount).trimEnd('0').trimEnd('.')
            memoInput = draft.memo
        }
    }

    val fxTokens = state.fxRates.tokens
    val solFx = fxTokens.firstOrNull { it.symbol.equals("SOL", ignoreCase = true) }
    val solPriceInFiat = solFx?.prices?.get(selectedCurrency.uppercase(Locale.US))
        ?: if (selectedCurrency == "USD") state.market.solPriceUsd else 0.0
    val fiatAmountVal = fiatInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    val convertedSol = if (solPriceInFiat > 0.0 && fiatAmountVal > 0.0) {
        fiatAmountVal / solPriceInFiat
    } else 0.0

    val nfcAdapter = remember(ctx) { runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull() }
    val isNfcReady = nfcAdapter != null && nfcAdapter.isEnabled

    val receiveUri = remember(state.walletAddress, convertedSol, memoInput) {
        state.walletAddress?.let { addr ->
            QrCodeGenerator.buildSolanaPayUri(
                recipient = addr,
                amountSol = convertedSol.takeIf { it > 0.0 },
                label = state.walletSkrDomain ?: "VIGIL Seeker Pay",
                message = memoInput.takeIf { it.isNotBlank() },
            )
        }
    }
    DisposableEffect(activeMode, receiveUri) {
        if (activeMode == ScanPayTab.RECEIVE && !receiveUri.isNullOrBlank()) {
            SolanaPayNfcService.setActiveSolanaPayUri(receiveUri)
        } else {
            SolanaPayNfcService.setActiveSolanaPayUri(null)
        }
        onDispose { SolanaPayNfcService.setActiveSolanaPayUri(null) }
    }

    // Helper for keypad input on fiatAmount
    fun appendFiatDigit(key: String) {
        val current = fiatInput
        if (key == ".") {
            if (selectedCurrency == "IDR" || selectedCurrency == "JPY") return
            if (current.contains(".")) return
            fiatInput = if (current.isEmpty()) "0." else "$current."
            return
        }
        if (current == "0") {
            fiatInput = key
            return
        }
        val dotIdx = current.indexOf('.')
        if (dotIdx >= 0 && current.length - dotIdx - 1 >= 2) return
        if (current.length >= 10) return
        fiatInput = current + key
    }

    fun deleteFiatDigit() {
        fiatInput = if (fiatInput.length <= 1) "" else fiatInput.dropLast(1)
    }

    if (activeMode == ScanPayTab.SCAN) {
        // EDGE-TO-EDGE GOOGLE LENS VIEWFINDER
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (hasCameraPermission) {
                BorderlessCameraQrPreview(
                    isActive = isScannerActive && !showCurrencySheet && !showRecipientSheet && !showReceiveAmountSheet,
                    torchEnabled = torchEnabled,
                    onQrDetected = { raw ->
                        HapticEngine.pulseConfirm(ctx)
                        onScannedText(raw)
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                // Clean 3-state Camera Permission Surface
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(VigilPalette.Canvas)
                        .padding(horizontal = 32.dp)
                        .padding(bottom = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(VigilPalette.SurfaceMid),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_action_scan),
                            contentDescription = null,
                            tint = VigilPalette.Volt,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(Modifier.height(18.dp))
                    Text(
                        text = if (permanentlyDenied) "Camera access disabled" else "Scan any Solana QR",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (permanentlyDenied) {
                            "Enable camera access in Android settings to scan QR codes, or paste an address below."
                        } else {
                            "Point at a token QR or Solana Pay code to inspect safety checks or pay in seconds."
                        },
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(22.dp))
                    if (permanentlyDenied) {
                        Button(
                            onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", ctx.packageName, null)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                runCatching { ctx.startActivity(intent) }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Open settings", fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                            modifier = Modifier.height(48.dp),
                        ) {
                            Text("Allow camera", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            // Crisp Minimalist Optical Corner Brackets + Quiet Center Hint
            if (hasCameraPermission) {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(bottom = 48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    Canvas(modifier = Modifier.size(236.dp)) {
                        val len = 28.dp.toPx()
                        val sw = 2.5.dp.toPx()
                        val c = Color.White.copy(alpha = 0.92f)
                        drawLine(c, Offset(0f, 0f), Offset(len, 0f), sw, StrokeCap.Round)
                        drawLine(c, Offset(0f, 0f), Offset(0f, len), sw, StrokeCap.Round)
                        drawLine(c, Offset(size.width, 0f), Offset(size.width - len, 0f), sw, StrokeCap.Round)
                        drawLine(c, Offset(size.width, 0f), Offset(size.width, len), sw, StrokeCap.Round)
                        drawLine(c, Offset(0f, size.height), Offset(len, size.height), sw, StrokeCap.Round)
                        drawLine(c, Offset(0f, size.height), Offset(0f, size.height - len), sw, StrokeCap.Round)
                        drawLine(c, Offset(size.width, size.height), Offset(size.width - len, size.height), sw, StrokeCap.Round)
                        drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - len), sw, StrokeCap.Round)
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.Canvas.copy(alpha = 0.68f),
                    ) {
                        Text(
                            text = "Point at any Solana QR",
                            color = Color.White.copy(alpha = 0.90f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            // Top Floating Translucent Chrome: Mode Pill + Torch
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                ScanModeFloatingPill(
                    activeMode = activeMode,
                    translucent = hasCameraPermission,
                    onSelect = {
                        HapticEngine.pulseTick(ctx)
                        activeMode = it
                    },
                )

                if (hasCameraPermission) {
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            torchEnabled = !torchEnabled
                        },
                        shape = CircleShape,
                        color = if (torchEnabled) VigilPalette.VoltContainer else VigilPalette.Canvas.copy(alpha = 0.72f),
                        modifier = Modifier.size(48.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(
                                    if (torchEnabled) R.drawable.ic_v_torch_on else R.drawable.ic_v_torch_off,
                                ),
                                contentDescription = "Toggle flashlight",
                                tint = if (torchEnabled) VigilPalette.Volt else Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // Bottom Floating Borderless Tonal Paste / Inspect Bar above Floating Dock
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = VigilPalette.SurfaceLow.copy(alpha = 0.94f),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = VigilSpacing.bottomDockClearance + 4.dp)
                    .imePadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (manualInput.isEmpty()) {
                            Text(
                                text = "Paste address, link, or .skr",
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
                                fontSize = 14.sp,
                                fontFamily = VigilFonts.Body,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    keyboard?.hide()
                                    if (manualInput.isNotBlank()) onScannedText(manualInput)
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                if (clip.isNotBlank()) {
                                    HapticEngine.pulseTick(ctx)
                                    manualInput = clip
                                    onScannedText(clip)
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_v_paste),
                            contentDescription = "Paste from clipboard",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Surface(
                        onClick = {
                            keyboard?.hide()
                            if (manualInput.isNotBlank()) {
                                HapticEngine.pulseTick(ctx)
                                onScannedText(manualInput)
                            }
                        },
                        shape = RoundedCornerShape(11.dp),
                        color = VigilPalette.Volt,
                    ) {
                        Text(
                            text = "Inspect",
                            color = VigilPalette.OnVolt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
        return
    }

    if (activeMode == ScanPayTab.PAY) {
        // PAY MODE — JUPITER / WISE / REVOLUT HERO AMOUNT + 3x4 TACTILE KEYPAD (ZERO FORM BOXES)
        val cleanRecip = recipientInput.trim()
        val isValidTarget = SolanaMath.isValidBase58Address(cleanRecip) ||
            cleanRecip.endsWith(".skr", ignoreCase = true)
        val isSelfSend = state.walletAddress != null && cleanRecip == state.walletAddress
        val solBd = BigDecimal.valueOf(convertedSol)
        val belowRent = convertedSol > 0.0 && SolanaMath.isBelowRentExempt(solBd)
        val insufficient = state.walletAddress != null &&
            convertedSol > 0.0 &&
            !SolanaMath.hasSufficientSolWithFeeBuffer(state.solBalanceCluster, solBd)
        val canSubmit = !state.txInFlight && isValidTarget && !isSelfSend && convertedSol > 0.0 && !belowRent && !insufficient

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VigilPalette.Canvas)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = VigilSpacing.bottomDockClearance + 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Centered Mode Switcher + Optional Clear
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.align(Alignment.Center)) {
                    ScanModeFloatingPill(
                        activeMode = activeMode,
                        translucent = false,
                        onSelect = {
                            HapticEngine.pulseTick(ctx)
                            activeMode = it
                        },
                    )
                }
                if (cleanRecip.isNotEmpty() || state.activePayDraft != null) {
                    Text(
                        text = "Clear",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                HapticEngine.pulseTick(ctx)
                                recipientInput = ""
                                memoInput = ""
                                fiatInput = "15"
                                onClearPayDraft()
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            // Centered Hero Fiat Amount Stage
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Currency Selector Pill
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        showCurrencySheet = true
                    },
                    shape = RoundedCornerShape(999.dp),
                    color = VigilPalette.SurfaceMid,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = selectedCurrency,
                            color = VigilPalette.InkPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Icon(
                            painter = painterResource(R.drawable.ic_v_chevron_down),
                            contentDescription = "Choose currency",
                            tint = VigilPalette.InkSecondary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }

                // Giant Tabular Hero Figure
                val prefix = CURRENCY_SYMBOLS[selectedCurrency] ?: "$selectedCurrency "
                val formattedRaw = formatHeroFiatInput(fiatInput, selectedCurrency)
                Text(
                    text = buildAnnotatedString {
                        withStyle(SpanStyle(color = VigilPalette.InkMuted, fontWeight = FontWeight.SemiBold)) {
                            append(prefix)
                        }
                        withStyle(
                            SpanStyle(
                                color = if (fiatInput.isEmpty()) VigilPalette.InkMuted else VigilPalette.InkPrimary,
                                fontWeight = FontWeight.Bold,
                            ),
                        ) {
                            append(formattedRaw)
                        }
                    },
                    fontFamily = VigilFonts.Display,
                    fontSize = if (formattedRaw.length >= 9) 34.sp else 44.sp,
                    style = MaterialTheme.typography.displaySmall,
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )

                // Live CoinGecko SOL Equivalent or Validation Error
                val statusError = when {
                    isSelfSend -> "Cannot send to your own wallet"
                    belowRent -> "Minimum transfer is 0.00089 SOL"
                    insufficient -> "Need 0.005 SOL left for network fees"
                    cleanRecip.isNotEmpty() && !isValidTarget -> "Recipient address or .skr is invalid"
                    else -> null
                }
                if (statusError != null) {
                    Text(
                        text = statusError,
                        color = VigilPalette.Danger,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                } else {
                    Text(
                        text = if (convertedSol > 0.0) {
                            "≈ ${String.format(Locale.US, "%.4f", convertedSol)} SOL"
                        } else {
                            "Enter an amount to pay in SOL"
                        },
                        color = VigilPalette.InkSecondary,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            // Single Sleek Borderless Tonal Recipient Row
            Surface(
                onClick = {
                    HapticEngine.pulseTick(ctx)
                    showRecipientSheet = true
                },
                shape = RoundedCornerShape(16.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "To",
                            color = VigilPalette.InkMuted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        if (cleanRecip.isEmpty()) {
                            Text(
                                text = "Tap to enter .skr name or address",
                                color = VigilPalette.InkSecondary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        } else if (SolanaMath.isValidBase58Address(cleanRecip)) {
                            // 6+6 Anti-Poisoning Highlighted Address Edges
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                        append(cleanRecip.take(6))
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.InkMuted)) {
                                        append(" ... ")
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                        append(cleanRecip.takeLast(6))
                                    }
                                },
                                fontFamily = VigilFonts.Mono,
                                fontSize = 15.sp,
                            )
                        } else {
                            Text(
                                text = cleanRecip,
                                color = if (isValidTarget) VigilPalette.InkPrimary else VigilPalette.Danger,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (memoInput.isNotBlank()) {
                            Text(
                                text = "Note: $memoInput",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_right),
                        contentDescription = "Edit recipient",
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            // Compact Collapsible Wise-Style Transparent Fee Rail
            Surface(
                onClick = { showFeeDetails = !showFeeDetails },
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(animationSpec = tween(180, easing = CubicBezierEasing(0.23f, 1f, 0.32f, 1f))),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Arrives in under 1s",
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Fee < \$0.001",
                                color = VigilPalette.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_v_chevron_down),
                                contentDescription = "Toggle fee details",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    AnimatedVisibility(visible = showFeeDetails) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            HorizontalDivider(thickness = 0.5.dp, color = VigilPalette.Hairline)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("CoinGecko rate", color = VigilPalette.InkMuted, fontSize = 12.sp)
                                Text(
                                    text = if (solPriceInFiat > 0) {
                                        "1 SOL = ${PriceFormatter.formatFiatAmount(solPriceInFiat, selectedCurrency)}"
                                    } else "Loading...",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Settlement asset", color = VigilPalette.InkMuted, fontSize = 12.sp)
                                Text(
                                    text = "${PriceFormatter.formatTokenQty(convertedSol)} SOL",
                                    color = VigilPalette.Volt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }

            // Built-in Borderless 3x4 Tactile Numeric Keypad
            VigilNumericKeypad(
                onDigit = { appendFiatDigit(it) },
                onBackspace = { deleteFiatDigit() },
                modifier = Modifier.padding(top = 2.dp),
            )

            // Primary Signal Vermilion Action CTA
            if (state.walletAddress == null) {
                Button(
                    onClick = onOpenVault,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text("Connect wallet to pay", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else if (cleanRecip.isEmpty()) {
                Button(
                    onClick = { showRecipientSheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text("Choose recipient", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            } else {
                Button(
                    onClick = {
                        HapticEngine.pulseConfirm(ctx)
                        onExecutePayment(cleanRecip, convertedSol, memoInput)
                    },
                    enabled = canSubmit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                        disabledContainerColor = VigilPalette.SurfaceHigh,
                        disabledContentColor = VigilPalette.InkMuted,
                    ),
                ) {
                    if (state.txInFlight) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = VigilPalette.OnVolt,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Waiting for wallet...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_send),
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Pay ${PriceFormatter.formatTokenQty(convertedSol)} SOL",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    } else {
        // RECEIVE MODE — HIGH-CONTRAST OPTICAL QR + HONEST BESPOKE NFC CARD
        val walletAddr = state.walletAddress
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(VigilPalette.Canvas)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 12.dp, bottom = VigilSpacing.bottomDockClearance + 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.align(Alignment.Center)) {
                    ScanModeFloatingPill(
                        activeMode = activeMode,
                        translucent = false,
                        onSelect = {
                            HapticEngine.pulseTick(ctx)
                            activeMode = it
                        },
                    )
                }
                if (walletAddr != null) {
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            showCurrencySheet = true
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.align(Alignment.CenterEnd),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = selectedCurrency,
                                color = VigilPalette.InkPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_v_chevron_down),
                                contentDescription = "Choose currency",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }

            if (walletAddr == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 40.dp, bottom = 24.dp, start = 16.dp, end = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(R.drawable.art_empty_wallet),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.size(136.dp),
                    )
                    Text(
                        text = "Connect wallet to receive",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Generate a Solana Pay QR code with live CoinGecko fiat conversion.",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = onOpenVault,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = VigilPalette.Volt,
                            contentColor = VigilPalette.OnVolt,
                        ),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Connect wallet", fontWeight = FontWeight.Bold)
                    }
                }
            } else {
                val qrBitmap by produceState<Bitmap?>(initialValue = null, key1 = receiveUri) {
                    value = withContext(Dispatchers.Default) {
                        receiveUri?.let { QrCodeGenerator.generateBitmap(it, sizePx = 560) }
                    }
                }

                // Pure-White High-Contrast Optical QR Card (20dp quiet zone)
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = Color.White,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = state.walletSkrDomain ?: PriceFormatter.shortAddress(walletAddr, 6, 6),
                            color = Color(0xFF141311),
                            fontFamily = VigilFonts.Mono,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                        if (qrBitmap != null) {
                            Image(
                                bitmap = qrBitmap!!.asImageBitmap(),
                                contentDescription = "Solana Pay QR code",
                                modifier = Modifier.size(220.dp),
                            )
                        } else {
                            Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = VigilPalette.Volt)
                            }
                        }
                        Text(
                            text = if (fiatAmountVal > 0.0) {
                                "${PriceFormatter.formatFiatAmount(fiatAmountVal, selectedCurrency)} · ${PriceFormatter.formatTokenQty(convertedSol)} SOL"
                            } else {
                                "Open amount · Any SOL payment"
                            },
                            color = Color(0xFF45403A),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Borderless Tonal Request Amount Trigger Row (NO OutlinedTextField!)
                Surface(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        showReceiveAmountSheet = true
                    },
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Request amount",
                                color = VigilPalette.InkMuted,
                                fontSize = 11.sp,
                            )
                            Text(
                                text = if (fiatAmountVal > 0.0) {
                                    "${PriceFormatter.formatFiatAmount(fiatAmountVal, selectedCurrency)} (${PriceFormatter.formatTokenQty(convertedSol)} SOL)"
                                } else {
                                    "Set an amount or memo"
                                },
                                color = VigilPalette.InkPrimary,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Text(
                            text = "Edit",
                            color = VigilPalette.Volt,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                // Dual Borderless Tonal Action Buttons (Copy Link | Share)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        onClick = {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Solana Pay link", receiveUri ?: walletAddr))
                            HapticEngine.pulseTick(ctx)
                            onCopyFeedback("Copied Solana Pay link")
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = null,
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("Copy link", color = VigilPalette.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, receiveUri ?: walletAddr)
                            }
                            runCatching { ctx.startActivity(Intent.createChooser(share, "Share payment request")) }
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_share),
                                contentDescription = null,
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text("Share", color = VigilPalette.InkPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Honest Bespoke NFC Card — Rendered ONLY When Real Hardware NFC Is Enabled
                if (isNfcReady) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Image(
                                painter = painterResource(R.drawable.art_nfc_tap),
                                contentDescription = "NFC tap ready",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.size(60.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = "NFC tap-to-pay ready",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Hold Seeker phones back-to-back to share this payment request.",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                )
                            }
                        }
                    }
                }
            }

            CoinGeckoFooter()
        }
    }

    // Currency Picker Sheet
    if (showCurrencySheet) {
        val currencies = state.fxRates.currencies.ifEmpty { listOf("USD", "IDR", "EUR", "JPY", "SGD", "GBP") }
        ModalBottomSheet(
            onDismissRequest = { showCurrencySheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = VigilPalette.Canvas,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.BorderSubtle),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Select currency",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Surface(
                        onClick = { showCurrencySheet = false },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        currencies.forEachIndexed { idx, code ->
                            val selected = selectedCurrency == code
                            val rate = solFx?.prices?.get(code.uppercase(Locale.US))
                                ?: if (code == "USD") state.market.solPriceUsd else 0.0
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        selectedCurrency = code
                                        if ((code == "IDR" || code == "JPY") && fiatInput.contains(".")) {
                                            fiatInput = fiatInput.substringBefore(".")
                                        }
                                        showCurrencySheet = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column {
                                    Text(
                                        text = code,
                                        color = if (selected) VigilPalette.Volt else VigilPalette.InkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        text = CURRENCY_NAMES[code] ?: code,
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (rate > 0.0) {
                                        Text(
                                            text = PriceFormatter.formatFiatAmount(rate, code),
                                            color = VigilPalette.InkSecondary,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                    if (selected) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_check_circle),
                                            contentDescription = "Selected",
                                            tint = VigilPalette.Volt,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                            if (idx < currencies.lastIndex) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = VigilPalette.Hairline,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
    }

    // Focused Recipient & Memo Modal Sheet (kills boxed OutlinedTextField on Pay!)
    if (showRecipientSheet) {
        val cleanRecip = recipientInput.trim()
        val isValidTarget = SolanaMath.isValidBase58Address(cleanRecip) ||
            cleanRecip.endsWith(".skr", ignoreCase = true)
        val isSelfSend = state.walletAddress != null && cleanRecip == state.walletAddress

        val recipientFocus = remember { FocusRequester() }
        val memoFocus = remember { FocusRequester() }
        ModalBottomSheet(
            onDismissRequest = { showRecipientSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = VigilPalette.Canvas,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.BorderSubtle),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Recipient",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Surface(
                        onClick = { showRecipientSheet = false },
                        shape = CircleShape,
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(R.drawable.ic_close),
                                contentDescription = "Close",
                                tint = VigilPalette.InkSecondary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }

                // Borderless Tonal Address / .skr Field
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Solana address or .skr name", color = VigilPalette.InkMuted, fontSize = 12.sp)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { runCatching { recipientFocus.requestFocus() } },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (recipientInput.isEmpty()) {
                                    Text(
                                        text = "e.g. toly.skr or Base58 address",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 14.sp,
                                    )
                                }
                                BasicTextField(
                                    value = recipientInput,
                                    onValueChange = { recipientInput = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 14.sp,
                                        fontFamily = VigilFonts.Mono,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(recipientFocus),
                                )
                            }
                            Surface(
                                onClick = {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                                    if (clip.isNotBlank()) {
                                        HapticEngine.pulseTick(ctx)
                                        recipientInput = clip
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                color = VigilPalette.SurfaceMid,
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_paste),
                                        contentDescription = "Paste address",
                                        tint = VigilPalette.InkPrimary,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text("Paste", color = VigilPalette.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }

                    when {
                        isSelfSend -> Text("Cannot send SOL to your own connected wallet", color = VigilPalette.Danger, fontSize = 12.sp)
                        cleanRecip.isNotEmpty() && !isValidTarget -> Text("Enter a valid Base58 address or .skr domain", color = VigilPalette.Danger, fontSize = 12.sp)
                        state.skrLookupFeedback != null -> Text(state.skrLookupFeedback, color = VigilPalette.Safe, fontSize = 12.sp)
                    }
                }

                // Highlighted 6+6 Anti-Poisoning Address Verification
                if (SolanaMath.isValidBase58Address(cleanRecip)) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Verify address edges", color = VigilPalette.InkMuted, fontSize = 12.sp)
                            Text(
                                text = buildAnnotatedString {
                                    withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                        append(cleanRecip.take(6))
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.InkMuted)) {
                                        append(" ... ")
                                    }
                                    withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                        append(cleanRecip.takeLast(6))
                                    }
                                },
                                fontFamily = VigilFonts.Mono,
                                fontSize = 13.sp,
                            )
                        }
                    }
                }

                // Borderless Tonal Memo Input
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Note (optional)", color = VigilPalette.InkMuted, fontSize = 12.sp)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { runCatching { memoFocus.requestFocus() } },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 13.dp),
                        ) {
                            if (memoInput.isEmpty()) {
                                Text("Add a short payment note", color = VigilPalette.InkMuted, fontSize = 14.sp)
                            }
                            BasicTextField(
                                value = memoInput,
                                onValueChange = { if (it.length <= 80) memoInput = it },
                                singleLine = true,
                                textStyle = TextStyle(color = VigilPalette.InkPrimary, fontSize = 14.sp),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(memoFocus),
                            )
                        }
                    }
                }

                Button(
                    onClick = { showRecipientSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text("Done", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }

    // Receive Request Amount Sheet (with tactile 3x4 keypad — zero form boxes)
    if (showReceiveAmountSheet) {
        ModalBottomSheet(
            onDismissRequest = { showReceiveAmountSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = VigilPalette.Canvas,
            dragHandle = null,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(VigilPalette.BorderSubtle),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Request amount",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                    )
                    Text(
                        text = "Clear",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { fiatInput = "" }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }

                val prefix = CURRENCY_SYMBOLS[selectedCurrency] ?: "$selectedCurrency "
                Text(
                    text = "$prefix${formatHeroFiatInput(fiatInput, selectedCurrency)}",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = 38.sp,
                )
                Text(
                    text = if (convertedSol > 0.0) {
                        "≈ ${PriceFormatter.formatTokenQty(convertedSol)} SOL"
                    } else {
                        "Any amount"
                    },
                    color = VigilPalette.InkSecondary,
                    fontSize = 13.sp,
                )

                VigilNumericKeypad(
                    onDigit = { appendFiatDigit(it) },
                    onBackspace = { deleteFiatDigit() },
                )

                Button(
                    onClick = { showReceiveAmountSheet = false },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Text("Update QR code", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

private fun formatHeroFiatInput(raw: String, currency: String): String {
    if (raw.isEmpty()) return "0"
    val parts = raw.split(".")
    val intPart = parts.firstOrNull().orEmpty()
    val grouped = intPart.reversed().chunked(3).joinToString(
        separator = if (currency == "IDR" || currency == "EUR") "." else ",",
    ).reversed()
    return if (parts.size > 1) {
        val decSep = if (currency == "EUR") "," else "."
        "$grouped$decSep${parts[1]}"
    } else grouped
}

@Composable
private fun ScanModeFloatingPill(
    activeMode: ScanPayTab,
    translucent: Boolean,
    onSelect: (ScanPayTab) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (translucent) VigilPalette.Canvas.copy(alpha = 0.78f) else VigilPalette.SurfaceLow,
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            ScanPayTab.entries.forEach { tab ->
                val active = activeMode == tab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (active) VigilPalette.Volt else Color.Transparent)
                        .clickable { onSelect(tab) }
                        .padding(horizontal = 15.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = tab.label,
                        color = if (active) VigilPalette.OnVolt else VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    )
                }
            }
        }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun BorderlessCameraQrPreview(
    isActive: Boolean,
    torchEnabled: Boolean,
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnQr by rememberUpdatedState(onQrDetected)
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var lastScanMs by remember { mutableStateOf(0L) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    val previewView = remember {
        PreviewView(ctx).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    LaunchedEffect(torchEnabled, boundCamera) {
        runCatching { boundCamera?.cameraControl?.enableTorch(torchEnabled) }
    }

    DisposableEffect(isActive, lifecycleOwner) {
        val providerFuture = ProcessCameraProvider.getInstance(ctx)
        var provider: ProcessCameraProvider? = null
        val listener = Runnable {
            runCatching {
                val p = providerFuture.get()
                provider = p
                p.unbindAll()
                if (!isActive) {
                    boundCamera = null
                    return@runCatching
                }
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(960, 720))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { imageProxy ->
                    val mediaImage = imageProxy.image
                    if (mediaImage != null) {
                        val img = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                        scanner.process(img)
                            .addOnSuccessListener { barcodes ->
                                val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                                val now = System.currentTimeMillis()
                                if (!raw.isNullOrBlank() && now - lastScanMs > 1800L) {
                                    lastScanMs = now
                                    currentOnQr(raw)
                                }
                            }
                            .addOnCompleteListener { imageProxy.close() }
                    } else {
                        imageProxy.close()
                    }
                }
                boundCamera = p.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            }
        }
        providerFuture.addListener(listener, ContextCompat.getMainExecutor(ctx))
        onDispose {
            runCatching { provider?.unbindAll() }
            boundCamera = null
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier,
    )
}
