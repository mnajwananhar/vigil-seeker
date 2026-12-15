import "dotenv/config";
import cors from "cors";
import express from "express";
import { fetchTokenClusterMap, fetchWalletFlowMap } from "./bubbleGraph.js";
import {
  fetchMarketOverview,
  fetchMultiFiatFx,
  fetchMultiTokenMetrics,
  fetchNewSolanaPools,
  fetchSolanaRadar,
  fetchTokenAudit,
  fetchTokenizedStocks,
  searchSolanaPools,
} from "./coingecko.js";
import {
  buildDevnetSwapTx,
  fetchDevnetSwapQuote,
  requestDevnetSolFaucet,
} from "./devnetDex.js";
import { buildJupiterSwapTx, fetchJupiterQuote } from "./jupiter.js";
import {
  LimitOrderValidationError,
  cancelJupiterLimitOrder,
  createJupiterLimitOrder,
  executeJupiterLimitOrderTx,
  fetchJupiterLimitOrders,
} from "./jupiterTrigger.js";
import { assessPoolRisk } from "./riskEngine.js";
import { resolveSkrForward, resolveSkrReverse } from "./skrDomains.js";
import {
  SGT_GROUP_ADDRESS,
  relaySolanaJsonRpc,
  scanWalletPortfolioXray,
  verifySeekerGenesisToken,
} from "./solanaRpc.js";
import type { WatchedWalletQuery } from "./types.js";
import { fetchWalletWatchFeed } from "./walletWatch.js";

const app = express();
app.use(cors());
app.use(express.json());

const PORT = Number(process.env.PORT ?? 3001);
const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

app.get("/api/v1/health", (_req, res) => {
  res.json({
    ok: true,
    service: "vigil-coingecko-proxy",
    version: "3.0.0",
    tier: process.env.COINGECKO_API_KEY
      ? (process.env.COINGECKO_TIER ?? "demo").toLowerCase()
      : "public",
    sgtGroupAddress: SGT_GROUP_ADDRESS,
    attribution: ATTRIBUTION,
    timestamp: new Date().toISOString(),
  });
});

app.get("/api/v1/widget", async (_req, res) => {
  try {
    const radar = await fetchSolanaRadar();
    const highRiskPools = radar.pools.filter(
      (p) => p.riskLevel === "HIGH" || p.riskLevel === "CRITICAL"
    );
    const riskiest = radar.pools.slice().sort((a, b) => b.riskScore - a.riskScore)[0];
    const posture =
      highRiskPools.length >= 6 ? "HIGH RISK" : highRiskPools.length >= 2 ? "ELEVATED" : "CALM";
    res.json({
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
    });
  } catch (err) {
    res.status(502).json({
      error: "Failed to build widget telemetry",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/market", async (_req, res) => {
  try {
    const result = await fetchMarketOverview();
    res.json({ ...result.data, cached: result.cached });
  } catch (err) {
    res.status(502).json({
      error: "Failed to fetch CoinGecko market overview",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/radar", async (_req, res) => {
  try {
    const radar = await fetchSolanaRadar();
    res.json(radar);
  } catch (err) {
    res.status(502).json({
      error: "Failed to fetch Solana DEX radar",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/feed", async (req, res) => {
  const tab = String(req.query.tab ?? "trending").toLowerCase();
  try {
    if (tab === "new") {
      const pools = await fetchNewSolanaPools();
      res.json({ tab: "new", pools, stocks: [], fetchedAt: new Date().toISOString(), attribution: ATTRIBUTION });
      return;
    }
    if (tab === "stocks") {
      const stocks = await fetchTokenizedStocks();
      res.json({ tab: "stocks", pools: [], stocks, fetchedAt: new Date().toISOString(), attribution: "Data by CoinGecko" });
      return;
    }
    const radar = await fetchSolanaRadar();
    res.json({ tab: "trending", pools: radar.pools, stocks: [], fetchedAt: radar.fetchedAt, attribution: ATTRIBUTION });
  } catch (err) {
    res.status(502).json({
      error: "Failed to fetch feed",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get(["/api/v1/swap/quote", "/api/v1/devnet/swap/quote"], async (req, res) => {
  const inputMint = String(req.query.inputMint ?? "So11111111111111111111111111111111111111112").trim();
  const outputMint = String(req.query.outputMint ?? "").trim();
  const amount = String(req.query.amount ?? "100000000").trim();
  const slippageBps = Math.min(1500, Math.max(10, Number(req.query.slippageBps ?? 50)));
  const isDevnet =
    req.path === "/api/v1/devnet/swap/quote" ||
    String(req.query.cluster ?? "").toLowerCase() === "devnet";
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(inputMint) || !/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(outputMint)) {
    res.status(400).json({ error: "Invalid mint address" });
    return;
  }
  try {
    const quote = isDevnet
      ? await fetchDevnetSwapQuote({ inputMint, outputMint, amountRaw: amount, slippageBps })
      : await fetchJupiterQuote({ inputMint, outputMint, amountLamports: amount, slippageBps });
    res.json(quote);
  } catch (err) {
    res.status(502).json({ error: "Failed to fetch swap quote", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.post(["/api/v1/swap/build", "/api/v1/devnet/swap/build"], async (req, res) => {
  const quoteResponse = req.body?.quoteResponse as Record<string, unknown> | undefined;
  const userPublicKey = String(req.body?.userPublicKey ?? "").trim();
  const clientDevnetState = req.body?.clientDevnetState;
  const isDevnet =
    req.path === "/api/v1/devnet/swap/build" ||
    req.body?.cluster === "devnet" ||
    quoteResponse?.cluster === "devnet";
  if (!quoteResponse || !/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(userPublicKey)) {
    res.status(400).json({ error: "Missing quoteResponse or valid userPublicKey" });
    return;
  }
  try {
    const built = isDevnet
      ? await buildDevnetSwapTx({ quoteResponse, userPublicKey, clientDevnetState })
      : await buildJupiterSwapTx({ quoteResponse, userPublicKey });
    res.json(built);
  } catch (err) {
    res.status(502).json({ error: "Failed to build swap tx", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.post("/api/v1/devnet/faucet", async (req, res) => {
  const recipient = String(req.body?.address ?? "").trim();
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(recipient)) {
    res.status(400).json({ error: "Provide a valid Solana wallet address" });
    return;
  }
  try {
    const drip = await requestDevnetSolFaucet(recipient);
    res.json(drip);
  } catch (err) {
    res.status(502).json({ error: "Devnet faucet failed", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.get("/api/v1/fx", async (_req, res) => {
  try {
    const fx = await fetchMultiFiatFx();
    res.json(fx);
  } catch (err) {
    res.status(502).json({
      error: "Failed to fetch CoinGecko FX rates",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/skr/resolve", async (req, res) => {
  const name = String(req.query.name ?? "").trim();
  if (!name) {
    res.status(400).json({ error: "Provide a .skr domain name" });
    return;
  }
  try {
    const resolved = await resolveSkrForward(name);
    res.json(resolved);
  } catch (err) {
    res.status(502).json({
      error: "Failed to resolve .skr domain",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/skr/reverse", async (req, res) => {
  const address = String(req.query.address ?? "").trim();
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana wallet address" });
    return;
  }
  try {
    const reversed = await resolveSkrReverse(address);
    res.json(reversed);
  } catch (err) {
    res.status(502).json({
      error: "Failed to reverse lookup .skr domain",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/tokens/multi", async (req, res) => {
  const rawMints = String(req.query.mints ?? "").trim();
  const mints = rawMints
    .split(",")
    .map((m) => m.trim())
    .filter((m) => /^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(m))
    .slice(0, 30);
  if (mints.length === 0) {
    res.status(400).json({ error: "Provide 1..30 comma-separated Solana mint addresses" });
    return;
  }
  try {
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
    res.json({
      tokens,
      attribution: ATTRIBUTION,
    });
  } catch (err) {
    res.status(502).json({
      error: "Failed to fetch multi-token metrics",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/token/:address", async (req, res) => {
  const address = req.params.address;
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana base58 mint address" });
    return;
  }
  const rawTf = String(req.query.tf ?? "24h").toLowerCase();
  const tf: "1h" | "24h" | "7d" | "30d" =
    rawTf === "1h" ? "1h" : rawTf === "7d" ? "7d" : rawTf === "30d" ? "30d" : "24h";
  try {
    const audit = await fetchTokenAudit(address, tf);
    res.json(audit);
  } catch (err) {
    res.status(502).json({
      error: "Failed to audit Solana token",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/search", async (req, res) => {
  const q = String(req.query.q ?? "").trim();
  if (q.length < 2) {
    res.status(400).json({ error: "Query must be at least 2 characters" });
    return;
  }
  try {
    const pools = await searchSolanaPools(q);
    res.json({
      query: q,
      pools,
      attribution: "On-chain DEX data by GeckoTerminal",
    });
  } catch (err) {
    res.status(502).json({
      error: "Failed to search Solana pools",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/token/:address/cluster-map", async (req, res) => {
  const address = req.params.address;
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana base58 mint address" });
    return;
  }
  try {
    res.json(await fetchTokenClusterMap(address));
  } catch (err) {
    res.status(502).json({
      error: "Failed to build token holder cluster map",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/wallet/:address/flow-map", async (req, res) => {
  const address = req.params.address;
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana wallet address" });
    return;
  }
  const network = req.query.network === "devnet" ? "devnet" : "mainnet";
  const rawDepth = Number(req.query.depth ?? 2);
  const depth = rawDepth === 1 ? 1 : 2;
  try {
    res.json(await fetchWalletFlowMap(address, network, depth));
  } catch (err) {
    res.status(502).json({
      error: "Failed to build wallet flow map",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/wallet/:address/sgt", async (req, res) => {
  const address = req.params.address;
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana wallet address" });
    return;
  }
  const network = req.query.network === "devnet" ? "devnet" : "mainnet";
  try {
    const status = await verifySeekerGenesisToken(address, network);
    res.json(status);
  } catch (err) {
    res.status(503).json({
      error: "Solana RPC unavailable for SGT verification",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/wallet/:address/xray", async (req, res) => {
  const address = req.params.address;
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana wallet address" });
    return;
  }
  const network = req.query.network === "devnet" ? "devnet" : "mainnet";
  try {
    const xray = await scanWalletPortfolioXray(address, network);
    res.json(xray);
  } catch (err) {
    res.status(502).json({
      error: "Failed to scan Solana wallet portfolio",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.get("/api/v1/limit/orders", async (req, res) => {
  const user = String(req.query.user ?? "").trim();
  const status = String(req.query.status ?? "active").toLowerCase() === "history" ? "history" : "active";
  try {
    res.json(await fetchJupiterLimitOrders(user, status));
  } catch (err) {
    if (err instanceof LimitOrderValidationError) {
      res.status(err.statusCode).json({ error: err.message });
      return;
    }
    res.status(502).json({ error: "Failed to load limit orders", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.post("/api/v1/limit/create", async (req, res) => {
  try {
    res.json(await createJupiterLimitOrder(req.body ?? {}));
  } catch (err) {
    if (err instanceof LimitOrderValidationError) {
      res.status(err.statusCode).json({ error: err.message });
      return;
    }
    res.status(502).json({ error: "Failed to create limit order", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.post("/api/v1/limit/cancel", async (req, res) => {
  try {
    res.json(await cancelJupiterLimitOrder(req.body ?? {}));
  } catch (err) {
    if (err instanceof LimitOrderValidationError) {
      res.status(err.statusCode).json({ error: err.message });
      return;
    }
    res.status(502).json({ error: "Failed to cancel limit order", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.post("/api/v1/limit/execute", async (req, res) => {
  try {
    res.json(await executeJupiterLimitOrderTx(req.body ?? {}));
  } catch (err) {
    if (err instanceof LimitOrderValidationError) {
      res.status(err.statusCode).json({ error: err.message });
      return;
    }
    res.status(502).json({ error: "Failed to execute limit order tx", detail: err instanceof Error ? err.message : String(err) });
  }
});

app.post("/api/v1/rpc", async (req, res) => {
  const network = req.query.network === "devnet" ? "devnet" : "mainnet";
  try {
    const relayed = await relaySolanaJsonRpc(network, req.body);
    res.status(relayed.status).type("application/json").send(relayed.body);
  } catch (err) {
    res.status(502).json({
      error: "Failed to relay Solana JSON-RPC",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.post("/api/v1/wallets/watch-feed", async (req, res) => {
  const wallets = req.body?.wallets as WatchedWalletQuery[] | undefined;
  if (!Array.isArray(wallets)) {
    res.status(400).json({ error: "Provide a wallets array in POST body" });
    return;
  }
  const network = req.body?.network === "devnet" ? "devnet" : "mainnet";
  try {
    const feed = await fetchWalletWatchFeed({
      wallets,
      network,
      limitPerWallet: req.body?.limitPerWallet,
    });
    res.json(feed);
  } catch (err) {
    res.status(502).json({
      error: "Failed to load wallet watch feed",
      detail: err instanceof Error ? err.message : String(err),
    });
  }
});

app.listen(PORT, "0.0.0.0", () => {
  console.log(`[VIGIL Proxy v3] Listening on http://0.0.0.0:${PORT}`);
});
