package com.vigilseeker.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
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
import com.vigilseeker.app.R
import com.vigilseeker.app.VigilUiState
import com.vigilseeker.app.data.AddressBookContact
import com.vigilseeker.app.data.SendAssetOption
import com.vigilseeker.app.data.SendFirewallReport
import com.vigilseeker.app.data.SendFirewallStatus
import com.vigilseeker.app.data.SendTransferReceipt
import com.vigilseeker.app.data.WalletTxKind
import com.vigilseeker.app.ui.components.VigilMotion
import com.vigilseeker.app.ui.components.VigilNumericKeypad
import com.vigilseeker.app.ui.components.VexMascot
import com.vigilseeker.app.ui.components.VexMood
import com.vigilseeker.app.ui.components.VigilAmbientSurface
import com.vigilseeker.app.ui.components.VigilSubScreenHeader
import com.vigilseeker.app.ui.components.VigilTokenAvatar
import com.vigilseeker.app.ui.components.rememberReducedMotion
import com.vigilseeker.app.ui.components.vigilPressable
import com.vigilseeker.app.ui.theme.VigilFonts
import com.vigilseeker.app.ui.theme.VigilPalette
import com.vigilseeker.app.ui.theme.VigilRadius
import com.vigilseeker.app.util.HapticEngine
import com.vigilseeker.app.util.PriceFormatter
import com.vigilseeker.app.util.SolanaMath
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale

private enum class SendStep {
    RECIPIENT,
    AMOUNT,
    REVIEW,
    RECEIPT,
}

/**
 * Full-screen 4-step consumer Send flow supporting Native SOL and any held SPL / Token-2022 asset
 * (including Devnet Mirror SPL tokens), Saved Address Book contacts, recent recipients,
 * global display currency entry toggle, anti-poisoning 6+6 verification, live ATA rent inspection,
 * and post-transfer confirmation receipt.
 */
@Composable
fun SendFlowScreen(
    state: VigilUiState,
    availableAssets: List<SendAssetOption>,
    onResolveSkr: (String, (String?) -> Unit) -> Unit,
    onInspectRecipient: (String) -> Unit,
    onAcknowledgeFirewall: (String) -> Unit,
    onCheckRecipientAta: (String, SendAssetOption) -> Unit,
    onExecuteTransfer: (asset: SendAssetOption, recipientInput: String, tokenAmount: Double, memo: String) -> Unit,
    onSaveContact: (name: String, addressOrDomain: String, note: String) -> String?,
    onOpenScanner: () -> Unit,
    onOpenAddressBook: () -> Unit,
    onConnectWallet: () -> Unit,
    onCopyFeedback: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val reducedMotion = rememberReducedMotion()
    val keyboard = LocalSoftwareKeyboardController.current

    val initialDraft = state.activePayDraft
    val initialRecipient = remember(initialDraft) {
        initialDraft?.recipientDomain?.takeIf { it.isNotBlank() }
            ?: initialDraft?.recipientAddress?.takeIf { it.isNotBlank() }
            ?: ""
    }
    val initialResolved = remember(initialDraft) {
        initialDraft?.recipientAddress?.takeIf { SolanaMath.isValidBase58Address(it) }
    }

    var recipientInput by rememberSaveable { mutableStateOf(initialRecipient) }
    var resolvedRecipientAddr by rememberSaveable { mutableStateOf(initialResolved) }
    var selectedContactName by rememberSaveable { mutableStateOf<String?>(null) }

    val defaultMint = state.sendPreselectedMint
        ?: availableAssets.firstOrNull()?.mint
        ?: "So11111111111111111111111111111111111111112"
    var selectedMint by rememberSaveable { mutableStateOf(defaultMint) }
    var assetPickerExpanded by remember { mutableStateOf(false) }

    var entryInFiat by rememberSaveable { mutableStateOf(false) }
    var amountInput by rememberSaveable {
        mutableStateOf(
            if (initialDraft != null &&
                initialDraft.tokenAmount.isFinite() &&
                initialDraft.tokenAmount > 0.0 &&
                initialDraft.tokenAmount <= 1_000_000_000.0
            ) {
                BigDecimal.valueOf(initialDraft.tokenAmount)
                    .setScale(6, RoundingMode.DOWN)
                    .stripTrailingZeros()
                    .toPlainString()
            } else {
                ""
            },
        )
    }
    var memoInput by rememberSaveable { mutableStateOf(initialDraft?.memo.orEmpty()) }

    var stepIndex by rememberSaveable {
        mutableIntStateOf(
            when {
                state.sendTransferReceipt != null -> SendStep.RECEIPT.ordinal
                initialRecipient.isNotBlank() -> SendStep.AMOUNT.ordinal
                else -> SendStep.RECIPIENT.ordinal
            },
        )
    }
    var stepForward by remember { mutableStateOf(true) }
    var lockedReviewTokenAmount by remember { mutableStateOf<Double?>(null) }
    var lockedReviewFiatUsd by remember { mutableStateOf<Double?>(null) }

    // Sync SendFlow state whenever a new Solana Pay DeepLink / QR draft arrives while Send is open
    var lastAppliedDraftKey by rememberSaveable {
        mutableStateOf(
            initialDraft?.let { "${it.recipientAddress}|${it.tokenAmount}|${it.splTokenMint}|${it.memo}|${it.referencePubkey}" }.orEmpty(),
        )
    }
    LaunchedEffect(state.activePayDraft) {
        val draft = state.activePayDraft ?: return@LaunchedEffect
        val key = "${draft.recipientAddress}|${draft.tokenAmount}|${draft.splTokenMint}|${draft.memo}|${draft.referencePubkey}"
        if (key != lastAppliedDraftKey) {
            lastAppliedDraftKey = key
            val nextRecipient = draft.recipientDomain?.takeIf { it.isNotBlank() }
                ?: draft.recipientAddress.takeIf { it.isNotBlank() }
                ?: ""
            recipientInput = nextRecipient
            resolvedRecipientAddr = draft.recipientAddress.takeIf { SolanaMath.isValidBase58Address(it) }
            selectedMint = draft.splTokenMint
                ?: state.sendPreselectedMint
                ?: availableAssets.firstOrNull()?.mint
                ?: "So11111111111111111111111111111111111111112"
            entryInFiat = false
            amountInput = if (draft.tokenAmount.isFinite() && draft.tokenAmount > 0.0 && draft.tokenAmount <= 1_000_000_000.0) {
                BigDecimal.valueOf(draft.tokenAmount)
                    .setScale(6, RoundingMode.DOWN)
                    .stripTrailingZeros()
                    .toPlainString()
            } else {
                ""
            }
            memoInput = draft.memo
            lockedReviewTokenAmount = null
            lockedReviewFiatUsd = null
            stepForward = true
            stepIndex = if (nextRecipient.isNotBlank()) SendStep.AMOUNT.ordinal else SendStep.RECIPIENT.ordinal
        }
    }

    // Advance automatically to Step 4 Receipt as soon as ViewModel records a submitted transfer,
    // and guard against blank Step 4 if receipt is cleared by a fresh Solana Pay URI or reset.
    LaunchedEffect(state.sendTransferReceipt?.signatureBase58) {
        if (state.sendTransferReceipt != null && stepIndex != SendStep.RECEIPT.ordinal) {
            stepForward = true
            stepIndex = SendStep.RECEIPT.ordinal
        } else if (state.sendTransferReceipt == null && stepIndex == SendStep.RECEIPT.ordinal) {
            stepForward = false
            stepIndex = if (recipientInput.isNotBlank()) SendStep.AMOUNT.ordinal else SendStep.RECIPIENT.ordinal
        }
    }

    // Keep matched contact name synced if recipient matches Address Book
    LaunchedEffect(recipientInput, resolvedRecipientAddr, state.addressBookContacts) {
        val clean = recipientInput.trim()
        val match = state.addressBookContacts.firstOrNull { c ->
            c.addressOrDomain.equals(clean, ignoreCase = true) ||
                (resolvedRecipientAddr != null && (
                    c.addressOrDomain.equals(resolvedRecipientAddr, ignoreCase = false) ||
                        c.resolvedAddress.equals(resolvedRecipientAddr, ignoreCase = false)
                    ))
        }
        selectedContactName = match?.name
    }

    val selectedAsset = remember(availableAssets, selectedMint) {
        availableAssets.firstOrNull { it.mint.equals(selectedMint, ignoreCase = true) }
            ?: availableAssets.firstOrNull()
            ?: SendAssetOption(
                mint = "So11111111111111111111111111111111111111112",
                symbol = "SOL",
                name = "Solana",
                imageUrl = state.market.solImageUrl,
                balance = state.solBalanceCluster ?: 0.0,
                priceUsd = state.market.solPriceUsd,
                isNativeSol = true,
            )
    }

    val currency = state.displayCurrency
    val usdToFiat = state.usdToDisplayRate
    val assetFiatPrice = selectedAsset.priceUsd * usdToFiat

    val parsedNumeric = amountInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
    val rawTokenAmount: Double = remember(parsedNumeric, entryInFiat, assetFiatPrice) {
        if (!parsedNumeric.isFinite() || parsedNumeric <= 0.0) 0.0
        else if (entryInFiat && assetFiatPrice > 0.0) parsedNumeric / assetFiatPrice
        else parsedNumeric
    }
    val tokenAmountOverflow = !rawTokenAmount.isFinite() || rawTokenAmount > 1_000_000_000_000.0
    val tokenAmount: Double = if (tokenAmountOverflow) 0.0 else rawTokenAmount
    val fiatAmountUsd: Double = remember(tokenAmount, selectedAsset.priceUsd) {
        if (tokenAmount.isFinite() && tokenAmount > 0.0 && selectedAsset.priceUsd > 0.0) {
            (tokenAmount * selectedAsset.priceUsd).takeIf { it.isFinite() } ?: 0.0
        } else {
            0.0
        }
    }

    val activeStep = SendStep.entries[stepIndex.coerceIn(0, SendStep.entries.lastIndex)]

    // Automatically run live Send Firewall (anti-poisoning + on-chain Mint/Program/ATA/unfunded check)
    LaunchedEffect(resolvedRecipientAddr, state.solanaCluster) {
        onInspectRecipient(resolvedRecipientAddr.orEmpty())
    }

    // Trigger live on-chain ATA check whenever entering Review step for an SPL / Token-2022 asset
    LaunchedEffect(activeStep, selectedAsset.mint, recipientInput, resolvedRecipientAddr, state.solanaCluster) {
        if (activeStep == SendStep.REVIEW) {
            val target = resolvedRecipientAddr ?: recipientInput.trim()
            onCheckRecipientAta(target, selectedAsset)
        }
    }

    fun navigateStep(target: SendStep) {
        if (target == SendStep.REVIEW) {
            lockedReviewTokenAmount = tokenAmount
            lockedReviewFiatUsd = fiatAmountUsd
        } else {
            lockedReviewTokenAmount = null
            lockedReviewFiatUsd = null
        }
        stepForward = target.ordinal >= stepIndex
        stepIndex = target.ordinal
    }

    BackHandler(enabled = true) {
        when {
            activeStep == SendStep.RECEIPT -> onDismiss()
            activeStep == SendStep.REVIEW -> navigateStep(SendStep.AMOUNT)
            activeStep == SendStep.AMOUNT && assetPickerExpanded -> assetPickerExpanded = false
            activeStep == SendStep.AMOUNT -> navigateStep(SendStep.RECIPIENT)
            else -> onDismiss()
        }
    }

    val recentRecipients = remember(state.ownWalletHistory, state.walletAddress, state.addressBookContacts) {
        val own = state.walletAddress
        val savedTargets = state.addressBookContacts.flatMap {
            listOfNotNull(it.addressOrDomain.lowercase(Locale.US), it.resolvedAddress?.lowercase(Locale.US))
        }.toSet()
        state.ownWalletHistory
            .filter { it.kind == WalletTxKind.SEND }
            .mapNotNull { it.counterparty?.trim() }
            .filter { addr ->
                SolanaMath.isValidBase58Address(addr) &&
                    addr != own &&
                    addr.lowercase(Locale.US) !in savedTargets
            }
            .distinct()
            .take(5)
    }

    VigilAmbientSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            // Top bar + slim 3-step editorial progress bar (hidden on final Receipt)
            if (activeStep != SendStep.RECEIPT) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    VigilSubScreenHeader(
                        title = when (activeStep) {
                            SendStep.RECIPIENT -> "Send"
                            SendStep.AMOUNT -> "Amount"
                            SendStep.REVIEW -> "Review transfer"
                            SendStep.RECEIPT -> "Transfer sent"
                        },
                        subtitle = when (activeStep) {
                            SendStep.RECIPIENT -> "Choose a saved contact or Solana address"
                            SendStep.AMOUNT -> "Pick SOL or any held token in your wallet"
                            SendStep.REVIEW -> "Confirm details before signing in your wallet"
                            SendStep.RECEIPT -> ""
                        },
                        onBack = {
                            when (activeStep) {
                                SendStep.RECIPIENT -> onDismiss()
                                SendStep.AMOUNT -> {
                                    if (assetPickerExpanded) assetPickerExpanded = false
                                    else navigateStep(SendStep.RECIPIENT)
                                }
                                SendStep.REVIEW -> navigateStep(SendStep.AMOUNT)
                                SendStep.RECEIPT -> onDismiss()
                            }
                        },
                        trailing = if (state.solanaCluster == "devnet") {
                            {
                                Text(
                                    text = "DEVNET",
                                    color = VigilPalette.Caution,
                                    fontFamily = VigilFonts.Mono,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp,
                                )
                            }
                        } else {
                            null
                        },
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (i in 0..2) {
                            val reached = i <= stepIndex
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (reached) VigilPalette.Volt else VigilPalette.SurfaceMid),
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = activeStep,
                transitionSpec = {
                    VigilMotion.pushPopScreenTransition(isPush = stepForward, reducedMotion = reducedMotion)
                },
                label = "send_step_transition",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) { step ->
                when (step) {
                    SendStep.RECIPIENT -> SendRecipientStep(
                        state = state,
                        recipientInput = recipientInput,
                        resolvedAddress = resolvedRecipientAddr,
                        contacts = state.addressBookContacts,
                        recentRecipients = recentRecipients,
                        onInputChange = { next ->
                            recipientInput = next
                            val trimmed = next.trim()
                            resolvedRecipientAddr = if (SolanaMath.isValidBase58Address(trimmed)) trimmed else null
                        },
                        onUseSuggestedOwnerWallet = { ownerAddr ->
                            recipientInput = ownerAddr
                            resolvedRecipientAddr = ownerAddr
                        },
                        onAcknowledgeFirewall = onAcknowledgeFirewall,
                        onSelectTarget = { target, resolved ->
                            keyboard?.hide()
                            recipientInput = target
                            resolvedRecipientAddr = resolved ?: target.takeIf { SolanaMath.isValidBase58Address(it) }
                            if (target.endsWith(".skr", ignoreCase = true) && resolved == null) {
                                onResolveSkr(target) { addr ->
                                    if (addr != null) {
                                        resolvedRecipientAddr = addr
                                        onInspectRecipient(addr)
                                    }
                                }
                            } else if (resolvedRecipientAddr != null) {
                                val targetAddr = resolvedRecipientAddr!!
                                val existingFw = state.sendFirewallReport?.takeIf { it.targetAddress == targetAddr }
                                val isTrustedContact = state.addressBookContacts.any { c ->
                                    c.addressOrDomain.equals(targetAddr, ignoreCase = false) ||
                                        c.resolvedAddress.equals(targetAddr, ignoreCase = false)
                                }
                                if (isTrustedContact && existingFw?.isHardBlocked != true) {
                                    navigateStep(SendStep.AMOUNT)
                                }
                            }
                        },
                        onContinue = {
                            keyboard?.hide()
                            val clean = recipientInput.trim()
                            if (clean.endsWith(".skr", ignoreCase = true)) {
                                if (resolvedRecipientAddr != null) {
                                    navigateStep(SendStep.AMOUNT)
                                } else {
                                    onResolveSkr(clean) { addr ->
                                        if (addr != null) {
                                            resolvedRecipientAddr = addr
                                            navigateStep(SendStep.AMOUNT)
                                        }
                                    }
                                }
                            } else if (SolanaMath.isValidBase58Address(clean)) {
                                resolvedRecipientAddr = clean
                                navigateStep(SendStep.AMOUNT)
                            }
                        },
                        onOpenScanner = onOpenScanner,
                        onOpenAddressBook = onOpenAddressBook,
                    )

                    SendStep.AMOUNT -> SendAmountStep(
                        state = state,
                        resolvedRecipientAddr = resolvedRecipientAddr,
                        recipientDisplay = selectedContactName
                            ?: recipientInput.trim().takeIf { it.endsWith(".skr", ignoreCase = true) }
                            ?: PriceFormatter.shortAddress(resolvedRecipientAddr ?: recipientInput.trim(), 6, 4),
                        selectedAsset = selectedAsset,
                        availableAssets = availableAssets,
                        assetPickerExpanded = assetPickerExpanded,
                        entryInFiat = entryInFiat,
                        amountInput = amountInput,
                        tokenAmount = tokenAmount,
                        fiatAmountUsd = fiatAmountUsd,
                        onChangeRecipient = { navigateStep(SendStep.RECIPIENT) },
                        onUseSuggestedOwner = { ownerWallet ->
                            recipientInput = ownerWallet
                            resolvedRecipientAddr = ownerWallet
                            onInspectRecipient(ownerWallet)
                        },
                        onAcknowledgeFirewall = onAcknowledgeFirewall,
                        onToggleAssetPicker = {
                            if (availableAssets.size > 1) {
                                assetPickerExpanded = !assetPickerExpanded
                            }
                        },
                        onSelectAsset = { opt ->
                            selectedMint = opt.mint
                            assetPickerExpanded = false
                            amountInput = ""
                            if (opt.priceUsd <= 0.0) entryInFiat = false
                        },
                        onToggleEntryMode = {
                            if (assetFiatPrice > 0.0) {
                                val nextFiat = !entryInFiat
                                entryInFiat = nextFiat
                                amountInput = if (nextFiat && fiatAmountUsd > 0.0) {
                                    val converted = (fiatAmountUsd * usdToFiat).takeIf { it.isFinite() } ?: 0.0
                                    val scale = if (currency.zeroDecimal) 0 else 2
                                    if (converted > 0.0) {
                                        BigDecimal.valueOf(converted)
                                            .setScale(scale, RoundingMode.DOWN)
                                            .stripTrailingZeros()
                                            .toPlainString()
                                    } else {
                                        ""
                                    }
                                } else if (!nextFiat && tokenAmount > 0.0 && tokenAmount.isFinite()) {
                                    BigDecimal.valueOf(tokenAmount)
                                        .setScale(6, RoundingMode.DOWN)
                                        .stripTrailingZeros()
                                        .toPlainString()
                                } else {
                                    ""
                                }
                            }
                        },
                        onApplyFraction = { fraction ->
                            val maxSpendable = if (selectedAsset.isNativeSol) {
                                (selectedAsset.balance - SolanaMath.FEE_BUFFER_SOL.toDouble()).coerceAtLeast(0.0)
                            } else {
                                selectedAsset.balance.coerceAtLeast(0.0)
                            }
                            val targetToken = maxSpendable * fraction
                            if (targetToken <= 0.0) {
                                amountInput = ""
                            } else if (entryInFiat && assetFiatPrice > 0.0) {
                                val targetFiat = targetToken * assetFiatPrice
                                val scale = if (currency.zeroDecimal) 0 else 2
                                amountInput = BigDecimal.valueOf(targetFiat)
                                    .setScale(scale, RoundingMode.DOWN)
                                    .stripTrailingZeros()
                                    .toPlainString()
                            } else {
                                val scale = if (selectedAsset.isNativeSol) 5 else 6
                                amountInput = BigDecimal.valueOf(targetToken)
                                    .setScale(scale, RoundingMode.DOWN)
                                    .stripTrailingZeros()
                                    .toPlainString()
                            }
                        },
                        onDigit = { key ->
                            val cur = amountInput
                            if (key == ".") {
                                if (entryInFiat && currency.zeroDecimal) return@SendAmountStep
                                if (cur.contains(".")) return@SendAmountStep
                                amountInput = if (cur.isEmpty()) "0." else "$cur."
                                return@SendAmountStep
                            }
                            if (cur == "0") {
                                amountInput = key
                                return@SendAmountStep
                            }
                            val dotIdx = cur.indexOf('.')
                            val maxDec = if (entryInFiat) (if (currency.zeroDecimal) 0 else 2) else 6
                            if (dotIdx >= 0 && cur.length - dotIdx - 1 >= maxDec) return@SendAmountStep
                            if (cur.length >= 13) return@SendAmountStep
                            amountInput = cur + key
                        },
                        onBackspace = {
                            amountInput = if (amountInput.length <= 1) "" else amountInput.dropLast(1)
                        },
                        onContinue = {
                            assetPickerExpanded = false
                            navigateStep(SendStep.REVIEW)
                        },
                    )

                    SendStep.REVIEW -> {
                        val finalReviewTokenAmount = lockedReviewTokenAmount ?: tokenAmount
                        val finalReviewFiatUsd = lockedReviewFiatUsd ?: fiatAmountUsd
                        SendReviewStep(
                            state = state,
                            asset = selectedAsset,
                            recipientRawInput = recipientInput.trim(),
                            resolvedAddress = resolvedRecipientAddr ?: recipientInput.trim(),
                            contactName = selectedContactName,
                            tokenAmount = finalReviewTokenAmount,
                            fiatAmountUsd = finalReviewFiatUsd,
                            memo = memoInput,
                            onMemoChange = { if (it.length <= 80) memoInput = it },
                            onAcknowledgeFirewall = onAcknowledgeFirewall,
                            onConnectWallet = onConnectWallet,
                            onSignAndSend = {
                                keyboard?.hide()
                                onExecuteTransfer(selectedAsset, recipientInput.trim(), finalReviewTokenAmount, memoInput)
                            },
                        )
                    }

                    SendStep.RECEIPT -> {
                        val receipt = state.sendTransferReceipt
                        if (receipt != null) {
                            SendReceiptStep(
                                receipt = receipt,
                                alreadySavedInContacts = state.addressBookContacts.any { c ->
                                    c.addressOrDomain.equals(receipt.recipientAddress, ignoreCase = false) ||
                                        c.resolvedAddress.equals(receipt.recipientAddress, ignoreCase = false) ||
                                        c.addressOrDomain.equals(receipt.recipientLabel, ignoreCase = true)
                                },
                                onSaveContact = onSaveContact,
                                onCopyFeedback = onCopyFeedback,
                                onDone = onDismiss,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SendRecipientStep(
    state: VigilUiState,
    recipientInput: String,
    resolvedAddress: String?,
    contacts: List<AddressBookContact>,
    recentRecipients: List<String>,
    onInputChange: (String) -> Unit,
    onUseSuggestedOwnerWallet: (String) -> Unit,
    onAcknowledgeFirewall: (String) -> Unit,
    onSelectTarget: (target: String, resolved: String?) -> Unit,
    onContinue: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenAddressBook: () -> Unit,
) {
    val ctx = LocalContext.current
    val trimmed = recipientInput.trim()
    val isSkr = trimmed.endsWith(".skr", ignoreCase = true) && trimmed.length > 4
    val isBase58 = SolanaMath.isValidBase58Address(trimmed)
    val isOwnWallet = !state.walletAddress.isNullOrBlank() &&
        (trimmed == state.walletAddress || resolvedAddress == state.walletAddress)
    val activeAddr = resolvedAddress ?: trimmed.takeIf { isBase58 }
    val firewallReport = state.sendFirewallReport?.takeIf { activeAddr != null && it.targetAddress == activeAddr }
    val firewallBlocked = firewallReport?.isHardBlocked == true
    val firewallNeedsAck = firewallReport?.requiresExplicitAck == true && state.sendFirewallAckAddress != activeAddr
    val canProceed = (isBase58 || isSkr) &&
        !isOwnWallet &&
        !state.isResolvingSkr &&
        !state.isCheckingSendFirewall &&
        !firewallBlocked &&
        !firewallNeedsAck

    val filteredContacts = remember(contacts, trimmed) {
        if (trimmed.isEmpty()) contacts
        else contacts.filter {
            it.name.contains(trimmed, ignoreCase = true) ||
                it.addressOrDomain.contains(trimmed, ignoreCase = true) ||
                it.note.contains(trimmed, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Address / .skr Input Field
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Recipient address or .skr name",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            if (recipientInput.isEmpty()) {
                                Text(
                                    text = "Paste Solana address or name.skr",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 15.sp,
                                )
                            }
                            BasicTextField(
                                value = recipientInput,
                                onValueChange = onInputChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = VigilPalette.InkPrimary,
                                    fontFamily = if (isBase58) VigilFonts.Mono else VigilFonts.Body,
                                    fontSize = 14.5.sp,
                                    fontWeight = FontWeight.Medium,
                                ),
                                cursorBrush = SolidColor(VigilPalette.Volt),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                keyboardActions = KeyboardActions(onNext = { if (canProceed) onContinue() }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (recipientInput.isNotEmpty()) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(VigilPalette.SurfaceMid)
                                    .vigilPressable(scaleDown = 0.92f) { onInputChange("") },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_close),
                                    contentDescription = "Clear",
                                    tint = VigilPalette.InkSecondary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .height(40.dp)
                                .vigilPressable(scaleDown = 0.96f) {
                                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    val pasted = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()
                                    if (!pasted.isNullOrBlank()) onInputChange(pasted)
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_paste),
                                    contentDescription = null,
                                    tint = VigilPalette.InkPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text("Paste", color = VigilPalette.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier
                                .height(40.dp)
                                .vigilPressable(scaleDown = 0.96f) { onOpenScanner() },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_qr),
                                    contentDescription = null,
                                    tint = VigilPalette.InkPrimary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Text("Scan QR", color = VigilPalette.InkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }

                    if (state.isResolvingSkr) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                color = VigilPalette.Volt,
                                strokeWidth = 2.dp,
                            )
                            Text("Resolving .skr domain on Solana...", color = VigilPalette.InkSecondary, fontSize = 12.sp)
                        }
                    } else if (isOwnWallet) {
                        Text(
                            text = "Cannot send to your own connected wallet address",
                            color = VigilPalette.Danger,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    } else if (trimmed.length >= 8 && !isBase58 && !isSkr && filteredContacts.isEmpty()) {
                        Text(
                            text = "Enter a valid Base58 Solana address or .skr name",
                            color = VigilPalette.Caution,
                            fontSize = 12.sp,
                        )
                    } else if (!state.skrLookupFeedback.isNullOrBlank()) {
                        Text(
                            text = state.skrLookupFeedback,
                            color = if (state.skrLookupFeedback.startsWith("Resolved")) VigilPalette.Safe else VigilPalette.Caution,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Live Send Firewall Card (Anti Address Poisoning + Token Mint / Program / ATA Burn Blocker + Unfunded Check)
            if (activeAddr != null && (state.isCheckingSendFirewall || firewallReport != null)) {
                SendFirewallCard(
                    isChecking = state.isCheckingSendFirewall,
                    report = firewallReport,
                    isAcknowledged = state.sendFirewallAckAddress == activeAddr,
                    onAcknowledge = { onAcknowledgeFirewall(activeAddr) },
                    onUseSuggestedOwnerWallet = onUseSuggestedOwnerWallet,
                )
            }

            // Saved Address Book Contacts
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Saved contacts",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = if (contacts.isEmpty()) "Add contact" else "Manage",
                        color = VigilPalette.Volt,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onOpenAddressBook() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
                if (filteredContacts.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.md),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .vigilPressable(scaleDown = 0.99f) { onOpenAddressBook() },
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(VigilPalette.SurfaceMid),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_contacts),
                                    contentDescription = null,
                                    tint = VigilPalette.InkSecondary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (contacts.isEmpty()) "No saved contacts yet" else "No matching contacts",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Save friends, wallets, or .skr domains for 1-tap transfers.",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                    }
                } else {
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.md),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            filteredContacts.forEachIndexed { idx, contact ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            HapticEngine.pulseTick(ctx)
                                            onSelectTarget(contact.addressOrDomain, contact.resolvedAddress)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(VigilPalette.SurfaceMid),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = contact.name.take(2).uppercase(Locale.US),
                                            color = VigilPalette.Volt,
                                            fontFamily = VigilFonts.Display,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = contact.name,
                                            color = VigilPalette.InkPrimary,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val sub = if (contact.addressOrDomain.endsWith(".skr", ignoreCase = true)) {
                                            contact.addressOrDomain
                                        } else {
                                            PriceFormatter.shortAddress(contact.addressOrDomain, 6, 6)
                                        }
                                        Text(
                                            text = if (contact.note.isNotBlank()) "$sub (${contact.note})" else sub,
                                            color = VigilPalette.InkMuted,
                                            fontFamily = if (contact.addressOrDomain.endsWith(".skr", true)) VigilFonts.Body else VigilFonts.Mono,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                        tint = VigilPalette.InkMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (idx < filteredContacts.lastIndex) {
                                    HorizontalDivider(
                                        color = VigilPalette.Hairline,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 64.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recent On-Chain Send Recipients
            if (recentRecipients.isNotEmpty() && trimmed.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Recent recipients",
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Surface(
                        shape = RoundedCornerShape(VigilRadius.md),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column {
                            recentRecipients.forEachIndexed { idx, addr ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            HapticEngine.pulseTick(ctx)
                                            onSelectTarget(addr, addr)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(VigilPalette.SurfaceMid),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_send),
                                            contentDescription = null,
                                            tint = VigilPalette.InkSecondary,
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                    Text(
                                        text = PriceFormatter.shortAddress(addr, 6, 6),
                                        color = VigilPalette.InkPrimary,
                                        fontFamily = VigilFonts.Mono,
                                        fontSize = 13.5.sp,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                        tint = VigilPalette.InkMuted,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                                if (idx < recentRecipients.lastIndex) {
                                    HorizontalDivider(
                                        color = VigilPalette.Hairline,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 60.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }

        Button(
            onClick = onContinue,
            enabled = canProceed,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VigilPalette.Volt,
                contentColor = VigilPalette.OnVolt,
                disabledContainerColor = VigilPalette.SurfaceMid,
                disabledContentColor = VigilPalette.InkMuted,
            ),
        ) {
            Text("Continue", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SendAmountStep(
    state: VigilUiState,
    resolvedRecipientAddr: String?,
    recipientDisplay: String,
    selectedAsset: SendAssetOption,
    availableAssets: List<SendAssetOption>,
    assetPickerExpanded: Boolean,
    entryInFiat: Boolean,
    amountInput: String,
    tokenAmount: Double,
    fiatAmountUsd: Double,
    onChangeRecipient: () -> Unit,
    onUseSuggestedOwner: (String) -> Unit,
    onAcknowledgeFirewall: (String) -> Unit,
    onToggleAssetPicker: () -> Unit,
    onSelectAsset: (SendAssetOption) -> Unit,
    onToggleEntryMode: () -> Unit,
    onApplyFraction: (Double) -> Unit,
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    onContinue: () -> Unit,
) {
    val currency = state.displayCurrency
    val usdToFiat = state.usdToDisplayRate
    val canFlipFiat = selectedAsset.priceUsd > 0.0

    val amountFirewall = state.sendFirewallReport?.takeIf {
        resolvedRecipientAddr != null && it.targetAddress == resolvedRecipientAddr
    }
    val minRentFloor = amountFirewall?.minRentSolRequired
    val validationError: String? = remember(tokenAmount, amountInput, selectedAsset, state.solBalanceCluster, minRentFloor) {
        val rawNum = amountInput.trim().replace(",", ".").toDoubleOrNull() ?: 0.0
        if (!tokenAmount.isFinite() || (rawNum > 0.0 && tokenAmount <= 0.0)) {
            "Amount exceeds supported maximum"
        } else if (tokenAmount <= 0.0) {
            null
        } else if (selectedAsset.isNativeSol) {
            val bd = BigDecimal.valueOf(tokenAmount)
            when {
                minRentFloor != null && tokenAmount < minRentFloor ->
                    "New 0-SOL wallet needs at least 0.000891 SOL for Solana rent exemption"
                SolanaMath.isBelowRentExempt(bd) -> "Minimum SOL transfer is 0.00089 SOL"
                !SolanaMath.hasSufficientSolWithFeeBuffer(selectedAsset.balance, bd) ->
                    "Insufficient SOL (keep 0.005 SOL for network fees)"
                else -> null
            }
        } else {
            when {
                tokenAmount > selectedAsset.balance * 1.000001 + 1e-8 ->
                    "Exceeds available ${selectedAsset.symbol} balance"
                (state.solBalanceCluster ?: 0.0) < 0.00001 ->
                    "Need SOL in your wallet to pay the Solana network fee"
                else -> null
            }
        }
    }

    val amountFirewallHardBlocked = amountFirewall?.isHardBlocked == true
    val amountFirewallNeedsAck = amountFirewall?.requiresExplicitAck == true &&
        state.sendFirewallAckAddress != resolvedRecipientAddr
    val showAmountFirewallCard = resolvedRecipientAddr != null && (
        state.isCheckingSendFirewall ||
            amountFirewallHardBlocked ||
            amountFirewall?.status == SendFirewallStatus.DANGER_ADDRESS_POISONING
        )

    val canReview = tokenAmount > 0.0 &&
        validationError == null &&
        !state.isCheckingSendFirewall &&
        !amountFirewallHardBlocked &&
        !amountFirewallNeedsAck

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Compact Recipient Pill (1-tap change)
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier
                    .fillMaxWidth()
                    .vigilPressable(scaleDown = 0.99f) { onChangeRecipient() },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("To", color = VigilPalette.InkMuted, fontSize = 13.sp)
                        Text(
                            text = recipientDisplay,
                            color = VigilPalette.InkPrimary,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "Change",
                        color = VigilPalette.Volt,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Immediate Send Firewall guard on Step 2 (essential when arriving directly from a Solana Pay DeepLink / QR!)
            if (showAmountFirewallCard && resolvedRecipientAddr != null) {
                SendFirewallCard(
                    isChecking = state.isCheckingSendFirewall,
                    report = amountFirewall,
                    isAcknowledged = state.sendFirewallAckAddress == resolvedRecipientAddr,
                    onUseSuggestedOwnerWallet = onUseSuggestedOwner,
                    onAcknowledge = { onAcknowledgeFirewall(resolvedRecipientAddr) },
                )
            }

            // Asset Selector Card (Native SOL + any held SPL / Token-2022)
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = availableAssets.size > 1) { onToggleAssetPicker() }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        VigilTokenAvatar(
                            symbol = selectedAsset.symbol,
                            imageUrl = selectedAsset.imageUrl,
                            size = 38.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = selectedAsset.symbol,
                                color = VigilPalette.InkPrimary,
                                fontFamily = VigilFonts.Display,
                                fontSize = 15.5.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "Available ${PriceFormatter.formatTokenQty(selectedAsset.balance)} ${selectedAsset.symbol}",
                                color = VigilPalette.InkMuted,
                                fontSize = 12.sp,
                            )
                        }
                        if (availableAssets.size > 1) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "${availableAssets.size} assets",
                                    color = VigilPalette.InkSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_chevron_down),
                                    contentDescription = "Choose token",
                                    tint = VigilPalette.InkSecondary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = assetPickerExpanded,
                        enter = expandVertically(tween(180)) + fadeIn(tween(140)),
                        exit = shrinkVertically(tween(150)) + fadeOut(tween(110)),
                    ) {
                        Column {
                            HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                            availableAssets.forEachIndexed { idx, opt ->
                                val isChosen = opt.mint.equals(selectedAsset.mint, ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isChosen) VigilPalette.SurfaceMid else Color.Transparent)
                                        .clickable { onSelectAsset(opt) }
                                        .padding(horizontal = 14.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(11.dp),
                                ) {
                                    VigilTokenAvatar(
                                        symbol = opt.symbol,
                                        imageUrl = opt.imageUrl,
                                        size = 32.dp,
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = opt.symbol,
                                            color = VigilPalette.InkPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Text(
                                            text = opt.name,
                                            color = VigilPalette.InkMuted,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = PriceFormatter.formatTokenQty(opt.balance),
                                            color = VigilPalette.InkPrimary,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        if (opt.valueUsd > 0.0) {
                                            Text(
                                                text = PriceFormatter.formatCompactDisplay(opt.valueUsd, currency, usdToFiat),
                                                color = VigilPalette.InkMuted,
                                                fontSize = 11.5.sp,
                                            )
                                        }
                                    }
                                }
                                if (idx < availableAssets.lastIndex) {
                                    HorizontalDivider(
                                        color = VigilPalette.Hairline,
                                        thickness = 0.5.dp,
                                        modifier = Modifier.padding(start = 56.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Hero Numeric Readout + Fiat/Token Conversion Flip
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val primaryReadout = if (entryInFiat) {
                    "${currency.symbol}${formatSendRawInput(amountInput, currency.code)}"
                } else {
                    "${formatSendRawInput(amountInput, "TOKEN")} ${selectedAsset.symbol}"
                }
                Text(
                    text = primaryReadout,
                    color = if (validationError != null) VigilPalette.Danger else VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (primaryReadout.length > 14) 28.sp else 36.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )

                val secondaryReadout = when {
                    entryInFiat -> "≈ ${PriceFormatter.formatTokenQty(tokenAmount)} ${selectedAsset.symbol}"
                    fiatAmountUsd > 0.0 -> "≈ ${PriceFormatter.formatDisplayPrice(fiatAmountUsd, currency, usdToFiat)}"
                    else -> "Enter amount to send"
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = secondaryReadout,
                        color = VigilPalette.InkSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    if (canFlipFiat) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = VigilPalette.SurfaceMid,
                            modifier = Modifier.vigilPressable(scaleDown = 0.94f) { onToggleEntryMode() },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_swap),
                                    contentDescription = "Switch unit",
                                    tint = VigilPalette.Volt,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = if (entryInFiat) selectedAsset.symbol else currency.code,
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }

                if (validationError != null) {
                    Text(
                        text = validationError,
                        color = VigilPalette.Danger,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    )
                }
            }

            // Quick Percentage Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf("25%" to 0.25, "50%" to 0.50, "75%" to 0.75, "Max" to 1.0).forEach { (label, frac) ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.SurfaceLow,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .vigilPressable(scaleDown = 0.95f) { onApplyFraction(frac) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = label,
                                color = if (label == "Max") VigilPalette.Volt else VigilPalette.InkPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }

        // Bottom Keypad + Continue CTA
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            VigilNumericKeypad(
                onDigit = onDigit,
                onBackspace = onBackspace,
            )
            Button(
                onClick = onContinue,
                enabled = canReview,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = VigilPalette.Volt,
                    contentColor = VigilPalette.OnVolt,
                    disabledContainerColor = VigilPalette.SurfaceMid,
                    disabledContentColor = VigilPalette.InkMuted,
                ),
            ) {
                Text("Review transfer", fontSize = 15.5.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun SendReviewStep(
    state: VigilUiState,
    asset: SendAssetOption,
    recipientRawInput: String,
    resolvedAddress: String,
    contactName: String?,
    tokenAmount: Double,
    fiatAmountUsd: Double,
    memo: String,
    onMemoChange: (String) -> Unit,
    onAcknowledgeFirewall: (String) -> Unit,
    onConnectWallet: () -> Unit,
    onSignAndSend: () -> Unit,
) {
    val currency = state.displayCurrency
    val usdToFiat = state.usdToDisplayRate
    val isConnected = !state.walletAddress.isNullOrBlank()
    val hasSufficientSolForAta = asset.isNativeSol ||
        !state.recipientNeedsAtaCreation ||
        (state.solBalanceCluster ?: 0.0) >= 0.00206
    val reviewFirewall = state.sendFirewallReport?.takeIf { it.targetAddress == resolvedAddress }
    val reviewBlocked = state.isCheckingSendFirewall ||
        reviewFirewall?.isHardBlocked == true ||
        (reviewFirewall?.requiresExplicitAck == true && state.sendFirewallAckAddress != resolvedAddress)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Transfer Amount Hero Card
            Surface(
                shape = RoundedCornerShape(VigilRadius.lg),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp, horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    VigilTokenAvatar(
                        symbol = asset.symbol,
                        imageUrl = asset.imageUrl,
                        size = 46.dp,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "-${PriceFormatter.formatTokenQty(tokenAmount)} ${asset.symbol}",
                        color = VigilPalette.InkPrimary,
                        fontFamily = VigilFonts.Display,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (fiatAmountUsd > 0.0) {
                        Text(
                            text = PriceFormatter.formatDisplayPrice(fiatAmountUsd, currency, usdToFiat),
                            color = VigilPalette.InkSecondary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }

            // Anti-Poisoning 6+6 Address Verification Card
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Recipient", color = VigilPalette.InkMuted, fontSize = 12.sp)
                        if (contactName != null || recipientRawInput.endsWith(".skr", ignoreCase = true)) {
                            Text(
                                text = contactName ?: recipientRawInput,
                                color = VigilPalette.InkPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    val annotatedAddr = remember(resolvedAddress) {
                        buildAnnotatedString {
                            if (resolvedAddress.length > 12) {
                                withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                    append(resolvedAddress.take(6))
                                }
                                withStyle(SpanStyle(color = VigilPalette.InkSecondary)) {
                                    append(resolvedAddress.substring(6, resolvedAddress.length - 6))
                                }
                                withStyle(SpanStyle(color = VigilPalette.Volt, fontWeight = FontWeight.Bold)) {
                                    append(resolvedAddress.takeLast(6))
                                }
                            } else {
                                withStyle(SpanStyle(color = VigilPalette.InkPrimary)) {
                                    append(resolvedAddress)
                                }
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = VigilPalette.SurfaceMid,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = annotatedAddr,
                            fontFamily = VigilFonts.Mono,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                    Text(
                        text = "Verify the highlighted first 6 and last 6 characters match the intended wallet.",
                        color = VigilPalette.InkMuted,
                        fontSize = 11.5.sp,
                    )
                }
            }

            if (state.isCheckingSendFirewall || (reviewFirewall != null && reviewFirewall.status != SendFirewallStatus.SAFE_CONTACT &&
                reviewFirewall.status != SendFirewallStatus.SAFE_KNOWN_WALLET)
            ) {
                SendFirewallCard(
                    isChecking = state.isCheckingSendFirewall,
                    report = reviewFirewall,
                    isAcknowledged = state.sendFirewallAckAddress == resolvedAddress,
                    onAcknowledge = { onAcknowledgeFirewall(resolvedAddress) },
                    onUseSuggestedOwnerWallet = null,
                )
            }

            // Network & Fee Breakdown
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReviewDetailRow(
                        label = "Network",
                        value = if (state.solanaCluster == "devnet") "Solana Devnet" else "Solana Mainnet",
                        valueColor = if (state.solanaCluster == "devnet") VigilPalette.Caution else VigilPalette.InkPrimary,
                    )
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    ReviewDetailRow(
                        label = "Asset",
                        value = if (asset.isNativeSol) "Native SOL" else "${asset.name} (SPL token)",
                    )
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    ReviewDetailRow(
                        label = "Network fee",
                        value = "~0.000005 SOL",
                    )
                    if (!asset.isNativeSol) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Token account", color = VigilPalette.InkMuted, fontSize = 13.sp)
                            when {
                                state.isCheckingRecipientAta -> {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(12.dp),
                                            color = VigilPalette.Volt,
                                            strokeWidth = 1.6.dp,
                                        )
                                        Text("Checking...", color = VigilPalette.InkSecondary, fontSize = 13.sp)
                                    }
                                }
                                state.recipientNeedsAtaCreation -> {
                                    Text(
                                        text = "+0.00204 SOL rent",
                                        color = VigilPalette.Caution,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                else -> {
                                    Text(
                                        text = "Active (0 SOL rent)",
                                        color = VigilPalette.Safe,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                        if (state.recipientNeedsAtaCreation) {
                            Text(
                                text = "Recipient has not held ${asset.symbol} yet. Solana requires a one-time ~0.00204 SOL rent deposit to initialize their token account.",
                                color = if (hasSufficientSolForAta) VigilPalette.InkSecondary else VigilPalette.Danger,
                                fontSize = 11.5.sp,
                                lineHeight = 16.sp,
                            )
                        }
                    }
                }
            }

            // Optional Payment Note (SPL Memo v2)
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text("Note (optional)", color = VigilPalette.InkMuted, fontSize = 12.sp)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (memo.isEmpty()) {
                            Text(
                                text = "Add a short on-chain memo",
                                color = VigilPalette.InkMuted,
                                fontSize = 14.sp,
                            )
                        }
                        BasicTextField(
                            value = memo,
                            onValueChange = onMemoChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = VigilPalette.InkPrimary,
                                fontSize = 14.sp,
                            ),
                            cursorBrush = SolidColor(VigilPalette.Volt),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            if (state.isPinEnabled && state.requireAuthForTransactions) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_v_lock),
                        contentDescription = null,
                        tint = VigilPalette.InkMuted,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "PIN or biometrics required before opening your wallet",
                        color = VigilPalette.InkMuted,
                        fontSize = 12.sp,
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
        }

        Button(
            onClick = { if (isConnected) onSignAndSend() else onConnectWallet() },
            enabled = !state.txInFlight &&
                !reviewBlocked &&
                (asset.isNativeSol || !state.isCheckingRecipientAta) &&
                (!isConnected || hasSufficientSolForAta),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .height(54.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = VigilPalette.Volt,
                contentColor = VigilPalette.OnVolt,
                disabledContainerColor = VigilPalette.SurfaceMid,
                disabledContentColor = VigilPalette.InkMuted,
            ),
        ) {
            if (state.txInFlight) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = VigilPalette.OnVolt,
                    strokeWidth = 2.dp,
                )
                Spacer(Modifier.width(10.dp))
                Text("Waiting for wallet...", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            } else {
                Text(
                    text = if (isConnected) "Sign & send ${asset.symbol}" else "Connect wallet to send",
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SendReceiptStep(
    receipt: SendTransferReceipt,
    alreadySavedInContacts: Boolean,
    onSaveContact: (name: String, addressOrDomain: String, note: String) -> String?,
    onCopyFeedback: (String) -> Unit,
    onDone: () -> Unit,
) {
    val ctx = LocalContext.current
    var showInlineSave by remember { mutableStateOf(false) }
    var contactLabel by remember(receipt.recipientAddress) {
        mutableStateOf(
            if (receipt.recipientLabel.endsWith(".skr", ignoreCase = true)) {
                receipt.recipientLabel.substringBefore(".")
            } else {
                ""
            },
        )
    }
    var savedLocally by remember { mutableStateOf(false) }
    var saveErr by remember { mutableStateOf<String?>(null) }

    val badgeScale by animateFloatAsState(
        targetValue = if (receipt.isConfirmed) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "receipt_badge_scale",
    )

    val isFailed = receipt.status.contains("Fail", ignoreCase = true)
    val statusTint = when {
        isFailed -> VigilPalette.Danger
        receipt.isConfirmed -> VigilPalette.Safe
        else -> VigilPalette.Volt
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
                .padding(top = 24.dp),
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
                VexMascot(
                    mood = when {
                        isFailed -> VexMood.ALERT
                        receipt.isConfirmed -> VexMood.SAFE
                        else -> VexMood.SCAN
                    },
                    size = 92.dp,
                )
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "-${PriceFormatter.formatTokenQty(receipt.tokenAmount)} ${receipt.assetSymbol}",
                    color = VigilPalette.InkPrimary,
                    fontFamily = VigilFonts.Display,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                )
                if (receipt.fiatFormatted.isNotBlank()) {
                    Text(
                        text = receipt.fiatFormatted,
                        color = VigilPalette.InkSecondary,
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!receipt.isConfirmed && !isFailed) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            color = statusTint,
                            strokeWidth = 1.6.dp,
                        )
                    } else {
                        Icon(
                            painter = painterResource(
                                if (isFailed) R.drawable.ic_risk_warning else R.drawable.ic_v_check,
                            ),
                            contentDescription = null,
                            tint = statusTint,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                    Text(
                        text = receipt.status,
                        color = statusTint,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            // Receipt Details Card
            Surface(
                shape = RoundedCornerShape(VigilRadius.md),
                color = VigilPalette.SurfaceLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ReviewDetailRow(label = "To", value = receipt.recipientLabel)
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    ReviewDetailRow(
                        label = "Address",
                        value = PriceFormatter.shortAddress(receipt.recipientAddress, 6, 6),
                        mono = true,
                    )
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    ReviewDetailRow(
                        label = "Network",
                        value = if (receipt.cluster.equals("devnet", ignoreCase = true)) "Solana Devnet" else "Solana Mainnet",
                    )
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    ReviewDetailRow(label = "Fee", value = receipt.feeSummary)
                    if (receipt.memo.isNotBlank()) {
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        ReviewDetailRow(label = "Note", value = receipt.memo)
                    }
                    HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Solana transaction", receipt.signatureBase58))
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
                                text = PriceFormatter.shortAddress(receipt.signatureBase58, 6, 6),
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

            // 1-Tap Save Recipient to Address Book
            if (!alreadySavedInContacts && !savedLocally) {
                Surface(
                    shape = RoundedCornerShape(VigilRadius.md),
                    color = VigilPalette.SurfaceLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showInlineSave = !showInlineSave },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_v_contacts),
                                contentDescription = null,
                                tint = VigilPalette.Volt,
                                modifier = Modifier.size(18.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Save recipient to Address Book",
                                    color = VigilPalette.InkPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    text = "Send again in one tap next time",
                                    color = VigilPalette.InkMuted,
                                    fontSize = 12.sp,
                                )
                            }
                            Text(
                                text = if (showInlineSave) "Hide" else "Save",
                                color = VigilPalette.Volt,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }

                        AnimatedVisibility(visible = showInlineSave) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = VigilPalette.SurfaceMid,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                        if (contactLabel.isEmpty()) {
                                            Text("Contact name (e.g. Alex)", color = VigilPalette.InkMuted, fontSize = 13.5.sp)
                                        }
                                        BasicTextField(
                                            value = contactLabel,
                                            onValueChange = {
                                                contactLabel = it
                                                saveErr = null
                                            },
                                            singleLine = true,
                                            textStyle = TextStyle(color = VigilPalette.InkPrimary, fontSize = 14.sp),
                                            cursorBrush = SolidColor(VigilPalette.Volt),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                                if (saveErr != null) {
                                    Text(saveErr!!, color = VigilPalette.Danger, fontSize = 12.sp)
                                }
                                Button(
                                    onClick = {
                                        val err = onSaveContact(contactLabel, receipt.recipientAddress, "")
                                        if (err == null) {
                                            savedLocally = true
                                            showInlineSave = false
                                        } else {
                                            saveErr = err
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(44.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = VigilPalette.SurfaceHigh,
                                        contentColor = VigilPalette.InkPrimary,
                                    ),
                                ) {
                                    Text("Save contact", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            // Share & Solscan Action Row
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
                        .vigilPressable(scaleDown = 0.97f) {
                            val summary = buildString {
                                append("Sent ${PriceFormatter.formatTokenQty(receipt.tokenAmount)} ${receipt.assetSymbol}")
                                if (receipt.fiatFormatted.isNotBlank()) append(" (${receipt.fiatFormatted})")
                                append(" on Solana ${receipt.cluster}\n")
                                append("To: ${receipt.recipientAddress}\n")
                                append("Solscan: ${receipt.explorerUrl}")
                            }
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            runCatching { ctx.startActivity(Intent.createChooser(share, "Share transfer receipt")) }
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
                        .vigilPressable(scaleDown = 0.97f) {
                            runCatching {
                                ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(receipt.explorerUrl)))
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
private fun ReviewDetailRow(
    label: String,
    value: String,
    valueColor: Color = VigilPalette.InkPrimary,
    mono: Boolean = false,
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
            color = valueColor,
            fontFamily = if (mono) VigilFonts.Mono else VigilFonts.Body,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
        )
    }
}

private fun formatSendRawInput(raw: String, @Suppress("UNUSED_PARAMETER") modeCode: String): String {
    if (raw.isEmpty()) return "0"
    val parts = raw.split(".")
    val intPart = parts.firstOrNull().orEmpty()
    val grouped = intPart.reversed().chunked(3).joinToString(separator = ",").reversed()
    return if (parts.size > 1) {
        "$grouped.${parts[1]}"
    } else {
        grouped
    }
}

@Composable
private fun SendFirewallCard(
    isChecking: Boolean,
    report: SendFirewallReport?,
    isAcknowledged: Boolean,
    onAcknowledge: () -> Unit,
    onUseSuggestedOwnerWallet: ((String) -> Unit)?,
) {
    if (isChecking && report == null) {
        Surface(
            shape = RoundedCornerShape(VigilRadius.md),
            color = VigilPalette.SurfaceLow,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    color = VigilPalette.Volt,
                    strokeWidth = 2.dp,
                )
                Text(
                    text = "Verifying recipient on Solana...",
                    color = VigilPalette.InkSecondary,
                    fontSize = 12.5.sp,
                )
            }
        }
        return
    }
    if (report == null) return

    val isDanger = report.isHardBlocked || report.status == SendFirewallStatus.DANGER_ADDRESS_POISONING
    val isCaution = report.status == SendFirewallStatus.CAUTION_UNFUNDED_WALLET ||
        report.status == SendFirewallStatus.CAUTION_UNVERIFIED_OFFLINE
    val isSafe = report.status == SendFirewallStatus.SAFE_CONTACT ||
        report.status == SendFirewallStatus.SAFE_KNOWN_WALLET

    val bgColor = when {
        isDanger -> VigilPalette.DangerDiffTint
        isCaution -> VigilPalette.CautionSurface
        else -> VigilPalette.SafeSurface
    }
    val accentColor = when {
        isDanger -> VigilPalette.Danger
        isCaution -> VigilPalette.Caution
        else -> VigilPalette.Safe
    }

    Surface(
        shape = RoundedCornerShape(VigilRadius.md),
        color = bgColor,
        border = BorderStroke(1.dp, accentColor.copy(alpha = if (isDanger) 0.55f else 0.32f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (isDanger) {
                    VexMascot(
                        mood = VexMood.ALERT,
                        size = 40.dp,
                        interactive = false,
                        showShadow = false,
                    )
                } else {
                    Icon(
                        painter = painterResource(
                            if (isSafe) R.drawable.ic_risk_verified else R.drawable.ic_risk_warning,
                        ),
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = report.title,
                            color = accentColor,
                            fontFamily = VigilFonts.Display,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                        )
                        if (isChecking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(11.dp),
                                color = accentColor,
                                strokeWidth = 1.6.dp,
                            )
                        }
                    }
                    Text(
                        text = report.detail,
                        color = VigilPalette.InkPrimary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                }
            }

            // Visual side-by-side poisoning diff (matching edges vs differing middle)
            val lookalikeAddr = report.poisonedLookalikeAddress
            if (report.status == SendFirewallStatus.DANGER_ADDRESS_POISONING && lookalikeAddr != null) {
                val pLen = report.poisonMatchPrefixLen.coerceIn(4, 8)
                val sLen = report.poisonMatchSuffixLen.coerceIn(4, 8)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = VigilPalette.Canvas.copy(alpha = 0.72f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Entered address (untrusted)",
                            color = VigilPalette.Danger,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = highlightAddressDiff(report.targetAddress, pLen, sLen, edgeColor = VigilPalette.Danger),
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                        HorizontalDivider(color = VigilPalette.Hairline, thickness = 0.5.dp)
                        Text(
                            text = "${report.poisonedLookalikeLabel ?: "Trusted wallet"} (saved/recent)",
                            color = VigilPalette.Safe,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = highlightAddressDiff(lookalikeAddr, pLen, sLen, edgeColor = VigilPalette.Safe),
                            fontFamily = VigilFonts.Mono,
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }

            // 1-tap Auto-Fix when user accidentally pasted an SPL Token Account (ATA) instead of wallet
            val ownerSuggestion = report.suggestedOwnerWallet
            if (report.status == SendFirewallStatus.BLOCKED_TOKEN_ACCOUNT &&
                ownerSuggestion != null &&
                onUseSuggestedOwnerWallet != null
            ) {
                Button(
                    onClick = { onUseSuggestedOwnerWallet(ownerSuggestion) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = VigilPalette.Volt,
                        contentColor = VigilPalette.OnVolt,
                    ),
                    modifier = Modifier.fillMaxWidth().height(42.dp),
                ) {
                    Text(
                        text = "Use owner wallet (${PriceFormatter.shortAddress(ownerSuggestion, 4, 4)})",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Explicit acknowledgement gate for Address Poisoning warnings
            if (report.requiresExplicitAck) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isAcknowledged) VigilPalette.SurfaceMid else VigilPalette.Canvas.copy(alpha = 0.65f),
                    border = BorderStroke(
                        1.dp,
                        if (isAcknowledged) VigilPalette.Volt else VigilPalette.Danger.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = !isAcknowledged) { onAcknowledge() },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(if (isAcknowledged) VigilPalette.Volt else VigilPalette.SurfaceHigh),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isAcknowledged) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_v_check),
                                    contentDescription = null,
                                    tint = VigilPalette.OnVolt,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                        Text(
                            text = if (isAcknowledged) {
                                "Full address verified manually"
                            } else {
                                "I verified every character of this address"
                            },
                            color = VigilPalette.InkPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

private fun highlightAddressDiff(
    addr: String,
    prefixLen: Int,
    suffixLen: Int,
    edgeColor: Color,
) = buildAnnotatedString {
    if (addr.length <= prefixLen + suffixLen) {
        withStyle(SpanStyle(color = VigilPalette.InkPrimary)) { append(addr) }
        return@buildAnnotatedString
    }
    withStyle(SpanStyle(color = edgeColor, fontWeight = FontWeight.Bold)) {
        append(addr.take(prefixLen))
    }
    withStyle(SpanStyle(color = VigilPalette.InkPrimary, fontWeight = FontWeight.SemiBold)) {
        append(addr.substring(prefixLen, addr.length - suffixLen))
    }
    withStyle(SpanStyle(color = edgeColor, fontWeight = FontWeight.Bold)) {
        append(addr.takeLast(suffixLen))
    }
}
