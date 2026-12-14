import {
  fetchBatchLivePrices,
  fetchMarketOverview,
  fetchMultiTokenMetrics,
} from "./coingecko.js";
import { fetchJupiterTokensV2Meta } from "./securityClients.js";

const TRIGGER_BASES = [
  "https://lite-api.jup.ag/trigger/v1",
  "https://api.jup.ag/trigger/v1",
];

const BASE58_ADDR = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const POSITIVE_INT_STR = /^[1-9][0-9]{0,24}$/;
const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";

const FALLBACK_TOKEN_META: Record<string, { symbol: string; decimals: number; defaultUsd?: number }> = {
  So11111111111111111111111111111111111111112: { symbol: "SOL", decimals: 9 },
  EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v: { symbol: "USDC", decimals: 6, defaultUsd: 1.0 },
  Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB: { symbol: "USDT", decimals: 6, defaultUsd: 1.0 },
  "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH": { symbol: "USDG", decimals: 6, defaultUsd: 1.0 },
  "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo": { symbol: "PYUSD", decimals: 6, defaultUsd: 1.0 },
  USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA: { symbol: "USDS", decimals: 6, defaultUsd: 1.0 },
  JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN: { symbol: "JUP", decimals: 6 },
  SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3: { symbol: "SKR", decimals: 6 },
  DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263: { symbol: "BONK", decimals: 5 },
  mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So: { symbol: "mSOL", decimals: 9 },
  J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn: { symbol: "JitoSOL", decimals: 9 },
};

export interface LimitOrderBuildResult {
  requestId: string;
  order: string | null;
  transaction: string;
}

export interface LimitOrderExecuteResult {
  signature: string | null;
  status: string;
  error: string | null;
}

export interface EnrichedLimitOrder {
  orderKey: string;
  status: string;
  inputMint: string;
  inputSymbol: string;
  inputImageUrl: string | null;
  inputDecimals: number;
  makingAmountRaw: string;
  makingAmountUi: number;
  remainingMakingAmountUi: number;
  inputPriceUsd: number;
  outputMint: string;
  outputSymbol: string;
  outputImageUrl: string | null;
  outputDecimals: number;
  takingAmountRaw: string;
  takingAmountUi: number;
  remainingTakingAmountUi: number;
  outputPriceUsd: number;
  filledPct: number;
  triggerRateOutputPerInput: number;
  liveRateOutputPerInput: number | null;
  distancePct: number | null;
  createdAtMs: number;
  expiredAtMs: number | null;
  openTx: string | null;
  closeTx: string | null;
}

export interface LimitOrdersListResponse {
  user: string;
  orderStatus: "active" | "history";
  orders: EnrichedLimitOrder[];
  totalItems: number;
  fetchedAt: string;
}

export class LimitOrderValidationError extends Error {
  readonly statusCode: number;
  constructor(message: string, statusCode = 400) {
    super(message);
    this.name = "LimitOrderValidationError";
    this.statusCode = statusCode;
  }
}

export function validateCreateLimitOrderInput(input: {
  inputMint?: string;
  outputMint?: string;
  maker?: string;
  makingAmount?: string;
  takingAmount?: string;
  expiredAt?: string | number | null;
}): {
  inputMint: string;
  outputMint: string;
  maker: string;
  makingAmount: string;
  takingAmount: string;
  expiredAt: string | null;
} {
  const inputMint = String(input.inputMint ?? "").trim();
  const outputMint = String(input.outputMint ?? "").trim();
  const maker = String(input.maker ?? "").trim();
  const makingAmount = String(input.makingAmount ?? "").trim();
  const takingAmount = String(input.takingAmount ?? "").trim();

  if (!BASE58_ADDR.test(inputMint)) {
    throw new LimitOrderValidationError("Invalid inputMint Solana address");
  }
  if (!BASE58_ADDR.test(outputMint)) {
    throw new LimitOrderValidationError("Invalid outputMint Solana address");
  }
  if (inputMint === outputMint) {
    throw new LimitOrderValidationError("Input and output tokens must be different");
  }
  if (!BASE58_ADDR.test(maker)) {
    throw new LimitOrderValidationError("Invalid maker Solana wallet address");
  }
  if (!POSITIVE_INT_STR.test(makingAmount)) {
    throw new LimitOrderValidationError("makingAmount must be a positive integer string");
  }
  if (!POSITIVE_INT_STR.test(takingAmount)) {
    throw new LimitOrderValidationError("takingAmount must be a positive integer string");
  }

  let expiredAt: string | null = null;
  if (input.expiredAt !== undefined && input.expiredAt !== null && String(input.expiredAt).trim() !== "") {
    const rawNum = Number(input.expiredAt);
    const nowSec = Math.floor(Date.now() / 1000);
    if (!Number.isFinite(rawNum) || rawNum <= nowSec + 60) {
      throw new LimitOrderValidationError("expiredAt must be a future Unix timestamp in seconds");
    }
    expiredAt = String(Math.floor(rawNum));
  }

  return { inputMint, outputMint, maker, makingAmount, takingAmount, expiredAt };
}

function parseRawAmountToUi(raw: string, decimals: number): number {
  const clean = String(raw ?? "0").trim();
  if (!/^[0-9]+$/.test(clean)) return 0;
  const num = Number(clean);
  if (!Number.isFinite(num) || num <= 0) return 0;
  return num / Math.pow(10, Math.max(0, Math.min(12, decimals)));
}

function parseTimestampMs(raw: unknown): number | null {
  if (raw === null || raw === undefined || raw === "") return null;
  if (typeof raw === "number" && Number.isFinite(raw)) {
    if (raw <= 0) return null;
    return raw > 1e12 ? Math.floor(raw) : Math.floor(raw * 1000);
  }
  const str = String(raw).trim();
  if (!str) return null;
  if (/^[0-9]+$/.test(str)) {
    const n = Number(str);
    if (!Number.isFinite(n) || n <= 0) return null;
    return n > 1e12 ? Math.floor(n) : Math.floor(n * 1000);
  }
  const parsed = Date.parse(str);
  return Number.isFinite(parsed) && parsed > 0 ? parsed : null;
}

export function normalizeTriggerOrderRecord(
  raw: Record<string, any>,
  metaByMint: Map<string, { symbol: string; imageUrl: string | null; decimals: number; priceUsd: number }>
): EnrichedLimitOrder | null {
  const orderKey = String(raw.orderKey ?? raw.publicKey ?? raw.order ?? "").trim();
  const inputMint = String(raw.inputMint ?? "").trim();
  const outputMint = String(raw.outputMint ?? "").trim();
  if (!orderKey || !inputMint || !outputMint) return null;

  const inMeta = metaByMint.get(inputMint);
  const outMeta = metaByMint.get(outputMint);
  const inFallback = FALLBACK_TOKEN_META[inputMint];
  const outFallback = FALLBACK_TOKEN_META[outputMint];

  const inputDecimals = inMeta?.decimals ?? inFallback?.decimals ?? 6;
  const outputDecimals = outMeta?.decimals ?? outFallback?.decimals ?? 6;
  const inputSymbol = inMeta?.symbol ?? inFallback?.symbol ?? inputMint.slice(0, 4).toUpperCase();
  const outputSymbol = outMeta?.symbol ?? outFallback?.symbol ?? outputMint.slice(0, 4).toUpperCase();
  const inputPriceUsd = inMeta?.priceUsd ?? inFallback?.defaultUsd ?? 0;
  const outputPriceUsd = outMeta?.priceUsd ?? outFallback?.defaultUsd ?? 0;

  const makingRaw = String(raw.rawMakingAmount ?? raw.makingAmount ?? "0");
  const takingRaw = String(raw.rawTakingAmount ?? raw.takingAmount ?? "0");
  const remMakingRaw = String(raw.rawRemainingMakingAmount ?? raw.remainingMakingAmount ?? makingRaw);
  const remTakingRaw = String(raw.rawRemainingTakingAmount ?? raw.remainingTakingAmount ?? takingRaw);

  const makingAmountUi = Number.isFinite(Number(raw.makingAmount)) && raw.rawMakingAmount
    ? Number(raw.makingAmount)
    : parseRawAmountToUi(makingRaw, inputDecimals);
  const takingAmountUi = Number.isFinite(Number(raw.takingAmount)) && raw.rawTakingAmount
    ? Number(raw.takingAmount)
    : parseRawAmountToUi(takingRaw, outputDecimals);
  const remainingMakingAmountUi = Number.isFinite(Number(raw.remainingMakingAmount)) && raw.rawRemainingMakingAmount
    ? Number(raw.remainingMakingAmount)
    : parseRawAmountToUi(remMakingRaw, inputDecimals);
  const remainingTakingAmountUi = Number.isFinite(Number(raw.remainingTakingAmount)) && raw.rawRemainingTakingAmount
    ? Number(raw.remainingTakingAmount)
    : parseRawAmountToUi(remTakingRaw, outputDecimals);

  const filledPct =
    makingAmountUi > 0
      ? Math.max(0, Math.min(100, ((makingAmountUi - remainingMakingAmountUi) / makingAmountUi) * 100))
      : 0;
  const triggerRateOutputPerInput = makingAmountUi > 0 ? takingAmountUi / makingAmountUi : 0;
  const liveRateOutputPerInput =
    inputPriceUsd > 0 && outputPriceUsd > 0 ? inputPriceUsd / outputPriceUsd : null;
  const distancePct =
    liveRateOutputPerInput && liveRateOutputPerInput > 0 && triggerRateOutputPerInput > 0
      ? ((triggerRateOutputPerInput - liveRateOutputPerInput) / liveRateOutputPerInput) * 100
      : null;

  const rawStatus = String(raw.status ?? "Open").trim();
  const expiredAtMs = parseTimestampMs(raw.expiredAt);
  const status =
    rawStatus.toLowerCase() === "open" && expiredAtMs !== null && expiredAtMs < Date.now()
      ? "Expired"
      : rawStatus || "Open";

  return {
    orderKey,
    status,
    inputMint,
    inputSymbol,
    inputImageUrl: inMeta?.imageUrl ?? null,
    inputDecimals,
    makingAmountRaw: makingRaw,
    makingAmountUi,
    remainingMakingAmountUi,
    inputPriceUsd,
    outputMint,
    outputSymbol,
    outputImageUrl: outMeta?.imageUrl ?? null,
    outputDecimals,
    takingAmountRaw: takingRaw,
    takingAmountUi,
    remainingTakingAmountUi,
    outputPriceUsd,
    filledPct,
    triggerRateOutputPerInput,
    liveRateOutputPerInput,
    distancePct,
    createdAtMs: parseTimestampMs(raw.createdAt) ?? Date.now(),
    expiredAtMs,
    openTx: typeof raw.openTx === "string" && raw.openTx.length > 20 ? raw.openTx : null,
    closeTx: typeof raw.closeTx === "string" && raw.closeTx.length > 20 ? raw.closeTx : null,
  };
}

export async function createJupiterLimitOrder(rawInput: {
  inputMint?: string;
  outputMint?: string;
  maker?: string;
  makingAmount?: string;
  takingAmount?: string;
  expiredAt?: string | number | null;
}): Promise<LimitOrderBuildResult> {
  const valid = validateCreateLimitOrderInput(rawInput);
  const paramsObj: Record<string, string> = {
    makingAmount: valid.makingAmount,
    takingAmount: valid.takingAmount,
  };
  if (valid.expiredAt) {
    paramsObj.expiredAt = valid.expiredAt;
  }

  const payload = JSON.stringify({
    inputMint: valid.inputMint,
    outputMint: valid.outputMint,
    maker: valid.maker,
    payer: valid.maker,
    params: paramsObj,
    computeUnitPrice: "auto",
  });

  let lastErr: Error | null = null;
  for (const base of TRIGGER_BASES) {
    try {
      const res = await fetch(`${base}/createOrder`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.2",
        },
        body: payload,
        signal: AbortSignal.timeout(12_000),
      });
      const json = (await res.json().catch(() => ({}))) as {
        code?: number;
        error?: string;
        requestId?: string;
        order?: string;
        transaction?: string;
      };
      if (!res.ok || !json.transaction) {
        const msg = json.error?.trim() || `Jupiter Trigger HTTP ${res.status}`;
        if (res.status >= 400 && res.status < 500) {
          throw new LimitOrderValidationError(msg, res.status);
        }
        lastErr = new Error(msg);
        continue;
      }
      return {
        requestId: String(json.requestId ?? ""),
        order: json.order ? String(json.order) : null,
        transaction: String(json.transaction),
      };
    } catch (err) {
      if (err instanceof LimitOrderValidationError) throw err;
      lastErr = err instanceof Error ? err : new Error(String(err));
    }
  }
  throw lastErr ?? new Error("Jupiter Trigger createOrder unavailable");
}

export async function cancelJupiterLimitOrder(rawInput: {
  maker?: string;
  order?: string;
}): Promise<LimitOrderBuildResult> {
  const maker = String(rawInput.maker ?? "").trim();
  const order = String(rawInput.order ?? "").trim();
  if (!BASE58_ADDR.test(maker)) {
    throw new LimitOrderValidationError("Invalid maker wallet address");
  }
  if (!BASE58_ADDR.test(order)) {
    throw new LimitOrderValidationError("Invalid limit order key");
  }

  const payload = JSON.stringify({
    maker,
    order,
    computeUnitPrice: "auto",
  });

  let lastErr: Error | null = null;
  for (const base of TRIGGER_BASES) {
    try {
      const res = await fetch(`${base}/cancelOrder`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.2",
        },
        body: payload,
        signal: AbortSignal.timeout(12_000),
      });
      const json = (await res.json().catch(() => ({}))) as {
        error?: string;
        requestId?: string;
        transaction?: string;
      };
      if (!res.ok || !json.transaction) {
        const msg = json.error?.trim() || `Jupiter Trigger cancel HTTP ${res.status}`;
        if (res.status >= 400 && res.status < 500) {
          throw new LimitOrderValidationError(msg, res.status);
        }
        lastErr = new Error(msg);
        continue;
      }
      return {
        requestId: String(json.requestId ?? ""),
        order,
        transaction: String(json.transaction),
      };
    } catch (err) {
      if (err instanceof LimitOrderValidationError) throw err;
      lastErr = err instanceof Error ? err : new Error(String(err));
    }
  }
  throw lastErr ?? new Error("Jupiter Trigger cancelOrder unavailable");
}

export async function executeJupiterLimitOrderTx(rawInput: {
  signedTransaction?: string;
  requestId?: string;
}): Promise<LimitOrderExecuteResult> {
  const signedTransaction = String(rawInput.signedTransaction ?? "").trim();
  const requestId = String(rawInput.requestId ?? "").trim();
  if (signedTransaction.length < 64) {
    throw new LimitOrderValidationError("Missing signedTransaction payload");
  }
  if (!requestId) {
    throw new LimitOrderValidationError("Missing requestId");
  }

  const payload = JSON.stringify({ signedTransaction, requestId });
  let lastErr: Error | null = null;
  for (const base of TRIGGER_BASES) {
    try {
      const res = await fetch(`${base}/execute`, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.2",
        },
        body: payload,
        signal: AbortSignal.timeout(15_000),
      });
      const json = (await res.json().catch(() => ({}))) as {
        signature?: string;
        status?: string;
        error?: string;
      };
      if (!res.ok && !json.signature) {
        const msg = json.error?.trim() || `Jupiter Trigger execute HTTP ${res.status}`;
        if (res.status >= 400 && res.status < 500) {
          throw new LimitOrderValidationError(msg, res.status);
        }
        lastErr = new Error(msg);
        continue;
      }
      return {
        signature: json.signature ? String(json.signature) : null,
        status: String(json.status ?? (json.signature ? "Success" : "Failed")),
        error: json.error ? String(json.error) : null,
      };
    } catch (err) {
      if (err instanceof LimitOrderValidationError) throw err;
      lastErr = err instanceof Error ? err : new Error(String(err));
    }
  }
  throw lastErr ?? new Error("Jupiter Trigger execute unavailable");
}

export async function fetchJupiterLimitOrders(
  user: string,
  orderStatus: "active" | "history" = "active"
): Promise<LimitOrdersListResponse> {
  const cleanUser = user.trim();
  if (!BASE58_ADDR.test(cleanUser)) {
    throw new LimitOrderValidationError("Invalid Solana wallet address");
  }

  let rawOrders: Record<string, any>[] = [];
  let totalItems = 0;
  let fetched = false;
  let lastErr: Error | null = null;

  for (const base of TRIGGER_BASES) {
    try {
      const qs = new URLSearchParams({
        user: cleanUser,
        orderStatus,
        page: "1",
      });
      const res = await fetch(`${base}/getTriggerOrders?${qs.toString()}`, {
        headers: {
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.2",
        },
        signal: AbortSignal.timeout(10_000),
      });
      if (!res.ok) {
        lastErr = new Error(`Jupiter Trigger orders HTTP ${res.status}`);
        continue;
      }
      const json = (await res.json()) as {
        orders?: Record<string, any>[];
        totalItems?: number;
      };
      rawOrders = Array.isArray(json.orders) ? json.orders : [];
      totalItems = Number(json.totalItems ?? rawOrders.length);
      fetched = true;
      break;
    } catch (err) {
      lastErr = err instanceof Error ? err : new Error(String(err));
    }
  }

  if (!fetched) {
    throw lastErr ?? new Error("Could not load Jupiter Trigger orders");
  }

  const mintSet = new Set<string>();
  for (const o of rawOrders) {
    if (typeof o.inputMint === "string" && BASE58_ADDR.test(o.inputMint)) mintSet.add(o.inputMint);
    if (typeof o.outputMint === "string" && BASE58_ADDR.test(o.outputMint)) mintSet.add(o.outputMint);
  }
  const mints = Array.from(mintSet).slice(0, 30);

  const metaByMint = new Map<
    string,
    { symbol: string; imageUrl: string | null; decimals: number; priceUsd: number }
  >();

  if (mints.length > 0) {
    const [marketRes, metricsMap, jupMetaMap, livePrices] = await Promise.all([
      fetchMarketOverview().catch(() => null),
      fetchMultiTokenMetrics(mints).catch(() => new Map()),
      fetchJupiterTokensV2Meta(mints).catch(() => new Map()),
      fetchBatchLivePrices(mints).catch(() => ({
        prices: {} as Record<string, { priceUsd: number; change24h: number | null }>,
      })),
    ]);
    const solPrice = marketRes?.data.solPriceUsd ?? 0;
    const solImg = marketRes?.data.solImageUrl ?? null;

    for (const mint of mints) {
      if (mint === NATIVE_SOL_MINT) {
        metaByMint.set(mint, {
          symbol: "SOL",
          imageUrl: solImg,
          decimals: 9,
          priceUsd: solPrice,
        });
        continue;
      }
      const m = metricsMap.get(mint);
      const j = jupMetaMap.get(mint);
      const lp = livePrices.prices?.[mint]?.priceUsd ?? 0;
      const fb = FALLBACK_TOKEN_META[mint];
      const priceUsd = (lp > 0 ? lp : 0) || (m && m.priceUsd > 0 ? m.priceUsd : 0) || fb?.defaultUsd || 0;
      metaByMint.set(mint, {
        symbol: m?.symbol || j?.symbol || fb?.symbol || mint.slice(0, 4).toUpperCase(),
        imageUrl: m?.imageUrl ?? j?.iconUrl ?? null,
        decimals: m?.decimals ?? fb?.decimals ?? 6,
        priceUsd,
      });
    }
  }

  const orders = rawOrders
    .map((r) => normalizeTriggerOrderRecord(r, metaByMint))
    .filter((x): x is EnrichedLimitOrder => x !== null);

  return {
    user: cleanUser,
    orderStatus,
    orders,
    totalItems,
    fetchedAt: new Date().toISOString(),
  };
}
