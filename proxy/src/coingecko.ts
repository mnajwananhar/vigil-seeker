import { simulateRoundTrip } from "./jupiter.js";
import {
  assessPoolRisk,
  classifyRiskLevel,
  normalizeSolanaMint,
  resolveSolanaAssetArchetype,
} from "./riskEngine.js";
import { getEnv } from "./runtimeEnv.js";
import {
  buildTransparentSecurityChecks,
  evaluateUnifiedTokenRisk,
  fetchDexScreenerToken,
  fetchJupiterPricesV3,
  fetchJupiterShield,
  fetchJupiterTokensV2Meta,
  fetchRugCheckSummary,
} from "./securityClients.js";
import { detectCanonicalImpersonator } from "./sentinelIntel.js";
import type {
  BatchPricesResponse,
  CryptoNewsArticle,
  CryptoNewsResponse,
  FxRatesResponse,
  HolderDistribution,
  HolderGrowthPoint,
  LivePriceEntry,
  LiveTokenTrade,
  MarketOverview,
  NewsRelatedToken,
  OhlcvPoint,
  PaginatedMarketsResponse,
  PoolRadarItem,
  RadarResponse,
  SourcesHealth,
  TokenAuditResponse,
  TokenSecurityInfo,
  TokenizedStockItem,
  TopWhaleHolder,
  WalletHistoryItem,
  WalletPnlSummary,
  WalletTokenPnlItem,
} from "./types.js";

const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

interface CacheEntry<T> {
  value: T;
  expiresAt: number;
}

const MAX_CACHE_ENTRIES = 500;
const cache = new Map<string, CacheEntry<unknown>>();
const inFlight = new Map<string, Promise<unknown>>();

function setBoundedCache<T>(key: string, entry: CacheEntry<T>): void {
  if (cache.has(key)) {
    cache.delete(key);
  }
  cache.set(key, entry);
  while (cache.size > MAX_CACHE_ENTRIES) {
    const oldestKey = cache.keys().next().value;
    if (oldestKey === undefined) break;
    cache.delete(oldestKey);
  }
}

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
    // Refresh LRU recency
    cache.delete(key);
    cache.set(key, existing);
    return { data: existing.value, cached: true };
  }
  const pending = inFlight.get(key) as Promise<T> | undefined;
  if (pending) {
    try {
      const value = await pending;
      return { data: value, cached: true };
    } catch (err) {
      if (existing) {
        return { data: existing.value, cached: true };
      }
      throw err;
    }
  }
  const promise = (async () => {
    const value = await fetcher();
    const ttl = customTtlMs ?? getConfig().cacheTtlMs;
    setBoundedCache(key, { value, expiresAt: Date.now() + ttl });
    return value;
  })();
  inFlight.set(key, promise);
  try {
    const value = await promise;
    return { data: value, cached: false };
  } catch (err) {
    if (existing) {
      return { data: existing.value, cached: true };
    }
    throw err;
  } finally {
    inFlight.delete(key);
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
    priceUsd,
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

async function enrichPoolsWithJupiterV2Detailed(pools: PoolRadarItem[]): Promise<{
  pools: PoolRadarItem[];
  jupMap: Map<string, any>;
}> {
  if (pools.length === 0) return { pools, jupMap: new Map() };
  const mints = Array.from(new Set(pools.map((p) => p.tokenAddress).filter(Boolean)));
  const [jupMap, rwaByMint] = await Promise.all([
    fetchJupiterTokensV2Meta(mints).catch(() => new Map()),
    fetchSolanaRwaByMintIndex().catch(() => new Map<string, string>()),
  ]);

  const enriched = pools.map((item) => {
    const jupMeta = jupMap.get(item.tokenAddress) ?? null;
    const rwaIssuer = rwaByMint.get(item.tokenAddress) ?? null;
    const assessment = assessPoolRisk({
      tokenAddress: item.tokenAddress,
      symbol: item.symbol,
      priceUsd: item.priceUsd,
      liquidityUsd: item.liquidityUsd,
      volume24hUsd: item.volume24hUsd,
      fdvUsd: item.fdvUsd,
      priceChange5m: item.priceChange5m,
      priceChange1h: item.priceChange1h,
      priceChange24h: item.priceChange24h,
      buys1h: item.buys1h,
      sells1h: item.sells1h,
      poolAgeHours: item.poolAgeHours,
      hasCoingeckoId: Boolean(item.coingeckoCoinId),
      verifiedRwaIssuer: rwaIssuer,
      jupMeta,
    });

    return {
      ...item,
      imageUrl: item.imageUrl ?? jupMeta?.iconUrl ?? null,
      liquidityUsd: assessment.effectiveLiquidityUsd,
      fdvUsd: item.fdvUsd > 0 ? item.fdvUsd : jupMeta?.jupMcapUsd ?? 0,
      riskScore: assessment.riskScore,
      healthScore: assessment.healthScore,
      riskLevel: assessment.riskLevel,
      signals: assessment.signals,
    };
  });
  return { pools: enriched, jupMap };
}

async function enrichPoolsWithJupiterV2(pools: PoolRadarItem[]): Promise<PoolRadarItem[]> {
  return (await enrichPoolsWithJupiterV2Detailed(pools)).pools;
}

export async function fetchSolanaRadar(): Promise<RadarResponse> {
  const [marketResult, poolsResult] = await Promise.all([
    fetchMarketOverview(),
    withCache<PoolRadarItem[]>("solana_trending_pools_v9", async () => {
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
      const rawPools = (json.data ?? [])
        .slice(0, 18)
        .map((p) => parsePoolResource(p, includedTokens, includedDexes));
      return await enrichPoolsWithJupiterV2(rawPools);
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
  const { data } = await withCache<PoolRadarItem[]>("solana_new_pools_v9", async () => {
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
    const rawPools = (json.data ?? [])
      .slice(0, 18)
      .map((p) => parsePoolResource(p, includedTokens, includedDexes));
    return await enrichPoolsWithJupiterV2(rawPools);
  });
  return data;
}

const SOLANA_RWA_ISSUERS = [
  { id: "xstocks-ecosystem", label: "xStocks" },
  { id: "ondo-tokenized-assets", label: "Ondo Finance" },
  { id: "prestocks-ecosystem", label: "PreStocks" },
  { id: "backpack-securities-ecosystem", label: "Backpack" },
] as const;

interface SolanaRwaEntry {
  solanaMint: string;
  issuerName: string;
}

function cleanRwaStockName(rawName: string): string {
  return rawName
    .replace(/\s*[•·]\s*/g, " ")
    .replace(/\s*\((?:bStocks|xStocks|Ondo|Coinbase|Robinhood)?\s*Tokenized\s+Stock(?:s)?\)\s*/gi, "")
    .replace(/\s+/g, " ")
    .trim();
}

async function fetchSolanaRwaIndexBundle(): Promise<{
  byCoinId: Map<string, SolanaRwaEntry>;
  byMint: Map<string, string>;
}> {
  const { data } = await withCache<{
    byCoinId: Map<string, SolanaRwaEntry>;
    byMint: Map<string, string>;
  }>(
    "solana_rwa_issuer_registry_v2",
    async () => {
      const byCoinId = new Map<string, SolanaRwaEntry>();
      const byMint = new Map<string, string>();
      const settled = await Promise.allSettled(
        SOLANA_RWA_ISSUERS.map(async (issuer) => {
          const req = buildCoinGeckoRequest(`/rwas/issuers/${issuer.id}`);
          const json = await fetchJson<{
            name?: string;
            tokens?: Array<{
              id?: string;
              platforms?: Record<string, string>;
            }>;
          }>(req.url, req.headers);
          const issuerLabel = issuer.label;
          for (const t of json?.tokens ?? []) {
            const coinId = typeof t.id === "string" ? t.id.trim() : "";
            const solMint = typeof t.platforms?.solana === "string" ? t.platforms.solana.trim() : "";
            if (coinId && solMint.length >= 32 && solMint.length <= 44) {
              byCoinId.set(coinId, { solanaMint: solMint, issuerName: issuerLabel });
              byMint.set(solMint, issuerLabel);
            }
          }
        })
      );
      void settled;
      return { byCoinId, byMint };
    },
    15 * 60_000
  );
  return data;
}

async function fetchSolanaRwaRegistry(): Promise<Map<string, SolanaRwaEntry>> {
  return (await fetchSolanaRwaIndexBundle()).byCoinId;
}

async function fetchSolanaRwaByMintIndex(): Promise<Map<string, string>> {
  return (await fetchSolanaRwaIndexBundle()).byMint;
}

export async function lookupSolanaRwaIssuerByMint(mint: string): Promise<string | null> {
  const clean = mint.trim();
  if (!clean) return null;
  try {
    const byMint = await fetchSolanaRwaByMintIndex();
    return byMint.get(clean) ?? null;
  } catch {
    // Non-fatal fallback
  }
  return null;
}

export async function fetchTokenizedStocks(page = 1): Promise<TokenizedStockItem[]> {
  const safePage = Math.min(5, Math.max(1, Math.round(page)));
  const pageSize = 25;

  const { data: allSolanaStocks } = await withCache<TokenizedStockItem[]>(
    "solana_verified_stocks_all_v1",
    async () => {
      const [registry, ...marketSettled] = await Promise.all([
        fetchSolanaRwaRegistry(),
        ...SOLANA_RWA_ISSUERS.map(async (issuer) => {
          try {
            const req = buildCoinGeckoRequest(
              `/coins/markets?vs_currency=usd&category=${issuer.id}&order=volume_desc&per_page=80&page=1&price_change_percentage=24h`
            );
            const list = await fetchJson<Array<Record<string, any>>>(req.url, req.headers);
            return { issuer: issuer.label, list: Array.isArray(list) ? list : [] };
          } catch {
            return { issuer: issuer.label, list: [] as Array<Record<string, any>> };
          }
        }),
      ]);

      const byMint = new Map<string, TokenizedStockItem>();
      for (const batch of marketSettled) {
        for (const item of batch.list) {
          const coinId = String(item.id ?? "").trim();
          const reg = registry.get(coinId);
          // Strictly Solana-verified RWA tokens with an official Solana SPL mint address
          if (!reg) continue;
          const priceUsd = toNum(item.current_price);
          if (priceUsd <= 0) continue;

          const existing = byMint.get(reg.solanaMint);
          const volume24hUsd = toNum(item.total_volume);
          if (existing && existing.volume24hUsd >= volume24hUsd) continue;

          byMint.set(reg.solanaMint, {
            id: coinId,
            symbol: String(item.symbol ?? "").toUpperCase(),
            name: cleanRwaStockName(String(item.name ?? "")),
            imageUrl: typeof item.image === "string" ? item.image : null,
            priceUsd,
            priceChange24h: toNum(item.price_change_percentage_24h),
            marketCapUsd: toNum(item.market_cap),
            volume24hUsd,
            tokenAddress: reg.solanaMint,
            issuerName: reg.issuerName,
            verified: true,
          });
        }
      }

      const sorted = Array.from(byMint.values()).sort((a, b) => {
        if (b.volume24hUsd !== a.volume24hUsd) return b.volume24hUsd - a.volume24hUsd;
        return b.marketCapUsd - a.marketCapUsd;
      });
      return sorted;
    },
    45_000
  );

  const start = (safePage - 1) * pageSize;
  return allSolanaStocks.slice(start, start + pageSize);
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

  // Share trending page-1 24h cache with fetchSolanaRadar() so startup never double-fetches CoinGecko
  const cacheKey =
    tab === "trending" && safePage === 1 && duration === "24h"
      ? "solana_trending_pools_v9"
      : `markets_v9_${tab}_${duration}_p${safePage}`;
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
        const enrichedVol = (await enrichPoolsWithJupiterV2(parsed)).filter(
          (p) => p.liquidityUsd >= 5_000
        );
        // Sort by 24h volume descending within the logical page
        enrichedVol.sort((a, b) => b.volume24hUsd - a.volume24hUsd);
        return enrichedVol.slice(0, 20);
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
      return await enrichPoolsWithJupiterV2(parsed);
    },
    30_000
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

// Per-mint live price cache (10s positive TTL, 60s negative TTL for unpriced mints)
const perMintPriceCache = new Map<string, CacheEntry<LivePriceEntry | null>>();

function setPerMintPrice(mint: string, entry: LivePriceEntry | null, ttlMs: number): void {
  if (perMintPriceCache.has(mint)) perMintPriceCache.delete(mint);
  perMintPriceCache.set(mint, { value: entry, expiresAt: Date.now() + ttlMs });
  while (perMintPriceCache.size > MAX_CACHE_ENTRIES) {
    const oldest = perMintPriceCache.keys().next().value;
    if (oldest === undefined) break;
    perMintPriceCache.delete(oldest);
  }
}

export async function fetchBatchLivePrices(mints: string[]): Promise<BatchPricesResponse> {
  const clean = Array.from(
    new Set(mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)))
  ).slice(0, 200);
  const nowIso = new Date().toISOString();
  if (clean.length === 0) {
    return { prices: {}, fetchedAt: nowIso, attribution: ATTRIBUTION };
  }

  const now = Date.now();
  const out: Record<string, LivePriceEntry> = {};
  const toFetch: string[] = [];

  for (const mint of clean) {
    const hit = perMintPriceCache.get(mint);
    if (hit && hit.expiresAt > now) {
      if (hit.value) out[mint] = hit.value;
    } else {
      toFetch.push(mint);
    }
  }

  if (toFetch.length > 0) {
    // Chunk into batches of 50 (Jupiter Price v3 limit) and run concurrently
    const jupChunks: string[][] = [];
    for (let i = 0; i < toFetch.length; i += 50) {
      jupChunks.push(toFetch.slice(i, i + 50));
    }

    const chunkResults = await Promise.all(
      jupChunks.map(async (chunk) => {
        const key = `batch_prices_v7_${chunk.slice().sort().join(",")}`;
        const { data } = await withCache<Record<string, LivePriceEntry>>(
          key,
          async () => {
            const fetched: Record<string, LivePriceEntry> = {};
            // 1. Sub-second Jupiter Price v3 primary (~125ms per 50-mint chunk)
            const jupMap = await fetchJupiterPricesV3(chunk);
            for (const [mint, val] of jupMap.entries()) {
              const entry: LivePriceEntry = {
                mint,
                priceUsd: val.priceUsd,
                change24h: val.change24h,
                source: "jupiter",
              };
              fetched[mint] = entry;
              setPerMintPrice(mint, entry, 10_000);
            }

            // 2. CoinGecko Pro onchain simple token price fallback for missing mints (max 30 per chunk)
            const missing = chunk.filter((m) => !fetched[m]).slice(0, 30);
            if (missing.length > 0) {
              let cgAttempted = false;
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
                cgAttempted = true;
                const tp = json.data?.attributes?.token_prices ?? {};
                const ch = json.data?.attributes?.h24_price_change_percentage ?? {};
                for (const mint of missing) {
                  const p = Number(tp[mint]);
                  if (Number.isFinite(p) && p > 0) {
                    const c = Number(ch[mint]);
                    const entry: LivePriceEntry = {
                      mint,
                      priceUsd: p,
                      change24h: Number.isFinite(c) ? c : null,
                      source: "coingecko",
                    };
                    fetched[mint] = entry;
                    setPerMintPrice(mint, entry, 10_000);
                  } else {
                    // Negative-cache unpriced mints for 60s so spam/devnet mints don't hammer CoinGecko
                    setPerMintPrice(mint, null, 60_000);
                  }
                }
              } catch {
                // Non-fatal fallback; do not negative-cache on transient network error
                void cgAttempted;
              }
            }
            return fetched;
          },
          6_000
        );
        return data;
      })
    );
    for (const chunkData of chunkResults) {
      Object.assign(out, chunkData);
    }
  }

  return {
    prices: out,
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

export async function fetchTokenTopHolders(
  tokenAddress: string,
  limit = 10
): Promise<TopWhaleHolder[]> {
  const safeLimit = Math.min(40, Math.max(5, Math.floor(limit)));
  try {
    const { data } = await withCache<TopWhaleHolder[]>(
      `cg_top_holders_v3_${tokenAddress.trim()}_${safeLimit}`,
      async () => {
        const req = buildOnchainRequest(
          `/networks/solana/tokens/${encodeURIComponent(tokenAddress.trim())}/top_holders?holders=${safeLimit}`
        );
        const json = await fetchJson<{
          data?: { attributes?: { holders?: Array<Record<string, any>> } };
        }>(req.url, req.headers);
        const raw = json.data?.attributes?.holders ?? [];
        return raw.slice(0, safeLimit).map((h, idx) => ({
          rank: toNum(h.rank, idx + 1),
          address: String(h.address ?? ""),
          label: typeof h.label === "string" && h.label.trim() ? h.label.trim() : null,
          percentage: toNum(h.percentage),
          valueUsd: toNum(h.value),
        }));
      },
      60_000
    );
    return data;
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
  "So11111111111111111111111111111111111111112", // SOL
  "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
  "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
  "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", // PYUSD
  "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", // USDS
  "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",  // mSOL
  "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
  "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", // SKR
  "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", // JUP
  "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", // BONK
  "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", // RAY
  "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE", // ORCA
  "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL",  // JTO
  "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3", // PYTH
  "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", // WIF
]);

async function fetchPoolOhlcv(
  poolAddress: string,
  timeframe: "1h" | "24h" | "7d" | "30d"
): Promise<OhlcvPoint[]> {
  if (!poolAddress) return [];
  const { data } = await withCache<OhlcvPoint[]>(
    `token_ohlcv_v1_${poolAddress}_${timeframe}`,
    async () => {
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
          `/networks/solana/pools/${encodeURIComponent(poolAddress)}/ohlcv/${tfSpec}`
        );
        const ohlcvJson = await fetchJson<{
          data?: { attributes?: { ohlcv_list?: number[][] } };
        }>(ohlcvReq.url, ohlcvReq.headers);
        const rows = ohlcvJson.data?.attributes?.ohlcv_list ?? [];
        if (rows.length >= 2) {
          return rows
            .slice()
            .reverse()
            .map((r) => ({ ts: toNum(r[0]), close: toNum(r[4]) }))
            .filter((p) => p.close > 0);
        }
      } catch {
        // Fallback to sparkline in caller
      }
      return [];
    },
    30_000
  );
  return data;
}

export async function fetchTokenAudit(
  tokenAddress: string,
  timeframe: "1h" | "24h" | "7d" | "30d" = "24h"
): Promise<TokenAuditResponse> {
  const clean = tokenAddress.trim();
  // Split heavy 11-source base audit (60s TTL) from lightweight per-timeframe OHLCV (30s TTL)
  // so toggling 1H / 24H / 7D / 30D never re-burns security, holders, trades, or round-trip APIs!
  const { data: baseAudit } = await withCache<TokenAuditResponse>(
    `token_audit_base_v10_${clean}`,
    async () => {
      const req = buildOnchainRequest(
        `/networks/solana/tokens/${encodeURIComponent(clean)}?include=top_pools`
      );
      // Fault-tolerant parallel fusion via Promise.allSettled (includes CoinGecko RWA + Jupiter Tokens v2)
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
        rwaIssuerRes,
        jupV2Res,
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
        lookupSolanaRwaIssuerByMint(clean),
        fetchJupiterTokensV2Meta([clean]),
      ]);

      const cgJson = cgBaseRes.status === "fulfilled" ? cgBaseRes.value : null;
      const tokenRes = cgJson?.data ?? null;
      const dexSnap = dexRes.status === "fulfilled" ? dexRes.value.data : null;
      const jupMeta = jupV2Res.status === "fulfilled" ? jupV2Res.value.get(clean) ?? null : null;

      if (!tokenRes && !dexSnap && !jupMeta) {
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
      const rwaIssuerName = rwaIssuerRes.status === "fulfilled" ? rwaIssuerRes.value : null;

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

      const cgLiq = topPools.reduce((acc, p) => acc + p.liquidityUsd, 0);
      const rawTotalLiquidityUsd = Math.max(cgLiq, dexSnap?.liquidityUsd ?? 0);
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
        toNum(tokenRes?.attributes?.fdv_usd) ||
        primaryPool?.fdvUsd ||
        dexSnap?.fdvUsd ||
        jupMeta?.jupMcapUsd ||
        0;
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

      const shieldWarnings = shieldOutcome.data ? (shieldOutcome.data.get(clean) ?? []) : null;
      const unified = evaluateUnifiedTokenRisk({
        mint: clean,
        symbol: tokenRes?.attributes?.symbol ?? primaryPool?.symbol ?? jupMeta?.symbol ?? "TOKEN",
        priceUsd,
        liquidityUsd: rawTotalLiquidityUsd,
        volume24hUsd,
        fdvUsd,
        priceChange5m,
        priceChange1h,
        priceChange24h,
        buys1h,
        sells1h,
        poolAgeHours,
        hasCoingeckoId: Boolean(cgId),
        verifiedRwaIssuer: rwaIssuerName,
        jupMeta,
        cgSecurity: security,
        rugcheck: rugcheckOutcome.data,
        shieldWarnings,
        roundTrip: roundTripSim,
        isCanonical: CANONICAL_SAFE_MINTS.has(clean),
      });
      const assessment = unified.assessment;
      const archetype = assessment.archetype;
      const totalLiquidityUsd = unified.effectiveLiquidityUsd;
      const fused = { checks: unified.checks, extraPenalty: unified.extraPenalty };

      const signals = [...assessment.signals];
      let riskScore = unified.riskScore;
      const spreadThreshold = archetype === "UNVERIFIED" ? 3.5 : 5.0;
      if (
        dexSpreadPct !== null &&
        Math.abs(dexSpreadPct) >= spreadThreshold &&
        archetype !== "NATIVE_BASE"
      ) {
        const p = Math.abs(dexSpreadPct) >= 10 ? 18 : 10;
        riskScore = Math.min(100, riskScore + p);
        signals.unshift({
          code: "DEX_PRICE_DISLOCATION",
          label: "Global vs DEX Spread",
          severity: Math.abs(dexSpreadPct) >= 10 ? "HIGH" : "MODERATE",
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

      const resolvedSymbol = tokenRes?.attributes?.symbol ?? primaryPool?.symbol ?? clean.slice(0, 5);
      const resolvedName = tokenRes?.attributes?.name ?? primaryPool?.name ?? clean;
      const impersonatorOf = await detectCanonicalImpersonator({
        mint: clean,
        symbol: resolvedSymbol,
        name: resolvedName,
        isVerified: archetype !== "UNVERIFIED",
      });
      if (impersonatorOf) {
        riskScore = Math.max(riskScore, 76);
        signals.unshift({
          code: "IMPERSONATOR_CLONE",
          label: `Impersonates Official ${impersonatorOf.symbol}`,
          severity: "HIGH",
          detail: `${impersonatorOf.reason}. Official contract starts with ${impersonatorOf.officialMint.slice(0, 6)}.`,
          penalty: 35,
        });
      }

      return {
        tokenAddress: clean,
        symbol: resolvedSymbol,
        name: resolvedName,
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
        ohlcvClose: [],
        ohlcvPoints: [],
        security,
        topHolders,
        holdersChart,
        recentTrades,
        impersonatorOf,
        fetchedAt: new Date().toISOString(),
        attribution: ATTRIBUTION,
      };
    },
    60_000
  );

  const primaryPool = baseAudit.topPools[0];
  let ohlcvPoints = primaryPool?.poolAddress
    ? await fetchPoolOhlcv(primaryPool.poolAddress, timeframe)
    : [];
  const ohlcvClose =
    ohlcvPoints.length >= 2
      ? ohlcvPoints.map((p) => p.close)
      : primaryPool?.sparkline ??
        synthSparkline(
          baseAudit.priceUsd,
          baseAudit.priceChange24h ?? 0,
          baseAudit.priceChange1h ?? 0,
          baseAudit.priceChange5m ?? 0
        );
  if (ohlcvPoints.length < 2 && ohlcvClose.length >= 2) {
    const nowSec = Math.floor(Date.now() / 1000);
    ohlcvPoints = ohlcvClose.map((c, idx) => ({
      ts: nowSec - (ohlcvClose.length - 1 - idx) * 3600,
      close: c,
    }));
  }

  return {
    ...baseAudit,
    timeframe,
    ohlcvClose,
    ohlcvPoints,
  };
}

export async function searchSolanaPools(query: string): Promise<PoolRadarItem[]> {
  const clean = query.trim();
  if (!clean) return [];
  const qUpper = clean.toUpperCase();
  const { data } = await withCache<PoolRadarItem[]>(`search_v9_${clean.toLowerCase()}`, async () => {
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
    const seenMints = new Set<string>();
    const rawPools: PoolRadarItem[] = [];
    for (const p of json.data ?? []) {
      const item = parsePoolResource(p, includedTokens, includedDexes);
      if (!item.tokenAddress || seenMints.has(item.tokenAddress)) continue;
      seenMints.add(item.tokenAddress);
      rawPools.push(item);
      if (rawPools.length >= 16) break;
    }
    const { pools: enriched, jupMap } = await enrichPoolsWithJupiterV2Detailed(rawPools);

    // Rank verified & CoinGecko-indexed tokens and true quote-side liquidity ABOVE unverified vanity impersonators!
    enriched.sort((a, b) => {
      const ja = jupMap.get(a.tokenAddress);
      const jb = jupMap.get(b.tokenAddress);
      const verA = (ja?.isVerified ? 2 : 0) + (a.coingeckoCoinId ? 1 : 0);
      const verB = (jb?.isVerified ? 2 : 0) + (b.coingeckoCoinId ? 1 : 0);
      if (verA !== verB) return verB - verA;

      const exactA = a.symbol.toUpperCase() === qUpper || a.tokenAddress === clean ? 1 : 0;
      const exactB = b.symbol.toUpperCase() === qUpper || b.tokenAddress === clean ? 1 : 0;
      if (exactA !== exactB) return exactB - exactA;

      return b.liquidityUsd - a.liquidityUsd;
    });
    return enriched.slice(0, 14);
  });
  return data;
}

type MultiTokenMetricEntry = {
  symbol: string;
  name: string;
  decimals: number;
  imageUrl: string | null;
  priceUsd: number;
  liquidityUsd: number;
  volume24hUsd: number;
  fdvUsd: number;
  coingeckoCoinId: string | null;
};

const perMintMetricsCache = new Map<string, CacheEntry<MultiTokenMetricEntry | null>>();

function setPerMintMetric(mint: string, entry: MultiTokenMetricEntry | null, ttlMs: number): void {
  if (perMintMetricsCache.has(mint)) perMintMetricsCache.delete(mint);
  perMintMetricsCache.set(mint, { value: entry, expiresAt: Date.now() + ttlMs });
  while (perMintMetricsCache.size > MAX_CACHE_ENTRIES) {
    const oldest = perMintMetricsCache.keys().next().value;
    if (oldest === undefined) break;
    perMintMetricsCache.delete(oldest);
  }
}

export async function fetchMultiTokenMetrics(
  mints: string[]
): Promise<Map<string, MultiTokenMetricEntry>> {
  const result = new Map<string, MultiTokenMetricEntry>();
  const clean = Array.from(
    new Set(mints.filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m)))
  ).slice(0, 90);
  if (clean.length === 0) return result;

  const now = Date.now();
  const toFetch: string[] = [];
  for (const mint of clean) {
    const hit = perMintMetricsCache.get(mint);
    if (hit && hit.expiresAt > now) {
      if (hit.value) result.set(mint, hit.value);
    } else {
      toFetch.push(mint);
    }
  }

  if (toFetch.length > 0) {
    // CoinGecko /tokens/multi/ accepts up to 30 mints per request; chunk up to 90 in parallel
    const chunks: string[][] = [];
    for (let i = 0; i < toFetch.length; i += 30) {
      chunks.push(toFetch.slice(i, i + 30));
    }
    const chunkEntries = await Promise.all(
      chunks.map(async (chunk) => {
        const key = `multi_tokens_v2_${chunk.slice().sort().join(",")}`;
        try {
          const { data } = await withCache<Array<[string, MultiTokenMetricEntry]>>(
            key,
            async () => {
              const req = buildOnchainRequest(
                `/networks/solana/tokens/multi/${encodeURIComponent(chunk.join(","))}`
              );
              const json = await fetchJson<{ data?: RawGtResource[] }>(req.url, req.headers);
              const entries: Array<[string, MultiTokenMetricEntry]> = [];
              const foundMints = new Set<string>();
              for (const item of json.data ?? []) {
                const a = item.attributes ?? {};
                const addr = String(a.address ?? "");
                if (!addr) continue;
                const parsedDecimals = Number(a.decimals);
                const metric: MultiTokenMetricEntry = {
                  symbol: String(a.symbol ?? addr.slice(0, 4)),
                  name: String(a.name ?? a.symbol ?? addr),
                  decimals: Number.isFinite(parsedDecimals) && parsedDecimals >= 0 ? parsedDecimals : 6,
                  imageUrl: resolveLogoUrl(a.image_url, addr),
                  priceUsd: toNum(a.price_usd),
                  liquidityUsd: toNum(a.total_reserve_in_usd),
                  volume24hUsd: toNum(a.volume_usd?.h24),
                  fdvUsd: toNum(a.fdv_usd ?? a.market_cap_usd),
                  coingeckoCoinId: a.coingecko_coin_id ?? null,
                };
                foundMints.add(addr);
                setPerMintMetric(addr, metric, 45_000);
                entries.push([addr, metric]);
              }
              for (const mint of chunk) {
                if (!foundMints.has(mint)) {
                  setPerMintMetric(mint, null, 60_000);
                }
              }
              return entries;
            },
            45_000
          );
          return data;
        } catch {
          return [] as Array<[string, MultiTokenMetricEntry]>;
        }
      })
    );

    for (const data of chunkEntries) {
      for (const [k, v] of data) {
        result.set(k, v);
      }
    }
  }
  return result;
}

// Curated CoinGecko coin_id -> Solana SPL mint mapping for clickable News -> VIGIL Audit jumps
const SOLANA_COIN_ID_MAP: Record<string, { symbol: string; mint: string }> = {
  solana: { symbol: "SOL", mint: "So11111111111111111111111111111111111111112" },
  "wrapped-solana": { symbol: "SOL", mint: "So11111111111111111111111111111111111111112" },
  "usd-coin": { symbol: "USDC", mint: "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" },
  "jupiter-exchange-solana": { symbol: "JUP", mint: "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" },
  bonk: { symbol: "BONK", mint: "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" },
  seeker: { symbol: "SKR", mint: "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3" },
  dogwifcoin: { symbol: "WIF", mint: "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" },
  "pyth-network": { symbol: "PYTH", mint: "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3" },
  raydium: { symbol: "RAY", mint: "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R" },
  "jito-governance-token": { symbol: "JTO", mint: "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL" },
  "pudgy-penguins": { symbol: "PENGU", mint: "2zMMhcVQEXDtdEjfvsFS7oL7H13fA26zK1zQ8E7Zpump" },
  "official-trump": { symbol: "TRUMP", mint: "6p6xgHyF7AeE6TZkSmFsko444wqoP15icUSqi2jfGiPN" },
  "render-token": { symbol: "RENDER", mint: "rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof" },
  helium: { symbol: "HNT", mint: "hntyVP6YFm1Hg25TN9WGLqM12b8TQmcknKrdu1oxWux" },
  orca: { symbol: "ORCA", mint: "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE" },
  popcat: { symbol: "POPCAT", mint: "7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr" },
  fartcoin: { symbol: "FARTCOIN", mint: "9BB6NFEcjBCtnNLFko2FqVQBq8HHM13kCyYcdQbgpump" },
  "cat-in-a-dogs-world": { symbol: "MEW", mint: "MEW1gQWJ3nEXg2qgERiKu7FAFj79PHvQVREQUzScPP5" },
  kamino: { symbol: "KMNO", mint: "KMNo3nJsBXfcpJTVhZcXLW7RmTwTt4GVFE7suUBo9sS" },
  "drift-protocol": { symbol: "DRIFT", mint: "DriFtupJYLTosbwoN8koMbEYSx54aFAVLddWsbksjwg7" },
  tensor: { symbol: "TNSR", mint: "TNSRxcUxoT9xBG3de7PiJyTDYu7kskLqcpddxnEJAS6" },
  "book-of-meme": { symbol: "BOME", mint: "ukHH6c7mMyiWCf1b9pnWe25TSpkDDt3H5pQZgZ74J82" },
  ponke: { symbol: "PONKE", mint: "5z3EqYQo9HiCEs3R84RCDMu2n7anpDMxRhdK8PSWmrRC" },
  "marinade-staked-sol": { symbol: "mSOL", mint: "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So" },
  "jito-staked-sol": { symbol: "JitoSOL", mint: "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn" },
};

function decodeHtmlEntities(raw: string): string {
  return raw
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, "\"")
    .replace(/&#39;|&apos;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ")
    .replace(/&#(\d+);/g, (_, num) => {
      const code = Number(num);
      return Number.isFinite(code) ? String.fromCharCode(code) : "";
    })
    .replace(/\s+/g, " ")
    .trim();
}

function extractHostName(urlStr: string): string {
  try {
    return new URL(urlStr).hostname.replace(/^www\./, "");
  } catch {
    return "Crypto News";
  }
}

function parseTimestampMs(raw: unknown): number {
  if (typeof raw === "number" && Number.isFinite(raw)) {
    return raw > 1_000_000_000_000 ? raw : raw * 1000;
  }
  if (typeof raw === "string" && raw.trim()) {
    const num = Number(raw);
    if (Number.isFinite(num) && num > 1_000_000_000) {
      return num > 1_000_000_000_000 ? num : num * 1000;
    }
    const parsed = Date.parse(raw);
    if (Number.isFinite(parsed)) return parsed;
  }
  return Date.now();
}

function extractRelatedSolanaTokens(
  rawCoinIds: unknown,
  title: string
): NewsRelatedToken[] {
  const out: NewsRelatedToken[] = [];
  const seen = new Set<string>();
  const addCoinId = (cid: string) => {
    const clean = cid.trim().toLowerCase();
    const mapped = SOLANA_COIN_ID_MAP[clean];
    if (mapped && !seen.has(mapped.mint)) {
      seen.add(mapped.mint);
      out.push({ coinId: clean, symbol: mapped.symbol, mint: mapped.mint });
    }
  };
  if (Array.isArray(rawCoinIds)) {
    for (const entry of rawCoinIds) {
      if (typeof entry === "string") addCoinId(entry);
    }
  }
  if (out.length < 2) {
    const lower = title.toLowerCase();
    const keywordMap: Array<[RegExp, string]> = [
      [/\bsolana\b|\$sol\b/, "solana"],
      [/\bjupiter\b|\$jup\b/, "jupiter-exchange-solana"],
      [/\bbonk\b/, "bonk"],
      [/\bdogwifhat\b|\bwif\b/, "dogwifcoin"],
      [/\braydium\b/, "raydium"],
      [/\bjito\b/, "jito-governance-token"],
      [/\bpyth\b/, "pyth-network"],
      [/\bpudgy\b|\bpengu\b/, "pudgy-penguins"],
      [/\bseeker\b|\bskr\b/, "seeker"],
    ];
    for (const [rx, cid] of keywordMap) {
      if (rx.test(lower)) addCoinId(cid);
      if (out.length >= 2) break;
    }
  }
  return out.slice(0, 2);
}

export async function fetchCryptoNews(options: {
  scope: "solana" | "all";
  coinId?: string | null;
  page?: number;
  perPage?: number;
}): Promise<CryptoNewsResponse> {
  const scope = options.scope === "all" ? "all" : "solana";
  const coinId = options.coinId?.trim().toLowerCase() || null;
  const safePage = Math.max(1, Math.min(20, Math.floor(options.page ?? 1)));
  const safePerPage = Math.max(5, Math.min(20, Math.floor(options.perPage ?? 15)));
  const effectiveCoinId = coinId ?? (scope === "solana" ? "solana" : null);
  const cacheKey = `cg_news_${scope}_${effectiveCoinId ?? "all"}_p${safePage}_n${safePerPage}`;

  const { data } = await withCache<CryptoNewsResponse>(
    cacheKey,
    async () => {
      const qs = new URLSearchParams({
        type: "news",
        page: String(safePage),
        per_page: String(safePerPage),
      });
      if (effectiveCoinId) {
        qs.set("coin_id", effectiveCoinId);
      }

      const req = buildCoinGeckoRequest(`/news?${qs.toString()}`);
      const rawJson = await fetchJson<unknown>(req.url, req.headers);

      const rawList: any[] = Array.isArray(rawJson)
        ? rawJson
        : Array.isArray((rawJson as any)?.data)
          ? (rawJson as any).data
          : [];

      const seenUrls = new Set<string>();
      const items: CryptoNewsArticle[] = [];

      for (let i = 0; i < rawList.length; i++) {
        const entry = rawList[i] ?? {};
        const url = typeof entry.url === "string" ? entry.url.trim() : "";
        const rawTitle = typeof entry.title === "string" ? entry.title : "";
        const title = decodeHtmlEntities(rawTitle);
        if (!url || !title || seenUrls.has(url)) continue;
        seenUrls.add(url);

        const imgCandidate =
          typeof entry.image === "string" && entry.image.startsWith("http")
            ? entry.image
            : typeof entry.thumb_2x === "string" && entry.thumb_2x.startsWith("http")
              ? entry.thumb_2x
              : null;

        const sourceName =
          typeof entry.source_name === "string" && entry.source_name.trim()
            ? decodeHtmlEntities(entry.source_name)
            : typeof entry.news_site === "string" && entry.news_site.trim()
              ? decodeHtmlEntities(entry.news_site)
              : extractHostName(url);

        const author =
          typeof entry.author === "string" && entry.author.trim()
            ? decodeHtmlEntities(entry.author)
            : null;

        const publishedAtMs = parseTimestampMs(entry.posted_at ?? entry.updated_at);
        const relatedTokens = extractRelatedSolanaTokens(entry.related_coin_ids, title);

        items.push({
          id: `${safePage}_${i}_${url.slice(-24)}`,
          title,
          url,
          imageUrl: imgCandidate,
          sourceName,
          author,
          publishedAtMs,
          relatedTokens,
        });
      }

      return {
        scope,
        coinId: effectiveCoinId,
        page: safePage,
        hasMore: rawList.length >= safePerPage && safePage < 20,
        source: "coingecko",
        items,
        fetchedAt: new Date().toISOString(),
        attribution: "News and market data by CoinGecko",
      };
    },
    60_000
  );

  return data;
}

export async function fetchWalletPnl(
  address: string,
  network: "mainnet" | "devnet" = "mainnet"
): Promise<WalletPnlSummary> {
  const empty: WalletPnlSummary = {
    address,
    network,
    hasData: false,
    realizedPnlUsd: 0,
    unrealizedPnlUsd: 0,
    totalPnlUsd: 0,
    winRatePct: null,
    tradedTokenCount: 0,
    totalTrades: 0,
    topTokens: [],
    fetchedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };

  if (network !== "mainnet" || !/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    return empty;
  }

  const cacheKey = `cg_wallet_pnl_${address}`;
  try {
    const { data } = await withCache<WalletPnlSummary>(
      cacheKey,
      async () => {
        const req = buildOnchainRequest(
          `/wallets/${encodeURIComponent(address)}/pnl?networks=solana`
        );
        const json = await fetchJson<{ data?: { attributes?: Record<string, any> } }>(
          req.url,
          req.headers
        );
        const attrs = json?.data?.attributes;
        if (!attrs) return empty;

        const networksArr: any[] = Array.isArray(attrs.networks) ? attrs.networks : [];
        const solSlice =
          networksArr.find((n) => String(n?.network ?? "").toLowerCase() === "solana") ?? null;

        const rawRealized = toNum(
          solSlice?.realized_pnl_usd ?? attrs.total_realized_pnl_usd,
          0
        );
        const rawUnrealized = toNum(
          solSlice?.unrealized_pnl_usd ?? attrs.total_unrealized_pnl_usd,
          0
        );

        const rawStats: any[] = Array.isArray(attrs.token_stats) ? attrs.token_stats : [];
        const solStats = rawStats.filter(
          (t) => !t?.network || String(t.network).toLowerCase() === "solana"
        );

        let wins = 0;
        let evaluated = 0;
        let totalTrades = 0;
        let sumRealized = 0;
        let sumUnrealized = 0;

        const mappedTokens: WalletTokenPnlItem[] = solStats
          .map((t): WalletTokenPnlItem => {
            const r = toNum(t.realized_pnl_usd, 0);
            const u = toNum(t.unrealized_pnl_usd, 0);
            const tot = r + u;
            sumRealized += r;
            sumUnrealized += u;
            const buyCount = Math.max(0, Math.round(toNum(t.total_buy_count, 0)));
            const sellCount = Math.max(0, Math.round(toNum(t.total_sell_count, 0)));
            totalTrades += buyCount + sellCount;
            if (Math.abs(tot) > 0.01) {
              evaluated += 1;
              if (tot > 0) wins += 1;
            }
            return {
              mint: String(t.address ?? ""),
              symbol: String(t.symbol ?? "").toUpperCase() || String(t.address ?? "").slice(0, 4),
              name: String(t.name ?? t.symbol ?? ""),
              realizedPnlUsd: r,
              unrealizedPnlUsd: u,
              totalPnlUsd: tot,
              totalBuyUsd: toNum(t.total_buy_usd, 0),
              totalSellUsd: toNum(t.total_sell_usd, 0),
              buyCount,
              sellCount,
            };
          })
          .filter((t) => Boolean(t.mint));

        const realizedPnlUsd =
          Math.abs(rawRealized) > 0.005 ? rawRealized : sumRealized;
        const unrealizedPnlUsd =
          Math.abs(rawUnrealized) > 0.005 ? rawUnrealized : sumUnrealized;
        const totalPnlUsd = realizedPnlUsd + unrealizedPnlUsd;

        const tradedTokenCount = Math.max(
          Math.round(toNum(solSlice?.tokens ?? attrs.total_tokens, 0)),
          mappedTokens.length
        );
        const hasData =
          tradedTokenCount > 0 ||
          totalTrades > 0 ||
          Math.abs(realizedPnlUsd) > 0.005 ||
          Math.abs(unrealizedPnlUsd) > 0.005;

        const winRatePct =
          evaluated > 0 ? Math.round((wins / evaluated) * 1000) / 10 : null;

        const topTokens = mappedTokens
          .slice()
          .sort((a, b) => Math.abs(b.totalPnlUsd) - Math.abs(a.totalPnlUsd))
          .slice(0, 20);

        return {
          address,
          network,
          hasData,
          realizedPnlUsd,
          unrealizedPnlUsd,
          totalPnlUsd,
          winRatePct,
          tradedTokenCount,
          totalTrades,
          topTokens,
          fetchedAt: new Date().toISOString(),
          attribution: ATTRIBUTION,
        };
      },
      60_000
    );
    return data;
  } catch {
    return empty;
  }
}

/**
 * Fast, rich Solana Mainnet wallet history powered by CoinGecko Analyst endpoints:
 * - /onchain/networks/solana/wallets/{address}/trades
 * - /onchain/networks/solana/wallets/{address}/transfers
 */
export async function fetchCoinGeckoWalletActivity(
  address: string,
  limit = 20
): Promise<WalletHistoryItem[]> {
  const clean = address.trim();
  if (!clean) return [];
  const safeLimit = Math.min(30, Math.max(5, Math.floor(limit)));
  const cacheKey = `cg_wallet_activity_v1_${clean}_${safeLimit}`;

  try {
    const { data } = await withCache<WalletHistoryItem[]>(
      cacheKey,
      async () => {
        // Explicitly request the maximum 29-day window (omitting from/to caps CoinGecko at 7 days)
        const now = new Date();
        const fromDate = new Date(now.getTime() - 29 * 24 * 60 * 60 * 1000);
        const toIso = now.toISOString().slice(0, 16);
        const fromIso = fromDate.toISOString().slice(0, 16);
        const rangeQs = `from=${encodeURIComponent(fromIso)}&to=${encodeURIComponent(toIso)}&per_page=${safeLimit}`;

        const tradesReq = buildOnchainRequest(
          `/networks/solana/wallets/${encodeURIComponent(clean)}/trades?${rangeQs}`
        );
        const transfersReq = buildOnchainRequest(
          `/networks/solana/wallets/${encodeURIComponent(clean)}/transfers?${rangeQs}`
        );

        const [tradesRes, transfersRes] = await Promise.allSettled([
          fetchJson<{ data?: Array<{ attributes?: Record<string, any> }> }>(
            tradesReq.url,
            tradesReq.headers
          ),
          fetchJson<{ data?: Array<{ attributes?: Record<string, any> }> }>(
            transfersReq.url,
            transfersReq.headers
          ),
        ]);

        const rawTrades = tradesRes.status === "fulfilled" ? tradesRes.value?.data ?? [] : [];
        const rawTransfers = transfersRes.status === "fulfilled" ? transfersRes.value?.data ?? [] : [];

        // Gather mints from both trades and transfers so we can resolve symbols, prices & logos in 1 batch
        const tradeMints = new Set<string>();
        for (const t of rawTrades) {
          const a = t.attributes ?? {};
          if (typeof a.from_token_address === "string" && a.from_token_address.trim()) {
            tradeMints.add(normalizeSolanaMint(a.from_token_address));
          }
          if (typeof a.to_token_address === "string" && a.to_token_address.trim()) {
            tradeMints.add(normalizeSolanaMint(a.to_token_address));
          }
        }
        for (const tr of rawTransfers) {
          const a = tr.attributes ?? {};
          if (typeof a.token_address === "string" && a.token_address.trim()) {
            tradeMints.add(normalizeSolanaMint(a.token_address));
          }
        }
        const metaMap =
          tradeMints.size > 0
            ? await fetchMultiTokenMetrics(Array.from(tradeMints).slice(0, 30)).catch(() => new Map())
            : new Map();

        const bySig = new Map<string, WalletHistoryItem>();
        const SOL_MINT = "So11111111111111111111111111111111111111112";

        const prettyDex = (raw: string | undefined): string => {
          const v = (raw ?? "").trim();
          if (!v) return "Solana DEX";
          return v
            .replace(/[_-]+/g, " ")
            .replace(/\b\w/g, (c) => c.toUpperCase());
        };

        const shortMint = (m: string) =>
          m === SOL_MINT
            ? "SOL"
            : metaMap.get(m)?.symbol || (m.length > 6 ? m.slice(0, 4).toUpperCase() : m.toUpperCase());

        // 1. Swaps from CoinGecko Analyst Wallet Trades
        for (const row of rawTrades) {
          const a = row.attributes ?? {};
          const sig = String(a.tx_hash ?? "").trim();
          if (!sig || bySig.has(sig)) continue;
          const fromMint = normalizeSolanaMint(String(a.from_token_address ?? ""));
          const toMint = normalizeSolanaMint(String(a.to_token_address ?? ""));
          const fromAmt = toNum(a.from_token_amount, 0);
          const toAmt = toNum(a.to_token_amount, 0);
          const volUsd = toNum(a.volume_in_usd, 0);
          const tsMs = a.block_timestamp ? Date.parse(String(a.block_timestamp)) : Date.now();

          const fromSym = shortMint(fromMint);
          const toSym = shortMint(toMint);
          const toMeta = metaMap.get(toMint);
          const dexLabel = prettyDex(typeof a.pool_dex === "string" ? a.pool_dex : undefined);

          bySig.set(sig, {
            signature: sig,
            blockTimeMs: Number.isFinite(tsMs) ? tsMs : Date.now(),
            status: "Confirmed",
            kind: "SWAP",
            title: `Swapped ${fromSym} to ${toSym}`,
            subtitle: dexLabel,
            primarySymbol: toSym,
            primaryMint: toMint || null,
            primaryImageUrl: toMeta?.imageUrl ?? null,
            primaryDelta: toAmt,
            primaryUsdValue: volUsd >= 0.01 ? volUsd : null,
            secondarySymbol: fromSym,
            secondaryMint: fromMint || null,
            secondaryDelta: fromAmt > 0 ? -fromAmt : null,
            counterparty: typeof a.pool_address === "string" ? a.pool_address : null,
            protocol: dexLabel,
            feeSol: 0.000005,
            memo: null,
            network: "mainnet",
            explorerUrl: `https://solscan.io/tx/${sig}`,
          });
        }

        // 2. Token transfers from CoinGecko Analyst Wallet Transfers (skip tx_hash already captured as SWAP)
        for (const row of rawTransfers) {
          const a = row.attributes ?? {};
          const sig = String(a.tx_hash ?? "").trim();
          if (!sig || bySig.has(sig)) continue;
          const dir = String(a.direction ?? "").toLowerCase();
          const isReceive = dir === "in";
          const rawMint = String(a.token_address ?? "").trim();
          const mint = normalizeSolanaMint(rawMint);
          const isNativeSol = mint === SOL_MINT;
          const sym = isNativeSol ? "SOL" : (String(a.symbol ?? "").trim().toUpperCase() || shortMint(mint));
          let amt = toNum(a.amount, 0);
          if (amt <= 0 && a.amount_raw && a.decimals !== undefined) {
            const dec = toNum(a.decimals, 0);
            amt = toNum(a.amount_raw, 0) / Math.pow(10, dec);
          }
          if (amt <= 0) continue;
          const tsMs = a.block_timestamp ? Date.parse(String(a.block_timestamp)) : Date.now();
          const counterparty = isReceive
            ? (typeof a.from_address === "string" ? a.from_address : null)
            : (typeof a.to_address === "string" ? a.to_address : null);
          const cpShort =
            counterparty && counterparty.length > 12
              ? `${counterparty.slice(0, 4)}...${counterparty.slice(-4)}`
              : counterparty;
          const meta = metaMap.get(mint);

          bySig.set(sig, {
            signature: sig,
            blockTimeMs: Number.isFinite(tsMs) ? tsMs : Date.now(),
            status: "Confirmed",
            kind: isReceive ? "RECEIVE" : "SEND",
            title: isReceive ? `Received ${sym}` : `Sent ${sym}`,
            subtitle: cpShort ? (isReceive ? `From ${cpShort}` : `To ${cpShort}`) : "Solana transfer",
            primarySymbol: sym,
            primaryMint: mint || null,
            primaryImageUrl: meta?.imageUrl ?? null,
            primaryDelta: isReceive ? amt : -amt,
            primaryUsdValue:
              meta?.priceUsd && meta.priceUsd > 0 ? amt * meta.priceUsd : null,
            secondarySymbol: null,
            secondaryMint: null,
            secondaryDelta: null,
            counterparty,
            protocol: isNativeSol ? "Transfer" : "SPL Transfer",
            feeSol: isReceive ? 0 : 0.000005,
            memo: null,
            network: "mainnet",
            explorerUrl: `https://solscan.io/tx/${sig}`,
          });
        }

        return Array.from(bySig.values())
          .sort((a, b) => b.blockTimeMs - a.blockTimeMs)
          .slice(0, safeLimit);
      },
      25_000
    );
    return data;
  } catch {
    return [];
  }
}
