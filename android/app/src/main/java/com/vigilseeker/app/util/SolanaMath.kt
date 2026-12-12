package com.vigilseeker.app.util

import java.math.BigDecimal
import java.math.BigInteger
import java.math.RoundingMode

/**
 * Exact BigDecimal / BigInteger financial math for Solana lamports & SPL token units.
 * Eliminates floating-point drift and scientific notation in on-chain payloads.
 */
object SolanaMath {
    private val LAMPORTS_PER_SOL_BD = BigDecimal("1000000000")
    val FEE_BUFFER_SOL: BigDecimal = BigDecimal("0.005")
    val RENT_EXEMPT_MIN_SOL: BigDecimal = BigDecimal("0.00089088")
    private val BASE58_REGEX = Regex("^[1-9A-HJ-NP-Za-km-z]{32,44}$")

    fun isValidBase58Address(input: String): Boolean = BASE58_REGEX.matches(input.trim())

    fun parsePositiveDecimal(input: String): BigDecimal? {
        val clean = input.trim().replace(",", ".")
        if (clean.isEmpty()) return null
        val bd = clean.toBigDecimalOrNull() ?: return null
        return if (bd > BigDecimal.ZERO) bd else null
    }

    fun solToLamports(solAmount: BigDecimal): Long {
        if (solAmount <= BigDecimal.ZERO) return 0L
        return solAmount.multiply(LAMPORTS_PER_SOL_BD)
            .setScale(0, RoundingMode.DOWN)
            .toLong()
            .coerceAtLeast(0L)
    }

    fun solToLamports(solAmount: Double): Long {
        if (!solAmount.isFinite() || solAmount <= 0.0) return 0L
        return solToLamports(BigDecimal.valueOf(solAmount))
    }

    fun solToLamports(solInput: String): Long? {
        val bd = parsePositiveDecimal(solInput) ?: return null
        return solToLamports(bd).takeIf { it > 0L }
    }

    fun lamportsToSol(lamports: Long): BigDecimal {
        if (lamports <= 0L) return BigDecimal.ZERO
        return BigDecimal.valueOf(lamports)
            .divide(LAMPORTS_PER_SOL_BD, 9, RoundingMode.DOWN)
            .stripTrailingZeros()
    }

    fun uiToRawUnits(uiAmount: BigDecimal, decimals: Int): BigInteger {
        if (uiAmount <= BigDecimal.ZERO) return BigInteger.ZERO
        val safeDec = decimals.coerceIn(0, 18)
        return uiAmount.multiply(BigDecimal.TEN.pow(safeDec))
            .setScale(0, RoundingMode.DOWN)
            .toBigInteger()
    }

    fun rawUnitsToUi(rawUnits: String, decimals: Int): BigDecimal {
        val raw = rawUnits.trim().toBigIntegerOrNull() ?: return BigDecimal.ZERO
        if (raw <= BigInteger.ZERO) return BigDecimal.ZERO
        val safeDec = decimals.coerceIn(0, 18)
        return BigDecimal(raw)
            .divide(BigDecimal.TEN.pow(safeDec), safeDec, RoundingMode.DOWN)
            .stripTrailingZeros()
    }

    fun hasSufficientSolWithFeeBuffer(
        availableSol: Double?,
        spendSol: BigDecimal,
    ): Boolean {
        if (availableSol == null || !availableSol.isFinite()) return true
        val avail = BigDecimal.valueOf(availableSol)
        return avail >= spendSol.add(FEE_BUFFER_SOL)
    }

    fun isBelowRentExempt(sendSol: BigDecimal): Boolean =
        sendSol > BigDecimal.ZERO && sendSol < RENT_EXEMPT_MIN_SOL
}
