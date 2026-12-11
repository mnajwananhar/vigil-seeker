export type RiskLevel = "LOW" | "MODERATE" | "HIGH" | "CRITICAL";

export interface RiskSignal {
  code: string;
  label: string;
  severity: RiskLevel;
  detail: string;
  penalty: number;
}

export interface PoolRadarItem {
  id: string;
  poolAddress: string;
  tokenAddress: string;
  symbol: string;
  name: string;
  dexName: string;
  priceUsd: number;
  priceChange5m: number;
  priceChange1h: number;
  priceChange24h: number;
  liquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  buys1h: number;
  sells1h: number;
  poolAgeHours: number | null;
  sparkline: number[];
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  signals: RiskSignal[];
  coingeckoCoinId?: string | null;
  imageUrl?: string | null;
}

export interface MarketOverview {
  solPriceUsd: number;
  solChange24h: number;
  solMarketCapUsd: number;
  solVolume24hUsd: number;
  solSparkline7d: number[];
  skrPriceUsd: number | null;
  skrChange24h: number | null;
  jupPriceUsd: number | null;
  jupChange24h: number | null;
  bonkPriceUsd: number | null;
  bonkChange24h: number | null;
  solImageUrl?: string | null;
  skrImageUrl?: string | null;
  jupImageUrl?: string | null;
  bonkImageUrl?: string | null;
  updatedAt: string;
  source: string;
  attribution: string;
}

export interface RadarResponse {
  market: MarketOverview;
  pools: PoolRadarItem[];
  fetchedAt: string;
  cached: boolean;
  dataTier: string;
  attribution: string;
}

export interface OhlcvPoint {
  ts: number;
  close: number;
}

export interface TokenAuditResponse {
  tokenAddress: string;
  symbol: string;
  name: string;
  imageUrl: string | null;
  priceUsd: number;
  coingeckoGlobalPriceUsd: number | null;
  dexSpreadPct: number | null;
  priceChange24h: number;
  totalLiquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  signals: RiskSignal[];
  topPools: PoolRadarItem[];
  timeframe: "1h" | "24h" | "7d";
  ohlcvClose: number[];
  ohlcvPoints: OhlcvPoint[];
  fetchedAt: string;
  attribution: string;
}

export interface WalletSgtStatus {
  address: string;
  hasSgt: boolean;
  sgtMint: string | null;
  checkedGroupAddress: string;
  network: string;
  verifiedAt: string;
}

export interface WalletHoldingXray {
  mint: string;
  symbol: string;
  name: string;
  imageUrl?: string | null;
  balance: number;
  priceUsd: number;
  valueUsd: number;
  priceChange24h: number;
  liquidityUsd: number;
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  isNativeSol: boolean;
}

export interface WalletXrayResponse {
  address: string;
  network: "mainnet" | "devnet";
  solBalance: number;
  solValueUsd: number;
  totalValueUsd: number;
  portfolioHealthScore: number;
  highRiskCount: number;
  tokenCount: number;
  holdings: WalletHoldingXray[];
  scannedAt: string;
  attribution: string;
}
