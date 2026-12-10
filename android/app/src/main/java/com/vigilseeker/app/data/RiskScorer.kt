package com.vigilseeker.app.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Deterministic liquidity & rug-risk scoring engine mirroring the VIGIL proxy backend.
 * Used as a fallback when direct keyless GeckoTerminal feeds are loaded without a local proxy.
 */
object RiskScorer {

    fun classify(riskScore: Int): RiskLevel = when {
        riskScore >= 70 -> RiskLevel.CRITICAL
        riskScore >= 45 -> RiskLevel.HIGH
        riskScore >= 22 -> RiskLevel.MODERATE
        else -> RiskLevel.LOW
    }

    data class Assessment(
        val riskScore: Int,
        val healthScore: Int,
        val riskLevel: RiskLevel,
        val signals: List<RiskSignal>,
    )

    fun assess(
        liquidityUsd: Double,
        volume24hUsd: Double,
        fdvUsd: Double,
        priceChange1h: Double,
        priceChange24h: Double,
        buys1h: Int,
        sells1h: Int,
        poolAgeHours: Double?,
        hasCoingeckoId: Boolean,
    ): Assessment {
        val signals = mutableListOf<RiskSignal>()
        var penalty = 0

        val liq = max(0.0, if (liquidityUsd.isFinite()) liquidityUsd else 0.0)
        val vol = max(0.0, if (volume24hUsd.isFinite()) volume24hUsd else 0.0)
        val fdv = max(0.0, if (fdvUsd.isFinite()) fdvUsd else 0.0)

        when {
            liq < 15_000.0 -> {
                penalty += 38
                signals += RiskSignal(
                    code = "THIN_LIQUIDITY_CRITICAL",
                    label = "Critically Thin Liquidity",
                    severity = RiskLevel.CRITICAL,
                    detail = "Pool holds only $${liq.roundToInt()} in reserves; small exits cause severe slippage or total drain.",
                    penalty = 38,
                )
            }
            liq < 75_000.0 -> {
                penalty += 22
                signals += RiskSignal(
                    code = "THIN_LIQUIDITY",
                    label = "Shallow Pool Depth",
                    severity = RiskLevel.HIGH,
                    detail = "Pool liquidity ($${liq.roundToInt()}) is vulnerable to whale price impact.",
                    penalty = 22,
                )
            }
            liq < 250_000.0 -> {
                penalty += 10
                signals += RiskSignal(
                    code = "MODERATE_LIQUIDITY",
                    label = "Mid-Depth Liquidity",
                    severity = RiskLevel.MODERATE,
                    detail = "Reserves of $${liq.roundToInt()} support small mobile orders; watch slippage on larger sizes.",
                    penalty = 10,
                )
            }
        }

        if (poolAgeHours != null && poolAgeHours.isFinite()) {
            when {
                poolAgeHours < 6.0 -> {
                    penalty += 24
                    signals += RiskSignal(
                        code = "FRESH_POOL_CRITICAL",
                        label = "Newly Deployed Pool (< 6h)",
                        severity = RiskLevel.CRITICAL,
                        detail = "Pool created ${"%.1f".format(poolAgeHours)}h ago; unseasoned launches carry peak LP-pull risk.",
                        penalty = 24,
                    )
                }
                poolAgeHours < 48.0 -> {
                    penalty += 14
                    signals += RiskSignal(
                        code = "YOUNG_POOL",
                        label = "Young Pool (< 48h)",
                        severity = RiskLevel.HIGH,
                        detail = "Pool is only ${poolAgeHours.roundToInt()}h old; monitor LP persistence.",
                        penalty = 14,
                    )
                }
            }
        }

        if (liq > 0.0 && fdv > 0.0) {
            val ratio = fdv / liq
            when {
                ratio >= 60.0 -> {
                    penalty += 22
                    signals += RiskSignal(
                        code = "FDV_OVERHANG_EXTREME",
                        label = "Extreme FDV / Liquidity Ratio",
                        severity = RiskLevel.CRITICAL,
                        detail = "FDV is ${"%.1f".format(ratio)}x pool reserves; minimal selling can collapse valuation.",
                        penalty = 22,
                    )
                }
                ratio >= 20.0 -> {
                    penalty += 12
                    signals += RiskSignal(
                        code = "FDV_OVERHANG",
                        label = "Elevated FDV / Liquidity Ratio",
                        severity = RiskLevel.MODERATE,
                        detail = "FDV is ${"%.1f".format(ratio)}x liquidity; exit depth is tight.",
                        penalty = 12,
                    )
                }
            }
        }

        val totalTx = max(0, buys1h) + max(0, sells1h)
        if (totalTx >= 12) {
            val sellShare = sells1h.toDouble() / totalTx.toDouble()
            when {
                sellShare >= 0.72 -> {
                    penalty += 18
                    signals += RiskSignal(
                        code = "SELL_PRESSURE_SPIKE",
                        label = "Heavy 1h Sell Pressure",
                        severity = RiskLevel.HIGH,
                        detail = "${(sellShare * 100).roundToInt()}% of 1h swaps ($sells1h sells vs $buys1h buys) are exits.",
                        penalty = 18,
                    )
                }
                sellShare >= 0.60 -> {
                    penalty += 8
                    signals += RiskSignal(
                        code = "SELL_SKEW",
                        label = "Net Outflow Bias",
                        severity = RiskLevel.MODERATE,
                        detail = "${(sellShare * 100).roundToInt()}% sell share across $totalTx 1h swaps.",
                        penalty = 8,
                    )
                }
            }
        }

        when {
            priceChange1h <= -25.0 || priceChange24h <= -45.0 -> {
                penalty += 20
                signals += RiskSignal(
                    code = "SHARP_DRAWDOWN",
                    label = "Active Drawdown Alert",
                    severity = RiskLevel.CRITICAL,
                    detail = "Sharp decline (1h: ${"%.1f".format(priceChange1h)}%, 24h: ${"%.1f".format(priceChange24h)}%).",
                    penalty = 20,
                )
            }
            priceChange1h <= -10.0 || priceChange24h <= -20.0 -> {
                penalty += 10
                signals += RiskSignal(
                    code = "ELEVATED_VOLATILITY",
                    label = "Elevated Downside Volatility",
                    severity = RiskLevel.MODERATE,
                    detail = "Notable pullback (1h: ${"%.1f".format(priceChange1h)}%, 24h: ${"%.1f".format(priceChange24h)}%).",
                    penalty = 10,
                )
            }
        }

        if (liq > 0.0 && liq < 200_000.0 && vol / liq >= 25.0) {
            penalty += 12
            signals += RiskSignal(
                code = "HYPER_TURNOVER",
                label = "Abnormal Volume / Liquidity Turnover",
                severity = RiskLevel.HIGH,
                detail = "24h volume is ${"%.1f".format(vol / liq)}x reserves — typical of bot churn.",
                penalty = 12,
            )
        }

        if (!hasCoingeckoId && liq < 500_000.0) {
            penalty += 8
            signals += RiskSignal(
                code = "UNLISTED_CATALOG",
                label = "Unindexed Long-Tail Token",
                severity = RiskLevel.MODERATE,
                detail = "Active on Solana DEX pools but not yet listed in CoinGecko's main catalog.",
                penalty = 8,
            )
        }

        val score = max(0, min(100, penalty))
        if (signals.isEmpty()) {
            signals += RiskSignal(
                code = "HEALTHY_POOL",
                label = "Deep & Balanced Pool",
                severity = RiskLevel.LOW,
                detail = "Strong reserves, balanced order flow, and no active drawdown anomalies detected.",
                penalty = 0,
            )
        }
        return Assessment(score, 100 - score, classify(score), signals)
    }
}
