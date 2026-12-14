import assert from "node:assert/strict";
import test from "node:test";
import {
  LimitOrderValidationError,
  normalizeTriggerOrderRecord,
  validateCreateLimitOrderInput,
} from "../src/jupiterTrigger.js";

const SOL_MINT = "So11111111111111111111111111111111111111112";
const USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const MAKER = "C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB";

test("validateCreateLimitOrderInput rejects same input and output mint", () => {
  assert.throws(
    () =>
      validateCreateLimitOrderInput({
        inputMint: SOL_MINT,
        outputMint: SOL_MINT,
        maker: MAKER,
        makingAmount: "1000000000",
        takingAmount: "1000000000",
      }),
    LimitOrderValidationError
  );
});

test("validateCreateLimitOrderInput rejects zero, negative, or non-integer amounts and past expiry", () => {
  assert.throws(
    () =>
      validateCreateLimitOrderInput({
        inputMint: SOL_MINT,
        outputMint: USDC_MINT,
        maker: MAKER,
        makingAmount: "0",
        takingAmount: "10000000",
      }),
    LimitOrderValidationError
  );
  assert.throws(
    () =>
      validateCreateLimitOrderInput({
        inputMint: SOL_MINT,
        outputMint: USDC_MINT,
        maker: MAKER,
        makingAmount: "100000000",
        takingAmount: "10.5",
      }),
    LimitOrderValidationError
  );
  assert.throws(
    () =>
      validateCreateLimitOrderInput({
        inputMint: SOL_MINT,
        outputMint: USDC_MINT,
        maker: MAKER,
        makingAmount: "100000000",
        takingAmount: "10000000",
        expiredAt: Math.floor(Date.now() / 1000) - 10,
      }),
    LimitOrderValidationError
  );
});

test("validateCreateLimitOrderInput accepts valid order with future expiry", () => {
  const futureSec = Math.floor(Date.now() / 1000) + 3600;
  const out = validateCreateLimitOrderInput({
    inputMint: SOL_MINT,
    outputMint: USDC_MINT,
    maker: MAKER,
    makingAmount: "500000000",
    takingAmount: "50000000",
    expiredAt: futureSec,
  });
  assert.equal(out.makingAmount, "500000000");
  assert.equal(out.takingAmount, "50000000");
  assert.equal(out.expiredAt, String(futureSec));
});

test("normalizeTriggerOrderRecord computes filledPct, triggerRate, and distancePct accurately", () => {
  const meta = new Map([
    [SOL_MINT, { symbol: "SOL", imageUrl: null, decimals: 9, priceUsd: 60 }],
    [USDC_MINT, { symbol: "USDC", imageUrl: null, decimals: 6, priceUsd: 1 }],
  ]);
  const rec = normalizeTriggerOrderRecord(
    {
      orderKey: "Hahqsb58G4uqM8pooE9mSo9jVUKkjXVnsne8QHsLUo3q",
      status: "Open",
      inputMint: SOL_MINT,
      outputMint: USDC_MINT,
      rawMakingAmount: "1000000000",
      rawTakingAmount: "90000000",
      rawRemainingMakingAmount: "750000000",
      rawRemainingTakingAmount: "67500000",
      createdAt: "2026-12-14T00:00:00Z",
      expiredAt: String(Math.floor(Date.now() / 1000) + 86400),
    },
    meta
  );
  assert.ok(rec);
  assert.equal(rec.inputSymbol, "SOL");
  assert.equal(rec.outputSymbol, "USDC");
  assert.equal(rec.makingAmountUi, 1);
  assert.equal(rec.takingAmountUi, 90);
  assert.equal(rec.filledPct, 25);
  assert.equal(rec.triggerRateOutputPerInput, 90);
  assert.equal(rec.liveRateOutputPerInput, 60);
  assert.equal(rec.distancePct, 50);
  assert.equal(rec.status, "Open");
});
