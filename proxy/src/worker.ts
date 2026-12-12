import {
  fetchBatchLivePrices,
  fetchMarketOverview,
  fetchMultiFiatFx,
  fetchMultiTokenMetrics,
  fetchNewSolanaPools,
  fetchPaginatedMarkets,
  fetchSolanaRadar,
  fetchTokenAudit,
  fetchTokenizedStocks,
  searchSolanaPools,
} from "./coingecko.js";
import { buildJupiterSwapTx, fetchJupiterQuote, simulateRoundTrip } from "./jupiter.js";
import { VIGIL_FAVICON_PNG_BASE64 } from "./favicon.js";
import { assessPoolRisk } from "./riskEngine.js";
import { setRuntimeEnv } from "./runtimeEnv.js";
import { resolveSkrForward, resolveSkrReverse } from "./skrDomains.js";
import {
  SGT_GROUP_ADDRESS,
  scanWalletPortfolioXray,
  verifySeekerGenesisToken,
} from "./solanaRpc.js";
import { handleLivePriceWebSocket } from "./wsRelay.js";

export interface WorkerEnv {
  COINGECKO_API_KEY?: string;
  COINGECKO_TIER?: string;
  CACHE_TTL_MS?: string;
  SOLANA_RPC_URL?: string;
  SOLANA_MAINNET_RPC_URL?: string;
}

const CORS_HEADERS: Record<string, string> = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

const BASE58_ADDR = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

function jsonResponse(body: unknown, status = 200, cacheMaxAgeSec = 0): Response {
  const headers: Record<string, string> = {
    "Content-Type": "application/json; charset=utf-8",
    ...CORS_HEADERS,
  };
  if (cacheMaxAgeSec > 0 && status === 200) {
    headers["Cache-Control"] = `public, max-age=${cacheMaxAgeSec}`;
  }
  return new Response(JSON.stringify(body), { status, headers });
}

export default {
  async fetch(request: Request, env: WorkerEnv): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    if (request.method !== "GET" && request.method !== "POST") {
      return jsonResponse({ error: "Method not allowed" }, 405);
    }

    setRuntimeEnv({
      COINGECKO_API_KEY: env.COINGECKO_API_KEY,
      COINGECKO_TIER: env.COINGECKO_TIER,
      CACHE_TTL_MS: env.CACHE_TTL_MS,
      SOLANA_RPC_URL: env.SOLANA_RPC_URL,
      SOLANA_MAINNET_RPC_URL: env.SOLANA_MAINNET_RPC_URL,
    });

    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, "") || "/";

    try {
      if (path === "/favicon.ico" || path === "/icon.png") {
        const bin = Uint8Array.from(atob(VIGIL_FAVICON_PNG_BASE64), (c) => c.charCodeAt(0));
        return new Response(bin, {
          status: 200,
          headers: {
            "Content-Type": "image/png",
            "Cache-Control": "public, max-age=86400",
            ...CORS_HEADERS,
          },
        });
      }

      if (path === "/ws/live") {
        return await handleLivePriceWebSocket(request, env.COINGECKO_API_KEY);
      }

      if (path === "/" || path === "/api/v1/health") {
        const hasKey = Boolean(env.COINGECKO_API_KEY?.trim());
        const rawTier = (env.COINGECKO_TIER ?? "demo").trim().toLowerCase();
        return jsonResponse({
          ok: true,
          service: "vigil-coingecko-proxy",
          runtime: "cloudflare-workers",
          version: "6.0.0",
          tier: hasKey ? (rawTier === "pro" ? "pro" : "demo") : "public",
          wsRelay: hasKey && rawTier === "pro",
          apis: ["coingecko-pro", "coingecko-ws-g1", "rugcheck", "jupiter-shield", "jupiter-price-v3", "dexscreener"],
          sgtGroupAddress: SGT_GROUP_ADDRESS,
          attribution: ATTRIBUTION,
          timestamp: new Date().toISOString(),
        });
      }

      if (path === "/api/v1/markets") {
        const rawTab = (url.searchParams.get("tab") ?? "trending").toLowerCase();
        const tab: "trending" | "volume" | "new" | "stocks" =
          rawTab === "volume"
            ? "volume"
            : rawTab === "new"
              ? "new"
              : rawTab === "stocks"
                ? "stocks"
                : "trending";
        const rawDur = (url.searchParams.get("duration") ?? "24h").toLowerCase();
        const duration: "1h" | "6h" | "24h" =
          rawDur === "1h" ? "1h" : rawDur === "6h" ? "6h" : "24h";
        const page = Math.min(10, Math.max(1, Number(url.searchParams.get("page") ?? 1) || 1));
        const res = await fetchPaginatedMarkets(tab, page, duration);
        return jsonResponse(res, 200, 8);
      }

      if (path === "/api/v1/prices") {
        const rawMints = (url.searchParams.get("mints") ?? "").trim();
        const mints = rawMints
          .split(",")
          .map((m) => m.trim())
          .filter((m) => BASE58_ADDR.test(m))
          .slice(0, 50);
        if (mints.length === 0) {
          return jsonResponse({ error: "Provide 1..50 comma-separated Solana mint addresses" }, 400);
        }
        const prices = await fetchBatchLivePrices(mints);
        return jsonResponse(prices, 200, 4);
      }

      if (path === "/api/v1/simulate-roundtrip") {
        const mint = (url.searchParams.get("mint") ?? "").trim();
        if (!BASE58_ADDR.test(mint)) {
          return jsonResponse({ error: "Invalid Solana base58 mint address" }, 400);
        }
        const solAmount = Number(url.searchParams.get("solAmount") ?? 0.1);
        const sim = await simulateRoundTrip(mint, Number.isFinite(solAmount) ? solAmount : 0.1);
        return jsonResponse(sim, 200, 10);
      }

      if (path === "/api/v1/widget") {
        const radar = await fetchSolanaRadar();
        const highRiskPools = radar.pools.filter(
          (p) => p.riskLevel === "HIGH" || p.riskLevel === "CRITICAL"
        );
        const riskiest = radar.pools.slice().sort((a, b) => b.riskScore - a.riskScore)[0];
        const posture =
          highRiskPools.length >= 6 ? "HIGH RISK" : highRiskPools.length >= 2 ? "ELEVATED" : "CALM";
        return jsonResponse(
          {
            solPriceUsd: radar.market.solPriceUsd,
            solChange24h: radar.market.solChange24h,
            skrPriceUsd: radar.market.skrPriceUsd,
            skrChange24h: radar.market.skrChange24h,
            highRiskCount: highRiskPools.length,
            topAlertSymbol: riskiest?.symbol ?? "SOL",
            topAlertRisk: riskiest?.riskScore ?? 0,
            marketPosture: posture,
            updatedAt: radar.fetchedAt,
            attribution: "Data by CoinGecko",
          },
          200,
          30
        );
      }

      if (path === "/api/v1/market") {
        const result = await fetchMarketOverview();
        return jsonResponse({ ...result.data, cached: result.cached }, 200, 30);
      }

      if (path === "/api/v1/radar") {
        const radar = await fetchSolanaRadar();
        return jsonResponse(radar, 200, 30);
      }

      if (path === "/api/v1/feed") {
        const tab = (url.searchParams.get("tab") ?? "trending").toLowerCase();
        if (tab === "new") {
          const pools = await fetchNewSolanaPools();
          return jsonResponse(
            { tab: "new", pools, stocks: [], fetchedAt: new Date().toISOString(), attribution: ATTRIBUTION },
            200,
            30
          );
        }
        if (tab === "stocks") {
          const stocks = await fetchTokenizedStocks();
          return jsonResponse(
            { tab: "stocks", pools: [], stocks, fetchedAt: new Date().toISOString(), attribution: "Data by CoinGecko" },
            200,
            45
          );
        }
        const radar = await fetchSolanaRadar();
        return jsonResponse(
          { tab: "trending", pools: radar.pools, stocks: [], fetchedAt: radar.fetchedAt, attribution: ATTRIBUTION },
          200,
          30
        );
      }

      if (path === "/api/v1/swap/quote" && request.method === "GET") {
        const inputMint = (url.searchParams.get("inputMint") ?? "So11111111111111111111111111111111111111112").trim();
        const outputMint = (url.searchParams.get("outputMint") ?? "").trim();
        const amount = (url.searchParams.get("amount") ?? "100000000").trim();
        const slippageBps = Math.min(1500, Math.max(10, Number(url.searchParams.get("slippageBps") ?? 50)));
        if (!BASE58_ADDR.test(inputMint) || !BASE58_ADDR.test(outputMint)) {
          return jsonResponse({ error: "Invalid inputMint or outputMint" }, 400);
        }
        if (!/^\d+$/.test(amount) || Number(amount) <= 0) {
          return jsonResponse({ error: "Invalid lamport amount" }, 400);
        }
        const quote = await fetchJupiterQuote({
          inputMint,
          outputMint,
          amountLamports: amount,
          slippageBps,
        });
        return jsonResponse(quote, 200, 0);
      }

      if (path === "/api/v1/swap/build" && request.method === "POST") {
        const body = (await request.json().catch(() => null)) as {
          quoteResponse?: Record<string, unknown>;
          userPublicKey?: string;
        } | null;
        const userPublicKey = (body?.userPublicKey ?? "").trim();
        if (!body?.quoteResponse || !BASE58_ADDR.test(userPublicKey)) {
          return jsonResponse({ error: "Missing quoteResponse or valid userPublicKey" }, 400);
        }
        const built = await buildJupiterSwapTx({
          quoteResponse: body.quoteResponse,
          userPublicKey,
        });
        return jsonResponse(built, 200, 0);
      }

      if (path === "/api/v1/fx") {
        const fx = await fetchMultiFiatFx();
        return jsonResponse(fx, 200, 30);
      }

      if (path === "/api/v1/skr/resolve") {
        const name = (url.searchParams.get("name") ?? "").trim();
        if (name.length < 1) {
          return jsonResponse({ error: "Provide a .skr domain name" }, 400);
        }
        const resolved = await resolveSkrForward(name);
        return jsonResponse(resolved, 200, 0);
      }

      if (path === "/api/v1/skr/reverse") {
        const address = (url.searchParams.get("address") ?? "").trim();
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana wallet address" }, 400);
        }
        const reversed = await resolveSkrReverse(address);
        return jsonResponse(reversed, 200, 30);
      }

      if (path === "/api/v1/search") {
        const q = (url.searchParams.get("q") ?? "").trim();
        if (q.length < 2) {
          return jsonResponse({ error: "Query must be at least 2 characters" }, 400);
        }
        const pools = await searchSolanaPools(q);
        return jsonResponse(
          {
            query: q,
            pools,
            attribution: "On-chain DEX data by GeckoTerminal",
          },
          200,
          20
        );
      }

      if (path === "/api/v1/tokens/multi") {
        const rawMints = (url.searchParams.get("mints") ?? "").trim();
        const mints = rawMints
          .split(",")
          .map((m) => m.trim())
          .filter((m) => BASE58_ADDR.test(m))
          .slice(0, 30);
        if (mints.length === 0) {
          return jsonResponse({ error: "Provide 1..30 comma-separated Solana mint addresses" }, 400);
        }
        const metricsMap = await fetchMultiTokenMetrics(mints);
        const tokens = Array.from(metricsMap.entries()).map(([mint, m]) => {
          const assessment = assessPoolRisk({
            tokenAddress: mint,
            symbol: m.symbol,
            liquidityUsd: m.liquidityUsd,
            volume24hUsd: m.volume24hUsd,
            fdvUsd: m.fdvUsd,
            priceChange5m: 0,
            priceChange1h: 0,
            priceChange24h: 0,
            buys1h: 0,
            sells1h: 0,
            poolAgeHours: null,
            hasCoingeckoId: Boolean(m.coingeckoCoinId),
          });
          return {
            mint,
            symbol: m.symbol,
            name: m.name,
            imageUrl: m.imageUrl,
            priceUsd: m.priceUsd,
            liquidityUsd: m.liquidityUsd,
            volume24hUsd: m.volume24hUsd,
            fdvUsd: m.fdvUsd,
            riskScore: assessment.riskScore,
            healthScore: assessment.healthScore,
            riskLevel: assessment.riskLevel,
          };
        });
        return jsonResponse(
          {
            tokens,
            attribution: ATTRIBUTION,
          },
          200,
          30
        );
      }

      const tokenMatch = path.match(/^\/api\/v1\/token\/([^/]+)$/);
      if (tokenMatch) {
        const address = decodeURIComponent(tokenMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana base58 mint address" }, 400);
        }
        const rawTf = (url.searchParams.get("tf") ?? "24h").toLowerCase();
        const tf: "1h" | "24h" | "7d" | "30d" =
          rawTf === "1h" ? "1h" : rawTf === "7d" ? "7d" : rawTf === "30d" ? "30d" : "24h";
        const audit = await fetchTokenAudit(address, tf);
        return jsonResponse(audit, 200, 20);
      }

      const sgtMatch = path.match(/^\/api\/v1\/wallet\/([^/]+)\/sgt$/);
      if (sgtMatch) {
        const address = decodeURIComponent(sgtMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana wallet address" }, 400);
        }
        const network = url.searchParams.get("network") === "devnet" ? "devnet" : "mainnet";
        const status = await verifySeekerGenesisToken(address, network);
        return jsonResponse(status, 200, 30);
      }

      const xrayMatch = path.match(/^\/api\/v1\/wallet\/([^/]+)\/xray$/);
      if (xrayMatch) {
        const address = decodeURIComponent(xrayMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana wallet address" }, 400);
        }
        const network = url.searchParams.get("network") === "devnet" ? "devnet" : "mainnet";
        const xray = await scanWalletPortfolioXray(address, network);
        return jsonResponse(xray, 200, 20);
      }

      return jsonResponse({ error: "Not found" }, 404);
    } catch (err) {
      return jsonResponse(
        {
          error: "Upstream proxy request failed",
          detail: err instanceof Error ? err.message : String(err),
        },
        502
      );
    }
  },
};
