import { fetchTokenClusterMap, fetchWalletFlowMap } from "./bubbleGraph.js";
import {
  fetchBatchLivePrices,
  fetchCryptoNews,
  fetchMarketOverview,
  fetchMultiFiatFx,
  fetchMultiTokenMetrics,
  fetchNewSolanaPools,
  fetchPaginatedMarkets,
  fetchSolanaRadar,
  fetchTokenAudit,
  fetchTokenizedStocks,
  fetchWalletPnl,
  searchSolanaPools,
} from "./coingecko.js";
import {
  buildDevnetSwapTx,
  fetchDevnetSwapQuote,
  requestDevnetSolFaucet,
  resolveDevnetMirrorMints,
} from "./devnetDex.js";
import { buildJupiterSwapTx, fetchJupiterQuote, simulateRoundTrip } from "./jupiter.js";
import {
  LimitOrderValidationError,
  cancelJupiterLimitOrder,
  createJupiterLimitOrder,
  executeJupiterLimitOrderTx,
  fetchJupiterLimitOrders,
} from "./jupiterTrigger.js";
import { VIGIL_FAVICON_PNG_BASE64 } from "./favicon.js";
import { parsePayLinkParams, renderPayCheckoutHtml } from "./payPage.js";
import { assessPoolRisk } from "./riskEngine.js";
import { setRuntimeEnv } from "./runtimeEnv.js";
import { fetchJupiterTokensV2Meta } from "./securityClients.js";
import {
  fetchSolanaLstEarnOptions,
  inspectSolanaLinkAndBlink,
} from "./sentinelIntel.js";
import { resolveSkrForward, resolveSkrReverse } from "./skrDomains.js";
import {
  SGT_GROUP_ADDRESS,
  fetchWalletHistory,
  relaySolanaJsonRpc,
  scanWalletPortfolioXray,
  verifySeekerGenesisToken,
} from "./solanaRpc.js";
import type { WatchedWalletQuery } from "./types.js";
import { fetchWalletWatchFeed } from "./walletWatch.js";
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

const ANDROID_ASSET_LINKS = [
  {
    relation: [
      "delegate_permission/common.handle_all_urls",
    ],
    target: {
      namespace: "android_app",
      package_name: "com.vigilseeker.app",
      sha256_cert_fingerprints: [
        // Release signing certificate (CN=VIGIL for Seeker)
        "93:4E:DA:4C:3A:72:37:23:94:3E:06:31:EA:A6:20:35:44:CE:53:CB:EF:8B:73:37:48:B1:D4:FF:75:07:4F:FC",
        // Local debug signing certificate (for debug builds)
        "96:16:88:2A:D0:B1:E9:62:0A:D7:0B:C2:6B:07:F9:16:DA:9A:DF:E8:7D:59:74:C5:0C:DA:78:A1:32:22:69:5E",
      ],
    },
  },
];

export default {
  async fetch(request: Request, env: WorkerEnv): Promise<Response> {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }
    if (request.method !== "GET" && request.method !== "POST" && request.method !== "HEAD") {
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
    const path = url.pathname.replace(/\/+/g, "/").replace(/\/+$/, "") || "/";
    const isHead = request.method === "HEAD";

    try {
      if (path === "/.well-known/assetlinks.json") {
        // CRITICAL: Solana Mobile's URISourceVerifier.java checks exact string equality
        // "application/json".equals(conn.getContentType()) — NEVER append "; charset=utf-8"!
        const headers: Record<string, string> = {
          "Content-Type": "application/json",
          "Cache-Control": "public, max-age=3600",
          ...CORS_HEADERS,
        };
        return new Response(isHead ? null : JSON.stringify(ANDROID_ASSET_LINKS, null, 2), {
          status: 200,
          headers,
        });
      }

      if (path === "/favicon.ico" || path === "/icon.png" || path === "/vex-icon.png") {
        const bin = Uint8Array.from(atob(VIGIL_FAVICON_PNG_BASE64), (c) => c.charCodeAt(0));
        return new Response(isHead ? null : bin, {
          status: 200,
          headers: {
            "Content-Type": "image/png",
            "Content-Length": String(bin.byteLength),
            "Cache-Control": "public, max-age=86400",
            ...CORS_HEADERS,
          },
        });
      }

      if (path === "/pay") {
        const payParams = parsePayLinkParams(url);
        if (!payParams) {
          return new Response("Invalid Solana payment link", {
            status: 400,
            headers: { "Content-Type": "text/plain; charset=utf-8", ...CORS_HEADERS },
          });
        }
        const html = renderPayCheckoutHtml(payParams, url.origin);
        return new Response(isHead ? null : html, {
          status: 200,
          headers: {
            "Content-Type": "text/html; charset=utf-8",
            "Cache-Control": "public, max-age=300",
            "X-Content-Type-Options": "nosniff",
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

      if (
        (path === "/api/v1/swap/quote" || path === "/api/v1/devnet/swap/quote") &&
        request.method === "GET"
      ) {
        const inputMint = (url.searchParams.get("inputMint") ?? "So11111111111111111111111111111111111111112").trim();
        const outputMint = (url.searchParams.get("outputMint") ?? "").trim();
        const amount = (url.searchParams.get("amount") ?? "100000000").trim();
        const slippageBps = Math.min(1500, Math.max(10, Number(url.searchParams.get("slippageBps") ?? 50)));
        const isDevnetQuote =
          path === "/api/v1/devnet/swap/quote" ||
          (url.searchParams.get("cluster") ?? "").toLowerCase() === "devnet";
        if (!BASE58_ADDR.test(inputMint) || !BASE58_ADDR.test(outputMint)) {
          return jsonResponse({ error: "Invalid inputMint or outputMint" }, 400);
        }
        if (!/^\d+$/.test(amount) || Number(amount) <= 0) {
          return jsonResponse({ error: "Invalid lamport amount" }, 400);
        }
        const quote = isDevnetQuote
          ? await fetchDevnetSwapQuote({
              inputMint,
              outputMint,
              amountRaw: amount,
              slippageBps,
            })
          : await fetchJupiterQuote({
              inputMint,
              outputMint,
              amountLamports: amount,
              slippageBps,
            });
        return jsonResponse(quote, 200, 0);
      }

      if (
        (path === "/api/v1/swap/build" || path === "/api/v1/devnet/swap/build") &&
        request.method === "POST"
      ) {
        const body = (await request.json().catch(() => null)) as {
          quoteResponse?: Record<string, unknown>;
          userPublicKey?: string;
          cluster?: string;
          clientDevnetState?: {
            recentBlockhash: string;
            lastValidBlockHeight?: number;
            mintExists?: boolean;
            inMintExists?: boolean;
            outMintExists?: boolean;
            vaultLamports?: string;
          };
        } | null;
        const userPublicKey = (body?.userPublicKey ?? "").trim();
        if (!body?.quoteResponse || !BASE58_ADDR.test(userPublicKey)) {
          return jsonResponse({ error: "Missing quoteResponse or valid userPublicKey" }, 400);
        }
        const isDevnetBuild =
          path === "/api/v1/devnet/swap/build" ||
          body.cluster === "devnet" ||
          body.quoteResponse.cluster === "devnet";
        const built = isDevnetBuild
          ? await buildDevnetSwapTx({
              quoteResponse: body.quoteResponse,
              userPublicKey,
              clientDevnetState: body.clientDevnetState,
            })
          : await buildJupiterSwapTx({
              quoteResponse: body.quoteResponse,
              userPublicKey,
            });
        return jsonResponse(built, 200, 0);
      }

      if (path === "/api/v1/devnet/faucet" && request.method === "POST") {
        const body = (await request.json().catch(() => null)) as { address?: string } | null;
        const recipient = (body?.address ?? "").trim();
        if (!BASE58_ADDR.test(recipient)) {
          return jsonResponse({ error: "Provide a valid Solana wallet address" }, 400);
        }
        const drip = await requestDevnetSolFaucet(recipient);
        return jsonResponse(drip, 200, 0);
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
        const isDevnetReq = (url.searchParams.get("network") ?? "").toLowerCase() === "devnet";
        const mirrorMap = isDevnetReq
          ? await resolveDevnetMirrorMints(mints).catch(() => new Map())
          : new Map();
        const lookupMints = Array.from(
          new Set(mints.map((m) => mirrorMap.get(m)?.mainnetMint ?? m))
        );
        const [metricsMap, liveBatch, jupV2Map, solOverview] = await Promise.all([
          fetchMultiTokenMetrics(lookupMints),
          fetchBatchLivePrices(lookupMints).catch(() => ({
            prices: {} as Record<string, { priceUsd: number; change24h: number | null }>,
          })),
          fetchJupiterTokensV2Meta(lookupMints).catch(() => new Map()),
          lookupMints.includes("So11111111111111111111111111111111111111112")
            ? fetchMarketOverview().catch(() => null)
            : Promise.resolve(null),
        ]);
        const liveMap = liveBatch.prices ?? {};
        const tokens = mints
          .map((requestedMint) => {
            const canonicalMint = mirrorMap.get(requestedMint)?.mainnetMint ?? requestedMint;
            if (
              canonicalMint === "So11111111111111111111111111111111111111112" &&
              solOverview?.data
            ) {
              return {
                mint: requestedMint,
                canonicalMint,
                symbol: "SOL",
                name: "Solana",
                imageUrl:
                  solOverview.data.solImageUrl ??
                  "https://coin-images.coingecko.com/coins/images/4128/large/solana.png",
                priceUsd: solOverview.data.solPriceUsd,
                priceChange24h: solOverview.data.solChange24h,
                liquidityUsd: solOverview.data.solVolume24hUsd,
                volume24hUsd: solOverview.data.solVolume24hUsd,
                fdvUsd: solOverview.data.solMarketCapUsd,
                riskScore: 0,
                healthScore: 100,
                riskLevel: "LOW",
              };
            }
            const m = metricsMap.get(canonicalMint);
            const jupMeta = jupV2Map.get(canonicalMint) ?? null;
            if (!m && !jupMeta) return null;
            const live = liveMap[canonicalMint];
            const priceUsd =
              live && Number.isFinite(live.priceUsd) && live.priceUsd > 0
                ? live.priceUsd
                : m?.priceUsd ?? 0;
            const priceChange24h =
              live && typeof live.change24h === "number" && Number.isFinite(live.change24h)
                ? live.change24h
                : 0;
            const assessment = assessPoolRisk({
              tokenAddress: canonicalMint,
              symbol: m?.symbol ?? jupMeta?.symbol,
              priceUsd,
              liquidityUsd: m?.liquidityUsd ?? jupMeta?.jupLiquidityUsd ?? 0,
              volume24hUsd: m?.volume24hUsd ?? 0,
              fdvUsd: m?.fdvUsd ?? jupMeta?.jupMcapUsd ?? 0,
              priceChange5m: 0,
              priceChange1h: 0,
              priceChange24h,
              buys1h: 0,
              sells1h: 0,
              poolAgeHours: null,
              hasCoingeckoId: Boolean(m?.coingeckoCoinId),
              jupMeta,
            });
            return {
              mint: requestedMint,
              canonicalMint,
              symbol: m?.symbol ?? jupMeta?.symbol ?? canonicalMint.slice(0, 4),
              name: m?.name ?? jupMeta?.name ?? canonicalMint,
              imageUrl: m?.imageUrl ?? jupMeta?.iconUrl ?? null,
              priceUsd,
              priceChange24h,
              liquidityUsd: assessment.effectiveLiquidityUsd,
              volume24hUsd: m?.volume24hUsd ?? 0,
              fdvUsd: m?.fdvUsd ?? jupMeta?.jupMcapUsd ?? 0,
              riskScore: assessment.riskScore,
              healthScore: assessment.healthScore,
              riskLevel: assessment.riskLevel,
            };
          })
          .filter((t): t is NonNullable<typeof t> => t !== null);
        return jsonResponse(
          {
            tokens,
            attribution: ATTRIBUTION,
          },
          200,
          30
        );
      }

      if (path === "/api/v1/earn/lst" && request.method === "GET") {
        const lst = await fetchSolanaLstEarnOptions();
        return jsonResponse(lst, 200, 120);
      }

      if (path === "/api/v1/security/inspect-link" && (request.method === "POST" || request.method === "GET")) {
        let targetUrl = "";
        let walletPubkey: string | null = null;
        if (request.method === "POST") {
          const body = (await request.json().catch(() => null)) as {
            url?: string;
            walletAddress?: string;
          } | null;
          targetUrl = (body?.url ?? "").trim();
          walletPubkey = body?.walletAddress?.trim() || null;
        } else {
          targetUrl = (url.searchParams.get("url") ?? "").trim();
          walletPubkey = url.searchParams.get("walletAddress")?.trim() || null;
        }
        if (targetUrl.length < 4 || targetUrl.length > 2048) {
          return jsonResponse({ error: "Provide a valid URL or Solana Blink to inspect" }, 400);
        }
        const report = await inspectSolanaLinkAndBlink(targetUrl, walletPubkey);
        return jsonResponse(report, 200, 0);
      }

      if (path === "/api/v1/news") {
        const rawScope = (url.searchParams.get("scope") ?? "solana").toLowerCase();
        const scope: "solana" | "all" = rawScope === "all" ? "all" : "solana";
        const coinId = url.searchParams.get("coinId")?.trim() || null;
        const page = Number(url.searchParams.get("page") ?? 1) || 1;
        const perPage = Number(url.searchParams.get("perPage") ?? 15) || 15;
        const news = await fetchCryptoNews({ scope, coinId, page, perPage });
        return jsonResponse(news, 200, 45);
      }

      const tokenClusterMatch = path.match(/^\/api\/v1\/token\/([^/]+)\/cluster-map$/);
      if (tokenClusterMatch) {
        const address = decodeURIComponent(tokenClusterMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana base58 mint address" }, 400);
        }
        const clusterMap = await fetchTokenClusterMap(address);
        return jsonResponse(clusterMap, 200, 90);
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
        try {
          const status = await verifySeekerGenesisToken(address, network);
          return jsonResponse(status, 200, 30);
        } catch (err) {
          return jsonResponse(
            {
              error: "Solana RPC unavailable for SGT verification",
              detail: err instanceof Error ? err.message : String(err),
            },
            503,
            0
          );
        }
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

      const pnlMatch = path.match(/^\/api\/v1\/wallet\/([^/]+)\/pnl$/);
      if (pnlMatch) {
        const address = decodeURIComponent(pnlMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana wallet address" }, 400);
        }
        const network = url.searchParams.get("network") === "devnet" ? "devnet" : "mainnet";
        const pnl = await fetchWalletPnl(address, network);
        return jsonResponse(pnl, 200, 45);
      }

      const flowMapMatch = path.match(/^\/api\/v1\/wallet\/([^/]+)\/flow-map$/);
      if (flowMapMatch) {
        const address = decodeURIComponent(flowMapMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana wallet address" }, 400);
        }
        const network = url.searchParams.get("network") === "devnet" ? "devnet" : "mainnet";
        const rawDepth = Number(url.searchParams.get("depth") ?? 2);
        const depth = rawDepth === 1 ? 1 : 2;
        const flowMap = await fetchWalletFlowMap(address, network, depth);
        return jsonResponse(flowMap, 200, 60);
      }

      const historyMatch = path.match(/^\/api\/v1\/wallet\/([^/]+)\/history$/);
      if (historyMatch) {
        const address = decodeURIComponent(historyMatch[1]);
        if (!BASE58_ADDR.test(address)) {
          return jsonResponse({ error: "Invalid Solana wallet address" }, 400);
        }
        const network = url.searchParams.get("network") === "devnet" ? "devnet" : "mainnet";
        const limit = Number(url.searchParams.get("limit") ?? 12) || 12;
        const before = url.searchParams.get("before")?.trim() || null;
        const history = await fetchWalletHistory(address, network, limit, before);
        return jsonResponse(history, 200, 12);
      }

      if (path === "/api/v1/limit/orders" && request.method === "GET") {
        const user = (url.searchParams.get("user") ?? "").trim();
        const rawStatus = (url.searchParams.get("status") ?? "active").trim().toLowerCase();
        const orderStatus: "active" | "history" = rawStatus === "history" ? "history" : "active";
        try {
          const data = await fetchJupiterLimitOrders(user, orderStatus);
          return jsonResponse(data, 200, 5);
        } catch (err) {
          if (err instanceof LimitOrderValidationError) {
            return jsonResponse({ error: err.message }, err.statusCode);
          }
          throw err;
        }
      }

      if (path === "/api/v1/limit/create" && request.method === "POST") {
        const body = (await request.json().catch(() => null)) as Record<string, any> | null;
        if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
        try {
          const built = await createJupiterLimitOrder({
            inputMint: body.inputMint,
            outputMint: body.outputMint,
            maker: body.maker,
            makingAmount: body.makingAmount,
            takingAmount: body.takingAmount,
            expiredAt: body.expiredAt ?? null,
          });
          return jsonResponse(built, 200, 0);
        } catch (err) {
          if (err instanceof LimitOrderValidationError) {
            return jsonResponse({ error: err.message }, err.statusCode);
          }
          throw err;
        }
      }

      if (path === "/api/v1/limit/cancel" && request.method === "POST") {
        const body = (await request.json().catch(() => null)) as Record<string, any> | null;
        if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
        try {
          const built = await cancelJupiterLimitOrder({
            maker: body.maker,
            order: body.order,
          });
          return jsonResponse(built, 200, 0);
        } catch (err) {
          if (err instanceof LimitOrderValidationError) {
            return jsonResponse({ error: err.message }, err.statusCode);
          }
          throw err;
        }
      }

      if (path === "/api/v1/limit/execute" && request.method === "POST") {
        const body = (await request.json().catch(() => null)) as Record<string, any> | null;
        if (!body) return jsonResponse({ error: "Invalid JSON body" }, 400);
        try {
          const result = await executeJupiterLimitOrderTx({
            signedTransaction: body.signedTransaction,
            requestId: body.requestId,
          });
          return jsonResponse(result, 200, 0);
        } catch (err) {
          if (err instanceof LimitOrderValidationError) {
            return jsonResponse({ error: err.message }, err.statusCode);
          }
          throw err;
        }
      }

      if (path === "/api/v1/rpc" && request.method === "POST") {
        const network = url.searchParams.get("network") === "devnet" ? "devnet" : "mainnet";
        const body = await request.json().catch(() => null);
        if (body == null) {
          return jsonResponse({ error: "Invalid JSON-RPC request body" }, 400);
        }
        const relayed = await relaySolanaJsonRpc(network, body);
        return new Response(relayed.body, {
          status: relayed.status,
          headers: {
            "Content-Type": "application/json; charset=utf-8",
            "Cache-Control": "no-store",
            ...CORS_HEADERS,
          },
        });
      }

      if (path === "/api/v1/wallets/watch-feed" && request.method === "POST") {
        const body = (await request.json().catch(() => null)) as {
          wallets?: WatchedWalletQuery[];
          network?: string;
          limitPerWallet?: number;
        } | null;
        if (!body || !Array.isArray(body.wallets)) {
          return jsonResponse({ error: "Provide a wallets array in POST body" }, 400);
        }
        const network = body.network === "devnet" ? "devnet" : "mainnet";
        const feed = await fetchWalletWatchFeed({
          wallets: body.wallets,
          network,
          limitPerWallet: body.limitPerWallet,
        });
        return jsonResponse(feed, 200, 0);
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
