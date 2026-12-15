export type RiskLevel = "LOW" | "MODERATE" | "HIGH" | "CRITICAL";

export interface RiskSignal {
  code: string;
  label: string;
  severity: RiskLevel;
  detail: string;
  penalty: number;
}

export type SecurityCheckStatus = "PASS" | "WARN" | "FAIL" | "UNKNOWN";

export interface SecurityCheckItem {
  id: string;
  title: string;
  status: SecurityCheckStatus;
  detail: string;
  source: string;
}

export type SourceState = "ok" | "timeout" | "unavailable";

export interface SourcesHealth {
  coingecko: SourceState;
  rugcheck: SourceState;
  jupiterShield: SourceState;
  dexscreener: SourceState;
}

export type RoundTripVerdict =
  | "CLEAN"
  | "ELEVATED_COST"
  | "HIGH_EXIT_LOSS"
  | "HONEYPOT"
  | "UNAVAILABLE";

export interface RoundTripSimResult {
  mint: string;
  solIn: number;
  tokensOutRaw: string;
  solBack: number;
  roundTripLossPct: number | null;
  buyImpactPct: number | null;
  sellImpactPct: number | null;
  canSell: boolean;
  honeypotSuspected: boolean;
  verdict: RoundTripVerdict;
  summary: string;
  routeLabels: string[];
  simulatedAt: string;
}

export interface HolderDistribution {
  top10Pct: number;
  rank11to30Pct: number;
  rank31to50Pct: number;
  restPct: number;
}

export interface ShieldWarningItem {
  type: string;
  message: string;
  severity: "info" | "warning" | "critical";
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
  priceChange6h?: number;
  priceChange24h: number;
  liquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  buys1h: number;
  sells1h: number;
  buys24h?: number;
  sells24h?: number;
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

export interface PaginatedMarketsResponse {
  tab: "trending" | "volume" | "new" | "stocks";
  duration: "1h" | "6h" | "24h";
  page: number;
  hasMore: boolean;
  items: PoolRadarItem[];
  stocks: TokenizedStockItem[];
  fetchedAt: string;
  attribution: string;
}

export interface LivePriceEntry {
  mint: string;
  priceUsd: number;
  change24h: number | null;
  source: "jupiter" | "coingecko";
}

export interface BatchPricesResponse {
  prices: Record<string, LivePriceEntry>;
  fetchedAt: string;
  attribution: string;
}

export interface OhlcvPoint {
  ts: number;
  close: number;
}

export interface GtScoreBreakdown {
  pool: number;
  transaction: number;
  creation: number;
  info: number;
  holders: number;
}

export interface TokenSecurityInfo {
  decimals: number | null;
  bannerImageUrl: string | null;
  gtScore: number | null;
  gtScoreDetails: GtScoreBreakdown | null;
  mintAuthority: string;
  freezeAuthority: string;
  isHoneypot: string;
  holdersCount: number | null;
  top10HolderPct: number | null;
  devHoldingPct: number | null;
  twitterHandle: string | null;
  telegramHandle: string | null;
  websiteUrl: string | null;
  tokenProgram?: string | null;
  lpLockedPct?: number | null;
  rugcheckScore?: number | null;
}

export interface TopWhaleHolder {
  rank: number;
  address: string;
  label: string | null;
  percentage: number;
  valueUsd: number;
}

export interface HolderGrowthPoint {
  ts: string;
  count: number;
}

export interface LiveTokenTrade {
  id: string;
  kind: "buy" | "sell";
  usdAmount: number;
  dex: string;
  traderAddress: string;
  timestamp: string;
  txHash: string;
}

export interface TokenizedStockItem {
  id: string;
  symbol: string;
  name: string;
  imageUrl: string | null;
  priceUsd: number;
  priceChange24h: number;
  marketCapUsd: number;
  volume24hUsd: number;
  tokenAddress: string | null;
  issuerName: string | null;
  verified: boolean;
}

export interface FxRatesResponse {
  currencies: string[];
  tokens: Array<{
    coinId: string;
    symbol: string;
    name: string;
    mint: string;
    imageUrl: string | null;
    prices: Record<string, number>;
    change24hUsd: number;
  }>;
  updatedAt: string;
  attribution: string;
}

export interface TokenAuditResponse {
  tokenAddress: string;
  symbol: string;
  name: string;
  imageUrl: string | null;
  priceUsd: number;
  coingeckoGlobalPriceUsd: number | null;
  dexSpreadPct: number | null;
  priceChange5m?: number;
  priceChange1h?: number;
  priceChange6h?: number;
  priceChange24h: number;
  totalLiquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  buys1h: number;
  sells1h: number;
  buys24h?: number;
  sells24h?: number;
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  signals: RiskSignal[];
  securityChecks: SecurityCheckItem[];
  sourcesStatus: SourcesHealth;
  roundTripSim: RoundTripSimResult | null;
  holderDistribution: HolderDistribution | null;
  topPools: PoolRadarItem[];
  timeframe: "1h" | "24h" | "7d" | "30d";
  ohlcvClose: number[];
  ohlcvPoints: OhlcvPoint[];
  security: TokenSecurityInfo | null;
  topHolders: TopWhaleHolder[];
  holdersChart: HolderGrowthPoint[];
  recentTrades: LiveTokenTrade[];
  impersonatorOf?: CanonicalTokenComparison | null;
  fetchedAt: string;
  attribution: string;
}

export interface CanonicalTokenComparison {
  officialMint: string;
  symbol: string;
  name: string;
  imageUrl: string | null;
  priceUsd: number;
  liquidityUsd: number;
  fdvUsd: number;
  reason: string;
}

export interface LstEarnOption {
  mint: string;
  symbol: string;
  name: string;
  protocol: string;
  imageUrl: string | null;
  apyPct: number;
  apySource: string;
  priceUsd: number;
  solExchangeRate: number;
  liquidityUsd: number;
  fdvUsd: number;
  highlight: string;
}

export interface LstEarnResponse {
  solPriceUsd: number;
  options: LstEarnOption[];
  updatedAt: string;
  attribution: string;
}

export type DomainTrustStatus =
  | "VERIFIED_OFFICIAL"
  | "LOOKALIKE_PHISHING"
  | "UNVERIFIED_EXTERNAL"
  | "INSECURE";

export interface LinkActionMetadata {
  title: string;
  description: string;
  label: string;
  iconUrl: string | null;
}

export interface LinkTxInspection {
  programLabels: string[];
  unknownProgramIds: string[];
  hasTokenApprove: boolean;
  hasSetAuthority: boolean;
  requiredSignatures: number;
  simulationSucceeded: boolean | null;
  simulationError: string | null;
}

export interface LinkInspectionResponse {
  inputUrl: string;
  targetUrl: string;
  hostname: string;
  matchedOfficialBrand: string | null;
  matchedOfficialDomain: string | null;
  domainStatus: DomainTrustStatus;
  isBlinkOrAction: boolean;
  riskScore: number;
  riskLevel: RiskLevel;
  verdictTitle: string;
  verdictSummary: string;
  actionMeta: LinkActionMetadata | null;
  txInspection: LinkTxInspection | null;
  checks: SecurityCheckItem[];
  inspectedAt: string;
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
  decimals?: number;
  balance: number;
  priceUsd: number;
  valueUsd: number;
  priceChange24h: number;
  liquidityUsd: number;
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  isNativeSol: boolean;
  securityFlags?: string[];
  isVerified?: boolean;
  isSpamOrDust?: boolean;
  realizedPnlUsd?: number | null;
  unrealizedPnlUsd?: number | null;
}

export interface WalletTokenPnlItem {
  mint: string;
  symbol: string;
  name: string;
  realizedPnlUsd: number;
  unrealizedPnlUsd: number;
  totalPnlUsd: number;
  totalBuyUsd: number;
  totalSellUsd: number;
  buyCount: number;
  sellCount: number;
}

export interface WalletPnlSummary {
  address: string;
  network: "mainnet" | "devnet";
  hasData: boolean;
  realizedPnlUsd: number;
  unrealizedPnlUsd: number;
  totalPnlUsd: number;
  winRatePct: number | null;
  tradedTokenCount: number;
  totalTrades: number;
  topTokens: WalletTokenPnlItem[];
  fetchedAt: string;
  attribution: string;
}

export interface WalletXrayResponse {
  address: string;
  network: "mainnet" | "devnet";
  solBalance: number;
  solValueUsd: number;
  totalValueUsd: number;
  change24hUsd: number;
  change24hPct: number;
  portfolioHealthScore: number;
  highRiskCount: number;
  tokenCount: number;
  holdings: WalletHoldingXray[];
  pnl?: WalletPnlSummary | null;
  scannedAt: string;
  attribution: string;
}

export interface NewsRelatedToken {
  coinId: string;
  symbol: string;
  mint: string;
}

export interface CryptoNewsArticle {
  id: string;
  title: string;
  url: string;
  imageUrl: string | null;
  sourceName: string;
  author: string | null;
  publishedAtMs: number;
  relatedTokens: NewsRelatedToken[];
}

export interface CryptoNewsResponse {
  scope: "solana" | "all";
  coinId: string | null;
  page: number;
  hasMore: boolean;
  source: "coingecko" | "rss";
  items: CryptoNewsArticle[];
  fetchedAt: string;
  attribution: string;
}

export type WalletTxKind = "SWAP" | "RECEIVE" | "SEND" | "CONTRACT" | "FAILED";

export interface WalletHistoryItem {
  signature: string;
  blockTimeMs: number;
  status: "Confirmed" | "Failed";
  kind: WalletTxKind;
  title: string;
  subtitle: string;
  primarySymbol: string;
  primaryMint: string | null;
  primaryImageUrl: string | null;
  primaryDelta: number;
  primaryUsdValue: number | null;
  secondarySymbol: string | null;
  secondaryMint: string | null;
  secondaryDelta: number | null;
  counterparty: string | null;
  protocol: string | null;
  feeSol: number;
  memo: string | null;
  network: "mainnet" | "devnet";
  explorerUrl: string;
}

export interface WalletHistoryResponse {
  address: string;
  network: "mainnet" | "devnet";
  items: WalletHistoryItem[];
  nextBefore: string | null;
  hasMore: boolean;
  fetchedAt: string;
  attribution: string;
}

export type WalletWatchMode = "SWAPS_ONLY" | "ALL_MOVES";

export type WatchedActionKind = "BUY" | "SELL" | "OUTFLOW" | "INFLOW";

export type WatchedSafetyVerdict = "CLEAR" | "CAUTION" | "RISKY" | "HONEYPOT";

export interface WatchedWalletQuery {
  address: string;
  label?: string | null;
  mode?: WalletWatchMode;
  minUsd?: number;
  isOwnWallet?: boolean;
}

export interface WatchedTokenSafety {
  mint: string;
  symbol: string;
  verdict: WatchedSafetyVerdict;
  riskLevel: RiskLevel;
  riskScore: number;
  liquidityUsd: number;
  marketCapUsd: number;
  canSell: boolean;
  roundTripLossPct: number | null;
  summary: string;
}

export interface WatchedWalletEvent {
  id: string;
  signature: string;
  blockTimeMs: number;
  walletAddress: string;
  walletLabel: string | null;
  isOwnWallet: boolean;
  actionKind: WatchedActionKind;
  headline: string;
  detailLine: string;
  targetMint: string;
  targetSymbol: string;
  targetImageUrl: string | null;
  targetAmount: number;
  quoteMint: string | null;
  quoteSymbol: string | null;
  quoteAmount: number | null;
  usdValue: number | null;
  protocol: string | null;
  counterparty: string | null;
  explorerUrl: string;
  safety: WatchedTokenSafety | null;
  allowQuickBuy: boolean;
}

export interface WatchedWalletCursor {
  address: string;
  latestSignature: string | null;
  latestBlockTimeMs: number;
  eventCount: number;
}

export interface WalletWatchFeedResponse {
  network: "mainnet" | "devnet";
  cursors: WatchedWalletCursor[];
  events: WatchedWalletEvent[];
  fetchedAt: string;
  attribution: string;
}

export type BubbleEntityType =
  | "TARGET"
  | "WALLET"
  | "CEX"
  | "DEX"
  | "LP_POOL"
  | "VAULT"
  | "BRIDGE"
  | "BURN"
  | "PROGRAM";

export type FlowDirectionKind = "TARGET" | "SOURCE" | "DESTINATION" | "BIDIRECTIONAL";

export interface WalletFlowNode {
  id: string;
  address: string;
  label: string;
  entityType: BubbleEntityType;
  direction: FlowDirectionKind;
  hop: number; // 0 = Target, 1 = Direct, 2 = 2nd-hop upstream/downstream
  parentId: string | null;
  inflowUsd: number;
  outflowUsd: number;
  inflowSol: number;
  outflowSol: number;
  txCount: number;
  weight: number;
  isPrimaryFunder: boolean;
  isCircular: boolean;
  lastTxMs: number;
  sampleSignature: string | null;
  canTrace: boolean;
}

export interface WalletFlowEdge {
  fromId: string;
  toId: string;
  direction: "INFLOW" | "OUTFLOW" | "BIDIRECTIONAL";
  hop: number;
  weight: number;
  usdValue: number;
  solAmount: number;
  txCount: number;
  primarySymbol: string;
  sampleSignature: string | null;
}

export interface WalletFlowMapResponse {
  address: string;
  network: "mainnet" | "devnet";
  depth: number;
  hop2NodeCount: number;
  headline: string;
  fundingSourceAddress: string | null;
  fundingSourceLabel: string | null;
  totalInflowUsd: number;
  totalOutflowUsd: number;
  netFlowUsd: number;
  circularWalletCount: number;
  filteredDustCount: number;
  txAnalyzed: number;
  nodes: WalletFlowNode[];
  edges: WalletFlowEdge[];
  fetchedAt: string;
  attribution: string;
}

export type HolderLinkKind = "SAME_TX_BUNDLE" | "DIRECT_TRANSFER" | "SHARED_FUNDER";

export interface TokenClusterNode {
  id: string;
  rank: number;
  address: string;
  tokenAccountAddress: string | null;
  label: string;
  entityType: BubbleEntityType;
  percentage: number;
  valueUsd: number;
  weight: number;
  clusterId: number | null;
  clusterLabel: string | null;
  funderAddress: string | null;
  funderLabel: string | null;
  excludedFromRisk: boolean;
}

export interface TokenClusterEdge {
  fromId: string;
  toId: string;
  kind: HolderLinkKind;
  evidence: string;
  sharedFunderAddress: string | null;
  sampleSignature: string | null;
}

export interface TokenHolderClusterSummary {
  clusterId: number;
  label: string;
  walletCount: number;
  combinedPct: number;
  combinedUsd: number;
  primaryReason: string;
  sharedFunderAddress: string | null;
}

export interface TokenClusterMapResponse {
  tokenAddress: string;
  clusterRiskLevel: RiskLevel;
  verdictHeadline: string;
  topHoldersSupplyPct: number;
  walletHoldersAnalyzed: number;
  linkedClusterCount: number;
  largestClusterPct: number;
  largestClusterWallets: number;
  totalLinkedSupplyPct: number;
  nodes: TokenClusterNode[];
  edges: TokenClusterEdge[];
  clusters: TokenHolderClusterSummary[];
  fetchedAt: string;
  attribution: string;
}
