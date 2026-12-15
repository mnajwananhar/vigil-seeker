import {
  fetchBatchLivePrices,
  fetchMarketOverview,
  fetchTokenTopHolders,
} from "./coingecko.js";
import { getEnv } from "./runtimeEnv.js";
import { fetchWalletHistory } from "./solanaRpc.js";
import type {
  BubbleEntityType,
  FlowDirectionKind,
  HolderLinkKind,
  RiskLevel,
  TokenClusterEdge,
  TokenClusterMapResponse,
  TokenClusterNode,
  TokenHolderClusterSummary,
  TopWhaleHolder,
  WalletFlowEdge,
  WalletFlowMapResponse,
  WalletFlowNode,
  WalletHistoryItem,
} from "./types.js";

const SYSTEM_PROGRAM_ID = "11111111111111111111111111111111";
const SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
const TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";
const ATA_PROGRAM_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL";
const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";
const BASE58_ADDR = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

export interface KnownEntityInfo {
  label: string;
  entityType: BubbleEntityType;
}

/**
 * Verified public Solana Mainnet CEX hot wallets, DEX programs, bridges, and burn sinks.
 * Critical for anti-false-positive forensics: two wallets both withdrawing from Binance
 * are normal CEX users, NEVER a sybil/bundler insider cluster.
 */
export const KNOWN_SOLANA_ENTITIES: Record<string, KnownEntityInfo> = {
  // CEX Hot Wallets
  "5tzFkiKscXHK5ZXCGbXZxdw7gTjjD1mBwuoFbhUvuAi9": { label: "Binance", entityType: "CEX" },
  "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM": { label: "Binance Cold", entityType: "CEX" },
  "2ojv9BAiHUrvsm9gxDe7fJSzbNZSJcxZvf8dqmWGHG8S": { label: "Binance", entityType: "CEX" },
  "H8sMJSCQxfKiFTCfDR3DUMLPwcRbM61LGFJ8N4dK3WjS": { label: "Coinbase", entityType: "CEX" },
  "2AQdpHJ2JpcEgPiATUXjQxA8QmafFegfQwSLWSprPicm": { label: "Coinbase", entityType: "CEX" },
  "GJRs4FwHtemZ5ZE9x3FNvJ8TMwitKTh21yxdRPqn7npE": { label: "Coinbase", entityType: "CEX" },
  "5VCwKtCXgCJ6kit5FybXjvriW3xELsFDhYrPSqtJNmcD": { label: "OKX", entityType: "CEX" },
  "9un5wqE3q4oCjyrDkwsdD48KteCJitX59Tfhq9b3K6qR": { label: "OKX", entityType: "CEX" },
  "AC5RDfQFmDS1deWZos921JfqscXdByf8BKHs5ACWjtW2": { label: "Bybit", entityType: "CEX" },
  "iGdFcQoyR2MwbXEFQMWojiTaUn8voH7VNcznzTRviQB": { label: "Bybit", entityType: "CEX" },
  "FWznbcNXWQuHTawe9RxvQ2LdCENssh12dsznf4RiouN5": { label: "Kraken", entityType: "CEX" },
  "EUuUbDcafPrmVTD5M6qoJAoyyNbihBhugADAxRMn5he9": { label: "Kraken", entityType: "CEX" },
  "BmFdpraQhkiDQE6SnfG5omcA1VwzqfXrwtNYBwWTymy6": { label: "KuCoin", entityType: "CEX" },
  "u6PJ8DtQuPFnfmwHbGFULQ4u4EgjDiyYKjVEsynXq2w": { label: "Gate.io", entityType: "CEX" },
  "ASTyfSima4LLAdDgoFGkgqoKowG1LZFDr9fAQrg7iaJZ": { label: "MEXC", entityType: "CEX" },
  "G2YxRa6wt1qePMwfJzdXZG62ej4qaTC7YURzuh2Lwd3t": { label: "Phantom Relayer", entityType: "PROGRAM" },
  // DEX / AMM / Launchpads / Infrastructure
  JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4: { label: "Jupiter", entityType: "DEX" },
  JUP4Fb2cqiRUcaTHdrPC8h2gNsA2ETXiPDD33WcGuJB: { label: "Jupiter", entityType: "DEX" },
  "675kPX9MHTjS2zt1qfr1NYHuzeLXfQM9H24wFSUt1Mp8": { label: "Raydium AMM", entityType: "DEX" },
  CAMMCzo5YL8w4VFF8KVHrK22GGUsp5VTaW7grrKgrWqK: { label: "Raydium CLMM", entityType: "DEX" },
  "5Q544fKrFoe6tsEbD7S8EmxGTJYAKtTVhAW5Q5pge4j1": { label: "Raydium Vault", entityType: "LP_POOL" },
  whirLbMiicVdio4qvUfM5KAg6Ct8VwpYzGff3uctyCc: { label: "Orca", entityType: "DEX" },
  LBUZKhRxPF3XUpBCjp4YzTKgLccjZhTSDM9YuVaPwxo: { label: "Meteora DLMM", entityType: "DEX" },
  Eo7WjKq67rjJQSZxS6z3YkapzY3eMj6Xy8X5EQVn5UaB: { label: "Meteora Pools", entityType: "DEX" },
  "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P": { label: "Pump.fun", entityType: "DEX" },
  pAMMBay6oceH9fJKBRHGP5D4bD4sWpmSwMn52FMfXEA: { label: "PumpSwap", entityType: "DEX" },
  wormDTUJ6AWPNvk59vGQbDvGJmqbDTdgWgAqcLBCgUb: { label: "Wormhole", entityType: "BRIDGE" },
  MarBmsSgKXdrN1egZf5sqe1TMai9K1rChYNDJgjq7aD: { label: "Marinade", entityType: "VAULT" },
  Jito4APyf642JPZPx3hGc6WWJ8zPKtRbRs4P815Awbb: { label: "Jito Tip", entityType: "PROGRAM" },
  "1nc1nerator11111111111111111111111111111111": { label: "Burn Sink", entityType: "BURN" },
  "11111111111111111111111111111111": { label: "System Program", entityType: "PROGRAM" },
};

const INFRA_EXCLUSION_SET = new Set<string>([
  SYSTEM_PROGRAM_ID,
  SPL_TOKEN_PROGRAM_ID,
  TOKEN_2022_PROGRAM_ID,
  ATA_PROGRAM_ID,
  "ComputeBudget111111111111111111111111111111",
  "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr",
  "Memo1UhkJRfHyvLMcVucJwxXeuD728EqVDDwQDxFMNo",
  "SysvarRent111111111111111111111111111111111",
  "SysvarC1ock11111111111111111111111111111111",
  "Vote111111111111111111111111111111111111111",
]);

function shortAddr(addr: string): string {
  if (!addr || addr.length <= 10) return addr;
  return `${addr.slice(0, 4)}...${addr.slice(-4)}`;
}

export function classifySolanaEntity(
  address: string,
  hintLabel?: string | null,
  ownerProgram?: string | null,
  executable?: boolean
): KnownEntityInfo {
  const clean = address.trim();
  const known = KNOWN_SOLANA_ENTITIES[clean];
  if (known) return known;

  const rawHint = (hintLabel ?? "").trim();
  const lower = rawHint.toLowerCase();

  if (lower) {
    if (/(burn|incinerator|dead|null address)/.test(lower)) {
      return { label: rawHint, entityType: "BURN" };
    }
    if (/(binance|coinbase|okx|bybit|kraken|kucoin|gate\.io|gateio|mexc|upbit|bitget|htx|huobi|robinhood|crypto\.com|wintermute)/.test(lower)) {
      return { label: rawHint, entityType: "CEX" };
    }
    if (/(pool|amm|lp|liquidity|bonding curve|raydium|orca|meteora|pumpswap|pump\.fun|clmm|dlmm)/.test(lower)) {
      return { label: rawHint, entityType: "LP_POOL" };
    }
    if (/(vault|lock|locker|streamflow|vesting|escrow|treasury|authority|staking|stake|dao|multisig)/.test(lower)) {
      return { label: rawHint, entityType: "VAULT" };
    }
    if (/(bridge|wormhole|debridge|mayan|portal|allbridge)/.test(lower)) {
      return { label: rawHint, entityType: "BRIDGE" };
    }
    if (/(jupiter|swap|router|aggregator|program)/.test(lower)) {
      return { label: rawHint, entityType: "DEX" };
    }
  }

  if (executable) {
    return { label: rawHint || shortAddr(clean), entityType: "PROGRAM" };
  }
  if (
    ownerProgram &&
    ownerProgram !== SYSTEM_PROGRAM_ID &&
    ownerProgram !== SPL_TOKEN_PROGRAM_ID &&
    ownerProgram !== TOKEN_2022_PROGRAM_ID
  ) {
    const progEntity = KNOWN_SOLANA_ENTITIES[ownerProgram];
    if (progEntity && (progEntity.entityType === "DEX" || progEntity.entityType === "LP_POOL")) {
      return { label: rawHint || `${progEntity.label} Pool`, entityType: "LP_POOL" };
    }
    return { label: rawHint || "Protocol Vault", entityType: "VAULT" };
  }

  return { label: rawHint || shortAddr(clean), entityType: "WALLET" };
}

export function isNonSybilEntity(entityType: BubbleEntityType): boolean {
  return (
    entityType === "CEX" ||
    entityType === "DEX" ||
    entityType === "LP_POOL" ||
    entityType === "VAULT" ||
    entityType === "BRIDGE" ||
    entityType === "BURN" ||
    entityType === "PROGRAM"
  );
}

// Bounded in-memory caches with in-flight coalescing
const MAX_GRAPH_CACHE = 160;
const graphCache = new Map<string, { expiresAt: number; value: unknown }>();
const graphInFlight = new Map<string, Promise<unknown>>();

async function withGraphCache<T>(key: string, ttlMs: number, loader: () => Promise<T>): Promise<T> {
  const now = Date.now();
  const hit = graphCache.get(key);
  if (hit && hit.expiresAt > now) {
    graphCache.delete(key);
    graphCache.set(key, hit);
    return hit.value as T;
  }
  const pending = graphInFlight.get(key);
  if (pending) return (await pending) as T;

  const p = (async () => {
    const val = await loader();
    if (graphCache.has(key)) graphCache.delete(key);
    graphCache.set(key, { expiresAt: Date.now() + ttlMs, value: val });
    while (graphCache.size > MAX_GRAPH_CACHE) {
      const oldest = graphCache.keys().next().value;
      if (oldest === undefined) break;
      graphCache.delete(oldest);
    }
    return val;
  })();
  graphInFlight.set(key, p);
  try {
    return await p;
  } finally {
    graphInFlight.delete(key);
  }
}

function getRpcUrls(network: "mainnet" | "devnet"): string[] {
  if (network === "devnet") {
    const custom = getEnv("SOLANA_RPC_URL")?.trim();
    const list: string[] = [];
    if (custom && !custom.includes("api.devnet.solana.com")) list.push(custom);
    list.push("https://rpc.magicblock.app/devnet");
    list.push("https://devnet.rpcpool.com");
    list.push("https://solana-devnet.api.onfinality.io/public");
    return Array.from(new Set(list));
  }
  const custom = getEnv("SOLANA_MAINNET_RPC_URL")?.trim();
  const list: string[] = [];
  if (custom && !custom.includes("api.mainnet-beta.solana.com")) list.push(custom);
  list.push("https://solana-rpc.publicnode.com");
  list.push("https://api.zan.top/solana-mainnet");
  list.push("https://api.mainnet-beta.solana.com");
  return Array.from(new Set(list));
}

async function rpcSingle<T>(
  rpcUrls: string[],
  method: string,
  params: unknown[],
  timeoutMs = 5_500
): Promise<T | null> {
  for (const url of rpcUrls) {
    try {
      const res = await fetch(url, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.2",
        },
        body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
        signal: AbortSignal.timeout(timeoutMs),
      });
      if (!res.ok) continue;
      const body = (await res.json()) as { result?: T; error?: unknown };
      if (!body.error && body.result !== undefined) return body.result;
    } catch {
      // Try next RPC
    }
  }
  return null;
}

async function rpcBatchChunk(
  rpcUrls: string[],
  calls: Array<{ id: number; method: string; params: unknown[] }>,
  timeoutMs = 5_500
): Promise<Map<number, any>> {
  const out = new Map<number, any>();
  if (calls.length === 0) return out;
  let remaining = calls;
  for (const url of rpcUrls) {
    if (remaining.length === 0) break;
    const payload = remaining.map((c) => ({
      jsonrpc: "2.0",
      id: c.id,
      method: c.method,
      params: c.params,
    }));
    try {
      const res = await fetch(url, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.2",
        },
        body: JSON.stringify(payload),
        signal: AbortSignal.timeout(timeoutMs),
      });
      if (!res.ok) continue;
      const body = (await res.json()) as Array<{ id?: number; result?: any }>;
      if (!Array.isArray(body)) continue;
      for (const row of body) {
        if (typeof row?.id === "number" && row.result !== undefined && row.result !== null) {
          out.set(row.id, row.result);
        }
      }
      remaining = remaining.filter((c) => !out.has(c.id));
    } catch {
      // Try next RPC
    }
  }
  return out;
}

/**
 * Bounded-concurrency parallel single JSON-RPC calls — critical for `getTransaction`
 * because public RPC nodes (e.g. PublicNode) return HTTP 400 on batched `getTransaction`
 * arrays while serving parallel single requests in ~250ms.
 */
async function rpcParallelSingles(
  rpcUrls: string[],
  calls: Array<{ method: string; params: unknown[] }>,
  timeoutMs = 4_500,
  concurrency = 4,
  maxFallbackRetries = 8
): Promise<Map<number, any>> {
  const out = new Map<number, any>();
  if (calls.length === 0 || rpcUrls.length === 0) return out;
  // Stripe calls across primary non-foundation RPCs (PublicNode + ZAN) to stay under per-host RPS limits
  const stripePool = rpcUrls.filter((u) => !u.includes("api.mainnet-beta.solana.com"));
  const activePool = stripePool.length > 0 ? stripePool : rpcUrls;
  let fallbackUsed = 0;
  let cursor = 0;
  const workerCount = Math.min(concurrency, calls.length);
  await Promise.all(
    Array.from({ length: workerCount }, async () => {
      while (cursor < calls.length) {
        const idx = cursor++;
        const c = calls[idx];
        const primaryUrl = activePool[idx % activePool.length];
        let res = await rpcSingle<any>([primaryUrl], c.method, c.params, timeoutMs);
        if ((res === undefined || res === null) && rpcUrls.length > 1 && fallbackUsed < maxFallbackRetries) {
          fallbackUsed++;
          const altUrl = activePool.length > 1
            ? activePool[(idx + 1) % activePool.length]
            : rpcUrls.find((u) => u !== primaryUrl) ?? primaryUrl;
          res = await rpcSingle<any>([altUrl], c.method, c.params, timeoutMs);
        }
        if (res !== undefined && res !== null) {
          out.set(idx, res);
        }
      }
    })
  );
  return out;
}

/**
 * Smart RPC executor:
 * Public Mainnet RPCs (PublicNode / Solana Foundation) return HTTP 403 Forbidden to JSON-RPC
 * array batches sent from Cloudflare Worker IPs, while serving single JSON-RPC POSTs at 200 OK.
 * Always use bounded-concurrency parallel single calls with a strict fallback retry budget so
 * Cloudflare Workers never hit 403 batch blocks or the 50-subrequest per-invocation cap.
 */
async function rpcBatch(
  rpcUrls: string[],
  calls: Array<{ method: string; params: unknown[] }>,
  timeoutMs = 5_000,
  chunkSize = 5,
  maxFallbackRetries = 3
): Promise<Map<number, any>> {
  if (calls.length === 0) return new Map();
  return rpcParallelSingles(rpcUrls, calls, timeoutMs, chunkSize, maxFallbackRetries);
}

export interface TxDirectionalFlow {
  counterparty: string;
  direction: "IN" | "OUT";
  solAmount: number;
}

/**
 * Extracts SOL/SPL transfer counterparties, directional flows, and primary SOL funder from a jsonParsed Solana transaction.
 */
export function extractTxParticipants(
  tx: any,
  subjectWallet: string
): {
  funder: string | null;
  solInFrom: string | null;
  solInAmount: number;
  directCounterparties: string[];
  directionalFlows: TxDirectionalFlow[];
  blockTimeMs: number;
} {
  const meta = tx?.meta;
  const message = tx?.transaction?.message;
  const blockTimeMs = typeof tx?.blockTime === "number" ? tx.blockTime * 1000 : 0;
  if (!meta || meta.err || !message) {
    return { funder: null, solInFrom: null, solInAmount: 0, directCounterparties: [], directionalFlows: [], blockTimeMs };
  }

  const rawKeys: any[] = Array.isArray(message.accountKeys) ? message.accountKeys : [];
  const loadedW: string[] = Array.isArray(meta.loadedAddresses?.writable)
    ? meta.loadedAddresses.writable
    : [];
  const loadedR: string[] = Array.isArray(meta.loadedAddresses?.readonly)
    ? meta.loadedAddresses.readonly
    : [];
  const pubkeys: string[] = [
    ...rawKeys.map((k) => (typeof k === "string" ? k : String(k?.pubkey ?? ""))),
    ...loadedW.map(String),
    ...loadedR.map(String),
  ];

  const directSet = new Set<string>();
  const flowAgg = new Map<string, { direction: "IN" | "OUT"; solAmount: number }>();
  let solInFrom: string | null = null;
  let solInAmount = 0;

  const recordFlow = (cp: string, dir: "IN" | "OUT", sol: number) => {
    if (!cp || cp === subjectWallet || INFRA_EXCLUSION_SET.has(cp) || !BASE58_ADDR.test(cp)) return;
    const key = `${dir}:${cp}`;
    const prev = flowAgg.get(key);
    if (prev) {
      prev.solAmount += sol;
    } else {
      flowAgg.set(key, { direction: dir, solAmount: sol });
    }
  };

  const inspectIx = (ix: any) => {
    const parsed = ix?.parsed;
    if (!parsed || typeof parsed !== "object") return;
    const type = String(parsed.type ?? "");
    const info = parsed.info ?? {};
    if (type === "transfer" && ix?.program === "system") {
      const src = typeof info.source === "string" ? info.source : null;
      const dst = typeof info.destination === "string" ? info.destination : null;
      const lamports = Number(info.lamports ?? 0);
      const sol = Number.isFinite(lamports) ? lamports / 1_000_000_000 : 0;
      if (dst === subjectWallet && src && src !== subjectWallet && BASE58_ADDR.test(src)) {
        directSet.add(src);
        recordFlow(src, "IN", sol);
        if (sol > solInAmount) {
          solInAmount = sol;
          solInFrom = src;
        }
      } else if (src === subjectWallet && dst && dst !== subjectWallet && BASE58_ADDR.test(dst)) {
        directSet.add(dst);
        recordFlow(dst, "OUT", sol);
      }
    } else if (type === "createAccount" && ix?.program === "system") {
      const src = typeof info.source === "string" ? info.source : null;
      const dst = typeof info.newAccount === "string" ? info.newAccount : null;
      const lamports = Number(info.lamports ?? 0);
      const sol = Number.isFinite(lamports) ? lamports / 1_000_000_000 : 0;
      if (dst === subjectWallet && src && src !== subjectWallet && BASE58_ADDR.test(src)) {
        directSet.add(src);
        recordFlow(src, "IN", sol);
        if (sol > solInAmount) {
          solInAmount = sol;
          solInFrom = src;
        }
      }
    } else if (type === "transfer" || type === "transferChecked") {
      const auth = typeof info.authority === "string" ? info.authority : null;
      const src = typeof info.source === "string" ? info.source : null;
      const dst = typeof info.destination === "string" ? info.destination : null;
      if (auth && auth !== subjectWallet && BASE58_ADDR.test(auth) && !INFRA_EXCLUSION_SET.has(auth)) {
        directSet.add(auth);
      }
      if (src && src !== subjectWallet && BASE58_ADDR.test(src) && !INFRA_EXCLUSION_SET.has(src)) {
        directSet.add(src);
      }
      if (dst && dst !== subjectWallet && BASE58_ADDR.test(dst) && !INFRA_EXCLUSION_SET.has(dst)) {
        directSet.add(dst);
      }
    }
  };

  for (const ix of Array.isArray(message.instructions) ? message.instructions : []) {
    inspectIx(ix);
  }
  for (const inner of Array.isArray(meta.innerInstructions) ? meta.innerInstructions : []) {
    for (const ix of Array.isArray(inner?.instructions) ? inner.instructions : []) {
      inspectIx(ix);
    }
  }

  // Also detect SPL token transfers by comparing preTokenBalances vs postTokenBalances per owner+mint
  const preTok: any[] = Array.isArray(meta.preTokenBalances) ? meta.preTokenBalances : [];
  const postTok: any[] = Array.isArray(meta.postTokenBalances) ? meta.postTokenBalances : [];
  const tokenDiffs = new Map<string, Map<string, number>>(); // mint -> (owner -> delta)
  const addTok = (rows: any[], sign: number) => {
    for (const row of rows) {
      const mint = typeof row?.mint === "string" ? row.mint : "";
      const owner = typeof row?.owner === "string" ? row.owner : "";
      const amt = Number(row?.uiTokenAmount?.uiAmount ?? 0);
      if (!mint || !owner || !Number.isFinite(amt)) continue;
      let byOwner = tokenDiffs.get(mint);
      if (!byOwner) {
        byOwner = new Map();
        tokenDiffs.set(mint, byOwner);
      }
      byOwner.set(owner, (byOwner.get(owner) ?? 0) + sign * amt);
    }
  };
  addTok(preTok, -1);
  addTok(postTok, 1);
  for (const byOwner of tokenDiffs.values()) {
    const subjDelta = byOwner.get(subjectWallet) ?? 0;
    if (Math.abs(subjDelta) <= 1e-9) continue;
    for (const [otherOwner, otherDelta] of byOwner.entries()) {
      if (otherOwner === subjectWallet || INFRA_EXCLUSION_SET.has(otherOwner) || !BASE58_ADDR.test(otherOwner)) continue;
      if (subjDelta > 0 && otherDelta < -1e-9) {
        directSet.add(otherOwner);
        // Record non-dust SPL inflow with synthetic 0.01 SOL weight if SOL delta wasn't already recorded
        if (!flowAgg.has(`IN:${otherOwner}`)) recordFlow(otherOwner, "IN", 0.02);
      } else if (subjDelta < 0 && otherDelta > 1e-9) {
        directSet.add(otherOwner);
        if (!flowAgg.has(`OUT:${otherOwner}`)) recordFlow(otherOwner, "OUT", 0.02);
      }
    }
  }

  // Also inspect native SOL pre/post balance deltas to catch CPI/relayer/wallet transfers missed by top-level system ix
  if (Array.isArray(meta.preBalances) && Array.isArray(meta.postBalances)) {
    const subjIdx = pubkeys.indexOf(subjectWallet);
    if (subjIdx >= 0) {
      const subjSolDelta = (Number(meta.postBalances[subjIdx] ?? 0) - Number(meta.preBalances[subjIdx] ?? 0)) / 1_000_000_000;
      if (Math.abs(subjSolDelta) >= 0.001) {
        for (let i = 0; i < pubkeys.length && i < meta.preBalances.length && i < meta.postBalances.length; i++) {
          if (i === subjIdx) continue;
          const pk = pubkeys[i];
          if (!pk || pk === subjectWallet || INFRA_EXCLUSION_SET.has(pk) || !BASE58_ADDR.test(pk)) continue;
          const otherDelta = (Number(meta.postBalances[i] ?? 0) - Number(meta.preBalances[i] ?? 0)) / 1_000_000_000;
          if (subjSolDelta > 0.001 && otherDelta < -0.001) {
            const amt = Math.min(subjSolDelta, Math.abs(otherDelta));
            directSet.add(pk);
            if (!flowAgg.has(`IN:${pk}`)) recordFlow(pk, "IN", amt);
            if (amt > solInAmount) {
              solInAmount = amt;
              solInFrom = pk;
            }
          } else if (subjSolDelta < -0.001 && otherDelta > 0.001) {
            const amt = Math.min(Math.abs(subjSolDelta), otherDelta);
            directSet.add(pk);
            if (!flowAgg.has(`OUT:${pk}`)) recordFlow(pk, "OUT", amt);
          }
        }
      }
    }
  }

  // Also check fee payer (index 0) if wallet received net SOL and wasn't fee payer
  const feePayer = pubkeys[0] && BASE58_ADDR.test(pubkeys[0]) ? pubkeys[0] : null;
  let funder: string | null = solInFrom;
  if (!funder && feePayer && feePayer !== subjectWallet && !INFRA_EXCLUSION_SET.has(feePayer)) {
    const idx = pubkeys.indexOf(subjectWallet);
    if (
      idx >= 0 &&
      Array.isArray(meta.preBalances) &&
      Array.isArray(meta.postBalances) &&
      Number(meta.postBalances[idx] ?? 0) > Number(meta.preBalances[idx] ?? 0) + 500_000
    ) {
      funder = feePayer;
      solInAmount = (Number(meta.postBalances[idx]) - Number(meta.preBalances[idx])) / 1_000_000_000;
      directSet.add(feePayer);
      recordFlow(feePayer, "IN", solInAmount);
    }
  }

  const directionalFlows: TxDirectionalFlow[] = Array.from(flowAgg.entries()).map(([k, v]) => ({
    counterparty: k.slice(k.indexOf(":") + 1),
    direction: v.direction,
    solAmount: v.solAmount,
  }));

  return {
    funder,
    solInFrom,
    solInAmount,
    directCounterparties: Array.from(directSet),
    directionalFlows,
    blockTimeMs,
  };
}

/**
 * Pure, deterministic Wallet Source & Flow Graph builder (tested directly in unit tests).
 * Filters dust-poisoning spam, detects circular loops, identifies primary funding origin,
 * and balances top sources + top destinations for crisp mobile rendering.
 */
export function buildWalletFlowGraphFromHistory(params: {
  address: string;
  network: "mainnet" | "devnet";
  items: WalletHistoryItem[];
  solPriceUsd: number;
  genesisFunder?: { address: string; solAmount: number; signature: string; blockTimeMs: number } | null;
}): WalletFlowMapResponse {
  const { address, network, items, solPriceUsd, genesisFunder } = params;
  const cleanTarget = address.trim();

  interface Bucket {
    id: string;
    address: string;
    label: string;
    entityType: BubbleEntityType;
    inflowUsd: number;
    outflowUsd: number;
    inflowSol: number;
    outflowSol: number;
    txCount: number;
    lastTxMs: number;
    sampleSignature: string | null;
    primarySymbol: string;
    isPrimaryFunder: boolean;
    canTrace: boolean;
  }

  const buckets = new Map<string, Bucket>();
  let totalInflowUsd = 0;
  let totalOutflowUsd = 0;
  let filteredDustCount = 0;

  const ensureBucket = (
    key: string,
    addr: string,
    hintLabel: string | null,
    isProtocolVenue: boolean
  ): Bucket => {
    const existing = buckets.get(key);
    if (existing) return existing;
    const entity = isProtocolVenue
      ? { label: hintLabel || shortAddr(addr), entityType: "DEX" as BubbleEntityType }
      : classifySolanaEntity(addr, hintLabel);
    const created: Bucket = {
      id: key,
      address: addr,
      label: entity.label,
      entityType: entity.entityType,
      inflowUsd: 0,
      outflowUsd: 0,
      inflowSol: 0,
      outflowSol: 0,
      txCount: 0,
      lastTxMs: 0,
      sampleSignature: null,
      primarySymbol: "SOL",
      isPrimaryFunder: false,
      canTrace: BASE58_ADDR.test(addr) && !isProtocolVenue && entity.entityType !== "PROGRAM" && entity.entityType !== "BURN",
    };
    buckets.set(key, created);
    return created;
  };

  for (const item of items) {
    if (item.kind === "FAILED" || item.status === "Failed" || item.kind === "CONTRACT") {
      continue;
    }
    const amt = Math.abs(item.primaryDelta);
    const isSol = item.primaryMint === NATIVE_SOL_MINT || item.primarySymbol === "SOL";
    const usdVal =
      item.primaryUsdValue && item.primaryUsdValue > 0
        ? item.primaryUsdValue
        : isSol && solPriceUsd > 0
          ? amt * solPriceUsd
          : 0;

    if (item.kind === "RECEIVE") {
      // Filter incoming address-poisoning dust spam (< 0.0005 SOL and < $0.50)
      if (usdVal < 0.5 && (!isSol || amt < 0.0005)) {
        filteredDustCount++;
        continue;
      }
      const cp = item.counterparty?.trim();
      if (!cp || cp === cleanTarget || INFRA_EXCLUSION_SET.has(cp)) continue;
      const b = ensureBucket(cp, cp, null, false);
      b.inflowUsd += usdVal;
      if (isSol) b.inflowSol += amt;
      b.txCount += 1;
      if (item.blockTimeMs >= b.lastTxMs) {
        b.lastTxMs = item.blockTimeMs;
        b.sampleSignature = item.signature;
        b.primarySymbol = item.primarySymbol || "SOL";
      }
      totalInflowUsd += usdVal;
    } else if (item.kind === "SEND") {
      const cp = item.counterparty?.trim();
      if (!cp || cp === cleanTarget || INFRA_EXCLUSION_SET.has(cp)) continue;
      const b = ensureBucket(cp, cp, null, false);
      b.outflowUsd += usdVal;
      if (isSol) b.outflowSol += amt;
      b.txCount += 1;
      if (item.blockTimeMs >= b.lastTxMs) {
        b.lastTxMs = item.blockTimeMs;
        b.sampleSignature = item.signature;
        b.primarySymbol = item.primarySymbol || "SOL";
      }
      totalOutflowUsd += usdVal;
    } else if (item.kind === "SWAP") {
      const proto = (item.protocol?.trim() || "Solana DEX").replace(/\s+/g, " ");
      const key = `dex:${proto.toLowerCase()}`;
      const b = ensureBucket(key, proto, proto, true);
      // Swaps are bidirectional venue volume (spent + received)
      b.inflowUsd += usdVal * 0.5;
      b.outflowUsd += usdVal * 0.5;
      if (isSol) b.inflowSol += amt;
      b.txCount += 1;
      if (item.blockTimeMs >= b.lastTxMs) {
        b.lastTxMs = item.blockTimeMs;
        b.sampleSignature = item.signature;
        b.primarySymbol = item.primarySymbol || "SOL";
      }
    }
  }

  // Merge earliest/genesis funding source if discovered outside the recent history window
  if (
    genesisFunder &&
    BASE58_ADDR.test(genesisFunder.address) &&
    genesisFunder.address !== cleanTarget &&
    !INFRA_EXCLUSION_SET.has(genesisFunder.address)
  ) {
    const b = ensureBucket(genesisFunder.address, genesisFunder.address, null, false);
    b.isPrimaryFunder = true;
    const fundUsd = genesisFunder.solAmount * (solPriceUsd > 0 ? solPriceUsd : 0);
    if (b.inflowSol === 0 && genesisFunder.solAmount > 0) {
      b.inflowSol = genesisFunder.solAmount;
    }
    if (b.inflowUsd === 0 && fundUsd > 0) {
      b.inflowUsd = fundUsd;
      totalInflowUsd += fundUsd;
    }
    if (b.txCount === 0) {
      b.txCount = 1;
      b.lastTxMs = genesisFunder.blockTimeMs;
      b.sampleSignature = genesisFunder.signature;
      b.primarySymbol = "SOL";
    }
  }

  // If no genesis funder was explicitly flagged, mark the largest net-inflow source as Primary Funder
  const allBuckets = Array.from(buckets.values());
  if (!allBuckets.some((b) => b.isPrimaryFunder)) {
    const bestSource = allBuckets
      .filter((b) => b.inflowUsd > 0 || b.inflowSol > 0)
      .filter((b) => b.entityType !== "DEX")
      .sort((a, b) => (b.inflowUsd + b.inflowSol * 100) - (a.inflowUsd + a.inflowSol * 100))[0];
    if (bestSource) {
      bestSource.isPrimaryFunder = true;
    }
  }

  const scoreBucket = (b: Bucket): number => {
    const baseImpact = b.inflowUsd + b.outflowUsd + (b.inflowSol + b.outflowSol) * Math.max(solPriceUsd, 100);
    return (b.isPrimaryFunder ? 1_000_000 : 0) + baseImpact + b.txCount * 15;
  };

  const sources = allBuckets
    .filter((b) => b.entityType !== "DEX" && (b.inflowUsd > b.outflowUsd || b.inflowSol > b.outflowSol || b.isPrimaryFunder))
    .sort((a, b) => scoreBucket(b) - scoreBucket(a))
    .slice(0, 10);
  const sourceIds = new Set(sources.map((s) => s.id));

  const destinations = allBuckets
    .filter((b) => !sourceIds.has(b.id))
    .sort((a, b) => scoreBucket(b) - scoreBucket(a))
    .slice(0, 10);

  const selected = [...sources, ...destinations];
  const maxLogImpact = Math.max(
    1,
    ...selected.map((b) => Math.log1p(b.inflowUsd + b.outflowUsd + (b.inflowSol + b.outflowSol) * 100 + b.txCount * 10))
  );

  let circularWalletCount = 0;
  const targetEntity = classifySolanaEntity(cleanTarget);
  const targetNode: WalletFlowNode = {
    id: cleanTarget,
    address: cleanTarget,
    label: targetEntity.entityType === "WALLET" ? shortAddr(cleanTarget) : targetEntity.label,
    entityType: "TARGET",
    direction: "TARGET",
    hop: 0,
    parentId: null,
    inflowUsd: totalInflowUsd,
    outflowUsd: totalOutflowUsd,
    inflowSol: selected.reduce((acc, b) => acc + b.inflowSol, 0),
    outflowSol: selected.reduce((acc, b) => acc + b.outflowSol, 0),
    txCount: items.length,
    weight: 1.0,
    isPrimaryFunder: false,
    isCircular: false,
    lastTxMs: items[0]?.blockTimeMs ?? 0,
    sampleSignature: items[0]?.signature ?? null,
    canTrace: false,
  };

  const flowNodes: WalletFlowNode[] = [targetNode];
  const flowEdges: WalletFlowEdge[] = [];

  for (const b of selected) {
    const hasIn = b.inflowUsd > 0 || b.inflowSol > 0;
    const hasOut = b.outflowUsd > 0 || b.outflowSol > 0;
    const isCircular =
      hasIn &&
      hasOut &&
      !isNonSybilEntity(b.entityType) &&
      Math.min(b.inflowUsd + b.inflowSol * 100, b.outflowUsd + b.outflowSol * 100) >= 1.0;
    if (isCircular) circularWalletCount++;

    const direction: FlowDirectionKind =
      b.entityType === "DEX" || (hasIn && hasOut)
        ? "BIDIRECTIONAL"
        : hasIn
          ? "SOURCE"
          : "DESTINATION";
    const impactLog = Math.log1p(b.inflowUsd + b.outflowUsd + (b.inflowSol + b.outflowSol) * 100 + b.txCount * 10);
    const weight = Math.max(0.24, Math.min(0.94, impactLog / maxLogImpact));

    flowNodes.push({
      id: b.id,
      address: b.address,
      label: b.label,
      entityType: b.entityType,
      direction,
      hop: 1,
      parentId: cleanTarget,
      inflowUsd: b.inflowUsd,
      outflowUsd: b.outflowUsd,
      inflowSol: b.inflowSol,
      outflowSol: b.outflowSol,
      txCount: b.txCount,
      weight,
      isPrimaryFunder: b.isPrimaryFunder,
      isCircular,
      lastTxMs: b.lastTxMs,
      sampleSignature: b.sampleSignature,
      canTrace: b.canTrace,
    });

    if (direction === "SOURCE") {
      flowEdges.push({
        fromId: b.id,
        toId: cleanTarget,
        direction: "INFLOW",
        hop: 1,
        weight,
        usdValue: b.inflowUsd,
        solAmount: b.inflowSol,
        txCount: b.txCount,
        primarySymbol: b.primarySymbol,
        sampleSignature: b.sampleSignature,
      });
    } else if (direction === "DESTINATION") {
      flowEdges.push({
        fromId: cleanTarget,
        toId: b.id,
        direction: "OUTFLOW",
        hop: 1,
        weight,
        usdValue: b.outflowUsd,
        solAmount: b.outflowSol,
        txCount: b.txCount,
        primarySymbol: b.primarySymbol,
        sampleSignature: b.sampleSignature,
      });
    } else {
      flowEdges.push({
        fromId: b.id,
        toId: cleanTarget,
        direction: "BIDIRECTIONAL",
        hop: 1,
        weight,
        usdValue: b.inflowUsd + b.outflowUsd,
        solAmount: b.inflowSol + b.outflowSol,
        txCount: b.txCount,
        primarySymbol: b.primarySymbol,
        sampleSignature: b.sampleSignature,
      });
    }
  }

  const primaryFunder = selected.find((b) => b.isPrimaryFunder) ?? null;
  const topDex = selected.find((b) => b.entityType === "DEX") ?? null;

  let headline: string;
  if (selected.length === 0) {
    headline =
      filteredDustCount > 0
        ? `No major transfers (${filteredDustCount} tiny dust transfers hidden)`
        : "No recent transfers or swaps on this network";
  } else if (primaryFunder && circularWalletCount > 0) {
    headline = `Funded by ${primaryFunder.label}, ${circularWalletCount} ${circularWalletCount === 1 ? "wallet" : "wallets"} sending back and forth`;
  } else if (primaryFunder && topDex) {
    headline = `Funded by ${primaryFunder.label}, active on ${topDex.label}`;
  } else if (primaryFunder) {
    headline = `Funded by ${primaryFunder.label}`;
  } else if (topDex) {
    headline = `Active on ${topDex.label} across ${items.length} recent transactions`;
  } else {
    headline = `${selected.length} connected wallets found in recent activity`;
  }

  return {
    address: cleanTarget,
    network,
    depth: 1,
    hop2NodeCount: 0,
    headline,
    fundingSourceAddress: primaryFunder?.canTrace ? primaryFunder.address : primaryFunder?.address ?? null,
    fundingSourceLabel: primaryFunder?.label ?? null,
    totalInflowUsd,
    totalOutflowUsd,
    netFlowUsd: totalInflowUsd - totalOutflowUsd,
    circularWalletCount,
    filteredDustCount,
    txAnalyzed: items.length,
    nodes: flowNodes,
    edges: flowEdges,
    fetchedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };
}

export interface SecondHopLinkInput {
  parentId: string;
  counterpartyAddress: string;
  direction: "IN" | "OUT";
  solAmount: number;
  usdValue: number;
  txCount: number;
  lastTxMs: number;
  sampleSignature: string | null;
}

/**
 * Pure, deterministic Hop-2 graph merger (Arkham / MetaSleuth multi-hop network builder).
 * Adds verified 2nd-hop upstream funding origins & downstream sinks + exposes hidden
 * cross-edges whenever two Hop-1 wallets share a common upstream/downstream wallet or CEX.
 */
export function mergeSecondHopFlows(
  base: WalletFlowMapResponse,
  links: SecondHopLinkInput[],
  maxPerParent = 4,
  maxTotalHop2Nodes = 18
): WalletFlowMapResponse {
  if (links.length === 0) return base;

  const nodes = base.nodes.slice();
  const edges = base.edges.slice();
  const nodeById = new Map(nodes.map((n) => [n.id, n]));
  const edgeKeys = new Set(edges.map((e) => `${e.fromId}->${e.toId}`));
  const perParentCount = new Map<string, number>();

  // Group links by (parentId, counterparty) so repeated txs aggregate cleanly
  interface AggLink {
    parentId: string;
    cp: string;
    inSol: number;
    outSol: number;
    inUsd: number;
    outUsd: number;
    txCount: number;
    lastTxMs: number;
    sampleSignature: string | null;
  }
  const aggMap = new Map<string, AggLink>();
  for (const l of links) {
    if (!BASE58_ADDR.test(l.counterpartyAddress) || INFRA_EXCLUSION_SET.has(l.counterpartyAddress)) continue;
    if (l.counterpartyAddress === l.parentId || l.counterpartyAddress === base.address) continue;
    if (l.solAmount < 0.0005 && l.usdValue < 0.5) continue;
    if (!nodeById.has(l.parentId)) continue;
    const key = `${l.parentId}|${l.counterpartyAddress}`;
    const existing = aggMap.get(key);
    if (existing) {
      if (l.direction === "IN") {
        existing.inSol += l.solAmount;
        existing.inUsd += l.usdValue;
      } else {
        existing.outSol += l.solAmount;
        existing.outUsd += l.usdValue;
      }
      existing.txCount += Math.max(1, l.txCount);
      if (l.lastTxMs > existing.lastTxMs) {
        existing.lastTxMs = l.lastTxMs;
        existing.sampleSignature = l.sampleSignature ?? existing.sampleSignature;
      }
    } else {
      aggMap.set(key, {
        parentId: l.parentId,
        cp: l.counterpartyAddress,
        inSol: l.direction === "IN" ? l.solAmount : 0,
        outSol: l.direction === "OUT" ? l.solAmount : 0,
        inUsd: l.direction === "IN" ? l.usdValue : 0,
        outUsd: l.direction === "OUT" ? l.usdValue : 0,
        txCount: Math.max(1, l.txCount),
        lastTxMs: l.lastTxMs,
        sampleSignature: l.sampleSignature,
      });
    }
  }

  const ranked = Array.from(aggMap.values()).sort(
    (a, b) =>
      b.inUsd + b.outUsd + (b.inSol + b.outSol) * 120 + b.txCount * 20 -
      (a.inUsd + a.outUsd + (a.inSol + a.outSol) * 120 + a.txCount * 20)
  );

  let hop2Added = 0;
  for (const item of ranked) {
    const usedForParent = perParentCount.get(item.parentId) ?? 0;
    const alreadyInGraph = nodeById.has(item.cp);
    // Always allow cross-links to existing nodes; cap brand-new hop-2 nodes cleanly
    if (!alreadyInGraph) {
      if (usedForParent >= maxPerParent || hop2Added >= maxTotalHop2Nodes) continue;
      const entity = classifySolanaEntity(item.cp);
      const isIn = item.inSol + item.inUsd >= item.outSol + item.outUsd;
      const parentNode = nodeById.get(item.parentId)!;
      const dir: FlowDirectionKind =
        parentNode.direction === "SOURCE"
          ? "SOURCE"
          : parentNode.direction === "DESTINATION"
            ? "DESTINATION"
            : isIn
              ? "SOURCE"
              : "DESTINATION";
      const hop2Node: WalletFlowNode = {
        id: item.cp,
        address: item.cp,
        label: entity.label,
        entityType: entity.entityType,
        direction: dir,
        hop: 2,
        parentId: item.parentId,
        inflowUsd: item.inUsd,
        outflowUsd: item.outUsd,
        inflowSol: item.inSol,
        outflowSol: item.outSol,
        txCount: item.txCount,
        weight: Math.max(0.22, Math.min(0.62, 0.25 + Math.log1p(item.inSol + item.outSol + item.txCount) * 0.14)),
        isPrimaryFunder: false,
        isCircular: false,
        lastTxMs: item.lastTxMs,
        sampleSignature: item.sampleSignature,
        canTrace: entity.entityType !== "PROGRAM" && entity.entityType !== "BURN",
      };
      nodes.push(hop2Node);
      nodeById.set(item.cp, hop2Node);
      perParentCount.set(item.parentId, usedForParent + 1);
      hop2Added++;
    }

    const isIn = item.inSol + item.inUsd >= item.outSol + item.outUsd;
    const fromId = isIn ? item.cp : item.parentId;
    const toId = isIn ? item.parentId : item.cp;
    const edgeKey = `${fromId}->${toId}`;
    if (!edgeKeys.has(edgeKey)) {
      edgeKeys.add(edgeKey);
      edges.push({
        fromId,
        toId,
        direction: isIn ? "INFLOW" : "OUTFLOW",
        hop: 2,
        weight: Math.max(0.2, Math.min(0.7, 0.22 + Math.log1p(item.inSol + item.outSol) * 0.16)),
        usdValue: isIn ? item.inUsd : item.outUsd,
        solAmount: isIn ? item.inSol : item.outSol,
        txCount: item.txCount,
        primarySymbol: "SOL",
        sampleSignature: item.sampleSignature,
      });
    }
  }

  return {
    ...base,
    depth: hop2Added > 0 ? 2 : base.depth,
    hop2NodeCount: hop2Added,
    nodes,
    edges,
  };
}

/**
 * Live Multi-Hop Wallet Source & Flow Map (Arkham / MetaSleuth Mobile Forensics):
 * - Pulls up to 50 decoded real transactions (2 pages when active) to punch past dust-spam floods
 * - Probes earliest funding origin + expands up to 5 top Hop-1 counterparties to Hop-2 in 2 batched RPC POSTs
 * - Cached 2.5 minutes per wallet+network+depth with in-flight coalescing
 */
export async function fetchWalletFlowMap(
  address: string,
  network: "mainnet" | "devnet" = "mainnet",
  depth: 1 | 2 = 2
): Promise<WalletFlowMapResponse> {
  const clean = address.trim();
  const net: "mainnet" | "devnet" = network === "devnet" ? "devnet" : "mainnet";
  const safeDepth: 1 | 2 = depth === 1 ? 1 : 2;
  return withGraphCache(`wallet_flow_v6_${net}_${safeDepth}_${clean}`, 150_000, async () => {
    const rpcs = getRpcUrls(net);
    const [historyPage1, marketRes, olderSigs] = await Promise.all([
      fetchWalletHistory(clean, net, 25, null).catch(() => ({ items: [] as WalletHistoryItem[], nextBefore: null as string | null })),
      fetchMarketOverview().catch(() => null),
      rpcSingle<Array<{ signature: string; err: unknown; blockTime: number | null }>>(
        rpcs,
        "getSignaturesForAddress",
        [clean, { limit: 100 }]
      ).catch(() => null),
    ]);

    const solPriceUsd = marketRes?.data.solPriceUsd ?? 0;

    // Probe earliest signature + up to 6 older non-dust historical signatures in parallel for deep funding coverage
    const validOlder = (olderSigs ?? []).filter((s) => s?.signature && !s.err);
    const oldestSig = validOlder.length > 0 ? validOlder[validOlder.length - 1] : null;
    const recentSigSet = new Set(historyPage1.items.map((i) => i.signature));
    const extraOlderSigs: Array<{ signature: string; blockTime: number | null }> = [];
    if (oldestSig) extraOlderSigs.push(oldestSig);
    if (safeDepth >= 2 && validOlder.length > 26) {
      // Sample 5 evenly spaced older transactions past the 25-tx window so spam floods don't hide real transfers
      const tail = validOlder.slice(25, Math.min(validOlder.length - 1, 90)).filter((s) => !recentSigSet.has(s.signature));
      const step = Math.max(1, Math.floor(tail.length / 5));
      for (let i = 0; i < tail.length && extraOlderSigs.length < 6; i += step) {
        extraOlderSigs.push(tail[i]);
      }
    }

    const olderTxMap = extraOlderSigs.length > 0
      ? await rpcBatch(
          rpcs,
          extraOlderSigs.map((s) => ({
            method: "getTransaction",
            params: [s.signature, { encoding: "jsonParsed", maxSupportedTransactionVersion: 1 }],
          })),
          5_000,
          6
        )
      : new Map<number, any>();

    let genesisFunder: { address: string; solAmount: number; signature: string; blockTimeMs: number } | null = null;
    const syntheticOlderItems: WalletHistoryItem[] = [];
    extraOlderSigs.forEach((sigRow, idx) => {
      const tx = olderTxMap.get(idx);
      if (!tx) return;
      const info = extractTxParticipants(tx, clean);
      const bt = info.blockTimeMs || (sigRow.blockTime ? sigRow.blockTime * 1000 : 0);
      if (idx === 0 && info.funder && info.funder !== clean) {
        genesisFunder = {
          address: info.funder,
          solAmount: info.solInAmount,
          signature: sigRow.signature,
          blockTimeMs: bt,
        };
      }
      for (const fl of info.directionalFlows) {
        if (fl.solAmount < 0.0005) continue;
        syntheticOlderItems.push({
          signature: `${sigRow.signature}:${fl.counterparty.slice(0, 6)}`,
          blockTimeMs: bt,
          status: "Confirmed",
          kind: fl.direction === "IN" ? "RECEIVE" : "SEND",
          title: fl.direction === "IN" ? "Received" : "Sent",
          subtitle: fl.counterparty,
          primarySymbol: "SOL",
          primaryMint: NATIVE_SOL_MINT,
          primaryImageUrl: null,
          primaryDelta: fl.direction === "IN" ? fl.solAmount : -fl.solAmount,
          primaryUsdValue: solPriceUsd > 0 ? fl.solAmount * solPriceUsd : null,
          secondarySymbol: null,
          secondaryMint: null,
          secondaryDelta: null,
          counterparty: fl.counterparty,
          protocol: null,
          feeSol: 0.000005,
          memo: null,
          network: net,
          explorerUrl: `https://solscan.io/tx/${sigRow.signature}`,
        });
      }
    });

    const baseGraph = buildWalletFlowGraphFromHistory({
      address: clean,
      network: net,
      items: [...historyPage1.items, ...syntheticOlderItems],
      solPriceUsd,
      genesisFunder,
    });

    if (safeDepth < 2 || baseGraph.nodes.length <= 1) {
      return baseGraph;
    }

    // Hop-2 Expansion: trace up to 5 top private/wallet Hop-1 nodes (skipping CEX/DEX/BURN sinks)
    const hop1Candidates = baseGraph.nodes
      .filter((n) => n.hop === 1 && n.canTrace && !isNonSybilEntity(n.entityType))
      .sort((a, b) => (b.isPrimaryFunder ? 10 : 0) + b.weight - ((a.isPrimaryFunder ? 10 : 0) + a.weight))
      .slice(0, 5);

    if (hop1Candidates.length === 0) {
      return baseGraph;
    }

    // Batch 1: getSignaturesForAddress for all selected Hop-1 wallets (chunked max 5 per HTTP POST)
    const hop2SigBatch = await rpcBatch(
      rpcs,
      hop1Candidates.map((n) => ({
        method: "getSignaturesForAddress",
        params: [n.address, { limit: 10 }],
      })),
      5_000,
      5
    );

    const txPicks: Array<{ parentId: string; sig: string }> = [];
    const pickedSigs = new Set<string>();
    hop1Candidates.forEach((cand, idx) => {
      const rows = (hop2SigBatch.get(idx) ?? []) as Array<{ signature?: string; err?: unknown }>;
      const valid = rows.filter((r) => typeof r?.signature === "string" && !r.err);
      const chosen: string[] = [];
      if (valid.length > 0) chosen.push(valid[valid.length - 1].signature!);
      for (let i = 0; i < Math.min(3, valid.length); i++) {
        const s = valid[i].signature!;
        if (!chosen.includes(s)) chosen.push(s);
      }
      for (const s of chosen) {
        if (txPicks.length < 18 && pickedSigs.add(s)) {
          txPicks.push({ parentId: cand.id, sig: s });
        }
      }
    });

    if (txPicks.length === 0) {
      return baseGraph;
    }

    // Batch 2: decode selected Hop-2 transactions in parallel chunks of 6
    const hop2TxBatch = await rpcBatch(
      rpcs,
      txPicks.map((p) => ({
        method: "getTransaction",
        params: [p.sig, { encoding: "jsonParsed", maxSupportedTransactionVersion: 1 }],
      })),
      5_500,
      6
    );

    const secondHopLinks: SecondHopLinkInput[] = [];
    txPicks.forEach((pick, idx) => {
      const tx = hop2TxBatch.get(idx);
      if (!tx) return;
      const info = extractTxParticipants(tx, pick.parentId);
      for (const fl of info.directionalFlows) {
        if (fl.solAmount < 0.0005) continue;
        secondHopLinks.push({
          parentId: pick.parentId,
          counterpartyAddress: fl.counterparty,
          direction: fl.direction,
          solAmount: fl.solAmount,
          usdValue: solPriceUsd > 0 ? fl.solAmount * solPriceUsd : 0,
          txCount: 1,
          lastTxMs: info.blockTimeMs,
          sampleSignature: pick.sig,
        });
      }
      if (info.funder && info.solInAmount >= 0.0005) {
        secondHopLinks.push({
          parentId: pick.parentId,
          counterpartyAddress: info.funder,
          direction: "IN",
          solAmount: info.solInAmount,
          usdValue: solPriceUsd > 0 ? info.solInAmount * solPriceUsd : 0,
          txCount: 1,
          lastTxMs: info.blockTimeMs,
          sampleSignature: pick.sig,
        });
      }
    });

    return mergeSecondHopFlows(baseGraph, secondHopLinks, 4, 18);
  });
}

/**
 * Pure, deterministic Union-Find Holder Cluster Engine (tested directly in unit tests).
 * Links top non-LP/non-CEX holders via SAME_TX_BUNDLE, DIRECT_TRANSFER, and SHARED_FUNDER
 * without false-flagging CEX hot wallets or DEX liquidity pools.
 */
export function computeHolderClusters(params: {
  tokenAddress: string;
  holders: Array<{
    rank: number;
    ownerAddress: string;
    tokenAccountAddress: string | null;
    label: string;
    entityType: BubbleEntityType;
    percentage: number;
    valueUsd: number;
    funderAddress: string | null;
    funderLabel: string | null;
  }>;
  rawEdges: Array<{
    fromAddr: string;
    toAddr: string;
    kind: HolderLinkKind;
    evidence: string;
    sharedFunderAddress: string | null;
    sampleSignature: string | null;
  }>;
}): TokenClusterMapResponse {
  const { tokenAddress, holders, rawEdges } = params;
  const byAddr = new Map(holders.map((h) => [h.ownerAddress, h]));

  // Deduplicate undirected edges, preserving highest-signal link kind
  const kindRank: Record<HolderLinkKind, number> = {
    SAME_TX_BUNDLE: 3,
    DIRECT_TRANSFER: 2,
    SHARED_FUNDER: 1,
  };
  const edgeMap = new Map<string, TokenClusterEdge>();
  for (const e of rawEdges) {
    if (e.fromAddr === e.toAddr) continue;
    const hA = byAddr.get(e.fromAddr);
    const hB = byAddr.get(e.toAddr);
    if (!hA || !hB) continue;
    if (isNonSybilEntity(hA.entityType) || isNonSybilEntity(hB.entityType)) continue;
    const [a, b] = e.fromAddr < e.toAddr ? [e.fromAddr, e.toAddr] : [e.toAddr, e.fromAddr];
    const key = `${a}|${b}`;
    const existing = edgeMap.get(key);
    if (!existing || kindRank[e.kind] > kindRank[existing.kind]) {
      edgeMap.set(key, {
        fromId: a,
        toId: b,
        kind: e.kind,
        evidence: e.evidence,
        sharedFunderAddress: e.sharedFunderAddress,
        sampleSignature: e.sampleSignature,
      });
    }
  }
  const edges = Array.from(edgeMap.values());

  // Disjoint-Set Union-Find over linked holder addresses
  const parent = new Map<string, string>();
  const find = (x: string): string => {
    let cur = x;
    while (parent.get(cur) && parent.get(cur) !== cur) {
      cur = parent.get(cur)!;
    }
    let walk = x;
    while (parent.get(walk) && parent.get(walk) !== cur) {
      const next = parent.get(walk)!;
      parent.set(walk, cur);
      walk = next;
    }
    return cur;
  };
  const union = (a: string, b: string) => {
    if (!parent.has(a)) parent.set(a, a);
    if (!parent.has(b)) parent.set(b, b);
    const ra = find(a);
    const rb = find(b);
    if (ra !== rb) parent.set(ra, rb);
  };

  for (const edge of edges) {
    union(edge.fromId, edge.toId);
  }

  const componentMembers = new Map<string, string[]>();
  for (const addr of parent.keys()) {
    const root = find(addr);
    const list = componentMembers.get(root) ?? [];
    list.push(addr);
    componentMembers.set(root, list);
  }

  // Sort multi-wallet clusters by combined supply % descending -> assign Cluster A, B, C...
  const rawClusters = Array.from(componentMembers.values())
    .filter((members) => members.length >= 2)
    .map((members) => {
      const combinedPct = members.reduce((s, a) => s + (byAddr.get(a)?.percentage ?? 0), 0);
      const combinedUsd = members.reduce((s, a) => s + (byAddr.get(a)?.valueUsd ?? 0), 0);
      const memberSet = new Set(members);
      const clusterEdges = edges.filter((e) => memberSet.has(e.fromId) && memberSet.has(e.toId));
      const topEdge = clusterEdges.slice().sort((a, b) => kindRank[b.kind] - kindRank[a.kind])[0];
      const primaryReason = topEdge
        ? topEdge.kind === "SAME_TX_BUNDLE"
          ? "Moved together in the same transaction"
          : topEdge.kind === "DIRECT_TRANSFER"
            ? "Direct transfers between these wallets"
            : topEdge.sharedFunderAddress
              ? `Funded by the same wallet ${shortAddr(topEdge.sharedFunderAddress)}`
              : "Funded by the same wallet"
        : "Connected wallet activity";
      return {
        members,
        combinedPct,
        combinedUsd,
        primaryReason,
        sharedFunderAddress: topEdge?.sharedFunderAddress ?? null,
      };
    })
    .sort((a, b) => b.combinedPct - a.combinedPct);

  const addrToCluster = new Map<string, { id: number; label: string }>();
  const clusters: TokenHolderClusterSummary[] = rawClusters.map((c, idx) => {
    const letter = String.fromCharCode(65 + (idx % 26));
    const label = `Group ${letter}`;
    const clusterId = idx + 1;
    for (const m of c.members) {
      addrToCluster.set(m, { id: clusterId, label });
    }
    return {
      clusterId,
      label,
      walletCount: c.members.length,
      combinedPct: Number(c.combinedPct.toFixed(2)),
      combinedUsd: c.combinedUsd,
      primaryReason: c.primaryReason,
      sharedFunderAddress: c.sharedFunderAddress,
    };
  });

  const maxPct = Math.max(0.5, ...holders.map((h) => h.percentage));
  const nodes: TokenClusterNode[] = holders.map((h) => {
    const cl = addrToCluster.get(h.ownerAddress) ?? null;
    const weight = Math.max(0.24, Math.min(1.0, Math.sqrt(Math.max(h.percentage, 0.1) / maxPct)));
    return {
      id: h.ownerAddress,
      rank: h.rank,
      address: h.ownerAddress,
      tokenAccountAddress: h.tokenAccountAddress,
      label: h.label,
      entityType: h.entityType,
      percentage: Number(h.percentage.toFixed(2)),
      valueUsd: h.valueUsd,
      weight,
      clusterId: cl?.id ?? null,
      clusterLabel: cl?.label ?? null,
      funderAddress: h.funderAddress,
      funderLabel: h.funderLabel,
      excludedFromRisk: isNonSybilEntity(h.entityType),
    };
  });

  const walletNodes = nodes.filter((n) => !n.excludedFromRisk);
  const topHoldersSupplyPct = Number(
    walletNodes.reduce((s, n) => s + n.percentage, 0).toFixed(2)
  );
  const largestCluster = clusters[0] ?? null;
  const largestClusterPct = largestCluster?.combinedPct ?? 0;
  const largestClusterWallets = largestCluster?.walletCount ?? 0;
  const totalLinkedSupplyPct = Number(
    clusters.reduce((s, c) => s + c.combinedPct, 0).toFixed(2)
  );

  let clusterRiskLevel: RiskLevel = "LOW";
  if (largestClusterPct >= 15 || totalLinkedSupplyPct >= 25) {
    clusterRiskLevel = "CRITICAL";
  } else if (largestClusterPct >= 8 || (largestClusterWallets >= 3 && largestClusterPct >= 5)) {
    clusterRiskLevel = "HIGH";
  } else if (clusters.length > 0 && totalLinkedSupplyPct >= 2) {
    clusterRiskLevel = "MODERATE";
  }

  let verdictHeadline: string;
  if (clusters.length > 0) {
    const noun = clusters.length === 1 ? "connected group holds" : "connected groups hold";
    verdictHeadline = `${clusters.length} ${noun} ${totalLinkedSupplyPct.toFixed(1)}% supply`;
  } else if (walletNodes.length === 0) {
    verdictHeadline = "Top holders are liquidity pools or vaults";
  } else {
    verdictHeadline = `Top ${walletNodes.length} wallets appear independent`;
  }

  return {
    tokenAddress,
    clusterRiskLevel,
    verdictHeadline,
    topHoldersSupplyPct,
    walletHoldersAnalyzed: walletNodes.length,
    linkedClusterCount: clusters.length,
    largestClusterPct,
    largestClusterWallets,
    totalLinkedSupplyPct,
    nodes,
    edges,
    clusters,
    fetchedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };
}

/**
 * Live Token Holder Cluster Bubble Map (ala Bubblemaps):
 * - Primary holder list from CoinGecko Pro `/top_holders` with automatic Solana RPC fallback
 * - 1 batched `getMultipleAccounts` to unwrap Token Accounts (ATAs) -> real owner wallets & detect PDAs/LPs
 * - 1 batched `getSignaturesForAddress` + 1 batched `getTransaction` across top 10 wallets to prove
 *   SAME_TX_BUNDLE, DIRECT_TRANSFER, and SHARED_FUNDER links (cached 3 minutes)
 */
export async function fetchTokenClusterMap(mintAddress: string): Promise<TokenClusterMapResponse> {
  const cleanMint = mintAddress.trim();
  return withGraphCache(`token_cluster_v9_${cleanMint}`, 180_000, async () => {
    const rpcs = getRpcUrls("mainnet");

    // 1. Fetch up to 36 top holders from CoinGecko Pro; supplement/fallback with live Solana RPC getTokenLargestAccounts (20)
    let rawHolders: TopWhaleHolder[] = await fetchTokenTopHolders(cleanMint, 36);
    if (rawHolders.length < 15) {
      const [largest, supply, priceBundle] = await Promise.all([
        rpcSingle<{ value?: Array<{ address: string; uiAmount: number | null; amount: string }> }>(
          rpcs,
          "getTokenLargestAccounts",
          [cleanMint]
        ),
        rpcSingle<{ value?: { uiAmount: number | null } }>(rpcs, "getTokenSupply", [cleanMint]),
        fetchBatchLivePrices([cleanMint]).catch(() => ({ prices: {} as Record<string, { priceUsd: number }> })),
      ]);
      const totalSupply = Number(supply?.value?.uiAmount ?? 0);
      const tokenPrice = priceBundle.prices[cleanMint]?.priceUsd ?? 0;
      const list = (largest?.value ?? []).slice(0, 20);
      if (list.length > 0 && totalSupply > 0) {
        const existingSet = new Set(rawHolders.map((h) => h.address));
        const extra: TopWhaleHolder[] = list
          .map((row, idx) => {
            const ui = Number(row.uiAmount ?? 0);
            const pct = totalSupply > 0 ? (ui / totalSupply) * 100 : 0;
            return {
              rank: idx + 1,
              address: String(row.address ?? ""),
              label: null,
              percentage: Number.isFinite(pct) ? pct : 0,
              valueUsd: Number.isFinite(ui * tokenPrice) ? ui * tokenPrice : 0,
            };
          })
          .filter((h) => BASE58_ADDR.test(h.address) && h.percentage > 0.01 && !existingSet.has(h.address));
        rawHolders = [...rawHolders, ...extra].sort((a, b) => b.percentage - a.percentage);
      }
    }

    const validRaw = rawHolders.filter((h) => BASE58_ADDR.test(h.address)).slice(0, 32);
    if (validRaw.length === 0) {
      return computeHolderClusters({ tokenAddress: cleanMint, holders: [], rawEdges: [] });
    }

    // 2. Unwrap Token Accounts (ATAs) -> real owner wallets & inspect owner program in 1 RPC call
    const acctRes = await rpcSingle<{ value?: Array<any> }>(rpcs, "getMultipleAccounts", [
      validRaw.map((h) => h.address),
      { encoding: "jsonParsed" },
    ]);
    const acctInfos = acctRes?.value ?? [];

    interface ResolvedHolder {
      rank: number;
      ownerAddress: string;
      tokenAccountAddress: string | null;
      label: string;
      entityType: BubbleEntityType;
      percentage: number;
      valueUsd: number;
      funderAddress: string | null;
      funderLabel: string | null;
    }

    const mergedByOwner = new Map<string, ResolvedHolder>();
    const ownersToCheckProgram: string[] = [];

    validRaw.forEach((h, idx) => {
      const info = acctInfos[idx];
      const parsedOwner = info?.data?.parsed?.info?.owner;
      const isTokenAcct =
        typeof parsedOwner === "string" &&
        BASE58_ADDR.test(parsedOwner) &&
        (info?.owner === SPL_TOKEN_PROGRAM_ID || info?.owner === TOKEN_2022_PROGRAM_ID);

      const ownerAddr = isTokenAcct ? parsedOwner : h.address;
      const tokenAcctAddr = isTokenAcct ? h.address : null;
      const directOwnerProgram = !isTokenAcct && typeof info?.owner === "string" ? info.owner : null;
      const directExecutable = !isTokenAcct && Boolean(info?.executable);

      const entity = classifySolanaEntity(ownerAddr, h.label, directOwnerProgram, directExecutable);
      const existing = mergedByOwner.get(ownerAddr);
      if (existing) {
        existing.percentage += h.percentage;
        existing.valueUsd += h.valueUsd;
      } else {
        mergedByOwner.set(ownerAddr, {
          rank: h.rank,
          ownerAddress: ownerAddr,
          tokenAccountAddress: tokenAcctAddr,
          label: entity.label,
          entityType: entity.entityType,
          percentage: h.percentage,
          valueUsd: h.valueUsd,
          funderAddress: null,
          funderLabel: null,
        });
        if (isTokenAcct && entity.entityType === "WALLET") {
          ownersToCheckProgram.push(ownerAddr);
        }
      }
    });

    // Quick program-owner check on unwrapped wallet owners to catch LP/Vault PDAs automatically
    if (ownersToCheckProgram.length > 0) {
      const ownerAcctRes = await rpcSingle<{ value?: Array<any> }>(rpcs, "getMultipleAccounts", [
        ownersToCheckProgram,
        { encoding: "base64", dataSlice: { offset: 0, length: 0 } },
      ]);
      const ownerInfos = ownerAcctRes?.value ?? [];
      ownersToCheckProgram.forEach((ownerAddr, idx) => {
        const oi = ownerInfos[idx];
        const holder = mergedByOwner.get(ownerAddr);
        if (!holder || !oi) return;
        const upgraded = classifySolanaEntity(ownerAddr, holder.label === shortAddr(ownerAddr) ? null : holder.label, oi.owner, Boolean(oi.executable));
        if (upgraded.entityType !== "WALLET") {
          holder.entityType = upgraded.entityType;
          holder.label = upgraded.label;
        }
      });
    }

    const resolvedHolders = Array.from(mergedByOwner.values())
      .sort((a, b) => b.percentage - a.percentage)
      .map((h, idx) => ({ ...h, rank: idx + 1 }));

    // 3. Real On-Chain Link Detection across top 16 non-LP/non-CEX wallet holders
    // Strictly <= 39 total subrequests worst-case (16 sigs + 14 txs + <=6 fallbacks + 3 setup) to stay safely under CF 50-subrequest limit
    const candidateWallets = resolvedHolders
      .filter((h) => !isNonSybilEntity(h.entityType))
      .slice(0, 16);
    const candidateSet = new Set(candidateWallets.map((w) => w.ownerAddress));

    const rawEdges: Array<{
      fromAddr: string;
      toAddr: string;
      kind: HolderLinkKind;
      evidence: string;
      sharedFunderAddress: string | null;
      sampleSignature: string | null;
    }> = [];

    if (candidateWallets.length >= 2) {
      // Pass 1: Parallel single getSignaturesForAddress on each holder's TOKEN ACCOUNT (ATA for this mint!)
      // Single JSON-RPC POSTs bypass PublicNode 403 batch rejection on Cloudflare Worker IPs.
      const sigBatch = await rpcParallelSingles(
        rpcs,
        candidateWallets.map((w) => ({
          method: "getSignaturesForAddress",
          params: [w.tokenAccountAddress ?? w.ownerAddress, { limit: 15 }],
        })),
        5_500,
        5,
        3
      );

      const sigToOwners = new Map<string, string[]>();
      const txSignaturesToFetch: Array<{ sig: string; owner: string }> = [];
      const seenTxSig = new Set<string>();

      // Pass A: Oldest signature in window for each top holder (catches funding/distribution/bundle origins first)
      candidateWallets.forEach((w, idx) => {
        const rows = (sigBatch.get(idx) ?? []) as Array<{ signature?: string; err?: unknown }>;
        const valid = rows.filter((r) => typeof r?.signature === "string" && !r.err);
        for (const r of valid) {
          const s = r.signature!;
          const list = sigToOwners.get(s) ?? [];
          if (!list.includes(w.ownerAddress)) list.push(w.ownerAddress);
          sigToOwners.set(s, list);
        }
        if (valid.length > 0 && txSignaturesToFetch.length < 14) {
          const oldest = valid[valid.length - 1].signature!;
          if (seenTxSig.add(oldest)) {
            txSignaturesToFetch.push({ sig: oldest, owner: w.ownerAddress });
          }
        }
      });
      // Pass B: Latest signature if budget remains (up to 14 total getTransaction calls)
      candidateWallets.forEach((w, idx) => {
        if (txSignaturesToFetch.length >= 14) return;
        const rows = (sigBatch.get(idx) ?? []) as Array<{ signature?: string; err?: unknown }>;
        const valid = rows.filter((r) => typeof r?.signature === "string" && !r.err);
        if (valid.length > 1) {
          const newest = valid[0].signature!;
          if (seenTxSig.add(newest)) {
            txSignaturesToFetch.push({ sig: newest, owner: w.ownerAddress });
          }
        }
      });

      // Layer 1: Shared Transaction Signature -> instant SAME_TX_BUNDLE / DIRECT_TRANSFER proof (0 extra RPC calls!)
      for (const [sig, owners] of sigToOwners.entries()) {
        if (owners.length < 2) continue;
        for (let i = 0; i < owners.length; i++) {
          for (let j = i + 1; j < owners.length; j++) {
            rawEdges.push({
              fromAddr: owners[i],
              toAddr: owners[j],
              kind: "SAME_TX_BUNDLE",
              evidence: `Shared token transaction ${shortAddr(sig)}`,
              sharedFunderAddress: null,
              sampleSignature: sig,
            });
          }
        }
      }

      // Pass 2: Decode up to 14 selected transactions (bounded concurrency 4, <=3 fallback retries)
      if (txSignaturesToFetch.length > 0) {
        const txBatch = await rpcParallelSingles(
          rpcs,
          txSignaturesToFetch.map((item) => ({
            method: "getTransaction",
            params: [item.sig, { encoding: "jsonParsed", maxSupportedTransactionVersion: 1 }],
          })),
          5_500,
          4,
          3
        );

        const funderToOwners = new Map<string, Array<{ owner: string; sig: string; viaToken: boolean }>>();

        txSignaturesToFetch.forEach((item, idx) => {
          const tx = txBatch.get(idx);
          if (!tx) return;
          const info = extractTxParticipants(tx, item.owner);
          const holder = mergedByOwner.get(item.owner);

          // Layer 2: Direct wallet-to-wallet transfer between two top holders (caught via token balance deltas & SOL deltas)
          for (const cp of info.directCounterparties) {
            if (cp !== item.owner && candidateSet.has(cp)) {
              rawEdges.push({
                fromAddr: item.owner,
                toAddr: cp,
                kind: "DIRECT_TRANSFER",
                evidence: `Direct transfer (${shortAddr(item.sig)})`,
                sharedFunderAddress: null,
                sampleSignature: item.sig,
              });
            }
          }

          // Layer 3: Record SOL funder OR shared private token distributor (skipping CEX/DEX/LP/programs)
          const potentialSources: Array<{ addr: string; viaToken: boolean }> = [];
          if (info.funder && info.funder !== item.owner && !INFRA_EXCLUSION_SET.has(info.funder)) {
            potentialSources.push({ addr: info.funder, viaToken: false });
          }
          for (const fl of info.directionalFlows) {
            if (fl.direction === "IN" && fl.counterparty !== item.owner && !INFRA_EXCLUSION_SET.has(fl.counterparty)) {
              if (!potentialSources.some((p) => p.addr === fl.counterparty)) {
                potentialSources.push({ addr: fl.counterparty, viaToken: true });
              }
            }
          }

          for (const src of potentialSources) {
            const funderEntity = classifySolanaEntity(src.addr);
            if (holder && !holder.funderAddress) {
              holder.funderAddress = src.addr;
              holder.funderLabel = funderEntity.label;
            }
            if (!isNonSybilEntity(funderEntity.entityType)) {
              const list = funderToOwners.get(src.addr) ?? [];
              if (!list.some((x) => x.owner === item.owner)) {
                list.push({ owner: item.owner, sig: item.sig, viaToken: src.viaToken });
              }
              funderToOwners.set(src.addr, list);
            }
          }
        });

        for (const [funderAddr, fundedList] of funderToOwners.entries()) {
          if (fundedList.length < 2) continue;
          const viaToken = fundedList.every((x) => x.viaToken);
          for (let i = 0; i < fundedList.length; i++) {
            for (let j = i + 1; j < fundedList.length; j++) {
              rawEdges.push({
                fromAddr: fundedList[i].owner,
                toAddr: fundedList[j].owner,
                kind: "SHARED_FUNDER",
                evidence: viaToken
                  ? `Both received tokens from ${shortAddr(funderAddr)}`
                  : `Both funded by ${shortAddr(funderAddr)}`,
                sharedFunderAddress: funderAddr,
                sampleSignature: fundedList[i].sig,
              });
            }
          }
        }
      }
    }

    return computeHolderClusters({
      tokenAddress: cleanMint,
      holders: resolvedHolders,
      rawEdges,
    });
  });
}
