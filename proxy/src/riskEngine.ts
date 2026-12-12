import type { RiskLevel, RiskSignal } from "./types.js";

export interface RiskInput {
  tokenAddress?: string;
  symbol?: string;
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
}

export interface RiskAssessment {
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  signals: RiskSignal[];
}

export function classifyRiskLevel(riskScore: number): RiskLevel {
  if (riskScore >= 70) return "CRITICAL";
  if (riskScore >= 45) return "HIGH";
  if (riskScore >= 22) return "MODERATE";
  return "LOW";
}

const CANONICAL_STABLES_AND_LST = new Set([
  "So11111111111111111111111111111111111111112", // SOL
  "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
  "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
  "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",  // mSOL
  "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
]);

const CANONICAL_BLUECHIPS = new Set([
  "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", // JUP
  "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", // BONK
  "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", // RAY
  "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL",  // JTO
  "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3", // PYTH
  "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", // WIF
]);

/**
 * Deterministic, transparent on-chain liquidity & rug-risk scoring engine driven
 * exclusively by live CoinGecko & GeckoTerminal Solana pool telemetry.
 */
export function assessPoolRisk(input: RiskInput): RiskAssessment {
  const addr = input.tokenAddress?.trim() ?? "";
  if (addr && CANONICAL_STABLES_AND_LST.has(addr)) {
    return {
      riskScore: 0,
      healthScore: 100,
      riskLevel: "LOW",
      signals: [
        {
          code: "VERIFIED_CANONICAL",
          label: "Verified Canonical Solana Asset",
          severity: "LOW",
          detail: "Deep multi-venue liquidity across Solana DEXs and CoinGecko global markets.",
          penalty: 0,
        },
      ],
    };
  }
  const isBlueChip = Boolean(addr && CANONICAL_BLUECHIPS.has(addr));
  const rwaIssuer = input.verifiedRwaIssuer?.trim() || null;

  const signals: RiskSignal[] = [];
  let penalty = 0;

  const liq = Math.max(0, Number.isFinite(input.liquidityUsd) ? input.liquidityUsd : 0);
  const vol = Math.max(0, Number.isFinite(input.volume24hUsd) ? input.volume24hUsd : 0);
  const fdv = Math.max(0, Number.isFinite(input.fdvUsd) ? input.fdvUsd : 0);

  if (rwaIssuer) {
    signals.push({
      code: "VERIFIED_RWA_ISSUER",
      label: `Verified RWA Issuer (${rwaIssuer})`,
      severity: "LOW",
      detail: `Official CoinGecko-listed Solana tokenized asset issued by ${rwaIssuer}.`,
      penalty: 0,
    });
    if (liq < 15_000) {
      const p = 24;
      penalty += p;
      signals.push({
        code: "RWA_THIN_DEX_LIQUIDITY",
        label: "Shallow Solana DEX Liquidity",
        severity: "MODERATE",
        detail: `On-chain pool holds $${Math.round(liq).toLocaleString("en-US")}. Use small sizes or check slippage before swapping.`,
        penalty: p,
      });
    } else if (liq < 75_000) {
      const p = 12;
      penalty += p;
      signals.push({
        code: "RWA_MID_LIQUIDITY",
        label: "Mid-Depth DEX Pool",
        severity: "MODERATE",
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
    };
  }

  // 1. Liquidity Depth
  if (liq < 15_000) {
    const p = 38;
    penalty += p;
    signals.push({
      code: "THIN_LIQUIDITY_CRITICAL",
      label: "Critically Thin Liquidity",
      severity: "CRITICAL",
      detail: `Pool holds only $${Math.round(liq).toLocaleString("en-US")} in reserves; small exits cause severe slippage or total drain.`,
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

  // 2. Pool Age (Fresh pools carry highest rug incidence on Solana)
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

  // 3. FDV-to-Liquidity Overhang (skip harsh rug alarm for verified multi-venue CoinGecko blue chips)
  if (liq > 0 && fdv > 0) {
    const ratio = fdv / liq;
    if (isBlueChip && input.hasCoingeckoId && liq >= 500_000) {
      if (ratio >= 60) {
        const p = 8;
        penalty += p;
        signals.push({
          code: "MULTI_VENUE_LIQUIDITY",
          label: "Distributed Multi-Venue Liquidity",
          severity: "LOW",
          detail: `Single DEX pool holds $${Math.round(liq).toLocaleString("en-US")}; majority of liquidity trades across CEXs and additional Solana pools.`,
          penalty: p,
        });
      }
    } else if (ratio >= 60) {
      const p = 22;
      penalty += p;
      signals.push({
        code: "FDV_OVERHANG_EXTREME",
        label: "Extreme FDV / Liquidity Ratio",
        severity: "CRITICAL",
        detail: `FDV is ${ratio.toFixed(1)}x pool liquidity; minimal sell volume can collapse valuation.`,
        penalty: p,
      });
    } else if (ratio >= 20) {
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

  // 4. Short-Term Sell Pressure Imbalance (1h order flow)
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
    } else if (sellShare >= 0.6) {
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

  // 5. Drawdown / Dump Velocity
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

  // 6. Wash / Hyper-Turnover Flag on shallow pools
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

  // 7. Unindexed Long-Tail Token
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
  };
}
