package com.vigilseeker.app.data

import androidx.compose.runtime.Immutable
import java.util.Locale

@Immutable
data class SmartMoneyOverlapSignal(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val holdingWalletLabels: List<String>,
    val recentBuyerLabels: List<String>,
    val totalWatchedCount: Int,
    val combinedValueUsd: Double,
    val priceChange24h: Double,
    val riskLevel: RiskLevel,
    val isVerified: Boolean,
    val isRecentAccumulation: Boolean,
)

/**
 * Pure Smart Money Overlap engine for Wallet Watch:
 * Combines live Mainnet holdings across all watched wallets PLUS recent 48h DEX buys,
 * while strictly filtering out base gas/stablecoins (SOL, USDC, USDT, USDG, PYUSD, USDS, EURC),
 * illiquid scam airdrops (< $10k liquidity), dust holdings (< $25 per wallet), and CRITICAL/honeypot tokens.
 */
object SmartMoneyOverlapEngine {
    const val MIN_HOLDING_USD_PER_WALLET = 25.0
    const val MIN_LIQUIDITY_USD = 10_000.0
    private const val RECENT_BUY_WINDOW_MS = 48L * 3_600_000L

    val EXCLUDED_BASE_MINTS = setOf(
        "So11111111111111111111111111111111111111112", // SOL / WSOL
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
        "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG
        "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
        "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
        "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", // EURC
    )

    fun compute(
        watchedWallets: List<WatchedWallet>,
        portfolios: Map<String, WalletXrayResult>,
        watchEvents: List<WatchedWalletEvent>,
        nowMs: Long = System.currentTimeMillis(),
        maxItems: Int = 5,
    ): List<SmartMoneyOverlapSignal> {
        if (watchedWallets.size < 2) return emptyList()

        val labelByAddrLower = watchedWallets.associate { w ->
            w.address.lowercase(Locale.US) to w.label.trim().ifBlank { w.address.take(4) }
        }
        val watchedAddrLowerSet = labelByAddrLower.keys

        data class Acc(
            val mint: String,
            var symbol: String,
            var name: String,
            var imageUrl: String?,
            val holderAddrs: LinkedHashSet<String> = LinkedHashSet(),
            val buyerAddrs: LinkedHashSet<String> = LinkedHashSet(),
            var combinedValueUsd: Double = 0.0,
            var priceChange24h: Double = 0.0,
            var riskLevel: RiskLevel = RiskLevel.LOW,
            var isVerified: Boolean = false,
            var blockedAsScam: Boolean = false,
        )

        val map = LinkedHashMap<String, Acc>()

        // 1. Ingest live Mainnet holdings across every watched wallet
        for (wallet in watchedWallets) {
            val addrLower = wallet.address.lowercase(Locale.US)
            val xray = portfolios[wallet.address] ?: continue
            for (h in xray.holdings) {
                val mint = h.mint.trim()
                if (mint.isBlank() || mint in EXCLUDED_BASE_MINTS || h.isNativeSol) continue
                if (h.isSpamOrDust || h.balance <= 0.0) continue
                if (h.valueUsd < MIN_HOLDING_USD_PER_WALLET) continue
                if (h.riskLevel == RiskLevel.CRITICAL) continue
                if (!h.isVerified && h.riskLevel == RiskLevel.HIGH) continue
                if (!h.isVerified && h.liquidityUsd in 0.0..<MIN_LIQUIDITY_USD) continue

                val acc = map.getOrPut(mint) {
                    Acc(
                        mint = mint,
                        symbol = h.symbol.ifBlank { mint.take(4).uppercase(Locale.US) },
                        name = h.name.ifBlank { h.symbol },
                        imageUrl = h.imageUrl,
                        priceChange24h = h.priceChange24h,
                        riskLevel = h.riskLevel,
                        isVerified = h.isVerified,
                    )
                }
                if (acc.holderAddrs.add(addrLower)) {
                    acc.combinedValueUsd += h.valueUsd
                }
                if (acc.imageUrl == null && h.imageUrl != null) acc.imageUrl = h.imageUrl
                if (h.isVerified) acc.isVerified = true
                if (h.riskLevel.ordinal > acc.riskLevel.ordinal) acc.riskLevel = h.riskLevel
            }
        }

        // 2. Merge recent 48h BUY events from watched wallets (for momentum / fresh accumulation!)
        for (ev in watchEvents) {
            if (ev.actionKind != WatchedActionKind.BUY) continue
            val addrLower = ev.walletAddress.lowercase(Locale.US)
            if (addrLower !in watchedAddrLowerSet) continue
            val mint = ev.targetMint.trim()
            if (mint.isBlank() || mint in EXCLUDED_BASE_MINTS) continue
            if (ev.blockTimeMs > 0L && (nowMs - ev.blockTimeMs) > RECENT_BUY_WINDOW_MS) continue
            if (ev.safety?.verdict == WatchedSafetyVerdict.HONEYPOT ||
                ev.safety?.riskLevel == RiskLevel.CRITICAL ||
                ev.safety?.riskLevel == RiskLevel.HIGH
            ) {
                map[mint]?.blockedAsScam = true
                continue
            }

            val acc = map.getOrPut(mint) {
                Acc(
                    mint = mint,
                    symbol = ev.targetSymbol.ifBlank { mint.take(4).uppercase(Locale.US) },
                    name = ev.targetSymbol.ifBlank { mint.take(4).uppercase(Locale.US) },
                    imageUrl = ev.targetImageUrl,
                    riskLevel = ev.safety?.riskLevel ?: RiskLevel.MODERATE,
                    isVerified = ev.safety?.verdict == WatchedSafetyVerdict.CLEAR,
                )
            }
            if (acc.buyerAddrs.add(addrLower)) {
                if (addrLower !in acc.holderAddrs) {
                    acc.combinedValueUsd += (ev.usdValue ?: 0.0).coerceAtLeast(0.0)
                }
            }
            if (acc.imageUrl == null && ev.targetImageUrl != null) acc.imageUrl = ev.targetImageUrl
        }

        return map.values
            .filter { acc ->
                !acc.blockedAsScam &&
                    (acc.holderAddrs.size >= 2 || acc.buyerAddrs.size >= 2)
            }
            .map { acc ->
                val holderLabels = acc.holderAddrs.mapNotNull { labelByAddrLower[it] }
                val buyerLabels = acc.buyerAddrs.mapNotNull { labelByAddrLower[it] }
                val distinctTotal = (acc.holderAddrs + acc.buyerAddrs).size
                SmartMoneyOverlapSignal(
                    mint = acc.mint,
                    symbol = acc.symbol,
                    name = acc.name,
                    imageUrl = acc.imageUrl,
                    holdingWalletLabels = if (holderLabels.isNotEmpty()) holderLabels else buyerLabels,
                    recentBuyerLabels = buyerLabels,
                    totalWatchedCount = watchedWallets.size,
                    combinedValueUsd = acc.combinedValueUsd,
                    priceChange24h = acc.priceChange24h,
                    riskLevel = acc.riskLevel,
                    isVerified = acc.isVerified,
                    isRecentAccumulation = buyerLabels.size >= 2 || (distinctTotal >= 2 && buyerLabels.isNotEmpty()),
                )
            }
            .sortedWith(
                compareByDescending<SmartMoneyOverlapSignal> { it.recentBuyerLabels.size >= 2 }
                    .thenByDescending { it.holdingWalletLabels.size }
                    .thenByDescending { it.combinedValueUsd },
            )
            .take(maxItems)
    }
}
