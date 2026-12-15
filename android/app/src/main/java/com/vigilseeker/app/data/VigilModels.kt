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
    WATCHLIST("watchlist", "Watchlist"),
}

enum class NewsScope(val apiValue: String, val label: String) {
    SOLANA("solana", "Solana"),
    ALL("all", "All crypto"),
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
    val devnetMint: String? = null,
    val mainnetMint: String? = null,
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
    val splTokenMint: String? = null,
    val referencePubkey: String? = null,
    val cluster: String? = null,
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
    val impersonatorOf: CanonicalTokenComparison? = null,
    val attribution: String,
)

@Immutable
data class CanonicalTokenComparison(
    val officialMint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val priceUsd: Double = 0.0,
    val liquidityUsd: Double = 0.0,
    val fdvUsd: Double = 0.0,
    val reason: String = "",
)

@Immutable
data class LstEarnOption(
    val mint: String,
    val symbol: String,
    val name: String,
    val protocol: String,
    val imageUrl: String? = null,
    val apyPct: Double,
    val apySource: String,
    val priceUsd: Double,
    val solExchangeRate: Double,
    val liquidityUsd: Double,
    val fdvUsd: Double,
    val highlight: String,
)

@Immutable
data class LstEarnBundle(
    val solPriceUsd: Double = 0.0,
    val options: List<LstEarnOption> = emptyList(),
    val updatedAt: String = "",
)

enum class DomainTrustStatus {
    VERIFIED_OFFICIAL,
    LOOKALIKE_PHISHING,
    UNVERIFIED_EXTERNAL,
    INSECURE,
}

@Immutable
data class LinkActionMetadata(
    val title: String,
    val description: String,
    val label: String,
    val iconUrl: String? = null,
)

@Immutable
data class LinkTxInspection(
    val programLabels: List<String> = emptyList(),
    val unknownProgramIds: List<String> = emptyList(),
    val hasTokenApprove: Boolean = false,
    val hasSetAuthority: Boolean = false,
    val requiredSignatures: Int = 1,
    val simulationSucceeded: Boolean? = null,
    val simulationError: String? = null,
)

@Immutable
data class LinkInspectionReport(
    val inputUrl: String,
    val targetUrl: String,
    val hostname: String,
    val matchedOfficialBrand: String? = null,
    val matchedOfficialDomain: String? = null,
    val domainStatus: DomainTrustStatus,
    val isBlinkOrAction: Boolean,
    val riskScore: Int,
    val riskLevel: RiskLevel,
    val verdictTitle: String,
    val verdictSummary: String,
    val actionMeta: LinkActionMetadata? = null,
    val txInspection: LinkTxInspection? = null,
    val checks: List<SecurityCheckItem> = emptyList(),
)

enum class SplitBillMode {
    EQUAL,
    CUSTOM,
}

enum class SplitPaymentStatus {
    UNPAID,
    ON_CHAIN,
    CASH,
}

@Immutable
data class SplitBillParticipant(
    val index: Int,
    val label: String,
    val referencePubkey: String,
    val isHost: Boolean = false,
    val fiatAmount: Double = 0.0,
    val tokenAmount: Double = 0.0,
    val status: SplitPaymentStatus = SplitPaymentStatus.UNPAID,
    val isPaid: Boolean = false,
    val signature: String? = null,
    val paidAtMs: Long? = null,
)

@Immutable
data class SplitBillSession(
    val id: String,
    val title: String,
    val hostWalletAddress: String,
    val cluster: String,
    val currencyCode: String,
    val subtotalFiat: Double,
    val tipPercent: Int,
    val totalFiat: Double,
    val tokenSymbol: String,
    val splitMode: SplitBillMode,
    val includeHostShare: Boolean,
    val participants: List<SplitBillParticipant>,
    val createdAtMs: Long,
) {
    val collectableParticipants: List<SplitBillParticipant>
        get() = participants.filter { !it.isHost }
    val paidCount: Int
        get() = collectableParticipants.count { it.isPaid }
    val totalCollectableCount: Int
        get() = collectableParticipants.size
    val collectedTokenAmount: Double
        get() = collectableParticipants.filter { it.isPaid }.sumOf { it.tokenAmount }
    val totalCollectableTokenAmount: Double
        get() = collectableParticipants.sumOf { it.tokenAmount }
    val collectedFiatAmount: Double
        get() = collectableParticipants.filter { it.isPaid }.sumOf { it.fiatAmount }
    val totalCollectableFiatAmount: Double
        get() = collectableParticipants.sumOf { it.fiatAmount }
    val isFullySettled: Boolean
        get() = collectableParticipants.isNotEmpty() && collectableParticipants.all { it.isPaid }
}

enum class SafeHavenTarget(val symbol: String, val mint: String, val decimals: Int) {
    USDC("USDC", "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", 6),
    SOL("SOL", "So11111111111111111111111111111111111111112", 9),
}

@Immutable
data class SafeHavenQuoteItem(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val decimals: Int,
    val heldBalance: Double,
    val heldValueUsd: Double,
    val quote: JupiterQuoteResult? = null,
    val estimatedOutUi: Double = 0.0,
    val error: String? = null,
)

@Immutable
data class WalletHoldingXray(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val decimals: Int? = null,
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
data class ReceivedPaymentNotice(
    val signatureBase58: String,
    val referencePubkey: String?,
    val assetSymbol: String,
    val amount: Double,
    val senderLabel: String,
    val memo: String?,
    val explorerUrl: String,
    val cluster: String,
    val timestampMs: Long = System.currentTimeMillis(),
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

enum class ExitTriggerKind(val label: String) {
    TAKE_PROFIT("Take Profit"),
    STOP_LOSS("Stop Loss"),
    RUG_GUARD("Rug Guard"),
}

/**
 * Self-custody position protection rule (Take-Profit, Stop-Loss, and Rug Liquidity Guard).
 * Keys NEVER leave the user's wallet: when a threshold crosses, VIGIL fires an urgent
 * notification with a 1-tap Sell -> SOL action that opens Jupiter Swap pre-filled in SELL mode.
 */
@Immutable
data class ExitPlan(
    val id: String,
    val tokenAddress: String,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val entryPriceUsd: Double,
    val baselineLiquidityUsd: Double = 0.0,
    val takeProfitPriceUsd: Double? = null,
    val takeProfitPct: Double? = 100.0,
    val takeProfitSellPct: Int = 50,
    val stopLossPriceUsd: Double? = null,
    val stopLossPct: Double? = -25.0,
    val rugLiquidityDropPct: Double? = 30.0,
    val active: Boolean = true,
    val triggeredKind: ExitTriggerKind? = null,
    val triggeredReason: String? = null,
    val triggeredSellPct: Int? = null,
    val triggeredAtMs: Long? = null,
    val lastObservedPriceUsd: Double = 0.0,
    val lastObservedLiquidityUsd: Double = 0.0,
    val createdAtMs: Long = System.currentTimeMillis(),
    val cluster: String = "mainnet",
    val walletAddress: String = "",
) {
    val isTriggered: Boolean
        get() = triggeredKind != null
}

@Immutable
data class TokenLiquiditySnapshot(
    val mint: String,
    val priceUsd: Double,
    val liquidityUsd: Double,
    val riskScore: Int,
    val symbol: String? = null,
    val name: String? = null,
    val imageUrl: String? = null,
    val priceChange24h: Double = 0.0,
    val volume24hUsd: Double = 0.0,
    val fdvUsd: Double = 0.0,
    val healthScore: Int = (100 - riskScore).coerceIn(0, 100),
    val riskLevel: RiskLevel = RiskLevel.LOW,
)

@Immutable
data class EmptyTokenAccountItem(
    val tokenAccountAddress: String,
    val mint: String,
    val programId: String,
    val lamports: Long,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
) {
    val reclaimSol: Double
        get() = lamports.toDouble() / 1_000_000_000.0

    val isToken2022: Boolean
        get() = programId == SolanaRpcClient.TOKEN_2022_PROGRAM_ID
}

@Immutable
data class TokenDelegateApprovalItem(
    val tokenAccountAddress: String,
    val mint: String,
    val programId: String,
    val delegateAddress: String,
    val delegatedRawAmount: String,
    val delegatedUiAmount: Double,
    val isUnlimitedAllowance: Boolean,
    val heldUiBalance: Double,
    val priceUsd: Double,
    val exposedNowUsd: Double,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
    val isFrozen: Boolean = false,
) {
    val isToken2022: Boolean
        get() = programId == SolanaRpcClient.TOKEN_2022_PROGRAM_ID
}

@Immutable
data class DustTokenAccountItem(
    val tokenAccountAddress: String,
    val mint: String,
    val programId: String,
    val lamports: Long,
    val rawAmount: String,
    val decimals: Int,
    val uiBalance: Double,
    val valueUsd: Double,
    val symbol: String,
    val name: String,
    val imageUrl: String? = null,
) {
    val reclaimSol: Double
        get() = lamports.toDouble() / 1_000_000_000.0

    val isToken2022: Boolean
        get() = programId == SolanaRpcClient.TOKEN_2022_PROGRAM_ID
}

@Immutable
data class WalletCleanupReport(
    val walletAddress: String,
    val network: String,
    val emptyAccounts: List<EmptyTokenAccountItem>,
    val dustAccounts: List<DustTokenAccountItem> = emptyList(),
    val activeApprovals: List<TokenDelegateApprovalItem>,
    val totalReclaimableLamports: Long,
    val totalDustReclaimableLamports: Long = 0L,
    val totalExposedNowUsd: Double,
    val scannedAtMs: Long,
) {
    val totalReclaimableSol: Double
        get() = totalReclaimableLamports.toDouble() / 1_000_000_000.0

    val totalDustReclaimableSol: Double
        get() = totalDustReclaimableLamports.toDouble() / 1_000_000_000.0

    val totalCombinedReclaimableSol: Double
        get() = (totalReclaimableLamports + totalDustReclaimableLamports).toDouble() / 1_000_000_000.0

    val revocableApprovals: List<TokenDelegateApprovalItem>
        get() = activeApprovals.filterNot { it.isFrozen }
}

enum class WalletWatchMode(val apiValue: String, val label: String) {
    SWAPS_ONLY("SWAPS_ONLY", "Swaps only"),
    ALL_MOVES("ALL_MOVES", "All moves"),
}

enum class WatchedActionKind(val tagLabel: String) {
    BUY("BUY"),
    SELL("SELL"),
    OUTFLOW("OUT"),
    INFLOW("IN"),
}

enum class WatchedSafetyVerdict(val label: String) {
    CLEAR("Clear"),
    CAUTION("Caution"),
    RISKY("High risk"),
    HONEYPOT("Honeypot"),
}

@Immutable
data class WatchedTokenSafety(
    val mint: String,
    val symbol: String,
    val verdict: WatchedSafetyVerdict,
    val riskLevel: RiskLevel,
    val riskScore: Int,
    val liquidityUsd: Double,
    val marketCapUsd: Double,
    val canSell: Boolean,
    val roundTripLossPct: Double?,
    val summary: String,
)

@Immutable
data class WatchedWallet(
    val id: String,
    val address: String,
    val label: String,
    val skrDomain: String? = null,
    val mode: WalletWatchMode = WalletWatchMode.SWAPS_ONLY,
    val minUsd: Double = 0.0,
    val isOwnWallet: Boolean = false,
    val active: Boolean = true,
    val notifyEnabled: Boolean = isOwnWallet,
    val baselineSeeded: Boolean = false,
    val lastNotifiedSignature: String? = null,
    val lastNotifiedBlockTimeMs: Long = 0L,
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Immutable
data class WatchedWalletEvent(
    val id: String,
    val signature: String,
    val blockTimeMs: Long,
    val walletAddress: String,
    val walletLabel: String?,
    val isOwnWallet: Boolean,
    val actionKind: WatchedActionKind,
    val headline: String,
    val detailLine: String,
    val targetMint: String,
    val targetSymbol: String,
    val targetImageUrl: String?,
    val targetAmount: Double,
    val quoteMint: String?,
    val quoteSymbol: String?,
    val quoteAmount: Double?,
    val usdValue: Double?,
    val protocol: String?,
    val counterparty: String?,
    val explorerUrl: String,
    val safety: WatchedTokenSafety? = null,
    val allowQuickBuy: Boolean = false,
)

data class WatchedWalletCursor(
    val address: String,
    val latestSignature: String?,
    val latestBlockTimeMs: Long,
    val eventCount: Int,
)

data class WalletWatchFeedBundle(
    val network: String,
    val cursors: List<WatchedWalletCursor>,
    val events: List<WatchedWalletEvent>,
)

data class OwnWalletGuardCursor(
    val address: String,
    val cluster: String,
    val baselineSeeded: Boolean,
    val lastNotifiedSignature: String?,
    val lastNotifiedBlockTimeMs: Long,
)

@Immutable
data class ActivityReceipt(
    val id: String,
    val type: String, // "SWAP", "PAY", "ORDER", "PASS_VERIFY", "RENT_CLAIM", "REVOKE"
    val title: String,
    val subtitle: String,
    val amountSummary: String,
    val feeSummary: String,
    val signatureBase58: String,
    val explorerUrl: String?,
    val cluster: String,
    val status: String, // "Confirmed", "Submitted", "Signed"
    val timestampMs: Long,
    val walletAddress: String = "",
)

@Immutable
data class SignedAttestation(
    val type: String,
    val summary: String,
    val signatureBase58: String,
    val explorerUrl: String?,
    val timestampLabel: String,
)

enum class SwapPickerSide {
    PAY,
    RECEIVE,
}

@Immutable
data class SwapTokenAsset(
    val mint: String,
    val symbol: String,
    val name: String,
    val decimals: Int,
    val imageUrl: String? = null,
    val priceUsd: Double = 0.0,
    val riskLevel: RiskLevel? = null,
    val isVerified: Boolean = false,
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
    val tokenAddress: String? = null,
    val tokenSymbol: String? = null,
    val tokenName: String? = null,
    val tokenImageUrl: String? = null,
    val entryPriceUsd: Double = 0.0,
    val baselineLiquidityUsd: Double = 0.0,
    val paySymbol: String? = null,
    val receiveSymbol: String? = null,
)

enum class DataSourceMode {
    PROXY_CONNECTED,
    DIRECT_PUBLIC_FALLBACK,
    OFFLINE,
}

enum class VigilTab(val label: String) {
    NEWS("News"),
    PULSE("Markets"),
    SCAN("Scan"),
    ALERTS("Alerts"),
    VAULT("Wallet"),
}

enum class WidgetDisplayMode(val label: String) {
    AUTO("Auto"),
    PORTFOLIO("Wallet portfolio"),
    WATCHLIST("Watched tokens"),
}

@Immutable
data class WidgetTokenEntry(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val priceUsd: Double,
    val change24hPct: Double,
    val balance: Double? = null,
    val valueUsd: Double? = null,
)

@Immutable
data class CachedWalletWidgetSnapshot(
    val address: String,
    val cluster: String,
    val skrDomain: String?,
    val totalValueUsd: Double,
    val change24hUsd: Double,
    val change24hPct: Double,
    val totalHoldingCount: Int,
    val holdings: List<WidgetTokenEntry>,
    val updatedAtMs: Long,
)

/**
 * Full-screen pushed navigation routes replacing cramped, nested ModalBottomSheet popups.
 */
enum class VigilSubScreen {
    SETTINGS_HUB,
    SETTINGS_SECURITY,
    SETTINGS_DISPLAY,
    SETTINGS_ADDRESS_BOOK,
    SETTINGS_WIDGET_ALERTS,
    SETTINGS_NETWORK,
    SETTINGS_ABOUT,
    PIN_SETUP,
    WIDGET_CONFIG,
    WATCHED_WALLETS,
    WATCHED_WALLET_DETAIL,
    ADD_WATCHED_WALLET,
    SET_ALERT,
    SET_EXIT_PLAN,
    SEND_FLOW,
    RECEIVE_FLOW,
    SAFE_HAVEN_SWEEP,
    SOL_EARN,
    LINK_INSPECTOR,
}

enum class PinSetupMode {
    CREATE,
    CHANGE,
    DISABLE,
}

enum class AutoLockTimeout(val millis: Long, val label: String) {
    IMMEDIATELY(0L, "Immediately"),
    SECONDS_30(30_000L, "After 30 seconds"),
    MINUTE_1(60_000L, "After 1 minute"),
    MINUTES_5(300_000L, "After 5 minutes");

    companion object {
        fun fromMillis(ms: Long): AutoLockTimeout =
            entries.firstOrNull { it.millis == ms } ?: SECONDS_30
    }
}

enum class DisplayCurrency(
    val code: String,
    val symbol: String,
    val fullName: String,
    val zeroDecimal: Boolean = false,
) {
    USD("USD", "$", "US Dollar"),
    IDR("IDR", "Rp ", "Indonesian Rupiah", zeroDecimal = true),
    EUR("EUR", "€", "Euro"),
    SGD("SGD", "S$", "Singapore Dollar"),
    JPY("JPY", "¥", "Japanese Yen", zeroDecimal = true),
    GBP("GBP", "£", "British Pound");

    companion object {
        fun fromCode(raw: String?): DisplayCurrency =
            entries.firstOrNull { it.code.equals(raw?.trim(), ignoreCase = true) } ?: USD
    }
}

@Immutable
data class AddressBookContact(
    val id: String,
    val name: String,
    val addressOrDomain: String,
    val resolvedAddress: String? = null,
    val note: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastUsedAtMs: Long = 0L,
)

@Immutable
data class SendAssetOption(
    val mint: String,
    val symbol: String,
    val name: String,
    val imageUrl: String?,
    val balance: Double,
    val priceUsd: Double,
    val isNativeSol: Boolean,
) {
    val valueUsd: Double
        get() = balance * priceUsd
}

@Immutable
data class SendTransferReceipt(
    val assetSymbol: String,
    val assetName: String,
    val assetImageUrl: String?,
    val isNativeSol: Boolean,
    val tokenAmount: Double,
    val fiatFormatted: String,
    val recipientLabel: String,
    val recipientAddress: String,
    val memo: String,
    val feeSummary: String,
    val cluster: String,
    val signatureBase58: String,
    val explorerUrl: String,
    val status: String,
    val isConfirmed: Boolean,
)

enum class BubbleEntityType(val displayLabel: String) {
    TARGET("Target"),
    WALLET("Wallet"),
    CEX("Exchange"),
    DEX("DEX"),
    LP_POOL("LP Pool"),
    VAULT("Vault"),
    BRIDGE("Bridge"),
    BURN("Burn"),
    PROGRAM("Program");

    companion object {
        fun fromRaw(raw: String?): BubbleEntityType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: WALLET
    }
}

enum class FlowDirectionKind {
    TARGET,
    SOURCE,
    DESTINATION,
    BIDIRECTIONAL;

    companion object {
        fun fromRaw(raw: String?): FlowDirectionKind =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: DESTINATION
    }
}

@Immutable
data class WalletFlowNode(
    val id: String,
    val address: String,
    val label: String,
    val entityType: BubbleEntityType,
    val direction: FlowDirectionKind,
    val inflowUsd: Double,
    val outflowUsd: Double,
    val inflowSol: Double,
    val outflowSol: Double,
    val txCount: Int,
    val weight: Float,
    val isPrimaryFunder: Boolean,
    val isCircular: Boolean,
    val lastTxMs: Long,
    val sampleSignature: String?,
    val canTrace: Boolean,
    val hop: Int = if (direction == FlowDirectionKind.TARGET) 0 else 1,
    val parentId: String? = null,
)

@Immutable
data class WalletFlowEdge(
    val fromId: String,
    val toId: String,
    val direction: String, // INFLOW | OUTFLOW | BIDIRECTIONAL
    val usdValue: Double,
    val solAmount: Double,
    val txCount: Int,
    val primarySymbol: String,
    val sampleSignature: String?,
    val hop: Int = 1,
    val weight: Float = 0.5f,
)

@Immutable
data class WalletFlowMapResult(
    val address: String,
    val network: String,
    val headline: String,
    val fundingSourceAddress: String?,
    val fundingSourceLabel: String?,
    val totalInflowUsd: Double,
    val totalOutflowUsd: Double,
    val netFlowUsd: Double,
    val circularWalletCount: Int,
    val filteredDustCount: Int,
    val txAnalyzed: Int,
    val nodes: List<WalletFlowNode>,
    val edges: List<WalletFlowEdge>,
    val fetchedAtMs: Long = System.currentTimeMillis(),
    val depth: Int = 1,
    val hop2NodeCount: Int = 0,
)

@Immutable
sealed interface FullScreenGraphTarget {
    @Immutable
    data class WalletFlow(
        val address: String,
        val network: String = "mainnet",
        val title: String? = null,
    ) : FullScreenGraphTarget

    @Immutable
    data class TokenClusters(
        val mint: String,
        val symbol: String,
        val name: String,
    ) : FullScreenGraphTarget
}

enum class HolderLinkKind(val label: String) {
    SAME_TX_BUNDLE("Same-tx bundle"),
    DIRECT_TRANSFER("Direct transfer"),
    SHARED_FUNDER("Shared funder");

    companion object {
        fun fromRaw(raw: String?): HolderLinkKind =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: SHARED_FUNDER
    }
}

@Immutable
data class TokenClusterNode(
    val id: String,
    val rank: Int,
    val address: String,
    val tokenAccountAddress: String?,
    val label: String,
    val entityType: BubbleEntityType,
    val percentage: Double,
    val valueUsd: Double,
    val weight: Float,
    val clusterId: Int?,
    val clusterLabel: String?,
    val funderAddress: String?,
    val funderLabel: String?,
    val excludedFromRisk: Boolean,
)

@Immutable
data class TokenClusterEdge(
    val fromId: String,
    val toId: String,
    val kind: HolderLinkKind,
    val evidence: String,
    val sharedFunderAddress: String?,
    val sampleSignature: String?,
)

@Immutable
data class TokenHolderClusterSummary(
    val clusterId: Int,
    val label: String,
    val walletCount: Int,
    val combinedPct: Double,
    val combinedUsd: Double,
    val primaryReason: String,
    val sharedFunderAddress: String?,
)

@Immutable
data class TokenClusterMapResult(
    val tokenAddress: String,
    val clusterRiskLevel: RiskLevel,
    val verdictHeadline: String,
    val topHoldersSupplyPct: Double,
    val walletHoldersAnalyzed: Int,
    val linkedClusterCount: Int,
    val largestClusterPct: Double,
    val largestClusterWallets: Int,
    val totalLinkedSupplyPct: Double,
    val nodes: List<TokenClusterNode>,
    val edges: List<TokenClusterEdge>,
    val clusters: List<TokenHolderClusterSummary>,
    val fetchedAtMs: Long = System.currentTimeMillis(),
)

