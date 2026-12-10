import "dotenv/config";
import cors from "cors";
import express from "express";
import {
  fetchMarketOverview,
  fetchSolanaRadar,
  fetchTokenAudit,
  searchSolanaPools,
} from "./coingecko.js";
import { SGT_GROUP_ADDRESS, verifySeekerGenesisToken } from "./solanaRpc.js";

const app = express();
app.use(cors());
app.use(express.json());

const PORT = Number(process.env.PORT ?? 3001);

app.get("/api/v1/health", (_req, res) => {
  res.json({
    ok: true,
    service: "vigil-coingecko-proxy",
    tier: process.env.COINGECKO_API_KEY
      ? (process.env.COINGECKO_TIER ?? "demo").toLowerCase()
      : "public",
    sgtGroupAddress: SGT_GROUP_ADDRESS,
    attribution: "Market data powered by CoinGecko · On-chain DEX data provided by GeckoTerminal",
    timestamp: new Date().toISOString(),
  });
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

app.get("/api/v1/token/:address", async (req, res) => {
  const address = req.params.address;
  if (!/^[1-9A-HJ-NP-Za-km-z]{32,44}$/.test(address)) {
    res.status(400).json({ error: "Invalid Solana base58 mint address" });
    return;
  }
  try {
    const audit = await fetchTokenAudit(address);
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

app.listen(PORT, "0.0.0.0", () => {
  console.log(`[VIGIL Proxy] Listening on http://0.0.0.0:${PORT}`);
});
