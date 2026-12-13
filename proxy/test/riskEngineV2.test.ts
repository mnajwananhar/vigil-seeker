import assert from "node:assert/strict";
import test from "node:test";
import { assessPoolRisk, resolveSolanaAssetArchetype } from "../src/riskEngine.js";
import {
  type JupiterTokenV2Meta,
  buildTransparentSecurityChecks,
} from "../src/securityClients.js";
import { buildWatchedTokenSafety } from "../src/walletWatch.js";

function makeJupMeta(overrides: Partial<JupiterTokenV2Meta> & { mint: string; symbol: string }): JupiterTokenV2Meta {
  return {
    mint: overrides.mint,
    symbol: overrides.symbol,
    name: overrides.name ?? overrides.symbol,
    iconUrl: overrides.iconUrl ?? null,
    isVerified: overrides.isVerified ?? true,
    isStrict: overrides.isStrict ?? false,
    isStable: overrides.isStable ?? false,
    isLst: overrides.isLst ?? false,
    isMajor: overrides.isMajor ?? false,
    tags: overrides.tags ?? ["verified"],
    organicScore: overrides.organicScore ?? 85,
    organicScoreLabel: overrides.organicScoreLabel ?? "high",
    jupLiquidityUsd: overrides.jupLiquidityUsd ?? 10_000_000,
    jupMcapUsd: overrides.jupMcapUsd ?? 100_000_000,
    holderCount: overrides.holderCount ?? 30_000,
    isSus: overrides.isSus ?? false,
    topHoldersPct: overrides.topHoldersPct ?? 55,
    devBalancePct: overrides.devBalancePct ?? 0,
    devMints: overrides.devMints ?? 1,
    mintAuthorityDisabled: overrides.mintAuthorityDisabled ?? null,
    freezeAuthorityDisabled: overrides.freezeAuthorityDisabled ?? null,
  };
}

test("Paxos USDG (Token-2022 regulated stablecoin) scores LOW/Clear with 0 false-positive FAIL checks", () => {
  const usdgMint = "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH";
  const jupMeta = makeJupMeta({
    mint: usdgMint,
    symbol: "USDG",
    name: "Global Dollar",
    isVerified: true,
    isStable: true,
    tags: ["stable", "community", "token-2022", "verified"],
    jupLiquidityUsd: 31_752_647,
    jupMcapUsd: 325_243_474,
    holderCount: 31_251,
    topHoldersPct: 65.88,
  });

  // Even when a single DEX pool reports $3.06M reserve against $2.54B FDV (830x ratio!)
  const poolAssessment = assessPoolRisk({
    tokenAddress: usdgMint,
    symbol: "USDG",
    priceUsd: 1.0002,
    liquidityUsd: 3_066_831,
    volume24hUsd: 14_200_000,
    fdvUsd: 2_542_608_333,
    priceChange5m: 0.01,
    priceChange1h: 0.0,
    priceChange24h: 0.02,
    buys1h: 10,
    sells1h: 35, // 77% arb sell count must NOT penalize a stablecoin!
    poolAgeHours: 4000,
    hasCoingeckoId: true,
    jupMeta,
  });

  assert.equal(poolAssessment.archetype, "VERIFIED_STABLE");
  assert.equal(poolAssessment.riskScore, 0);
  assert.equal(poolAssessment.riskLevel, "LOW");
  assert.ok(poolAssessment.effectiveLiquidityUsd >= 31_000_000);

  const fused = buildTransparentSecurityChecks({
    mint: usdgMint,
    symbol: "USDG",
    liquidityUsd: 23_813_153,
    poolAgeHours: 4000,
    buys1h: 10,
    sells1h: 35,
    cgSecurity: {
      decimals: 6,
      bannerImageUrl: null,
      gtScore: 79.2,
      gtScoreDetails: null,
      mintAuthority: "yes",
      freezeAuthority: "yes",
      isHoneypot: "no",
      holdersCount: 31251,
      top10HolderPct: 66.6,
      devHoldingPct: 0,
      twitterHandle: "global_dollar",
      telegramHandle: null,
      websiteUrl: "https://globaldollar.com",
      tokenProgram: "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
    },
    rugcheck: {
      tokenProgram: "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
      score: 800,
      scoreNormalised: 81,
      lpLockedPct: null,
      risks: [],
      mintAuthorityRisk: true,
      freezeAuthorityRisk: true,
      transferFeeRisk: true,
    },
    shieldWarnings: [
      {
        type: "HAS_PERMANENT_DELEGATE",
        message: "This token's owner has the ability to control this token",
        severity: "critical",
      },
      {
        type: "HAS_FREEZE_AUTHORITY",
        message: "Freeze authority enabled",
        severity: "warning",
      },
      {
        type: "HAS_MINT_AUTHORITY",
        message: "Mint authority enabled",
        severity: "info",
      },
    ],
    roundTrip: {
      mint: usdgMint,
      solIn: 0.1,
      tokensOutRaw: "15000000",
      solBack: 0.09999,
      roundTripLossPct: 0.01,
      buyImpactPct: 0,
      sellImpactPct: 0,
      canSell: true,
      honeypotSuspected: false,
      verdict: "CLEAN",
      summary: "0.01% round-trip cost",
      routeLabels: ["Whirlpool"],
      simulatedAt: new Date().toISOString(),
    },
    isCanonical: false,
    hasCoingeckoId: true,
    jupMeta,
  });

  assert.equal(fused.extraPenalty, 0);
  assert.ok(fused.checks.every((c) => c.status === "PASS"));

  const watchSafety = buildWatchedTokenSafety({
    mint: usdgMint,
    symbol: "USDG",
    metrics: {
      symbol: "USDG",
      name: "Global Dollar",
      imageUrl: null,
      priceUsd: 1.0,
      liquidityUsd: 23_813_153,
      volume24hUsd: 12_000_000,
      fdvUsd: 326_000_000,
      coingeckoCoinId: "global-dollar",
    },
    shieldWarnings: [
      {
        type: "HAS_PERMANENT_DELEGATE",
        message: "Permanent delegate",
        severity: "critical",
      },
    ],
    roundTrip: null,
    rwaIssuer: null,
    jupMeta,
  });
  assert.equal(watchSafety.verdict, "CLEAR");
  assert.equal(watchSafety.riskLevel, "LOW");
});

test("Dynamic brand-new verified stablecoin and depegging stablecoin behave accurately", () => {
  const newStableMint = "NewRegulatedStable1111111111111111111111111";
  const jupMeta = makeJupMeta({
    mint: newStableMint,
    symbol: "XUSD",
    isVerified: true,
    isStable: true,
    tags: ["stable", "verified"],
    jupLiquidityUsd: 2_500_000,
  });

  assert.equal(
    resolveSolanaAssetArchetype({
      tokenAddress: newStableMint,
      hasCoingeckoId: false,
      jupMeta,
    }),
    "VERIFIED_STABLE"
  );

  const healthy = assessPoolRisk({
    tokenAddress: newStableMint,
    symbol: "XUSD",
    priceUsd: 0.9994,
    liquidityUsd: 400_000,
    volume24hUsd: 1_200_000,
    fdvUsd: 90_000_000,
    priceChange5m: 0,
    priceChange1h: 0,
    priceChange24h: 0,
    buys1h: 20,
    sells1h: 20,
    poolAgeHours: 500,
    hasCoingeckoId: true,
    jupMeta,
  });
  assert.equal(healthy.riskLevel, "LOW");
  assert.equal(healthy.riskScore, 0);

  // Severe depeg to $0.88 MUST trigger HIGH risk!
  const depegged = assessPoolRisk({
    tokenAddress: newStableMint,
    symbol: "XUSD",
    priceUsd: 0.88,
    liquidityUsd: 400_000,
    volume24hUsd: 1_200_000,
    fdvUsd: 90_000_000,
    priceChange5m: -4,
    priceChange1h: -11,
    priceChange24h: -12,
    buys1h: 20,
    sells1h: 80,
    poolAgeHours: 500,
    hasCoingeckoId: true,
    jupMeta,
  });
  assert.equal(depegged.riskLevel, "HIGH");
  assert.ok(depegged.signals.some((s) => s.code === "SEVERE_STABLE_DEPEG"));
});

test("Verified LST (JupSOL) and Bridged Major (cbBTC) and CEX+CLMM DeFi (DRIFT) score LOW/Clear", () => {
  const jupSolMint = "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v";
  const jupSolMeta = makeJupMeta({
    mint: jupSolMint,
    symbol: "JupSOL",
    isVerified: true,
    isLst: true,
    isStrict: true,
    tags: ["lst", "strict", "verified"],
    jupLiquidityUsd: 277_118_841,
    holderCount: 34_155,
    topHoldersPct: 57.8,
  });

  const lstRisk = assessPoolRisk({
    tokenAddress: jupSolMint,
    symbol: "JupSOL",
    priceUsd: 165.4,
    liquidityUsd: 472_059,
    volume24hUsd: 2_100_000,
    fdvUsd: 277_462_811,
    priceChange5m: 0.1,
    priceChange1h: 0.4,
    priceChange24h: 2.1,
    buys1h: 40,
    sells1h: 45,
    poolAgeHours: 6000,
    hasCoingeckoId: true,
    jupMeta: jupSolMeta,
  });
  assert.equal(lstRisk.riskLevel, "LOW");
  assert.equal(lstRisk.riskScore, 0);

  const cbBtcMint = "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij";
  const cbBtcMeta = makeJupMeta({
    mint: cbBtcMint,
    symbol: "cbBTC",
    isVerified: true,
    tags: ["verified", "community"],
    jupLiquidityUsd: 16_995_841,
    holderCount: 88_107,
    topHoldersPct: 13.1,
  });
  const cbBtcChecks = buildTransparentSecurityChecks({
    mint: cbBtcMint,
    symbol: "cbBTC",
    liquidityUsd: 5_530_070,
    poolAgeHours: 3500,
    buys1h: 100,
    sells1h: 95,
    cgSecurity: {
      decimals: 8,
      bannerImageUrl: null,
      gtScore: 84.4,
      gtScoreDetails: null,
      mintAuthority: "yes",
      freezeAuthority: "yes",
      isHoneypot: "no",
      holdersCount: 88107,
      top10HolderPct: 52.0,
      devHoldingPct: 0,
      twitterHandle: "coinbase",
      telegramHandle: null,
      websiteUrl: "https://coinbase.com",
    },
    rugcheck: null,
    shieldWarnings: [
      { type: "HAS_MINT_AUTHORITY", message: "Mint authority", severity: "info" },
      { type: "HAS_FREEZE_AUTHORITY", message: "Freeze authority", severity: "warning" },
    ],
    roundTrip: null,
    isCanonical: false,
    hasCoingeckoId: true,
    jupMeta: cbBtcMeta,
  });
  assert.equal(cbBtcChecks.extraPenalty, 0);
  assert.ok(cbBtcChecks.checks.every((c) => c.status === "PASS"));

  // DRIFT: concentrated DEX liquidity ($26.9k) alongside heavy CEX volume -> LOW (score 10), never CRITICAL!
  const driftMint = "DriFtupJYLTosbwoN8koMbEYSx54aFAVLddWsbksjwg7";
  const driftRisk = assessPoolRisk({
    tokenAddress: driftMint,
    symbol: "DRIFT",
    priceUsd: 0.48,
    liquidityUsd: 10_441,
    volume24hUsd: 350_000,
    fdvUsd: 480_000_000,
    priceChange5m: 0,
    priceChange1h: -0.5,
    priceChange24h: 1.2,
    buys1h: 30,
    sells1h: 28,
    poolAgeHours: 5000,
    hasCoingeckoId: true,
    jupMeta: makeJupMeta({
      mint: driftMint,
      symbol: "DRIFT",
      isVerified: true,
      isStrict: true,
      tags: ["defi", "strict", "verified"],
      jupLiquidityUsd: 26_993,
      holderCount: 27_767,
    }),
  });
  assert.equal(driftRisk.riskLevel, "LOW");
  assert.ok(driftRisk.riskScore < 22);
});

test("Spoofed single-sided CLMM impersonator USDGSOL ($99.8M fake reserve, 2 holders) is caught as CRITICAL", () => {
  const fakeUsdgMint = "5n3akDxdwfDrskNER5ejYN2AXuEUAmZvoHKmQrUxUSDG";
  const fakeJupMeta = makeJupMeta({
    mint: fakeUsdgMint,
    symbol: "USDGSOL",
    name: "USDGGlobal Dollar",
    isVerified: false,
    isStable: false,
    tags: ["unknown"],
    organicScore: 0,
    organicScoreLabel: "low",
    jupLiquidityUsd: 0.000015,
    holderCount: 2,
    isSus: true,
    topHoldersPct: 99.9988,
    devMints: 23,
  });

  const res = assessPoolRisk({
    tokenAddress: fakeUsdgMint,
    symbol: "USDGSOL",
    priceUsd: 1.0,
    liquidityUsd: 99_838_118, // Spoofed paper reserve from single-sided CLMM!
    volume24hUsd: 209_000,
    fdvUsd: 99_945_113,
    priceChange5m: 0,
    priceChange1h: 0,
    priceChange24h: 0,
    buys1h: 3,
    sells1h: 3,
    poolAgeHours: 52,
    hasCoingeckoId: false,
    jupMeta: fakeJupMeta,
  });

  assert.equal(res.archetype, "UNVERIFIED");
  assert.equal(res.spoofedLiquidity, true);
  assert.ok(res.effectiveLiquidityUsd < 1);
  assert.equal(res.riskLevel, "CRITICAL");
  assert.ok(res.riskScore >= 90);
  assert.ok(res.signals.some((s) => s.code === "SPOOFED_POOL_LIQUIDITY"));
});
