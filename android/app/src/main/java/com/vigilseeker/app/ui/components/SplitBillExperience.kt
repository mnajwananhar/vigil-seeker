package com.vigilseeker.app.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.VigilViewModel
import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SplitBillMode
import com.vigilseeker.app.data.SplitBillParticipant
import com.vigilseeker.app.data.SplitBillSession
import com.vigilseeker.app.data.SplitPaymentStatus
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.QrCodeGenerator
import com.vigilseeker.app.util.SplitBillMath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.util.Locale

private enum class SplitStage {
    SAVED_LIST,
    STEP_AMOUNT,
    STEP_PEOPLE,
    TRACKER,
}

private val BILL_PRESET_TITLES = listOf("Dinner", "Coffee", "Drinks", "Trip", "Groceries")
private val TIP_PRESETS = listOf(0, 10, 15, 20)

/**
 * Production Fintech Split Bill Flow (Revolut / Monzo / Splitwise x Solana Pay):
 * - Persistent sessions stored across app restarts (`state.splitBillSessions`)
 * - Guided 2-step setup: Step 1 (Bill title, currency, tip/tax, keypad total) -> Step 2 (People,
 *   Address Book chips, Equal penny-exact or Custom exact amounts with live remaining check)
 * - Live On-Chain Collection Tracker: per-person unique Ed25519 Solana Pay reference QR + NFC,
 *   1-tap WhatsApp/Telegram request share, manual Cash mark-paid with undo, and Solscan proof links.
 */
@Composable
fun SplitBillExperience(
    state: VigilUiState,
    walletAddr: String,
    defaultCurrencyCode: String,
    isNfcReady: Boolean,
    onCreateSession: (SplitBillSession) -> Unit,
    onSelectSession: (String?) -> Unit,
    onCheckPaymentsNow: (sessionId: String, preferredReference: String?) -> Unit,
    onToggleCashPaid: (sessionId: String, referencePubkey: String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onActiveSolanaPayUriChanged: (String?) -> Unit,
    onFeedback: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val relevantSessions = remember(state.splitBillSessions, walletAddr, state.solanaCluster) {
        state.splitBillSessions.filter {
            it.hostWalletAddress == walletAddr && it.cluster == state.solanaCluster
        }
    }
    val activeSession = remember(relevantSessions, state.activeSplitBillId) {
        state.activeSplitBillId?.let { id -> relevantSessions.firstOrNull { it.id == id } }
    }

    var stage by remember(activeSession?.id) {
        mutableStateOf(
            when {
                activeSession != null -> SplitStage.TRACKER
                relevantSessions.isNotEmpty() -> SplitStage.SAVED_LIST
                else -> SplitStage.STEP_AMOUNT
            },
        )
    }

    // ---- Draft State (Step 1 + Step 2) ----
    var billTitle by remember { mutableStateOf("Dinner") }
    var selectedCurrency by remember(defaultCurrencyCode) { mutableStateOf(defaultCurrencyCode) }
    var settleInUsdc by remember { mutableStateOf(true) }
    var subtotalInput by remember { mutableStateOf("") }
    var tipPercent by remember { mutableIntStateOf(0) }

    var splitMode by remember { mutableStateOf(SplitBillMode.EQUAL) }
    var peopleCount by remember { mutableIntStateOf(3) }
    var includeHostShare by remember { mutableStateOf(true) }
    var personNames by remember {
        mutableStateOf(listOf("You", "Friend 1", "Friend 2"))
    }
    var customInputs by remember {
        mutableStateOf(listOf("", "", ""))
    }

    // Selected unpaid friend index in Step 3 Tracker
    var focusedParticipantRef by remember(activeSession?.id) {
        mutableStateOf(activeSession?.collectableParticipants?.firstOrNull { !it.isPaid }?.referencePubkey)
    }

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

    val subtotalBd = remember(subtotalInput) {
        subtotalInput.trim().replace(",", ".").toBigDecimalOrNull()?.takeIf { it > BigDecimal.ZERO } ?: BigDecimal.ZERO
    }
    val grandTotalBd = remember(subtotalBd, tipPercent, selectedCurrency) {
        SplitBillMath.computeTotalWithTip(subtotalBd, tipPercent, selectedCurrency)
    }
    val grandTotalToken = remember(grandTotalBd, fiatPerUsd, settleInUsdc, solPriceUsd) {
        SplitBillMath.fiatToTokenAmount(grandTotalBd, fiatPerUsd, settleInUsdc, solPriceUsd)
    }
    val unitSym = if (settleInUsdc) "USDC" else "SOL"

    // Keep names & custom share arrays synchronized with peopleCount & includeHostShare
    fun syncParticipantLists(targetCount: Int, hostIncluded: Boolean, resetCustomToEqual: Boolean = false) {
        val safeCount = targetCount.coerceIn(2, 12)
        val nextNames = List(safeCount) { idx ->
            if (hostIncluded && idx == 0) {
                "You"
            } else {
                val prev = personNames.getOrNull(idx)
                val friendNum = if (hostIncluded) idx else idx + 1
                if (prev.isNullOrBlank() || prev == "You") "Friend $friendNum" else prev
            }
        }
        personNames = nextNames
        if (resetCustomToEqual || customInputs.size != safeCount) {
            val eqShares = SplitBillMath.splitEqually(grandTotalBd, safeCount, selectedCurrency)
            customInputs = List(safeCount) { idx ->
                if (!resetCustomToEqual && idx < customInputs.size && customInputs[idx].isNotBlank()) {
                    customInputs[idx]
                } else if (grandTotalBd > BigDecimal.ZERO) {
                    SplitBillMath.formatInputNumber(eqShares[idx], selectedCurrency)
                } else {
                    ""
                }
            }
        }
    }

    fun resetDraft() {
        billTitle = "Dinner"
        subtotalInput = ""
        tipPercent = 0
        splitMode = SplitBillMode.EQUAL
        peopleCount = 3
        includeHostShare = true
        personNames = listOf("You", "Friend 1", "Friend 2")
        customInputs = listOf("", "", "")
    }

    fun appendSubtotalDigit(key: String) {
        val current = subtotalInput
        val curMeta = DisplayCurrency.fromCode(selectedCurrency)
        if (key == ".") {
            if (curMeta.zeroDecimal || current.contains(".")) return
            subtotalInput = if (current.isEmpty()) "0." else "$current."
            return
        }
        if (current == "0") {
            subtotalInput = key
            return
        }
        val dotIdx = current.indexOf('.')
        if (dotIdx >= 0 && current.length - dotIdx - 1 >= 2) return
        if (current.length >= 10) return
        subtotalInput = current + key
    }

    fun backspaceSubtotalDigit() {
        subtotalInput = if (subtotalInput.length <= 1) "" else subtotalInput.dropLast(1)
    }

    // Resolve active participant + live Solana Pay URI when in TRACKER stage
    val trackerSession = if (stage == SplitStage.TRACKER) activeSession else null
    val focusedParticipant = remember(trackerSession, focusedParticipantRef) {
        val collectable = trackerSession?.collectableParticipants.orEmpty()
        collectable.firstOrNull { it.referencePubkey == focusedParticipantRef && !it.isPaid }
            ?: collectable.firstOrNull { !it.isPaid }
    }

    val focusedSolanaPayUri = remember(trackerSession, focusedParticipant, state.walletSkrDomain) {
        if (trackerSession != null && focusedParticipant != null && focusedParticipant.tokenAmount > 0.0) {
            val usdcMint = if (trackerSession.cluster == "devnet") {
                SolanaRpcClient.DEVNET_USDC_MINT
            } else {
                VigilViewModel.USDC_MINT
            }
            QrCodeGenerator.buildSolanaPayUri(
                recipient = trackerSession.hostWalletAddress,
                amountSol = focusedParticipant.tokenAmount,
                splTokenMint = if (trackerSession.tokenSymbol == "USDC") usdcMint else null,
                referencePubkey = focusedParticipant.referencePubkey,
                label = trackerSession.title.ifBlank { state.walletSkrDomain ?: "VIGIL Split Bill" },
                message = "${trackerSession.title} (${focusedParticipant.label})",
            )
        } else {
            null
        }
    }

    val focusedShareablePayUrl = remember(trackerSession, focusedParticipant, state.proxyUrl) {
        if (trackerSession != null && focusedParticipant != null && focusedParticipant.tokenAmount > 0.0) {
            SplitBillMath.buildShareablePayUrl(
                recipientWallet = trackerSession.hostWalletAddress,
                tokenAmount = focusedParticipant.tokenAmount,
                tokenSymbol = trackerSession.tokenSymbol,
                referencePubkey = focusedParticipant.referencePubkey,
                billTitle = trackerSession.title,
                participantLabel = focusedParticipant.label,
                fiatDisplay = PriceFormatter.formatFiatAmount(focusedParticipant.fiatAmount, trackerSession.currencyCode),
                cluster = trackerSession.cluster,
                baseUrl = state.proxyUrl,
            )
        } else {
            null
        }
    }

    LaunchedEffect(focusedSolanaPayUri) {
        onActiveSolanaPayUriChanged(focusedSolanaPayUri)
    }
    DisposableEffect(Unit) {
        onDispose { onActiveSolanaPayUriChanged(null) }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    val latestFocusedRef by rememberUpdatedState(focusedParticipant?.referencePubkey)
    val latestCheckPayments by rememberUpdatedState(onCheckPaymentsNow)

    // Immediate + Continuous Dual-Layer On-Chain Auto-Detection (lifecycle-gated so backgrounded app never polls RPC)
    LaunchedEffect(trackerSession?.id, trackerSession?.isFullySettled, state.solanaCluster, state.isAppLocked, lifecycleOwner) {
        val session = trackerSession ?: return@LaunchedEffect
        if (session.isFullySettled || state.isAppLocked) return@LaunchedEffect
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                latestCheckPayments(session.id, latestFocusedRef)
                delay(5_000L)
            }
        }
    }

    when (stage) {
        SplitStage.SAVED_LIST -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = {
                        HapticEngine.pulseTick(ctx)
                        resetDraft()
                        onSelectSession(null)
                        stage = SplitStage.STEP_AMOUNT
                    },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_plus),
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("New split bill", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }

                VigilSectionOverline(text = "Active and recent bills")

                relevantSessions.forEach { session ->
                    val progress = if (session.totalCollectableCount > 0) {
                        session.paidCount.toFloat() / session.totalCollectableCount.toFloat()
                    } else 1f
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onSelectSession(session.id)
                            focusedParticipantRef = session.collectableParticipants.firstOrNull { !it.isPaid }?.referencePubkey
                            stage = SplitStage.TRACKER
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = VigilPalette.SurfaceLow,
                        border = BorderStroke(
                            1.dp,
                            if (session.isFullySettled) VigilPalette.Safe.copy(alpha = 0.35f) else VigilPalette.Hairline,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = session.title,
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "${PriceFormatter.formatFiatAmount(session.totalFiat, session.currencyCode)} total (${session.participants.size} people)",
                                        color = VigilPalette.InkMuted,
                                        fontSize = 12.sp,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = if (session.isFullySettled) VigilPalette.SafeSurface else VigilPalette.VoltContainer,
                                    ) {
                                        Text(
                                            text = if (session.isFullySettled) "Settled" else "${session.paidCount} of ${session.totalCollectableCount} paid",
                                            color = if (session.isFullySettled) VigilPalette.Safe else VigilPalette.Volt,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                    Surface(
                                        onClick = {
                                            HapticEngine.pulseTick(ctx)
                                            onDeleteSession(session.id)
                                            if (relevantSessions.size <= 1) {
                                                resetDraft()
                                                stage = SplitStage.STEP_AMOUNT
                                            }
                                        },
                                        shape = CircleShape,
                                        color = VigilPalette.SurfaceMid,
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_trash),
                                                contentDescription = "Delete bill",
                                                tint = VigilPalette.InkMuted,
                                                modifier = Modifier.size(15.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            LinearProgressIndicator(
                                progress = { progress.coerceIn(0f, 1f) },
                                color = if (session.isFullySettled) VigilPalette.Safe else VigilPalette.Volt,
                                trackColor = VigilPalette.SurfaceHigh,
                                strokeCap = StrokeCap.Round,
                                modifier = Modifier.fillMaxWidth().height(6.dp),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Collected ${PriceFormatter.formatTokenQty(session.collectedTokenAmount)} of ${PriceFormatter.formatTokenQty(session.totalCollectableTokenAmount)} ${session.tokenSymbol}",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Open",
                                    color = VigilPalette.Volt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
            }
        }

        SplitStage.STEP_AMOUNT -> {
            val curMeta = DisplayCurrency.fromCode(selectedCurrency)
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Step header + link back to saved bills if any exist
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VigilSectionOverline(text = "Step 1 of 2, Bill total")
                    if (relevantSessions.isNotEmpty()) {
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                stage = SplitStage.SAVED_LIST
                            },
                            shape = RoundedCornerShape(999.dp),
                            color = VigilPalette.SurfaceMid,
                        ) {
                            Text(
                                text = "Saved bills (${relevantSessions.size})",
                                color = VigilPalette.Volt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                // Bill title input + quick category tags
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow,
                    border = BorderStroke(1.dp, VigilPalette.Hairline),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_edit),
                                contentDescription = null,
                                tint = VigilPalette.InkMuted,
                                modifier = Modifier.size(16.dp),
                            )
                            BasicTextField(
                                value = billTitle,
                                onValueChange = { if (it.length <= 36) billTitle = it },
                                singleLine = true,
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                textStyle = TextStyle(
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Body,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 15.sp,
                                ),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                decorationBox = { inner ->
                                    Box(modifier = Modifier.fillMaxWidth()) {
                                        if (billTitle.isEmpty()) {
                                            Text(
                                                text = "What are you splitting?",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 15.sp,
                                            )
                                        }
                                        inner()
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            BILL_PRESET_TITLES.forEach { preset ->
                                val selected = billTitle.equals(preset, ignoreCase = true)
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        billTitle = preset
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (selected) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                    border = if (selected) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.6f)) else null,
                                ) {
                                    Text(
                                        text = preset,
                                        color = if (selected) VigilPalette.Volt else VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // Amount Hero Well: Currency, Token selector, Big total, Tip/Tax chips
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            listOf(true to "Collect in USDC", false to "Collect in SOL").forEach { (isUsdc, label) ->
                                val sel = settleInUsdc == isUsdc
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                    border = if (sel) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.6f)) else null,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .vigilPressable(scaleDown = 0.96f) { settleInUsdc = isUsdc },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = label,
                                            color = if (sel) VigilPalette.Volt else VigilPalette.InkSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }

                        FiatCurrencyChipsRow(
                            selectedCurrency = selectedCurrency,
                            hasInput = subtotalInput.isNotEmpty(),
                            onSelectCurrency = { cur ->
                                selectedCurrency = cur.code
                                if (cur.zeroDecimal && subtotalInput.contains(".")) {
                                    subtotalInput = subtotalInput.substringBefore(".")
                                }
                            },
                            onClear = { subtotalInput = "" },
                        )

                        Text(
                            text = "${curMeta.symbol}${formatReceiveFiatInput(subtotalInput, curMeta.code)}",
                            color = if (subtotalInput.isEmpty()) VigilPalette.InkMuted else VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 40.sp,
                            letterSpacing = (-1.1).sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )

                        if (grandTotalToken > 0.0) {
                            Text(
                                text = if (tipPercent > 0) {
                                    "Total with +$tipPercent% = ${PriceFormatter.formatFiatAmount(grandTotalBd.toDouble(), selectedCurrency)} (${PriceFormatter.formatTokenQty(grandTotalToken)} $unitSym)"
                                } else {
                                    "≈ ${PriceFormatter.formatTokenQty(grandTotalToken)} $unitSym"
                                },
                                color = VigilPalette.Volt,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Text(
                                text = "Enter receipt total before or after tax",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                        }

                        // Tip / Tax quick chips
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            TIP_PRESETS.forEach { pct ->
                                val sel = tipPercent == pct
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        tipPercent = pct
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (sel) VigilPalette.VoltContainer else VigilPalette.SurfaceMid,
                                    border = if (sel) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.55f)) else null,
                                    modifier = Modifier.weight(1f).height(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = if (pct == 0) "No tip" else "+$pct%",
                                            color = if (sel) VigilPalette.Volt else VigilPalette.InkSecondary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                VigilNumericKeypad(
                    onDigit = ::appendSubtotalDigit,
                    onBackspace = ::backspaceSubtotalDigit,
                )

                Button(
                    onClick = {
                        HapticEngine.pulseConfirm(ctx)
                        syncParticipantLists(peopleCount, includeHostShare, resetCustomToEqual = true)
                        stage = SplitStage.STEP_PEOPLE
                    },
                    enabled = grandTotalToken > 0.0,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                        disabledContainerColor = VigilPalette.SurfaceHigh,
                        disabledContentColor = VigilPalette.InkMuted,
                    ),
                ) {
                    Text("Next: Choose people", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        SplitStage.STEP_PEOPLE -> {
            val equalShares = remember(grandTotalBd, peopleCount, selectedCurrency) {
                SplitBillMath.splitEqually(grandTotalBd, peopleCount, selectedCurrency)
            }
            val parsedCustomShares = remember(customInputs, peopleCount, selectedCurrency) {
                List(peopleCount) { idx ->
                    val raw = customInputs.getOrNull(idx).orEmpty().trim().replace(",", ".")
                    raw.toBigDecimalOrNull()?.let { SplitBillMath.roundFiat(it, selectedCurrency) }
                        ?: BigDecimal.ZERO.setScale(SplitBillMath.currencyScale(selectedCurrency))
                }
            }
            val effectiveShares = if (splitMode == SplitBillMode.EQUAL) equalShares else parsedCustomShares
            val customRemaining = remember(grandTotalBd, parsedCustomShares, selectedCurrency) {
                SplitBillMath.computeCustomRemaining(grandTotalBd, parsedCustomShares, selectedCurrency)
            }
            val payerIndices = (0 until peopleCount).filter { !(includeHostShare && it == 0) }
            val collectableFiatSum = payerIndices.fold(BigDecimal.ZERO) { acc, i -> acc.add(effectiveShares[i]) }
            val collectableTokenSum = payerIndices.sumOf { i ->
                SplitBillMath.fiatToTokenAmount(effectiveShares[i], fiatPerUsd, settleInUsdc, solPriceUsd)
            }
            val allCollectablePositive = payerIndices.isNotEmpty() && payerIndices.all { i ->
                SplitBillMath.fiatToTokenAmount(effectiveShares[i], fiatPerUsd, settleInUsdc, solPriceUsd) > 0.0
            }
            val isSplitValid = (splitMode == SplitBillMode.EQUAL || customRemaining.compareTo(BigDecimal.ZERO) == 0) &&
                allCollectablePositive

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Step 2 Header + Edit Amount link
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    VigilSectionOverline(text = "Step 2 of 2, People and shares")
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            stage = SplitStage.STEP_AMOUNT
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.SurfaceMid,
                    ) {
                        Text(
                            text = "Edit total",
                            color = VigilPalette.Volt,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }

                // Compact Bill Summary Card
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = billTitle.trim().ifBlank { "Split bill" },
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (tipPercent > 0) "Includes +$tipPercent% tip/tax" else "Settling in $unitSym",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = PriceFormatter.formatFiatAmount(grandTotalBd.toDouble(), selectedCurrency),
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                            Text(
                                text = "${PriceFormatter.formatTokenQty(grandTotalToken)} $unitSym",
                                color = VigilPalette.Volt,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                // Equal vs Custom mode selector
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(SplitBillMode.EQUAL to "Split equally", SplitBillMode.CUSTOM to "Custom amounts").forEach { (mode, label) ->
                        val sel = splitMode == mode
                        Surface(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                splitMode = mode
                                if (mode == SplitBillMode.CUSTOM) {
                                    syncParticipantLists(peopleCount, includeHostShare, resetCustomToEqual = true)
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = if (sel) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                            border = if (sel) BorderStroke(1.dp, VigilPalette.Volt.copy(alpha = 0.65f)) else BorderStroke(1.dp, VigilPalette.Hairline),
                            modifier = Modifier.weight(1f).height(40.dp),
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

                // People count + Host toggle
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("People on bill", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Surface(
                                    onClick = {
                                        if (peopleCount > 2) {
                                            HapticEngine.pulseTick(ctx)
                                            peopleCount -= 1
                                            syncParticipantLists(peopleCount, includeHostShare, resetCustomToEqual = true)
                                        }
                                    },
                                    shape = CircleShape,
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("-", color = VigilPalette.InkPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    }
                                }
                                Text(
                                    text = "$peopleCount",
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                )
                                Surface(
                                    onClick = {
                                        if (peopleCount < 12) {
                                            HapticEngine.pulseTick(ctx)
                                            peopleCount += 1
                                            syncParticipantLists(peopleCount, includeHostShare, resetCustomToEqual = true)
                                        }
                                    },
                                    shape = CircleShape,
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier.size(34.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("+", color = VigilPalette.InkPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("I paid this bill", color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                                Text(
                                    text = if (includeHostShare) {
                                        "Your share is covered, collect from ${payerIndices.size} ${if (payerIndices.size == 1) "friend" else "friends"}"
                                    } else {
                                        "Collect all $peopleCount shares from payers"
                                    },
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            Switch(
                                checked = includeHostShare,
                                onCheckedChange = { checked ->
                                    HapticEngine.pulseTick(ctx)
                                    includeHostShare = checked
                                    syncParticipantLists(peopleCount, checked, resetCustomToEqual = false)
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = VigilPalette.OnVolt,
                                    checkedTrackColor = VigilPalette.Volt,
                                ),
                            )
                        }
                    }
                }

                // Quick-fill names from Address Book contacts
                if (state.addressBookContacts.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Fill from Address Book", color = VigilPalette.InkMuted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            state.addressBookContacts.take(10).forEach { contact ->
                                val alreadyUsed = personNames.any { it.equals(contact.name, ignoreCase = true) }
                                Surface(
                                    onClick = {
                                        if (!alreadyUsed) {
                                            HapticEngine.pulseTick(ctx)
                                            val startIdx = if (includeHostShare) 1 else 0
                                            val emptyIdx = (startIdx until peopleCount).firstOrNull { i ->
                                                personNames.getOrNull(i).orEmpty().startsWith("Friend ")
                                            }
                                            if (emptyIdx != null) {
                                                personNames = personNames.toMutableList().apply { this[emptyIdx] = contact.name }
                                            } else if (peopleCount < 12) {
                                                peopleCount += 1
                                                syncParticipantLists(peopleCount, includeHostShare, resetCustomToEqual = true)
                                                personNames = personNames.toMutableList().apply { this[lastIndex] = contact.name }
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (alreadyUsed) VigilPalette.SafeSurface else VigilPalette.SurfaceLow,
                                    border = BorderStroke(
                                        1.dp,
                                        if (alreadyUsed) VigilPalette.Safe.copy(alpha = 0.5f) else VigilPalette.Hairline,
                                    ),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            painter = painterResource(if (alreadyUsed) R.drawable.ic_v_check else R.drawable.ic_v_contacts),
                                            contentDescription = null,
                                            tint = if (alreadyUsed) VigilPalette.Safe else VigilPalette.Volt,
                                            modifier = Modifier.size(13.dp),
                                        )
                                        Text(
                                            text = contact.name,
                                            color = if (alreadyUsed) VigilPalette.Safe else VigilPalette.InkPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Custom Mode Live Remaining Balance Bar
                if (splitMode == SplitBillMode.CUSTOM) {
                    val remCmp = customRemaining.compareTo(BigDecimal.ZERO)
                    val barColor = when {
                        remCmp == 0 -> VigilPalette.SafeSurface
                        remCmp > 0 -> VigilPalette.VoltContainer
                        else -> VigilPalette.DangerSurface
                    }
                    val textColor = when {
                        remCmp == 0 -> VigilPalette.Safe
                        remCmp > 0 -> VigilPalette.Volt
                        else -> VigilPalette.Danger
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = barColor,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = when {
                                    remCmp == 0 -> "Exact match (${PriceFormatter.formatFiatAmount(grandTotalBd.toDouble(), selectedCurrency)})"
                                    remCmp > 0 -> "Remaining: ${PriceFormatter.formatFiatAmount(customRemaining.toDouble(), selectedCurrency)}"
                                    else -> "Over by ${PriceFormatter.formatFiatAmount(customRemaining.abs().toDouble(), selectedCurrency)}"
                                },
                                color = textColor,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (remCmp != 0) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Reset equal",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.vigilPressable(scaleDown = 0.95f) {
                                        syncParticipantLists(peopleCount, includeHostShare, resetCustomToEqual = true)
                                    },
                                )
                            }
                        }
                    }
                }

                // Participant Share Rows
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (idx in 0 until peopleCount) {
                        val isHostRow = includeHostShare && idx == 0
                        val nameVal = personNames.getOrNull(idx) ?: if (isHostRow) "You" else "Friend ${idx + 1}"
                        val shareFiat = effectiveShares[idx]
                        val shareToken = SplitBillMath.fiatToTokenAmount(shareFiat, fiatPerUsd, settleInUsdc, solPriceUsd)
                        val initialChar = nameVal.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P"

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = VigilPalette.SurfaceLow,
                            border = BorderStroke(1.dp, if (isHostRow) VigilPalette.Hairline else VigilPalette.BorderSubtle),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(if (isHostRow) VigilPalette.SurfaceHigh else VigilPalette.VoltContainer),
                                ) {
                                    Text(
                                        text = initialChar,
                                        color = if (isHostRow) VigilPalette.InkSecondary else VigilPalette.Volt,
                                        fontFamily = VigilFonts.Display,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    if (isHostRow) {
                                        Text(
                                            text = "You",
                                            color = VigilPalette.InkPrimary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                        )
                                        Text(
                                            text = "Your share (covered)",
                                            color = VigilPalette.InkMuted,
                                            fontSize = 11.5.sp,
                                        )
                                    } else {
                                        BasicTextField(
                                            value = nameVal,
                                            onValueChange = { updated ->
                                                if (updated.length <= 24) {
                                                    personNames = personNames.toMutableList().apply { this[idx] = updated }
                                                }
                                            },
                                            singleLine = true,
                                            cursorBrush = SolidColor(VigilPalette.Volt),
                                            textStyle = TextStyle(
                                                color = VigilPalette.InkPrimary,
                                                fontFamily = VigilFonts.Body,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 14.sp,
                                            ),
                                            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                                            decorationBox = { inner ->
                                                Box(modifier = Modifier.fillMaxWidth()) {
                                                    if (nameVal.isEmpty()) {
                                                        Text(
                                                            text = "Friend ${if (includeHostShare) idx else idx + 1}",
                                                            color = VigilPalette.InkMuted,
                                                            fontSize = 14.sp,
                                                        )
                                                    }
                                                    inner()
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        if (splitMode == SplitBillMode.CUSTOM) {
                                            Text(
                                                text = "${PriceFormatter.formatTokenQty(shareToken)} $unitSym",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.5.sp,
                                            )
                                        }
                                    }
                                }

                                if (splitMode == SplitBillMode.EQUAL) {
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = PriceFormatter.formatFiatAmount(shareFiat.toDouble(), selectedCurrency),
                                            color = if (isHostRow) VigilPalette.InkSecondary else VigilPalette.InkPrimary,
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.5.sp,
                                        )
                                        if (!isHostRow) {
                                            Text(
                                                text = "${PriceFormatter.formatTokenQty(shareToken)} $unitSym",
                                                color = VigilPalette.Volt,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }
                                    }
                                } else {
                                    val curSym = DisplayCurrency.fromCode(selectedCurrency).symbol
                                    val inputStr = customInputs.getOrNull(idx).orEmpty()
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (customRemaining.compareTo(BigDecimal.ZERO) > 0) {
                                            Surface(
                                                onClick = {
                                                    HapticEngine.pulseTick(ctx)
                                                    val filled = shareFiat.add(customRemaining)
                                                    customInputs = customInputs.toMutableList().apply {
                                                        this[idx] = SplitBillMath.formatInputNumber(filled, selectedCurrency)
                                                    }
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                color = VigilPalette.VoltContainer,
                                            ) {
                                                Text(
                                                    text = "+Rest",
                                                    color = VigilPalette.Volt,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = VigilPalette.SurfaceMid,
                                            border = BorderStroke(1.dp, VigilPalette.Hairline),
                                            modifier = Modifier.width(106.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Text(curSym, color = VigilPalette.InkMuted, fontSize = 12.sp)
                                                Spacer(Modifier.width(3.dp))
                                                BasicTextField(
                                                    value = inputStr,
                                                    onValueChange = { raw ->
                                                        val filtered = raw.filter { it.isDigit() || it == '.' }
                                                        if (filtered.count { it == '.' } <= 1 && filtered.length <= 10) {
                                                            customInputs = customInputs.toMutableList().apply { this[idx] = filtered }
                                                        }
                                                    },
                                                    singleLine = true,
                                                    cursorBrush = SolidColor(VigilPalette.Volt),
                                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                                    textStyle = TextStyle(
                                                        color = VigilPalette.InkPrimary,
                                                        fontFamily = VigilFonts.Display,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.5.sp,
                                                        textAlign = TextAlign.End,
                                                    ),
                                                    modifier = Modifier.fillMaxWidth(),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Collection Summary + Create CTA
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = VigilPalette.VoltContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Collecting from ${payerIndices.size} ${if (payerIndices.size == 1) "friend" else "friends"}",
                            color = VigilPalette.InkSecondary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "${PriceFormatter.formatFiatAmount(collectableFiatSum.toDouble(), selectedCurrency)} (${PriceFormatter.formatTokenQty(collectableTokenSum)} $unitSym)",
                            color = VigilPalette.Volt,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }

                Button(
                    onClick = {
                        if (!isSplitValid) return@Button
                        val now = System.currentTimeMillis()
                        val builtParticipants = List(peopleCount) { idx ->
                            val isHostRow = includeHostShare && idx == 0
                            val cleanName = personNames.getOrNull(idx)?.trim().orEmpty().ifBlank {
                                if (isHostRow) "You" else "Friend ${if (includeHostShare) idx else idx + 1}"
                            }
                            val fiatVal = effectiveShares[idx]
                            val tokVal = SplitBillMath.fiatToTokenAmount(fiatVal, fiatPerUsd, settleInUsdc, solPriceUsd)
                            SplitBillParticipant(
                                index = idx + 1,
                                label = cleanName,
                                referencePubkey = if (isHostRow) "" else SolanaRpcClient.generateSolanaPayReferencePubkey(),
                                isHost = isHostRow,
                                fiatAmount = fiatVal.toDouble(),
                                tokenAmount = tokVal,
                                status = if (isHostRow) SplitPaymentStatus.CASH else SplitPaymentStatus.UNPAID,
                                isPaid = isHostRow,
                                signature = null,
                                paidAtMs = if (isHostRow) now else null,
                            )
                        }
                        val session = SplitBillSession(
                            id = "split_$now",
                            title = billTitle.trim().ifBlank { "Split bill" },
                            hostWalletAddress = walletAddr,
                            cluster = state.solanaCluster,
                            currencyCode = selectedCurrency,
                            subtotalFiat = subtotalBd.toDouble(),
                            tipPercent = tipPercent,
                            totalFiat = grandTotalBd.toDouble(),
                            tokenSymbol = unitSym,
                            splitMode = splitMode,
                            includeHostShare = includeHostShare,
                            participants = builtParticipants,
                            createdAtMs = now,
                        )
                        HapticEngine.pulseConfirm(ctx)
                        onCreateSession(session)
                        focusedParticipantRef = session.collectableParticipants.firstOrNull()?.referencePubkey
                        stage = SplitStage.TRACKER
                    },
                    enabled = isSplitValid,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                        disabledContainerColor = VigilPalette.SurfaceHigh,
                        disabledContentColor = VigilPalette.InkMuted,
                    ),
                ) {
                    Text(
                        text = "Start collecting (${payerIndices.size} ${if (payerIndices.size == 1) "request" else "requests"})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        SplitStage.TRACKER -> {
            val session = trackerSession
            if (session == null) {
                LaunchedEffect(relevantSessions.isNotEmpty()) {
                    stage = if (relevantSessions.isNotEmpty()) SplitStage.SAVED_LIST else SplitStage.STEP_AMOUNT
                }
                return
            }

            var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
            val qrImageBitmap = remember(qrBitmap) { qrBitmap?.asImageBitmap() }
            LaunchedEffect(focusedSolanaPayUri, session.isFullySettled) {
                val uri = focusedSolanaPayUri
                qrBitmap = if (session.isFullySettled || uri.isNullOrBlank()) null else withContext(Dispatchers.Default) {
                    QrCodeGenerator.generateBitmap(uri, sizePx = 640)
                }
            }

            val progress = if (session.totalCollectableCount > 0) {
                session.paidCount.toFloat() / session.totalCollectableCount.toFloat()
            } else 1f

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Tracker top navigation bar: All bills + Share summary
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            onSelectSession(null)
                            stage = SplitStage.SAVED_LIST
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.SurfaceMid,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_back),
                                contentDescription = null,
                                tint = VigilPalette.InkPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                            Text("All bills", color = VigilPalette.InkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }

                    Surface(
                        onClick = {
                            HapticEngine.pulseTick(ctx)
                            val summary = SplitBillMath.buildBillSummaryText(session)
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "${session.title} Split Summary")
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            runCatching { ctx.startActivity(Intent.createChooser(shareIntent, "Share split summary")) }
                        },
                        shape = RoundedCornerShape(999.dp),
                        color = VigilPalette.SurfaceMid,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_share),
                                contentDescription = null,
                                tint = VigilPalette.Volt,
                                modifier = Modifier.size(13.dp),
                            )
                            Text("Share summary", color = VigilPalette.Volt, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                // Live Progress Hero Card
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = VigilPalette.SurfaceLow,
                    border = BorderStroke(
                        1.dp,
                        if (session.isFullySettled) VigilPalette.Safe.copy(alpha = 0.45f) else VigilPalette.Hairline,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = session.title,
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = VigilFonts.Display,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${PriceFormatter.formatFiatAmount(session.totalFiat, session.currencyCode)} bill (${session.participants.size} people)",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = if (session.isFullySettled) VigilPalette.SafeSurface else VigilPalette.VoltContainer,
                            ) {
                                Text(
                                    text = if (session.isFullySettled) "Settled" else "${session.paidCount} of ${session.totalCollectableCount} paid",
                                    color = if (session.isFullySettled) VigilPalette.Safe else VigilPalette.Volt,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp),
                                )
                            }
                        }

                        LinearProgressIndicator(
                            progress = { progress.coerceIn(0f, 1f) },
                            color = if (session.isFullySettled) VigilPalette.Safe else VigilPalette.Volt,
                            trackColor = VigilPalette.SurfaceHigh,
                            strokeCap = StrokeCap.Round,
                            modifier = Modifier.fillMaxWidth().height(7.dp),
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Collected ${PriceFormatter.formatTokenQty(session.collectedTokenAmount)} / ${PriceFormatter.formatTokenQty(session.totalCollectableTokenAmount)} ${session.tokenSymbol}",
                                color = VigilPalette.InkSecondary,
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (!session.isFullySettled) {
                                Surface(
                                    onClick = {
                                        HapticEngine.pulseTick(ctx)
                                        onCheckPaymentsNow(session.id, focusedParticipant?.referencePubkey)
                                    },
                                    shape = RoundedCornerShape(999.dp),
                                    color = VigilPalette.SafeSurface,
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        if (state.isCheckingSplitPayments) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(11.dp),
                                                strokeWidth = 1.7.dp,
                                                color = VigilPalette.Safe,
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_v_shield_check),
                                                contentDescription = null,
                                                tint = VigilPalette.Safe,
                                                modifier = Modifier.size(12.dp),
                                            )
                                        }
                                        Text(
                                            text = if (state.isCheckingSplitPayments) "Checking..." else "Auto-detect on",
                                            color = VigilPalette.Safe,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (session.isFullySettled) {
                    // Settled Celebration Card (matches VIGIL Warm Matte Carbon receipt language)
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = VigilPalette.SurfaceLow,
                        border = BorderStroke(0.75.dp, VigilPalette.Hairline),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            VexMascot(mood = VexMood.SAFE, size = 84.dp)
                            Text(
                                text = "Everyone has paid",
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 22.sp,
                                letterSpacing = (-0.5).sp,
                            )
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = VigilPalette.SafeSurface,
                                border = BorderStroke(0.75.dp, VigilPalette.Safe.copy(alpha = 0.28f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_v_check),
                                        contentDescription = null,
                                        tint = VigilPalette.Safe,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = "All ${session.totalCollectableCount} shares settled",
                                        color = VigilPalette.Safe,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                            Text(
                                text = "${session.title} is complete.",
                                color = VigilPalette.InkSecondary,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                            Button(
                                onClick = {
                                    HapticEngine.pulseTick(ctx)
                                    resetDraft()
                                    onSelectSession(null)
                                    stage = SplitStage.STEP_AMOUNT
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = VigilPalette.Volt,
                                    contentColor = VigilPalette.OnVolt,
                                ),
                                modifier = Modifier.fillMaxWidth().height(50.dp),
                            ) {
                                Text("Start new split bill", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                            }
                        }
                    }
                } else if (focusedParticipant != null && focusedSolanaPayUri != null && focusedShareablePayUrl != null) {
                    // Focused Scan-to-Pay QR Card for selected unpaid friend
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color.White,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "${focusedParticipant.label} pays",
                                color = Color(0xFF5A554E),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${PriceFormatter.formatTokenQty(focusedParticipant.tokenAmount)} ${session.tokenSymbol}",
                                color = Color(0xFF141311),
                                fontFamily = VigilFonts.Display,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 28.sp,
                                letterSpacing = (-0.7).sp,
                            )
                            Text(
                                text = PriceFormatter.formatFiatAmount(focusedParticipant.fiatAmount, session.currencyCode),
                                color = Color(0xFF5A554E),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                            )
                            if (qrImageBitmap != null) {
                                Image(
                                    bitmap = qrImageBitmap,
                                    contentDescription = "Solana Pay QR for ${focusedParticipant.label}",
                                    modifier = Modifier.size(204.dp).padding(vertical = 4.dp),
                                )
                            } else {
                                Box(modifier = Modifier.size(204.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(color = VigilPalette.Volt)
                                }
                            }
                            Text(
                                text = if (isNfcReady) {
                                    "Scan QR or tap phone via NFC"
                                } else {
                                    "Scan with VIGIL, Phantom, or Solflare"
                                },
                                color = Color(0xFF6A645C),
                                fontSize = 11.5.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    // Per-Person Direct Share & Copy Link Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                HapticEngine.pulseTick(ctx)
                                val msg = SplitBillMath.buildParticipantShareText(
                                    billTitle = session.title,
                                    participant = focusedParticipant,
                                    currencyCode = session.currencyCode,
                                    tokenSymbol = session.tokenSymbol,
                                    payUrl = focusedShareablePayUrl,
                                )
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_SUBJECT, "${session.title} (${focusedParticipant.label})")
                                    putExtra(Intent.EXTRA_TEXT, msg)
                                }
                                runCatching { ctx.startActivity(Intent.createChooser(shareIntent, "Send request to ${focusedParticipant.label}")) }
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = VigilPalette.Volt,
                                contentColor = VigilPalette.OnVolt,
                            ),
                            modifier = Modifier.weight(1.25f).height(48.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_share),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = "Send to ${focusedParticipant.label}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("VIGIL payment link", focusedShareablePayUrl))
                                HapticEngine.pulseConfirm(ctx)
                                onFeedback("Copied clickable payment link for ${focusedParticipant.label}")
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.weight(0.85f).height(48.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_copy),
                                    contentDescription = null,
                                    tint = VigilPalette.InkPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text("Copy link", color = VigilPalette.InkPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Everyone on this bill — interactive participant breakdown list
                VigilSectionOverline(text = "Everyone on this bill")

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    session.participants.forEach { p ->
                        val isFocused = !p.isHost && !p.isPaid && focusedParticipant?.referencePubkey == p.referencePubkey
                        val pPayUrl = if (!p.isHost && p.tokenAmount > 0.0) {
                            SplitBillMath.buildShareablePayUrl(
                                recipientWallet = session.hostWalletAddress,
                                tokenAmount = p.tokenAmount,
                                tokenSymbol = session.tokenSymbol,
                                referencePubkey = p.referencePubkey,
                                billTitle = session.title,
                                participantLabel = p.label,
                                fiatDisplay = PriceFormatter.formatFiatAmount(p.fiatAmount, session.currencyCode),
                                cluster = session.cluster,
                                baseUrl = state.proxyUrl,
                            )
                        } else null

                        Surface(
                            onClick = {
                                if (!p.isHost && !p.isPaid) {
                                    HapticEngine.pulseTick(ctx)
                                    focusedParticipantRef = p.referencePubkey
                                } else if (p.status == SplitPaymentStatus.ON_CHAIN && !p.signature.isNullOrBlank()) {
                                    val clusterParam = if (session.cluster == "devnet") "?cluster=devnet" else ""
                                    runCatching {
                                        ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://solscan.io/tx/${p.signature}$clusterParam")))
                                    }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isFocused) VigilPalette.VoltContainer else VigilPalette.SurfaceLow,
                            border = BorderStroke(
                                width = if (isFocused) 1.25.dp else 1.dp,
                                color = when {
                                    isFocused -> VigilPalette.Volt
                                    p.status == SplitPaymentStatus.ON_CHAIN -> VigilPalette.Safe.copy(alpha = 0.45f)
                                    else -> VigilPalette.Hairline
                                },
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                p.isHost -> VigilPalette.SurfaceHigh
                                                p.isPaid -> VigilPalette.SafeSurface
                                                isFocused -> VigilPalette.Volt
                                                else -> VigilPalette.SurfaceMid
                                            },
                                        ),
                                ) {
                                    if (p.isPaid && !p.isHost) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_v_check),
                                            contentDescription = "Paid",
                                            tint = VigilPalette.Safe,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    } else {
                                        Text(
                                            text = p.label.firstOrNull()?.uppercaseChar()?.toString() ?: "P",
                                            color = when {
                                                isFocused -> VigilPalette.OnVolt
                                                p.isHost -> VigilPalette.InkSecondary
                                                else -> VigilPalette.InkPrimary
                                            },
                                            fontFamily = VigilFonts.Display,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                        )
                                    }
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = p.label,
                                        color = VigilPalette.InkPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (p.isHost) {
                                            PriceFormatter.formatFiatAmount(p.fiatAmount, session.currencyCode)
                                        } else {
                                            "${PriceFormatter.formatFiatAmount(p.fiatAmount, session.currencyCode)} (${PriceFormatter.formatTokenQty(p.tokenAmount)} ${session.tokenSymbol})"
                                        },
                                        color = VigilPalette.InkSecondary,
                                        fontSize = 12.sp,
                                    )
                                }

                                when {
                                    p.isHost -> {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = VigilPalette.SurfaceMid,
                                        ) {
                                            Text(
                                                text = "Host",
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                    p.status == SplitPaymentStatus.ON_CHAIN -> {
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = VigilPalette.SafeSurface,
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            ) {
                                                Text("Solscan", color = VigilPalette.Safe, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_v_external),
                                                    contentDescription = "Open Solscan",
                                                    tint = VigilPalette.Safe,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            }
                                        }
                                    }
                                    p.status == SplitPaymentStatus.CASH -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(999.dp),
                                                color = VigilPalette.SafeSurface,
                                            ) {
                                                Text(
                                                    text = "Paid",
                                                    color = VigilPalette.Safe,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                                )
                                            }
                                            Surface(
                                                onClick = { onToggleCashPaid(session.id, p.referencePubkey) },
                                                shape = RoundedCornerShape(999.dp),
                                                color = VigilPalette.SurfaceMid,
                                            ) {
                                                Text(
                                                    text = "Undo",
                                                    color = VigilPalette.InkMuted,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                                )
                                            }
                                        }
                                    }
                                    else -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            if (pPayUrl != null) {
                                                Surface(
                                                    onClick = {
                                                        HapticEngine.pulseTick(ctx)
                                                        val msg = SplitBillMath.buildParticipantShareText(
                                                            billTitle = session.title,
                                                            participant = p,
                                                            currencyCode = session.currencyCode,
                                                            tokenSymbol = session.tokenSymbol,
                                                            payUrl = pPayUrl,
                                                        )
                                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                            type = "text/plain"
                                                            putExtra(Intent.EXTRA_SUBJECT, "${session.title} (${p.label})")
                                                            putExtra(Intent.EXTRA_TEXT, msg)
                                                        }
                                                        runCatching { ctx.startActivity(Intent.createChooser(shareIntent, "Share request")) }
                                                    },
                                                    shape = CircleShape,
                                                    color = VigilPalette.SurfaceMid,
                                                    modifier = Modifier.size(32.dp),
                                                ) {
                                                    Box(contentAlignment = Alignment.Center) {
                                                        Icon(
                                                            painter = painterResource(R.drawable.ic_v_share),
                                                            contentDescription = "Share request",
                                                            tint = VigilPalette.InkPrimary,
                                                            modifier = Modifier.size(14.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            Surface(
                                                onClick = { onToggleCashPaid(session.id, p.referencePubkey) },
                                                shape = RoundedCornerShape(999.dp),
                                                color = VigilPalette.SurfaceMid,
                                                border = BorderStroke(1.dp, VigilPalette.Hairline),
                                            ) {
                                                Text(
                                                    text = "Paid cash",
                                                    color = VigilPalette.InkPrimary,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
        }
    }
}
