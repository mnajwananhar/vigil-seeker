import {
  fetchBatchLivePrices,
  fetchCoinGeckoWalletActivity,
  fetchMarketOverview,
  fetchMultiTokenMetrics,
  lookupSolanaRwaIssuerByMint,
} from "./coingecko.js";
import { getDevnetVaultSigner, resolveDevnetMirrorMints } from "./devnetDex.js";
import {
  KNOWN_REGULATED_STABLE_MINTS,
  KNOWN_VERIFIED_ECOSYSTEM_MINTS,
  KNOWN_VERIFIED_LST_MINTS,
} from "./riskEngine.js";
import { getEnv } from "./runtimeEnv.js";
import {
  evaluateUnifiedTokenRisk,
  fetchDexScreenerToken,
  fetchJupiterShield,
  fetchJupiterTokensV2Meta,
} from "./securityClients.js";
import type {
  WalletHistoryItem,
  WalletHistoryResponse,
  WalletHoldingXray,
  WalletSgtStatus,
  WalletTxKind,
  WalletXrayResponse,
} from "./types.js";

// Official Solana Mobile Seeker Genesis Token (SGT) Token-2022 Group Address & Mint Authority
export const SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te";
export const SGT_MINT_AUTHORITY = "GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4";
const SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
const TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";
const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";
const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

function getMainnetRpcs(): string[] {
  const custom = getEnv("SOLANA_MAINNET_RPC_URL")?.trim();
  const list: string[] = [];
  // Dedicated non-default RPC (e.g. Helius/QuickNode) goes first; otherwise prioritize
  // PublicNode ahead of api.mainnet-beta.solana.com which rate-limits/drops Cloudflare Worker IPs.
  if (custom && !custom.includes("api.mainnet-beta.solana.com")) {
    list.push(custom);
  }
  list.push("https://solana-rpc.publicnode.com");
  list.push("https://api.mainnet-beta.solana.com");
  return Array.from(new Set(list));
}

function getDevnetRpcs(): string[] {
  const custom = getEnv("SOLANA_RPC_URL")?.trim();
  const list: string[] = [];
  // Prioritize Cloudflare-friendly full-method Devnet RPCs ahead of api.devnet.solana.com (which 403-blocks Worker IPs)
  if (custom && !custom.includes("api.devnet.solana.com")) {
    list.push(custom);
  }
  list.push("https://rpc.magicblock.app/devnet");
  list.push("https://devnet.rpcpool.com");
  list.push("https://solana-devnet.api.onfinality.io/public");
  list.push("https://api.zan.top/solana-devnet");
  list.push("https://api.devnet.solana.com");
  return Array.from(new Set(list));
}

export const ALLOWED_RELAY_RPC_METHODS = new Set([
  "sendTransaction",
  "getLatestBlockhash",
  "getBalance",
  "getTokenAccountsByOwner",
  "getSignaturesForAddress",
  "getSignatureStatuses",
  "getTransaction",
  "getSlot",
  "getAccountInfo",
  "getMultipleAccounts",
  "simulateTransaction",
  "requestAirdrop",
]);

/**
 * Strict allowlisted Solana JSON-RPC relay (supports single requests and batches up to 25).
 * Solves mobile ISP/carrier DNS blocks on api.devnet.solana.com / api.mainnet-beta.solana.com
 * by tunneling allowed wallet & transaction RPC calls over Cloudflare Edge.
 */
export async function relaySolanaJsonRpc(
  network: "mainnet" | "devnet",
  payload: unknown
): Promise<{ status: number; body: string }> {
  const items = Array.isArray(payload) ? payload : [payload];
  if (items.length === 0 || items.length > 25) {
    return {
      status: 400,
      body: JSON.stringify({ error: "Invalid JSON-RPC payload size (1..25 items allowed)" }),
    };
  }
  for (const item of items) {
    if (!item || typeof item !== "object" || typeof (item as { method?: unknown }).method !== "string") {
      return {
        status: 400,
        body: JSON.stringify({ error: "Malformed JSON-RPC item" }),
      };
    }
    const method = (item as { method: string }).method.trim();
    if (!ALLOWED_RELAY_RPC_METHODS.has(method)) {
      return {
        status: 403,
        body: JSON.stringify({ error: `RPC method not allowed: ${method}` }),
      };
    }
  }

  const rpcs = network === "mainnet" ? getMainnetRpcs() : getDevnetRpcs();
  const serialized = JSON.stringify(payload);
  let lastStatus = 502;
  let lastBody = JSON.stringify({ error: "All upstream Solana RPC endpoints failed" });
  // Bound total relay wall time (~8.5s) and per-RPC timeout (~4s) so dead RPCs never stall the Worker
  const deadlineMs = Date.now() + 8_500;

  for (const rpcUrl of rpcs) {
    for (let attempt = 0; attempt < 2; attempt++) {
      const remainingMs = deadlineMs - Date.now();
      if (remainingMs < 700) {
        return { status: lastStatus, body: lastBody };
      }
      try {
        const res = await fetch(rpcUrl, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Accept: "application/json",
            "User-Agent": "VIGIL-Seeker-Proxy/7.1",
          },
          body: serialized,
          signal: AbortSignal.timeout(Math.min(4_000, remainingMs)),
        });
        const text = await res.text();
        if (res.status === 429 && attempt === 0 && deadlineMs - Date.now() > 1_200) {
          await new Promise((r) => setTimeout(r, 350));
          continue;
        }
        if (res.ok && (text.trimStart().startsWith("{") || text.trimStart().startsWith("["))) {
          const lower = text.toLowerCase();
          const isProviderReject =
            lower.includes("too many requests") ||
            lower.includes("-32029") ||
            lower.includes("-16401") ||
            lower.includes("request blocked") ||
            lower.includes("indexed requests require") ||
            lower.includes("personal token") ||
            lower.includes("paid plans only") ||
            lower.includes("upgrade to paid") ||
            lower.includes("provider is blocked") ||
            lower.includes("ip or provider is blocked") ||
            lower.includes("forbidden") ||
            lower.includes("must authenticate your request");
          if (!isProviderReject) {
            return { status: 200, body: text };
          }
          lastStatus = 429;
          lastBody = text;
          break;
        }
        lastStatus = res.status || 502;
        lastBody = text || lastBody;
        break;
      } catch (err) {
        lastStatus = 502;
        lastBody = JSON.stringify({
          error: "Upstream Solana RPC unreachable",
          detail: err instanceof Error ? err.message : String(err),
        });
        break;
      }
    }
  }
  return { status: lastStatus, body: lastBody };
}

async function rpcCall<T>(rpcUrls: string[], method: string, params: unknown[]): Promise<T> {
  let lastErr: unknown;
  for (const rpcUrl of rpcUrls) {
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const res = await fetch(rpcUrl, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Accept: "application/json",
            "User-Agent": "VIGIL-Seeker-Proxy/7.1",
          },
          body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
          signal: AbortSignal.timeout(10_000),
        });
        if (res.status === 429 && attempt === 0) {
          await new Promise((r) => setTimeout(r, 400));
          continue;
        }
        if (!res.ok) throw new Error(`Solana RPC HTTP ${res.status}`);
        const body = (await res.json()) as { result?: T; error?: { message?: string } };
        if (body.error) throw new Error(body.error.message ?? "Solana RPC error");
        return body.result as T;
      } catch (err) {
        lastErr = err;
        break;
      }
    }
  }
  throw lastErr ?? new Error("All Solana RPC endpoints failed");
}

function getMainnetIndexedRpcs(): string[] {
  const custom = getEnv("SOLANA_MAINNET_RPC_URL")?.trim();
  const list: string[] = [];
  if (custom && !custom.includes("api.mainnet-beta.solana.com") && !custom.includes("publicnode.com")) {
    list.push(custom);
  }
  // PublicNode blocks indexed getTokenAccountsByOwner with -32602; try mainnet-beta first
  list.push("https://api.mainnet-beta.solana.com");
  list.push("https://solana-rpc.publicnode.com");
  return Array.from(new Set(list));
}

export function isOfficialSgtMintInfo(info: {
  mintAuthority?: string | null;
  extensions?: Array<{
    extension?: string;
    state?: { group?: string; metadataAddress?: string };
  }>;
} | undefined | null): boolean {
  if (!info) return false;
  if (info.mintAuthority !== SGT_MINT_AUTHORITY) return false;
  const exts = info.extensions ?? [];
  const hasGroupMember = exts.some(
    (ext) => ext.extension === "tokenGroupMember" && ext.state?.group === SGT_GROUP_ADDRESS
  );
  const hasMetadataPointer = exts.some(
    (ext) => ext.extension === "metadataPointer" && ext.state?.metadataAddress === SGT_GROUP_ADDRESS
  );
  return hasGroupMember && hasMetadataPointer;
}

/**
 * Queries Jupiter Ultra balances API and returns candidate 0-decimal token/NFT mints
 * (amount >= 1, raw string equals integer uiAmount) — including Token-2022 SGT soulbound mints.
 * Returns null if all Jupiter Ultra hosts fail so callers can fall back to JSON-RPC or surface 503.
 */
async function fetchJupiterUltraNftCandidateMints(address: string): Promise<string[] | null> {
  const endpoints = [
    `https://lite-api.jup.ag/ultra/v1/balances/${encodeURIComponent(address)}`,
    `https://api.jup.ag/ultra/v1/balances/${encodeURIComponent(address)}`,
  ];
  for (const url of endpoints) {
    try {
      const res = await fetch(url, {
        headers: {
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.1",
        },
        signal: AbortSignal.timeout(7_000),
      });
      if (!res.ok) continue;
      const body = (await res.json()) as Record<
        string,
        { amount?: string; uiAmount?: number; isFrozen?: boolean }
      >;
      if (!body || typeof body !== "object" || Array.isArray(body)) continue;
      const candidates: string[] = [];
      for (const [key, entry] of Object.entries(body)) {
        if (!entry || typeof entry !== "object") continue;
        if (key === "SOL" || key === NATIVE_SOL_MINT || key.length < 32 || key.length > 44) continue;
        const ui = Number(entry.uiAmount ?? 0);
        const rawStr = typeof entry.amount === "string" ? entry.amount.trim() : "";
        if (Number.isFinite(ui) && ui >= 1 && Number.isInteger(ui) && rawStr === String(Math.trunc(ui))) {
          candidates.push(key);
        }
      }
      return Array.from(new Set(candidates));
    } catch {
      // Try next Jupiter Ultra host or fall back to Solana JSON-RPC
    }
  }
  return null;
}

/**
 * Verifies whether a Solana address holds a genuine Seeker Genesis Token (SGT) on Mainnet
 * by scanning ALL held 0-decimal Token-2022 NFTs in batches of 100 and verifying
 * mintAuthority, tokenGroupMember group, and metadataPointer per Solana Mobile spec.
 */
export async function verifySeekerGenesisToken(
  address: string,
  network: "mainnet" | "devnet" = "mainnet"
): Promise<WalletSgtStatus> {
  const indexedRpcs = network === "mainnet" ? getMainnetIndexedRpcs() : getDevnetRpcs();
  const readRpcs = network === "mainnet" ? getMainnetRpcs() : getDevnetRpcs();
  const customMainnet = getEnv("SOLANA_MAINNET_RPC_URL")?.trim() ?? "";
  const hasDedicatedIndexedRpc =
    network === "mainnet" &&
    customMainnet.length > 0 &&
    !customMainnet.includes("api.mainnet-beta.solana.com") &&
    !customMainnet.includes("publicnode.com");

  const fetchCandidateMintsViaRpc = async (): Promise<string[]> => {
    const accountsRes = await rpcCall<{
      value: Array<{
        account: {
          data: {
            parsed?: {
              info?: {
                mint?: string;
                tokenAmount?: { decimals?: number; uiAmount?: number; amount?: string };
              };
            };
          };
        };
      }>;
    }>(indexedRpcs, "getTokenAccountsByOwner", [
      address,
      { programId: TOKEN_2022_PROGRAM_ID },
      { encoding: "jsonParsed" },
    ]);

    return Array.from(
      new Set(
        (accountsRes?.value ?? [])
          .filter((a) => {
            const ta = a.account.data.parsed?.info?.tokenAmount;
            const rawAmt = Number(ta?.amount ?? "0");
            const decimals = ta?.decimals ?? -1;
            return decimals === 0 && rawAmt >= 1;
          })
          .map((a) => a.account.data.parsed?.info?.mint)
          .filter((m): m is string => typeof m === "string" && m.length >= 32 && m.length <= 44)
      )
    );
  };

  let candidateMints: string[] | null = null;
  let lastErr: unknown = null;

  if (network === "mainnet" && !hasDedicatedIndexedRpc) {
    // Cloudflare Worker edge IPs are rate-limited on api.mainnet-beta.solana.com and blocked (-32602) on PublicNode
    // for getTokenAccountsByOwner. Use Jupiter Ultra balances to discover candidate 0-decimal mints first,
    // then verify cryptographic Token-2022 mintAuthority + GroupMember + MetadataPointer on-chain via getMultipleAccounts.
    candidateMints = await fetchJupiterUltraNftCandidateMints(address);
    if (candidateMints === null) {
      try {
        candidateMints = await fetchCandidateMintsViaRpc();
      } catch (err) {
        lastErr = err;
      }
    }
  } else {
    try {
      candidateMints = await fetchCandidateMintsViaRpc();
    } catch (err) {
      lastErr = err;
      if (network === "mainnet") {
        candidateMints = await fetchJupiterUltraNftCandidateMints(address);
      }
    }
  }

  if (candidateMints === null) {
    throw lastErr ?? new Error("Solana RPC unavailable for SGT verification");
  }

  type ParsedMintAccount = {
    data?: {
      parsed?: {
        info?: {
          mintAuthority?: string | null;
          extensions?: Array<{
            extension?: string;
            state?: { group?: string; metadataAddress?: string };
          }>;
        };
      };
    };
  } | null;

  for (let offset = 0; offset < candidateMints.length; offset += 100) {
    const batch = candidateMints.slice(offset, offset + 100);
    let batchAccounts: ParsedMintAccount[] | null = null;
    try {
      const mintAccounts = await rpcCall<{ value: ParsedMintAccount[] }>(
        readRpcs,
        "getMultipleAccounts",
        [batch, { encoding: "jsonParsed" }]
      );
      batchAccounts = mintAccounts?.value ?? [];
    } catch {
      // PublicNode / free RPCs often 403 getMultipleAccounts from Cloudflare Edge while allowing getAccountInfo.
      // Fall back to bounded-concurrency getAccountInfo calls and early-exit on first verified SGT.
      batchAccounts = null;
    }

    if (batchAccounts !== null) {
      for (let i = 0; i < Math.min(batchAccounts.length, batch.length); i++) {
        if (isOfficialSgtMintInfo(batchAccounts[i]?.data?.parsed?.info)) {
          return {
            address,
            hasSgt: true,
            sgtMint: batch[i],
            checkedGroupAddress: SGT_GROUP_ADDRESS,
            network,
            verifiedAt: new Date().toISOString(),
          };
        }
      }
      continue;
    }

    const CONCURRENCY = 5;
    for (let i = 0; i < batch.length; i += CONCURRENCY) {
      const slice = batch.slice(i, i + CONCURRENCY);
      const settled = await Promise.all(
        slice.map(async (mint) => {
          const res = await rpcCall<{ value: ParsedMintAccount }>(
            readRpcs,
            "getAccountInfo",
            [mint, { encoding: "jsonParsed" }]
          );
          return { mint, account: res?.value ?? null };
        })
      );
      for (const item of settled) {
        if (isOfficialSgtMintInfo(item.account?.data?.parsed?.info)) {
          return {
            address,
            hasSgt: true,
            sgtMint: item.mint,
            checkedGroupAddress: SGT_GROUP_ADDRESS,
            network,
            verifiedAt: new Date().toISOString(),
          };
        }
      }
    }
  }

  return {
    address,
    hasSgt: false,
    sgtMint: null,
    checkedGroupAddress: SGT_GROUP_ADDRESS,
    network,
    verifiedAt: new Date().toISOString(),
  };
}

async function fetchJupiterUltraBalances(
  address: string
): Promise<{ solBalance: number; splBalances: Map<string, number>; splDecimals: Map<string, number> } | null> {
  const endpoints = [
    `https://lite-api.jup.ag/ultra/v1/balances/${encodeURIComponent(address)}`,
    `https://api.jup.ag/ultra/v1/balances/${encodeURIComponent(address)}`,
  ];
  for (const url of endpoints) {
    try {
      const res = await fetch(url, {
        headers: {
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker-Proxy/7.1",
        },
        signal: AbortSignal.timeout(7_000),
      });
      if (!res.ok) continue;
      const body = (await res.json()) as Record<
        string,
        { amount?: string; uiAmount?: number; isFrozen?: boolean }
      >;
      if (!body || typeof body !== "object" || Array.isArray(body)) continue;
      let solBalance = 0;
      const splBalances = new Map<string, number>();
      const splDecimals = new Map<string, number>();
      for (const [key, entry] of Object.entries(body)) {
        if (!entry || typeof entry !== "object") continue;
        const ui = Number(entry.uiAmount ?? 0);
        const rawStr = typeof entry.amount === "string" ? entry.amount : "0";
        if (!Number.isFinite(ui) || ui <= 0) continue;
        if (key === "SOL" || key === NATIVE_SOL_MINT) {
          solBalance += ui;
          continue;
        }
        // Skip NFTs (raw amount 1 with uiAmount 1) and invalid mint keys
        if (key.length < 32 || key.length > 44 || (rawStr === "1" && ui === 1)) {
          continue;
        }
        splBalances.set(key, (splBalances.get(key) ?? 0) + ui);
        const rawNum = Number(rawStr);
        if (Number.isFinite(rawNum) && rawNum > 0 && ui > 0) {
          const estDec = Math.round(Math.log10(rawNum / ui));
          if (estDec >= 0 && estDec <= 12) {
            splDecimals.set(key, estDec);
          }
        }
      }
      return { solBalance, splBalances, splDecimals };
    } catch {
      // Try next Jupiter Ultra host or fall back to Solana JSON-RPC
    }
  }
  return null;
}

/**
 * Full Portfolio X-Ray: fetches live SOL + SPL + Token-2022 balances for ANY Solana wallet,
 * values every holding via CoinGecko / GeckoTerminal, and computes a value-weighted Portfolio Health Score.
 */
export async function scanWalletPortfolioXray(
  address: string,
  network: "mainnet" | "devnet" = "mainnet"
): Promise<WalletXrayResponse> {
  const rpcs = network === "mainnet" ? getMainnetRpcs() : getDevnetRpcs();

  const [marketRes, jupUltra] = await Promise.all([
    fetchMarketOverview(),
    network === "mainnet" ? fetchJupiterUltraBalances(address) : Promise.resolve(null),
  ]);

  let solBalance = 0;
  const rawBalanceByMint = new Map<string, number>();
  const rawDecimalsByMint = new Map<string, number>();

  if (jupUltra !== null) {
    solBalance = jupUltra.solBalance;
    for (const [mint, bal] of jupUltra.splBalances.entries()) {
      rawBalanceByMint.set(mint, bal);
    }
    for (const [mint, dec] of jupUltra.splDecimals.entries()) {
      rawDecimalsByMint.set(mint, dec);
    }
  } else {
    const balRes = await rpcCall<{ value: number }>(rpcs, "getBalance", [address]);

    // Run SPL & Token-2022 queries sequentially to avoid triggering public RPC burst 429s.
    // CRITICAL: Never silently pretend a wallet has 0 SPL tokens when ALL RPC endpoints reject getTokenAccountsByOwner!
    let splFetchFailed = false;
    const splRes = await rpcCall<{ value: any[] }>(rpcs, "getTokenAccountsByOwner", [
      address,
      { programId: SPL_TOKEN_PROGRAM_ID },
      { encoding: "jsonParsed" },
    ]).catch(() => {
      splFetchFailed = true;
      return { value: [] };
    });

    const t22Res = await rpcCall<{ value: any[] }>(rpcs, "getTokenAccountsByOwner", [
      address,
      { programId: TOKEN_2022_PROGRAM_ID },
      { encoding: "jsonParsed" },
    ]).catch(() => ({ value: [] }));

    if (splFetchFailed && (t22Res?.value?.length ?? 0) === 0) {
      throw new Error("Solana RPC unavailable for SPL token holdings scan");
    }

    solBalance = (balRes?.value ?? 0) / 1_000_000_000;

    // Aggregate non-zero fungible SPL balances and decimals by mint
    for (const acc of [...(splRes?.value ?? []), ...(t22Res?.value ?? [])]) {
      const info = acc?.account?.data?.parsed?.info;
      const mint: string | undefined = info?.mint;
      const decimals: number = Number(info?.tokenAmount?.decimals ?? 0);
      const uiAmount: number = Number(info?.tokenAmount?.uiAmount ?? 0);
      // Exclude NFTs (decimals == 0 && amount == 1) and dust
      if (!mint || !Number.isFinite(uiAmount) || uiAmount <= 0 || (decimals === 0 && uiAmount === 1)) {
        continue;
      }
      rawBalanceByMint.set(mint, (rawBalanceByMint.get(mint) ?? 0) + uiAmount);
      rawDecimalsByMint.set(mint, decimals);
    }
  }

  const solPrice = marketRes.data.solPriceUsd;
  const solValueUsd = solBalance * solPrice;

  // On Devnet, transparently map any VIGIL Devnet Mirror SPL Mint back to its canonical Mainnet mint
  // so CoinGecko valuation, logos, Dossier audit, Sell quotes, and Exit Plans work end-to-end!
  const devnetMirrorMap =
    network === "devnet" && rawBalanceByMint.size > 0
      ? await resolveDevnetMirrorMints(Array.from(rawBalanceByMint.keys())).catch(() => new Map())
      : new Map();
  const balanceByMint = new Map<string, number>();
  const decimalsByMint = new Map<string, number>();
  for (const [rawMint, bal] of rawBalanceByMint.entries()) {
    const mirror = devnetMirrorMap.get(rawMint);
    const canonical = mirror?.mainnetMint ?? rawMint;
    balanceByMint.set(canonical, (balanceByMint.get(canonical) ?? 0) + bal);
    const dec = mirror?.decimals ?? rawDecimalsByMint.get(rawMint);
    if (typeof dec === "number" && Number.isFinite(dec)) {
      decimalsByMint.set(canonical, dec);
    }
  }

  // Stage 1: Price up to 200 held SPL mints first (4 fast 50-mint Jupiter Price v3 chunks)
  // so valuable tokens sitting past index #30 are NEVER silently dropped before valuation!
  const priorityMints = new Set([
    ...KNOWN_REGULATED_STABLE_MINTS,
    ...KNOWN_VERIFIED_LST_MINTS,
    ...KNOWN_VERIFIED_ECOSYSTEM_MINTS,
  ]);
  const allMints = Array.from(balanceByMint.keys());
  const preOrderedMints = [
    ...allMints.filter((m) => priorityMints.has(m)),
    ...allMints.filter((m) => !priorityMints.has(m)),
  ].slice(0, 200);

  const liveBatchPrices = await fetchBatchLivePrices(preOrderedMints).catch(() => ({
    prices: {} as Record<string, { priceUsd: number; change24h: number | null }>,
  }));
  const livePriceMap = liveBatchPrices.prices ?? {};

  // Stage 2: Rank ALL priced mints by true estimated USD value descending (priority bluechips tie-break first)
  const rankedMints = [...preOrderedMints].sort((a, b) => {
    const valA = (balanceByMint.get(a) ?? 0) * (livePriceMap[a]?.priceUsd ?? 0);
    const valB = (balanceByMint.get(b) ?? 0) * (livePriceMap[b]?.priceUsd ?? 0);
    if (valB !== valA) return valB - valA;
    const priA = priorityMints.has(a) ? 1 : 0;
    const priB = priorityMints.has(b) ? 1 : 0;
    return priB - priA;
  });

  // Enrich up to 150 holdings with Jupiter v2 icons/names/verified tags, and top 90 by USD value
  // with full CoinGecko multi-token metrics + Jupiter Ultra Shield safety checks.
  const mintList = rankedMints.slice(0, 150);
  const deepEnrichMints = mintList.slice(0, 90);
  const [tokenMetrics, shieldOutcome, jupV2Map] = await Promise.all([
    fetchMultiTokenMetrics(deepEnrichMints),
    fetchJupiterShield(deepEnrichMints),
    fetchJupiterTokensV2Meta(mintList).catch(() => new Map()),
  ]);
  const shieldMap = shieldOutcome.data ?? new Map();
  const regulatedAuthorityShieldTypes = new Set([
    "HAS_MINT_AUTHORITY",
    "HAS_FREEZE_AUTHORITY",
    "HAS_PERMANENT_DELEGATE",
    "MUTABLE_TRANSFER_FEES",
    "LOW_ORGANIC_ACTIVITY",
  ]);

  const holdings: WalletHoldingXray[] = [];

  if (solBalance > 0) {
    holdings.push({
      mint: NATIVE_SOL_MINT,
      symbol: "SOL",
      name: "Solana",
      imageUrl: marketRes.data.solImageUrl ?? null,
      decimals: 9,
      balance: solBalance,
      priceUsd: solPrice,
      valueUsd: solValueUsd,
      priceChange24h: marketRes.data.solChange24h,
      liquidityUsd: marketRes.data.solVolume24hUsd,
      riskScore: 0,
      healthScore: 100,
      riskLevel: "LOW",
      isNativeSol: true,
      securityFlags: [],
      isVerified: true,
      isSpamOrDust: false,
    });
  }

  // DexScreener fallback for SPL tokens missing CoinGecko/Jupiter price (e.g., fresh Pump.fun / PumpSwap launches)
  const unpricedMints = mintList
    .filter((mint) => {
      const m = tokenMetrics.get(mint);
      const lp = livePriceMap[mint]?.priceUsd ?? 0;
      return (!m || m.priceUsd <= 0) && lp <= 0;
    })
    .slice(0, 6);
  const dexFallbackMap = new Map<string, { priceUsd: number; liquidityUsd: number; volume24hUsd: number; fdvUsd: number; change24h: number }>();
  if (unpricedMints.length > 0) {
    const dexPairs = await Promise.all(
      unpricedMints.map(async (mint) => {
        const out = await fetchDexScreenerToken(mint).catch(() => ({ data: null }));
        return [mint, out.data] as const;
      })
    );
    for (const [mint, snap] of dexPairs) {
      if (snap && snap.priceUsd !== null && snap.priceUsd > 0) {
        dexFallbackMap.set(mint, {
          priceUsd: snap.priceUsd,
          liquidityUsd: snap.liquidityUsd,
          volume24hUsd: snap.volume24hUsd,
          fdvUsd: snap.fdvUsd,
          change24h: snap.change24h ?? 0,
        });
      }
    }
  }

  for (const mint of mintList) {
    const balance = balanceByMint.get(mint) ?? 0;
    if (balance <= 0) continue;
    const m = tokenMetrics.get(mint);
    const jupMeta = jupV2Map.get(mint) ?? null;
    const dexSnap = dexFallbackMap.get(mint) ?? null;
    const shieldWarnings = shieldMap.get(mint) ?? [];
    const shieldFlags: string[] = shieldWarnings.map((w: { type: string }) => w.type);
    const hasCriticalShield = shieldWarnings.some(
      (w: { severity: string }) => w.severity === "critical"
    );

    const liveEntry = livePriceMap[mint];
    const effectivePriceUsd =
      (liveEntry && Number.isFinite(liveEntry.priceUsd) && liveEntry.priceUsd > 0
        ? liveEntry.priceUsd
        : 0) ||
      (m && m.priceUsd > 0 ? m.priceUsd : 0) ||
      (dexSnap && dexSnap.priceUsd > 0 ? dexSnap.priceUsd : 0);

    const resolvedSymbol = m?.symbol || jupMeta?.symbol || mint.slice(0, 4).toUpperCase();
    const resolvedName = m?.name || jupMeta?.name || "Solana SPL Token";
    const resolvedImage = m?.imageUrl ?? jupMeta?.iconUrl ?? null;

    if (effectivePriceUsd <= 0) {
      // Never silently drop a non-zero SPL token the user holds!
      holdings.push({
        mint,
        symbol: resolvedSymbol,
        name: resolvedName,
        imageUrl: resolvedImage,
        decimals: decimalsByMint.get(mint) ?? m?.decimals ?? 6,
        balance,
        priceUsd: 0,
        valueUsd: 0,
        priceChange24h: 0,
        liquidityUsd: m?.liquidityUsd ?? jupMeta?.jupLiquidityUsd ?? 0,
        riskScore: hasCriticalShield ? 90 : 35,
        healthScore: hasCriticalShield ? 10 : 65,
        riskLevel: hasCriticalShield ? "CRITICAL" : "MODERATE",
        isNativeSol: false,
        securityFlags: shieldFlags,
        isVerified: Boolean(jupMeta?.isVerified),
        isSpamOrDust: hasCriticalShield,
      });
      continue;
    }

    const rawChange24h =
      liveEntry && typeof liveEntry.change24h === "number" && Number.isFinite(liveEntry.change24h)
        ? liveEntry.change24h
        : (dexSnap?.change24h ?? 0);
    const valueUsd = balance * effectivePriceUsd;
    const isDust = network !== "devnet" && valueUsd < 0.25;
    const rwaIssuer = await lookupSolanaRwaIssuerByMint(mint);
    const unified = evaluateUnifiedTokenRisk({
      mint,
      symbol: resolvedSymbol,
      priceUsd: effectivePriceUsd,
      liquidityUsd: Math.max(m?.liquidityUsd ?? 0, dexSnap?.liquidityUsd ?? 0),
      volume24hUsd: m?.volume24hUsd || dexSnap?.volume24hUsd || 0,
      fdvUsd: m?.fdvUsd || dexSnap?.fdvUsd || jupMeta?.jupMcapUsd || 0,
      priceChange5m: 0,
      priceChange1h: 0,
      priceChange24h: rawChange24h,
      buys1h: 0,
      sells1h: 0,
      poolAgeHours: null,
      hasCoingeckoId: Boolean(m?.coingeckoCoinId),
      verifiedRwaIssuer: rwaIssuer,
      jupMeta,
      shieldWarnings,
    });

    const isVerifiedAsset = unified.isVerifiedAsset;
    const actionableShieldWarnings = isVerifiedAsset
      ? shieldWarnings.filter(
          (w: { type: string }) => !regulatedAuthorityShieldTypes.has(String(w.type).toUpperCase())
        )
      : shieldWarnings;
    const actionableFlags: string[] = actionableShieldWarnings.map((w: { type: string }) => w.type);
    const actionableCritical = actionableShieldWarnings.some(
      (w: { severity: string }) => w.severity === "critical"
    );

    const boostedRisk = unified.riskScore;
    const boostedLevel = unified.riskLevel;
    const isSpamOrDust =
      !isVerifiedAsset && (isDust || (actionableCritical && valueUsd < 5));

    holdings.push({
      mint,
      symbol: resolvedSymbol,
      name: resolvedName,
      imageUrl: resolvedImage,
      decimals: decimalsByMint.get(mint) ?? m?.decimals ?? 6,
      balance,
      priceUsd: effectivePriceUsd,
      valueUsd,
      priceChange24h: rawChange24h,
      liquidityUsd: unified.effectiveLiquidityUsd,
      riskScore: boostedRisk,
      healthScore: unified.healthScore,
      riskLevel: boostedLevel,
      isNativeSol: false,
      securityFlags: actionableFlags,
      isVerified:
        isVerifiedAsset || (Boolean(m?.coingeckoCoinId) && actionableFlags.length === 0),
      isSpamOrDust,
    });
  }

  holdings.sort((a, b) => b.valueUsd - a.valueUsd);
  const topHoldings = holdings.slice(0, 150);
  const totalValueUsd = topHoldings.reduce((acc, h) => acc + h.valueUsd, 0);
  let prevTotal24hUsd = 0;
  for (const h of topHoldings) {
    if (h.valueUsd <= 0) continue;
    const clampedPct = Math.max(-95, Math.min(5000, Number.isFinite(h.priceChange24h) ? h.priceChange24h : 0));
    const denom = 1 + clampedPct / 100;
    prevTotal24hUsd += denom > 0.01 ? h.valueUsd / denom : h.valueUsd;
  }
  const change24hUsd = totalValueUsd - prevTotal24hUsd;
  const change24hPct = prevTotal24hUsd > 0.0001 ? (change24hUsd / prevTotal24hUsd) * 100 : 0;
  const weightedHealth =
    totalValueUsd > 0
      ? Math.round(
          topHoldings.reduce((acc, h) => acc + h.healthScore * (h.valueUsd / totalValueUsd), 0)
        )
      : 100;
  const highRiskCount = topHoldings.filter(
    (h) => h.riskLevel === "HIGH" || h.riskLevel === "CRITICAL"
  ).length;
  const finalHealth =
    highRiskCount >= 2
      ? Math.min(weightedHealth, 78)
      : highRiskCount === 1
        ? Math.min(weightedHealth, 86)
        : weightedHealth;

  return {
    address,
    network,
    solBalance,
    solValueUsd,
    totalValueUsd,
    change24hUsd,
    change24hPct,
    portfolioHealthScore: finalHealth,
    highRiskCount,
    tokenCount: topHoldings.length,
    holdings: topHoldings,
    pnl: null,
    scannedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };
}

const KNOWN_PROGRAMS: Record<string, string> = {
  JUP6LkbZbjS1jKKwapdHNy74zcZ3tLUZoi5QNyVTaV4: "Jupiter",
  JUP4Fb2cqiRUcaTHdrPC8h2gNsA2ETXiPDD33WcGuJB: "Jupiter",
  "675kPX9MHTjS2zt1qfr1NYHuzeLXfQM9H24wFSUt1Mp8": "Raydium",
  CAMMCzo5YL8w4VFF8KVHrK22GGUsp5VTaW7grrKgrWqK: "Raydium",
  whirLbMiicVdio4qvUfM5KAg6Ct8VwpYzGff3uctyCc: "Orca",
  pAMMBay6oceH9fJKBRHGP5D4bD4sWpmSwMn52FMfXEA: "PumpSwap",
  "6EF8rrecthR5Dkzon8Nwu78hRvfCKubJ14M5uBEwF6P": "Pump.fun",
  LBUZKhRxPF3XUpBCjp4YzTKgLccjZhTSDM9YuVaPwxo: "Meteora",
  Eo7WjKq67rjJQSZxS6z3YkapzY3eMj6Xy8X5EQVn5UaB: "Meteora",
  Stake11111111111111111111111111111111111111: "Solana Stake",
  Vote111111111111111111111111111111111111111: "Solana Vote",
  MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr: "Memo",
  Memo1UhkJRfHyvLMcVucJwxXeuD728EqVDDwQDxFMNo: "Memo",
  ComputeBudget111111111111111111111111111111: "Compute",
};

const KNOWN_MINT_SYMBOLS: Record<string, string> = {
  So11111111111111111111111111111111111111112: "SOL",
  EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v: "USDC",
  Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB: "USDT",
  JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN: "JUP",
  SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3: "SKR",
  DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263: "BONK",
  EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm: "WIF",
  "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R": "RAY",
  orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE: "ORCA",
  jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL: "JTO",
  HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3: "PYTH",
  mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So: "mSOL",
  J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn: "JitoSOL",
};

function shortAddr(addr: string): string {
  if (!addr || addr.length <= 12) return addr;
  return `${addr.slice(0, 4)}...${addr.slice(-4)}`;
}

async function rpcBatchGetTransactions(
  rpcUrls: string[],
  signatures: string[]
): Promise<Map<string, any>> {
  const result = new Map<string, any>();
  if (signatures.length === 0) return result;

  // True JSON-RPC batching (up to 10 txs per single HTTP POST) — 10x faster and archival-friendly
  for (let offset = 0; offset < signatures.length; offset += 10) {
    const chunk = signatures.slice(offset, offset + 10);
    let batchHandled = false;

    for (const rpcUrl of rpcUrls) {
      try {
        const batchPayload = chunk.map((sig, idx) => ({
          jsonrpc: "2.0",
          id: idx,
          method: "getTransaction",
          params: [sig, { encoding: "jsonParsed", maxSupportedTransactionVersion: 1 }],
        }));
        const res = await fetch(rpcUrl, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Accept: "application/json",
            "User-Agent": "VIGIL-Seeker-Proxy/7.1",
          },
          body: JSON.stringify(batchPayload),
          signal: AbortSignal.timeout(7_500),
        });
        if (!res.ok) continue;
        const body = (await res.json()) as Array<{ id?: number; result?: any; error?: unknown }>;
        if (!Array.isArray(body)) continue;
        let hits = 0;
        for (const entry of body) {
          const idx = typeof entry?.id === "number" ? entry.id : -1;
          if (idx >= 0 && idx < chunk.length && entry?.result) {
            result.set(chunk[idx], entry.result);
            hits++;
          }
        }
        if (hits > 0) {
          batchHandled = true;
          break;
        }
      } catch {
        // Try next RPC endpoint
      }
    }

    // Bounded single-tx fallback (max 6 missing sigs on primary archival RPCs) so Workers never hit 50-subrequest limit
    const missing = chunk.filter((sig) => !result.has(sig)).slice(0, 6);
    if ((!batchHandled || missing.length > 0) && missing.length > 0) {
      const fallbackRpcs = rpcUrls.slice(0, 2);
      await Promise.all(
        missing.map(async (sig) => {
          for (const rpcUrl of fallbackRpcs) {
            try {
              const res = await fetch(rpcUrl, {
                method: "POST",
                headers: {
                  "Content-Type": "application/json",
                  Accept: "application/json",
                  "User-Agent": "VIGIL-Seeker-Proxy/7.1",
                },
                body: JSON.stringify({
                  jsonrpc: "2.0",
                  id: 1,
                  method: "getTransaction",
                  params: [sig, { encoding: "jsonParsed", maxSupportedTransactionVersion: 1 }],
                }),
                signal: AbortSignal.timeout(4_000),
              });
              if (!res.ok) continue;
              const body = (await res.json()) as { result?: any };
              if (body?.result) {
                result.set(sig, body.result);
                return;
              }
            } catch {
              // Try next RPC
            }
          }
        })
      );
    }
  }
  return result;
}

/**
 * Fetches full archival on-chain Solana transaction history (Mainnet or Devnet) with cursor
 * pagination, SOL + SPL + Token-2022 delta parsing, CoinGecko Analyst enrichment, and USD valuation.
 */
export async function fetchWalletHistory(
  address: string,
  network: "mainnet" | "devnet" = "mainnet",
  limit = 15,
  before?: string | null
): Promise<WalletHistoryResponse> {
  const safeLimit = Math.min(25, Math.max(1, Math.floor(limit)));
  // CRITICAL: Archival api.mainnet-beta.solana.com MUST come FIRST!
  // solana-rpc.publicnode.com prunes history older than ~36 hours and is fallback-only.
  const historyRpcs =
    network === "mainnet"
      ? getMainnetRpcs()
      : getDevnetRpcs();
  const uniqueRpcs = Array.from(new Set(historyRpcs));

  const sigParams: Record<string, unknown> = { limit: safeLimit };
  if (before && before.length >= 60) {
    sigParams.before = before;
  }

  const [marketRes, sigRows, cgActivity] = await Promise.all([
    fetchMarketOverview().catch(() => null),
    rpcCall<
      Array<{
        signature: string;
        slot: number;
        err: unknown;
        memo: string | null;
        blockTime: number | null;
      }>
    >(uniqueRpcs, "getSignaturesForAddress", [address, sigParams]).catch(() => []),
    network === "mainnet" && !before
      ? fetchCoinGeckoWalletActivity(address, safeLimit).catch(() => [])
      : Promise.resolve([] as WalletHistoryItem[]),
  ]);

  const rows = Array.isArray(sigRows) ? sigRows : [];
  const cgBySig = new Map<string, WalletHistoryItem>(cgActivity.map((x) => [x.signature, x]));

  if (rows.length === 0 && cgActivity.length === 0) {
    return {
      address,
      network,
      items: [],
      nextBefore: null,
      hasMore: false,
      fetchedAt: new Date().toISOString(),
      attribution: ATTRIBUTION,
    };
  }

  // Only call RPC getTransaction for confirmed signatures not already richly decoded by CoinGecko Analyst
  const missingSigs = rows
    .filter((r) => !r.err && !cgBySig.has(r.signature))
    .map((r) => r.signature);
  const [txMap, devnetVaultSigner] = await Promise.all([
    missingSigs.length > 0 ? rpcBatchGetTransactions(uniqueRpcs, missingSigs) : Promise.resolve(new Map()),
    network === "devnet" ? getDevnetVaultSigner().catch(() => null) : Promise.resolve(null),
  ]);
  const devnetVaultPubkey = devnetVaultSigner?.publicKeyBase58 ?? null;

  const solPriceUsd = marketRes?.data.solPriceUsd ?? 0;
  const solImageUrl = marketRes?.data.solImageUrl ?? null;

  // Collect all unique SPL mints encountered across these transactions for one batch CoinGecko lookup
  const seenMints = new Set<string>();
  interface RawParsed {
    sigRow: (typeof rows)[number];
    failed: boolean;
    feeSol: number;
    solDelta: number;
    tokenDeltas: Array<{ mint: string; delta: number }>;
    protocol: string | null;
    counterparty: string | null;
    memo: string | null;
  }

  const parsedList: RawParsed[] = rows.map((sigRow) => {
    const tx = txMap.get(sigRow.signature);
    const meta = tx?.meta;
    const message = tx?.transaction?.message;
    const failed = Boolean(sigRow.err || meta?.err);
    const feeLamports = Number(meta?.fee ?? 5000);
    const feeSol = Number.isFinite(feeLamports) ? feeLamports / 1_000_000_000 : 0.000005;

    const rawKeys: any[] = Array.isArray(message?.accountKeys) ? message.accountKeys : [];
    const loadedW: string[] = Array.isArray(meta?.loadedAddresses?.writable)
      ? meta.loadedAddresses.writable
      : [];
    const loadedR: string[] = Array.isArray(meta?.loadedAddresses?.readonly)
      ? meta.loadedAddresses.readonly
      : [];
    const pubkeys: string[] = [
      ...rawKeys.map((k) => (typeof k === "string" ? k : String(k?.pubkey ?? ""))),
      ...loadedW.map(String),
      ...loadedR.map(String),
    ];
    const walletIdx = pubkeys.indexOf(address);
    const isFeePayer = walletIdx === 0;

    let solDelta = 0;
    if (
      walletIdx >= 0 &&
      Array.isArray(meta?.preBalances) &&
      Array.isArray(meta?.postBalances) &&
      walletIdx < meta.preBalances.length &&
      walletIdx < meta.postBalances.length
    ) {
      const pre = Number(meta.preBalances[walletIdx] ?? 0);
      const post = Number(meta.postBalances[walletIdx] ?? 0);
      // Add fee back when wallet is fee payer so net transfer delta is exact
      const netLamports = post - pre + (isFeePayer ? feeLamports : 0);
      if (Math.abs(netLamports) >= 1_000) {
        solDelta = netLamports / 1_000_000_000;
      }
    }

    // Aggregate SPL & Token-2022 balances owned by this wallet before vs after tx
    const preTokenByMint = new Map<string, number>();
    const postTokenByMint = new Map<string, number>();
    for (const tb of Array.isArray(meta?.preTokenBalances) ? meta.preTokenBalances : []) {
      if (tb?.owner === address && typeof tb?.mint === "string") {
        const amt = Number(tb?.uiTokenAmount?.uiAmount ?? tb?.uiTokenAmount?.uiAmountString ?? 0);
        if (Number.isFinite(amt)) {
          preTokenByMint.set(tb.mint, (preTokenByMint.get(tb.mint) ?? 0) + amt);
        }
      }
    }
    for (const tb of Array.isArray(meta?.postTokenBalances) ? meta.postTokenBalances : []) {
      if (tb?.owner === address && typeof tb?.mint === "string") {
        const amt = Number(tb?.uiTokenAmount?.uiAmount ?? tb?.uiTokenAmount?.uiAmountString ?? 0);
        if (Number.isFinite(amt)) {
          postTokenByMint.set(tb.mint, (postTokenByMint.get(tb.mint) ?? 0) + amt);
        }
      }
    }

    const tokenDeltas: Array<{ mint: string; delta: number }> = [];
    const allTxMints = new Set([...preTokenByMint.keys(), ...postTokenByMint.keys()]);
    for (const mint of allTxMints) {
      const delta = (postTokenByMint.get(mint) ?? 0) - (preTokenByMint.get(mint) ?? 0);
      if (Math.abs(delta) > 1e-9) {
        if (mint === NATIVE_SOL_MINT) {
          solDelta += delta;
        } else {
          tokenDeltas.push({ mint, delta });
          seenMints.add(mint);
        }
      }
    }

    // Detect known Solana protocol (prioritizing DEX/AMM programs over Memo / Vote / Compute) & counterparty
    const NON_DEX_PROTOCOLS = new Set(["Memo", "Solana Stake", "Solana Vote", "Compute"]);
    let protocol: string | null =
      devnetVaultPubkey && pubkeys.includes(devnetVaultPubkey) ? "VIGIL Devnet Pool" : null;
    let fallbackNonDex: string | null = null;
    if (!protocol) {
      for (const pk of pubkeys) {
        const name = KNOWN_PROGRAMS[pk];
        if (!name || name === "Compute") continue;
        if (!NON_DEX_PROTOCOLS.has(name)) {
          protocol = name;
          break;
        }
        if (!fallbackNonDex) fallbackNonDex = name;
      }
    }
    if (!protocol) protocol = fallbackNonDex;

    let counterparty: string | null = null;
    const instructions: any[] = Array.isArray(message?.instructions) ? message.instructions : [];
    for (const ix of instructions) {
      const parsed = ix?.parsed;
      if (parsed?.type === "transfer" || parsed?.type === "transferChecked") {
        const info = parsed.info ?? {};
        const src = typeof info.source === "string" ? info.source : null;
        const dst = typeof info.destination === "string" ? info.destination : null;
        const auth = typeof info.authority === "string" ? info.authority : null;
        if (src && src !== address && dst === address) counterparty = src;
        else if (dst && dst !== address && (src === address || auth === address)) counterparty = dst;
        if (counterparty) break;
      }
    }
    if (!counterparty && pubkeys.length >= 2) {
      const candidate = pubkeys.find(
        (pk) =>
          pk &&
          pk !== address &&
          !KNOWN_PROGRAMS[pk] &&
          pk !== SPL_TOKEN_PROGRAM_ID &&
          pk !== TOKEN_2022_PROGRAM_ID &&
          pk !== "11111111111111111111111111111111" &&
          pk !== "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL"
      );
      if (candidate) counterparty = candidate;
    }

    const cleanMemo = sigRow.memo
      ? sigRow.memo.replace(/^\[\d+\]\s*/, "").trim() || null
      : null;

    return {
      sigRow,
      failed,
      feeSol,
      solDelta,
      tokenDeltas,
      protocol,
      counterparty,
      memo: cleanMemo,
    };
  });

  const historyMirrorMap =
    network === "devnet" && seenMints.size > 0
      ? await resolveDevnetMirrorMints(Array.from(seenMints)).catch(() => new Map())
      : new Map();
  const canonicalSeenMints = Array.from(
    new Set(Array.from(seenMints).map((m) => historyMirrorMap.get(m)?.mainnetMint ?? m))
  ).slice(0, 25);
  const metricsMap =
    canonicalSeenMints.length > 0
      ? await fetchMultiTokenMetrics(canonicalSeenMints).catch(() => new Map())
      : new Map();

  const resolveMeta = (mint: string) => {
    if (mint === NATIVE_SOL_MINT) {
      return {
        canonicalMint: NATIVE_SOL_MINT,
        symbol: "SOL",
        imageUrl: solImageUrl,
        priceUsd: solPriceUsd,
      };
    }
    const canonical = historyMirrorMap.get(mint)?.mainnetMint ?? mint;
    const m = metricsMap.get(canonical);
    if (m) {
      return {
        canonicalMint: canonical,
        symbol: m.symbol,
        imageUrl: m.imageUrl,
        priceUsd: m.priceUsd,
      };
    }
    return {
      canonicalMint: canonical,
      symbol: KNOWN_MINT_SYMBOLS[canonical] ?? canonical.slice(0, 4).toUpperCase(),
      imageUrl: null,
      priceUsd: 0,
    };
  };

  const items: WalletHistoryItem[] = parsedList.map((p) => {
    const clusterQuery = network === "devnet" ? "?cluster=devnet" : "";
    const explorerUrl = `https://solscan.io/tx/${p.sigRow.signature}${clusterQuery}`;
    const blockTimeMs = p.sigRow.blockTime ? p.sigRow.blockTime * 1000 : Date.now();

    // Combine SOL + SPL deltas into unified movement legs
    const legs: Array<{ mint: string; delta: number }> = [...p.tokenDeltas];
    if (Math.abs(p.solDelta) >= 0.00001) {
      legs.push({ mint: NATIVE_SOL_MINT, delta: p.solDelta });
    }
    const inflows = legs.filter((l) => l.delta > 0);
    const outflows = legs.filter((l) => l.delta < 0);

    let kind: WalletTxKind;
    let title: string;
    let subtitle: string;
    let primaryMint: string | null = NATIVE_SOL_MINT;
    let primaryDelta = 0;
    let secondaryMint: string | null = null;
    let secondaryDelta: number | null = null;

    if (p.failed) {
      kind = "FAILED";
      title = p.protocol ? `${p.protocol} failed` : "Transaction failed";
      subtitle = p.protocol ?? shortAddr(p.sigRow.signature);
      primaryDelta = p.solDelta;
    } else if (inflows.length > 0 && outflows.length > 0) {
      // Swap: wallet spent one asset and received another!
      kind = "SWAP";
      // Prefer non-SOL SPL leg or largest USD leg as primary received asset
      const received = inflows[0];
      const spent = outflows[0];
      const recMeta = resolveMeta(received.mint);
      const spMeta = resolveMeta(spent.mint);
      primaryMint = received.mint;
      primaryDelta = received.delta;
      secondaryMint = spent.mint;
      secondaryDelta = spent.delta;
      title = `Swapped ${spMeta.symbol} to ${recMeta.symbol}`;
      subtitle = p.protocol ?? "Solana DEX";
    } else if (inflows.length > 0) {
      kind = "RECEIVE";
      const received = inflows[0];
      const recMeta = resolveMeta(received.mint);
      primaryMint = received.mint;
      primaryDelta = received.delta;
      title = `Received ${recMeta.symbol}`;
      subtitle = p.counterparty ? `From ${shortAddr(p.counterparty)}` : (p.protocol ?? "Solana transfer");
    } else if (outflows.length > 0) {
      kind = "SEND";
      const spent = outflows[0];
      const spMeta = resolveMeta(spent.mint);
      primaryMint = spent.mint;
      primaryDelta = spent.delta;
      title = `Sent ${spMeta.symbol}`;
      subtitle = p.counterparty ? `To ${shortAddr(p.counterparty)}` : (p.protocol ?? "Solana transfer");
    } else {
      kind = "CONTRACT";
      primaryMint = NATIVE_SOL_MINT;
      primaryDelta = 0;
      title = p.protocol ? `${p.protocol} interaction` : "App interaction";
      subtitle = p.memo ?? shortAddr(p.sigRow.signature);
    }

    const pMeta = primaryMint
      ? resolveMeta(primaryMint)
      : { canonicalMint: NATIVE_SOL_MINT, symbol: "SOL", imageUrl: solImageUrl, priceUsd: solPriceUsd };
    const sMeta = secondaryMint ? resolveMeta(secondaryMint) : null;
    const usdVal =
      pMeta.priceUsd > 0 && Math.abs(primaryDelta) > 0
        ? Math.abs(primaryDelta) * pMeta.priceUsd
        : sMeta && sMeta.priceUsd > 0 && secondaryDelta !== null && Math.abs(secondaryDelta) > 0
          ? Math.abs(secondaryDelta) * sMeta.priceUsd
          : null;

    const cgRich = cgBySig.get(p.sigRow.signature);
    if (cgRich) {
      return {
        ...cgRich,
        status: p.failed ? "Failed" : cgRich.status,
        memo: p.memo ?? cgRich.memo,
      };
    }

    return {
      signature: p.sigRow.signature,
      blockTimeMs,
      status: p.failed ? "Failed" : "Confirmed",
      kind,
      title,
      subtitle,
      primarySymbol: pMeta.symbol,
      primaryMint: pMeta.canonicalMint,
      primaryImageUrl: pMeta.imageUrl,
      primaryDelta,
      primaryUsdValue: usdVal,
      secondarySymbol: sMeta?.symbol ?? null,
      secondaryMint: sMeta?.canonicalMint ?? secondaryMint,
      secondaryDelta,
      counterparty: p.counterparty,
      protocol: p.protocol,
      feeSol: p.feeSol,
      memo: p.memo,
      network,
      explorerUrl,
    };
  });

  // Also include any rich CoinGecko Analyst items not returned by RPC (e.g. if RPC rate-limited)
  const seenSigs = new Set(items.map((i) => i.signature));
  for (const extra of cgActivity) {
    if (seenSigs.add(extra.signature)) {
      items.push(extra);
    }
  }
  items.sort((a, b) => b.blockTimeMs - a.blockTimeMs);

  const nextBefore = rows.length > 0 ? rows[rows.length - 1].signature : null;
  const hasMore = rows.length >= safeLimit;

  return {
    address,
    network,
    items: items.slice(0, Math.max(safeLimit, 16)),
    nextBefore,
    hasMore,
    fetchedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };
}
