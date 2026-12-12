import "dotenv/config";
import cors from "cors";
import express from "express";
import {
  fetchMarketOverview,
  fetchMultiTokenMetrics,
  fetchSolanaRadar,
  fetchTokenAudit,
  searchSolanaPools,
} from "./coingecko.js";
import { assessPoolRisk } from "./riskEngine.js";
import {
  SGT_GROUP_ADDRESS,
  scanWalletPortfolioXray,
  verifySeekerGenesisToken,
} from "./solanaRpc.js";

const app = express();
app.use(cors());
app.use(express.json());

const PORT = Number(process.env.PORT ?? 3001);

app.get("/api/v1/health", (_req, res) => {
  res.json({
    ok: true,
    service: "vigil-coingecko-proxy",
    version: "2.0.0",
    tier: process.env.COINGECKO_API_KEY
      ? (process.env.COINGECKO_TIER ?? "demo").toLowerCase()
      : "public",
    sgtGroupAddress: SGT_GROUP_ADDRESS,
    attribution: "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal",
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
      attribution: "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal",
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
  const tf: "1h" | "24h" | "7d" = rawTf === "1h" ? "1h" : rawTf === "7d" ? "7d" : "24h";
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
      attribution: "On-chain DEX data provided by GeckoTerminal",
    });
  } catch (err) {
    res.status(502).json({
      error: "Failed to search Solana pools",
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
  const status = await verifySeekerGenesisToken(address, network);
  res.json(status);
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

app.listen(PORT, "0.0.0.0", () => {
  console.log(`[VIGIL Proxy v2] Listening on http://0.0.0.0:${PORT}`);
});
