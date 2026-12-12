import { assessPoolRisk, classifyRiskLevel } from "./riskEngine.js";
import { getEnv } from "./runtimeEnv.js";
import type {
  MarketOverview,
  OhlcvPoint,
  PoolRadarItem,
  RadarResponse,
  TokenAuditResponse,
} from "./types.js";

const ATTRIBUTION = "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal";

interface CacheEntry<T> {
  value: T;
  expiresAt: number;
}

const cache = new Map<string, CacheEntry<unknown>>();

function getConfig() {
  const apiKey = (getEnv("COINGECKO_API_KEY") ?? "").trim();
  const rawTier = (getEnv("COINGECKO_TIER") ?? "public").trim().toLowerCase();
  const tier = apiKey ? (rawTier === "pro" ? "pro" : "demo") : "public";
  const cacheTtlMs = Number(getEnv("CACHE_TTL_MS") ?? 45_000);
  return { apiKey, tier, cacheTtlMs };
}

async function fetchJson<T>(url: string, headers: Record<string, string> = {}): Promise<T> {
  const res = await fetch(url, {
    headers: {
      Accept: "application/json",
      "User-Agent": "VIGIL-Seeker-Proxy/2.0",
      ...headers,
    },
    signal: AbortSignal.timeout(12_000),
  });
  if (!res.ok) {
    const body = await res.text().catch(() => "");
    throw new Error(`Upstream HTTP ${res.status} for ${url}: ${body.slice(0, 180)}`);
  }
  return (await res.json()) as T;
}

async function withCache<T>(key: string, fetcher: () => Promise<T>): Promise<{ data: T; cached: boolean }> {
  const now = Date.now();
  const existing = cache.get(key) as CacheEntry<T> | undefined;
  if (existing && existing.expiresAt > now) {
    return { data: existing.value, cached: true };
  }
  try {
    const value = await fetcher();
    const { cacheTtlMs } = getConfig();
    cache.set(key, { value, expiresAt: now + cacheTtlMs });
    return { data: value, cached: false };
  } catch (err) {
    if (existing) {
      return { data: existing.value, cached: true };
    }
    throw err;
  }
}

export function buildCoinGeckoRequest(path: string): { url: string; headers: Record<string, string> } {
  const { apiKey, tier } = getConfig();
  if (tier === "pro" && apiKey) {
    return {
      url: `https://pro-api.coingecko.com/api/v3${path}`,
      headers: { "x-cg-pro-api-key": apiKey },
    };
  }
  const headers: Record<string, string> = {};
  if (tier === "demo" && apiKey) {
    headers["x-cg-demo-api-key"] = apiKey;
  }
  return {
    url: `https://api.coingecko.com/api/v3${path}`,
    headers,
  };
}

export function buildOnchainRequest(path: string): { url: string; headers: Record<string, string> } {
  const { apiKey, tier } = getConfig();
  if (tier === "pro" && apiKey) {
    return {
      url: `https://pro-api.coingecko.com/api/v3/onchain${path}`,
      headers: { "x-cg-pro-api-key": apiKey },
    };
  }
  return {
    url: `https://api.geckoterminal.com/api/v2${path}`,
    headers: {},
  };
}

function resolveLogoUrl(rawUrl: unknown, tokenAddress: string): string | null {
  const s = typeof rawUrl === "string" ? rawUrl.trim() : "";
  if (s.startsWith("https://coin-images.coingecko.com/")) {
    return s;
  }
  if (tokenAddress && /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(tokenAddress)) {
    return `https://dd.dexscreener.com/ds-data/tokens/solana/${tokenAddress}.png`;
  }
  if (s.startsWith("http://") || s.startsWith("https://")) {
    return s;
  }
  return null;
}

function toNum(v: unknown, fallback = 0): number {
  const n = Number(v);
  return Number.isFinite(n) ? n : fallback;
}

function synthSparkline(currentPrice: number, change24h: number, change1h: number, change5m: number): number[] {
  if (currentPrice <= 0) return [1, 1, 1, 1, 1, 1, 1, 1];
  const p24 = currentPrice / (1 + change24h / 100 || 1);
  const p1 = currentPrice / (1 + change1h / 100 || 1);
  const p5 = currentPrice / (1 + change5m / 100 || 1);
  const mid1 = p24 + (p1 - p24) * 0.25;
  const mid2 = p24 + (p1 - p24) * 0.55;
  const mid3 = p24 + (p1 - p24) * 0.8;
  const mid4 = p1 + (p5 - p1) * 0.5;
  return [p24, mid1, mid2, mid3, p1, mid4, p5, currentPrice].map((x) =>
    Number.isFinite(x) && x > 0 ? x : currentPrice
  );
}

interface RawGtResource {
  id: string;
  type: string;
  attributes: Record<string, any>;
  relationships?: Record<string, any>;
}

function parsePoolResource(
  pool: RawGtResource,
  includedTokens: Map<string, RawGtResource>,
  includedDexes: Map<string, RawGtResource>
): PoolRadarItem {
  const attr = pool.attributes ?? {};
  const baseTokenId: string | undefined = pool.relationships?.base_token?.data?.id;
  const dexId: string | undefined = pool.relationships?.dex?.data?.id;
  const tokenRes = baseTokenId ? includedTokens.get(baseTokenId) : undefined;
  const dexRes = dexId ? includedDexes.get(dexId) : undefined;

  const tokenAddress =
    tokenRes?.attributes?.address ??
    (baseTokenId?.startsWith("solana_") ? baseTokenId.slice("solana_".length) : attr.address ?? "");

  const rawName: string = attr.name ?? "UNKNOWN / SOL";
  const inferredSymbol = rawName.split("/")[0]?.trim() || "TOKEN";
  const symbol: string = tokenRes?.attributes?.symbol ?? inferredSymbol;
  const name: string = tokenRes?.attributes?.name ?? rawName;
  const dexName: string = dexRes?.attributes?.name ?? dexId ?? "Solana DEX";
  const coingeckoCoinId: string | null = tokenRes?.attributes?.coingecko_coin_id ?? null;
  const imageUrl: string | null = resolveLogoUrl(tokenRes?.attributes?.image_url, tokenAddress);

  const priceUsd = toNum(attr.base_token_price_usd);
  const priceChange5m = toNum(attr.price_change_percentage?.m5);
  const priceChange1h = toNum(attr.price_change_percentage?.h1);
  const priceChange24h = toNum(attr.price_change_percentage?.h24);
  const liquidityUsd = toNum(attr.reserve_in_usd);
  const volume24hUsd = toNum(attr.volume_usd?.h24);
  const fdvUsd = toNum(attr.fdv_usd ?? attr.market_cap_usd);
  const buys1h = toNum(attr.transactions?.h1?.buys);
  const sells1h = toNum(attr.transactions?.h1?.sells);

  let poolAgeHours: number | null = null;
  if (typeof attr.pool_created_at === "string") {
    const createdMs = Date.parse(attr.pool_created_at);
    if (Number.isFinite(createdMs)) {
      poolAgeHours = Math.max(0, (Date.now() - createdMs) / 3_600_000);
    }
  }

  const assessment = assessPoolRisk({
    tokenAddress,
    symbol,
    liquidityUsd,
    volume24hUsd,
    fdvUsd,
    priceChange5m,
    priceChange1h,
    priceChange24h,
    buys1h,
    sells1h,
    poolAgeHours,
    hasCoingeckoId: Boolean(coingeckoCoinId),
  });

  return {
    id: pool.id,
    poolAddress: attr.address ?? "",
    tokenAddress,
    symbol,
    name,
    dexName,
    priceUsd,
    priceChange5m,
    priceChange1h,
    priceChange24h,
    liquidityUsd,
    volume24hUsd,
    fdvUsd,
    buys1h,
    sells1h,
    poolAgeHours,
    sparkline: synthSparkline(priceUsd, priceChange24h, priceChange1h, priceChange5m),
    riskScore: assessment.riskScore,
    healthScore: assessment.healthScore,
    riskLevel: assessment.riskLevel,
    signals: assessment.signals,
    coingeckoCoinId,
    imageUrl,
  };
}

export async function fetchMarketOverview(): Promise<{ data: MarketOverview; cached: boolean }> {
  return withCache<MarketOverview>("market_overview", async () => {
    const req = buildCoinGeckoRequest(
      "/coins/markets?vs_currency=usd&ids=solana,jupiter-exchange-solana,bonk,seeker&sparkline=true&price_change_percentage=24h"
    );
    const list = await fetchJson<Array<Record<string, any>>>(req.url, req.headers);
    const byId = new Map(list.map((c) => [String(c.id), c]));
    const sol = byId.get("solana");
    const jup = byId.get("jupiter-exchange-solana");
    const bonk = byId.get("bonk");
    const skr = byId.get("seeker");

    const rawSpark: number[] = Array.isArray(sol?.sparkline_in_7d?.price)
      ? sol.sparkline_in_7d.price.filter((x: unknown) => typeof x === "number" && Number.isFinite(x))
      : [];
    const step = Math.max(1, Math.floor(rawSpark.length / 24));
    const solSparkline7d = rawSpark.filter((_, i) => i % step === 0).slice(-24);

    return {
      solPriceUsd: toNum(sol?.current_price),
      solChange24h: toNum(sol?.price_change_percentage_24h),
      solMarketCapUsd: toNum(sol?.market_cap),
      solVolume24hUsd: toNum(sol?.total_volume),
      solSparkline7d,
      skrPriceUsd: skr ? toNum(skr.current_price) : null,
      skrChange24h: skr ? toNum(skr.price_change_percentage_24h) : null,
      jupPriceUsd: jup ? toNum(jup.current_price) : null,
      jupChange24h: jup ? toNum(jup.price_change_percentage_24h) : null,
      bonkPriceUsd: bonk ? toNum(bonk.current_price) : null,
      bonkChange24h: bonk ? toNum(bonk.price_change_percentage_24h) : null,
      solImageUrl: typeof sol?.image === "string" ? sol.image : null,
      skrImageUrl: typeof skr?.image === "string" ? skr.image : null,
      jupImageUrl: typeof jup?.image === "string" ? jup.image : null,
      bonkImageUrl: typeof bonk?.image === "string" ? bonk.image : null,
      updatedAt: new Date().toISOString(),
      source: getConfig().tier,
      attribution: ATTRIBUTION,
    };
  });
}

export async function fetchSolanaRadar(): Promise<RadarResponse> {
  const [marketResult, poolsResult] = await Promise.all([
    fetchMarketOverview(),
    withCache<PoolRadarItem[]>("solana_trending_pools", async () => {
      const req = buildOnchainRequest("/networks/solana/trending_pools?include=base_token,dex&page=1");
      const json = await fetchJson<{ data?: RawGtResource[]; included?: RawGtResource[] }>(
        req.url,
        req.headers
      );
      const includedTokens = new Map<string, RawGtResource>();
      const includedDexes = new Map<string, RawGtResource>();
      for (const item of json.included ?? []) {
        if (item.type === "token") includedTokens.set(item.id, item);
        if (item.type === "dex") includedDexes.set(item.id, item);
      }
      return (json.data ?? [])
        .slice(0, 18)
        .map((p) => parsePoolResource(p, includedTokens, includedDexes));
    }),
  ]);

  return {
    market: marketResult.data,
    pools: poolsResult.data,
    fetchedAt: new Date().toISOString(),
    cached: marketResult.cached && poolsResult.cached,
    dataTier: getConfig().tier,
    attribution: ATTRIBUTION,
  };
}

async function fetchCoinGeckoSimplePrice(coinId: string): Promise<number | null> {
  try {
    const { data } = await withCache<number | null>(`cg_spot_${coinId}`, async () => {
      const req = buildCoinGeckoRequest(`/simple/price?ids=${encodeURIComponent(coinId)}&vs_currencies=usd`);
      const json = await fetchJson<Record<string, { usd?: number }>>(req.url, req.headers);
      const p = json[coinId]?.usd;
      return typeof p === "number" && Number.isFinite(p) && p > 0 ? p : null;
    });
    return data;
  } catch {
    return null;
  }
}

export async function fetchTokenAudit(
  tokenAddress: string,
  timeframe: "1h" | "24h" | "7d" = "24h"
): Promise<TokenAuditResponse> {
  const clean = tokenAddress.trim();
  const { data } = await withCache<TokenAuditResponse>(`token_audit_${clean}_${timeframe}`, async () => {
    const req = buildOnchainRequest(
      `/networks/solana/tokens/${encodeURIComponent(clean)}?include=top_pools`
    );
    const json = await fetchJson<{ data?: RawGtResource; included?: RawGtResource[] }>(
      req.url,
      req.headers
    );
    const tokenRes = json.data;
    if (!tokenRes) {
      throw new Error(`Token ${clean} not found on Solana DEX pools`);
    }
    const tokenMap = new Map<string, RawGtResource>([[tokenRes.id, tokenRes]]);
    const dexMap = new Map<string, RawGtResource>();
    const topPools = (json.included ?? [])
      .filter((x) => x.type === "pool")
      .map((p) => parsePoolResource(p, tokenMap, dexMap));

    const primaryPool = topPools[0];
    let ohlcvPoints: OhlcvPoint[] = [];
    if (primaryPool?.poolAddress) {
      try {
        const tfSpec =
          timeframe === "1h"
            ? "minute?aggregate=5&limit=14"
            : timeframe === "7d"
              ? "hour?aggregate=4&limit=42"
              : "hour?aggregate=1&limit=24";
        const ohlcvReq = buildOnchainRequest(
          `/networks/solana/pools/${encodeURIComponent(primaryPool.poolAddress)}/ohlcv/${tfSpec}`
        );
        const ohlcvJson = await fetchJson<{
          data?: { attributes?: { ohlcv_list?: number[][] } };
        }>(ohlcvReq.url, ohlcvReq.headers);
        const rows = ohlcvJson.data?.attributes?.ohlcv_list ?? [];
        if (rows.length >= 2) {
          ohlcvPoints = rows
            .slice()
            .reverse()
            .map((r) => ({ ts: toNum(r[0]), close: toNum(r[4]) }))
            .filter((p) => p.close > 0);
        }
      } catch {
        // Fallback to sparkline below
      }
    }

    const totalLiquidityUsd = topPools.reduce((acc, p) => acc + p.liquidityUsd, 0);
    const volume24hUsd =
      toNum(tokenRes.attributes?.volume_usd?.h24) ||
      topPools.reduce((acc, p) => acc + p.volume24hUsd, 0);
    const priceUsd = toNum(tokenRes.attributes?.price_usd) || primaryPool?.priceUsd || 0;
    const fdvUsd = toNum(tokenRes.attributes?.fdv_usd) || primaryPool?.fdvUsd || 0;
    const cgId: string | null = tokenRes.attributes?.coingecko_coin_id ?? null;

    // Cross-source CoinGecko Global Spot vs Solana DEX Pool Execution Spread
    const coingeckoGlobalPriceUsd = cgId ? await fetchCoinGeckoSimplePrice(cgId) : null;
    const dexSpreadPct =
      coingeckoGlobalPriceUsd && coingeckoGlobalPriceUsd > 0 && priceUsd > 0
        ? Number((((priceUsd - coingeckoGlobalPriceUsd) / coingeckoGlobalPriceUsd) * 100).toFixed(2))
        : null;

    const assessment = assessPoolRisk({
      tokenAddress: clean,
      symbol: tokenRes.attributes?.symbol ?? primaryPool?.symbol,
      liquidityUsd: totalLiquidityUsd || primaryPool?.liquidityUsd || 0,
      volume24hUsd,
      fdvUsd,
      priceChange5m: primaryPool?.priceChange5m ?? 0,
      priceChange1h: primaryPool?.priceChange1h ?? 0,
      priceChange24h: primaryPool?.priceChange24h ?? 0,
      buys1h: primaryPool?.buys1h ?? 0,
      sells1h: primaryPool?.sells1h ?? 0,
      poolAgeHours: primaryPool?.poolAgeHours ?? null,
      hasCoingeckoId: Boolean(cgId),
    });

    const signals = [...assessment.signals];
    let riskScore = assessment.riskScore;
    if (dexSpreadPct !== null && Math.abs(dexSpreadPct) >= 2.5) {
      const p = Math.abs(dexSpreadPct) >= 8 ? 18 : 10;
      riskScore = Math.min(100, riskScore + p);
      signals.unshift({
        code: "DEX_PRICE_DISLOCATION",
        label: "CoinGecko vs DEX Price Spread",
        severity: Math.abs(dexSpreadPct) >= 8 ? "HIGH" : "MODERATE",
        detail: `Solana DEX trades ${dexSpreadPct >= 0 ? "+" : ""}${dexSpreadPct.toFixed(2)}% vs CoinGecko global spot ($${coingeckoGlobalPriceUsd?.toFixed(4)}).`,
        penalty: p,
      });
    }

    const ohlcvClose =
      ohlcvPoints.length >= 2 ? ohlcvPoints.map((p) => p.close) : primaryPool?.sparkline ?? [];
    if (ohlcvPoints.length < 2 && ohlcvClose.length >= 2) {
      const nowSec = Math.floor(Date.now() / 1000);
      ohlcvPoints = ohlcvClose.map((c, idx) => ({
        ts: nowSec - (ohlcvClose.length - 1 - idx) * 3600,
        close: c,
      }));
    }

    return {
      tokenAddress: clean,
      symbol: tokenRes.attributes?.symbol ?? primaryPool?.symbol ?? "TOKEN",
      name: tokenRes.attributes?.name ?? primaryPool?.name ?? clean,
      imageUrl: resolveLogoUrl(tokenRes.attributes?.image_url, clean),
      priceUsd,
      coingeckoGlobalPriceUsd,
      dexSpreadPct,
      priceChange24h: primaryPool?.priceChange24h ?? 0,
      totalLiquidityUsd,
      volume24hUsd,
      fdvUsd,
      riskScore,
      healthScore: 100 - riskScore,
      riskLevel: classifyRiskLevel(riskScore),
      signals,
      topPools,
      timeframe,
      ohlcvClose,
      ohlcvPoints,
      fetchedAt: new Date().toISOString(),
      attribution: ATTRIBUTION,
    };
  });
  return data;
}

export async function searchSolanaPools(query: string): Promise<PoolRadarItem[]> {
  const clean = query.trim();
  if (!clean) return [];
  const { data } = await withCache<PoolRadarItem[]>(`search_${clean.toLowerCase()}`, async () => {
    const req = buildOnchainRequest(
      `/search/pools?query=${encodeURIComponent(clean)}&network=solana&include=base_token,dex`
    );
    const json = await fetchJson<{ data?: RawGtResource[]; included?: RawGtResource[] }>(
      req.url,
      req.headers
    );
    const includedTokens = new Map<string, RawGtResource>();
    const includedDexes = new Map<string, RawGtResource>();
    for (const item of json.included ?? []) {
      if (item.type === "token") includedTokens.set(item.id, item);
      if (item.type === "dex") includedDexes.set(item.id, item);
    }
    return (json.data ?? [])
      .slice(0, 12)
      .map((p) => parsePoolResource(p, includedTokens, includedDexes));
  });
  return data;
}

export async function fetchMultiTokenMetrics(
  mints: string[]
): Promise<Map<string, { symbol: string; name: string; imageUrl: string | null; priceUsd: number; liquidityUsd: number; volume24hUsd: number; fdvUsd: number; coingeckoCoinId: string | null }>> {
  const result = new Map<
    string,
    { symbol: string; name: string; imageUrl: string | null; priceUsd: number; liquidityUsd: number; volume24hUsd: number; fdvUsd: number; coingeckoCoinId: string | null }
  >();
  const clean = mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)).slice(0, 30);
  if (clean.length === 0) return result;

  const key = `multi_tokens_${clean.slice().sort().join(",")}`;
  const { data } = await withCache(key, async () => {
    const req = buildOnchainRequest(
      `/networks/solana/tokens/multi/${encodeURIComponent(clean.join(","))}`
    );
    const json = await fetchJson<{ data?: RawGtResource[] }>(req.url, req.headers);
    const entries: Array<[string, any]> = [];
    for (const item of json.data ?? []) {
      const a = item.attributes ?? {};
      const addr = String(a.address ?? "");
      if (!addr) continue;
      entries.push([
        addr,
        {
          symbol: String(a.symbol ?? addr.slice(0, 4)),
          name: String(a.name ?? a.symbol ?? addr),
          imageUrl: resolveLogoUrl(a.image_url, addr),
          priceUsd: toNum(a.price_usd),
          liquidityUsd: toNum(a.total_reserve_in_usd),
          volume24hUsd: toNum(a.volume_usd?.h24),
          fdvUsd: toNum(a.fdv_usd ?? a.market_cap_usd),
          coingeckoCoinId: a.coingecko_coin_id ?? null,
        },
      ]);
    }
    return entries;
  });

  for (const [k, v] of data) {
    result.set(k, v);
  }
  return result;
}
