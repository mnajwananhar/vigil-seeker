import assert from "node:assert/strict";
import test from "node:test";
import { classifyRoundTripVerdict } from "../src/jupiter.js";
import { buildTransparentSecurityChecks } from "../src/securityClients.js";
import { normalizeSubscribedMints, parseCoinGeckoG1Tick } from "../src/wsRelay.js";

test("classifyRoundTripVerdict flags unsellable and >=45% exit loss as HONEYPOT", () => {
  assert.deepEqual(classifyRoundTripVerdict(false, 100), {
    verdict: "HONEYPOT",
    honeypotSuspected: true,
  });
  assert.deepEqual(classifyRoundTripVerdict(true, 48.5), {
    verdict: "HONEYPOT",
    honeypotSuspected: true,
  });
  assert.deepEqual(classifyRoundTripVerdict(true, 22.0), {
    verdict: "HIGH_EXIT_LOSS",
    honeypotSuspected: false,
  });
  assert.deepEqual(classifyRoundTripVerdict(true, 7.2), {
    verdict: "ELEVATED_COST",
    honeypotSuspected: false,
  });
  assert.deepEqual(classifyRoundTripVerdict(true, 0.45), {
    verdict: "CLEAN",
    honeypotSuspected: false,
  });
});

test("buildTransparentSecurityChecks fuses mint/freeze, honeypot, liquidity, and Jupiter Shield", () => {
  const { checks, extraPenalty } = buildTransparentSecurityChecks({
    mint: "FakeScamMint1111111111111111111111111111111",
    symbol: "SCAM",
    liquidityUsd: 8_500,
    poolAgeHours: 1.5,
    buys1h: 4,
    sells1h: 30,
    cgSecurity: {
      decimals: 6,
      bannerImageUrl: null,
      gtScore: 15,
      gtScoreDetails: null,
      mintAuthority: "yes",
      freezeAuthority: "yes",
      isHoneypot: "yes",
      holdersCount: 120,
      top10HolderPct: 78.4,
      devHoldingPct: 25,
      twitterHandle: null,
      telegramHandle: null,
      websiteUrl: null,
    },
    rugcheck: {
      tokenProgram: "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb",
      score: 12000,
      scoreNormalised: 95,
      lpLockedPct: 0,
      risks: [{ name: "Mint Authority", description: "Active", level: "danger", value: "", score: 500 }],
      mintAuthorityRisk: true,
      freezeAuthorityRisk: true,
      transferFeeRisk: true,
    },
    shieldWarnings: [
      { type: "NON_TRANSFERABLE", message: "Token cannot be transferred", severity: "critical" },
    ],
    roundTrip: {
      mint: "FakeScamMint1111111111111111111111111111111",
      solIn: 0.1,
      tokensOutRaw: "1000000",
      solBack: 0,
      roundTripLossPct: 100,
      buyImpactPct: 1.2,
      sellImpactPct: null,
      canSell: false,
      honeypotSuspected: true,
      verdict: "HONEYPOT",
      summary: "No sell route back to SOL.",
      routeLabels: ["Raydium"],
      simulatedAt: new Date().toISOString(),
    },
    isCanonical: false,
  });

  assert.ok(extraPenalty >= 80, `Expected severe penalty, got ${extraPenalty}`);
  assert.equal(checks.find((c) => c.id === "mint_authority")?.status, "FAIL");
  assert.equal(checks.find((c) => c.id === "freeze_authority")?.status, "FAIL");
  assert.equal(checks.find((c) => c.id === "roundtrip_exit")?.status, "FAIL");
  assert.equal(checks.find((c) => c.id === "liquidity")?.status, "FAIL");
  assert.equal(checks.find((c) => c.id === "jupiter_shield")?.status, "FAIL");
});

test("wsRelay mint validation filters invalid addresses and caps at 80", () => {
  const valid = "So11111111111111111111111111111111111111112";
  const jup = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN";
  const out = normalizeSubscribedMints([valid, "bad!", "", "0x1234", valid, jup]);
  assert.deepEqual(out, [valid, jup]);
});

test("wsRelay parseCoinGeckoG1Tick parses valid G1 packet and ignores control frames", () => {
  assert.equal(parseCoinGeckoG1Tick({ code: 3000, message: "Connection established" }), null);
  const tick = parseCoinGeckoG1Tick({
    c: "G1",
    n: "solana",
    ta: "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
    p: 0.425,
    pp: 3.12,
    v: 15_000_000,
    m: 2_500_000,
    t: 1734000000,
  });
  assert.ok(tick);
  assert.equal(tick.mint, "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN");
  assert.equal(tick.priceUsd, 0.425);
  assert.equal(tick.change24h, 3.12);
});
