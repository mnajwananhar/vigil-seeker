import assert from "node:assert/strict";
import test from "node:test";
import type { WalletHistoryItem } from "../src/types.js";
import {
  buildWatchedTokenSafety,
  classifyHistoryItemForWatch,
} from "../src/walletWatch.js";
import { evaluateUnifiedTokenRisk } from "../src/securityClients.js";

const SOL_MINT = "So11111111111111111111111111111111111111112";
const USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const BONK_MINT = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const SCAM_MINT = "FakeScamMint1111111111111111111111111111111";
const WHALE_ADDR = "86xCnPeV69n6t3DnyGvkKobf9FdN2H9oiVDdaMpo2MMY";

function makeHistoryItem(overrides: Partial<WalletHistoryItem>): WalletHistoryItem {
  return {
    signature: "5xTestSig1111111111111111111111111111111111111111111111111111",
    blockTimeMs: 1_797_100_000_000,
    status: "Confirmed",
    kind: "SWAP",
    title: "Swapped SOL to BONK",
    subtitle: "Jupiter",
    primarySymbol: "BONK",
    primaryMint: BONK_MINT,
    primaryImageUrl: null,
    primaryDelta: 15_000_000,
    primaryUsdValue: 345.0,
    secondarySymbol: "SOL",
    secondaryMint: SOL_MINT,
    secondaryDelta: -2.3,
    counterparty: null,
    protocol: "Jupiter",
    feeSol: 0.000005,
    memo: null,
    network: "mainnet",
    explorerUrl: "https://solscan.io/tx/5xTestSig",
    ...overrides,
  };
}

test("classifyHistoryItemForWatch classifies SOL -> SPL swap as BUY and computes SOL USD fallback", () => {
  const item = makeHistoryItem({ primaryUsdValue: null, secondaryDelta: -2.0 });
  const ev = classifyHistoryItemForWatch(
    item,
    { address: WHALE_ADDR, label: "Whale #1", mode: "SWAPS_ONLY" },
    150.0
  );
  assert.ok(ev);
  assert.equal(ev.actionKind, "BUY");
  assert.equal(ev.targetMint, BONK_MINT);
  assert.equal(ev.targetSymbol, "BONK");
  assert.equal(ev.quoteSymbol, "SOL");
  assert.equal(ev.headline, "Bought BONK");
  assert.equal(ev.usdValue, 300.0);
});

test("classifyHistoryItemForWatch classifies SPL -> USDC swap as SELL on the SPL token", () => {
  const item = makeHistoryItem({
    title: "Swapped BONK to USDC",
    primarySymbol: "USDC",
    primaryMint: USDC_MINT,
    primaryDelta: 420.5,
    primaryUsdValue: 420.5,
    secondarySymbol: "BONK",
    secondaryMint: BONK_MINT,
    secondaryDelta: -18_000_000,
  });
  const ev = classifyHistoryItemForWatch(item, { address: WHALE_ADDR }, 150.0);
  assert.ok(ev);
  assert.equal(ev.actionKind, "SELL");
  assert.equal(ev.targetMint, BONK_MINT);
  assert.equal(ev.targetSymbol, "BONK");
  assert.equal(ev.quoteSymbol, "USDC");
  assert.equal(ev.headline, "Sold BONK");
  assert.equal(ev.usdValue, 420.5);
});

test("classifyHistoryItemForWatch ignores FAILED and CONTRACT noise and tags SEND as OUTFLOW", () => {
  assert.equal(
    classifyHistoryItemForWatch(makeHistoryItem({ kind: "FAILED", status: "Failed" }), { address: WHALE_ADDR }, 150),
    null
  );
  assert.equal(
    classifyHistoryItemForWatch(makeHistoryItem({ kind: "CONTRACT" }), { address: WHALE_ADDR }, 150),
    null
  );
  const out = classifyHistoryItemForWatch(
    makeHistoryItem({
      kind: "SEND",
      primarySymbol: "SOL",
      primaryMint: SOL_MINT,
      primaryDelta: -4.5,
      primaryUsdValue: null,
      secondaryMint: null,
      secondarySymbol: null,
      secondaryDelta: null,
      counterparty: "9xQeWvG816bUx9EPjHmaT23yvVM2ZWbrrpZb9PusVFin",
    }),
    { address: WHALE_ADDR, isOwnWallet: true, label: "My wallet" },
    140.0
  );
  assert.ok(out);
  assert.equal(out.actionKind, "OUTFLOW");
  assert.equal(out.isOwnWallet, true);
  assert.equal(out.usdValue, 630.0);
  assert.equal(out.headline, "Sent SOL");
});

test("buildWatchedTokenSafety distinguishes CLEAR liquid tokens from HONEYPOT traps", () => {
  const clear = buildWatchedTokenSafety({
    mint: BONK_MINT,
    symbol: "BONK",
    metrics: {
      symbol: "BONK",
      name: "Bonk",
      imageUrl: null,
      priceUsd: 0.000023,
      liquidityUsd: 14_500_000,
      volume24hUsd: 42_000_000,
      fdvUsd: 1_800_000_000,
      coingeckoCoinId: "bonk",
    },
    shieldWarnings: [],
    roundTrip: {
      mint: BONK_MINT,
      solIn: 0.1,
      tokensOutRaw: "1000000",
      solBack: 0.0996,
      roundTripLossPct: 0.4,
      buyImpactPct: 0.1,
      sellImpactPct: 0.1,
      canSell: true,
      honeypotSuspected: false,
      verdict: "CLEAN",
      summary: "Clean exit route",
      routeLabels: ["Orca"],
      simulatedAt: new Date().toISOString(),
    },
    rwaIssuer: null,
  });
  assert.equal(clear.verdict, "CLEAR");
  assert.equal(clear.canSell, true);
  assert.ok(clear.summary.startsWith("Clear, 0.4% exit cost"));

  const trap = buildWatchedTokenSafety({
    mint: SCAM_MINT,
    symbol: "TRAP",
    metrics: {
      symbol: "TRAP",
      name: "Trap Coin",
      imageUrl: null,
      priceUsd: 0.001,
      liquidityUsd: 4_200,
      volume24hUsd: 12_000,
      fdvUsd: 900_000,
      coingeckoCoinId: null,
    },
    shieldWarnings: [{ type: "NON_TRANSFERABLE", message: "Frozen", severity: "critical" }],
    roundTrip: {
      mint: SCAM_MINT,
      solIn: 0.1,
      tokensOutRaw: "100000",
      solBack: 0,
      roundTripLossPct: 100,
      buyImpactPct: 2,
      sellImpactPct: null,
      canSell: false,
      honeypotSuspected: true,
      verdict: "HONEYPOT",
      summary: "No sell route",
      routeLabels: [],
      simulatedAt: new Date().toISOString(),
    },
    rwaIssuer: null,
  });
  assert.equal(trap.verdict, "HONEYPOT");
  assert.equal(trap.canSell, false);
});

test("fetchWalletWatchFeed returns empty bundle cleanly when zero valid wallets supplied", async () => {
  const { fetchWalletWatchFeed } = await import("../src/walletWatch.js");
  const res = await fetchWalletWatchFeed({
    wallets: [{ address: "not-a-valid-addr" }],
    network: "mainnet",
  });
  assert.equal(res.cursors.length, 0);
  assert.equal(res.events.length, 0);
});

test("Watch Alerts and Token Inspect share exact single-source-of-truth riskScore & verdict", () => {
  const verifiedMint = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN";
  const benignShield = [{ type: "NOT_VERIFIED_EXTRA", message: "Info note", severity: "info" as const }];
  const metrics = {
    symbol: "JUP",
    name: "Jupiter",
    imageUrl: null,
    priceUsd: 0.85,
    liquidityUsd: 0, // Missing from CG multi-tokens, recovered via Jupiter Tokens v2!
    volume24hUsd: 25_000_000,
    fdvUsd: 8_500_000_000,
    coingeckoCoinId: "jupiter-exchange-solana",
  };
  const jupMeta = {
    mint: verifiedMint,
    symbol: "JUP",
    name: "Jupiter",
    iconUrl: null,
    isVerified: true,
    isStrict: true,
    isStable: false,
    isLst: false,
    isMajor: true,
    tags: ["verified"],
    organicScore: 98,
    organicScoreLabel: "high" as const,
    jupLiquidityUsd: 18_000_000,
    jupMcapUsd: 8_500_000_000,
    holderCount: 400_000,
    isSus: false,
    topHoldersPct: 18,
    devBalancePct: 0,
  };

  const watchSafety = buildWatchedTokenSafety({
    mint: verifiedMint,
    symbol: "JUP",
    metrics,
    shieldWarnings: benignShield,
    roundTrip: null,
    rwaIssuer: null,
    jupMeta,
  });
  const inspectResult = evaluateUnifiedTokenRisk({
    mint: verifiedMint,
    symbol: "JUP",
    priceUsd: 0.85,
    liquidityUsd: 0,
    volume24hUsd: 25_000_000,
    fdvUsd: 8_500_000_000,
    priceChange5m: 0,
    priceChange1h: 0,
    priceChange24h: 0,
    buys1h: 0,
    sells1h: 0,
    poolAgeHours: null,
    hasCoingeckoId: true,
    verifiedRwaIssuer: null,
    jupMeta,
    shieldWarnings: benignShield,
    roundTrip: null,
  });

  assert.equal(watchSafety.riskScore, inspectResult.riskScore);
  assert.equal(watchSafety.riskLevel, inspectResult.riskLevel);
  assert.equal(watchSafety.verdict, "CLEAR");
  assert.equal(inspectResult.riskLevel, "LOW");
});

test("Native SOL System Program alias (11111111111111111111111111111111) normalizes to canonical SOL and never flags High Risk", () => {
  const item = makeHistoryItem({
    kind: "RECEIVE",
    primarySymbol: "SOL",
    primaryMint: "11111111111111111111111111111111",
    primaryDelta: 0.000423,
    primaryUsdValue: null,
    secondaryMint: null,
    secondarySymbol: null,
    secondaryDelta: null,
    protocol: "SPL Transfer",
    counterparty: "2W2qTestSender1111111111111111111111111VJ2G",
  });
  const ev = classifyHistoryItemForWatch(item, { address: WHALE_ADDR, label: "Punch Trader", mode: "ALL_MOVES" }, 140.0);
  assert.ok(ev);
  assert.equal(ev.targetMint, SOL_MINT);
  assert.equal(ev.targetSymbol, "SOL");
  assert.ok(ev.usdValue !== null && ev.usdValue > 0);

  const safety = buildWatchedTokenSafety({
    mint: "11111111111111111111111111111111",
    symbol: "SOL",
    metrics: undefined,
    shieldWarnings: null,
    roundTrip: null,
    rwaIssuer: null,
  });
  assert.equal(safety.verdict, "CLEAR");
  assert.equal(safety.riskScore, 0);
  assert.equal(safety.riskLevel, "LOW");
});
