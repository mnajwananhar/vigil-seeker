package com.vigilseeker.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.nfc.NfcAdapter
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.ui.components.CoinGeckoFooter
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.formatFiat
import com.vigilseeker.app.ui.components.shortAddress
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.ui.theme.VigilSpacing
import com.vigilseeker.app.nfc.SolanaPayNfcService
import com.vigilseeker.app.util.QrCodeGenerator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors

private enum class ScanPayMode(val label: String) {
    SCAN("Scan Token"),
    PAY("Pay QR"),
}

private enum class PayDirection(val label: String) {
    REQUEST("Receive"),
    SEND("Send"),
}

@Composable
fun ScanPayScreen(
    state: VigilUiState,
    isScannerActive: Boolean,
    onScannedText: (String) -> Unit,
    onExecutePayment: (recipient: String, solAmount: Double, memo: String) -> Unit,
    onClearPayDraft: () -> Unit,
    onOpenVault: () -> Unit,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var mode by remember { mutableStateOf(ScanPayMode.SCAN) }
    var payDir by remember { mutableStateOf(PayDirection.REQUEST) }
    var manualInput by remember { mutableStateOf("") }

    var selectedCurrency by remember { mutableStateOf("USD") }
    var selectedTokenSymbol by remember { mutableStateOf("SOL") }
    var fiatInput by remember { mutableStateOf("15") }
    var recipientInput by remember { mutableStateOf("") }
    var memoInput by remember { mutableStateOf("") }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(state.activePayDraft) {
        state.activePayDraft?.let { draft ->
            mode = ScanPayMode.PAY
            payDir = PayDirection.SEND
            recipientInput = draft.recipientAddress
            selectedCurrency = draft.fiatCurrency
            fiatInput = String.format(Locale.US, "%.2f", draft.fiatAmount)
            memoInput = draft.memo
        }
    }

    val fxTokens = state.fxRates.tokens
    val activeFxToken = fxTokens.firstOrNull { it.symbol.equals(selectedTokenSymbol, ignoreCase = true) }
    val tokenPriceInFiat = activeFxToken?.prices?.get(selectedCurrency.uppercase())
        ?: if (selectedTokenSymbol == "SOL" && selectedCurrency == "USD") state.market.solPriceUsd else 0.0
    val fiatAmountVal = fiatInput.toDoubleOrNull() ?: 0.0
    val convertedTokenAmt = if (tokenPriceInFiat > 0.0 && fiatAmountVal > 0.0) {
        fiatAmountVal / tokenPriceInFiat
    } else 0.0

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = VigilSpacing.bottomDockClearance),
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.sm),
            ) {
                Text(
                    text = if (mode == ScanPayMode.SCAN) "Scan Before You Buy" else "Pay & Receive",
                    color = VigilPalette.InkPrimary,
                    style = MaterialTheme.typography.headlineLarge,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (mode == ScanPayMode.SCAN) {
                        "Scan any coin QR for live CoinGecko safety checks"
                    } else {
                        "Request or send SOL using live CoinGecko fiat rates"
                    },
                    color = VigilPalette.InkSecondary,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                    ScanPayMode.entries.forEach { m ->
                        val active = mode == m
                        Column(
                            modifier = Modifier
                                .clickable { mode = m }
                                .padding(vertical = 4.dp),
                        ) {
                            Text(
                                text = m.label,
                                color = if (active) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                fontFamily = VigilFonts.Display,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 15.sp,
                            )
                            Spacer(Modifier.height(5.dp))
                            Box(
                                modifier = Modifier
                                    .width(if (active) 28.dp else 0.dp)
                                    .height(2.5.dp)
                                    .background(VigilPalette.Volt),
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
        }

        if (mode == ScanPayMode.SCAN) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1.12f)
                            .clip(RoundedCornerShape(VigilRadius.lg))
                            .background(VigilPalette.SurfaceLow),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (hasCameraPermission) {
                            CameraQrPreview(
                                isScannerActive = isScannerActive,
                                onQrDetected = { code -> onScannedText(code) },
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(24.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_action_scan),
                                    contentDescription = null,
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(36.dp),
                                )
                                Text(
                                    text = "Camera Scanner",
                                    color = VigilPalette.InkPrimary,
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = "Allow camera access to scan coin QRs or Solana payment codes",
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                )
                                Surface(
                                    color = VigilPalette.Volt,
                                    shape = RoundedCornerShape(VigilRadius.sm),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(VigilRadius.sm))
                                        .clickable { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                ) {
                                    Text(
                                        text = "Allow Camera",
                                        color = VigilPalette.OnVolt,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 11.dp),
                                    )
                                }
                            }
                        }
                        ApertureOverlayBrackets(modifier = Modifier.fillMaxSize())
                    }

                    // Paste any token address, .skr name, or payment link
                    Surface(
                        color = VigilPalette.SurfaceLow,
                        shape = RoundedCornerShape(VigilRadius.sm),
                        border = BorderStroke(1.dp, VigilPalette.Hairline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 16.dp, end = 8.dp),
                        ) {
                            Box(modifier = Modifier.weight(1f)) {
                                if (manualInput.isEmpty()) {
                                    Text(
                                        text = "Paste coin address or .skr name",
                                        color = VigilPalette.InkMuted,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                BasicTextField(
                                    value = manualInput,
                                    onValueChange = { manualInput = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Mono,
                                    ),
                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                    keyboardActions = KeyboardActions(
                                        onGo = {
                                            if (manualInput.isNotBlank()) {
                                                focusManager.clearFocus(force = true)
                                                keyboard?.hide()
                                                onScannedText(manualInput)
                                            }
                                        },
                                    ),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Surface(
                                color = VigilPalette.Volt,
                                shape = RoundedCornerShape(VigilRadius.xs),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .clickable {
                                        if (manualInput.isNotBlank()) {
                                            focusManager.clearFocus(force = true)
                                            keyboard?.hide()
                                            onScannedText(manualInput)
                                        }
                                    },
                            ) {
                                Text(
                                    text = "Check",
                                    color = VigilPalette.OnVolt,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }

                    // Compact horizontal quick-check chips (clean consumer UX!)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Try a quick check",
                            color = VigilPalette.InkMuted,
                            style = MaterialTheme.typography.labelMedium,
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item {
                                QuickChip("Check JUP") {
                                    onScannedText("JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN")
                                }
                            }
                            item {
                                QuickChip("Check BONK") {
                                    onScannedText("DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263")
                                }
                            }
                            item {
                                QuickChip("Check SKR") {
                                    onScannedText("SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3")
                                }
                            }
                            item {
                                QuickChip("Sample Pay Request") {
                                    onScannedText("solana:86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY?amount=0.15&label=Seeker+Coffee&message=Latte")
                                }
                            }
                        }
                    }
                }
            }
        } else {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = VigilSpacing.lg, vertical = VigilSpacing.md),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.sm))
                            .padding(4.dp),
                    ) {
                        PayDirection.entries.forEach { dir ->
                            val selected = payDir == dir
                            Surface(
                                color = if (selected) VigilPalette.SurfaceHigh else Color.Transparent,
                                shape = RoundedCornerShape(VigilRadius.xs),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .clickable { payDir = dir },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = dir.label,
                                        color = if (selected) VigilPalette.InkPrimary else VigilPalette.InkMuted,
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(state.fxRates.currencies) { cur ->
                            val selected = selectedCurrency.equals(cur, ignoreCase = true)
                            Surface(
                                color = if (selected) VigilPalette.Volt else VigilPalette.SurfaceLow,
                                shape = RoundedCornerShape(VigilRadius.xs),
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) VigilPalette.Volt else VigilPalette.Hairline,
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(VigilRadius.xs))
                                    .clickable { selectedCurrency = cur },
                            ) {
                                Text(
                                    text = cur,
                                    color = if (selected) VigilPalette.OnVolt else VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    // Live CoinGecko Fiat -> Crypto Converter
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.lg))
                            .padding(vertical = 16.dp),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 18.dp)) {
                            Text(
                                text = "Amount ($selectedCurrency)",
                                color = VigilPalette.InkMuted,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(4.dp))
                            BasicTextField(
                                value = fiatInput,
                                onValueChange = { raw ->
                                    if (raw.all { it.isDigit() || it == '.' } && raw.length <= 12) {
                                        fiatInput = raw
                                    }
                                },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.displayMedium.copy(
                                    color = VigilPalette.InkPrimary,
                                ),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                            Spacer(Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column {
                                    Text(
                                        text = "Equals",
                                        color = VigilPalette.InkMuted,
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    Text(
                                        text = "${String.format(Locale.US, "%.5f", convertedTokenAmt)} $selectedTokenSymbol",
                                        color = VigilPalette.Volt,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 19.sp,
                                    )
                                }
                                if (tokenPriceInFiat > 0.0) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = "CoinGecko rate",
                                            color = VigilPalette.InkMuted,
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Text(
                                            text = formatFiat(selectedCurrency, tokenPriceInFiat),
                                            color = VigilPalette.InkSecondary,
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                    }
                                }
                            }
                        }

                        if (fxTokens.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 18.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                items(fxTokens) { tok ->
                                    val sel = tok.symbol.equals(selectedTokenSymbol, ignoreCase = true)
                                    Surface(
                                        color = if (sel) VigilPalette.SurfaceElevated else VigilPalette.Canvas,
                                        shape = RoundedCornerShape(VigilRadius.xs),
                                        border = BorderStroke(
                                            1.dp,
                                            if (sel) VigilPalette.Volt else VigilPalette.Hairline,
                                        ),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(VigilRadius.xs))
                                            .clickable { selectedTokenSymbol = tok.symbol },
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        ) {
                                            VigilTokenAvatar(tok.symbol, tok.imageUrl, size = 18.dp)
                                            Text(
                                                text = tok.symbol,
                                                color = if (sel) VigilPalette.InkPrimary else VigilPalette.InkSecondary,
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (payDir == PayDirection.REQUEST) {
                        val receiveAddr = state.walletAddress ?: "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY"
                        val solAmtForQr = if (selectedTokenSymbol == "SOL") convertedTokenAmt else {
                            val solFiat = fxTokens.firstOrNull { it.symbol == "SOL" }
                                ?.prices?.get(selectedCurrency.uppercase())
                                ?: state.market.solPriceUsd
                            if (solFiat > 0) fiatAmountVal / solFiat else 0.05
                        }
                        val payUri = remember(receiveAddr, solAmtForQr) {
                            QrCodeGenerator.buildSolanaPayUri(
                                recipient = receiveAddr,
                                amountSol = solAmtForQr,
                                label = state.walletSkrDomain ?: "VIGIL Pay",
                                message = "Live CoinGecko rate",
                            )
                        }
                        val nfcReady = remember(context) {
                            runCatching { NfcAdapter.getDefaultAdapter(context)?.isEnabled == true }
                                .getOrDefault(false)
                        }
                        // Broadcast live Solana Pay NDEF URI over Android NFC HCE Type-4 Tag
                        DisposableEffect(payUri) {
                            SolanaPayNfcService.setActiveSolanaPayUri(payUri)
                            onDispose { SolanaPayNfcService.setActiveSolanaPayUri(null) }
                        }
                        // Render QR bitmap off the main UI thread for 60fps transitions
                        val qrBitmap by produceState<Bitmap?>(initialValue = null, payUri) {
                            value = withContext(Dispatchers.Default) {
                                QrCodeGenerator.generateBitmap(payUri, 540)
                            }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(VigilPalette.SurfaceLow, RoundedCornerShape(VigilRadius.lg))
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            val bmp = qrBitmap
                            if (bmp != null) {
                                Box(
                                    modifier = Modifier
                                        .size(176.dp)
                                        .clip(RoundedCornerShape(VigilRadius.md))
                                        .background(Color.White)
                                        .padding(8.dp),
                                ) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = "Solana Pay QR",
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else {
                                Box(
                                    modifier = Modifier.size(176.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CircularProgressIndicator(color = VigilPalette.Volt, strokeWidth = 2.dp)
                                }
                            }
                            Text(
                                text = state.walletSkrDomain ?: shortAddress(receiveAddr),
                                color = VigilPalette.InkPrimary,
                                fontFamily = if (state.walletSkrDomain != null) VigilFonts.Display else VigilFonts.Mono,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    painter = painterResource(if (nfcReady) R.drawable.ic_nfc else R.drawable.ic_qr),
                                    contentDescription = null,
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (nfcReady) "Tap another phone (NFC) or scan QR" else "Scan QR with any Solana wallet",
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Surface(
                                color = VigilPalette.SurfaceLow,
                                shape = RoundedCornerShape(VigilRadius.md),
                                border = BorderStroke(1.dp, VigilPalette.Hairline),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                ) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        if (recipientInput.isEmpty()) {
                                            Text(
                                                text = "Send to .skr name or wallet address",
                                                color = VigilPalette.InkMuted,
                                                style = MaterialTheme.typography.bodyMedium,
                                            )
                                        }
                                        BasicTextField(
                                            value = recipientInput,
                                            onValueChange = { recipientInput = it },
                                            singleLine = true,
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Mono,
                                            ),
                                            cursorBrush = SolidColor(VigilPalette.Volt),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                    if (state.isResolvingSkr) {
                                        CircularProgressIndicator(
                                            color = VigilPalette.Volt,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    } else if (recipientInput.lowercase().endsWith(".skr")) {
                                        Text(
                                            text = "Find",
                                            color = VigilPalette.Volt,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.clickable { onScannedText(recipientInput) },
                                        )
                                    }
                                }
                            }

                            state.skrLookupFeedback?.let { fb ->
                                Text(
                                    text = fb,
                                    color = VigilPalette.InkSecondary,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }

                            val solToSend = if (selectedTokenSymbol == "SOL") convertedTokenAmt else {
                                val solFiat = fxTokens.firstOrNull { it.symbol == "SOL" }
                                    ?.prices?.get(selectedCurrency.uppercase())
                                    ?: state.market.solPriceUsd
                                if (solFiat > 0) fiatAmountVal / solFiat else 0.05
                            }

                            Surface(
                                color = if (state.walletAddress != null) VigilPalette.Volt else VigilPalette.SurfaceHigh,
                                shape = RoundedCornerShape(VigilRadius.sm),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .clip(RoundedCornerShape(VigilRadius.sm))
                                    .clickable(enabled = !state.isWalletBusy) {
                                        if (state.walletAddress == null) {
                                            onOpenVault()
                                        } else {
                                            val dest = recipientInput.ifBlank { state.walletAddress }
                                            onExecutePayment(dest, solToSend.coerceAtLeast(0.001), memoInput)
                                        }
                                    },
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_send),
                                        contentDescription = null,
                                        tint = if (state.walletAddress != null) VigilPalette.OnVolt else VigilPalette.InkPrimary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (state.walletAddress != null) {
                                            "Send ${String.format(Locale.US, "%.4f", solToSend)} SOL"
                                        } else {
                                            "Connect Wallet to Send"
                                        },
                                        color = if (state.walletAddress != null) VigilPalette.OnVolt else VigilPalette.InkPrimary,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }

                            if (state.activePayDraft != null) {
                                Text(
                                    text = "Clear request",
                                    color = VigilPalette.InkMuted,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier
                                        .align(Alignment.CenterHorizontally)
                                        .clickable {
                                            onClearPayDraft()
                                            recipientInput = ""
                                            memoInput = ""
                                        }
                                        .padding(6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            CoinGeckoFooter(modifier = Modifier.padding(horizontal = VigilSpacing.lg))
        }
    }
}

@Composable
private fun QuickChip(label: String, onClick: () -> Unit) {
    Surface(
        color = VigilPalette.SurfaceLow,
        shape = RoundedCornerShape(VigilRadius.xs),
        border = BorderStroke(1.dp, VigilPalette.Hairline),
        modifier = Modifier
            .clip(RoundedCornerShape(VigilRadius.xs))
            .clickable { onClick() },
    ) {
        Text(
            text = label,
            color = VigilPalette.InkPrimary,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
        )
    }
}

@Composable
private fun ApertureOverlayBrackets(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.padding(24.dp)) {
        val len = 26.dp.toPx()
        val shadowStroke = 5.2.dp.toPx()
        val stroke = 2.6.dp.toPx()
        val shadow = Color(0x9907080A)
        val color = VigilPalette.Volt

        val segments = listOf(
            Offset(0f, 0f) to Offset(len, 0f),
            Offset(0f, 0f) to Offset(0f, len),
            Offset(size.width, 0f) to Offset(size.width - len, 0f),
            Offset(size.width, 0f) to Offset(size.width, len),
            Offset(0f, size.height) to Offset(len, size.height),
            Offset(0f, size.height) to Offset(0f, size.height - len),
            Offset(size.width, size.height) to Offset(size.width - len, size.height),
            Offset(size.width, size.height) to Offset(size.width, size.height - len),
        )
        segments.forEach { (s, e) -> drawLine(shadow, s, e, shadowStroke, StrokeCap.Square) }
        segments.forEach { (s, e) -> drawLine(color, s, e, stroke, StrokeCap.Square) }
    }
}

@androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
@Composable
private fun CameraQrPreview(
    isScannerActive: Boolean,
    onQrDetected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember { BarcodeScanning.getClient() }
    var lastScanMs by remember { mutableStateOf(0L) }
    val activeState by rememberUpdatedState(isScannerActive)
    val callbackState by rememberUpdatedState(onQrDetected)

    var boundProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { boundProvider?.unbindAll() }
            boundProvider = null
            cameraExecutor.shutdown()
            scanner.close()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val previewView = PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener(
                {
                    runCatching {
                        val cameraProvider = providerFuture.get()
                        boundProvider = cameraProvider
                        val preview = Preview.Builder().build().also {
                            it.surfaceProvider = previewView.surfaceProvider
                        }
                        val analysis = ImageAnalysis.Builder()
                            .setTargetResolution(Size(960, 720))
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                        analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                            if (!activeState) {
                                imageProxy.close()
                                return@setAnalyzer
                            }
                            val mediaImage = imageProxy.image
                            if (mediaImage != null) {
                                val input = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees,
                                )
                                scanner.process(input)
                                    .addOnSuccessListener { barcodes ->
                                        val now = System.currentTimeMillis()
                                        val value = barcodes.firstOrNull()?.rawValue
                                        if (activeState && !value.isNullOrBlank() && now - lastScanMs > 2500L) {
                                            lastScanMs = now
                                            previewView.post { callbackState(value) }
                                        }
                                    }
                                    .addOnCompleteListener { imageProxy.close() }
                            } else {
                                imageProxy.close()
                            }
                        }
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(
                            lifecycleOwner,
                            CameraSelector.DEFAULT_BACK_CAMERA,
                            preview,
                            analysis,
                        )
                    }
                },
                ContextCompat.getMainExecutor(ctx),
            )
            previewView
        },
    )
}
