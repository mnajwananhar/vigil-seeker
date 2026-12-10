import assert from "node:assert/strict";
import test from "node:test";
import { assessPoolRisk, classifyRiskLevel } from "../src/riskEngine.js";

test("blue-chip deep Solana pool scores LOW risk and high health", () => {
  const result = assessPoolRisk({
    liquidityUsd: 4_800_000,
    volume24hUsd: 9_500_000,
    fdvUsd: 18_000_000,
    priceChange5m: 0.4,
    priceChange1h: 1.8,
    priceChange24h: 4.2,
    buys1h: 220,
    sells1h: 185,
    poolAgeHours: 720,
    hasCoingeckoId: true,
  });

  assert.equal(result.riskLevel, "LOW");
  assert.equal(result.riskScore, 0);
  assert.equal(result.healthScore, 100);
  assert.equal(result.signals[0]?.code, "HEALTHY_POOL");
});

test("fresh thin-liquidity dumping token triggers CRITICAL risk score", () => {
  const result = assessPoolRisk({
    liquidityUsd: 6_200,
    volume24hUsd: 240_000,
    fdvUsd: 1_900_000,
    priceChange5m: -14.5,
    priceChange1h: -42.0,
    priceChange24h: -68.0,
    buys1h: 8,
    sells1h: 44,
    poolAgeHours: 2.3,
    hasCoingeckoId: false,
  });

  assert.equal(result.riskLevel, "CRITICAL");
  assert.equal(result.riskScore, 100);
  assert.equal(result.healthScore, 0);
  const codes = new Set(result.signals.map((s) => s.code));
  assert.ok(codes.has("THIN_LIQUIDITY_CRITICAL"));
  assert.ok(codes.has("FRESH_POOL_CRITICAL"));
  assert.ok(codes.has("FDV_OVERHANG_EXTREME"));
  assert.ok(codes.has("SELL_PRESSURE_SPIKE"));
  assert.ok(codes.has("SHARP_DRAWDOWN"));
});

test("moderate young pool with sell skew scores HIGH risk", () => {
  const result = assessPoolRisk({
    liquidityUsd: 55_000,
    volume24hUsd: 140_000,
    fdvUsd: 1_500_000,
    priceChange5m: -1.1,
    priceChange1h: -4.2,
    priceChange24h: -8.5,
    buys1h: 10,
    sells1h: 20,
    poolAgeHours: 20,
    hasCoingeckoId: false,
  });

  assert.equal(result.riskLevel, "HIGH");
  assert.ok(result.riskScore >= 45 && result.riskScore < 70);
  assert.equal(result.healthScore, 100 - result.riskScore);
});

test("classifyRiskLevel boundaries match specification", () => {
  assert.equal(classifyRiskLevel(0), "LOW");
  assert.equal(classifyRiskLevel(21), "LOW");
  assert.equal(classifyRiskLevel(22), "MODERATE");
  assert.equal(classifyRiskLevel(44), "MODERATE");
  assert.equal(classifyRiskLevel(45), "HIGH");
  assert.equal(classifyRiskLevel(69), "HIGH");
  assert.equal(classifyRiskLevel(70), "CRITICAL");
  assert.equal(classifyRiskLevel(100), "CRITICAL");
});
