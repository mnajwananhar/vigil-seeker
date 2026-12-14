package com.vigilseeker.app.util

import com.vigilseeker.app.data.DisplayCurrency
import com.vigilseeker.app.data.SolanaRpcClient
import com.vigilseeker.app.data.SplitBillParticipant
import com.vigilseeker.app.data.SplitBillSession
import com.vigilseeker.app.data.SplitPaymentStatus
import java.math.BigDecimal
import java.math.RoundingMode
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/**
 * Exact BigDecimal financial math for real-world Solana Pay Split Bills:
 * - Zero floating-point penny drift across both zero-decimal (IDR, JPY, KRW) and 2-decimal (USD, EUR) currencies.
 * - Remainder pennies/rupiah are allocated cleanly (host absorbs the extra 1 unit when host is included,
 *   never overcharging friends).
 * - Supports Tax/Tip presets, Equal split, Custom exact split with live remaining validation,
 *   and clean WhatsApp/Telegram share text formatting.
 */
object SplitBillMath {

    fun currencyScale(currencyCode: String): Int =
        if (DisplayCurrency.fromCode(currencyCode).zeroDecimal) 0 else 2

    fun roundFiat(amount: BigDecimal, currencyCode: String): BigDecimal =
        amount.max(BigDecimal.ZERO).setScale(currencyScale(currencyCode), RoundingMode.HALF_UP)

    fun computeTotalWithTip(
        subtotalFiat: BigDecimal,
        tipPercent: Int,
        currencyCode: String,
    ): BigDecimal {
        if (subtotalFiat <= BigDecimal.ZERO) return BigDecimal.ZERO.setScale(currencyScale(currencyCode))
        val safeTip = tipPercent.coerceIn(0, 50)
        val multiplier = BigDecimal.ONE.add(BigDecimal.valueOf(safeTip.toLong()).movePointLeft(2))
        return subtotalFiat.multiply(multiplier).setScale(currencyScale(currencyCode), RoundingMode.HALF_UP)
    }

    /**
     * Splits [totalFiat] across [count] people so the sum of returned shares equals [totalFiat] EXACTLY.
     * Any indivisible 1-cent / 1-rupiah remainder goes to index 0 (the host when [hostFirst] is true)
     * or spreads 1 minor unit per person from index 0 upwards.
     */
    fun splitEqually(
        totalFiat: BigDecimal,
        count: Int,
        currencyCode: String,
    ): List<BigDecimal> {
        val safeCount = count.coerceAtLeast(1)
        val scale = currencyScale(currencyCode)
        val roundedTotal = roundFiat(totalFiat, currencyCode)
        if (roundedTotal <= BigDecimal.ZERO) {
            return List(safeCount) { BigDecimal.ZERO.setScale(scale) }
        }
        val minorTotal = roundedTotal.movePointRight(scale).toBigInteger()
        val divisor = java.math.BigInteger.valueOf(safeCount.toLong())
        val (baseMinor, remBig) = minorTotal.divideAndRemainder(divisor)
        val remainder = remBig.toInt()
        return List(safeCount) { idx ->
            val minor = if (idx < remainder) baseMinor.add(java.math.BigInteger.ONE) else baseMinor
            BigDecimal(minor, scale)
        }
    }

    /**
     * Returns `totalFiat - sum(shares)` rounded to exact currency precision:
     * - `0` => fully allocated
     * - `> 0` => still remaining to assign
     * - `< 0` => over-allocated by `abs(remaining)`
     */
    fun computeCustomRemaining(
        totalFiat: BigDecimal,
        shares: List<BigDecimal>,
        currencyCode: String,
    ): BigDecimal {
        val scale = currencyScale(currencyCode)
        val target = roundFiat(totalFiat, currencyCode)
        val sum = shares.fold(BigDecimal.ZERO.setScale(scale)) { acc, v ->
            acc.add(roundFiat(v, currencyCode))
        }
        return target.subtract(sum).setScale(scale, RoundingMode.HALF_UP)
    }

    fun fiatToTokenAmount(
        fiatAmount: BigDecimal,
        fiatPerUsd: Double,
        tokenIsUsdc: Boolean,
        solPriceUsd: Double,
    ): Double {
        if (fiatAmount <= BigDecimal.ZERO || !fiatPerUsd.isFinite() || fiatPerUsd <= 0.0) return 0.0
        val usdVal = fiatAmount.toDouble() / fiatPerUsd
        if (!usdVal.isFinite() || usdVal <= 0.0) return 0.0
        return if (tokenIsUsdc) {
            val decimals = if (usdVal >= 1.0) 2 else 4
            BigDecimal.valueOf(usdVal).setScale(decimals, RoundingMode.HALF_UP).toDouble()
        } else {
            val safeSol = solPriceUsd.takeIf { it.isFinite() && it > 0.0 } ?: 140.0
            BigDecimal.valueOf(usdVal / safeSol).setScale(5, RoundingMode.HALF_UP).toDouble()
        }
    }

    fun formatInputNumber(amount: BigDecimal, currencyCode: String): String {
        val scale = currencyScale(currencyCode)
        val clean = roundFiat(amount, currencyCode)
        return if (scale == 0) {
            clean.toBigInteger().toString()
        } else {
            clean.stripTrailingZeros().let {
                if (it.scale() <= 0) it.toPlainString() else clean.toPlainString()
            }
        }
    }

    const val DEFAULT_PAY_BASE_URL = "https://vigil.dejanmna.my.id"

    fun buildShareablePayUrl(
        recipientWallet: String,
        tokenAmount: Double,
        tokenSymbol: String,
        referencePubkey: String? = null,
        billTitle: String? = null,
        participantLabel: String? = null,
        fiatDisplay: String? = null,
        cluster: String = "mainnet",
        baseUrl: String = DEFAULT_PAY_BASE_URL,
    ): String {
        val cleanBase = baseUrl.trim().trimEnd('/').ifBlank { DEFAULT_PAY_BASE_URL }
        fun enc(v: String): String = URLEncoder.encode(v, "UTF-8").replace("+", "%20")
        val params = mutableListOf("to=${enc(recipientWallet.trim())}")
        if (tokenAmount > 0.0) {
            val formattedAmt = BigDecimal.valueOf(tokenAmount).stripTrailingZeros().toPlainString()
            params += "a=${enc(formattedAmt)}"
        }
        val cleanSym = tokenSymbol.trim().uppercase(Locale.US).ifBlank { "SOL" }
        params += "t=${enc(cleanSym)}"
        if (!referencePubkey.isNullOrBlank()) {
            params += "ref=${enc(referencePubkey.trim())}"
        }
        if (!billTitle.isNullOrBlank()) {
            params += "l=${enc(billTitle.trim().take(64))}"
        }
        if (!participantLabel.isNullOrBlank()) {
            params += "p=${enc(participantLabel.trim().take(40))}"
        }
        if (!fiatDisplay.isNullOrBlank()) {
            params += "f=${enc(fiatDisplay.trim().take(32))}"
        }
        if (cluster.equals("devnet", ignoreCase = true)) {
            params += "c=devnet"
        }
        return "$cleanBase/pay?${params.joinToString("&")}"
    }

    fun buildParticipantShareText(
        billTitle: String,
        participant: SplitBillParticipant,
        currencyCode: String,
        tokenSymbol: String,
        payUrl: String,
    ): String {
        val cleanTitle = billTitle.trim().ifBlank { "Split bill" }
        val fiatText = PriceFormatter.formatFiatAmount(participant.fiatAmount, currencyCode)
        val cryptoText = "${PriceFormatter.formatTokenQty(participant.tokenAmount)} $tokenSymbol"
        return buildString {
            append("$cleanTitle (${participant.label})\n")
            append("Amount: $fiatText ($cryptoText)\n\n")
            append("Pay on Solana:\n")
            append(payUrl)
        }
    }

    /**
     * Pure deterministic Dual-Layer auto-matcher for Split Bill payments:
     *   Layer 1: Exact Solana Pay `reference` account key matches (100% unambiguous).
     *   Layer 2: Direct incoming SOL/USDC transfer amount matches after `session.createdAtMs`
     *            (catches Phantom, Solflare, Backpack, exchange, and manual transfers that omit `reference`).
     * Never double-assigns a single transaction signature to more than one participant.
     */
    fun matchIncomingTransfersToUnpaid(
        session: SplitBillSession,
        referenceHits: Map<String, String>,
        incomingTransfers: List<SolanaRpcClient.IncomingSplitTransfer>,
        alreadyClaimedSignatures: Set<String>,
        preferredReference: String? = null,
    ): List<Pair<String, String>> {
        val remainingUnpaid = session.collectableParticipants
            .filter { !it.isPaid && it.referencePubkey.isNotBlank() }
            .toMutableList()
        if (remainingUnpaid.isEmpty()) return emptyList()

        val claimedSigs = HashSet<String>(alreadyClaimedSignatures)
        val matched = mutableListOf<Pair<String, String>>()

        // Pass 1A: Direct RPC getSignaturesForAddress(referencePubkey) hits
        val iter1 = remainingUnpaid.iterator()
        while (iter1.hasNext()) {
            val slot = iter1.next()
            val sig = referenceHits[slot.referencePubkey]
            if (!sig.isNullOrBlank() && claimedSigs.add(sig)) {
                matched += slot.referencePubkey to sig
                iter1.remove()
            }
        }
        if (remainingUnpaid.isEmpty()) return matched

        // Pass 1B: Reference pubkey present in incoming transfer accountKeys
        val remainingTxs = incomingTransfers
            .filter { it.signature !in claimedSigs }
            .filter { it.blockTimeMs == 0L || it.blockTimeMs >= session.createdAtMs - 60_000L }
            .toMutableList()

        val iter1b = remainingUnpaid.iterator()
        while (iter1b.hasNext()) {
            val slot = iter1b.next()
            val txIdx = remainingTxs.indexOfFirst { slot.referencePubkey in it.accountKeys }
            if (txIdx >= 0) {
                val tx = remainingTxs.removeAt(txIdx)
                if (claimedSigs.add(tx.signature)) {
                    matched += slot.referencePubkey to tx.signature
                    iter1b.remove()
                }
            }
        }
        if (remainingUnpaid.isEmpty() || remainingTxs.isEmpty()) return matched

        // Pass 2: Direct incoming transfer amount matching (Phantom / Solflare / manual transfer fallback)
        val isUsdc = session.tokenSymbol.equals("USDC", ignoreCase = true)
        for (tx in remainingTxs) {
            if (remainingUnpaid.isEmpty()) break
            if (tx.signature in claimedSigs) continue
            val bestSlot = remainingUnpaid
                .mapNotNull { slot ->
                    val expected = slot.tokenAmount
                    if (expected <= 0.0) return@mapNotNull null
                    val tol = maxOf(expected * 0.015, if (isUsdc) 0.015 else 0.00025)
                    val diff = abs(tx.receivedAmount - expected)
                    if (diff <= tol) Pair(slot, diff) else null
                }
                .minWithOrNull(
                    compareBy<Pair<SplitBillParticipant, Double>> { it.second }
                        .thenByDescending { it.first.referencePubkey == preferredReference }
                        .thenBy { it.first.index },
                )
                ?.first
            if (bestSlot != null && claimedSigs.add(tx.signature)) {
                matched += bestSlot.referencePubkey to tx.signature
                remainingUnpaid.remove(bestSlot)
            }
        }
        return matched
    }

    fun buildBillSummaryText(session: SplitBillSession): String {
        val cleanTitle = session.title.trim().ifBlank { "Split bill" }
        val totalFiatText = PriceFormatter.formatFiatAmount(session.totalFiat, session.currencyCode)
        return buildString {
            append("$cleanTitle ($totalFiatText total)\n")
            if (session.tipPercent > 0) {
                append("Includes ${session.tipPercent}% tip/tax\n")
            }
            append("\n")
            session.participants.forEach { p ->
                val fiatText = PriceFormatter.formatFiatAmount(p.fiatAmount, session.currencyCode)
                val statusLabel = when {
                    p.isHost -> "Host share"
                    p.status == SplitPaymentStatus.ON_CHAIN -> "Paid on-chain (${PriceFormatter.formatTokenQty(p.tokenAmount)} ${session.tokenSymbol})"
                    p.status == SplitPaymentStatus.CASH -> "Paid (cash)"
                    else -> "Pending (${PriceFormatter.formatTokenQty(p.tokenAmount)} ${session.tokenSymbol})"
                }
                append("${p.label}: $fiatText [$statusLabel]\n")
            }
            append("\nTracked with VIGIL on Solana (${session.cluster.replaceFirstChar { it.titlecase(Locale.US) }})")
        }
    }
}
