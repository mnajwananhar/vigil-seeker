package com.vigilseeker.app.data

enum class RiskLevel {
    LOW,
    MODERATE,
    HIGH,
    CRITICAL,
}

enum class ChartTimeframe(val apiValue: String, val label: String) {
    H1("1h", "1H"),
    H24("24h", "24H"),
    D7("7d", "7D"),
    D30("30d", "30D"),
}

enum class FeedTab(val apiValue: String, val label: String) {
    TRENDING("trending", "Trending"),
    NEW_POOLS("new", "New Launches"),
    STOCKS("stocks", "Stocks"),
}

data class OhlcvPoint(
    val timestampSec: Long,
    val closeUsd: Double,
)

data class RiskSignal(
    val code: String,
    val label: String,
    val severity: RiskLevel,
    val detail: String,
    val penalty: Int,
)

data class PoolRadarItem(
    val id: String,
    val poolAddress: String,
    val tokenAddress: String,
    val symbol: String,
    val name: String,
    val dexName: String,
    val priceUsd: Double,
    val priceChange5m: Double,
    val priceChange1h: Double,
    val priceChange24h: Double,
    val liquidityUsd: Double,
    val volume24hUsd: Double,
    val fdvUsd: Double,
    val buys1h: Int,
    val sells1h: Int,
    val poolAgeHours: Double?,
    val sparkline: List<Double>,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val signals: List<RiskSignal>,
    val coingeckoCoinId: String? = null,
    val imageUrl: String? = null,
)

data class TokenizedStockItem(
    val id: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val priceUsd: Double,
    val priceChange24h: Double,
    val marketCapUsd: Double,
    val volume24hUsd: Double,
)

data class FxTokenRate(
    val coinId: String,
    val symbol: String,
    val name: String,
    val mint: String,
    val imageUrl: String? = null,
    val prices: Map<String, Double>,
    val change24hUsd: Double,
)

data class FxRatesBundle(
    val currencies: List<String> = listOf("USD", "IDR", "EUR", "JPY", "SGD", "GBP"),
    val tokens: List<FxTokenRate> = emptyList(),
    val updatedAt: String = "",
    val attribution: String = "Data by CoinGecko",
)

data class SkrResolution(
    val domain: String,
    val address: String?,
    val expiresAt: String? = null,
)

data class JupiterQuoteResult(
    val inputMint: String,
    val outputMint: String,
    val inAmountLamports: Long,
    val outAmountRaw: String,
    val priceImpactPct: Double,
    val slippageBps: Int,
    val routeLabels: List<String>,
    val rawQuoteJson: String,
)

data class JupiterSwapTxResult(
    val swapTransactionBase64: String,
    val lastValidBlockHeight: Long,
)

data class SolanaPayDraft(
    val recipientAddress: String,
    val recipientDomain: String? = null,
    val fiatCurrency: String = "USD",
    val fiatAmount: Double = 10.0,
    val tokenSymbol: String = "SOL",
    val tokenAmount: Double = 0.0,
    val label: String = "VIGIL Seeker Pay",
    val memo: String = "",
)

data class GtScoreBreakdown(
    val pool: Double,
    val transaction: Double,
    val creation: Double,
    val info: Double,
    val holders: Double,
)

data class TokenSecurityInfo(
    val decimals: Int? = null,
    val bannerImageUrl: String? = null,
    val gtScore: Double? = null,
    val gtScoreDetails: GtScoreBreakdown? = null,
    val mintAuthority: String = "unknown",
    val freezeAuthority: String = "unknown",
    val isHoneypot: String = "unknown",
    val holdersCount: Long? = null,
    val top10HolderPct: Double? = null,
    val devHoldingPct: Double? = null,
    val twitterHandle: String? = null,
    val telegramHandle: String? = null,
    val websiteUrl: String? = null,
)

data class TopWhaleHolder(
    val rank: Int,
    val address: String,
    val label: String? = null,
    val percentage: Double,
    val valueUsd: Double,
)

data class HolderGrowthPoint(
    val timestampIso: String,
    val count: Long,
)

data class LiveTokenTrade(
    val id: String,
    val kind: String, // "buy" or "sell"
    val usdAmount: Double,
    val dex: String,
    val traderAddress: String,
    val timestampIso: String,
    val txHash: String,
)

data class MarketOverview(
    val solPriceUsd: Double = 0.0,
    val solChange24h: Double = 0.0,
    val solMarketCapUsd: Double = 0.0,
    val solVolume24hUsd: Double = 0.0,
    val solSparkline7d: List<Double> = emptyList(),
    val skrPriceUsd: Double? = null,
    val skrChange24h: Double? = null,
    val jupPriceUsd: Double? = null,
    val jupChange24h: Double? = null,
    val bonkPriceUsd: Double? = null,
    val bonkChange24h: Double? = null,
    val solImageUrl: String? = null,
    val skrImageUrl: String? = null,
    val jupImageUrl: String? = null,
    val bonkImageUrl: String? = null,
    val updatedAt: String = "",
    val attribution: String = "Data by CoinGecko and GeckoTerminal",
)

data class TokenAuditResult(
    val tokenAddress: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val priceUsd: Double,
    val coingeckoGlobalPriceUsd: Double? = null,
    val dexSpreadPct: Double? = null,
    val priceChange24h: Double,
    val totalLiquidityUsd: Double,
    val volume24hUsd: Double,
    val fdvUsd: Double,
    val buys1h: Int = 0,
    val sells1h: Int = 0,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val signals: List<RiskSignal>,
    val topPools: List<PoolRadarItem>,
    val timeframe: ChartTimeframe = ChartTimeframe.H24,
    val ohlcvClose: List<Double>,
    val ohlcvPoints: List<OhlcvPoint> = emptyList(),
    val security: TokenSecurityInfo? = null,
    val topHolders: List<TopWhaleHolder> = emptyList(),
    val holdersChart: List<HolderGrowthPoint> = emptyList(),
    val recentTrades: List<LiveTokenTrade> = emptyList(),
    val attribution: String,
)

data class WalletHoldingXray(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val balance: Double,
    val priceUsd: Double,
    val valueUsd: Double,
    val liquidityUsd: Double,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val isNativeSol: Boolean,
)

data class WalletXrayResult(
    val address: String,
    val network: String,
    val solBalance: Double,
    val solValueUsd: Double,
    val totalValueUsd: Double,
    val portfolioHealthScore: Int,
    val highRiskCount: Int,
    val tokenCount: Int,
    val holdings: List<WalletHoldingXray>,
    val attribution: String,
)

data class SgtVerification(
    val address: String,
    val hasOnChainSgt: Boolean,
    val sgtMint: String?,
    val isSeekerHardware: Boolean,
    val deviceLabel: String,
    val checkedGroupAddress: String = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te",
    val previewModeEnabled: Boolean = false,
) {
    val isGuardianUnlocked: Boolean
        get() = hasOnChainSgt || isSeekerHardware || previewModeEnabled
}

enum class GuardCondition {
    PRICE_BELOW,
    PRICE_ABOVE,
    RISK_ABOVE,
}

data class GuardAlert(
    val id: String,
    val symbol: String,
    val tokenAddress: String,
    val condition: GuardCondition,
    val threshold: Double,
    val active: Boolean = true,
    val triggered: Boolean = false,
    val lastValue: Double = 0.0,
)

data class SignedAttestation(
    val type: String,
    val summary: String,
    val signatureBase58: String,
    val explorerUrl: String?,
    val timestampLabel: String,
)

enum class DataSourceMode {
    PROXY_CONNECTED,
    DIRECT_PUBLIC_FALLBACK,
    OFFLINE,
}

enum class VigilTab(val label: String) {
    PULSE("Markets"),
    SCAN("Scan"),
    ALERTS("Alerts"),
    VAULT("Wallet"),
}
