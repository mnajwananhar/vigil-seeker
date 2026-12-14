package com.vigilseeker.app.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.nfc.NfcAdapter
import android.nfc.cardemulation.CardEmulation
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.ReceivedPaymentNotice
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SplitBillSession
import com.vigilseeker.app.nfc.SolanaPayNfcService
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SplitBillMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

/**
 * Full-screen Receive QR, NFC Tap-to-Pay & Persistent Multi-Step Split Bill Tracker.
 * - Mode 0 (Standard QR): Request any SOL or USDC amount with live CoinGecko FX.
 * - Mode 1 (Split bill): Guided 2-step Split Bill wizard (Title, Tip/Tax, Address Book contacts,
 *   Equal penny-exact or Custom shares) + persistent live on-chain Solana Pay collection tracker.
 */
@Composable
fun VigilReceiveSheet(
    state: VigilUiState,
    defaultCurrencyCode: String = "USD",
    onDismiss: () -> Unit,
    onOpenWallet: () -> Unit,
    onCreateSplitSession: (SplitBillSession) -> Unit,
    onSelectSplitSession: (String?) -> Unit,
    onCheckSplitPayments: (sessionId: String, preferredReference: String?) -> Unit,
    onToggleSplitCashPaid: (sessionId: String, referencePubkey: String) -> Unit,
    onDeleteSplitSession: (String) -> Unit,
    onPollStandardReceive: (referencePubkey: String, sinceMs: Long, expectedSymbol: String) -> Unit = { _, _, _ -> },
    onClearReceivedNotice: () -> Unit = {},
    onRestoreNfcReader: () -> Unit = {},
    onCopyFeedback: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val appCtx = remember(ctx) { ctx.applicationContext }
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestCopyFeedback by rememberUpdatedState(onCopyFeedback)
    val latestPollStandardReceive by rememberUpdatedState(onPollStandardReceive)
    val latestRestoreNfcReader by rememberUpdatedState(onRestoreNfcReader)

    var activeMode by remember { mutableIntStateOf(0) } // 0 = Standard QR, 1 = Split bill
    var selectedCurrency by remember(defaultCurrencyCode) { mutableStateOf(defaultCurrencyCode) }
    var requestTokenIsUsdc by remember { mutableStateOf(false) }
    var fiatInput by remember { mutableStateOf("") }
    var appliedCurrency by remember(defaultCurrencyCode) { mutableStateOf(defaultCurrencyCode) }
    var appliedTokenIsUsdc by remember { mutableStateOf(false) }
    var appliedFiatInput by remember { mutableStateOf("") }
    var editingRequestAmount by remember { mutableStateOf(false) }
    var splitActiveSolanaPayUri by remember { mutableStateOf<String?>(null) }
    var requestGenerationNonce by remember { mutableIntStateOf(0) }

    val solPriceUsd = state.market.solPriceUsd.takeIf { it > 0.0 } ?: 140.0
    val solFx = state.fxRates.tokens.firstOrNull { it.symbol.equals("SOL", ignoreCase = true) }

    fun resolveFiatPerUsd(codeRaw: String): Double {
        val code = codeRaw.uppercase(Locale.US)
        return when {
            code == "USD" -> 1.0
            (state.usdToFiatRates[code] ?: 0.0) > 0.0 -> state.usdToFiatRates.getValue(code)
            else -> {
                val solInFiat = solFx?.prices?.get(code) ?: 0.0
                if (solInFiat > 0.0 && solPriceUsd > 0.0) solInFiat / solPriceUsd else 1.0
            }
        }
    }

    val draftFiatPerUsd = remember(selectedCurrency, state.usdToFiatRates, solFx, solPriceUsd) {
        resolveFiatPerUsd(selectedCurrency)
    }
    val appliedFiatPerUsd = remember(appliedCurrency, state.usdToFiatRates, solFx, solPriceUsd) {
        resolveFiatPerUsd(appliedCurrency)
    }

    val draftFiatVal = fiatInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    val draftUsdVal = if (draftFiatPerUsd > 0.0 && draftFiatVal > 0.0) draftFiatVal / draftFiatPerUsd else 0.0
    val draftTokenAmt = remember(draftUsdVal, requestTokenIsUsdc, solPriceUsd) {
        if (draftUsdVal <= 0.0) 0.0
        else if (requestTokenIsUsdc) {
            BigDecimal.valueOf(draftUsdVal).setScale(2, RoundingMode.HALF_UP).toDouble()
        } else {
            BigDecimal.valueOf(draftUsdVal / solPriceUsd).setScale(5, RoundingMode.HALF_UP).toDouble()
        }
    }

    val fiatAmountVal = appliedFiatInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    val totalUsdVal = if (appliedFiatPerUsd > 0.0 && fiatAmountVal > 0.0) fiatAmountVal / appliedFiatPerUsd else 0.0
    val standardTokenAmt = remember(totalUsdVal, appliedTokenIsUsdc, solPriceUsd) {
        if (totalUsdVal <= 0.0) 0.0
        else if (appliedTokenIsUsdc) {
            BigDecimal.valueOf(totalUsdVal).setScale(2, RoundingMode.HALF_UP).toDouble()
        } else {
            BigDecimal.valueOf(totalUsdVal / solPriceUsd).setScale(5, RoundingMode.HALF_UP).toDouble()
        }
    }

    val walletAddr = state.walletAddress
    val standardReferencePubkey = remember(
        walletAddr,
        standardTokenAmt,
        appliedTokenIsUsdc,
        state.solanaCluster,
        requestGenerationNonce,
    ) {
        if (walletAddr != null) SolanaRpcClient.generateSolanaPayReferencePubkey() else null
    }
    val standardRequestOpenedAtMs = remember(standardReferencePubkey) { System.currentTimeMillis() }

    val standardReceiveUri = remember(
        walletAddr,
        standardTokenAmt,
        appliedTokenIsUsdc,
        standardReferencePubkey,
        state.walletSkrDomain,
        state.solanaCluster,
    ) {
        walletAddr?.let { addr ->
            val usdcMint = if (state.solanaCluster == "devnet") {
                SolanaRpcClient.DEVNET_USDC_MINT
            } else {
                VigilViewModel.USDC_MINT
            }
            QrCodeGenerator.buildSolanaPayUri(
                recipient = addr,
                amountSol = standardTokenAmt.takeIf { it > 0.0 },
                splTokenMint = if (appliedTokenIsUsdc && standardTokenAmt > 0.0) usdcMint else null,
                referencePubkey = standardReferencePubkey,
                label = state.walletSkrDomain ?: "VIGIL Seeker Pay",
                message = null,
            )
        }
    }

    val standardShareLink = remember(
        walletAddr,
        standardTokenAmt,
        appliedTokenIsUsdc,
        standardReferencePubkey,
        fiatAmountVal,
        appliedCurrency,
        state.walletSkrDomain,
        state.solanaCluster,
        state.proxyUrl,
    ) {
        if (walletAddr != null && standardTokenAmt > 0.0) {
            SplitBillMath.buildShareablePayUrl(
                recipientWallet = walletAddr,
                tokenAmount = standardTokenAmt,
                tokenSymbol = if (appliedTokenIsUsdc) "USDC" else "SOL",
                referencePubkey = standardReferencePubkey,
                billTitle = state.walletSkrDomain ?: "Payment Request",
                fiatDisplay = if (fiatAmountVal > 0.0) PriceFormatter.formatFiatAmount(fiatAmountVal, appliedCurrency) else null,
                cluster = state.solanaCluster,
                baseUrl = state.proxyUrl,
            )
        } else {
            walletAddr
        }
    }

    // Lifecycle-aware On-Chain Incoming Payment Poller (pauses automatically on background/lock; 0 CoinGecko calls)
    LaunchedEffect(
        lifecycleOwner,
        walletAddr,
        activeMode,
        editingRequestAmount,
        standardReferencePubkey,
        appliedTokenIsUsdc,
        standardTokenAmt,
        state.solanaCluster,
        state.isAppLocked,
        state.lastReceivedPaymentNotice?.signatureBase58,
    ) {
        if (walletAddr == null ||
            activeMode != 0 ||
            editingRequestAmount ||
            state.isAppLocked ||
            standardReferencePubkey == null ||
            state.lastReceivedPaymentNotice != null
        ) {
            return@LaunchedEffect
        }
        val expectedSym = if (appliedTokenIsUsdc && standardTokenAmt > 0.0) "USDC" else "SOL"
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            delay(500L)
            while (isActive) {
                latestPollStandardReceive(standardReferencePubkey, standardRequestOpenedAtMs, expectedSym)
                delay(3_200L)
            }
        }
    }

    val activeNfcUri = when {
        state.isAppLocked -> null
        activeMode == 0 && state.lastReceivedPaymentNotice != null -> null
        activeMode == 1 -> splitActiveSolanaPayUri
        else -> standardReceiveUri
    }
    val nfcAdapter = remember(appCtx) { runCatching { NfcAdapter.getDefaultAdapter(appCtx) }.getOrNull() }
    val isNfcReady = nfcAdapter != null && nfcAdapter.isEnabled
    val hostActivity = remember(ctx) {
        var cur: Context? = ctx
        while (cur is ContextWrapper && cur !is Activity) {
            cur = cur.baseContext
        }
        cur as? Activity
    }
    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }

    DisposableEffect(lifecycleOwner, activeNfcUri, hostActivity, isNfcReady, state.isAppLocked) {
        val cleanUri = activeNfcUri?.takeIf { it.isNotBlank() && !state.isAppLocked }

        fun activateHce() {
            SolanaPayNfcService.setActiveSolanaPayUri(cleanUri)
            if (cleanUri != null) {
                SolanaPayNfcService.setOnNdefDeliveredListener {
                    mainHandler.post {
                        HapticEngine.pulseConfirm(appCtx)
                        latestCopyFeedback("NFC tap read by payer")
                    }
                }
                if (isNfcReady && hostActivity != null && nfcAdapter != null) {
                    runCatching {
                        nfcAdapter.disableForegroundDispatch(hostActivity)
                        CardEmulation.getInstance(nfcAdapter).setPreferredService(
                            hostActivity,
                            ComponentName(hostActivity, SolanaPayNfcService::class.java),
                        )
                    }
                }
            } else {
                SolanaPayNfcService.setOnNdefDeliveredListener(null)
                if (hostActivity != null && nfcAdapter != null) {
                    runCatching { CardEmulation.getInstance(nfcAdapter).unsetPreferredService(hostActivity) }
                }
            }
        }

        fun deactivateHce() {
            mainHandler.removeCallbacksAndMessages(null)
            SolanaPayNfcService.setActiveSolanaPayUri(null)
            SolanaPayNfcService.setOnNdefDeliveredListener(null)
            if (hostActivity != null && nfcAdapter != null) {
                runCatching { CardEmulation.getInstance(nfcAdapter).unsetPreferredService(hostActivity) }
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            activateHce()
        } else {
            deactivateHce()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> activateHce()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> deactivateHce()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            deactivateHce()
            latestRestoreNfcReader()
        }
    }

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

    val activeReceivedNotice = if (activeMode == 0) state.lastReceivedPaymentNotice else null

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            if (activeReceivedNotice != null) {
                // Full-screen Receive Receipt matching SendReceiptStep 1:1 (Warm Matte Carbon + Signal Vermilion)
                val unitPriceUsd = when {
                    activeReceivedNotice.assetSymbol.equals("SOL", ignoreCase = true) -> solPriceUsd
                    activeReceivedNotice.assetSymbol.equals("USDC", ignoreCase = true) ||
                        activeReceivedNotice.assetSymbol.equals("USDT", ignoreCase = true) -> 1.0
                    else -> 0.0
                }
                val fiatStr = if (unitPriceUsd > 0.0) {
                    PriceFormatter.formatDisplayPrice(
                        usdPrice = activeReceivedNotice.amount * unitPriceUsd,
                        currency = state.displayCurrency,
                        usdToFiatRate = state.usdToDisplayRate,
                    )
                } else {
                    ""
                }
                ReceivePaymentReceiptView(
                    notice = activeReceivedNotice,
                    fiatFormatted = fiatStr,
                    onCopyFeedback = onCopyFeedback,
                    onNewRequest = {
                        HapticEngine.pulseTick(ctx)
                        onClearReceivedNotice()
                        requestGenerationNonce += 1
                    },
                    onDone = onDismiss,
                )
            } else {
                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                    VigilSubScreenHeader(
                        title = "Receive",
                        subtitle = if (state.solanaCluster == "devnet") {
                            "Solana Devnet address, QR & split bill"
                        } else {
                            "Solana Pay QR, NFC tap & live split bill"
                        },
                        onBack = onDismiss,
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {

            if (walletAddr == null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 44.dp, bottom = 24.dp, start = 16.dp, end = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VexMascot(mood = VexMood.CALM, size = 108.dp)
                    Text(
                        text = "Connect wallet to receive",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Generate your Solana Pay QR code or split a bill with live on-chain verification.",
                        color = VigilPalette.InkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenWallet()
                        },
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
                VigilEditorialTabs(
                    tabs = listOf("Standard QR", "Split bill"),
                    selectedIndex = activeMode,
                    onSelect = { idx ->
                        HapticEngine.pulseTick(ctx)
                        activeMode = idx
                        editingRequestAmount = false
                        if (idx != 0) onClearReceivedNotice()
                    },
                    scrollable = false,
                )

                val shouldRenderQr = activeMode == 0 && !editingRequestAmount && state.lastReceivedPaymentNotice == null
                val qrBitmap by produceState<Bitmap?>(
                    initialValue = null,
                    key1 = if (shouldRenderQr) standardReceiveUri else null,
                ) {
                    value = if (!shouldRenderQr || standardReceiveUri == null) {
                        null
                    } else {
                        withContext(Dispatchers.Default) {
                            QrCodeGenerator.generateBitmap(standardReceiveUri, sizePx = 560)
                        }
                    }
                }
                val qrImageBitmap = remember(qrBitmap) { qrBitmap?.asImageBitmap() }

                if (activeMode == 0) {
                    // ---- MODE 0: STANDARD QR ----
                    AnimatedVisibility(
                        visible = !editingRequestAmount,
                        enter = fadeIn(tween(150)) + expandVertically(tween(170)),
                        exit = fadeOut(tween(110)) + shrinkVertically(tween(140)),
                    ) {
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
                                if (qrImageBitmap != null) {
                                    Image(
                                        bitmap = qrImageBitmap,
                                        contentDescription = "Solana Pay QR code",
                                        modifier = Modifier.size(220.dp),
                                    )
                                } else {
                                    Box(modifier = Modifier.size(220.dp), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = VigilPalette.Volt)
                                    }
                                }
                                if (fiatAmountVal > 0.0 && standardTokenAmt > 0.0) {
                                    val unitSym = if (appliedTokenIsUsdc) "USDC" else "SOL"
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = PriceFormatter.formatFiatAmount(fiatAmountVal, appliedCurrency),
                                            color = Color(0xFF141311),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = "${PriceFormatter.formatTokenQty(standardTokenAmt)} $unitSym",
                                            color = Color(0xFF5A554E),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium,
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "Any SOL or SPL token",
                                        color = Color(0xFF5A554E),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                    )
                                }
                                Text(
                                    text = walletAddr,
                                    color = Color(0xFF5A554E),
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 10.sp,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }

                    // Inline Expandable Request Amount Card
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        HapticEngine.pulseTick(ctx)
                                        if (editingRequestAmount) {
                                            appliedFiatInput = fiatInput
                                            appliedCurrency = selectedCurrency
                                            appliedTokenIsUsdc = requestTokenIsUsdc
                                            onClearReceivedNotice()
                                        }
                                        editingRequestAmount = !editingRequestAmount
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                val unitSym = if (appliedTokenIsUsdc) "USDC" else "SOL"
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = "Request specific amount (optional)",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 11.sp,
                                    )
                                    Text(
                                        text = if (fiatAmountVal > 0.0 && standardTokenAmt > 0.0) {
                                            "${PriceFormatter.formatFiatAmount(fiatAmountVal, appliedCurrency)} (${PriceFormatter.formatTokenQty(standardTokenAmt)} $unitSym)"
                                        } else {
                                            "Set amount in fiat for SOL or USDC"
                                        },
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = if (editingRequestAmount) "Done" else "Edit",
                                    color = VigilPalette.Volt,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }

                            AnimatedVisibility(
                                visible = editingRequestAmount,
                                enter = fadeIn(tween(150)) + expandVertically(tween(170)),
                                exit = fadeOut(tween(110)) + shrinkVertically(tween(140)),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    // Settlement Token Choice (SOL vs USDC)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf(false to "Receive SOL", true to "Receive USDC").forEach { (isUsdc, label) ->
                                            val sel = requestTokenIsUsdc == isUsdc
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = if (sel) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                                border = if (sel) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.6f)) else null,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(38.dp)
                                                    .vigilPressable(scaleDown = 0.96f) { requestTokenIsUsdc = isUsdc },
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Text(
                                                        text = label,
                                                        color = if (sel) VigilPalette.Volt else VigilPalette.InkSecondary,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    FiatCurrencyChipsRow(
                                        selectedCurrency = selectedCurrency,
                                        hasInput = fiatInput.isNotEmpty(),
                                        onSelectCurrency = { cur ->
                                            selectedCurrency = cur.code
                                            if (cur.zeroDecimal && fiatInput.contains(".")) {
                                                fiatInput = fiatInput.substringBefore(".")
                                            }
                                        },
                                        onClear = { fiatInput = "" },
                                    )

                                    val curMeta = DisplayCurrency.fromCode(selectedCurrency)
                                    val unitSym = if (requestTokenIsUsdc) "USDC" else "SOL"
                                    Text(
                                        text = "${curMeta.symbol}${formatReceiveFiatInput(fiatInput, curMeta.code)}",
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 36.sp,
                                    )
                                    Text(
                                        text = if (draftTokenAmt > 0.0) {
                                            "≈ ${PriceFormatter.formatTokenQty(draftTokenAmt)} $unitSym"
                                        } else {
                                            "Any amount"
                                        },
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 13.sp,
                                    )

                                    VigilNumericKeypad(
                                        onDigit = ::appendFiatDigit,
                                        onBackspace = ::deleteFiatDigit,
                                    )

                                    Button(
                                        onClick = {
                                            appliedFiatInput = fiatInput
                                            appliedCurrency = selectedCurrency
                                            appliedTokenIsUsdc = requestTokenIsUsdc
                                            onClearReceivedNotice()
                                            editingRequestAmount = false
                                        },
                                        modifier = Modifier.fillMaxWidth().height(48.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = VigilPalette.Volt,
                                            contentColor = VigilPalette.OnVolt,
                                        ),
                                    ) {
                                        Text("Apply to QR code", fontSize = 14.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Standard QR Copy & Share Action Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .vigilPressable(scaleDown = 0.97f, haptic = false) {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("VIGIL payment link", standardShareLink ?: walletAddr))
                                    HapticEngine.pulseConfirm(ctx)
                                    onCopyFeedback(
                                        if (fiatAmountVal > 0.0) "Copied clickable payment link" else "Wallet address copied",
                                    )
                                },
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
                                Text(
                                    text = if (fiatAmountVal > 0.0) "Copy link" else "Copy address",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .vigilPressable(scaleDown = 0.97f) {
                                    val shareText = if (fiatAmountVal > 0.0 && standardShareLink != null) {
                                        val sym = if (appliedTokenIsUsdc) "USDC" else "SOL"
                                        val fiatLabel = PriceFormatter.formatFiatAmount(fiatAmountVal, appliedCurrency)
                                        "Payment request: $fiatLabel (${PriceFormatter.formatTokenQty(standardTokenAmt)} $sym)\n\nPay on Solana:\n$standardShareLink"
                                    } else {
                                        walletAddr
                                    }
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    runCatching { ctx.startActivity(Intent.createChooser(share, "Share payment request")) }
                                },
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
                                        text = "Hold NFC-enabled phones back-to-back to beam this Solana Pay request.",
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                    )
                                }
                            }
                        }
                    }
                } else {
                    // ---- MODE 1: PERSISTENT MULTI-STEP SPLIT BILL EXPERIENCE ----
                    SplitBillExperience(
                        state = state,
                        walletAddr = walletAddr,
                        defaultCurrencyCode = defaultCurrencyCode,
                        isNfcReady = isNfcReady,
                        onCreateSession = onCreateSplitSession,
                        onSelectSession = onSelectSplitSession,
                        onCheckPaymentsNow = onCheckSplitPayments,
                        onToggleCashPaid = onToggleSplitCashPaid,
                        onDeleteSession = onDeleteSplitSession,
                        onActiveSolanaPayUriChanged = { splitActiveSolanaPayUri = it },
                        onFeedback = onCopyFeedback,
                    )
                }
            }

                CoinGeckoFooter()
                Spacer(Modifier.height(10.dp))
                }
            }
        }
    }
}

/**
 * Full-screen Receive confirmation receipt aligned 1:1 with SendReceiptStep:
 * Warm Matte Carbon surfaces, VexMascot SAFE badge, InkPrimary hero numeral,
 * restrained emerald status pill, hairline-divided ledger, and Signal Vermilion primary CTA.
 */
@Composable
private fun ReceivePaymentReceiptView(
    notice: ReceivedPaymentNotice,
    fiatFormatted: String,
    onCopyFeedback: (String) -> Unit,
    onNewRequest: () -> Unit,
    onDone: () -> Unit,
) {
    val ctx = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    var popped by remember(notice.signatureBase58) { mutableStateOf(false) }
    LaunchedEffect(notice.signatureBase58) { popped = true }
    val badgeScale by animateFloatAsState(
        targetValue = if (popped) 1f else 0.72f,
        animationSpec = if (reducedMotion) tween(0) else spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "receive_receipt_scale",
    )

    val formattedCluster = when {
        notice.cluster.contains("devnet", ignoreCase = true) -> "Solana Devnet"
        notice.cluster.contains("mainnet", ignoreCase = true) -> "Solana Mainnet"
        else -> notice.cluster.ifBlank { "Solana Mainnet" }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = badgeScale
                    scaleY = badgeScale
                },
                contentAlignment = Alignment.Center,
            ) {
                VexMascot(mood = VexMood.SAFE, size = 92.dp)
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "+${PriceFormatter.formatTokenQty(notice.amount)} ${notice.assetSymbol}",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (fiatFormatted.isNotBlank()) {
                    Text(
                        text = fiatFormatted,
                        color = VigilPalette.InkSecondary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = VigilPalette.Safe.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = "Payment received",
                        color = VigilPalette.Safe,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }

            // Receipt Details Card (Warm Matte Carbon SurfaceLow, hairline dividers)
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ReceiveLedgerRow(label = "From", value = notice.senderLabel)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    ReceiveLedgerRow(label = "Network", value = formattedCluster)
                    if (!notice.memo.isNullOrBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        ReceiveLedgerRow(label = "Note", value = notice.memo)
                    }
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Solana transaction", notice.signatureBase58))
                                HapticEngine.pulseConfirm(ctx)
                                onCopyFeedback("Transaction signature copied")
                            },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Signature", color = VigilPalette.InkMuted, fontSize = 13.sp)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = PriceFormatter.shortAddress(notice.signatureBase58, 6, 6),
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Mono,
                                fontSize = 12.5.sp,
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_copy),
                                contentDescription = "Copy signature",
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
            }

            // Share & Solscan Action Row (48.dp SurfaceMid, 14.dp radius — matches SendReceiptStep)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .vigilPressable(scaleDown = 0.97f) {
                            val summary = buildString {
                                append("Received +${PriceFormatter.formatTokenQty(notice.amount)} ${notice.assetSymbol}")
                                if (fiatFormatted.isNotBlank()) append(" ($fiatFormatted)")
                                append(" on $formattedCluster\n")
                                append("From: ${notice.senderLabel}\n")
                                append("Solscan: ${notice.explorerUrl}")
                            }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            runCatching { ctx.startActivity(Intent.createChooser(share, "Share payment receipt")) }
                        },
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
                        Text("Share receipt", color = VigilPalette.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceMid,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .vigilPressable(scaleDown = 0.97f) {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(notice.explorerUrl)))
                            }
                        },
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
                        Spacer(Modifier.width(7.dp))
                        Text("Solscan", color = VigilPalette.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .vigilPressable(scaleDown = 0.98f) { onNewRequest() },
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "New receive request",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
        }

        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VigilPalette.Volt,
                contentColor = VigilPalette.OnVolt,
            ),
        ) {
            Text("Done", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ReceiveLedgerRow(
    label: String,
    value: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, color = VigilPalette.InkMuted, fontSize = 13.sp)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            color = VigilPalette.InkPrimary,
            fontFamily = VigilFonts.Body,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

@Composable
internal fun FiatCurrencyChipsRow(
    selectedCurrency: String,
    hasInput: Boolean,
    onSelectCurrency: (DisplayCurrency) -> Unit,
    onClear: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        DisplayCurrency.entries.forEach { cur ->
            val selected = selectedCurrency.equals(cur.code, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (selected) VigilPalette.Volt else VigilPalette.SurfaceMid,
                modifier = Modifier.vigilPressable(scaleDown = 0.95f) { onSelectCurrency(cur) },
            ) {
                Text(
                    text = cur.code,
                    color = if (selected) VigilPalette.OnVolt else VigilPalette.InkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
        if (hasInput) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = VigilPalette.SurfaceMid,
                modifier = Modifier.vigilPressable(scaleDown = 0.95f) { onClear() },
            ) {
                Text(
                    text = "Clear",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                )
            }
        }
    }
}

internal fun formatReceiveFiatInput(raw: String, currency: String): String {
    if (raw.isEmpty()) return "0"
    val parts = raw.split(".")
    val intPart = parts.firstOrNull().orEmpty()
    val grouped = intPart.reversed().chunked(3).joinToString(
        separator = if (currency == "IDR" || currency == "EUR") "." else ",",
    ).reversed()
    return if (parts.size > 1) {
        val decSep = if (currency == "EUR") "," else "."
        "$grouped$decSep${parts[1]}"
    } else {
        grouped
    }
}
