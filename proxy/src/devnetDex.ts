import {
  address,
  getAddressDecoder,
  getAddressEncoder,
  getProgramDerivedAddress,
} from "@solana/kit";
import {
  fetchBatchLivePrices,
  fetchMarketOverview,
  fetchMultiTokenMetrics,
} from "./coingecko.js";
import { fetchJupiterQuote, type JupiterQuoteSummary } from "./jupiter.js";
import { getEnv } from "./runtimeEnv.js";

export const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";
export const SYSTEM_PROGRAM_ID = "11111111111111111111111111111111";
export const SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
export const ASSOCIATED_TOKEN_PROGRAM_ID = "ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL";
export const MEMO_PROGRAM_ID = "MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr";

const LAMPORTS_PER_SOL = 1_000_000_000n;
const MINT_ACCOUNT_SPACE = 82n;
const MINT_RENT_EXEMPT_LAMPORTS = 1_461_600n;
const VAULT_MIN_RESERVE_LAMPORTS = 50_000_000n; // Keep >= 0.05 SOL in vault for future mint rent
const FAUCET_DRIP_LAMPORTS = 250_000_000n; // 0.25 SOL fallback drip when public RPC airdrop 429s
const FAUCET_COOLDOWN_MS = 5 * 60 * 1_000;

// RFC 8410 PKCS#8 DER prefix for a raw 32-byte Ed25519 private seed
const ED25519_PKCS8_PREFIX = Uint8Array.from([
  0x30, 0x2e, 0x02, 0x01, 0x00, 0x30, 0x05, 0x06,
  0x03, 0x2b, 0x65, 0x70, 0x04, 0x22, 0x04, 0x20,
]);

interface VaultSigner {
  privateKey: CryptoKey;
  publicKeyBytes: Uint8Array;
  publicKeyBase58: string;
}

export interface DevnetMintResolution {
  devnetMint: string;
  mainnetMint: string;
  decimals: number;
}

interface RawInstruction {
  programId: string;
  accounts: Array<{ pubkey: string; isSigner: boolean; isWritable: boolean }>;
  data: Uint8Array;
}

let cachedVaultSeedTag: string | null = null;
let cachedVaultSigner: VaultSigner | null = null;
const mirrorToMainnetCache = new Map<string, DevnetMintResolution>();
const mainnetToMirrorCache = new Map<string, { devnetMint: string; seed: string }>();
const faucetCooldownByWallet = new Map<string, number>();

const CANONICAL_MIRROR_CATALOG: Array<{ mint: string; decimals: number }> = [
  { mint: "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", decimals: 6 }, // USDC
  { mint: "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", decimals: 6 }, // USDT
  { mint: "2u1tszSeqZ3qBWF3uNGPFc8TzMk2tdiwknnRMWGWjGWH", decimals: 6 }, // USDG
  { mint: "2b1kV6DkPAnxd5ixfnxCpjxmKwqjjaYmCZfHsFu24GXo", decimals: 6 }, // PYUSD
  { mint: "USDSwr9ApdHk5bvJKMjzff41FfuX8bSxdKcR81vTwcA", decimals: 6 }, // USDS
  { mint: "HzwqbKZw8HxMN6bF2yFZNrht3c2iXXzpKcFu7uBEDKtr", decimals: 6 }, // EURC
  { mint: "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So", decimals: 9 }, // mSOL
  { mint: "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", decimals: 9 }, // JitoSOL
  { mint: "bSo13r4TkiE4KumL71LsHTPpL2euBYLFx6h9HP3piy1", decimals: 9 }, // bSOL
  { mint: "jupSoLaHXQiZZTSfEWMTRRgpnyFm8f6sZdosWBjx93v", decimals: 9 }, // JupSOL
  { mint: "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", decimals: 6 }, // SKR
  { mint: "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", decimals: 6 }, // JUP
  { mint: "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", decimals: 5 }, // BONK
  { mint: "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", decimals: 6 }, // RAY
  { mint: "orcaEKTdK7LKz57vaAYr9QeNsVEPfiu6QeMU1kektZE", decimals: 6 }, // ORCA
  { mint: "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL", decimals: 9 }, // JTO
  { mint: "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3", decimals: 6 }, // PYTH
  { mint: "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", decimals: 6 }, // WIF
  { mint: "2zMMhcVQEXDtdEjfvsFS7oL7H13fA26zK1zQ8E7Zpump", decimals: 6 }, // PENGU
  { mint: "6p6xgHyF7AeE6TZkSmFsko444wqoP15icUSqi2jfGiPN", decimals: 6 }, // TRUMP
  { mint: "rndrizKT3MK1iimdxRdWabcF7Zg7AR5T4nud4EkHBof", decimals: 8 }, // RENDER
  { mint: "hntyVP6YFm1Hg25TN9WGLqM12b8TQmcknKrdu1oxWux", decimals: 8 }, // HNT
  { mint: "7GCihgDB8fe6KNjn2MYtkzZcRjQy3t9GHdC8uHYmW2hr", decimals: 9 }, // POPCAT
  { mint: "9BB6NFEcjBCtnNLFko2FqVQBq8HHM13kCyYcdQbgpump", decimals: 6 }, // FARTCOIN
  { mint: "MEW1gQWJ3nEXg2qgERiKu7FAFj79PHvQVREQUzScPP5", decimals: 5 }, // MEW
  { mint: "KMNo3nJsBXfcpJTVhZcXLW7RmTwTt4GVFE7suUBo9sS", decimals: 6 }, // KMNO
  { mint: "DriFtupJYLTosbwoN8koMbEYSx54aFAVLddWsbksjwg7", decimals: 6 }, // DRIFT
  { mint: "3NZ9JMVBmGAqocybic2c7LQCJScmgsAZ6vQqTDzcqmJh", decimals: 8 }, // WBTC
  { mint: "cbbtcf3aa214zXHbiAZQwf4122FBYbraNdFqgw4iMij", decimals: 8 }, // cbBTC
  { mint: "7vfCXTUXx5WJV5JADk17DUJ4ksgau7utNKj4b963voxs", decimals: 8 }, // WETH
];

let canonicalReverseIndexVault: string | null = null;
let canonicalReverseIndex: Map<string, DevnetMintResolution> | null = null;

async function getCanonicalV2ReverseIndex(vaultPubkey: string): Promise<Map<string, DevnetMintResolution>> {
  if (canonicalReverseIndex && canonicalReverseIndexVault === vaultPubkey) {
    return canonicalReverseIndex;
  }
  const map = new Map<string, DevnetMintResolution>();
  await Promise.all(
    CANONICAL_MIRROR_CATALOG.map(async (entry) => {
      const derived = await deriveDevnetMirrorMint(entry.mint, vaultPubkey);
      map.set(derived.devnetMint, {
        devnetMint: derived.devnetMint,
        mainnetMint: entry.mint,
        decimals: entry.decimals,
      });
    })
  );
  canonicalReverseIndexVault = vaultPubkey;
  canonicalReverseIndex = map;
  return map;
}

export function getDevnetRpcUrls(): string[] {
  const custom = getEnv("SOLANA_RPC_URL")?.trim();
  const list: string[] = [];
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

function bytesToBase64(bytes: Uint8Array): string {
  let bin = "";
  for (let i = 0; i < bytes.length; i++) {
    bin += String.fromCharCode(bytes[i]!);
  }
  return btoa(bin);
}

export function base64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

function base64UrlToBytes(b64u: string): Uint8Array {
  const padded = b64u.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((b64u.length + 3) % 4);
  return base64ToBytes(padded);
}

function bytesToHex(bytes: Uint8Array): string {
  let out = "";
  for (let i = 0; i < bytes.length; i++) {
    out += bytes[i]!.toString(16).padStart(2, "0");
  }
  return out;
}

export function encodePubkey(base58Addr: string): Uint8Array {
  return new Uint8Array(getAddressEncoder().encode(address(base58Addr)));
}

export function decodePubkey(bytes32: Uint8Array): string {
  return String(getAddressDecoder().decode(bytes32));
}

function writeU32LE(buf: Uint8Array, offset: number, val: number): void {
  const view = new DataView(buf.buffer, buf.byteOffset, buf.byteLength);
  view.setUint32(offset, val >>> 0, true);
}

function writeU64LE(buf: Uint8Array, offset: number, val: bigint): void {
  const view = new DataView(buf.buffer, buf.byteOffset, buf.byteLength);
  view.setBigUint64(offset, val, true);
}

function encodeCompactU16(len: number): Uint8Array {
  const out: number[] = [];
  let rem = len >>> 0;
  while (true) {
    let elem = rem & 0x7f;
    rem >>>= 7;
    if (rem === 0) {
      out.push(elem);
      break;
    } else {
      elem |= 0x80;
      out.push(elem);
    }
  }
  return Uint8Array.from(out);
}

function concatBytes(chunks: Uint8Array[]): Uint8Array {
  const total = chunks.reduce((acc, c) => acc + c.length, 0);
  const out = new Uint8Array(total);
  let pos = 0;
  for (const c of chunks) {
    out.set(c, pos);
    pos += c.length;
  }
  return out;
}

async function devnetRpcCall<T>(method: string, params: unknown[]): Promise<T> {
  let lastErr: unknown;
  for (const rpcUrl of getDevnetRpcUrls()) {
    for (let attempt = 0; attempt < 2; attempt++) {
      try {
        const res = await fetch(rpcUrl, {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            Accept: "application/json",
            "User-Agent": "VIGIL-Seeker-Android/1.0",
          },
          body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
          signal: AbortSignal.timeout(10_000),
        });
        if (res.status === 429 && attempt === 0) {
          await new Promise((r) => setTimeout(r, 350));
          continue;
        }
        if (!res.ok) throw new Error(`Devnet RPC HTTP ${res.status}`);
        const json = (await res.json()) as { result?: T; error?: { message?: string } };
        if (json.error) throw new Error(json.error.message ?? "Devnet RPC error");
        return json.result as T;
      } catch (err) {
        lastErr = err;
        break;
      }
    }
  }
  throw lastErr instanceof Error ? lastErr : new Error("Devnet RPC unavailable");
}

/**
 * Deterministically derives the VIGIL Devnet Liquidity Pool & Mint Authority Ed25519 keypair.
 * Uses Worker secret entropy in production while remaining deterministic across all edge isolates.
 */
export async function getDevnetVaultSigner(explicitSecret?: string): Promise<VaultSigner> {
  const entropy = (explicitSecret ?? getEnv("COINGECKO_API_KEY") ?? "vigil-devnet-public-sandbox").trim();
  const seedTag = `vigil-seeker-devnet-amm-vault-v1:${entropy}`;
  if (cachedVaultSigner && cachedVaultSeedTag === seedTag) {
    return cachedVaultSigner;
  }
  const seedBytes = new Uint8Array(
    await crypto.subtle.digest("SHA-256", new TextEncoder().encode(seedTag))
  );
  const pkcs8 = new Uint8Array(48);
  pkcs8.set(ED25519_PKCS8_PREFIX, 0);
  pkcs8.set(seedBytes, 16);

  const privateKey = await crypto.subtle.importKey(
    "pkcs8",
    pkcs8,
    { name: "Ed25519" },
    true,
    ["sign"]
  );
  const jwk = (await crypto.subtle.exportKey("jwk", privateKey)) as { x?: string };
  if (!jwk.x) {
    throw new Error("WebCrypto Ed25519 JWK export missing public key x");
  }
  const publicKeyBytes = base64UrlToBytes(jwk.x);
  const publicKeyBase58 = decodePubkey(publicKeyBytes);

  cachedVaultSeedTag = seedTag;
  cachedVaultSigner = { privateKey, publicKeyBytes, publicKeyBase58 };
  return cachedVaultSigner;
}

/**
 * Derives a stateless, collision-free deterministic Devnet SPL Mint address for any Mainnet Solana token
 * using Solana's `Pubkey::create_with_seed(vaultPubkey, seed24Hex, SPL_TOKEN_PROGRAM_ID)`.
 */
export async function deriveDevnetMirrorMint(
  mainnetMint: string,
  explicitVaultPubkey?: string
): Promise<{ devnetMint: string; seed: string }> {
  const cleanMainnet = mainnetMint.trim();
  const vaultPubkey = explicitVaultPubkey ?? (await getDevnetVaultSigner()).publicKeyBase58;
  const cacheKey = `${vaultPubkey}:${cleanMainnet}`;
  const hit = mainnetToMirrorCache.get(cacheKey);
  if (hit) return hit;

  const digest = new Uint8Array(
    await crypto.subtle.digest(
      "SHA-256",
      new TextEncoder().encode(`vigil-devnet-mint-v1:${cleanMainnet}`)
    )
  );
  // 12 bytes = 24 lowercase hex chars (v2 prefix: freeze-free SPL Mint, <= 32-byte create_with_seed max)
  const seed = `v2:${bytesToHex(digest.slice(0, 12))}`;
  const baseBytes = encodePubkey(vaultPubkey);
  const seedBytes = new TextEncoder().encode(seed);
  const ownerBytes = encodePubkey(SPL_TOKEN_PROGRAM_ID);

  const derivedBytes = new Uint8Array(
    await crypto.subtle.digest(
      "SHA-256",
      concatBytes([baseBytes, seedBytes, ownerBytes]) as BufferSource
    )
  );
  const devnetMint = decodePubkey(derivedBytes);
  const entry = { devnetMint, seed };
  mainnetToMirrorCache.set(cacheKey, entry);
  return entry;
}

export async function deriveAssociatedTokenAccount(
  ownerWallet: string,
  mintAddress: string,
  tokenProgramId = SPL_TOKEN_PROGRAM_ID
): Promise<string> {
  const encoder = getAddressEncoder();
  const [ata] = await getProgramDerivedAddress({
    programAddress: address(ASSOCIATED_TOKEN_PROGRAM_ID),
    seeds: [
      encoder.encode(address(ownerWallet)),
      encoder.encode(address(tokenProgramId)),
      encoder.encode(address(mintAddress)),
    ],
  });
  return String(ata);
}

/**
 * Encodes an 82-byte SPL Mint state diagnostic parser:
 * If `is_initialized === 1`, `mint_authority_option === 1`, `mint_authority === vaultPubkey`,
 * and `freeze_authority_option === 1`, recovers the exact 32-byte canonical `mainnetMint` stored
 * in `bytes[50..82]` with zero external database!
 */
export function parseDevnetMirrorMintAccountData(
  rawData: Uint8Array,
  devnetMint: string,
  expectedVaultPubkey: string
): DevnetMintResolution | null {
  if (rawData.length < 82) return null;
  const view = new DataView(rawData.buffer, rawData.byteOffset, rawData.byteLength);
  const mintAuthOpt = view.getUint32(0, true);
  const decimals = rawData[44] ?? 6;
  const isInitialized = rawData[45] ?? 0;
  const freezeAuthOpt = view.getUint32(46, true);
  if (isInitialized !== 1 || mintAuthOpt !== 1 || freezeAuthOpt !== 1) {
    return null;
  }
  const mintAuth = decodePubkey(rawData.slice(4, 36));
  if (mintAuth !== expectedVaultPubkey) {
    return null;
  }
  const mainnetMint = decodePubkey(rawData.slice(50, 82));
  return { devnetMint, mainnetMint, decimals };
}

export function parseDevnetMirrorMemo(
  memoText: string | null | undefined,
  expectedDevnetMint: string
): string | null {
  if (!memoText) return null;
  const re = /VIGIL_M2:([1-9A-HJ-NP-Za-km-z]{32,44}):([1-9A-HJ-NP-Za-km-z]{32,44})/g;
  let match: RegExpExecArray | null;
  while ((match = re.exec(memoText)) !== null) {
    if (match[1] === expectedDevnetMint && match[2]) {
      return match[2];
    }
  }
  return null;
}

export function ixMemo(text: string): RawInstruction {
  return {
    programId: MEMO_PROGRAM_ID,
    accounts: [],
    data: new TextEncoder().encode(text),
  };
}

/**
 * Batch-resolves any on-chain Devnet SPL Mint addresses back to their canonical Mainnet mints.
 * Supports:
 *   1. In-memory cache & canonical v2 reverse index
 *   2. Legacy v1 mirrors (mainnetMint stored in freezeAuthority)
 *   3. Freeze-free v2 mirrors for ANY of 1,000,000+ Solana tokens via on-chain SPL Memo (`VIGIL_M2:<devnet>:<mainnet>`)
 */
export async function resolveDevnetMirrorMints(
  candidateDevnetMints: string[]
): Promise<Map<string, DevnetMintResolution>> {
  const out = new Map<string, DevnetMintResolution>();
  const uncached: string[] = [];
  for (const m of candidateDevnetMints) {
    const clean = m.trim();
    if (!clean || clean === NATIVE_SOL_MINT) continue;
    const hit = mirrorToMainnetCache.get(clean);
    if (hit) {
      out.set(clean, hit);
    } else if (!uncached.includes(clean)) {
      uncached.push(clean);
    }
  }
  if (uncached.length === 0) return out;

  const vault = await getDevnetVaultSigner();
  const reverseIdx = await getCanonicalV2ReverseIndex(vault.publicKeyBase58);
  const stillUnresolved: string[] = [];
  for (const devMint of uncached) {
    const known = reverseIdx.get(devMint);
    if (known) {
      mirrorToMainnetCache.set(devMint, known);
      out.set(devMint, known);
    } else {
      stillUnresolved.push(devMint);
    }
  }
  if (stillUnresolved.length === 0) return out;

  const v2MemoCandidates: Array<{ devMint: string; decimals: number }> = [];

  for (let offset = 0; offset < stillUnresolved.length; offset += 50) {
    const chunk = stillUnresolved.slice(offset, offset + 50);
    const res = await devnetRpcCall<{
      value: Array<{ owner?: string; data?: [string, string] } | null>;
    }>("getMultipleAccounts", [chunk, { encoding: "base64", commitment: "confirmed" }]).catch(
      () => null
    );
    const vals = res?.value ?? [];
    for (let i = 0; i < chunk.length; i++) {
      const acc = vals[i];
      const b64 = acc?.data?.[0];
      if (!acc || acc.owner !== SPL_TOKEN_PROGRAM_ID || !b64) continue;
      const rawBytes = base64ToBytes(b64);
      const parsed = parseDevnetMirrorMintAccountData(
        rawBytes,
        chunk[i]!,
        vault.publicKeyBase58
      );
      if (parsed) {
        mirrorToMainnetCache.set(parsed.devnetMint, parsed);
        out.set(parsed.devnetMint, parsed);
      } else if (rawBytes.length >= 82) {
        // Check if this is a freeze-free v2 VIGIL vault mirror mint (`mintAuthority === vault`, `freezeAuthority === null`)
        const view = new DataView(rawBytes.buffer, rawBytes.byteOffset, rawBytes.byteLength);
        const mintAuthOpt = view.getUint32(0, true);
        const decimals = rawBytes[44] ?? 6;
        const isInitialized = rawBytes[45] ?? 0;
        if (isInitialized === 1 && mintAuthOpt === 1) {
          const mintAuth = decodePubkey(rawBytes.slice(4, 36));
          if (mintAuth === vault.publicKeyBase58) {
            v2MemoCandidates.push({ devMint: chunk[i]!, decimals });
          }
        }
      }
    }
  }

  // Tier 3: Resolve freeze-free v2 mirrors for ANY arbitrary token via on-chain SPL Memo in getSignaturesForAddress
  for (const { devMint, decimals } of v2MemoCandidates.slice(0, 8)) {
    const sigs = await devnetRpcCall<Array<{ memo?: string | null }>>("getSignaturesForAddress", [
      devMint,
      { limit: 5, commitment: "confirmed" },
    ]).catch(() => []);
    for (const s of sigs) {
      const mainnetMint = parseDevnetMirrorMemo(s.memo, devMint);
      if (mainnetMint) {
        const entry: DevnetMintResolution = { devnetMint: devMint, mainnetMint, decimals };
        mirrorToMainnetCache.set(devMint, entry);
        out.set(devMint, entry);
        break;
      }
    }
  }

  return out;
}

// ---- Exact Wire-Format Solana Instruction Builders ----

export function ixSystemTransfer(fromPubkey: string, toPubkey: string, lamports: bigint): RawInstruction {
  const data = new Uint8Array(12);
  writeU32LE(data, 0, 2); // SystemInstruction::Transfer = 2
  writeU64LE(data, 4, lamports);
  return {
    programId: SYSTEM_PROGRAM_ID,
    accounts: [
      { pubkey: fromPubkey, isSigner: true, isWritable: true },
      { pubkey: toPubkey, isSigner: false, isWritable: true },
    ],
    data,
  };
}

export function ixCreateAccountWithSeed(params: {
  fundingPubkey: string;
  createdPubkey: string;
  basePubkey: string;
  seed: string;
  lamports: bigint;
  space: bigint;
  ownerProgramId: string;
}): RawInstruction {
  const seedBytes = new TextEncoder().encode(params.seed);
  const data = new Uint8Array(4 + 32 + 8 + seedBytes.length + 8 + 8 + 32);
  let pos = 0;
  writeU32LE(data, pos, 3); // SystemInstruction::CreateAccountWithSeed = 3
  pos += 4;
  data.set(encodePubkey(params.basePubkey), pos);
  pos += 32;
  writeU64LE(data, pos, BigInt(seedBytes.length));
  pos += 8;
  data.set(seedBytes, pos);
  pos += seedBytes.length;
  writeU64LE(data, pos, params.lamports);
  pos += 8;
  writeU64LE(data, pos, params.space);
  pos += 8;
  data.set(encodePubkey(params.ownerProgramId), pos);

  const accounts: RawInstruction["accounts"] = [
    { pubkey: params.fundingPubkey, isSigner: true, isWritable: true },
    { pubkey: params.createdPubkey, isSigner: false, isWritable: true },
  ];
  if (params.basePubkey !== params.fundingPubkey) {
    accounts.push({ pubkey: params.basePubkey, isSigner: true, isWritable: false });
  }
  return {
    programId: SYSTEM_PROGRAM_ID,
    accounts,
    data,
  };
}

export function ixInitializeMint2(params: {
  mintPubkey: string;
  decimals: number;
  mintAuthorityPubkey: string;
  freezeAuthorityMainnetMint?: string | null;
}): RawInstruction {
  const freezeAuth = params.freezeAuthorityMainnetMint?.trim() || null;
  const data = new Uint8Array(freezeAuth ? 67 : 35);
  data[0] = 20; // TokenInstruction::InitializeMint2 = 20
  data[1] = params.decimals & 0xff;
  data.set(encodePubkey(params.mintAuthorityPubkey), 2);
  if (freezeAuth) {
    data[34] = 1; // COption::Some
    data.set(encodePubkey(freezeAuth), 35);
  } else {
    data[34] = 0; // COption::None — zero freeze authority (avoids wallet freeze warnings)
  }
  return {
    programId: SPL_TOKEN_PROGRAM_ID,
    accounts: [{ pubkey: params.mintPubkey, isSigner: false, isWritable: true }],
    data,
  };
}

export function ixCreateAssociatedTokenAccountIdempotent(params: {
  payerPubkey: string;
  ataPubkey: string;
  ownerPubkey: string;
  mintPubkey: string;
}): RawInstruction {
  return {
    programId: ASSOCIATED_TOKEN_PROGRAM_ID,
    accounts: [
      { pubkey: params.payerPubkey, isSigner: true, isWritable: true },
      { pubkey: params.ataPubkey, isSigner: false, isWritable: true },
      { pubkey: params.ownerPubkey, isSigner: false, isWritable: false },
      { pubkey: params.mintPubkey, isSigner: false, isWritable: false },
      { pubkey: SYSTEM_PROGRAM_ID, isSigner: false, isWritable: false },
      { pubkey: SPL_TOKEN_PROGRAM_ID, isSigner: false, isWritable: false },
    ],
    data: Uint8Array.from([1]), // CreateIdempotent = 1
  };
}

export function ixMintTo(params: {
  mintPubkey: string;
  destinationAta: string;
  mintAuthorityPubkey: string;
  amountRaw: bigint;
}): RawInstruction {
  const data = new Uint8Array(9);
  data[0] = 7; // TokenInstruction::MintTo = 7
  writeU64LE(data, 1, params.amountRaw);
  return {
    programId: SPL_TOKEN_PROGRAM_ID,
    accounts: [
      { pubkey: params.mintPubkey, isSigner: false, isWritable: true },
      { pubkey: params.destinationAta, isSigner: false, isWritable: true },
      { pubkey: params.mintAuthorityPubkey, isSigner: true, isWritable: false },
    ],
    data,
  };
}

export function ixBurn(params: {
  sourceAta: string;
  mintPubkey: string;
  ownerPubkey: string;
  amountRaw: bigint;
}): RawInstruction {
  const data = new Uint8Array(9);
  data[0] = 8; // TokenInstruction::Burn = 8
  writeU64LE(data, 1, params.amountRaw);
  return {
    programId: SPL_TOKEN_PROGRAM_ID,
    accounts: [
      { pubkey: params.sourceAta, isSigner: false, isWritable: true },
      { pubkey: params.mintPubkey, isSigner: false, isWritable: true },
      { pubkey: params.ownerPubkey, isSigner: true, isWritable: false },
    ],
    data,
  };
}

/**
 * Compiles a legacy Solana Message and partially signs it with [coSigners] (e.g. `devnetVault`),
 * leaving `feePayer` (slot 0) empty (`0x00 * 64`) for the user's Android MWA wallet to sign & broadcast.
 */
export async function compileLegacyTransaction(params: {
  feePayer: string;
  recentBlockhash: string;
  instructions: RawInstruction[];
  coSigners: VaultSigner[];
  feePayerSigner?: VaultSigner; // Only set for pure server-side Vault faucet transfer
}): Promise<{ transactionBase64: string; messageBytes: Uint8Array; accountKeys: string[] }> {
  const metaMap = new Map<string, { isSigner: boolean; isWritable: boolean }>();
  metaMap.set(params.feePayer, { isSigner: true, isWritable: true });

  for (const ix of params.instructions) {
    if (!metaMap.has(ix.programId)) {
      metaMap.set(ix.programId, { isSigner: false, isWritable: false });
    }
    for (const acc of ix.accounts) {
      const prev = metaMap.get(acc.pubkey);
      if (prev) {
        prev.isSigner = prev.isSigner || acc.isSigner;
        prev.isWritable = prev.isWritable || acc.isWritable;
      } else {
        metaMap.set(acc.pubkey, { isSigner: acc.isSigner, isWritable: acc.isWritable });
      }
    }
  }

  const writableSigners: string[] = [params.feePayer];
  const readonlySigners: string[] = [];
  const writableNonSigners: string[] = [];
  const readonlyNonSigners: string[] = [];

  for (const [pk, m] of metaMap.entries()) {
    if (pk === params.feePayer) continue;
    if (m.isSigner && m.isWritable) writableSigners.push(pk);
    else if (m.isSigner) readonlySigners.push(pk);
    else if (m.isWritable) writableNonSigners.push(pk);
    else readonlyNonSigners.push(pk);
  }

  const accountKeys = [
    ...writableSigners,
    ...readonlySigners,
    ...writableNonSigners,
    ...readonlyNonSigners,
  ];
  const keyIndex = new Map<string, number>();
  accountKeys.forEach((k, idx) => keyIndex.set(k, idx));

  const numRequiredSignatures = writableSigners.length + readonlySigners.length;
  const numReadonlySignedAccounts = readonlySigners.length;
  const numReadonlyUnsignedAccounts = readonlyNonSigners.length;

  const header = Uint8Array.from([
    numRequiredSignatures,
    numReadonlySignedAccounts,
    numReadonlyUnsignedAccounts,
  ]);
  const encodedKeys = concatBytes([
    encodeCompactU16(accountKeys.length),
    ...accountKeys.map((k) => encodePubkey(k)),
  ]);
  const blockhashBytes = encodePubkey(params.recentBlockhash);

  const compiledIxs = params.instructions.map((ix) => {
    const progIdx = keyIndex.get(ix.programId);
    if (progIdx === undefined) throw new Error(`Missing programId ${ix.programId}`);
    const accIndices = Uint8Array.from(
      ix.accounts.map((a) => {
        const idx = keyIndex.get(a.pubkey);
        if (idx === undefined) throw new Error(`Missing account ${a.pubkey}`);
        return idx;
      })
    );
    return concatBytes([
      Uint8Array.from([progIdx]),
      encodeCompactU16(accIndices.length),
      accIndices,
      encodeCompactU16(ix.data.length),
      ix.data,
    ]);
  });

  const messageBytes = concatBytes([
    header,
    encodedKeys,
    blockhashBytes,
    encodeCompactU16(compiledIxs.length),
    ...compiledIxs,
  ]);

  const signerByPubkey = new Map<string, VaultSigner>();
  for (const s of params.coSigners) signerByPubkey.set(s.publicKeyBase58, s);
  if (params.feePayerSigner) {
    signerByPubkey.set(params.feePayerSigner.publicKeyBase58, params.feePayerSigner);
  }

  const sigChunks: Uint8Array[] = [encodeCompactU16(numRequiredSignatures)];
  for (let i = 0; i < numRequiredSignatures; i++) {
    const pk = accountKeys[i]!;
    const signer = signerByPubkey.get(pk);
    if (signer) {
      const sigBuf = await crypto.subtle.sign(
        "Ed25519",
        signer.privateKey,
        messageBytes as BufferSource
      );
      sigChunks.push(new Uint8Array(sigBuf));
    } else {
      sigChunks.push(new Uint8Array(64)); // 0x00 placeholder for user MWA wallet signature
    }
  }

  const wireTx = concatBytes([...sigChunks, messageBytes]);
  if (wireTx.length > 1232) {
    throw new Error(`Devnet transaction exceeds 1232-byte MTU (${wireTx.length} bytes)`);
  }
  return {
    transactionBase64: bytesToBase64(wireTx),
    messageBytes,
    accountKeys,
  };
}

// ---- Devnet Vault Liquidity Auto-Topup & Faucet Fallback ----

export async function ensureDevnetVaultFunded(minNeededLamports = 200_000_000n): Promise<bigint> {
  const vault = await getDevnetVaultSigner();
  const balRes = await devnetRpcCall<{ value: number }>("getBalance", [
    vault.publicKeyBase58,
    { commitment: "confirmed" },
  ]).catch(() => ({ value: 0 }));
  let current = BigInt(balRes?.value ?? 0);
  if (current >= minNeededLamports) {
    return current;
  }

  // Attempt Devnet RPC airdrop (2 SOL, falling back to 1 SOL)
  for (const dropLamports of [2_000_000_000, 1_000_000_000]) {
    try {
      const sig = await devnetRpcCall<string>("requestAirdrop", [
        vault.publicKeyBase58,
        dropLamports,
      ]);
      if (sig) {
        for (let poll = 0; poll < 8; poll++) {
          await new Promise((r) => setTimeout(r, 500));
          const nextBal = await devnetRpcCall<{ value: number }>("getBalance", [
            vault.publicKeyBase58,
            { commitment: "confirmed" },
          ]).catch(() => null);
          if (nextBal && BigInt(nextBal.value) > current) {
            current = BigInt(nextBal.value);
            break;
          }
        }
        if (current >= minNeededLamports) break;
      }
    } catch {
      // Continue to fallback size or return current reserve
    }
  }
  return current;
}

export async function requestDevnetSolFaucet(recipientWallet: string): Promise<{
  ok: boolean;
  amountSol: number;
  signature: string;
  source: "rpc_airdrop" | "vigil_vault";
}> {
  const cleanRecipient = recipientWallet.trim();
  // 1. Try direct Devnet RPC 1 SOL airdrop from Worker edge IP first
  try {
    const sig = await devnetRpcCall<string>("requestAirdrop", [cleanRecipient, 1_000_000_000]);
    if (sig && sig.length >= 40) {
      return {
        ok: true,
        amountSol: 1.0,
        signature: sig,
        source: "rpc_airdrop",
      };
    }
  } catch {
    // Public Devnet faucet rate-limited; fall back to VIGIL Devnet Vault reserve below
  }

  // 2. Fallback: drip 0.25 Devnet SOL directly from VIGIL Devnet Liquidity Vault
  const now = Date.now();
  const lastDrip = faucetCooldownByWallet.get(cleanRecipient) ?? 0;
  if (now - lastDrip < FAUCET_COOLDOWN_MS) {
    const waitSec = Math.ceil((FAUCET_COOLDOWN_MS - (now - lastDrip)) / 1000);
    throw new Error(`Devnet faucet cooldown active (${waitSec}s remaining)`);
  }

  const vault = await getDevnetVaultSigner();
  const vaultLamports = await ensureDevnetVaultFunded(FAUCET_DRIP_LAMPORTS + VAULT_MIN_RESERVE_LAMPORTS);
  if (vaultLamports < FAUCET_DRIP_LAMPORTS + VAULT_MIN_RESERVE_LAMPORTS) {
    throw new Error("Public Solana Devnet faucet is temporarily rate-limited");
  }

  const bh = await devnetRpcCall<{ value: { blockhash: string } }>("getLatestBlockhash", [
    { commitment: "confirmed" },
  ]);
  const built = await compileLegacyTransaction({
    feePayer: vault.publicKeyBase58,
    recentBlockhash: bh.value.blockhash,
    instructions: [ixSystemTransfer(vault.publicKeyBase58, cleanRecipient, FAUCET_DRIP_LAMPORTS)],
    coSigners: [],
    feePayerSigner: vault,
  });

  const sig = await devnetRpcCall<string>("sendTransaction", [
    built.transactionBase64,
    { encoding: "base64", preflightCommitment: "confirmed" },
  ]);
  faucetCooldownByWallet.set(cleanRecipient, now);
  return {
    ok: true,
    amountSol: Number(FAUCET_DRIP_LAMPORTS) / 1_000_000_000,
    signature: sig,
    source: "vigil_vault",
  };
}

// ---- Live CoinGecko + Jupiter-Backed Devnet Swap Quote & Real Transaction Builder ----

async function resolveCanonicalTokenForDevnetQuote(mintOrMirror: string): Promise<{
  mainnetMint: string;
  devnetMint: string;
  seed: string;
  decimals: number;
  priceUsd: number;
  solPriceUsd: number;
}> {
  const clean = mintOrMirror.trim();
  const mirrorMap = await resolveDevnetMirrorMints([clean]);
  const resolvedMainnet = mirrorMap.get(clean)?.mainnetMint ?? clean;

  const [marketRes, metricsMap, batchLive, mirrorInfo] = await Promise.all([
    fetchMarketOverview(),
    fetchMultiTokenMetrics([resolvedMainnet]),
    fetchBatchLivePrices([resolvedMainnet]).catch(() => ({
      prices: {} as Record<string, { priceUsd: number; change24h: number | null }>,
    })),
    deriveDevnetMirrorMint(resolvedMainnet),
  ]);

  const metric = metricsMap.get(resolvedMainnet);
  const liveP = batchLive.prices?.[resolvedMainnet]?.priceUsd;
  const priceUsd =
    (typeof liveP === "number" && Number.isFinite(liveP) && liveP > 0 ? liveP : null) ??
    (metric && metric.priceUsd > 0 ? metric.priceUsd : 0);
  const decimals = mirrorMap.get(clean)?.decimals ?? metric?.decimals ?? 6;
  const solPriceUsd = marketRes.data.solPriceUsd > 0 ? marketRes.data.solPriceUsd : 140;

  return {
    mainnetMint: resolvedMainnet,
    devnetMint: mirrorInfo.devnetMint,
    seed: mirrorInfo.seed,
    decimals,
    priceUsd,
    solPriceUsd,
  };
}

export async function fetchDevnetSwapQuote(params: {
  inputMint: string;
  outputMint: string;
  amountRaw: string;
  slippageBps: number;
}): Promise<JupiterQuoteSummary> {
  const safeSlippage = Math.min(1500, Math.max(10, Math.round(params.slippageBps)));
  const isBuy = params.inputMint === NATIVE_SOL_MINT;
  const isSell = params.outputMint === NATIVE_SOL_MINT;
  if (params.inputMint === params.outputMint) {
    throw new Error("Select two different tokens to swap");
  }

  // Full SPL -> SPL Devnet Mirror Swap (e.g. USDC -> JUP, BONK -> USDC, JUP -> SKR)
  if (!isBuy && !isSell) {
    const [inInfo, outInfo, vault] = await Promise.all([
      resolveCanonicalTokenForDevnetQuote(params.inputMint),
      resolveCanonicalTokenForDevnetQuote(params.outputMint),
      getDevnetVaultSigner(),
    ]);
    if (inInfo.mainnetMint === outInfo.mainnetMint) {
      throw new Error("Select two different tokens to swap");
    }

    let outAmountStr = "0";
    let priceImpactStr = "0.14";
    let routeLabels = ["VIGIL Devnet Pool"];

    try {
      const jup = await fetchJupiterQuote({
        inputMint: inInfo.mainnetMint,
        outputMint: outInfo.mainnetMint,
        amountLamports: params.amountRaw,
        slippageBps: safeSlippage,
      });
      if (/^\d+$/.test(jup.outAmount) && BigInt(jup.outAmount) > 0n) {
        outAmountStr = jup.outAmount;
        const rawImpact = Math.abs(Number(jup.priceImpactPct) || 0);
        priceImpactStr = rawImpact > 0 ? String(Number(rawImpact.toFixed(4))) : "0.10";
        const upstream = jup.routeLabels[0];
        routeLabels = upstream ? [`VIGIL Devnet Pool (${upstream} rate)`] : ["VIGIL Devnet Pool"];
      }
    } catch {
      // Fall back to live CoinGecko USD ratio below
    }

    if (outAmountStr === "0") {
      if (inInfo.priceUsd <= 0 || outInfo.priceUsd <= 0) {
        throw new Error("Live CoinGecko market price unavailable for this token pair");
      }
      const inUi = Number(BigInt(params.amountRaw)) / Math.pow(10, inInfo.decimals);
      const usdVal = inUi * inInfo.priceUsd * 0.9985;
      const outUi = usdVal / outInfo.priceUsd;
      const outRaw = BigInt(Math.max(1, Math.floor(outUi * Math.pow(10, outInfo.decimals))));
      outAmountStr = outRaw.toString();
      routeLabels = ["VIGIL Devnet Pool (CoinGecko rate)"];
    }

    const rawQuote: Record<string, unknown> = {
      cluster: "devnet",
      swapKind: "spl_to_spl",
      isBuy: false,
      inputMint: inInfo.mainnetMint,
      outputMint: outInfo.mainnetMint,
      inMainnetMint: inInfo.mainnetMint,
      inDevnetMint: inInfo.devnetMint,
      inTokenDecimals: inInfo.decimals,
      outMainnetMint: outInfo.mainnetMint,
      outDevnetMint: outInfo.devnetMint,
      outDevnetMintSeed: outInfo.seed,
      outTokenDecimals: outInfo.decimals,
      mainnetMint: outInfo.mainnetMint,
      devnetMint: outInfo.devnetMint,
      devnetMintSeed: outInfo.seed,
      tokenDecimals: outInfo.decimals,
      vaultPublicKey: vault.publicKeyBase58,
      inAmount: params.amountRaw,
      outAmount: outAmountStr,
      priceImpactPct: priceImpactStr,
      slippageBps: safeSlippage,
      routeLabels,
    };

    return {
      inputMint: inInfo.mainnetMint,
      outputMint: outInfo.mainnetMint,
      inAmount: params.amountRaw,
      outAmount: outAmountStr,
      priceImpactPct: priceImpactStr,
      slippageBps: safeSlippage,
      routeLabels,
      rawQuote,
    };
  }

  const rawTokenMint = isBuy ? params.outputMint : params.inputMint;
  const tokenInfo = await resolveCanonicalTokenForDevnetQuote(rawTokenMint);
  const canonicalInput = isBuy ? NATIVE_SOL_MINT : tokenInfo.mainnetMint;
  const canonicalOutput = isBuy ? tokenInfo.mainnetMint : NATIVE_SOL_MINT;

  // Prefer live Mainnet Jupiter quote rate when a liquid DEX route exists; fall back to live CoinGecko USD price
  let outAmountStr = "0";
  let priceImpactStr = "0.12";
  let routeLabels = ["VIGIL Devnet Pool"];

  try {
    const jup = await fetchJupiterQuote({
      inputMint: canonicalInput,
      outputMint: canonicalOutput,
      amountLamports: params.amountRaw,
      slippageBps: safeSlippage,
    });
    if (/^\d+$/.test(jup.outAmount) && BigInt(jup.outAmount) > 0n) {
      outAmountStr = jup.outAmount;
      const rawImpact = Math.abs(Number(jup.priceImpactPct) || 0);
      priceImpactStr = rawImpact > 0 ? String(Number(rawImpact.toFixed(4))) : "0.08";
      const upstream = jup.routeLabels[0];
      routeLabels = upstream ? [`VIGIL Devnet Pool (${upstream} rate)`] : ["VIGIL Devnet Pool"];
    }
  } catch {
    // Fallback to live CoinGecko market price below
  }

  if (outAmountStr === "0") {
    if (tokenInfo.priceUsd <= 0 || tokenInfo.solPriceUsd <= 0) {
      throw new Error("Live CoinGecko market price unavailable for this token");
    }
    const inBig = BigInt(params.amountRaw);
    const scale = Math.pow(10, tokenInfo.decimals);
    if (isBuy) {
      const solUi = Number(inBig) / Number(LAMPORTS_PER_SOL);
      const usdVal = solUi * tokenInfo.solPriceUsd * 0.9985; // 0.15% pool fee
      const outTokensUi = usdVal / tokenInfo.priceUsd;
      const outRaw = BigInt(Math.max(1, Math.floor(outTokensUi * scale)));
      outAmountStr = outRaw.toString();
    } else {
      const tokenUi = Number(inBig) / scale;
      const usdVal = tokenUi * tokenInfo.priceUsd * 0.9985;
      const outSolUi = usdVal / tokenInfo.solPriceUsd;
      const outLamports = BigInt(Math.max(1_000, Math.floor(outSolUi * Number(LAMPORTS_PER_SOL))));
      outAmountStr = outLamports.toString();
    }
    routeLabels = ["VIGIL Devnet Pool (CoinGecko rate)"];
  }

  const vault = await getDevnetVaultSigner();
  const rawQuote: Record<string, unknown> = {
    cluster: "devnet",
    isBuy,
    inputMint: canonicalInput,
    outputMint: canonicalOutput,
    mainnetMint: tokenInfo.mainnetMint,
    devnetMint: tokenInfo.devnetMint,
    devnetMintSeed: tokenInfo.seed,
    vaultPublicKey: vault.publicKeyBase58,
    tokenDecimals: tokenInfo.decimals,
    inAmount: params.amountRaw,
    outAmount: outAmountStr,
    priceImpactPct: priceImpactStr,
    slippageBps: safeSlippage,
    routeLabels,
  };

  return {
    inputMint: canonicalInput,
    outputMint: canonicalOutput,
    inAmount: params.amountRaw,
    outAmount: outAmountStr,
    priceImpactPct: priceImpactStr,
    slippageBps: safeSlippage,
    routeLabels,
    rawQuote,
  };
}

export interface ClientDevnetChainState {
  recentBlockhash: string;
  lastValidBlockHeight?: number;
  mintExists?: boolean;
  inMintExists?: boolean;
  outMintExists?: boolean;
  vaultLamports?: string;
}

export async function buildDevnetSwapTx(params: {
  quoteResponse: Record<string, unknown>;
  userPublicKey: string;
  clientDevnetState?: ClientDevnetChainState;
}): Promise<{
  swapTransaction: string;
  lastValidBlockHeight: number;
  devnetMint: string;
  mainnetMint: string;
  vaultPublicKey: string;
}> {
  const userWallet = params.userPublicKey.trim();
  const q = params.quoteResponse;
  const inputMint = String(q.inputMint ?? "");
  const outputMint = String(q.outputMint ?? "");
  const isBuy = inputMint === NATIVE_SOL_MINT;
  const isSell = outputMint === NATIVE_SOL_MINT;
  const isSplToSpl = q.swapKind === "spl_to_spl" || (!isBuy && !isSell);

  const inAmountRaw = BigInt(String(q.inAmount ?? "0"));
  const outAmountRaw = BigInt(String(q.outAmount ?? "0"));
  if (inAmountRaw <= 0n || outAmountRaw <= 0n) {
    throw new Error("Invalid Devnet swap amounts");
  }

  const vault = await getDevnetVaultSigner();

  if (isSplToSpl) {
    const inMainnetMint = String(q.inMainnetMint ?? inputMint).trim();
    const outMainnetMint = String(q.outMainnetMint ?? outputMint).trim();
    if (!inMainnetMint || !outMainnetMint || inMainnetMint === outMainnetMint) {
      throw new Error("Invalid Devnet SPL token swap mints");
    }
    const [inMirror, outMirror] = await Promise.all([
      deriveDevnetMirrorMint(inMainnetMint, vault.publicKeyBase58),
      deriveDevnetMirrorMint(outMainnetMint, vault.publicKeyBase58),
    ]);
    const outDecimals = Math.min(12, Math.max(0, Number(q.outTokenDecimals ?? q.tokenDecimals ?? 6) || 6));
    const [userInAta, userOutAta] = await Promise.all([
      deriveAssociatedTokenAccount(userWallet, inMirror.devnetMint),
      deriveAssociatedTokenAccount(userWallet, outMirror.devnetMint),
    ]);

    const clientState = params.clientDevnetState;
    let blockhash: string;
    let lastValidBlockHeight = 0;
    let inMintExists: boolean;
    let outMintExists: boolean;
    let vaultLamports: bigint;

    if (
      clientState &&
      typeof clientState.recentBlockhash === "string" &&
      clientState.recentBlockhash.length >= 32 &&
      typeof clientState.inMintExists === "boolean" &&
      typeof clientState.outMintExists === "boolean"
    ) {
      blockhash = clientState.recentBlockhash.trim();
      lastValidBlockHeight = Number(clientState.lastValidBlockHeight ?? 0);
      inMintExists = clientState.inMintExists;
      outMintExists = clientState.outMintExists;
      vaultLamports = /^\d+$/.test(String(clientState.vaultLamports ?? ""))
        ? BigInt(String(clientState.vaultLamports))
        : 0n;
    } else {
      const [bhRes, inMintRes, outMintRes, vaultBalRes] = await Promise.all([
        devnetRpcCall<{ value: { blockhash: string; lastValidBlockHeight: number } }>(
          "getLatestBlockhash",
          [{ commitment: "confirmed" }]
        ),
        devnetRpcCall<{ value: { owner?: string } | null }>(
          "getAccountInfo",
          [inMirror.devnetMint, { encoding: "base64", commitment: "confirmed" }]
        ),
        devnetRpcCall<{ value: { owner?: string } | null }>(
          "getAccountInfo",
          [outMirror.devnetMint, { encoding: "base64", commitment: "confirmed" }]
        ),
        devnetRpcCall<{ value: number }>("getBalance", [
          vault.publicKeyBase58,
          { commitment: "confirmed" },
        ]).catch(() => ({ value: 0 })),
      ]);
      blockhash = bhRes.value.blockhash;
      lastValidBlockHeight = Number(bhRes.value.lastValidBlockHeight ?? 0);
      inMintExists = Boolean(inMintRes?.value && inMintRes.value.owner === SPL_TOKEN_PROGRAM_ID);
      outMintExists = Boolean(outMintRes?.value && outMintRes.value.owner === SPL_TOKEN_PROGRAM_ID);
      vaultLamports = BigInt(vaultBalRes?.value ?? 0);
    }

    if (!inMintExists) {
      throw new Error("You do not hold this Devnet input token yet. Swap SOL for it on Devnet first.");
    }

    const instructions: RawInstruction[] = [
      ixBurn({
        sourceAta: userInAta,
        mintPubkey: inMirror.devnetMint,
        ownerPubkey: userWallet,
        amountRaw: inAmountRaw,
      }),
    ];

    if (!outMintExists) {
      if (vaultLamports < MINT_RENT_EXEMPT_LAMPORTS + 10_000n) {
        vaultLamports = await ensureDevnetVaultFunded(MINT_RENT_EXEMPT_LAMPORTS + 10_000_000n);
      }
      instructions.push(
        ixCreateAccountWithSeed({
          fundingPubkey: vault.publicKeyBase58,
          createdPubkey: outMirror.devnetMint,
          basePubkey: vault.publicKeyBase58,
          seed: outMirror.seed,
          lamports: MINT_RENT_EXEMPT_LAMPORTS,
          space: MINT_ACCOUNT_SPACE,
          ownerProgramId: SPL_TOKEN_PROGRAM_ID,
        }),
        ixInitializeMint2({
          mintPubkey: outMirror.devnetMint,
          decimals: outDecimals,
          mintAuthorityPubkey: vault.publicKeyBase58,
          freezeAuthorityMainnetMint: null,
        })
      );
    }

    instructions.push(
      ixCreateAssociatedTokenAccountIdempotent({
        payerPubkey: userWallet,
        ataPubkey: userOutAta,
        ownerPubkey: userWallet,
        mintPubkey: outMirror.devnetMint,
      }),
      ixMintTo({
        mintPubkey: outMirror.devnetMint,
        destinationAta: userOutAta,
        mintAuthorityPubkey: vault.publicKeyBase58,
        amountRaw: outAmountRaw,
      }),
      ixMemo(`VIGIL_M2:${outMirror.devnetMint}:${outMainnetMint}`)
    );

    mirrorToMainnetCache.set(outMirror.devnetMint, {
      devnetMint: outMirror.devnetMint,
      mainnetMint: outMainnetMint,
      decimals: outDecimals,
    });

    const compiled = await compileLegacyTransaction({
      feePayer: userWallet,
      recentBlockhash: blockhash,
      instructions,
      coSigners: [vault],
    });

    return {
      swapTransaction: compiled.transactionBase64,
      lastValidBlockHeight,
      devnetMint: outMirror.devnetMint,
      mainnetMint: outMainnetMint,
      vaultPublicKey: vault.publicKeyBase58,
    };
  }

  const rawTargetMint = String(q.mainnetMint ?? (isBuy ? outputMint : inputMint)).trim();
  const mirror = await deriveDevnetMirrorMint(rawTargetMint, vault.publicKeyBase58);
  const decimals = Math.min(12, Math.max(0, Number(q.tokenDecimals ?? 6) || 6));
  const userAta = await deriveAssociatedTokenAccount(userWallet, mirror.devnetMint);

  const clientState = params.clientDevnetState;
  let blockhash: string;
  let lastValidBlockHeight = 0;
  let mintExists: boolean;
  let vaultLamports: bigint;

  if (clientState && typeof clientState.recentBlockhash === "string" && clientState.recentBlockhash.length >= 32) {
    blockhash = clientState.recentBlockhash.trim();
    lastValidBlockHeight = Number(clientState.lastValidBlockHeight ?? 0);
    mintExists = Boolean(clientState.mintExists);
    vaultLamports = /^\d+$/.test(String(clientState.vaultLamports ?? ""))
      ? BigInt(String(clientState.vaultLamports))
      : 0n;
  } else {
    // Fallback: query Devnet RPC directly from Worker
    const [bhRes, mintAccRes, vaultBalRes] = await Promise.all([
      devnetRpcCall<{ value: { blockhash: string; lastValidBlockHeight: number } }>(
        "getLatestBlockhash",
        [{ commitment: "confirmed" }]
      ),
      devnetRpcCall<{ value: { owner?: string; data?: [string, string] } | null }>(
        "getAccountInfo",
        [mirror.devnetMint, { encoding: "base64", commitment: "confirmed" }]
      ),
      devnetRpcCall<{ value: number }>("getBalance", [
        vault.publicKeyBase58,
        { commitment: "confirmed" },
      ]).catch(() => ({ value: 0 })),
    ]);
    blockhash = bhRes.value.blockhash;
    lastValidBlockHeight = Number(bhRes.value.lastValidBlockHeight ?? 0);
    mintExists = Boolean(mintAccRes?.value && mintAccRes.value.owner === SPL_TOKEN_PROGRAM_ID);
    vaultLamports = BigInt(vaultBalRes?.value ?? 0);
  }

  const instructions: RawInstruction[] = [];

  if (isBuy) {
    // Ensure Vault has enough lamports if it needs to fund the 1-time 0.00146 SOL Mint account rent
    if (!mintExists && vaultLamports < MINT_RENT_EXEMPT_LAMPORTS + 10_000n) {
      // Note: user's SOL deposit can precede mint creation so Vault has immediate lamports in the SAME atomic tx!
      instructions.push(ixSystemTransfer(userWallet, vault.publicKeyBase58, inAmountRaw));
      if (vaultLamports + inAmountRaw < MINT_RENT_EXEMPT_LAMPORTS + 5_000n) {
        vaultLamports = await ensureDevnetVaultFunded(MINT_RENT_EXEMPT_LAMPORTS + 10_000_000n);
      }
      instructions.push(
        ixCreateAccountWithSeed({
          fundingPubkey: vault.publicKeyBase58,
          createdPubkey: mirror.devnetMint,
          basePubkey: vault.publicKeyBase58,
          seed: mirror.seed,
          lamports: MINT_RENT_EXEMPT_LAMPORTS,
          space: MINT_ACCOUNT_SPACE,
          ownerProgramId: SPL_TOKEN_PROGRAM_ID,
        }),
        ixInitializeMint2({
          mintPubkey: mirror.devnetMint,
          decimals,
          mintAuthorityPubkey: vault.publicKeyBase58,
          freezeAuthorityMainnetMint: null,
        })
      );
    } else {
      if (!mintExists) {
        instructions.push(
          ixCreateAccountWithSeed({
            fundingPubkey: vault.publicKeyBase58,
            createdPubkey: mirror.devnetMint,
            basePubkey: vault.publicKeyBase58,
            seed: mirror.seed,
            lamports: MINT_RENT_EXEMPT_LAMPORTS,
            space: MINT_ACCOUNT_SPACE,
            ownerProgramId: SPL_TOKEN_PROGRAM_ID,
          }),
          ixInitializeMint2({
            mintPubkey: mirror.devnetMint,
            decimals,
            mintAuthorityPubkey: vault.publicKeyBase58,
            freezeAuthorityMainnetMint: null,
          })
        );
      }
      instructions.push(ixSystemTransfer(userWallet, vault.publicKeyBase58, inAmountRaw));
    }

    instructions.push(
      ixCreateAssociatedTokenAccountIdempotent({
        payerPubkey: userWallet,
        ataPubkey: userAta,
        ownerPubkey: userWallet,
        mintPubkey: mirror.devnetMint,
      }),
      ixMintTo({
        mintPubkey: mirror.devnetMint,
        destinationAta: userAta,
        mintAuthorityPubkey: vault.publicKeyBase58,
        amountRaw: outAmountRaw,
      }),
      ixMemo(`VIGIL_M2:${mirror.devnetMint}:${rawTargetMint}`)
    );
  } else {
    // SELL: Token -> SOL
    if (!mintExists) {
      throw new Error("You do not hold this Devnet token yet. Swap SOL for this token on Devnet first.");
    }
    if (vaultLamports < outAmountRaw + VAULT_MIN_RESERVE_LAMPORTS) {
      vaultLamports = await ensureDevnetVaultFunded(outAmountRaw + VAULT_MIN_RESERVE_LAMPORTS);
    }
    const maxSafePayout = vaultLamports > 2_500_000n ? vaultLamports - 2_500_000n : 0n;
    if (maxSafePayout <= 0n || maxSafePayout < (outAmountRaw * 90n) / 100n) {
      const availSol = (Number(maxSafePayout) / 1e9).toFixed(3);
      throw new Error(`Devnet pool reserve currently holds ${availSol} SOL. Try selling a smaller test amount.`);
    }
    const effectiveOutLamports = outAmountRaw <= maxSafePayout ? outAmountRaw : maxSafePayout;

    instructions.push(
      ixBurn({
        sourceAta: userAta,
        mintPubkey: mirror.devnetMint,
        ownerPubkey: userWallet,
        amountRaw: inAmountRaw,
      }),
      ixSystemTransfer(vault.publicKeyBase58, userWallet, effectiveOutLamports)
    );
  }

  mirrorToMainnetCache.set(mirror.devnetMint, {
    devnetMint: mirror.devnetMint,
    mainnetMint: rawTargetMint,
    decimals,
  });

  const compiled = await compileLegacyTransaction({
    feePayer: userWallet,
    recentBlockhash: blockhash,
    instructions,
    coSigners: [vault],
  });

  return {
    swapTransaction: compiled.transactionBase64,
    lastValidBlockHeight,
    devnetMint: mirror.devnetMint,
    mainnetMint: rawTargetMint,
    vaultPublicKey: vault.publicKeyBase58,
  };
}
