package com.vigilseeker.app.data

import androidx.compose.runtime.Immutable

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
    TOP_VOLUME("volume", "Top Volume"),
    NEW_POOLS("new", "New"),
    STOCKS("stocks", "Stocks"),
    NEWS("news", "News"),
    WATCHLIST("watchlist", "Watchlist"),
}

enum class NewsScope(val apiValue: String, val label: String) {
    SOLANA("solana", "Solana"),
    ALL("all", "All"),
}

enum class TrendingDuration(val apiValue: String, val label: String) {
    H1("1h", "1H"),
    H6("6h", "6H"),
    H24("24h", "24H"),
}

enum class SecurityCheckStatus {
    PASS,
    WARN,
    FAIL,
    UNKNOWN,
}

@Immutable
data class SecurityCheckItem(
    val id: String,
    val title: String,
    val status: SecurityCheckStatus,
    val detail: String,
    val source: String,
)

@Immutable
data class SourcesHealth(
    val coingecko: String = "ok",
    val rugcheck: String = "unknown",
    val jupiterShield: String = "unknown",
    val dexscreener: String = "unknown",
) {
    val activeSourceCount: Int
        get() = listOf(coingecko, rugcheck, jupiterShield, dexscreener).count { it == "ok" }
}

@Immutable
data class RoundTripSimResult(
    val mint: String,
    val solIn: Double,
    val tokensOutRaw: String,
    val solBack: Double,
    val roundTripLossPct: Double?,
    val buyImpactPct: Double?,
    val sellImpactPct: Double?,
    val canSell: Boolean,
    val honeypotSuspected: Boolean,
    val verdict: String, // CLEAN, ELEVATED_COST, HIGH_EXIT_LOSS, HONEYPOT, UNAVAILABLE
    val summary: String,
    val routeLabels: List<String>,
)

@Immutable
data class HolderDistribution(
    val top10Pct: Double,
    val rank11to30Pct: Double,
    val rank31to50Pct: Double,
    val restPct: Double,
)

@Immutable
data class LivePriceTick(
    val mint: String,
    val priceUsd: Double,
    val previousPriceUsd: Double?,
    val change24h: Double?,
    val updatedAtMs: Long,
    val source: String, // "ws" or "rest"
)

enum class PriceStreamState {
    LIVE_WS,
    POLLING_FALLBACK,
    CONNECTING,
    PAUSED,
    OFFLINE,
}

@Immutable
data class OhlcvPoint(
    val timestampSec: Long,
    val closeUsd: Double,
)

@Immutable
data class RiskSignal(
    val code: String,
    val label: String,
    val severity: RiskLevel,
    val detail: String,
    val penalty: Int,
)

@Immutable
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
    val priceChange6h: Double = 0.0,
    val priceChange24h: Double,
    val liquidityUsd: Double,
    val volume24hUsd: Double,
    val fdvUsd: Double,
    val buys1h: Int,
    val sells1h: Int,
    val buys24h: Int = 0,
    val sells24h: Int = 0,
    val poolAgeHours: Double?,
    val sparkline: List<Double>,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val signals: List<RiskSignal>,
    val coingeckoCoinId: String? = null,
    val imageUrl: String? = null,
)

@Immutable
data class TokenizedStockItem(
    val id: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val priceUsd: Double,
    val priceChange24h: Double,
    val marketCapUsd: Double,
    val volume24hUsd: Double,
    val tokenAddress: String? = null,
    val issuerName: String? = null,
    val verified: Boolean = false,
)

@Immutable
data class PaginatedMarketsPage(
    val tab: FeedTab,
    val duration: TrendingDuration,
    val page: Int,
    val hasMore: Boolean,
    val items: List<PoolRadarItem>,
    val stocks: List<TokenizedStockItem>,
    val fetchedAt: String,
)

@Immutable
data class FxTokenRate(
    val coinId: String,
    val symbol: String,
    val name: String,
    val mint: String,
    val imageUrl: String? = null,
    val prices: Map<String, Double>,
    val change24hUsd: Double,
)

@Immutable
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

@Immutable
data class JupiterQuoteResult(
    val inputMint: String,
    val outputMint: String,
    val inAmountRaw: String,
    val inAmountLamports: Long,
    val outAmountRaw: String,
    val priceImpactPct: Double,
    val slippageBps: Int,
    val routeLabels: List<String>,
    val rawQuoteJson: String,
    val fetchedAtMs: Long = System.currentTimeMillis(),
)

data class JupiterSwapTxResult(
    val swapTransactionBase64: String,
    val lastValidBlockHeight: Long,
)

@Immutable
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

@Immutable
data class GtScoreBreakdown(
    val pool: Double,
    val transaction: Double,
    val creation: Double,
    val info: Double,
    val holders: Double,
)

@Immutable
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
    val tokenProgram: String? = null,
    val lpLockedPct: Double? = null,
    val rugcheckScore: Double? = null,
)

@Immutable
data class TopWhaleHolder(
    val rank: Int,
    val address: String,
    val label: String? = null,
    val percentage: Double,
    val valueUsd: Double,
)

@Immutable
data class HolderGrowthPoint(
    val timestampIso: String,
    val count: Long,
)

@Immutable
data class LiveTokenTrade(
    val id: String,
    val kind: String, // "buy" or "sell"
    val usdAmount: Double,
    val dex: String,
    val traderAddress: String,
    val timestampIso: String,
    val txHash: String,
)

@Immutable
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

@Immutable
data class TokenAuditResult(
    val tokenAddress: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val priceUsd: Double,
    val coingeckoGlobalPriceUsd: Double? = null,
    val dexSpreadPct: Double? = null,
    val priceChange5m: Double = 0.0,
    val priceChange1h: Double = 0.0,
    val priceChange6h: Double = 0.0,
    val priceChange24h: Double,
    val totalLiquidityUsd: Double,
    val volume24hUsd: Double,
    val fdvUsd: Double,
    val buys1h: Int = 0,
    val sells1h: Int = 0,
    val buys24h: Int = 0,
    val sells24h: Int = 0,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val signals: List<RiskSignal>,
    val securityChecks: List<SecurityCheckItem> = emptyList(),
    val sourcesStatus: SourcesHealth = SourcesHealth(),
    val roundTripSim: RoundTripSimResult? = null,
    val holderDistribution: HolderDistribution? = null,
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

@Immutable
data class WalletHoldingXray(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val balance: Double,
    val priceUsd: Double,
    val valueUsd: Double,
    val priceChange24h: Double = 0.0,
    val liquidityUsd: Double,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val isNativeSol: Boolean,
    val securityFlags: List<String> = emptyList(),
    val isVerified: Boolean = false,
    val isSpamOrDust: Boolean = false,
    val realizedPnlUsd: Double? = null,
    val unrealizedPnlUsd: Double? = null,
)

@Immutable
data class WalletTokenPnlItem(
    val mint: String,
    val symbol: String,
    val name: String,
    val realizedPnlUsd: Double,
    val unrealizedPnlUsd: Double,
    val totalPnlUsd: Double,
    val buyCount: Int,
    val sellCount: Int,
)

@Immutable
data class WalletPnlSummary(
    val address: String,
    val network: String,
    val hasData: Boolean,
    val realizedPnlUsd: Double,
    val unrealizedPnlUsd: Double,
    val totalPnlUsd: Double,
    val winRatePct: Double?,
    val tradedTokenCount: Int,
    val totalTrades: Int,
    val topTokens: List<WalletTokenPnlItem> = emptyList(),
)

@Immutable
data class WalletXrayResult(
    val address: String,
    val network: String,
    val solBalance: Double,
    val solValueUsd: Double,
    val totalValueUsd: Double,
    val change24hUsd: Double = 0.0,
    val change24hPct: Double = 0.0,
    val portfolioHealthScore: Int,
    val highRiskCount: Int,
    val tokenCount: Int,
    val holdings: List<WalletHoldingXray>,
    val pnl: WalletPnlSummary? = null,
    val attribution: String,
)

@Immutable
data class NewsRelatedToken(
    val coinId: String,
    val symbol: String,
    val mint: String,
)

@Immutable
data class CryptoNewsArticle(
    val id: String,
    val title: String,
    val url: String,
    val imageUrl: String?,
    val sourceName: String,
    val author: String?,
    val publishedAtMs: Long,
    val relatedTokens: List<NewsRelatedToken> = emptyList(),
)

@Immutable
data class CryptoNewsPage(
    val scope: String,
    val coinId: String?,
    val page: Int,
    val hasMore: Boolean,
    val items: List<CryptoNewsArticle>,
    val attribution: String,
)

enum class WalletTxKind {
    SWAP,
    RECEIVE,
    SEND,
    CONTRACT,
    FAILED,
}

@Immutable
data class WalletHistoryItem(
    val signature: String,
    val blockTimeMs: Long,
    val status: String, // "Confirmed" | "Failed" | "Signed"
    val kind: WalletTxKind,
    val title: String,
    val subtitle: String,
    val primarySymbol: String,
    val primaryMint: String?,
    val primaryImageUrl: String?,
    val primaryDelta: Double,
    val primaryUsdValue: Double?,
    val secondarySymbol: String?,
    val secondaryMint: String?,
    val secondaryDelta: Double?,
    val counterparty: String?,
    val protocol: String?,
    val feeSol: Double,
    val memo: String?,
    val network: String,
    val explorerUrl: String?,
)

@Immutable
data class WalletHistoryPage(
    val address: String,
    val network: String,
    val items: List<WalletHistoryItem>,
    val nextBefore: String?,
    val hasMore: Boolean,
)

@Immutable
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

enum class GuardCondition(val shortLabel: String) {
    PRICE_BELOW("Drops below"),
    PRICE_ABOVE("Rises above"),
    PCT_MOVE_24H("24h move"),
    LIQUIDITY_DROP("Liquidity drop"),
    WHALE_SELL_SPIKE("Whale sell spike"),
    RISK_ABOVE("Risk above"),
}

@Immutable
data class GuardAlert(
    val id: String,
    val symbol: String,
    val tokenAddress: String,
    val condition: GuardCondition,
    val threshold: Double,
    val active: Boolean = true,
    val triggered: Boolean = false,
    val lastValue: Double = 0.0,
    val repeat: Boolean = false,
    val baselineLiquidityUsd: Double = 0.0,
    val imageUrl: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Immutable
data class ActivityReceipt(
    val id: String,
    val type: String, // "SWAP", "PAY", "ORDER", "PASS_VERIFY", "SAFETY_SIGN"
    val title: String,
    val subtitle: String,
    val amountSummary: String,
    val feeSummary: String,
    val signatureBase58: String,
    val explorerUrl: String?,
    val cluster: String,
    val status: String, // "Confirmed", "Submitted", "Signed"
    val timestampMs: Long,
)

@Immutable
data class SignedAttestation(
    val type: String,
    val summary: String,
    val signatureBase58: String,
    val explorerUrl: String?,
    val timestampLabel: String,
)

@Immutable
data class SwapReceiptState(
    val isBuy: Boolean,
    val inputLabel: String,
    val outputLabel: String,
    val rateSummary: String,
    val feeSummary: String,
    val cluster: String,
    val signatureBase58: String,
    val explorerUrl: String,
    val status: String, // "Confirming on Solana...", "Confirmed", "Submitted"
    val isConfirmed: Boolean,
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
