package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.nfc.NfcAdapter
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SplitBillSession
import com.vigilseeker.app.nfc.SolanaPayNfcService
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SplitBillMath
import kotlinx.coroutines.Dispatchers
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
    onCopyFeedback: (String) -> Unit,
) {
    val ctx = LocalContext.current
    var activeMode by remember { mutableIntStateOf(0) } // 0 = Standard QR, 1 = Split bill
    var selectedCurrency by remember(defaultCurrencyCode) { mutableStateOf(defaultCurrencyCode) }
    var requestTokenIsUsdc by remember { mutableStateOf(false) }
    var fiatInput by remember { mutableStateOf("") }
    var editingRequestAmount by remember { mutableStateOf(false) }
    var splitActiveSolanaPayUri by remember { mutableStateOf<String?>(null) }

    val solPriceUsd = state.market.solPriceUsd.takeIf { it > 0.0 } ?: 140.0
    val solFx = state.fxRates.tokens.firstOrNull { it.symbol.equals("SOL", ignoreCase = true) }
    val fiatPerUsd = remember(selectedCurrency, state.usdToFiatRates, solFx, solPriceUsd) {
        val code = selectedCurrency.uppercase(Locale.US)
        when {
            code == "USD" -> 1.0
            (state.usdToFiatRates[code] ?: 0.0) > 0.0 -> state.usdToFiatRates.getValue(code)
            else -> {
                val solInFiat = solFx?.prices?.get(code) ?: 0.0
                if (solInFiat > 0.0 && solPriceUsd > 0.0) solInFiat / solPriceUsd else 1.0
            }
        }
    }

    val fiatAmountVal = fiatInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    val totalUsdVal = if (fiatPerUsd > 0.0 && fiatAmountVal > 0.0) fiatAmountVal / fiatPerUsd else 0.0

    val standardTokenAmt = remember(totalUsdVal, requestTokenIsUsdc, solPriceUsd) {
        if (totalUsdVal <= 0.0) 0.0
        else if (requestTokenIsUsdc) {
            BigDecimal.valueOf(totalUsdVal).setScale(2, RoundingMode.HALF_UP).toDouble()
        } else {
            BigDecimal.valueOf(totalUsdVal / solPriceUsd).setScale(5, RoundingMode.HALF_UP).toDouble()
        }
    }

    val walletAddr = state.walletAddress
    val standardReceiveUri = remember(
        walletAddr,
        standardTokenAmt,
        requestTokenIsUsdc,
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
                splTokenMint = if (requestTokenIsUsdc && standardTokenAmt > 0.0) usdcMint else null,
                label = state.walletSkrDomain ?: "VIGIL Seeker Pay",
                message = null,
            )
        }
    }

    val standardShareLink = remember(
        walletAddr,
        standardTokenAmt,
        requestTokenIsUsdc,
        fiatAmountVal,
        selectedCurrency,
        state.walletSkrDomain,
        state.solanaCluster,
        state.proxyUrl,
    ) {
        if (walletAddr != null && standardTokenAmt > 0.0) {
            SplitBillMath.buildShareablePayUrl(
                recipientWallet = walletAddr,
                tokenAmount = standardTokenAmt,
                tokenSymbol = if (requestTokenIsUsdc) "USDC" else "SOL",
                billTitle = state.walletSkrDomain ?: "Payment Request",
                fiatDisplay = if (fiatAmountVal > 0.0) PriceFormatter.formatFiatAmount(fiatAmountVal, selectedCurrency) else null,
                cluster = state.solanaCluster,
                baseUrl = state.proxyUrl,
            )
        } else {
            walletAddr
        }
    }

    val activeNfcUri = if (activeMode == 1) splitActiveSolanaPayUri else standardReceiveUri
    val nfcAdapter = remember(ctx) { runCatching { NfcAdapter.getDefaultAdapter(ctx) }.getOrNull() }
    val isNfcReady = nfcAdapter != null && nfcAdapter.isEnabled

    DisposableEffect(activeNfcUri) {
        if (!activeNfcUri.isNullOrBlank()) {
            SolanaPayNfcService.setActiveSolanaPayUri(activeNfcUri)
        } else {
            SolanaPayNfcService.setActiveSolanaPayUri(null)
        }
        onDispose { SolanaPayNfcService.setActiveSolanaPayUri(null) }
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

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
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
                    },
                    scrollable = false,
                )

                val qrBitmap by produceState<Bitmap?>(initialValue = null, key1 = standardReceiveUri) {
                    value = withContext(Dispatchers.Default) {
                        standardReceiveUri?.let { QrCodeGenerator.generateBitmap(it, sizePx = 560) }
                    }
                }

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
                                if (fiatAmountVal > 0.0 && standardTokenAmt > 0.0) {
                                    val unitSym = if (requestTokenIsUsdc) "USDC" else "SOL"
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = PriceFormatter.formatFiatAmount(fiatAmountVal, selectedCurrency),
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
                                        editingRequestAmount = !editingRequestAmount
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                val unitSym = if (requestTokenIsUsdc) "USDC" else "SOL"
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "Request specific amount (optional)",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 11.sp,
                                    )
                                    Text(
                                        text = if (fiatAmountVal > 0.0 && standardTokenAmt > 0.0) {
                                            "${PriceFormatter.formatFiatAmount(fiatAmountVal, selectedCurrency)} (${PriceFormatter.formatTokenQty(standardTokenAmt)} $unitSym)"
                                        } else {
                                            "Set amount in fiat -> SOL or USDC"
                                        },
                                        color = VigilPalette.InkPrimary,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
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
                                        text = if (standardTokenAmt > 0.0) {
                                            "≈ ${PriceFormatter.formatTokenQty(standardTokenAmt)} $unitSym"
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
                                        onClick = { editingRequestAmount = false },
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
                                        val sym = if (requestTokenIsUsdc) "USDC" else "SOL"
                                        val fiatLabel = PriceFormatter.formatFiatAmount(fiatAmountVal, selectedCurrency)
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
