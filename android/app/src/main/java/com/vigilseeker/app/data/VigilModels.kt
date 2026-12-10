package com.vigilseeker.app.data

enum class RiskLevel {
    LOW,
    MODERATE,
    HIGH,
    CRITICAL,
}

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
    val updatedAt: String = "",
    val attribution: String = "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal",
)

data class TokenAuditResult(
    val tokenAddress: String,
    val symbol: String,
    val name: String,
    val priceUsd: Double,
    val priceChange24h: Double,
    val totalLiquidityUsd: Double,
    val volume24hUsd: Double,
    val fdvUsd: Double,
    val riskScore: Int,
    val healthScore: Int,
    val riskLevel: RiskLevel,
    val signals: List<RiskSignal>,
    val topPools: List<PoolRadarItem>,
    val ohlcvClose: List<Double>,
    val attribution: String,
)

data class WalletHolding(
    val mint: String,
    val symbol: String,
    val name: String,
    val amount: Double,
    val priceUsd: Double,
    val valueUsd: Double,
    val riskLevel: RiskLevel,
    val riskScore: Int,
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
    val type: String, // "MEMO_TX" or "MESSAGE_SIG"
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
    RADAR("Radar"),
    PORTFOLIO("Wallet"),
    GUARDS("Guards"),
    SEEKER("Seeker"),
}
