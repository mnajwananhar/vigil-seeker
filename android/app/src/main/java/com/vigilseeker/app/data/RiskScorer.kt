package com.vigilseeker.app.data

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Deterministic liquidity & rug-risk scoring engine mirroring the VIGIL proxy backend.
 * Used as an offline/direct fallback when keyless GeckoTerminal feeds are loaded without the proxy.
 */
object RiskScorer {

    private const val NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112"

    val KNOWN_REGULATED_STABLE_MINTS = setOf(
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
        "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG (Paxos Global Dollar)
        "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
        "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
        "sUSDS69Y8L8B4W77xK7aBfL9N62mH5tT3oQ1rV8pZ3x", // sUSDS
        "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", // EURC
        "9zNQRsGLjNKwCUU5Gq5LR8beUCPzQMVMqKAi3SSZh54u", // FDUSD
        "A1KLoBrKBde8Ty9qtNQUtq3C2ortoC3u7twggz7sEto6", // USDY
        "AUSD1jCcCyPLybk1YnvPWsHQSrZ46dxwoMniN4N2UEB9", // AUSD
    )

    val KNOWN_VERIFIED_LST_MINTS = setOf(
        "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So", // mSOL
        "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
        "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v", // JupSOL
        "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1", // bSOL
        "5oVNBeEEQvYi1cX3ir8Dx5n1P7pdxydbGF2X4TxVusJm", // INF
        "vSoLxydx6akxyMD9XEcPvGYNGq6Nn66oqVb3UkGkei7", // vSOL
        "he1iusmfkpAdwvxLNGV8Y1iSbj4rUy6yMhEA3fotn9A", // hSOL
        "dso1bDeDjCQxTrWHqUUi63oBvV7Mdm6WaobLbQ7gnPQ", // dSOL
    )

    val KNOWN_VERIFIED_ECOSYSTEM_MINTS = setOf(
        "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", // JUP
        "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", // BONK
        "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", // RAY
        "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE", // ORCA
        "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL", // JTO
        "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3", // PYTH
        "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", // WIF
        "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", // SKR
        "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij", // cbBTC
        "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh", // WBTC
        "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs", // WETH
        "rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof", // RENDER
        "hntyVP6YFm1Hg25TN9WGLqM12b8TQmcknKrdu1oxWux", // HNT
        "KMNo3nJsBXfcpJTVhZcXLW7RmTwTt4GVFE7suUBo9sS", // KMNO
        "DriFtupJYLTosbwoN8koMbEYSx54aFAVLddWsbksjwg7", // DRIFT
        "6p6xgHyF7AeE6TZkSmFsko444wqoP15icUSqi2jfGiPN", // TRUMP
        "7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr", // POPCAT
        "2zMMhcVQEXDtdEjfvsFS7oL7H13fA26zK1zQ8E7Zpump", // PENGU
        "9BB6NFEcjBCtnNLFko2FqVQBq8HHM13kCyYcdQbgpump", // FARTCOIN
        "MEW1gQWJ3nEXg2qgERiKu7FAFj79PHvQVREQUzScPP5", // MEW
        "TNSRxcUxoT9xBG3de7PiJyTDYu7kskLqcpddxnEJAS6", // TNSR
        "85VBFQZC9TZkfaptBWjvUw7YbZjy52A6mjtPGjstQAmQ", // W
        "MEFNBXixkEbait3xn9bkm8WsJzXtVsaJEn4c8Sam21u", // ME
    )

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
        tokenAddress: String? = null,
        symbol: String? = null,
        priceUsd: Double? = null,
    ): Assessment {
        val cleanAddr = tokenAddress?.trim().orEmpty()
        val liq = max(0.0, if (liquidityUsd.isFinite()) liquidityUsd else 0.0)
        val vol = max(0.0, if (volume24hUsd.isFinite()) volume24hUsd else 0.0)
        val fdv = max(0.0, if (fdvUsd.isFinite()) fdvUsd else 0.0)

        if (cleanAddr == NATIVE_SOL_MINT) {
            return Assessment(
                riskScore = 0,
                healthScore = 100,
                riskLevel = RiskLevel.LOW,
                signals = listOf(
                    RiskSignal(
                        code = "VERIFIED_CANONICAL",
                        label = "Native Solana Settlement Asset",
                        severity = RiskLevel.LOW,
                        detail = "Deep multi-venue liquidity across Solana DEXs and global markets.",
                        penalty = 0,
                    ),
                ),
            )
        }

        if (cleanAddr in KNOWN_REGULATED_STABLE_MINTS) {
            val signals = mutableListOf<RiskSignal>()
            var penalty = 0
            val symUpper = symbol.orEmpty().uppercase()
            val isUsdPegged = symUpper.contains("USD") && !symUpper.contains("EUR")
            val spot = priceUsd?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            if (isUsdPegged && spot > 0.0) {
                val pegDiff = abs(spot - 1.0)
                if (pegDiff >= 0.08) {
                    penalty += 58
                    signals += RiskSignal(
                        code = "SEVERE_STABLE_DEPEG",
                        label = "Severe USD Peg Deviation",
                        severity = RiskLevel.HIGH,
                        detail = "Trading at $${"%.4f".format(spot)} (${"%.1f".format(pegDiff * 100)}% off $1.00 peg).",
                        penalty = 58,
                    )
                } else if (pegDiff >= 0.03) {
                    penalty += 28
                    signals += RiskSignal(
                        code = "STABLE_DEPEG_WARNING",
                        label = "USD Peg Deviation",
                        severity = RiskLevel.MODERATE,
                        detail = "Trading at $${"%.4f".format(spot)} (${"%.1f".format(pegDiff * 100)}% off $1.00 peg).",
                        penalty = 28,
                    )
                }
            }
            if (liq > 0.0 && liq < 25_000.0) {
                penalty += 24
                signals += RiskSignal(
                    code = "SHALLOW_STABLE_POOL",
                    label = "Shallow On-Chain Stablecoin Pool",
                    severity = RiskLevel.MODERATE,
                    detail = "Solana DEX liquidity is $${liq.roundToInt()}; watch price impact on larger swaps.",
                    penalty = 24,
                )
            }
            if (signals.isEmpty()) {
                signals += RiskSignal(
                    code = "VERIFIED_STABLECOIN",
                    label = "Verified Regulated Stablecoin",
                    severity = RiskLevel.LOW,
                    detail = "Backed stablecoin with verified Solana liquidity.",
                    penalty = 0,
                )
            }
            val score = penalty.coerceIn(0, 100)
            return Assessment(score, 100 - score, classify(score), signals)
        }

        if (cleanAddr in KNOWN_VERIFIED_LST_MINTS) {
            val signals = mutableListOf<RiskSignal>()
            var penalty = 0
            if (liq > 0.0 && liq < 25_000.0) {
                penalty += 24
                signals += RiskSignal(
                    code = "SHALLOW_LST_POOL",
                    label = "Shallow DEX Swap Pool",
                    severity = RiskLevel.MODERATE,
                    detail = "Direct DEX liquidity is $${liq.roundToInt()}; larger exits route via stake pool unstaking.",
                    penalty = 24,
                )
            }
            if (priceChange1h <= -25.0 || priceChange24h <= -45.0) {
                penalty += 24
                signals += RiskSignal(
                    code = "SHARP_DRAWDOWN",
                    label = "Sharp Market Drawdown",
                    severity = RiskLevel.MODERATE,
                    detail = "Sharp decline (1h: ${"%.1f".format(priceChange1h)}%, 24h: ${"%.1f".format(priceChange24h)}%).",
                    penalty = 24,
                )
            }
            if (signals.isEmpty()) {
                signals += RiskSignal(
                    code = "VERIFIED_LST",
                    label = "Verified Solana Liquid Staking Token",
                    severity = RiskLevel.LOW,
                    detail = "Backed by staked SOL reserves managed through an audited Solana stake pool.",
                    penalty = 0,
                )
            }
            val score = penalty.coerceIn(0, 100)
            return Assessment(score, 100 - score, classify(score), signals)
        }

        val isVerifiedEcosystem = cleanAddr in KNOWN_VERIFIED_ECOSYSTEM_MINTS ||
            (hasCoingeckoId && liq >= 250_000.0 && (poolAgeHours == null || poolAgeHours >= 168.0))

        val signals = mutableListOf<RiskSignal>()
        var penalty = 0

        if (isVerifiedEcosystem) {
            if (liq > 0.0 && liq < 10_000.0) {
                penalty += 24
                signals += RiskSignal(
                    code = "THIN_DEX_VENUE",
                    label = "Shallow On-Chain DEX Pool",
                    severity = RiskLevel.MODERATE,
                    detail = "On-chain Solana reserves total $${liq.roundToInt()}; check price impact on larger swaps.",
                    penalty = 24,
                )
            } else if (liq > 0.0 && liq < 50_000.0) {
                penalty += 10
                signals += RiskSignal(
                    code = "CONCENTRATED_DEX_VENUE",
                    label = "Concentrated DEX Liquidity",
                    severity = RiskLevel.LOW,
                    detail = "On-chain Solana pools hold $${liq.roundToInt()} alongside external exchange liquidity.",
                    penalty = 10,
                )
            }
            if (priceChange1h <= -25.0 || priceChange24h <= -45.0) {
                penalty += 24
                signals += RiskSignal(
                    code = "SHARP_DRAWDOWN",
                    label = "Active Drawdown Alert",
                    severity = RiskLevel.MODERATE,
                    detail = "Sharp decline (1h: ${"%.1f".format(priceChange1h)}%, 24h: ${"%.1f".format(priceChange24h)}%).",
                    penalty = 24,
                )
            } else if (priceChange1h <= -12.0 || priceChange24h <= -25.0) {
                penalty += 10
                signals += RiskSignal(
                    code = "ELEVATED_VOLATILITY",
                    label = "Elevated Downside Volatility",
                    severity = RiskLevel.LOW,
                    detail = "Notable pullback (1h: ${"%.1f".format(priceChange1h)}%, 24h: ${"%.1f".format(priceChange24h)}%).",
                    penalty = 10,
                )
            }
            if (signals.isEmpty()) {
                signals += RiskSignal(
                    code = "VERIFIED_ECOSYSTEM_ASSET",
                    label = "Verified Solana Ecosystem Asset",
                    severity = RiskLevel.LOW,
                    detail = "Strong multi-venue liquidity and balanced market activity.",
                    penalty = 0,
                )
            }
            val score = penalty.coerceIn(0, 100)
            return Assessment(score, 100 - score, classify(score), signals)
        }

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

        if (liq > 0.0 && fdv > 0.0 && liq < 1_000_000.0) {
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
                ratio >= 25.0 && liq < 350_000.0 -> {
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
                sellShare >= 0.60 && priceChange1h < 0.0 -> {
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
                detail = "24h volume is ${"%.1f".format(vol / liq)}x reserves, typical of bot churn.",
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
