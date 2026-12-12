import { simulateRoundTrip } from "./jupiter.js";
import { assessPoolRisk, classifyRiskLevel } from "./riskEngine.js";
import { getEnv } from "./runtimeEnv.js";
import {
  buildTransparentSecurityChecks,
  fetchDexScreenerToken,
  fetchJupiterPricesV3,
  fetchJupiterShield,
  fetchRugCheckSummary,
} from "./securityClients.js";
import type {
  BatchPricesResponse,
  FxRatesResponse,
  HolderDistribution,
  HolderGrowthPoint,
  LivePriceEntry,
  LiveTokenTrade,
  MarketOverview,
  OhlcvPoint,
  PaginatedMarketsResponse,
  PoolRadarItem,
  RadarResponse,
  SourcesHealth,
  TokenAuditResponse,
  TokenSecurityInfo,
  TokenizedStockItem,
  TopWhaleHolder,
} from "./types.js";

const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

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
      "User-Agent": "VIGIL-Seeker-Proxy/3.0",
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

async function withCache<T>(
  key: string,
  fetcher: () => Promise<T>,
  customTtlMs?: number
): Promise<{ data: T; cached: boolean }> {
  const now = Date.now();
  const existing = cache.get(key) as CacheEntry<T> | undefined;
  if (existing && existing.expiresAt > now) {
    return { data: existing.value, cached: true };
  }
  try {
    const value = await fetcher();
    const ttl = customTtlMs ?? getConfig().cacheTtlMs;
    cache.set(key, { value, expiresAt: now + ttl });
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

function toNullableNum(v: unknown): number | null {
  if (v === null || v === undefined || v === "") return null;
  const n = Number(v);
  return Number.isFinite(n) ? n : null;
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
  const priceChange6h = toNum(attr.price_change_percentage?.h6);
  const priceChange24h = toNum(attr.price_change_percentage?.h24);
  const liquidityUsd = toNum(attr.reserve_in_usd);
  const volume24hUsd = toNum(attr.volume_usd?.h24);
  const rawMc = toNum(attr.market_cap_usd);
  const fdvUsd = rawMc > 0 ? rawMc : toNum(attr.fdv_usd);
  const buys1h = toNum(attr.transactions?.h1?.buys);
  const sells1h = toNum(attr.transactions?.h1?.sells);
  const buys24h = toNum(attr.transactions?.h24?.buys);
  const sells24h = toNum(attr.transactions?.h24?.sells);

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
    priceChange6h,
    priceChange24h,
    liquidityUsd,
    volume24hUsd,
    fdvUsd,
    buys1h,
    sells1h,
    buys24h,
    sells24h,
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

export async function fetchNewSolanaPools(): Promise<PoolRadarItem[]> {
  const { data } = await withCache<PoolRadarItem[]>("solana_new_pools", async () => {
    const req = buildOnchainRequest("/networks/solana/new_pools?include=base_token,dex&page=1");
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
  });
  return data;
}

export async function fetchTokenizedStocks(page = 1): Promise<TokenizedStockItem[]> {
  const safePage = Math.min(5, Math.max(1, Math.round(page)));
  const { data } = await withCache<TokenizedStockItem[]>(
    `tokenized_stocks_p${safePage}`,
    async () => {
      const req = buildCoinGeckoRequest(
        `/coins/markets?vs_currency=usd&category=tokenized-stock&order=volume_desc&per_page=25&page=${safePage}&price_change_percentage=24h`
      );
      const list = await fetchJson<Array<Record<string, any>>>(req.url, req.headers);
      return (list ?? []).map((item) => ({
        id: String(item.id ?? ""),
        symbol: String(item.symbol ?? "").toUpperCase(),
        name: String(item.name ?? ""),
        imageUrl: typeof item.image === "string" ? item.image : null,
        priceUsd: toNum(item.current_price),
        priceChange24h: toNum(item.price_change_percentage_24h),
        marketCapUsd: toNum(item.market_cap),
        volume24hUsd: toNum(item.total_volume),
      }));
    },
    30_000
  );
  return data;
}

export async function fetchPaginatedMarkets(
  tab: "trending" | "volume" | "new" | "stocks",
  page = 1,
  duration: "1h" | "6h" | "24h" = "24h"
): Promise<PaginatedMarketsResponse> {
  const safePage = Math.min(10, Math.max(1, Math.round(page)));
  const nowIso = new Date().toISOString();

  if (tab === "stocks") {
    const stocks = await fetchTokenizedStocks(safePage);
    return {
      tab: "stocks",
      duration,
      page: safePage,
      hasMore: safePage < 5 && stocks.length >= 20,
      items: [],
      stocks,
      fetchedAt: nowIso,
      attribution: "Data by CoinGecko",
    };
  }

  const cacheKey = `markets_v8_${tab}_${duration}_p${safePage}`;
  const { data } = await withCache<PoolRadarItem[]>(
    cacheKey,
    async () => {
      const seenMints = new Set<string>();
      const parsed: PoolRadarItem[] = [];

      const ingestResponse = (json: { data?: RawGtResource[]; included?: RawGtResource[] }) => {
        const includedTokens = new Map<string, RawGtResource>();
        const includedDexes = new Map<string, RawGtResource>();
        for (const item of json.included ?? []) {
          if (item.type === "token") includedTokens.set(item.id, item);
          if (item.type === "dex") includedDexes.set(item.id, item);
        }
        for (const p of json.data ?? []) {
          const item = parsePoolResource(p, includedTokens, includedDexes);
          if (!item.tokenAddress || seenMints.has(item.tokenAddress)) continue;
          if (tab === "volume" && item.liquidityUsd < 5_000) continue;
          seenMints.add(item.tokenAddress);
          parsed.push(item);
        }
      };

      if (tab === "volume") {
        // Fetch two raw Solana pool pages in parallel so deduplication + $5k liq filter
        // still yields a full 18-20 real liquid tokens per logical page.
        const rawPageA = (safePage - 1) * 2 + 1;
        const rawPageB = rawPageA + 1;
        const reqA = buildOnchainRequest(`/networks/solana/pools?include=base_token,dex&page=${rawPageA}`);
        const reqB = buildOnchainRequest(`/networks/solana/pools?include=base_token,dex&page=${rawPageB}`);
        const [resA, resB] = await Promise.allSettled([
          fetchJson<{ data?: RawGtResource[]; included?: RawGtResource[] }>(reqA.url, reqA.headers),
          rawPageB <= 10
            ? fetchJson<{ data?: RawGtResource[]; included?: RawGtResource[] }>(reqB.url, reqB.headers)
            : Promise.resolve({ data: [], included: [] }),
        ]);
        if (resA.status === "fulfilled") ingestResponse(resA.value);
        if (resB.status === "fulfilled") ingestResponse(resB.value);
        // Sort by 24h volume descending within the logical page
        parsed.sort((a, b) => b.volume24hUsd - a.volume24hUsd);
        return parsed.slice(0, 20);
      }

      const endpoint =
        tab === "new"
          ? `/networks/solana/new_pools?include=base_token,dex&page=${safePage}`
          : `/networks/solana/trending_pools?include=base_token,dex&duration=${duration}&page=${safePage}`;
      const req = buildOnchainRequest(endpoint);
      const json = await fetchJson<{ data?: RawGtResource[]; included?: RawGtResource[] }>(
        req.url,
        req.headers
      );
      ingestResponse(json);
      return parsed;
    },
    8_000
  );

  const maxPages = tab === "volume" ? 5 : 10;
  return {
    tab,
    duration,
    page: safePage,
    hasMore: safePage < maxPages && data.length >= 8,
    items: data,
    stocks: [],
    fetchedAt: nowIso,
    attribution: ATTRIBUTION,
  };
}

export async function fetchBatchLivePrices(mints: string[]): Promise<BatchPricesResponse> {
  const clean = Array.from(
    new Set(mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)))
  ).slice(0, 50);
  const nowIso = new Date().toISOString();
  if (clean.length === 0) {
    return { prices: {}, fetchedAt: nowIso, attribution: ATTRIBUTION };
  }

  const key = `batch_prices_v6_${clean.slice().sort().join(",")}`;
  const { data } = await withCache<Record<string, LivePriceEntry>>(
    key,
    async () => {
      const out: Record<string, LivePriceEntry> = {};
      // 1. Sub-second Jupiter Price v3 primary (~125ms)
      const jupMap = await fetchJupiterPricesV3(clean);
      for (const [mint, val] of jupMap.entries()) {
        out[mint] = {
          mint,
          priceUsd: val.priceUsd,
          change24h: val.change24h,
          source: "jupiter",
        };
      }

      // 2. CoinGecko Pro onchain simple token price fallback for any missing mints
      const missing = clean.filter((m) => !out[m]).slice(0, 30);
      if (missing.length > 0) {
        try {
          const req = buildOnchainRequest(
            `/simple/networks/solana/token_price/${encodeURIComponent(missing.join(","))}?include_24hr_price_change=true`
          );
          const json = await fetchJson<{
            data?: {
              attributes?: {
                token_prices?: Record<string, string>;
                h24_price_change_percentage?: Record<string, string>;
              };
            };
          }>(req.url, req.headers);
          const tp = json.data?.attributes?.token_prices ?? {};
          const ch = json.data?.attributes?.h24_price_change_percentage ?? {};
          for (const mint of missing) {
            const p = Number(tp[mint]);
            if (Number.isFinite(p) && p > 0) {
              const c = Number(ch[mint]);
              out[mint] = {
                mint,
                priceUsd: p,
                change24h: Number.isFinite(c) ? c : null,
                source: "coingecko",
              };
            }
          }
        } catch {
          // Non-fatal fallback
        }
      }
      return out;
    },
    4_000
  );

  return {
    prices: data,
    fetchedAt: nowIso,
    attribution: ATTRIBUTION,
  };
}

const FX_TOKEN_CATALOG = [
  {
    coinId: "solana",
    symbol: "SOL",
    name: "Solana",
    mint: "So11111111111111111111111111111111111111112",
    imageUrl: "https://coin-images.coingecko.com/coins/images/4128/large/solana.png",
  },
  {
    coinId: "usd-coin",
    symbol: "USDC",
    name: "USD Coin",
    mint: "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
    imageUrl: "https://coin-images.coingecko.com/coins/images/6319/large/usdc.png",
  },
  {
    coinId: "jupiter-exchange-solana",
    symbol: "JUP",
    name: "Jupiter",
    mint: "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
    imageUrl: "https://coin-images.coingecko.com/coins/images/34188/large/jup.png",
  },
  {
    coinId: "seeker",
    symbol: "SKR",
    name: "Seeker",
    mint: "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3",
    imageUrl: "https://dd.dexscreener.com/ds-data/tokens/solana/SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3.png",
  },
  {
    coinId: "bonk",
    symbol: "BONK",
    name: "Bonk",
    mint: "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
    imageUrl: "https://coin-images.coingecko.com/coins/images/28600/large/bonk.jpg",
  },
];

const FX_CURRENCIES = ["usd", "idr", "eur", "jpy", "sgd", "gbp"];

export async function fetchMultiFiatFx(): Promise<FxRatesResponse> {
  const { data } = await withCache<FxRatesResponse>("multi_fiat_fx", async () => {
    const ids = FX_TOKEN_CATALOG.map((t) => t.coinId).join(",");
    const vs = FX_CURRENCIES.join(",");
    const req = buildCoinGeckoRequest(
      `/simple/price?ids=${encodeURIComponent(ids)}&vs_currencies=${encodeURIComponent(vs)}&include_24hr_change=true`
    );
    const json = await fetchJson<Record<string, Record<string, number>>>(req.url, req.headers);

    const tokens = FX_TOKEN_CATALOG.map((t) => {
      const row = json[t.coinId] ?? {};
      const prices: Record<string, number> = {};
      for (const cur of FX_CURRENCIES) {
        prices[cur] = toNum(row[cur]);
      }
      return {
        coinId: t.coinId,
        symbol: t.symbol,
        name: t.name,
        mint: t.mint,
        imageUrl: t.imageUrl,
        prices,
        change24hUsd: toNum(row.usd_24h_change),
      };
    });

    return {
      currencies: FX_CURRENCIES.map((c) => c.toUpperCase()),
      tokens,
      updatedAt: new Date().toISOString(),
      attribution: ATTRIBUTION,
    };
  });
  return data;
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

interface RawTokenSecurityBundle {
  info: TokenSecurityInfo | null;
  distribution: HolderDistribution | null;
}

async function fetchTokenSecurityBundle(tokenAddress: string): Promise<RawTokenSecurityBundle> {
  try {
    const req = buildOnchainRequest(`/networks/solana/tokens/${encodeURIComponent(tokenAddress)}/info`);
    const json = await fetchJson<{ data?: RawGtResource }>(req.url, req.headers);
    const a = json.data?.attributes;
    if (!a) return { info: null, distribution: null };

    const details = a.gt_score_details;
    const gtScoreDetails =
      details && typeof details === "object"
        ? {
            pool: toNum(details.pool),
            transaction: toNum(details.transaction),
            creation: toNum(details.creation),
            info: toNum(details.info),
            holders: toNum(details.holders),
          }
        : null;

    const websites: unknown[] = Array.isArray(a.websites) ? a.websites : [];
    const firstWebsite =
      websites.find((w) => typeof w === "string" && w.startsWith("http")) as string | undefined;

    const dist = a.holders?.distribution_percentage;
    const top10 = toNullableNum(dist?.top_10);
    const r11_30 = toNullableNum(dist?.["11_30"] ?? dist?.["11_20"]);
    const r31_50 = toNullableNum(dist?.["31_50"] ?? dist?.["21_40"]);
    const rest = toNullableNum(dist?.rest);
    const distribution: HolderDistribution | null =
      top10 !== null
        ? {
            top10Pct: Math.max(0, Math.min(100, top10)),
            rank11to30Pct: Math.max(0, Math.min(100, r11_30 ?? 0)),
            rank31to50Pct: Math.max(0, Math.min(100, r31_50 ?? 0)),
            restPct: Math.max(
              0,
              Math.min(100, rest ?? Math.max(0, 100 - top10 - (r11_30 ?? 0) - (r31_50 ?? 0)))
            ),
          }
        : null;

    return {
      info: {
        decimals: toNullableNum(a.decimals),
        bannerImageUrl:
          typeof a.banner_image_url === "string" && a.banner_image_url.startsWith("http")
            ? a.banner_image_url
            : null,
        gtScore: toNullableNum(a.gt_score),
        gtScoreDetails,
        mintAuthority: typeof a.mint_authority === "string" ? a.mint_authority : "unknown",
        freezeAuthority: typeof a.freeze_authority === "string" ? a.freeze_authority : "unknown",
        isHoneypot: typeof a.is_honeypot === "string" ? a.is_honeypot : "unknown",
        holdersCount: toNullableNum(a.holders?.count),
        top10HolderPct: top10,
        devHoldingPct: toNullableNum(a.developer_holding_percentage),
        twitterHandle: typeof a.twitter_handle === "string" && a.twitter_handle ? a.twitter_handle : null,
        telegramHandle: typeof a.telegram_handle === "string" && a.telegram_handle ? a.telegram_handle : null,
        websiteUrl: firstWebsite ?? null,
      },
      distribution,
    };
  } catch {
    return { info: null, distribution: null };
  }
}

async function fetchTokenTopHolders(tokenAddress: string): Promise<TopWhaleHolder[]> {
  try {
    const req = buildOnchainRequest(
      `/networks/solana/tokens/${encodeURIComponent(tokenAddress)}/top_holders`
    );
    const json = await fetchJson<{
      data?: { attributes?: { holders?: Array<Record<string, any>> } };
    }>(req.url, req.headers);
    const raw = json.data?.attributes?.holders ?? [];
    return raw.slice(0, 10).map((h, idx) => ({
      rank: toNum(h.rank, idx + 1),
      address: String(h.address ?? ""),
      label: typeof h.label === "string" && h.label.trim() ? h.label.trim() : null,
      percentage: toNum(h.percentage),
      valueUsd: toNum(h.value),
    }));
  } catch {
    return [];
  }
}

async function fetchTokenHoldersChart(tokenAddress: string): Promise<HolderGrowthPoint[]> {
  try {
    const req = buildOnchainRequest(
      `/networks/solana/tokens/${encodeURIComponent(tokenAddress)}/holders_chart?days=7`
    );
    const json = await fetchJson<{
      data?: { attributes?: { token_holders_list?: Array<[string, number]> } };
    }>(req.url, req.headers);
    const list = json.data?.attributes?.token_holders_list ?? [];
    if (list.length === 0) return [];
    // Downsample evenly to <= 28 points for smooth mobile chart rendering
    const step = Math.max(1, Math.floor(list.length / 28));
    const sampled: HolderGrowthPoint[] = [];
    for (let i = 0; i < list.length; i += step) {
      const row = list[i];
      if (row && typeof row[0] === "string" && Number.isFinite(Number(row[1]))) {
        sampled.push({ ts: row[0], count: Number(row[1]) });
      }
    }
    const last = list[list.length - 1];
    if (last && sampled[sampled.length - 1]?.ts !== last[0]) {
      sampled.push({ ts: last[0], count: Number(last[1]) });
    }
    return sampled;
  } catch {
    return [];
  }
}

async function fetchTokenRecentTrades(tokenAddress: string): Promise<LiveTokenTrade[]> {
  try {
    const req = buildOnchainRequest(
      `/networks/solana/tokens/${encodeURIComponent(tokenAddress)}/trades?trade_volume_in_usd_greater_than=100`
    );
    let json = await fetchJson<{ data?: RawGtResource[] }>(req.url, req.headers);
    let rows = json.data ?? [];
    if (rows.length === 0) {
      const fallbackReq = buildOnchainRequest(
        `/networks/solana/tokens/${encodeURIComponent(tokenAddress)}/trades`
      );
      json = await fetchJson<{ data?: RawGtResource[] }>(fallbackReq.url, fallbackReq.headers);
      rows = json.data ?? [];
    }
    return rows.slice(0, 16).map((item) => {
      const a = item.attributes ?? {};
      const toAddr = String(a.to_token_address ?? "");
      const fromAddr = String(a.from_token_address ?? "");
      let kind: "buy" | "sell" = String(a.kind).toLowerCase() === "buy" ? "buy" : "sell";
      if (toAddr === tokenAddress) kind = "buy";
      else if (fromAddr === tokenAddress) kind = "sell";
      return {
        id: item.id,
        kind,
        usdAmount: toNum(a.volume_in_usd),
        dex: String(a.pool_dex ?? "solana"),
        traderAddress: String(a.tx_from_address ?? ""),
        timestamp: String(a.block_timestamp ?? ""),
        txHash: String(a.tx_hash ?? ""),
      };
    });
  } catch {
    return [];
  }
}

const CANONICAL_SAFE_MINTS = new Set([
  "So11111111111111111111111111111111111111112",
  "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v",
  "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
  "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",
  "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn",
  "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
  "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263",
  "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R",
  "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL",
  "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3",
  "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
]);

export async function fetchTokenAudit(
  tokenAddress: string,
  timeframe: "1h" | "24h" | "7d" | "30d" = "24h"
): Promise<TokenAuditResponse> {
  const clean = tokenAddress.trim();
  const { data } = await withCache<TokenAuditResponse>(
    `token_audit_v6_${clean}_${timeframe}`,
    async () => {
      const req = buildOnchainRequest(
        `/networks/solana/tokens/${encodeURIComponent(clean)}?include=top_pools`
      );
      // Fault-tolerant 4-API parallel fusion via Promise.allSettled
      const [
        cgBaseRes,
        secBundleRes,
        topHoldersRes,
        holdersChartRes,
        recentTradesRes,
        rugcheckRes,
        shieldRes,
        dexRes,
        roundTripRes,
      ] = await Promise.allSettled([
        fetchJson<{ data?: RawGtResource; included?: RawGtResource[] }>(req.url, req.headers),
        fetchTokenSecurityBundle(clean),
        fetchTokenTopHolders(clean),
        fetchTokenHoldersChart(clean),
        fetchTokenRecentTrades(clean),
        fetchRugCheckSummary(clean),
        fetchJupiterShield([clean]),
        fetchDexScreenerToken(clean),
        simulateRoundTrip(clean, 0.1),
      ]);

      const cgJson = cgBaseRes.status === "fulfilled" ? cgBaseRes.value : null;
      const tokenRes = cgJson?.data ?? null;
      const dexSnap = dexRes.status === "fulfilled" ? dexRes.value.data : null;

      if (!tokenRes && !dexSnap) {
        throw new Error(`Token ${clean} was not found on Solana DEX pools`);
      }

      const secBundle =
        secBundleRes.status === "fulfilled"
          ? secBundleRes.value
          : { info: null, distribution: null };
      const topHolders = topHoldersRes.status === "fulfilled" ? topHoldersRes.value : [];
      const holdersChart = holdersChartRes.status === "fulfilled" ? holdersChartRes.value : [];
      const recentTrades = recentTradesRes.status === "fulfilled" ? recentTradesRes.value : [];
      const rugcheckOutcome =
        rugcheckRes.status === "fulfilled"
          ? rugcheckRes.value
          : { status: "unavailable" as const, data: null };
      const shieldOutcome =
        shieldRes.status === "fulfilled"
          ? shieldRes.value
          : { status: "unavailable" as const, data: null };
      const dexOutcome =
        dexRes.status === "fulfilled"
          ? dexRes.value
          : { status: "unavailable" as const, data: null };
      const roundTripSim = roundTripRes.status === "fulfilled" ? roundTripRes.value : null;

      const sourcesStatus: SourcesHealth = {
        coingecko: tokenRes ? "ok" : "unavailable",
        rugcheck: rugcheckOutcome.status,
        jupiterShield: shieldOutcome.status,
        dexscreener: dexOutcome.status,
      };

      const tokenMap = new Map<string, RawGtResource>();
      if (tokenRes) tokenMap.set(tokenRes.id, tokenRes);
      const dexMap = new Map<string, RawGtResource>();
      const topPools = (cgJson?.included ?? [])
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
                : timeframe === "30d"
                  ? "day?aggregate=1&limit=30"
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

      const cgLiq = topPools.reduce((acc, p) => acc + p.liquidityUsd, 0);
      const totalLiquidityUsd = Math.max(cgLiq, dexSnap?.liquidityUsd ?? 0);
      const volume24hUsd =
        toNum(tokenRes?.attributes?.volume_usd?.h24) ||
        topPools.reduce((acc, p) => acc + p.volume24hUsd, 0) ||
        dexSnap?.volume24hUsd ||
        0;
      const priceUsd =
        toNum(tokenRes?.attributes?.price_usd) ||
        primaryPool?.priceUsd ||
        dexSnap?.priceUsd ||
        0;
      const fdvUsd =
        toNum(tokenRes?.attributes?.fdv_usd) || primaryPool?.fdvUsd || dexSnap?.fdvUsd || 0;
      const buys1h = topPools.reduce((acc, p) => acc + p.buys1h, 0) || dexSnap?.buys1h || 0;
      const sells1h = topPools.reduce((acc, p) => acc + p.sells1h, 0) || dexSnap?.sells1h || 0;
      const buys24h =
        topPools.reduce((acc, p) => acc + (p.buys24h ?? 0), 0) || dexSnap?.buys24h || buys1h;
      const sells24h =
        topPools.reduce((acc, p) => acc + (p.sells24h ?? 0), 0) || dexSnap?.sells24h || sells1h;
      const priceChange5m = primaryPool?.priceChange5m ?? dexSnap?.change5m ?? 0;
      const priceChange1h = primaryPool?.priceChange1h ?? dexSnap?.change1h ?? 0;
      const priceChange6h = primaryPool?.priceChange6h ?? dexSnap?.change6h ?? 0;
      const priceChange24h = primaryPool?.priceChange24h ?? dexSnap?.change24h ?? 0;
      const poolAgeHours = primaryPool?.poolAgeHours ?? dexSnap?.pairAgeHours ?? null;
      const cgId: string | null = tokenRes?.attributes?.coingecko_coin_id ?? null;

      const coingeckoGlobalPriceUsd = cgId ? await fetchCoinGeckoSimplePrice(cgId) : null;
      const dexSpreadPct =
        coingeckoGlobalPriceUsd && coingeckoGlobalPriceUsd > 0 && priceUsd > 0
          ? Number((((priceUsd - coingeckoGlobalPriceUsd) / coingeckoGlobalPriceUsd) * 100).toFixed(2))
          : null;

      const security: TokenSecurityInfo | null = secBundle.info
        ? {
            ...secBundle.info,
            tokenProgram: rugcheckOutcome.data?.tokenProgram ?? null,
            lpLockedPct: rugcheckOutcome.data?.lpLockedPct ?? null,
            rugcheckScore: rugcheckOutcome.data?.scoreNormalised ?? null,
          }
        : rugcheckOutcome.data
          ? {
              decimals: null,
              bannerImageUrl: null,
              gtScore: null,
              gtScoreDetails: null,
              mintAuthority: rugcheckOutcome.data.mintAuthorityRisk ? "yes" : "no",
              freezeAuthority: rugcheckOutcome.data.freezeAuthorityRisk ? "yes" : "no",
              isHoneypot: roundTripSim?.honeypotSuspected ? "yes" : "no",
              holdersCount: null,
              top10HolderPct: null,
              devHoldingPct: null,
              twitterHandle: null,
              telegramHandle: null,
              websiteUrl: null,
              tokenProgram: rugcheckOutcome.data.tokenProgram,
              lpLockedPct: rugcheckOutcome.data.lpLockedPct,
              rugcheckScore: rugcheckOutcome.data.scoreNormalised,
            }
          : null;

      const assessment = assessPoolRisk({
        tokenAddress: clean,
        symbol: tokenRes?.attributes?.symbol ?? primaryPool?.symbol,
        liquidityUsd: totalLiquidityUsd,
        volume24hUsd,
        fdvUsd,
        priceChange5m,
        priceChange1h,
        priceChange24h,
        buys1h,
        sells1h,
        poolAgeHours,
        hasCoingeckoId: Boolean(cgId),
      });

      const isCanonical = CANONICAL_SAFE_MINTS.has(clean);
      const shieldWarnings = shieldOutcome.data ? (shieldOutcome.data.get(clean) ?? []) : null;
      const fused = buildTransparentSecurityChecks({
        mint: clean,
        symbol: tokenRes?.attributes?.symbol ?? primaryPool?.symbol ?? "TOKEN",
        liquidityUsd: totalLiquidityUsd,
        poolAgeHours,
        buys1h,
        sells1h,
        cgSecurity: security,
        rugcheck: rugcheckOutcome.data,
        shieldWarnings,
        roundTrip: roundTripSim,
        isCanonical,
      });

      const signals = [...assessment.signals];
      let riskScore = isCanonical ? 0 : Math.min(100, assessment.riskScore + fused.extraPenalty);
      if (dexSpreadPct !== null && Math.abs(dexSpreadPct) >= 2.5 && !isCanonical) {
        const p = Math.abs(dexSpreadPct) >= 8 ? 18 : 10;
        riskScore = Math.min(100, riskScore + p);
        signals.unshift({
          code: "DEX_PRICE_DISLOCATION",
          label: "Global vs DEX Spread",
          severity: Math.abs(dexSpreadPct) >= 8 ? "HIGH" : "MODERATE",
          detail: `Solana DEX trades ${dexSpreadPct >= 0 ? "+" : ""}${dexSpreadPct.toFixed(2)}% vs CoinGecko global spot ($${coingeckoGlobalPriceUsd?.toFixed(4)}).`,
          penalty: p,
        });
      }
      if (roundTripSim?.honeypotSuspected) {
        riskScore = Math.max(riskScore, 92);
        signals.unshift({
          code: "ROUNDTRIP_HONEYPOT",
          label: "Blocked or Extreme Exit Cost",
          severity: "CRITICAL",
          detail: roundTripSim.summary,
          penalty: 45,
        });
      }

      const ohlcvClose =
        ohlcvPoints.length >= 2
          ? ohlcvPoints.map((p) => p.close)
          : primaryPool?.sparkline ??
            synthSparkline(priceUsd, priceChange24h, priceChange1h, priceChange5m);
      if (ohlcvPoints.length < 2 && ohlcvClose.length >= 2) {
        const nowSec = Math.floor(Date.now() / 1000);
        ohlcvPoints = ohlcvClose.map((c, idx) => ({
          ts: nowSec - (ohlcvClose.length - 1 - idx) * 3600,
          close: c,
        }));
      }

      return {
        tokenAddress: clean,
        symbol: tokenRes?.attributes?.symbol ?? primaryPool?.symbol ?? clean.slice(0, 5),
        name: tokenRes?.attributes?.name ?? primaryPool?.name ?? clean,
        imageUrl: resolveLogoUrl(tokenRes?.attributes?.image_url ?? dexSnap?.imageUrl, clean),
        priceUsd,
        coingeckoGlobalPriceUsd,
        dexSpreadPct,
        priceChange5m,
        priceChange1h,
        priceChange6h,
        priceChange24h,
        totalLiquidityUsd,
        volume24hUsd,
        fdvUsd,
        buys1h,
        sells1h,
        buys24h,
        sells24h,
        riskScore,
        healthScore: 100 - riskScore,
        riskLevel: classifyRiskLevel(riskScore),
        signals,
        securityChecks: fused.checks,
        sourcesStatus,
        roundTripSim,
        holderDistribution: secBundle.distribution,
        topPools,
        timeframe,
        ohlcvClose,
        ohlcvPoints,
        security,
        topHolders,
        holdersChart,
        recentTrades,
        fetchedAt: new Date().toISOString(),
        attribution: ATTRIBUTION,
      };
    },
    18_000
  );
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
