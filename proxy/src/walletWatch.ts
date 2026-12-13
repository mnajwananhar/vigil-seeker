import {
  fetchMarketOverview,
  fetchMultiTokenMetrics,
  lookupSolanaRwaIssuerByMint,
} from "./coingecko.js";
import { simulateRoundTrip } from "./jupiter.js";
import {
  KNOWN_REGULATED_STABLE_MINTS,
  KNOWN_VERIFIED_LST_MINTS,
  assessPoolRisk,
  classifyRiskLevel,
} from "./riskEngine.js";
import {
  type JupiterTokenV2Meta,
  fetchJupiterShield,
  fetchJupiterTokensV2Meta,
} from "./securityClients.js";
import { fetchWalletHistory } from "./solanaRpc.js";
import type {
  RoundTripSimResult,
  ShieldWarningItem,
  WalletHistoryItem,
  WalletWatchFeedResponse,
  WatchedActionKind,
  WatchedSafetyVerdict,
  WatchedTokenSafety,
  WatchedWalletCursor,
  WatchedWalletEvent,
  WatchedWalletQuery,
} from "./types.js";

const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";
const USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const USDT_MINT = "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB";
const MSOL_MINT = "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So";
const JITOSOL_MINT = "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn";

export const BASE_QUOTE_MINTS = new Set<string>([
  NATIVE_SOL_MINT,
  ...KNOWN_REGULATED_STABLE_MINTS,
  ...KNOWN_VERIFIED_LST_MINTS,
]);

const CANONICAL_SAFE_BASE_MINTS = new Set<string>([
  NATIVE_SOL_MINT,
  USDC_MINT,
  USDT_MINT,
]);

const REGULATED_AUTHORITY_SHIELD_TYPES = new Set([
  "HAS_MINT_AUTHORITY",
  "HAS_FREEZE_AUTHORITY",
  "HAS_PERMANENT_DELEGATE",
  "MUTABLE_TRANSFER_FEES",
  "LOW_ORGANIC_ACTIVITY",
]);

const BASE58_ADDR = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

// Short 60s in-memory cache for Jupiter 0.1 SOL round-trip simulations on watched buys
const roundTripCache = new Map<string, { expiresAt: number; sim: RoundTripSimResult }>();

async function getCachedRoundTrip(mint: string): Promise<RoundTripSimResult | null> {
  const now = Date.now();
  const hit = roundTripCache.get(mint);
  if (hit && hit.expiresAt > now) {
    return hit.sim;
  }
  try {
    const sim = await simulateRoundTrip(mint, 0.1);
    roundTripCache.set(mint, { expiresAt: now + 60_000, sim });
    return sim;
  } catch {
    return null;
  }
}

function shortAddr(addr: string): string {
  if (!addr || addr.length <= 12) return addr;
  return `${addr.slice(0, 4)}...${addr.slice(-4)}`;
}

export function formatCompactTokenQty(raw: number): string {
  const n = Math.abs(raw);
  if (!Number.isFinite(n) || n === 0) return "0";
  if (n >= 1_000_000_000) return `${(n / 1_000_000_000).toFixed(2)}B`;
  if (n >= 1_000_000) return `${(n / 1_000_000).toFixed(2)}M`;
  if (n >= 10_000) return `${(n / 1_000).toFixed(1)}K`;
  if (n >= 100) return n.toFixed(1);
  if (n >= 1) return n.toFixed(2);
  if (n >= 0.01) return n.toFixed(4);
  return n.toPrecision(3);
}

export function formatCompactUsd(raw: number): string {
  const n = Math.abs(raw);
  if (!Number.isFinite(n) || n <= 0) return "$0";
  if (n >= 1_000_000_000) return `$${(n / 1_000_000_000).toFixed(2)}B`;
  if (n >= 1_000_000) return `$${(n / 1_000_000).toFixed(1)}M`;
  if (n >= 1_000) return `$${(n / 1_000).toFixed(1)}K`;
  return `$${n.toFixed(0)}`;
}

/**
 * Deterministically classifies a raw WalletHistoryItem into a trader-grade
 * BUY, SELL, OUTFLOW, or INFLOW event (ignoring FAILED and zero-delta CONTRACT noise).
 */
export function classifyHistoryItemForWatch(
  item: WalletHistoryItem,
  wallet: WatchedWalletQuery,
  solPriceUsd: number
): Omit<WatchedWalletEvent, "safety" | "allowQuickBuy"> | null {
  if (item.status === "Failed" || item.kind === "FAILED" || item.kind === "CONTRACT") {
    return null;
  }

  const walletLabel = wallet.label?.trim() || null;
  const isOwnWallet = Boolean(wallet.isOwnWallet);
  const venueSuffix = item.protocol && item.protocol !== "SPL Transfer" ? ` on ${item.protocol}` : "";

  if (item.kind === "SWAP") {
    const receivedMint = (item.primaryMint ?? NATIVE_SOL_MINT).trim();
    const receivedSym = (item.primarySymbol || "TOKEN").trim();
    const receivedAmt = Math.abs(item.primaryDelta);

    const spentMint = item.secondaryMint?.trim() || null;
    const spentSym = item.secondarySymbol?.trim() || null;
    const spentAmt = item.secondaryDelta !== null ? Math.abs(item.secondaryDelta) : null;

    if (receivedAmt <= 0 && (!spentAmt || spentAmt <= 0)) {
      return null;
    }

    const receivedIsQuote = BASE_QUOTE_MINTS.has(receivedMint);
    const spentIsQuote = spentMint ? BASE_QUOTE_MINTS.has(spentMint) : false;

    let actionKind: WatchedActionKind;
    let targetMint: string;
    let targetSymbol: string;
    let targetImageUrl: string | null;
    let targetAmount: number;
    let quoteMint: string | null;
    let quoteSymbol: string | null;
    let quoteAmount: number | null;
    let headline: string;
    let detailLine: string;

    if (!receivedIsQuote) {
      // Wallet acquired a non-base SPL token (e.g. SOL -> BONK, USDC -> WIF, WIF -> POPCAT)
      actionKind = "BUY";
      targetMint = receivedMint;
      targetSymbol = receivedSym;
      targetImageUrl = item.primaryImageUrl;
      targetAmount = receivedAmt;
      quoteMint = spentMint;
      quoteSymbol = spentSym;
      quoteAmount = spentAmt;
      headline = `Bought ${targetSymbol}`;
      detailLine =
        quoteSymbol && quoteAmount && quoteAmount > 0
          ? `${formatCompactTokenQty(quoteAmount)} ${quoteSymbol} to ${formatCompactTokenQty(targetAmount)} ${targetSymbol}${venueSuffix}`
          : `${formatCompactTokenQty(targetAmount)} ${targetSymbol}${venueSuffix}`;
    } else if (spentMint && spentSym && spentAmt && !spentIsQuote) {
      // Wallet exited an SPL token into SOL / USDC / USDT / LST (e.g. BONK -> SOL, ANT -> USDC)
      actionKind = "SELL";
      targetMint = spentMint;
      targetSymbol = spentSym;
      targetImageUrl = null;
      targetAmount = spentAmt;
      quoteMint = receivedMint;
      quoteSymbol = receivedSym;
      quoteAmount = receivedAmt;
      headline = `Sold ${targetSymbol}`;
      detailLine = `${formatCompactTokenQty(targetAmount)} ${targetSymbol} to ${formatCompactTokenQty(quoteAmount)} ${quoteSymbol}${venueSuffix}`;
    } else if (receivedMint === NATIVE_SOL_MINT && spentMint && spentSym && spentAmt) {
      // Stablecoin/LST -> SOL (e.g. USDC -> SOL)
      actionKind = "BUY";
      targetMint = NATIVE_SOL_MINT;
      targetSymbol = "SOL";
      targetImageUrl = item.primaryImageUrl;
      targetAmount = receivedAmt;
      quoteMint = spentMint;
      quoteSymbol = spentSym;
      quoteAmount = spentAmt;
      headline = "Bought SOL";
      detailLine = `${formatCompactTokenQty(quoteAmount)} ${quoteSymbol} to ${formatCompactTokenQty(targetAmount)} SOL${venueSuffix}`;
    } else {
      // SOL -> USDC or stable-to-stable
      actionKind = "SELL";
      targetMint = spentMint ?? receivedMint;
      targetSymbol = spentSym ?? receivedSym;
      targetImageUrl = spentMint ? null : item.primaryImageUrl;
      targetAmount = spentAmt ?? receivedAmt;
      quoteMint = spentMint ? receivedMint : null;
      quoteSymbol = spentMint ? receivedSym : null;
      quoteAmount = spentMint ? receivedAmt : null;
      headline = `Sold ${targetSymbol}`;
      detailLine =
        quoteSymbol && quoteAmount
          ? `${formatCompactTokenQty(targetAmount)} ${targetSymbol} to ${formatCompactTokenQty(quoteAmount)} ${quoteSymbol}${venueSuffix}`
          : `${formatCompactTokenQty(targetAmount)} ${targetSymbol}${venueSuffix}`;
    }

    let usdValue = item.primaryUsdValue;
    if ((usdValue === null || usdValue <= 0) && solPriceUsd > 0) {
      if (receivedMint === NATIVE_SOL_MINT && receivedAmt > 0) {
        usdValue = receivedAmt * solPriceUsd;
      } else if (spentMint === NATIVE_SOL_MINT && spentAmt && spentAmt > 0) {
        usdValue = spentAmt * solPriceUsd;
      } else if ((receivedMint === USDC_MINT || receivedMint === USDT_MINT) && receivedAmt > 0) {
        usdValue = receivedAmt;
      } else if ((spentMint === USDC_MINT || spentMint === USDT_MINT) && spentAmt && spentAmt > 0) {
        usdValue = spentAmt;
      }
    }

    return {
      id: `${wallet.address}_${item.signature}`,
      signature: item.signature,
      blockTimeMs: item.blockTimeMs,
      walletAddress: wallet.address,
      walletLabel,
      isOwnWallet,
      actionKind,
      headline,
      detailLine,
      targetMint,
      targetSymbol,
      targetImageUrl,
      targetAmount,
      quoteMint,
      quoteSymbol,
      quoteAmount,
      usdValue: usdValue && usdValue > 0 ? usdValue : null,
      protocol: item.protocol,
      counterparty: item.counterparty,
      explorerUrl: item.explorerUrl,
    };
  }

  // SEND or RECEIVE
  const amt = Math.abs(item.primaryDelta);
  if (amt <= 0) return null;
  const isOut = item.kind === "SEND";
  const targetMint = (item.primaryMint ?? NATIVE_SOL_MINT).trim();
  const targetSymbol = (item.primarySymbol || "SOL").trim();

  let usdValue = item.primaryUsdValue;
  if ((usdValue === null || usdValue <= 0) && amt > 0) {
    if (targetMint === NATIVE_SOL_MINT && solPriceUsd > 0) {
      usdValue = amt * solPriceUsd;
    } else if (targetMint === USDC_MINT || targetMint === USDT_MINT) {
      usdValue = amt;
    }
  }

  const cpSuffix = item.counterparty
    ? isOut
      ? ` to ${shortAddr(item.counterparty)}`
      : ` from ${shortAddr(item.counterparty)}`
    : "";

  return {
    id: `${wallet.address}_${item.signature}`,
    signature: item.signature,
    blockTimeMs: item.blockTimeMs,
    walletAddress: wallet.address,
    walletLabel,
    isOwnWallet,
    actionKind: isOut ? "OUTFLOW" : "INFLOW",
    headline: isOut ? `Sent ${targetSymbol}` : `Received ${targetSymbol}`,
    detailLine: `${formatCompactTokenQty(amt)} ${targetSymbol}${cpSuffix}`,
    targetMint,
    targetSymbol,
    targetImageUrl: item.primaryImageUrl,
    targetAmount: amt,
    quoteMint: null,
    quoteSymbol: null,
    quoteAmount: null,
    usdValue: usdValue && usdValue > 0 ? usdValue : null,
    protocol: item.protocol,
    counterparty: item.counterparty,
    explorerUrl: item.explorerUrl,
  };
}

/**
 * Pure deterministic safety evaluator combining CoinGecko Pro pool metrics,
 * Jupiter Shield warnings, RWA verification, and 2-leg Jupiter Round-Trip Exit Simulation.
 */
export function buildWatchedTokenSafety(params: {
  mint: string;
  symbol: string;
  metrics:
    | {
        symbol: string;
        name: string;
        imageUrl: string | null;
        priceUsd: number;
        liquidityUsd: number;
        volume24hUsd: number;
        fdvUsd: number;
        coingeckoCoinId: string | null;
      }
    | undefined;
  shieldWarnings: ShieldWarningItem[];
  roundTrip: RoundTripSimResult | null;
  rwaIssuer: string | null;
  jupMeta?: JupiterTokenV2Meta | null;
}): WatchedTokenSafety {
  const { mint, metrics, shieldWarnings, roundTrip, rwaIssuer, jupMeta } = params;
  const symbol =
    metrics?.symbol || jupMeta?.symbol || params.symbol || mint.slice(0, 4).toUpperCase();
  const rawLiquidityUsd = metrics?.liquidityUsd ?? 0;
  const volume24hUsd = metrics?.volume24hUsd ?? 0;
  const fdvUsd = metrics?.fdvUsd ?? jupMeta?.jupMcapUsd ?? 0;

  const assessment = assessPoolRisk({
    tokenAddress: mint,
    symbol,
    priceUsd: metrics?.priceUsd,
    liquidityUsd: rawLiquidityUsd,
    volume24hUsd,
    fdvUsd,
    priceChange5m: 0,
    priceChange1h: 0,
    priceChange24h: 0,
    buys1h: 0,
    sells1h: 0,
    poolAgeHours: null,
    hasCoingeckoId: Boolean(metrics?.coingeckoCoinId),
    verifiedRwaIssuer: rwaIssuer,
    jupMeta,
  });

  const isVerifiedAsset = assessment.archetype !== "UNVERIFIED";
  const liquidityUsd = assessment.effectiveLiquidityUsd;
  const actionableShield = isVerifiedAsset
    ? shieldWarnings.filter((w) => !REGULATED_AUTHORITY_SHIELD_TYPES.has(w.type.toUpperCase()))
    : shieldWarnings;

  const hasCriticalShield =
    !rwaIssuer && actionableShield.some((w) => w.severity === "critical");
  const hasNonTransferable =
    !isVerifiedAsset &&
    actionableShield.some(
      (w) =>
        /NON_TRANSFERABLE|PERMANENT_DELEGATE|FREEZE/i.test(w.type) && w.severity === "critical"
    );

  const roundTripFailed =
    roundTrip !== null &&
    (roundTrip.honeypotSuspected ||
      (!roundTrip.canSell && !(isVerifiedAsset && roundTrip.verdict === "UNAVAILABLE")));

  const roundTripPenalty = roundTripFailed
    ? 60
    : roundTrip && (roundTrip.roundTripLossPct ?? 0) >= 20
      ? 30
      : roundTrip && (roundTrip.roundTripLossPct ?? 0) >= 6
        ? 12
        : 0;

  const shieldPenalty = rwaIssuer
    ? 0
    : hasCriticalShield
      ? 32
      : actionableShield.length > 0
        ? 10
        : 0;

  const riskScore = Math.min(100, assessment.riskScore + roundTripPenalty + shieldPenalty);
  const riskLevel = classifyRiskLevel(riskScore);

  const isHoneypot =
    !rwaIssuer &&
    ((roundTrip !== null &&
      (roundTripFailed || roundTrip.verdict === "HONEYPOT")) ||
      hasNonTransferable);

  const lossPct = roundTrip?.roundTripLossPct ?? null;
  const canSell = roundTrip
    ? roundTrip.canSell || (isVerifiedAsset && roundTrip.verdict === "UNAVAILABLE")
    : !isHoneypot;

  let verdict: WatchedSafetyVerdict;
  if (isHoneypot) {
    verdict = "HONEYPOT";
  } else if (
    !rwaIssuer &&
    ((!isVerifiedAsset && (metrics !== undefined || jupMeta !== null) && liquidityUsd < 10_000) ||
      (lossPct !== null && lossPct >= 20) ||
      riskScore >= 55 ||
      hasCriticalShield)
  ) {
    verdict = "RISKY";
  } else if (
    !rwaIssuer &&
    ((!isVerifiedAsset && (metrics !== undefined || jupMeta !== null) && liquidityUsd < 50_000) ||
      (lossPct !== null && lossPct >= 5) ||
      riskScore >= 28 ||
      actionableShield.length > 0 ||
      (!metrics && !jupMeta))
  ) {
    verdict = "CAUTION";
  } else {
    verdict = "CLEAR";
  }

  const lossPart =
    roundTrip && !roundTrip.canSell
      ? "Sell blocked"
      : lossPct !== null
        ? `${lossPct.toFixed(1)}% exit cost`
        : null;
  const liqPart = liquidityUsd > 0 ? `Liq ${formatCompactUsd(liquidityUsd)}` : "Unverified pool";

  let summary: string;
  if (verdict === "HONEYPOT") {
    summary = "Sell route blocked or extreme exit tax";
  } else if (verdict === "RISKY") {
    summary = lossPart ? `High risk, ${lossPart}, ${liqPart}` : `High risk, ${liqPart}`;
  } else if (verdict === "CAUTION") {
    summary = lossPart ? `Caution, ${lossPart}, ${liqPart}` : `Caution, ${liqPart}`;
  } else if (rwaIssuer) {
    summary = `Verified ${rwaIssuer} stock, ${liqPart}`;
  } else {
    summary = lossPart ? `Clear, ${lossPart}, ${liqPart}` : `Clear, ${liqPart}`;
  }

  return {
    mint,
    symbol,
    verdict,
    riskLevel,
    riskScore,
    liquidityUsd,
    marketCapUsd: fdvUsd,
    canSell,
    roundTripLossPct: lossPct,
    summary,
  };
}

/**
 * Fetches & safety-enriches live on-chain activity across up to 8 watched Solana wallets
 * with bounded RPC concurrency, CoinGecko Pro token metrics, Jupiter Shield, and Round-Trip Exit Sim.
 */
export async function fetchWalletWatchFeed(params: {
  wallets: WatchedWalletQuery[];
  network?: "mainnet" | "devnet";
  limitPerWallet?: number;
}): Promise<WalletWatchFeedResponse> {
  const network = params.network === "devnet" ? "devnet" : "mainnet";
  const limitPerWallet = Math.min(18, Math.max(6, Math.floor(params.limitPerWallet ?? 12)));

  // Deduplicate & validate up to 25 watched wallets per request (Android chunks larger lists cleanly)
  const seenAddr = new Set<string>();
  const cleanWallets: WatchedWalletQuery[] = [];
  for (const w of params.wallets ?? []) {
    const addr = (w?.address ?? "").trim();
    if (!BASE58_ADDR.test(addr) || !seenAddr.add(addr)) continue;
    cleanWallets.push({
      address: addr,
      label: w.label?.trim() || null,
      mode: w.mode === "SWAPS_ONLY" ? "SWAPS_ONLY" : "ALL_MOVES",
      minUsd: typeof w.minUsd === "number" && Number.isFinite(w.minUsd) && w.minUsd > 0 ? w.minUsd : 0,
      isOwnWallet: Boolean(w.isOwnWallet),
    });
    if (cleanWallets.length >= 25) break;
  }

  if (cleanWallets.length === 0) {
    return {
      network,
      cursors: [],
      events: [],
      fetchedAt: new Date().toISOString(),
      attribution: ATTRIBUTION,
    };
  }

  const marketRes = await fetchMarketOverview().catch(() => null);
  const solPriceUsd = marketRes?.data.solPriceUsd ?? 0;
  const solImageUrl = marketRes?.data.solImageUrl ?? null;

  // Bounded concurrency (4 wallets at a time) so unlimited watch lists stay responsive without 429 bursts
  const cursors: WatchedWalletCursor[] = [];
  const rawEvents: Array<Omit<WatchedWalletEvent, "safety" | "allowQuickBuy">> = [];

  for (let offset = 0; offset < cleanWallets.length; offset += 4) {
    const chunk = cleanWallets.slice(offset, offset + 4);
    const chunkResults = await Promise.all(
      chunk.map(async (wallet) => {
        // Own connected wallet monitors whichever cluster is active; external watched traders/whales
        // trade on Mainnet DEXes, with seamless Devnet fallback if watching a Devnet test wallet!
        const primaryNet = wallet.isOwnWallet ? network : "mainnet";
        let history = await fetchWalletHistory(wallet.address, primaryNet, limitPerWallet, null).catch(() => ({
          items: [] as WalletHistoryItem[],
        }));
        if (!wallet.isOwnWallet && network === "devnet" && history.items.length === 0) {
          history = await fetchWalletHistory(wallet.address, "devnet", limitPerWallet, null).catch(() => ({
            items: [] as WalletHistoryItem[],
          }));
        }
        const classified = history.items
          .map((item) => classifyHistoryItemForWatch(item, wallet, solPriceUsd))
          .filter((e): e is Omit<WatchedWalletEvent, "safety" | "allowQuickBuy"> => e !== null);

        classified.sort((a, b) => b.blockTimeMs - a.blockTimeMs);
        const latest = classified[0];
        const cursor: WatchedWalletCursor = {
          address: wallet.address,
          latestSignature: latest?.signature ?? null,
          latestBlockTimeMs: latest?.blockTimeMs ?? 0,
          eventCount: classified.length,
        };

        const filtered = classified.filter((ev) => {
          if (wallet.mode === "SWAPS_ONLY" && ev.actionKind !== "BUY" && ev.actionKind !== "SELL") {
            return false;
          }
          if ((wallet.minUsd ?? 0) > 0 && (ev.usdValue ?? 0) < (wallet.minUsd ?? 0)) {
            return false;
          }
          return true;
        });

        return { cursor, filtered };
      })
    );

    for (const res of chunkResults) {
      cursors.push(res.cursor);
      rawEvents.push(...res.filtered);
    }
  }

  rawEvents.sort((a, b) => b.blockTimeMs - a.blockTimeMs);
  const cappedEvents = rawEvents.slice(0, 80);

  // Gather unique non-base SPL token mints across events for 1 batched CoinGecko Pro + Shield audit
  const splMintsToAudit: string[] = [];
  const seenMints = new Set<string>();
  const recentBuyMints: string[] = [];

  for (const ev of cappedEvents) {
    if (!BASE58_ADDR.test(ev.targetMint) || CANONICAL_SAFE_BASE_MINTS.has(ev.targetMint)) {
      continue;
    }
    if (seenMints.add(ev.targetMint) && splMintsToAudit.length < 20) {
      splMintsToAudit.push(ev.targetMint);
    }
    if (
      ev.actionKind === "BUY" &&
      network === "mainnet" &&
      !recentBuyMints.includes(ev.targetMint) &&
      recentBuyMints.length < 4
    ) {
      recentBuyMints.push(ev.targetMint);
    }
  }

  const [metricsMap, shieldOutcome, roundTripPairs, rwaPairs, jupV2Map] =
    network === "mainnet" && splMintsToAudit.length > 0
      ? await Promise.all([
          fetchMultiTokenMetrics(splMintsToAudit).catch(() => new Map()),
          fetchJupiterShield(splMintsToAudit).catch(() => ({ data: new Map<string, ShieldWarningItem[]>() })),
          Promise.all(
            recentBuyMints.map(async (mint) => [mint, await getCachedRoundTrip(mint)] as const)
          ),
          Promise.all(
            splMintsToAudit.map(async (mint) => [mint, await lookupSolanaRwaIssuerByMint(mint)] as const)
          ),
          fetchJupiterTokensV2Meta(splMintsToAudit).catch(() => new Map()),
        ])
      : [
          new Map(),
          { data: new Map<string, ShieldWarningItem[]>() },
          [] as Array<readonly [string, RoundTripSimResult | null]>,
          [] as Array<readonly [string, string | null]>,
          new Map<string, JupiterTokenV2Meta>(),
        ];

  const shieldMap = shieldOutcome.data ?? new Map<string, ShieldWarningItem[]>();
  const roundTripMap = new Map<string, RoundTripSimResult | null>(roundTripPairs);
  const rwaMap = new Map<string, string | null>(rwaPairs);

  const safetyByMint = new Map<string, WatchedTokenSafety>();
  for (const mint of splMintsToAudit) {
    const sampleEv = cappedEvents.find((e) => e.targetMint === mint);
    safetyByMint.set(
      mint,
      buildWatchedTokenSafety({
        mint,
        symbol: sampleEv?.targetSymbol ?? mint.slice(0, 4).toUpperCase(),
        metrics: metricsMap.get(mint),
        shieldWarnings: shieldMap.get(mint) ?? [],
        roundTrip: roundTripMap.get(mint) ?? null,
        rwaIssuer: rwaMap.get(mint) ?? null,
        jupMeta: jupV2Map.get(mint) ?? null,
      })
    );
  }

  const enrichedEvents: WatchedWalletEvent[] = cappedEvents.map((ev) => {
    const m = metricsMap.get(ev.targetMint);
    const resolvedImage =
      ev.targetImageUrl ??
      (ev.targetMint === NATIVE_SOL_MINT ? solImageUrl : m?.imageUrl ?? null);
    const resolvedSymbol =
      m?.symbol && (ev.targetSymbol.length <= 4 || ev.targetSymbol === "TOKEN")
        ? m.symbol
        : ev.targetSymbol;
    const resolvedUsd =
      ev.usdValue && ev.usdValue > 0
        ? ev.usdValue
        : m && m.priceUsd > 0 && ev.targetAmount > 0
          ? ev.targetAmount * m.priceUsd
          : null;

    const safety = CANONICAL_SAFE_BASE_MINTS.has(ev.targetMint)
      ? null
      : safetyByMint.get(ev.targetMint) ?? null;

    // SAFETY GATE: Allow 1-tap Quick Copy-Buy ONLY on BUY of non-SOL tokens that are NOT RISKY/HONEYPOT!
    const allowQuickBuy =
      ev.actionKind === "BUY" &&
      ev.targetMint !== NATIVE_SOL_MINT &&
      BASE58_ADDR.test(ev.targetMint) &&
      (safety === null || (safety.verdict !== "RISKY" && safety.verdict !== "HONEYPOT"));

    return {
      ...ev,
      targetSymbol: resolvedSymbol,
      targetImageUrl: resolvedImage,
      usdValue: resolvedUsd,
      safety,
      allowQuickBuy,
    };
  });

  return {
    network,
    cursors,
    events: enrichedEvents,
    fetchedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };
}
