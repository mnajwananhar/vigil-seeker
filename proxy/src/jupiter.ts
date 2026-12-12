import type { RoundTripSimResult, RoundTripVerdict } from "./types.js";

const JUPITER_LITE_API = "https://lite-api.jup.ag/swap/v1";
const SOL_MINT = "So11111111111111111111111111111111111111112";
const LAMPORTS_PER_SOL = 1_000_000_000;

export interface JupiterQuoteSummary {
  inputMint: string;
  outputMint: string;
  inAmount: string;
  outAmount: string;
  priceImpactPct: string;
  slippageBps: number;
  routeLabels: string[];
  rawQuote: Record<string, unknown>;
}

export async function fetchJupiterQuote(params: {
  inputMint: string;
  outputMint: string;
  amountLamports: string;
  slippageBps: number;
}): Promise<JupiterQuoteSummary> {
  const safeSlippage = Math.min(1500, Math.max(10, Math.round(params.slippageBps)));
  const qs = new URLSearchParams({
    inputMint: params.inputMint,
    outputMint: params.outputMint,
    amount: params.amountLamports,
    slippageBps: String(safeSlippage),
  });
  const res = await fetch(`${JUPITER_LITE_API}/quote?${qs.toString()}`, {
    headers: { Accept: "application/json", "User-Agent": "VIGIL-Seeker-Proxy/6.0" },
    signal: AbortSignal.timeout(8_000),
  });
  if (!res.ok) {
    const body = await res.text().catch(() => "");
    throw new Error(`Jupiter quote HTTP ${res.status}: ${body.slice(0, 180)}`);
  }
  const raw = (await res.json()) as Record<string, any>;
  const routePlan: Array<{ swapInfo?: { label?: string } }> = Array.isArray(raw.routePlan)
    ? raw.routePlan
    : [];
  const routeLabels = Array.from(
    new Set(routePlan.map((r) => r.swapInfo?.label).filter((x): x is string => Boolean(x)))
  );
  return {
    inputMint: String(raw.inputMint ?? params.inputMint),
    outputMint: String(raw.outputMint ?? params.outputMint),
    inAmount: String(raw.inAmount ?? params.amountLamports),
    outAmount: String(raw.outAmount ?? "0"),
    priceImpactPct: String(raw.priceImpactPct ?? "0"),
    slippageBps: Number(raw.slippageBps ?? safeSlippage),
    routeLabels,
    rawQuote: raw,
  };
}

export async function buildJupiterSwapTx(params: {
  quoteResponse: Record<string, unknown>;
  userPublicKey: string;
}): Promise<{ swapTransaction: string; lastValidBlockHeight: number }> {
  const res = await fetch(`${JUPITER_LITE_API}/swap`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Accept: "application/json",
      "User-Agent": "VIGIL-Seeker-Proxy/6.0",
    },
    body: JSON.stringify({
      quoteResponse: params.quoteResponse,
      userPublicKey: params.userPublicKey,
      wrapAndUnwrapSol: true,
      dynamicComputeUnitLimit: true,
      prioritizationFeeLamports: "auto",
    }),
    signal: AbortSignal.timeout(12_000),
  });
  if (!res.ok) {
    const body = await res.text().catch(() => "");
    throw new Error(`Jupiter swap build HTTP ${res.status}: ${body.slice(0, 180)}`);
  }
  const json = (await res.json()) as {
    swapTransaction?: string;
    lastValidBlockHeight?: number;
  };
  if (!json.swapTransaction) {
    throw new Error("Jupiter did not return swapTransaction");
  }
  return {
    swapTransaction: json.swapTransaction,
    lastValidBlockHeight: Number(json.lastValidBlockHeight ?? 0),
  };
}

export function classifyRoundTripVerdict(
  canSell: boolean,
  lossPct: number | null
): { verdict: RoundTripVerdict; honeypotSuspected: boolean } {
  if (!canSell) {
    return { verdict: "HONEYPOT", honeypotSuspected: true };
  }
  if (lossPct === null || !Number.isFinite(lossPct)) {
    return { verdict: "UNAVAILABLE", honeypotSuspected: false };
  }
  if (lossPct >= 45) {
    return { verdict: "HONEYPOT", honeypotSuspected: true };
  }
  if (lossPct >= 15) {
    return { verdict: "HIGH_EXIT_LOSS", honeypotSuspected: false };
  }
  if (lossPct >= 5) {
    return { verdict: "ELEVATED_COST", honeypotSuspected: false };
  }
  return { verdict: "CLEAN", honeypotSuspected: false };
}

/**
 * Live Two-Way Round-Trip Exit & Honeypot Simulator:
 * Leg 1: SOL -> Token (e.g. 0.1 SOL)
 * Leg 2: Token -> SOL using exact outAmount from Leg 1
 * Exposes unsellable honeypots, hidden Token-2022 transfer taxes, and thin exit depth.
 */
export async function simulateRoundTrip(
  mint: string,
  solAmount = 0.1
): Promise<RoundTripSimResult> {
  const cleanMint = mint.trim();
  const safeSol = Math.min(5, Math.max(0.01, Number.isFinite(solAmount) ? solAmount : 0.1));
  const nowIso = new Date().toISOString();

  // Native SOL needs no SOL->SOL round-trip
  if (cleanMint === SOL_MINT) {
    return {
      mint: cleanMint,
      solIn: safeSol,
      tokensOutRaw: String(Math.round(safeSol * LAMPORTS_PER_SOL)),
      solBack: safeSol,
      roundTripLossPct: 0,
      buyImpactPct: 0,
      sellImpactPct: 0,
      canSell: true,
      honeypotSuspected: false,
      verdict: "CLEAN",
      summary: "Native SOL is the base settlement asset with zero swap tax.",
      routeLabels: ["Native SOL"],
      simulatedAt: nowIso,
    };
  }

  const lamportsIn = Math.round(safeSol * LAMPORTS_PER_SOL);
  let buyQuote: JupiterQuoteSummary;
  try {
    buyQuote = await fetchJupiterQuote({
      inputMint: SOL_MINT,
      outputMint: cleanMint,
      amountLamports: String(lamportsIn),
      slippageBps: 100,
    });
  } catch {
    return {
      mint: cleanMint,
      solIn: safeSol,
      tokensOutRaw: "0",
      solBack: 0,
      roundTripLossPct: null,
      buyImpactPct: null,
      sellImpactPct: null,
      canSell: false,
      honeypotSuspected: false,
      verdict: "UNAVAILABLE",
      summary: "No active Jupiter swap route found for this mint right now.",
      routeLabels: [],
      simulatedAt: nowIso,
    };
  }

  if (!/^\d+$/.test(buyQuote.outAmount) || BigInt(buyQuote.outAmount) <= 0n) {
    return {
      mint: cleanMint,
      solIn: safeSol,
      tokensOutRaw: "0",
      solBack: 0,
      roundTripLossPct: 100,
      buyImpactPct: Number(buyQuote.priceImpactPct) * 100 || null,
      sellImpactPct: null,
      canSell: false,
      honeypotSuspected: true,
      verdict: "HONEYPOT",
      summary: "Buy quote returned zero output tokens.",
      routeLabels: buyQuote.routeLabels,
      simulatedAt: nowIso,
    };
  }

  // Leg 2: Attempt to sell the exact received token amount right back to SOL
  let sellQuote: JupiterQuoteSummary;
  try {
    sellQuote = await fetchJupiterQuote({
      inputMint: cleanMint,
      outputMint: SOL_MINT,
      amountLamports: buyQuote.outAmount,
      slippageBps: 100,
    });
  } catch {
    return {
      mint: cleanMint,
      solIn: safeSol,
      tokensOutRaw: buyQuote.outAmount,
      solBack: 0,
      roundTripLossPct: 100,
      buyImpactPct: Number((Number(buyQuote.priceImpactPct) * 100).toFixed(2)),
      sellImpactPct: null,
      canSell: false,
      honeypotSuspected: true,
      verdict: "HONEYPOT",
      summary: `Bought with ${safeSol} SOL, but Jupiter found NO sell route back to SOL. Strong honeypot risk.`,
      routeLabels: buyQuote.routeLabels,
      simulatedAt: nowIso,
    };
  }

  const lamportsBack = Number(sellQuote.outAmount);
  const solBack = Number.isFinite(lamportsBack) ? lamportsBack / LAMPORTS_PER_SOL : 0;
  const rawLoss = lamportsIn > 0 ? ((lamportsIn - lamportsBack) / lamportsIn) * 100 : 100;
  const roundTripLossPct = Number(Math.max(0, Math.min(100, rawLoss)).toFixed(2));
  const buyImpactPct = Number((Math.abs(Number(buyQuote.priceImpactPct) || 0) * 100).toFixed(2));
  const sellImpactPct = Number((Math.abs(Number(sellQuote.priceImpactPct) || 0) * 100).toFixed(2));
  const canSell = lamportsBack > 0;
  const { verdict, honeypotSuspected } = classifyRoundTripVerdict(canSell, roundTripLossPct);
  const routeLabels = Array.from(new Set([...buyQuote.routeLabels, ...sellQuote.routeLabels])).slice(0, 4);

  const summary =
    verdict === "HONEYPOT"
      ? `Buying ${safeSol} SOL and selling back loses ${roundTripLossPct.toFixed(1)}%. Do not trade.`
      : verdict === "HIGH_EXIT_LOSS"
        ? `Round-trip test (${safeSol} SOL) returns ${solBack.toFixed(4)} SOL (${roundTripLossPct.toFixed(1)}% exit loss).`
        : verdict === "ELEVATED_COST"
          ? `Round-trip test (${safeSol} SOL) returns ${solBack.toFixed(4)} SOL (${roundTripLossPct.toFixed(1)}% spread/tax).`
          : `Round-trip test (${safeSol} SOL) returns ${solBack.toFixed(4)} SOL (${roundTripLossPct.toFixed(2)}% round-trip cost).`;

  return {
    mint: cleanMint,
    solIn: safeSol,
    tokensOutRaw: buyQuote.outAmount,
    solBack: Number(solBack.toFixed(6)),
    roundTripLossPct,
    buyImpactPct,
    sellImpactPct,
    canSell,
    honeypotSuspected,
    verdict,
    summary,
    routeLabels,
    simulatedAt: nowIso,
  };
}
