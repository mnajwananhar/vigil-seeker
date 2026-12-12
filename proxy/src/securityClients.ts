import type {
  RoundTripSimResult,
  SecurityCheckItem,
  ShieldWarningItem,
  SourceState,
  TokenSecurityInfo,
} from "./types.js";

const UA = "VIGIL-Seeker-Proxy/6.0";
const TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";

export interface RugCheckSummary {
  tokenProgram: string | null;
  score: number | null;
  scoreNormalised: number | null;
  lpLockedPct: number | null;
  risks: Array<{
    name: string;
    description: string;
    level: string;
    value: string;
    score: number;
  }>;
  mintAuthorityRisk: boolean;
  freezeAuthorityRisk: boolean;
  transferFeeRisk: boolean;
}

export interface DexScreenerSnapshot {
  priceUsd: number | null;
  liquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  change5m: number | null;
  change1h: number | null;
  change6h: number | null;
  change24h: number | null;
  buys1h: number;
  sells1h: number;
  buys24h: number;
  sells24h: number;
  pairAgeHours: number | null;
  imageUrl: string | null;
  dexId: string | null;
}

export interface FetchOutcome<T> {
  status: SourceState;
  data: T | null;
}

function classifyError(err: unknown): SourceState {
  if (err instanceof Error && (err.name === "TimeoutError" || err.name === "AbortError")) {
    return "timeout";
  }
  return "unavailable";
}

function toNum(v: unknown, fallback = 0): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

/**
 * ALWAYS use /report/summary (never full /report which can take 60s+ on multi-pool bluechips!).
 */
export async function fetchRugCheckSummary(mint: string): Promise<FetchOutcome<RugCheckSummary>> {
  try {
    const res = await fetch(
      `https://api.rugcheck.xyz/v1/tokens/${encodeURIComponent(mint)}/report/summary`,
      {
        headers: { Accept: "application/json", "User-Agent": UA },
        signal: AbortSignal.timeout(4_500),
      }
    );
    if (!res.ok) {
      return { status: "unavailable", data: null };
    }
    const json = (await res.json()) as Record<string, any>;
    const rawRisks: Array<Record<string, any>> = Array.isArray(json.risks) ? json.risks : [];
    const risks = rawRisks.map((r) => ({
      name: String(r.name ?? ""),
      description: String(r.description ?? ""),
      level: String(r.level ?? "info").toLowerCase(),
      value: String(r.value ?? ""),
      score: toNum(r.score),
    }));
    const joined = risks.map((r) => `${r.name} ${r.description}`.toLowerCase()).join(" | ");
    const lpLockedPct =
      typeof json.lpLockedPct === "number" && Number.isFinite(json.lpLockedPct)
        ? json.lpLockedPct
        : null;

    return {
      status: "ok",
      data: {
        tokenProgram: typeof json.tokenProgram === "string" ? json.tokenProgram : null,
        score: typeof json.score === "number" ? json.score : null,
        scoreNormalised:
          typeof json.score_normalised === "number" ? json.score_normalised : null,
        lpLockedPct,
        risks,
        mintAuthorityRisk: joined.includes("mint authority"),
        freezeAuthorityRisk: joined.includes("freeze authority"),
        transferFeeRisk: joined.includes("transfer fee") || joined.includes("mutable transfer"),
      },
    };
  } catch (err) {
    return { status: classifyError(err), data: null };
  }
}

/**
 * Batch Jupiter Ultra Shield warnings (1 HTTP call for 1..30 mints, ~120ms).
 */
export async function fetchJupiterShield(
  mints: string[]
): Promise<FetchOutcome<Map<string, ShieldWarningItem[]>>> {
  const clean = mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)).slice(0, 30);
  if (clean.length === 0) {
    return { status: "ok", data: new Map() };
  }
  try {
    const res = await fetch(
      `https://lite-api.jup.ag/ultra/v1/shield?mints=${encodeURIComponent(clean.join(","))}`,
      {
        headers: { Accept: "application/json", "User-Agent": UA },
        signal: AbortSignal.timeout(4_500),
      }
    );
    if (!res.ok) {
      return { status: "unavailable", data: null };
    }
    const json = (await res.json()) as {
      warnings?: Record<string, Array<{ type?: string; message?: string; severity?: string }>>;
    };
    const out = new Map<string, ShieldWarningItem[]>();
    const warningsObj = json.warnings ?? {};
    for (const mint of clean) {
      const list = Array.isArray(warningsObj[mint]) ? warningsObj[mint] : [];
      out.set(
        mint,
        list.map((w) => {
          const sevRaw = String(w.severity ?? "warning").toLowerCase();
          const severity: "info" | "warning" | "critical" =
            sevRaw === "critical" || sevRaw === "danger"
              ? "critical"
              : sevRaw === "info"
                ? "info"
                : "warning";
          return {
            type: String(w.type ?? "WARNING"),
            message: String(w.message ?? w.type ?? "Token caution flagged by Jupiter Shield"),
            severity,
          };
        })
      );
    }
    return { status: "ok", data: out };
  } catch (err) {
    return { status: classifyError(err), data: null };
  }
}

/**
 * Sub-second Jupiter Price v3 batch lookup (~125ms).
 */
export async function fetchJupiterPricesV3(
  mints: string[]
): Promise<Map<string, { priceUsd: number; change24h: number | null }>> {
  const result = new Map<string, { priceUsd: number; change24h: number | null }>();
  const clean = mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)).slice(0, 50);
  if (clean.length === 0) return result;
  try {
    const res = await fetch(
      `https://lite-api.jup.ag/price/v3?ids=${encodeURIComponent(clean.join(","))}`,
      {
        headers: { Accept: "application/json", "User-Agent": UA },
        signal: AbortSignal.timeout(4_000),
      }
    );
    if (!res.ok) return result;
    const json = (await res.json()) as Record<
      string,
      { usdPrice?: number; priceChange24h?: number }
    >;
    for (const mint of clean) {
      const row = json[mint];
      const p = Number(row?.usdPrice);
      if (Number.isFinite(p) && p > 0) {
        const ch = Number(row?.priceChange24h);
        result.set(mint, {
          priceUsd: p,
          change24h: Number.isFinite(ch) ? ch : null,
        });
      }
    }
  } catch {
    // Caller falls back cleanly to CoinGecko Pro onchain simple price
  }
  return result;
}

/**
 * DexScreener cross-check snapshot for liquidity, multi-interval momentum (5m/1h/6h/24h),
 * buys/sells, and pair creation age.
 */
export async function fetchDexScreenerToken(
  mint: string
): Promise<FetchOutcome<DexScreenerSnapshot>> {
  try {
    const res = await fetch(
      `https://api.dexscreener.com/tokens/v1/solana/${encodeURIComponent(mint)}`,
      {
        headers: { Accept: "application/json", "User-Agent": UA },
        signal: AbortSignal.timeout(4_500),
      }
    );
    if (!res.ok) {
      return { status: "unavailable", data: null };
    }
    const pairs = (await res.json()) as Array<Record<string, any>>;
    if (!Array.isArray(pairs) || pairs.length === 0) {
      return { status: "ok", data: null };
    }
    // Sort by USD liquidity descending to get primary active pair
    const sorted = pairs
      .slice()
      .sort((a, b) => toNum(b?.liquidity?.usd) - toNum(a?.liquidity?.usd));
    const top = sorted[0];
    const totalLiq = sorted.slice(0, 5).reduce((acc, p) => acc + toNum(p?.liquidity?.usd), 0);
    const createdMs = toNum(top?.pairCreatedAt, 0);
    const pairAgeHours = createdMs > 0 ? Math.max(0, (Date.now() - createdMs) / 3_600_000) : null;
    const pUsd = Number(top?.priceUsd);

    const optNum = (v: unknown): number | null => {
      const n = Number(v);
      return v !== null && v !== undefined && Number.isFinite(n) ? n : null;
    };

    return {
      status: "ok",
      data: {
        priceUsd: Number.isFinite(pUsd) && pUsd > 0 ? pUsd : null,
        liquidityUsd: totalLiq,
        volume24hUsd: toNum(top?.volume?.h24),
        fdvUsd: toNum(top?.fdv ?? top?.marketCap),
        change5m: optNum(top?.priceChange?.m5),
        change1h: optNum(top?.priceChange?.h1),
        change6h: optNum(top?.priceChange?.h6),
        change24h: optNum(top?.priceChange?.h24),
        buys1h: toNum(top?.txns?.h1?.buys),
        sells1h: toNum(top?.txns?.h1?.sells),
        buys24h: toNum(top?.txns?.h24?.buys),
        sells24h: toNum(top?.txns?.h24?.sells),
        pairAgeHours,
        imageUrl: typeof top?.info?.imageUrl === "string" ? top.info.imageUrl : null,
        dexId: typeof top?.dexId === "string" ? top.dexId : null,
      },
    };
  } catch (err) {
    return { status: classifyError(err), data: null };
  }
}

export interface SecurityFusionInput {
  mint: string;
  symbol: string;
  liquidityUsd: number;
  poolAgeHours: number | null;
  buys1h: number;
  sells1h: number;
  cgSecurity: TokenSecurityInfo | null;
  rugcheck: RugCheckSummary | null;
  shieldWarnings: ShieldWarningItem[] | null;
  roundTrip: RoundTripSimResult | null;
  isCanonical: boolean;
  rwaIssuerName?: string | null;
}

/**
 * Produces transparent, plain-English, source-attributed security checks combining
 * CoinGecko Pro + RugCheck.xyz + Jupiter Shield + Jupiter Round-Trip Exit Sim.
 */
export function buildTransparentSecurityChecks(input: SecurityFusionInput): {
  checks: SecurityCheckItem[];
  extraPenalty: number;
} {
  const checks: SecurityCheckItem[] = [];
  let extraPenalty = 0;
  const shield = input.shieldWarnings ?? [];
  const shieldTypes = new Set(shield.map((w) => w.type.toUpperCase()));
  const rwaIssuer = input.rwaIssuerName?.trim() || null;

  // 1. Mint Authority (regulated RWA issuers & canonical assets are expected to manage minting)
  const rcMintSafe = input.rugcheck !== null && !input.rugcheck.mintAuthorityRisk;
  const shieldMintSafe = input.shieldWarnings !== null && !shieldTypes.has("HAS_MINT_AUTHORITY");
  const cgOnlyBurnFalsePositive =
    input.cgSecurity?.mintAuthority === "yes" && rcMintSafe && shieldMintSafe;

  const hasMintAuth =
    Boolean(input.rugcheck?.mintAuthorityRisk) ||
    shieldTypes.has("HAS_MINT_AUTHORITY") ||
    (input.cgSecurity?.mintAuthority === "yes" && !cgOnlyBurnFalsePositive);
  const mintRevoked =
    input.isCanonical ||
    input.cgSecurity?.mintAuthority === "no" ||
    rcMintSafe;

  if (rwaIssuer) {
    checks.push({
      id: "mint_authority",
      title: `Regulated issuer (${rwaIssuer})`,
      status: "PASS",
      detail: `Verified Solana RWA issued by ${rwaIssuer}. Minting backs tokenized shares 1:1 with underlying equity.`,
      source: "CoinGecko RWA Registry",
    });
  } else if (hasMintAuth && !input.isCanonical) {
    const mintSources = [
      input.rugcheck?.mintAuthorityRisk ? "RugCheck" : null,
      shieldTypes.has("HAS_MINT_AUTHORITY") ? "Jupiter Shield" : null,
      input.cgSecurity?.mintAuthority === "yes" ? "CoinGecko" : null,
    ].filter(Boolean);
    checks.push({
      id: "mint_authority",
      title: "Mint authority active",
      status: "FAIL",
      detail: "Creator can mint new tokens and dilute existing holders.",
      source: mintSources.join(" + ") || "CoinGecko",
    });
    extraPenalty += 22;
  } else if (mintRevoked) {
    checks.push({
      id: "mint_authority",
      title: "Supply is locked",
      status: "PASS",
      detail: "Mint authority is disabled. Creator cannot print extra coins.",
      source: input.rugcheck ? "RugCheck + CoinGecko" : "CoinGecko",
    });
  } else {
    checks.push({
      id: "mint_authority",
      title: "Mint authority unverified",
      status: "UNKNOWN",
      detail: "On-chain authority status could not be confirmed right now.",
      source: "CoinGecko",
    });
  }

  // 2. Freeze Authority
  const rcFreezeSafe = input.rugcheck !== null && !input.rugcheck.freezeAuthorityRisk;
  const shieldFreezeSafe = input.shieldWarnings !== null && !shieldTypes.has("HAS_FREEZE_AUTHORITY");
  const cgOnlyFreezeFalsePositive =
    input.cgSecurity?.freezeAuthority === "yes" && rcFreezeSafe && shieldFreezeSafe;

  const hasFreezeAuth =
    Boolean(input.rugcheck?.freezeAuthorityRisk) ||
    shieldTypes.has("HAS_FREEZE_AUTHORITY") ||
    (input.cgSecurity?.freezeAuthority === "yes" && !cgOnlyFreezeFalsePositive);
  const freezeRevoked =
    input.isCanonical ||
    input.cgSecurity?.freezeAuthority === "no" ||
    rcFreezeSafe;

  if (rwaIssuer) {
    checks.push({
      id: "freeze_authority",
      title: "Regulated compliance controls",
      status: "PASS",
      detail: `${rwaIssuer} maintains standard issuer custody controls required for tokenized stocks.`,
      source: "CoinGecko RWA Registry",
    });
  } else if (hasFreezeAuth && !input.isCanonical) {
    const freezeSources = [
      input.rugcheck?.freezeAuthorityRisk ? "RugCheck" : null,
      shieldTypes.has("HAS_FREEZE_AUTHORITY") ? "Jupiter Shield" : null,
      input.cgSecurity?.freezeAuthority === "yes" ? "CoinGecko" : null,
    ].filter(Boolean);
    checks.push({
      id: "freeze_authority",
      title: "Freeze authority active",
      status: "FAIL",
      detail: "Creator can freeze wallet token accounts and block selling.",
      source: freezeSources.join(" + ") || "CoinGecko",
    });
    extraPenalty += 20;
  } else if (freezeRevoked) {
    checks.push({
      id: "freeze_authority",
      title: "Transfers cannot be frozen",
      status: "PASS",
      detail: "Freeze authority is disabled on this token mint.",
      source: input.rugcheck ? "RugCheck + CoinGecko" : "CoinGecko",
    });
  } else {
    checks.push({
      id: "freeze_authority",
      title: "Freeze status unverified",
      status: "UNKNOWN",
      detail: "Unable to confirm freeze authority state from upstream.",
      source: "CoinGecko",
    });
  }

  // 3. Round-Trip Exit & Honeypot Check
  if (input.roundTrip) {
    if (input.roundTrip.honeypotSuspected || !input.roundTrip.canSell) {
      checks.push({
        id: "roundtrip_exit",
        title: "Honeypot or blocked exit",
        status: "FAIL",
        detail: input.roundTrip.summary,
        source: "Jupiter Live Sim",
      });
      extraPenalty += 40;
    } else if (
      input.roundTrip.roundTripLossPct !== null &&
      input.roundTrip.roundTripLossPct >= 15
    ) {
      checks.push({
        id: "roundtrip_exit",
        title: `High exit cost (${input.roundTrip.roundTripLossPct.toFixed(1)}%)`,
        status: "FAIL",
        detail: input.roundTrip.summary,
        source: "Jupiter Live Sim",
      });
      extraPenalty += 24;
    } else if (
      input.roundTrip.roundTripLossPct !== null &&
      input.roundTrip.roundTripLossPct >= 5
    ) {
      checks.push({
        id: "roundtrip_exit",
        title: `Elevated swap cost (${input.roundTrip.roundTripLossPct.toFixed(1)}%)`,
        status: "WARN",
        detail: input.roundTrip.summary,
        source: "Jupiter Live Sim",
      });
      extraPenalty += 8;
    } else {
      checks.push({
        id: "roundtrip_exit",
        title: "Buy and sell route verified",
        status: "PASS",
        detail: input.roundTrip.summary,
        source: "Jupiter Live Sim",
      });
    }
  }

  // 4. Liquidity Depth & LP Lock
  const lpPct = input.rugcheck?.lpLockedPct ?? null;
  if (input.liquidityUsd >= 250_000 || input.isCanonical) {
    const lpNote =
      lpPct !== null && lpPct >= 10
        ? ` (${Math.min(100, Math.round(lpPct))}% LP locked/burned)`
        : "";
    checks.push({
      id: "liquidity",
      title: "Deep pool liquidity",
      status: "PASS",
      detail: `Active Solana reserves total $${Math.round(input.liquidityUsd).toLocaleString("en-US")}${lpNote}.`,
      source: lpPct !== null && lpPct >= 10 ? "CoinGecko + RugCheck" : "CoinGecko",
    });
  } else if (input.liquidityUsd >= 50_000) {
    checks.push({
      id: "liquidity",
      title: "Mid-depth liquidity",
      status: "WARN",
      detail: `$${Math.round(input.liquidityUsd).toLocaleString("en-US")} in pools. Larger exits can move price sharply.`,
      source: "CoinGecko + DexScreener",
    });
  } else {
    checks.push({
      id: "liquidity",
      title: "Thin liquidity pool",
      status: "FAIL",
      detail: `Only $${Math.round(input.liquidityUsd).toLocaleString("en-US")} available. High rug or slippage risk.`,
      source: "CoinGecko + DexScreener",
    });
  }

  // 5. Top-10 Holder Concentration
  const top10 = input.cgSecurity?.top10HolderPct ?? null;
  if (top10 !== null && Number.isFinite(top10)) {
    if (input.isCanonical || rwaIssuer) {
      checks.push({
        id: "holders",
        title: `Top 10 wallets hold ${top10.toFixed(1)}%`,
        status: "PASS",
        detail: rwaIssuer
          ? `Includes ${rwaIssuer} custody reserves, authorized market makers, and Solana DEX pools.`
          : "Includes major exchange custody, protocol vaults, and liquidity pools.",
        source: "CoinGecko On-Chain",
      });
    } else if (top10 >= 50) {
      checks.push({
        id: "holders",
        title: `Top 10 wallets hold ${top10.toFixed(1)}%`,
        status: "WARN",
        detail: "Concentrated supply. Check the Holders tab to see if vaults or exchanges hold it.",
        source: "CoinGecko On-Chain",
      });
      extraPenalty += 10;
    } else if (top10 >= 30) {
      checks.push({
        id: "holders",
        title: `Top 10 wallets hold ${top10.toFixed(1)}%`,
        status: "WARN",
        detail: "Moderate holder concentration across top addresses.",
        source: "CoinGecko On-Chain",
      });
    } else {
      checks.push({
        id: "holders",
        title: `Well-distributed supply (${top10.toFixed(1)}% top 10)`,
        status: "PASS",
        detail: "No single cluster dominates circulating supply.",
        source: "CoinGecko On-Chain",
      });
    }
  }

  // 6. Token Program / Transfer Tax & Jupiter Shield
  const isToken2022 = input.rugcheck?.tokenProgram === TOKEN_2022_PROGRAM;
  const criticalShield = shield.filter((w) => w.severity === "critical");
  if (rwaIssuer) {
    checks.push({
      id: "token_extensions",
      title: "Verified Token-2022 RWA standard",
      status: "PASS",
      detail: `${rwaIssuer} uses regulated Solana token extensions for share custody and settlement.`,
      source: "CoinGecko RWA Registry",
    });
  } else if (criticalShield.length > 0) {
    checks.push({
      id: "jupiter_shield",
      title: "Jupiter Shield danger flag",
      status: "FAIL",
      detail: criticalShield.map((w) => w.message).slice(0, 2).join(" "),
      source: "Jupiter Shield",
    });
    extraPenalty += 25;
  } else if (input.rugcheck?.transferFeeRisk || shieldTypes.has("HAS_PERMANENT_DELEGATE")) {
    checks.push({
      id: "token_extensions",
      title: "Token-2022 fee or delegate extension",
      status: "WARN",
      detail: "Token uses Token-2022 extensions that can charge transfer fees or alter permissions.",
      source: "RugCheck + Jupiter Shield",
    });
    extraPenalty += 12;
  } else if (isToken2022) {
    checks.push({
      id: "token_extensions",
      title: "Token-2022 standard",
      status: "PASS",
      detail: "No harmful transfer-fee or permanent-delegate warning detected.",
      source: "RugCheck",
    });
  } else if (input.shieldWarnings !== null && shield.length === 0) {
    checks.push({
      id: "jupiter_shield",
      title: "No Jupiter Shield warnings",
      status: "PASS",
      detail: "Token passed Jupiter Shield routing and verification checks.",
      source: "Jupiter Shield",
    });
  }

  return { checks, extraPenalty };
}
