const JUPITER_LITE_API = "https://lite-api.jup.ag/swap/v1";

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
  const qs = new URLSearchParams({
    inputMint: params.inputMint,
    outputMint: params.outputMint,
    amount: params.amountLamports,
    slippageBps: String(params.slippageBps),
  });
  const res = await fetch(`${JUPITER_LITE_API}/quote?${qs.toString()}`, {
    headers: { Accept: "application/json", "User-Agent": "VIGIL-Seeker-Proxy/3.1" },
    signal: AbortSignal.timeout(10_000),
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
    slippageBps: Number(raw.slippageBps ?? params.slippageBps),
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
      "User-Agent": "VIGIL-Seeker-Proxy/3.1",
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
