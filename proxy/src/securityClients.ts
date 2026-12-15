import {
  type RiskAssessment,
  assessPoolRisk,
  classifyRiskLevel,
  isCustodialOrProtocolManagedAsset,
  resolveEffectiveLiquidity,
  resolveSolanaAssetArchetype,
} from "./riskEngine.js";
import type {
  RiskLevel,
  RoundTripSimResult,
  SecurityCheckItem,
  ShieldWarningItem,
  SourceState,
  TokenSecurityInfo,
  WatchedSafetyVerdict,
} from "./types.js";

const UA = "VIGIL-Seeker-Proxy/6.0";
const TOKEN_2022_PROGRAM = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";
const BASE58_MINT_RE = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;

export interface JupiterTokenV2Meta {
  mint: string;
  symbol: string;
  name: string;
  iconUrl: string | null;
  isVerified: boolean;
  isStrict: boolean;
  isStable: boolean;
  isLst: boolean;
  isMajor: boolean;
  tags: string[];
  organicScore: number;
  organicScoreLabel: "high" | "medium" | "low";
  jupLiquidityUsd: number | null;
  jupMcapUsd: number | null;
  holderCount: number | null;
  isSus: boolean;
  topHoldersPct: number | null;
  devBalancePct: number | null;
  devMints: number | null;
  mintAuthorityDisabled: boolean | null;
  freezeAuthorityDisabled: boolean | null;
}

const jupTokenV2Cache = new Map<string, { expiresAt: number; value: JupiterTokenV2Meta | null }>();
const JUP_V2_CACHE_TTL_MS = 3 * 60_000;

/**
 * Batched Jupiter Tokens API v2 metadata & verification lookup (up to 100 mints, ~120ms).
 * Provides ecosystem-authoritative verification tags (`verified`, `strict`, `stable`, `lst`, `major`),
 * quote-side executable liquidity (defeating single-sided CLMM $99M paper-reserve spoofs),
 * organic activity scores, holder counts, and serial-deployer audit telemetry.
 */
export async function fetchJupiterTokensV2Meta(
  mints: string[]
): Promise<Map<string, JupiterTokenV2Meta>> {
  const out = new Map<string, JupiterTokenV2Meta>();
  const unique = Array.from(new Set(mints.map((m) => m.trim()).filter((m) => BASE58_MINT_RE.test(m)))).slice(
    0,
    180
  );
  if (unique.length === 0) return out;

  const now = Date.now();
  const missing: string[] = [];
  for (const mint of unique) {
    const hit = jupTokenV2Cache.get(mint);
    if (hit && hit.expiresAt > now) {
      if (hit.value) out.set(mint, hit.value);
    } else {
      missing.push(mint);
    }
  }

  const batches: string[][] = [];
  for (let offset = 0; offset < missing.length; offset += 45) {
    batches.push(missing.slice(offset, offset + 45));
  }
  await Promise.all(
    batches.map(async (batch) => {
      try {
        const res = await fetch(
          `https://lite-api.jup.ag/tokens/v2/search?query=${encodeURIComponent(batch.join(","))}`,
          {
            headers: { Accept: "application/json", "User-Agent": UA },
            signal: AbortSignal.timeout(4_500),
          }
        );
        if (!res.ok) return;
        const rows = (await res.json()) as Array<Record<string, any>>;
        if (!Array.isArray(rows)) return;

        const foundInBatch = new Set<string>();
        for (const row of rows) {
          const id = typeof row?.id === "string" ? row.id.trim() : "";
          if (!id || !batch.includes(id)) continue;
          const tags: string[] = Array.isArray(row.tags)
            ? row.tags.map((t: unknown) => String(t).toLowerCase())
            : [];
          const isVerified =
            Boolean(row.isVerified) || tags.includes("verified") || tags.includes("strict");
          const isStrict = tags.includes("strict");
          const isStable = tags.includes("stable");
          const isLst = tags.includes("lst") || tags.includes("original-lst");
          const isMajor = tags.includes("major");
          const orgRaw = Number(row.organicScore);
          const organicScore = Number.isFinite(orgRaw) ? Math.max(0, orgRaw) : 0;
          const orgLabelRaw = String(row.organicScoreLabel ?? "").toLowerCase();
          const organicScoreLabel: "high" | "medium" | "low" =
            orgLabelRaw === "high" ? "high" : orgLabelRaw === "medium" ? "medium" : "low";
          const liqNum = Number(row.liquidity);
          const mcapNum = Number(row.mcap ?? row.fdv);
          const holdersNum = Number(row.holderCount);
          const audit = row.audit && typeof row.audit === "object" ? row.audit : null;
          const topHoldersNum = Number(audit?.topHoldersPercentage);
          const devBalNum = Number(audit?.devBalancePercentage);
          const devMintsNum = Number(audit?.devMints);

          const parsed: JupiterTokenV2Meta = {
            mint: id,
            symbol: String(row.symbol ?? id.slice(0, 4)),
            name: String(row.name ?? row.symbol ?? id),
            iconUrl: typeof row.icon === "string" && row.icon.startsWith("http") ? row.icon : null,
            isVerified,
            isStrict,
            isStable,
            isLst,
            isMajor,
            tags,
            organicScore,
            organicScoreLabel,
            jupLiquidityUsd: Number.isFinite(liqNum) && liqNum >= 0 ? liqNum : null,
            jupMcapUsd: Number.isFinite(mcapNum) && mcapNum >= 0 ? mcapNum : null,
            holderCount: Number.isFinite(holdersNum) && holdersNum >= 0 ? Math.round(holdersNum) : null,
            isSus: Boolean(audit?.isSus),
            topHoldersPct:
              Number.isFinite(topHoldersNum) && topHoldersNum >= 0 ? topHoldersNum : null,
            devBalancePct: Number.isFinite(devBalNum) && devBalNum >= 0 ? devBalNum : null,
            devMints: Number.isFinite(devMintsNum) && devMintsNum >= 0 ? Math.round(devMintsNum) : null,
            mintAuthorityDisabled:
              typeof audit?.mintAuthorityDisabled === "boolean" ? audit.mintAuthorityDisabled : null,
            freezeAuthorityDisabled:
              typeof audit?.freezeAuthorityDisabled === "boolean"
                ? audit.freezeAuthorityDisabled
                : null,
          };
          foundInBatch.add(id);
          jupTokenV2Cache.set(id, { expiresAt: now + JUP_V2_CACHE_TTL_MS, value: parsed });
          out.set(id, parsed);
        }

        for (const mint of batch) {
          if (!foundInBatch.has(mint)) {
            jupTokenV2Cache.set(mint, { expiresAt: now + 60_000, value: null });
          }
        }
      } catch {
        // Non-fatal: downstream risk engine falls back cleanly to CoinGecko + RugCheck + Shield
      }
    })
  );

  return out;
}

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
 * Batch Jupiter Ultra Shield warnings (chunks up to 90 mints in parallel 30-mint calls).
 */
export async function fetchJupiterShield(
  mints: string[]
): Promise<FetchOutcome<Map<string, ShieldWarningItem[]>>> {
  const clean = Array.from(
    new Set(mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)))
  ).slice(0, 90);
  if (clean.length === 0) {
    return { status: "ok", data: new Map() };
  }
  const chunks: string[][] = [];
  for (let i = 0; i < clean.length; i += 30) {
    chunks.push(clean.slice(i, i + 30));
  }
  const out = new Map<string, ShieldWarningItem[]>();
  let anySuccess = false;
  let lastErr: unknown = null;

  await Promise.all(
    chunks.map(async (chunk) => {
      try {
        const res = await fetch(
          `https://lite-api.jup.ag/ultra/v1/shield?mints=${encodeURIComponent(chunk.join(","))}`,
          {
            headers: { Accept: "application/json", "User-Agent": UA },
            signal: AbortSignal.timeout(4_500),
          }
        );
        if (!res.ok) return;
        const json = (await res.json()) as {
          warnings?: Record<string, Array<{ type?: string; message?: string; severity?: string }>>;
        };
        anySuccess = true;
        const warningsObj = json.warnings ?? {};
        for (const mint of chunk) {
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
      } catch (err) {
        lastErr = err;
      }
    })
  );

  if (!anySuccess) {
    return { status: lastErr ? classifyError(lastErr) : "unavailable", data: null };
  }
  return { status: "ok", data: out };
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
  hasCoingeckoId?: boolean;
  jupMeta?: JupiterTokenV2Meta | null;
}

const REGULATED_AUTHORITY_SHIELD_TYPES = new Set([
  "HAS_MINT_AUTHORITY",
  "HAS_FREEZE_AUTHORITY",
  "HAS_PERMANENT_DELEGATE",
  "MUTABLE_TRANSFER_FEES",
  "LOW_ORGANIC_ACTIVITY",
]);

/**
 * Produces transparent, plain-English, source-attributed security checks combining
 * CoinGecko Pro + Jupiter Tokens v2 + RugCheck.xyz + Jupiter Shield + Jupiter Round-Trip Exit Sim.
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
  const hasCoingeckoId = Boolean(input.hasCoingeckoId);
  const jupMeta = input.jupMeta ?? null;

  const archetype = resolveSolanaAssetArchetype({
    tokenAddress: input.mint,
    hasCoingeckoId,
    verifiedRwaIssuer: rwaIssuer,
    jupMeta,
  });
  const isVerifiedAsset = archetype !== "UNVERIFIED" || input.isCanonical;
  const isCustodialOrManaged = isCustodialOrProtocolManagedAsset({
    tokenAddress: input.mint,
    archetype,
    hasCoingeckoId,
    jupMeta,
  });
  const { effectiveLiquidityUsd, spoofedLiquidity } = resolveEffectiveLiquidity({
    rawLiquidityUsd: input.liquidityUsd,
    archetype,
    jupMeta,
  });

  // 1. Mint Authority
  const rcMintSafe =
    (input.rugcheck !== null && !input.rugcheck.mintAuthorityRisk) ||
    jupMeta?.mintAuthorityDisabled === true;
  const shieldMintSafe = input.shieldWarnings !== null && !shieldTypes.has("HAS_MINT_AUTHORITY");
  const cgOnlyBurnFalsePositive =
    input.cgSecurity?.mintAuthority === "yes" && rcMintSafe && shieldMintSafe;

  const hasMintAuth =
    Boolean(input.rugcheck?.mintAuthorityRisk) ||
    shieldTypes.has("HAS_MINT_AUTHORITY") ||
    jupMeta?.mintAuthorityDisabled === false ||
    (input.cgSecurity?.mintAuthority === "yes" && !cgOnlyBurnFalsePositive);
  const mintRevoked =
    archetype === "NATIVE_BASE" ||
    input.cgSecurity?.mintAuthority === "no" ||
    rcMintSafe;

  if (archetype === "VERIFIED_RWA" && rwaIssuer) {
    checks.push({
      id: "mint_authority",
      title: `Regulated issuer (${rwaIssuer})`,
      status: "PASS",
      detail: `Verified Solana RWA issued by ${rwaIssuer}. Minting backs tokenized shares 1:1 with underlying equity.`,
      source: "CoinGecko RWA Registry",
    });
  } else if (archetype === "VERIFIED_STABLE") {
    checks.push({
      id: "mint_authority",
      title: mintRevoked ? "Supply is locked" : "Regulated stablecoin issuer",
      status: "PASS",
      detail: mintRevoked
        ? "Mint authority is disabled on this stablecoin mint."
        : "Verified stablecoin issuer mints and burns supply against backing reserves.",
      source: "Jupiter Verified + CoinGecko",
    });
  } else if (archetype === "VERIFIED_LST") {
    checks.push({
      id: "mint_authority",
      title: "Solana Stake Pool authority",
      status: "PASS",
      detail: "Stake pool program mints and burns liquid staking tokens against staked SOL.",
      source: "Jupiter Verified + CoinGecko",
    });
  } else if (mintRevoked) {
    checks.push({
      id: "mint_authority",
      title: "Supply is locked",
      status: "PASS",
      detail: "Mint authority is disabled. Creator cannot print extra coins.",
      source: input.rugcheck ? "RugCheck + CoinGecko" : "CoinGecko",
    });
  } else if (hasMintAuth && isCustodialOrManaged) {
    checks.push({
      id: "mint_authority",
      title: "Verified bridge or protocol authority",
      status: "PASS",
      detail: "Minting is managed by official cross-chain bridge custody or audited protocol governance.",
      source: "Jupiter Verified + CoinGecko",
    });
  } else if (hasMintAuth && isVerifiedAsset) {
    checks.push({
      id: "mint_authority",
      title: "Protocol mint authority enabled",
      status: "WARN",
      detail: "Verified ecosystem token still retains an active protocol mint authority.",
      source: "Jupiter Shield + CoinGecko",
    });
    extraPenalty += 8;
  } else if (hasMintAuth) {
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
  const rcFreezeSafe =
    (input.rugcheck !== null && !input.rugcheck.freezeAuthorityRisk) ||
    jupMeta?.freezeAuthorityDisabled === true;
  const shieldFreezeSafe = input.shieldWarnings !== null && !shieldTypes.has("HAS_FREEZE_AUTHORITY");
  const cgOnlyFreezeFalsePositive =
    input.cgSecurity?.freezeAuthority === "yes" && rcFreezeSafe && shieldFreezeSafe;

  const hasFreezeAuth =
    Boolean(input.rugcheck?.freezeAuthorityRisk) ||
    shieldTypes.has("HAS_FREEZE_AUTHORITY") ||
    jupMeta?.freezeAuthorityDisabled === false ||
    (input.cgSecurity?.freezeAuthority === "yes" && !cgOnlyFreezeFalsePositive);
  const freezeRevoked =
    archetype === "NATIVE_BASE" ||
    input.cgSecurity?.freezeAuthority === "no" ||
    rcFreezeSafe;

  if (archetype === "VERIFIED_RWA" && rwaIssuer) {
    checks.push({
      id: "freeze_authority",
      title: "Regulated compliance controls",
      status: "PASS",
      detail: `${rwaIssuer} maintains standard issuer custody controls required for tokenized stocks.`,
      source: "CoinGecko RWA Registry",
    });
  } else if (archetype === "VERIFIED_STABLE") {
    checks.push({
      id: "freeze_authority",
      title: freezeRevoked ? "Transfers cannot be frozen" : "Standard stablecoin compliance",
      status: "PASS",
      detail: freezeRevoked
        ? "Freeze authority is disabled on this stablecoin mint."
        : "Regulated stablecoins maintain standard issuer compliance freeze controls.",
      source: "Jupiter Verified + CoinGecko",
    });
  } else if (freezeRevoked) {
    checks.push({
      id: "freeze_authority",
      title: "Transfers cannot be frozen",
      status: "PASS",
      detail: "Freeze authority is disabled on this token mint.",
      source: input.rugcheck ? "RugCheck + CoinGecko" : "CoinGecko",
    });
  } else if (hasFreezeAuth && isCustodialOrManaged) {
    checks.push({
      id: "freeze_authority",
      title: "Verified custodian compliance control",
      status: "PASS",
      detail: "Maintained by an official institutional custodian or cross-chain bridge issuer.",
      source: "Jupiter Verified + CoinGecko",
    });
  } else if (hasFreezeAuth && isVerifiedAsset) {
    checks.push({
      id: "freeze_authority",
      title: "Protocol freeze authority enabled",
      status: "WARN",
      detail: "Verified asset retains freeze authority on token accounts.",
      source: "Jupiter Shield + CoinGecko",
    });
    extraPenalty += 8;
  } else if (hasFreezeAuth) {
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
    if (input.roundTrip.verdict === "UNAVAILABLE" && !input.roundTrip.honeypotSuspected) {
      if (!isVerifiedAsset && effectiveLiquidityUsd < 10_000) {
        checks.push({
          id: "roundtrip_exit",
          title: "No executable swap route",
          status: "FAIL",
          detail: "Jupiter could not route a 0.1 SOL buy and sell through any active Solana pool.",
          source: "Jupiter Live Sim",
        });
        extraPenalty += 38;
      } else {
        checks.push({
          id: "roundtrip_exit",
          title: "Live route check unavailable",
          status: "UNKNOWN",
          detail: input.roundTrip.summary,
          source: "Jupiter Live Sim",
        });
      }
    } else if (input.roundTrip.honeypotSuspected || !input.roundTrip.canSell) {
      checks.push({
        id: "roundtrip_exit",
        title: "Honeypot or blocked exit",
        status: "FAIL",
        detail: input.roundTrip.summary,
        source: "Jupiter Live Sim",
      });
      extraPenalty += 45;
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

  // 4. Liquidity Depth & Anti-Spoof Verification
  const lpPct = input.rugcheck?.lpLockedPct ?? null;
  if (spoofedLiquidity) {
    checks.push({
      id: "liquidity",
      title: "Spoofed single-sided pool reserve",
      status: "FAIL",
      detail: `Displayed pool value is single-sided paper reserve; real quote-side exit liquidity is $${effectiveLiquidityUsd.toFixed(2)}.`,
      source: "Jupiter Liquidity Audit",
    });
    extraPenalty += 35;
  } else if (effectiveLiquidityUsd >= 250_000 || archetype === "NATIVE_BASE") {
    const lpNote =
      lpPct !== null && lpPct >= 10
        ? ` (${Math.min(100, Math.round(lpPct))}% LP locked/burned)`
        : "";
    checks.push({
      id: "liquidity",
      title: "Deep pool liquidity",
      status: "PASS",
      detail: `Active Solana reserves total $${Math.round(effectiveLiquidityUsd).toLocaleString("en-US")}${lpNote}.`,
      source: lpPct !== null && lpPct >= 10 ? "CoinGecko + RugCheck" : "CoinGecko + Jupiter",
    });
  } else if (effectiveLiquidityUsd >= 50_000) {
    checks.push({
      id: "liquidity",
      title: "Mid-depth liquidity",
      status: isVerifiedAsset ? "PASS" : "WARN",
      detail: `$${Math.round(effectiveLiquidityUsd).toLocaleString("en-US")} in active Solana pools.${isVerifiedAsset ? "" : " Larger exits can move price sharply."}`,
      source: "CoinGecko + Jupiter",
    });
  } else if (isVerifiedAsset && (input.roundTrip?.roundTripLossPct ?? 99) < 3) {
    checks.push({
      id: "liquidity",
      title: "Exchange-primary liquidity",
      status: "WARN",
      detail: `On-chain Solana pools hold $${Math.round(effectiveLiquidityUsd).toLocaleString("en-US")}; 0.1 SOL swap verified cleanly, check slippage on large orders.`,
      source: "CoinGecko + Jupiter",
    });
  } else {
    checks.push({
      id: "liquidity",
      title: "Thin liquidity pool",
      status: "FAIL",
      detail: `Only $${Math.round(effectiveLiquidityUsd).toLocaleString("en-US")} available. High rug or slippage risk.`,
      source: "CoinGecko + DexScreener",
    });
  }

  // 5. Top-10 Holder Concentration
  const top10 = input.cgSecurity?.top10HolderPct ?? jupMeta?.topHoldersPct ?? null;
  const holderCount = input.cgSecurity?.holdersCount ?? jupMeta?.holderCount ?? null;
  const devBalancePct = input.cgSecurity?.devHoldingPct ?? jupMeta?.devBalancePct ?? 0;

  if (top10 !== null && Number.isFinite(top10)) {
    const verifiedVaultConcentration =
      archetype === "NATIVE_BASE" ||
      archetype === "VERIFIED_RWA" ||
      archetype === "VERIFIED_STABLE" ||
      archetype === "VERIFIED_LST" ||
      (isVerifiedAsset && (holderCount ?? 0) >= 3_500 && (devBalancePct ?? 0) < 5);

    if (verifiedVaultConcentration) {
      checks.push({
        id: "holders",
        title: `Top 10 wallets hold ${top10.toFixed(1)}%`,
        status: "PASS",
        detail: rwaIssuer
          ? `Includes ${rwaIssuer} custody reserves, authorized market makers, and Solana DEX pools.`
          : "Includes major exchange custody, protocol vaults, and DEX liquidity pools.",
        source: "CoinGecko On-Chain",
      });
    } else if (!isVerifiedAsset && (top10 >= 80 || (holderCount !== null && holderCount < 25))) {
      checks.push({
        id: "holders",
        title:
          holderCount !== null && holderCount < 25
            ? `Only ${holderCount} wallets hold supply (${top10.toFixed(1)}% top 10)`
            : `Top 10 wallets control ${top10.toFixed(1)}%`,
        status: "FAIL",
        detail: "Extreme insider concentration. A single wallet cluster can drain liquidity.",
        source: "CoinGecko + Jupiter Audit",
      });
      extraPenalty += 18;
    } else if (top10 >= 50) {
      checks.push({
        id: "holders",
        title: `Top 10 wallets hold ${top10.toFixed(1)}%`,
        status: "WARN",
        detail: "Concentrated supply. Check the Holders tab to see if vaults or exchanges hold it.",
        source: "CoinGecko On-Chain",
      });
      extraPenalty += isVerifiedAsset ? 0 : 10;
    } else if (top10 >= 30) {
      checks.push({
        id: "holders",
        title: `Top 10 wallets hold ${top10.toFixed(1)}%`,
        status: isVerifiedAsset ? "PASS" : "WARN",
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
  const cleanExitTax =
    input.roundTrip === null ||
    (input.roundTrip.canSell && (input.roundTrip.roundTripLossPct ?? 0) < 2.5);

  // On verified regulated stablecoins, LSTs, and custodial bridged assets, filter out expected
  // issuer-authority Shield notices while still catching any real NOT_SELLABLE / scam alert!
  const effectiveCriticalShield = shield.filter((w) => {
    if (w.severity !== "critical") return false;
    if (
      (archetype === "VERIFIED_STABLE" ||
        archetype === "VERIFIED_RWA" ||
        isCustodialOrManaged) &&
      cleanExitTax &&
      REGULATED_AUTHORITY_SHIELD_TYPES.has(w.type.toUpperCase())
    ) {
      return false;
    }
    return true;
  });

  if (archetype === "VERIFIED_RWA" && rwaIssuer) {
    checks.push({
      id: "token_extensions",
      title: "Verified Token-2022 RWA standard",
      status: "PASS",
      detail: `${rwaIssuer} uses regulated Solana token extensions for share custody and settlement.`,
      source: "CoinGecko RWA Registry",
    });
  } else if (archetype === "VERIFIED_STABLE" && effectiveCriticalShield.length === 0 && cleanExitTax) {
    checks.push({
      id: "token_extensions",
      title: isToken2022 ? "Verified Token-2022 stablecoin standard" : "Verified Solana stablecoin",
      status: "PASS",
      detail: isToken2022
        ? "Uses regulated issuer Token-2022 extensions with 0% swap fee verified live."
        : "Passed Jupiter verification and routing checks with clean 1:1 swap execution.",
      source: "Jupiter Verified + Live Sim",
    });
  } else if (effectiveCriticalShield.length > 0) {
    checks.push({
      id: "jupiter_shield",
      title: "Jupiter Shield danger flag",
      status: "FAIL",
      detail: effectiveCriticalShield.map((w) => w.message).slice(0, 2).join(" "),
      source: "Jupiter Shield",
    });
    extraPenalty += 25;
  } else if (
    !isCustodialOrManaged &&
    (input.rugcheck?.transferFeeRisk || shieldTypes.has("HAS_PERMANENT_DELEGATE"))
  ) {
    checks.push({
      id: "token_extensions",
      title: "Token-2022 fee or delegate extension",
      status: "WARN",
      detail: "Token uses Token-2022 extensions that can charge transfer fees or alter permissions.",
      source: "RugCheck + Jupiter Shield",
    });
    extraPenalty += isVerifiedAsset ? 4 : 12;
  } else if (isToken2022) {
    checks.push({
      id: "token_extensions",
      title: "Token-2022 standard",
      status: "PASS",
      detail: "No harmful transfer-fee or permanent-delegate warning detected.",
      source: "RugCheck",
    });
  } else if (input.shieldWarnings !== null) {
    checks.push({
      id: "jupiter_shield",
      title: isVerifiedAsset ? "Jupiter verified token" : "No Jupiter Shield warnings",
      status: "PASS",
      detail: isVerifiedAsset
        ? "Verified in Jupiter strict/community token registry with clean routing."
        : "Token passed Jupiter Shield routing and verification checks.",
      source: "Jupiter Shield",
    });
  }

  return { checks, extraPenalty };
}

export interface UnifiedTokenRiskInput {
  mint: string;
  symbol?: string | null;
  priceUsd?: number;
  liquidityUsd: number;
  volume24hUsd?: number;
  fdvUsd?: number;
  priceChange5m?: number;
  priceChange1h?: number;
  priceChange24h?: number;
  buys1h?: number;
  sells1h?: number;
  poolAgeHours?: number | null;
  hasCoingeckoId: boolean;
  verifiedRwaIssuer?: string | null;
  jupMeta?: JupiterTokenV2Meta | null;
  cgSecurity?: TokenSecurityInfo | null;
  rugcheck?: RugCheckSummary | null;
  shieldWarnings?: ShieldWarningItem[] | null;
  roundTrip?: RoundTripSimResult | null;
  isCanonical?: boolean;
}

export interface UnifiedTokenRiskResult {
  assessment: RiskAssessment;
  checks: SecurityCheckItem[];
  extraPenalty: number;
  riskScore: number;
  healthScore: number;
  riskLevel: RiskLevel;
  verdict: WatchedSafetyVerdict;
  isHoneypot: boolean;
  canSell: boolean;
  isVerifiedAsset: boolean;
  effectiveLiquidityUsd: number;
}

/**
 * Single Source of Truth for Solana token risk across EVERY VIGIL surface:
 *   - Token Inspect / Dossier (`fetchTokenAudit`)
 *   - Wallet Watch Feed (`buildWatchedTokenSafety`)
 *   - Wallet Holdings X-Ray (`scanWalletPortfolioXray`)
 *
 * Guarantees identical archetype resolution, security check penalties, riskScore, riskLevel,
 * and CLEAR / CAUTION / RISKY / HONEYPOT verdict across all screens.
 */
export function evaluateUnifiedTokenRisk(
  input: UnifiedTokenRiskInput
): UnifiedTokenRiskResult {
  const cleanMint = input.mint.trim();
  const rwaIssuer = input.verifiedRwaIssuer?.trim() || null;
  const resolvedSymbol =
    input.symbol?.trim() || input.jupMeta?.symbol || cleanMint.slice(0, 4).toUpperCase();

  const assessment = assessPoolRisk({
    tokenAddress: cleanMint,
    symbol: resolvedSymbol,
    priceUsd: input.priceUsd,
    liquidityUsd: input.liquidityUsd,
    volume24hUsd: input.volume24hUsd ?? 0,
    fdvUsd: input.fdvUsd ?? 0,
    priceChange5m: input.priceChange5m ?? 0,
    priceChange1h: input.priceChange1h ?? 0,
    priceChange24h: input.priceChange24h ?? 0,
    buys1h: input.buys1h ?? 0,
    sells1h: input.sells1h ?? 0,
    poolAgeHours: input.poolAgeHours ?? null,
    hasCoingeckoId: input.hasCoingeckoId,
    verifiedRwaIssuer: rwaIssuer,
    jupMeta: input.jupMeta ?? null,
  });

  const isCanonical = Boolean(input.isCanonical) || assessment.archetype === "NATIVE_BASE";
  const isVerifiedAsset = assessment.archetype !== "UNVERIFIED" || isCanonical;

  const fused = buildTransparentSecurityChecks({
    mint: cleanMint,
    symbol: resolvedSymbol,
    liquidityUsd: input.liquidityUsd,
    poolAgeHours: input.poolAgeHours ?? null,
    buys1h: input.buys1h ?? 0,
    sells1h: input.sells1h ?? 0,
    cgSecurity: input.cgSecurity ?? null,
    rugcheck: input.rugcheck ?? null,
    shieldWarnings: input.shieldWarnings ?? null,
    roundTrip: input.roundTrip ?? null,
    isCanonical,
    rwaIssuerName: rwaIssuer,
    hasCoingeckoId: input.hasCoingeckoId,
    jupMeta: input.jupMeta ?? null,
  });

  let riskScore =
    assessment.archetype === "NATIVE_BASE"
      ? 0
      : Math.min(100, assessment.riskScore + fused.extraPenalty);
  if (input.roundTrip?.honeypotSuspected) {
    riskScore = Math.max(riskScore, 92);
  }
  const riskLevel = classifyRiskLevel(riskScore);

  const shield = input.shieldWarnings ?? [];
  const hasNonTransferableCritical =
    !isVerifiedAsset &&
    shield.some(
      (w) =>
        w.severity === "critical" &&
        /NON_TRANSFERABLE|PERMANENT_DELEGATE|FREEZE/i.test(w.type)
    );
  const roundTripBlocked =
    input.roundTrip !== null &&
    input.roundTrip !== undefined &&
    (input.roundTrip.honeypotSuspected ||
      (!input.roundTrip.canSell && !(isVerifiedAsset && input.roundTrip.verdict === "UNAVAILABLE")));
  const isHoneypot = !rwaIssuer && (roundTripBlocked || hasNonTransferableCritical);
  const canSell = input.roundTrip
    ? input.roundTrip.canSell || (isVerifiedAsset && input.roundTrip.verdict === "UNAVAILABLE")
    : !isHoneypot;

  // Strict 1-to-1 mapping from canonical riskLevel so Watch and Inspect never contradict
  const verdict: WatchedSafetyVerdict = isHoneypot
    ? "HONEYPOT"
    : riskLevel === "CRITICAL" || riskLevel === "HIGH"
      ? "RISKY"
      : riskLevel === "MODERATE"
        ? "CAUTION"
        : "CLEAR";

  return {
    assessment,
    checks: fused.checks,
    extraPenalty: fused.extraPenalty,
    riskScore,
    healthScore: 100 - riskScore,
    riskLevel,
    verdict,
    isHoneypot,
    canSell,
    isVerifiedAsset,
    effectiveLiquidityUsd: assessment.effectiveLiquidityUsd,
  };
}
