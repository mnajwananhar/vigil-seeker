package com.vigilseeker.app.data

import androidx.compose.runtime.Immutable
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode

enum class SwapOrderMode(val label: String) {
    MARKET("Market"),
    LIMIT("Limit"),
}

enum class LimitOrderExpiry(val label: String, val durationSec: Long?) {
    H24("24h", 86_400L),
    D7("7d", 7L * 86_400L),
    D30("30d", 30L * 86_400L),
    NEVER("No expiry", null),
}

enum class LimitOrderDirection {
    TAKE_PROFIT_SELL,
    BUY_THE_DIP,
    TOKEN_PAIR_LIMIT,
}

@Immutable
data class OnChainLimitOrder(
    val orderKey: String,
    val status: String,
    val inputMint: String,
    val inputSymbol: String,
    val inputImageUrl: String?,
    val inputDecimals: Int,
    val makingAmountRaw: String,
    val makingAmountUi: Double,
    val remainingMakingAmountUi: Double,
    val inputPriceUsd: Double,
    val outputMint: String,
    val outputSymbol: String,
    val outputImageUrl: String?,
    val outputDecimals: Int,
    val takingAmountRaw: String,
    val takingAmountUi: Double,
    val remainingTakingAmountUi: Double,
    val outputPriceUsd: Double,
    val filledPct: Double,
    val triggerRateOutputPerInput: Double,
    val liveRateOutputPerInput: Double?,
    val distancePct: Double?,
    val createdAtMs: Long,
    val expiredAtMs: Long?,
    val openTx: String?,
    val closeTx: String?,
)

data class LimitOrderBuildTxResult(
    val requestId: String,
    val orderKey: String?,
    val transactionBase64: String,
)

data class LimitOrderExecuteResult(
    val signature: String?,
    val status: String,
    val error: String?,
)

@Immutable
data class LimitOrderEvaluation(
    val direction: LimitOrderDirection,
    val pricedAssetSymbol: String,
    val quoteUnitLabel: String,
    val livePricePerUnit: Double,
    val targetPricePerUnit: Double,
    val makingAmountRaw: String,
    val takingAmountRaw: String,
    val expectedReceiveUi: Double,
    val inputUsdEst: Double,
    val impliedOutputPerInput: Double,
    val liveOutputPerInput: Double,
    val deltaFromMarketPct: Double,
    val isImmediateFillTrap: Boolean,
    val belowMinOrderUsd: Boolean,
    val validationError: String?,
    val canSubmit: Boolean,
)

/**
 * Pure, BigDecimal-backed Jupiter Trigger limit order calculator & real-world guardrail engine.
 *
 * Core invariant (Jupiter Trigger v1 orderbook rule):
 * An on-chain limit order fills whenever marketOutputPerInput >= impliedOutputPerInput.
 * Therefore, BOTH Take-Profit Sell (SOL -> USDC at higher USD) AND Buy-the-Dip (USDC -> SOL at lower USD)
 * MUST satisfy impliedOutputPerInput > liveOutputPerInput * 1.005 (+0.5% minimum buffer),
 * guaranteeing a user can NEVER accidentally trigger an instant market fill (e.g. mistaking limit sell for stop-loss).
 */
object LimitOrderEngine {
    const val MIN_ORDER_USD = 5.05
    const val MIN_SOL_BUFFER_FOR_PAY_SOL = 0.012
    const val MIN_SOL_BUFFER_FOR_PAY_SPL = 0.005
    private const val MIN_RATE_IMPROVEMENT_FACTOR = 1.005

    val STABLE_MINTS = setOf(
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
        "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG
        "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
        "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
    )

    fun detectDirection(payMint: String, receiveMint: String): LimitOrderDirection {
        val payIsStable = payMint in STABLE_MINTS
        val receiveIsStable = receiveMint in STABLE_MINTS
        return when {
            payIsStable && !receiveIsStable -> LimitOrderDirection.BUY_THE_DIP
            !payIsStable && receiveIsStable -> LimitOrderDirection.TAKE_PROFIT_SELL
            else -> LimitOrderDirection.TOKEN_PAIR_LIMIT
        }
    }

    fun defaultTargetPriceInput(
        payMint: String,
        receiveMint: String,
        payPriceUsd: Double,
        receivePriceUsd: Double,
        presetPct: Double? = null,
    ): String {
        val dir = detectDirection(payMint, receiveMint)
        val liveUnit = when (dir) {
            LimitOrderDirection.TAKE_PROFIT_SELL -> payPriceUsd
            LimitOrderDirection.BUY_THE_DIP -> receivePriceUsd
            LimitOrderDirection.TOKEN_PAIR_LIMIT ->
                if (payPriceUsd > 0.0 && receivePriceUsd > 0.0) payPriceUsd / receivePriceUsd else 0.0
        }
        if (liveUnit <= 0.0 || !liveUnit.isFinite()) return ""
        val pct = presetPct ?: when (dir) {
            LimitOrderDirection.BUY_THE_DIP -> -10.0
            LimitOrderDirection.TAKE_PROFIT_SELL -> 25.0
            LimitOrderDirection.TOKEN_PAIR_LIMIT -> 20.0
        }
        val target = liveUnit * (1.0 + pct / 100.0)
        if (target <= 0.0 || !target.isFinite()) return ""
        val scale = when {
            target >= 100.0 -> 2
            target >= 1.0 -> 4
            target >= 0.01 -> 6
            else -> 8
        }
        return BigDecimal.valueOf(target)
            .setScale(scale, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .toPlainString()
    }

    fun evaluate(
        cluster: String,
        payAsset: SwapTokenAsset,
        receiveAsset: SwapTokenAsset,
        payAmountText: String,
        targetPriceText: String,
        payPriceUsd: Double,
        receivePriceUsd: Double,
        payBalance: Double?,
        solBalance: Double?,
        walletConnected: Boolean,
        isPayingSol: Boolean,
    ): LimitOrderEvaluation {
        val direction = detectDirection(payAsset.mint, receiveAsset.mint)
        val pricedSymbol = when (direction) {
            LimitOrderDirection.TAKE_PROFIT_SELL -> payAsset.symbol.uppercase()
            LimitOrderDirection.BUY_THE_DIP -> receiveAsset.symbol.uppercase()
            LimitOrderDirection.TOKEN_PAIR_LIMIT -> payAsset.symbol.uppercase()
        }
        val quoteUnit = when (direction) {
            LimitOrderDirection.TAKE_PROFIT_SELL, LimitOrderDirection.BUY_THE_DIP -> "USD"
            LimitOrderDirection.TOKEN_PAIR_LIMIT -> receiveAsset.symbol.uppercase()
        }

        val liveOutputPerInput = if (payPriceUsd > 0.0 && receivePriceUsd > 0.0) {
            payPriceUsd / receivePriceUsd
        } else {
            0.0
        }
        val livePricePerUnit = when (direction) {
            LimitOrderDirection.TAKE_PROFIT_SELL -> payPriceUsd
            LimitOrderDirection.BUY_THE_DIP -> receivePriceUsd
            LimitOrderDirection.TOKEN_PAIR_LIMIT -> liveOutputPerInput
        }

        val payBd = payAmountText.trim().replace(",", ".").toBigDecimalOrNull()
            ?.takeIf { it > BigDecimal.ZERO }
        val targetBd = targetPriceText.trim().replace(",", ".").toBigDecimalOrNull()
            ?.takeIf { it > BigDecimal.ZERO }

        val payQty = payBd?.toDouble() ?: 0.0
        val targetUnit = targetBd?.toDouble() ?: 0.0
        val inputUsdEst = if (payQty > 0.0 && payPriceUsd > 0.0) payQty * payPriceUsd else 0.0

        val mc = MathContext(18, RoundingMode.HALF_UP)
        val expectedReceiveBd: BigDecimal = if (payBd != null && targetBd != null) {
            when (direction) {
                LimitOrderDirection.TAKE_PROFIT_SELL -> {
                    val recUsd = if (receivePriceUsd > 0.0) BigDecimal.valueOf(receivePriceUsd) else BigDecimal.ONE
                    payBd.multiply(targetBd, mc).divide(recUsd, mc)
                }
                LimitOrderDirection.BUY_THE_DIP -> {
                    val payUsd = if (payPriceUsd > 0.0) BigDecimal.valueOf(payPriceUsd) else BigDecimal.ONE
                    payBd.multiply(payUsd, mc).divide(targetBd, mc)
                }
                LimitOrderDirection.TOKEN_PAIR_LIMIT -> {
                    payBd.multiply(targetBd, mc)
                }
            }
        } else {
            BigDecimal.ZERO
        }

        val expectedReceiveUi = expectedReceiveBd.toDouble().takeIf { it.isFinite() && it > 0.0 } ?: 0.0
        val impliedOutputPerInput = if (payQty > 0.0 && expectedReceiveUi > 0.0) {
            expectedReceiveUi / payQty
        } else {
            0.0
        }

        val makingRaw = if (payBd != null) {
            payBd.movePointRight(payAsset.decimals.coerceIn(0, 12))
                .setScale(0, RoundingMode.DOWN)
                .toBigInteger()
                .coerceAtLeast(BigInteger.ZERO)
                .toString()
        } else {
            "0"
        }
        val takingRaw = if (expectedReceiveBd > BigDecimal.ZERO) {
            expectedReceiveBd.movePointRight(receiveAsset.decimals.coerceIn(0, 12))
                .setScale(0, RoundingMode.UP)
                .toBigInteger()
                .coerceAtLeast(BigInteger.ZERO)
                .toString()
        } else {
            "0"
        }

        val deltaPct = if (livePricePerUnit > 0.0 && targetUnit > 0.0) {
            ((targetUnit - livePricePerUnit) / livePricePerUnit) * 100.0
        } else {
            0.0
        }

        val isImmediateFillTrap = liveOutputPerInput > 0.0 &&
            impliedOutputPerInput > 0.0 &&
            impliedOutputPerInput <= liveOutputPerInput * MIN_RATE_IMPROVEMENT_FACTOR
        val belowMinOrderUsd = payQty > 0.0 && payPriceUsd > 0.0 && inputUsdEst < MIN_ORDER_USD

        val insufficientBalance = walletConnected && payQty > 0.0 && when {
            isPayingSol -> solBalance == null || payQty + MIN_SOL_BUFFER_FOR_PAY_SOL > solBalance + 1e-9
            else -> payBalance == null || payQty > payBalance + 1e-9
        }
        val insufficientSolRent = walletConnected && !isPayingSol &&
            (solBalance == null || solBalance < MIN_SOL_BUFFER_FOR_PAY_SPL)

        val validationError: String? = when {
            cluster != "mainnet" -> "On-chain limit orders execute on Solana Mainnet."
            payAsset.mint == receiveAsset.mint -> "Choose two different tokens."
            payBd == null -> "Enter an amount to place in this order."
            targetBd == null -> "Enter a target price."
            livePricePerUnit <= 0.0 || liveOutputPerInput <= 0.0 ->
                "Waiting for live market price before validating limit target."
            belowMinOrderUsd ->
                "Jupiter Trigger requires a minimum order size of \$5 USD."
            isImmediateFillTrap -> when (direction) {
                LimitOrderDirection.TAKE_PROFIT_SELL ->
                    "Sell target must be above market price. Below-market limit sells fill immediately; use Exit Plans for stop-loss alerts."
                LimitOrderDirection.BUY_THE_DIP ->
                    "Buy target must be below current market price, otherwise the order fills immediately at market."
                LimitOrderDirection.TOKEN_PAIR_LIMIT ->
                    "Target rate must be at least 0.5% better than current market rate to avoid an immediate market fill."
            }
            makingRaw == "0" || takingRaw == "0" -> "Order amount is too small."
            insufficientBalance -> if (isPayingSol) {
                "Keep at least 0.012 SOL for Solana rent and network fees."
            } else {
                "Insufficient ${payAsset.symbol.uppercase()} balance."
            }
            insufficientSolRent -> "Keep at least 0.005 SOL for Solana escrow account rent."
            else -> null
        }

        return LimitOrderEvaluation(
            direction = direction,
            pricedAssetSymbol = pricedSymbol,
            quoteUnitLabel = quoteUnit,
            livePricePerUnit = livePricePerUnit,
            targetPricePerUnit = targetUnit,
            makingAmountRaw = makingRaw,
            takingAmountRaw = takingRaw,
            expectedReceiveUi = expectedReceiveUi,
            inputUsdEst = inputUsdEst,
            impliedOutputPerInput = impliedOutputPerInput,
            liveOutputPerInput = liveOutputPerInput,
            deltaFromMarketPct = deltaPct,
            isImmediateFillTrap = isImmediateFillTrap,
            belowMinOrderUsd = belowMinOrderUsd,
            validationError = validationError,
            canSubmit = validationError == null && walletConnected && makingRaw != "0" && takingRaw != "0",
        )
    }
}
