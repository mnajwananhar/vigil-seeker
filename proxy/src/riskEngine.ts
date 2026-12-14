import type { JupiterTokenV2Meta } from "./securityClients.js";
import type { RiskLevel, RiskSignal } from "./types.js";

export type SolanaAssetArchetype =
  | "NATIVE_BASE"
  | "VERIFIED_RWA"
  | "VERIFIED_STABLE"
  | "VERIFIED_LST"
  | "VERIFIED_ECOSYSTEM"
  | "UNVERIFIED";

export interface RiskInput {
  tokenAddress?: string;
  symbol?: string;
  priceUsd?: number;
  liquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  priceChange5m: number;
  priceChange1h: number;
  priceChange24h: number;
  buys1h: number;
  sells1h: number;
  poolAgeHours: number | null;
  hasCoingeckoId: boolean;
  verifiedRwaIssuer?: string | null;
  jupMeta?: JupiterTokenV2Meta | null;
}

export interface RiskAssessment {
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  signals: RiskSignal[];
  archetype: SolanaAssetArchetype;
  effectiveLiquidityUsd: number;
  spoofedLiquidity: boolean;
}

export function classifyRiskLevel(riskScore: number): RiskLevel {
  if (riskScore >= 70) return "CRITICAL";
  if (riskScore >= 45) return "HIGH";
  if (riskScore >= 22) return "MODERATE";
  return "LOW";
}

export const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";
export const NATIVE_SOL_ALIASES = new Set([
  NATIVE_SOL_MINT,
  "So11111111111111111111111111111111111111111", // 43-char native SOL alias used by some indexers
  "11111111111111111111111111111111",            // System Program ID returned by CoinGecko Wallet Transfers for native SOL
]);

export function normalizeSolanaMint(mint?: string | null): string {
  const clean = (mint ?? "").trim();
  if (!clean) return "";
  return NATIVE_SOL_ALIASES.has(clean) ? NATIVE_SOL_MINT : clean;
}

// Zero-latency offline anchors for core regulated Solana stablecoins (complemented dynamically by Jupiter v2 `stable` + `verified`)
export const KNOWN_REGULATED_STABLE_MINTS = new Set([
  "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC (Circle)
  "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT (Tether)
  "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", // USDG (Paxos Global Dollar)
  "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD (PayPal / Paxos)
  "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS (Sky)
  "sUSDS69Y8L8B4W77xK7aBfL9N62mH5tT3oQ1rV8pZ3x",  // sUSDS
  "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", // EURC (Circle Euro)
  "9zNQRsGLjNKwCUU5Gq5LR8beUCPzQMVMqKAi3SSZh54u", // FDUSD (First Digital)
  "A1KLoBrKBde8Ty9qtNQUtq3C2ortoC3u7twggz7sEto6", // USDY (Ondo US Dollar Yield)
  "AUSD1jCcCyPLybk1YnvPWsHQSrZ46dxwoMniN4N2UEB9", // AUSD (Agora)
]);

// Zero-latency offline anchors for core Solana Stake Pool LSTs (complemented dynamically by Jupiter v2 `lst` + `verified`)
export const KNOWN_VERIFIED_LST_MINTS = new Set([
  "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",  // mSOL
  "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
  "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v", // JupSOL
  "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1",  // bSOL
  "5oVNBeEEQvYi1cX3ir8Dx5n1P7pdxydbGF2X4TxVusJm", // INF (Sanctum Infinity)
  "vSoLxydx6akxyMD9XEcPvGYNGq6Nn66oqVb3UkGkei7",  // vSOL
  "he1iusmfkpAdwvxLNGV8Y1iSbj4rUy6yMhEA3fotn9A",  // hSOL
  "dso1bDeDjCQxTrWHqUUi63oBvV7Mdm6WaobLbQ7gnPQ",  // dSOL
]);

// Zero-latency offline anchors for major Solana & bridged assets (complemented dynamically by Jupiter v2 `verified` + `strict` / `coingecko`)
export const KNOWN_VERIFIED_ECOSYSTEM_MINTS = new Set([
  "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", // JUP
  "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", // BONK
  "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", // RAY
  "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE", // ORCA
  "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL",  // JTO
  "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3", // PYTH
  "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", // WIF
  "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", // SKR
  "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij", // cbBTC (Coinbase Wrapped BTC)
  "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh", // WBTC (Wormhole)
  "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs", // WETH (Wormhole)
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
  "85VBFQZC9TZkfaptBWjvUw7YbZjy52A6mjtPGjstQAmQ", // W (Wormhole)
  "MEFNBXixkEbait3xn9bkm8WsJzXtVsaJEn4c8Sam21u",  // ME (Magic Eden)
]);

export function resolveSolanaAssetArchetype(params: {
  tokenAddress?: string;
  hasCoingeckoId: boolean;
  verifiedRwaIssuer?: string | null;
  jupMeta?: JupiterTokenV2Meta | null;
}): SolanaAssetArchetype {
  const addr = normalizeSolanaMint(params.tokenAddress);
  if (addr === NATIVE_SOL_MINT) return "NATIVE_BASE";
  if (params.verifiedRwaIssuer?.trim()) return "VERIFIED_RWA";

  const jup = params.jupMeta ?? null;
  if (addr && KNOWN_REGULATED_STABLE_MINTS.has(addr)) return "VERIFIED_STABLE";
  if (jup && jup.isStable && (jup.isVerified || params.hasCoingeckoId) && !jup.isSus) {
    return "VERIFIED_STABLE";
  }

  if (addr && KNOWN_VERIFIED_LST_MINTS.has(addr)) return "VERIFIED_LST";
  if (jup && jup.isLst && (jup.isVerified || params.hasCoingeckoId) && !jup.isSus) {
    return "VERIFIED_LST";
  }

  if (addr && KNOWN_VERIFIED_ECOSYSTEM_MINTS.has(addr)) return "VERIFIED_ECOSYSTEM";
  if (
    jup &&
    jup.isVerified &&
    !jup.isSus &&
    (params.hasCoingeckoId || jup.isStrict || (jup.holderCount ?? 0) >= 1_500)
  ) {
    return "VERIFIED_ECOSYSTEM";
  }

  return "UNVERIFIED";
}

export function isCustodialOrProtocolManagedAsset(params: {
  tokenAddress?: string;
  archetype: SolanaAssetArchetype;
  hasCoingeckoId: boolean;
  jupMeta?: JupiterTokenV2Meta | null;
}): boolean {
  if (
    params.archetype === "NATIVE_BASE" ||
    params.archetype === "VERIFIED_RWA" ||
    params.archetype === "VERIFIED_STABLE" ||
    params.archetype === "VERIFIED_LST"
  ) {
    return true;
  }
  if (params.archetype !== "VERIFIED_ECOSYSTEM") return false;
  const addr = params.tokenAddress?.trim() ?? "";
  if (
    addr === "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij" || // cbBTC
    addr === "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh" || // WBTC
    addr === "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs" || // WETH
    addr === "rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof" || // RENDER
    addr === "hntyVP6YFm1Hg25TN9WGLqM12b8TQmcknKrdu1oxWux"    // HNT
  ) {
    return true;
  }
  const jup = params.jupMeta;
  if (!jup || jup.isSus) return false;
  return Boolean(
    jup.isMajor ||
      (jup.isVerified &&
        params.hasCoingeckoId &&
        (jup.holderCount ?? 0) >= 10_000 &&
        (jup.devBalancePct ?? 0) < 5)
  );
}

/**
 * Resolves executable quote-side liquidity:
 * - For verified assets, aggregates across all Solana DEX & stake pools (`Math.max(raw, jupLiquidity)`),
 *   fixing false thin-pool readings when a single AMM pool holds only a slice of liquidity.
 * - For unverified tokens, catches single-sided CLMM paper-reserve spoofing (e.g. a 2-holder fake
 *   `USDGSOL` mint reporting $99.8M on GeckoTerminal while real Jupiter quote-side liquidity is $0.000015).
 */
export function resolveEffectiveLiquidity(params: {
  rawLiquidityUsd: number;
  archetype: SolanaAssetArchetype;
  jupMeta?: JupiterTokenV2Meta | null;
}): { effectiveLiquidityUsd: number; spoofedLiquidity: boolean } {
  const raw = Math.max(0, Number.isFinite(params.rawLiquidityUsd) ? params.rawLiquidityUsd : 0);
  const jupLiq = params.jupMeta?.jupLiquidityUsd ?? null;

  if (params.archetype !== "UNVERIFIED") {
    return {
      effectiveLiquidityUsd: Math.max(raw, jupLiq ?? 0),
      spoofedLiquidity: false,
    };
  }

  if (jupLiq !== null) {
    const holders = params.jupMeta?.holderCount ?? null;
    const hugeDiscrepancy =
      raw >= 25_000 && (jupLiq < 2_500 || (jupLiq < raw * 0.02 && jupLiq < 25_000));
    const tinyHolderPaperPool = holders !== null && holders <= 15 && raw >= 100_000 && jupLiq < 15_000;
    if (hugeDiscrepancy || tinyHolderPaperPool) {
      return {
        effectiveLiquidityUsd: Math.max(0, jupLiq),
        spoofedLiquidity: true,
      };
    }
    if (raw > jupLiq * 10 && jupLiq < 50_000) {
      return {
        effectiveLiquidityUsd: Math.max(0, jupLiq),
        spoofedLiquidity: false,
      };
    }
    return {
      effectiveLiquidityUsd: Math.max(raw, jupLiq),
      spoofedLiquidity: false,
    };
  }

  return { effectiveLiquidityUsd: raw, spoofedLiquidity: false };
}

/**
 * Domain-intelligent Solana liquidity & rug-risk scoring engine combining CoinGecko Pro,
 * GeckoTerminal DEX telemetry, and Jupiter Tokens v2 verification & anti-spoof liquidity.
 */
export function assessPoolRisk(input: RiskInput): RiskAssessment {
  const addr = normalizeSolanaMint(input.tokenAddress);
  const archetype = resolveSolanaAssetArchetype({
    tokenAddress: addr,
    hasCoingeckoId: input.hasCoingeckoId,
    verifiedRwaIssuer: input.verifiedRwaIssuer,
    jupMeta: input.jupMeta,
  });

  const { effectiveLiquidityUsd: liq, spoofedLiquidity } = resolveEffectiveLiquidity({
    rawLiquidityUsd: input.liquidityUsd,
    archetype,
    jupMeta: input.jupMeta,
  });
  const vol = Math.max(0, Number.isFinite(input.volume24hUsd) ? input.volume24hUsd : 0);
  const fdv = Math.max(
    0,
    Number.isFinite(input.fdvUsd) && input.fdvUsd > 0
      ? input.fdvUsd
      : input.jupMeta?.jupMcapUsd ?? 0
  );

  // 1. Native SOL base asset
  if (archetype === "NATIVE_BASE") {
    return {
      riskScore: 0,
      healthScore: 100,
      riskLevel: "LOW",
      archetype,
      effectiveLiquidityUsd: liq,
      spoofedLiquidity: false,
      signals: [
        {
          code: "VERIFIED_CANONICAL",
          label: "Native Solana Settlement Asset",
          severity: "LOW",
          detail: "Deep multi-venue liquidity across Solana DEXs and global markets.",
          penalty: 0,
        },
      ],
    };
  }

  const signals: RiskSignal[] = [];
  let penalty = 0;

  // 2. Verified RWA / Tokenized Stocks (xStocks, Ondo Finance, PreStocks, Backpack)
  if (archetype === "VERIFIED_RWA") {
    const rwaIssuer = input.verifiedRwaIssuer?.trim() || "Verified Issuer";
    signals.push({
      code: "VERIFIED_RWA_ISSUER",
      label: `Verified RWA Issuer (${rwaIssuer})`,
      severity: "LOW",
      detail: `Official CoinGecko-listed Solana tokenized asset issued by ${rwaIssuer}.`,
      penalty: 0,
    });
    if (liq > 0 && liq < 15_000) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "RWA_THIN_DEX_LIQUIDITY",
        label: "Shallow Solana DEX Liquidity",
        severity: "MODERATE",
        detail: `On-chain pool holds $${Math.round(liq).toLocaleString("en-US")}. Use small sizes or check slippage before swapping.`,
        penalty: p,
      });
    } else if (liq > 0 && liq < 75_000) {
      const p = 10;
      penalty += p;
      signals.push({
        code: "RWA_MID_LIQUIDITY",
        label: "Mid-Depth DEX Pool",
        severity: "LOW",
        detail: `On-chain Solana reserves total $${Math.round(liq).toLocaleString("en-US")}.`,
        penalty: p,
      });
    }
    const riskScore = Math.max(0, Math.min(100, Math.round(penalty)));
    return {
      riskScore,
      healthScore: 100 - riskScore,
      riskLevel: classifyRiskLevel(riskScore),
      signals,
      archetype,
      effectiveLiquidityUsd: liq,
      spoofedLiquidity: false,
    };
  }

  // 3. Verified Regulated Stablecoins (USDC, USDT, USDG, PYUSD, EURC, USDS, FDUSD, AUSD, USDY, etc.)
  if (archetype === "VERIFIED_STABLE") {
    const symUpper = (input.symbol ?? input.jupMeta?.symbol ?? "").toUpperCase();
    const isUsdPegged =
      symUpper.includes("USD") && !/EUR|GBP|JPY|AUD|SGD|CAD|CHF|BRL|IDR/.test(symUpper);
    const spot = typeof input.priceUsd === "number" && Number.isFinite(input.priceUsd) ? input.priceUsd : 0;

    if (isUsdPegged && spot > 0) {
      const pegDiff = Math.abs(spot - 1.0);
      if (pegDiff >= 0.08) {
        const p = 58;
        penalty += p;
        signals.push({
          code: "SEVERE_STABLE_DEPEG",
          label: "Severe USD Peg Deviation",
          severity: "HIGH",
          detail: `Trading at $${spot.toFixed(4)} (${(pegDiff * 100).toFixed(1)}% off $1.00 peg).`,
          penalty: p,
        });
      } else if (pegDiff >= 0.03) {
        const p = 28;
        penalty += p;
        signals.push({
          code: "STABLE_DEPEG_WARNING",
          label: "USD Peg Deviation",
          severity: "MODERATE",
          detail: `Trading at $${spot.toFixed(4)} (${(pegDiff * 100).toFixed(1)}% off $1.00 peg).`,
          penalty: p,
        });
      }
    }

    if (liq > 0 && liq < 25_000) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "SHALLOW_STABLE_POOL",
        label: "Shallow On-Chain Stablecoin Pool",
        severity: "MODERATE",
        detail: `Solana DEX liquidity is $${Math.round(liq).toLocaleString("en-US")}; watch price impact on larger swaps.`,
        penalty: p,
      });
    }

    if (signals.length === 0) {
      signals.push({
        code: "VERIFIED_STABLECOIN",
        label: "Verified Regulated Stablecoin",
        severity: "LOW",
        detail:
          liq > 0
            ? `Backed stablecoin with $${Math.round(liq).toLocaleString("en-US")} in active Solana liquidity.`
            : "Verified regulated stablecoin on Solana.",
        penalty: 0,
      });
    }

    const riskScore = Math.max(0, Math.min(100, Math.round(penalty)));
    return {
      riskScore,
      healthScore: 100 - riskScore,
      riskLevel: classifyRiskLevel(riskScore),
      signals,
      archetype,
      effectiveLiquidityUsd: liq,
      spoofedLiquidity: false,
    };
  }

  // 4. Verified Liquid Staking Tokens (mSOL, JitoSOL, JupSOL, bSOL, INF, vSOL, hSOL, dSOL, etc.)
  if (archetype === "VERIFIED_LST") {
    if (liq > 0 && liq < 25_000) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "SHALLOW_LST_POOL",
        label: "Shallow DEX Swap Pool",
        severity: "MODERATE",
        detail: `Direct DEX liquidity is $${Math.round(liq).toLocaleString("en-US")}; larger exits route via stake pool unstaking.`,
        penalty: p,
      });
    }
    if (input.priceChange1h <= -25 || input.priceChange24h <= -45) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "SHARP_DRAWDOWN",
        label: "Sharp Market Drawdown",
        severity: "MODERATE",
        detail: `Sharp decline detected (1h: ${input.priceChange1h.toFixed(1)}%, 24h: ${input.priceChange24h.toFixed(1)}%).`,
        penalty: p,
      });
    }
    if (signals.length === 0) {
      signals.push({
        code: "VERIFIED_LST",
        label: "Verified Solana Liquid Staking Token",
        severity: "LOW",
        detail: "Backed by staked SOL reserves managed through an audited Solana stake pool.",
        penalty: 0,
      });
    }
    const riskScore = Math.max(0, Math.min(100, Math.round(penalty)));
    return {
      riskScore,
      healthScore: 100 - riskScore,
      riskLevel: classifyRiskLevel(riskScore),
      signals,
      archetype,
      effectiveLiquidityUsd: liq,
      spoofedLiquidity: false,
    };
  }

  // 5. Verified Ecosystem / Governance / Bridged / Major Tokens
  // (JUP, RAY, ORCA, KMNO, DRIFT, cbBTC, WBTC, WETH, RENDER, HNT, SKR, BONK, WIF, POPCAT, TRUMP, etc.)
  if (archetype === "VERIFIED_ECOSYSTEM") {
    if (liq > 0 && liq < 10_000) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "THIN_DEX_VENUE",
        label: "Shallow On-Chain DEX Pool",
        severity: "MODERATE",
        detail: `On-chain Solana DEX reserves total $${Math.round(liq).toLocaleString("en-US")}; primary volume trades on exchanges. Check price impact on larger swaps.`,
        penalty: p,
      });
    } else if (liq > 0 && liq < 50_000) {
      const p = 10;
      penalty += p;
      signals.push({
        code: "CONCENTRATED_DEX_VENUE",
        label: "Concentrated DEX Liquidity",
        severity: "LOW",
        detail: `On-chain Solana pools hold $${Math.round(liq).toLocaleString("en-US")} alongside external exchange liquidity.`,
        penalty: p,
      });
    }

    if (input.priceChange1h <= -25 || input.priceChange24h <= -45) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "SHARP_DRAWDOWN",
        label: "Active Drawdown Alert",
        severity: "MODERATE",
        detail: `Sharp decline detected (1h: ${input.priceChange1h.toFixed(1)}%, 24h: ${input.priceChange24h.toFixed(1)}%).`,
        penalty: p,
      });
    } else if (input.priceChange1h <= -12 || input.priceChange24h <= -25) {
      const p = 10;
      penalty += p;
      signals.push({
        code: "ELEVATED_VOLATILITY",
        label: "Elevated Downside Volatility",
        severity: "LOW",
        detail: `Notable pullback (1h: ${input.priceChange1h.toFixed(1)}%, 24h: ${input.priceChange24h.toFixed(1)}%).`,
        penalty: p,
      });
    }

    const totalTx1h = Math.max(0, input.buys1h) + Math.max(0, input.sells1h);
    if (totalTx1h >= 20 && input.sells1h / totalTx1h >= 0.75 && input.priceChange1h <= -6) {
      const p = 10;
      penalty += p;
      signals.push({
        code: "SELL_PRESSURE_SPIKE",
        label: "Elevated 1h Sell Pressure",
        severity: "MODERATE",
        detail: `${Math.round((input.sells1h / totalTx1h) * 100)}% sell share during active 1h pullback.`,
        penalty: p,
      });
    }

    if (signals.length === 0) {
      signals.push({
        code: "VERIFIED_ECOSYSTEM_ASSET",
        label: "Verified Solana Ecosystem Asset",
        severity: "LOW",
        detail:
          liq > 0
            ? `Verified token with $${Math.round(liq).toLocaleString("en-US")} in active Solana liquidity.`
            : "Verified multi-venue Solana ecosystem asset.",
        penalty: 0,
      });
    }

    const riskScore = Math.max(0, Math.min(100, Math.round(penalty)));
    return {
      riskScore,
      healthScore: 100 - riskScore,
      riskLevel: classifyRiskLevel(riskScore),
      signals,
      archetype,
      effectiveLiquidityUsd: liq,
      spoofedLiquidity: false,
    };
  }

  // 6. UNVERIFIED / Long-Tail / New Launchpad / Impersonator Tokens (Strict Rug & Spoof Protection!)
  if (spoofedLiquidity) {
    const p = 58;
    penalty += p;
    signals.push({
      code: "SPOOFED_POOL_LIQUIDITY",
      label: "Spoofed Single-Sided Pool Reserve",
      severity: "CRITICAL",
      detail: `Displayed pool reserve is single-sided paper value; real executable exit liquidity is $${liq.toFixed(2)}.`,
      penalty: p,
    });
  }

  if (input.jupMeta?.isSus) {
    const p = 26;
    penalty += p;
    signals.push({
      code: "SUSPICIOUS_TOKEN_FLAG",
      label: "Flagged Suspicious Mint",
      severity: "HIGH",
      detail: "Flagged by Solana ecosystem token audit heuristics for deceptive or abnormal mint behavior.",
      penalty: p,
    });
  }

  if (input.jupMeta?.holderCount !== null && input.jupMeta?.holderCount !== undefined) {
    if (input.jupMeta.holderCount < 20) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "EXTREMELY_FEW_HOLDERS",
        label: `Only ${input.jupMeta.holderCount} Token Holders`,
        severity: "HIGH",
        detail: `Supply is held by only ${input.jupMeta.holderCount} wallets; extreme rug or impersonation risk.`,
        penalty: p,
      });
    } else if (input.jupMeta.holderCount < 75) {
      const p = 10;
      penalty += p;
      signals.push({
        code: "VERY_LOW_HOLDER_COUNT",
        label: `Low Holder Count (${input.jupMeta.holderCount})`,
        severity: "MODERATE",
        detail: "Thin holder distribution makes price vulnerable to single-wallet exits.",
        penalty: p,
      });
    }
  }

  if ((input.jupMeta?.devMints ?? 0) >= 8) {
    const p = 14;
    penalty += p;
    signals.push({
      code: "SERIAL_TOKEN_DEPLOYER",
      label: "Serial Token Deployer",
      severity: "HIGH",
      detail: `Creator wallet has deployed ${input.jupMeta?.devMints} tokens on Solana.`,
      penalty: p,
    });
  }

  // Liquidity Depth (evaluated on true executable `liq`)
  if (liq < 15_000) {
    const p = 38;
    penalty += p;
    signals.push({
      code: "THIN_LIQUIDITY_CRITICAL",
      label: "Critically Thin Liquidity",
      severity: "CRITICAL",
      detail: `Pool holds only $${Math.round(liq).toLocaleString("en-US")} in executable reserves; small exits cause severe slippage or total drain.`,
      penalty: p,
    });
  } else if (liq < 75_000) {
    const p = 22;
    penalty += p;
    signals.push({
      code: "THIN_LIQUIDITY",
      label: "Shallow Pool Depth",
      severity: "HIGH",
      detail: `Pool liquidity ($${Math.round(liq).toLocaleString("en-US")}) is vulnerable to whale price impact.`,
      penalty: p,
    });
  } else if (liq < 250_000) {
    const p = 10;
    penalty += p;
    signals.push({
      code: "MODERATE_LIQUIDITY",
      label: "Mid-Depth Liquidity",
      severity: "MODERATE",
      detail: `Reserves of $${Math.round(liq).toLocaleString("en-US")} support small mobile orders; watch slippage on larger sizes.`,
      penalty: p,
    });
  }

  // Pool Age
  if (input.poolAgeHours !== null && Number.isFinite(input.poolAgeHours)) {
    if (input.poolAgeHours < 6) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "FRESH_POOL_CRITICAL",
        label: "Newly Deployed Pool (< 6h)",
        severity: "CRITICAL",
        detail: `Pool created ${input.poolAgeHours.toFixed(1)}h ago; unseasoned launches carry peak liquidity-pull risk.`,
        penalty: p,
      });
    } else if (input.poolAgeHours < 48) {
      const p = 14;
      penalty += p;
      signals.push({
        code: "YOUNG_POOL",
        label: "Young Pool (< 48h)",
        severity: "HIGH",
        detail: `Pool is only ${Math.round(input.poolAgeHours)}h old; monitor LP persistence before sizing up.`,
        penalty: p,
      });
    }
  }

  // FDV-to-Liquidity Overhang (only meaningful on unverified pools with < $1M real liquidity)
  if (liq > 0 && fdv > 0 && liq < 1_000_000) {
    const ratio = fdv / liq;
    if (ratio >= 60) {
      const p = 22;
      penalty += p;
      signals.push({
        code: "FDV_OVERHANG_EXTREME",
        label: "Extreme FDV / Liquidity Ratio",
        severity: "CRITICAL",
        detail: `FDV is ${ratio.toFixed(1)}x pool liquidity; minimal sell volume can collapse valuation.`,
        penalty: p,
      });
    } else if (ratio >= 25 && liq < 350_000) {
      const p = 12;
      penalty += p;
      signals.push({
        code: "FDV_OVERHANG",
        label: "Elevated FDV / Liquidity Ratio",
        severity: "MODERATE",
        detail: `FDV is ${ratio.toFixed(1)}x liquidity; exit liquidity is tight relative to headline valuation.`,
        penalty: p,
      });
    }
  }

  // Short-Term Sell Pressure Imbalance (1h order flow)
  const totalTx1h = Math.max(0, input.buys1h) + Math.max(0, input.sells1h);
  if (totalTx1h >= 12) {
    const sellShare = input.sells1h / totalTx1h;
    if (sellShare >= 0.72) {
      const p = 18;
      penalty += p;
      signals.push({
        code: "SELL_PRESSURE_SPIKE",
        label: "Heavy 1h Sell Pressure",
        severity: "HIGH",
        detail: `${Math.round(sellShare * 100)}% of 1h swaps (${input.sells1h} sells vs ${input.buys1h} buys) are exits.`,
        penalty: p,
      });
    } else if (sellShare >= 0.6 && input.priceChange1h < 0) {
      const p = 8;
      penalty += p;
      signals.push({
        code: "SELL_SKEW",
        label: "Net Outflow Bias",
        severity: "MODERATE",
        detail: `${Math.round(sellShare * 100)}% sell share across ${totalTx1h} 1h swaps.`,
        penalty: p,
      });
    }
  }

  // Drawdown / Dump Velocity
  if (input.priceChange1h <= -25 || input.priceChange24h <= -45) {
    const p = 20;
    penalty += p;
    signals.push({
      code: "SHARP_DRAWDOWN",
      label: "Active Drawdown Alert",
      severity: "CRITICAL",
      detail: `Sharp decline detected (1h: ${input.priceChange1h.toFixed(1)}%, 24h: ${input.priceChange24h.toFixed(1)}%).`,
      penalty: p,
    });
  } else if (input.priceChange1h <= -10 || input.priceChange24h <= -20) {
    const p = 10;
    penalty += p;
    signals.push({
      code: "ELEVATED_VOLATILITY",
      label: "Elevated Downside Volatility",
      severity: "MODERATE",
      detail: `Notable pullback (1h: ${input.priceChange1h.toFixed(1)}%, 24h: ${input.priceChange24h.toFixed(1)}%).`,
      penalty: p,
    });
  }

  // Wash / Hyper-Turnover Flag on shallow pools
  if (liq > 0 && liq < 200_000 && vol / liq >= 25) {
    const p = 12;
    penalty += p;
    signals.push({
      code: "HYPER_TURNOVER",
      label: "Abnormal Volume / Liquidity Turnover",
      severity: "HIGH",
      detail: `24h volume is ${(vol / liq).toFixed(1)}x pool reserves, typical of bot churn or fragile momentum.`,
      penalty: p,
    });
  }

  // Unindexed Long-Tail Token
  if (!input.hasCoingeckoId && liq < 500_000) {
    const p = 8;
    penalty += p;
    signals.push({
      code: "UNLISTED_CATALOG",
      label: "Unindexed Long-Tail Token",
      severity: "MODERATE",
      detail: "Token is active on Solana DEX pools but not yet listed in CoinGecko's main catalog.",
      penalty: p,
    });
  }

  const riskScore = Math.max(0, Math.min(100, Math.round(penalty)));
  const healthScore = 100 - riskScore;
  const riskLevel = classifyRiskLevel(riskScore);

  if (signals.length === 0) {
    signals.push({
      code: "HEALTHY_POOL",
      label: "Deep & Balanced Pool",
      severity: "LOW",
      detail: "Strong reserves, healthy order flow, and no active drawdown anomalies detected.",
      penalty: 0,
    });
  }

  return {
    riskScore,
    healthScore,
    riskLevel,
    signals,
    archetype,
    effectiveLiquidityUsd: liq,
    spoofedLiquidity,
  };
}
