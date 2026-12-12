import {
  SKR_PARENT,
  TLD_HOUSE_PROGRAM_ADDRESS,
  decodeMainDomain,
  decodeNameRecordHeader,
  getSkrNameAddress,
  normalizeSkrName,
} from "@solana-mobile/skr-domain";
import {
  address,
  getAddressEncoder,
  getProgramDerivedAddress,
} from "@solana/kit";
import { getEnv } from "./runtimeEnv.js";

function getMainnetRpcCandidates(): string[] {
  const custom = getEnv("SOLANA_MAINNET_RPC_URL")?.trim();
  const list = [
    "https://solana-rpc.publicnode.com",
    custom || "https://api.mainnet-beta.solana.com",
  ];
  return Array.from(new Set(list));
}

function base64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) {
    out[i] = bin.charCodeAt(i);
  }
  return out;
}

async function fetchAccountDataBase64(accountAddress: string): Promise<Uint8Array | null> {
  const body = JSON.stringify({
    jsonrpc: "2.0",
    id: 1,
    method: "getAccountInfo",
    params: [accountAddress, { encoding: "base64", commitment: "confirmed" }],
  });

  let lastErr: unknown;
  for (const rpcUrl of getMainnetRpcCandidates()) {
    try {
      const res = await fetch(rpcUrl, {
        method: "POST",
        headers: {
          "Content-Type": "application/json",
          Accept: "application/json",
          "User-Agent": "VIGIL-Seeker/3.0",
        },
        body,
        signal: AbortSignal.timeout(8_000),
      });
      if (!res.ok) {
        lastErr = new Error(`RPC ${rpcUrl} HTTP ${res.status}`);
        continue;
      }
      const json = (await res.json()) as {
        result?: { value?: { data?: [string, string] } | null };
        error?: { message?: string };
      };
      if (json.error) {
        lastErr = new Error(json.error.message ?? "RPC error");
        continue;
      }
      const b64 = json.result?.value?.data?.[0];
      if (!b64) return null;
      return base64ToBytes(b64);
    } catch (err) {
      lastErr = err;
    }
  }
  throw lastErr instanceof Error ? lastErr : new Error(String(lastErr));
}

/**
 * Forward resolution: "alice.skr" -> Solana wallet address.
 * Never cached on positive hits per Solana Mobile seeker-domains security rule.
 */
export async function resolveSkrForward(rawName: string): Promise<{
  domain: string;
  address: string | null;
  expiresAt: string | null;
}> {
  const label = normalizeSkrName(rawName);
  const domain = `${label}.skr`;
  const nameAccount = await getSkrNameAddress(label);
  const raw = await fetchAccountDataBase64(String(nameAccount));
  if (!raw) {
    return { domain, address: null, expiresAt: null };
  }
  const header = decodeNameRecordHeader(raw);
  if (!header || String(header.parentName) !== String(SKR_PARENT)) {
    return { domain, address: null, expiresAt: null };
  }
  const nowSec = BigInt(Math.floor(Date.now() / 1000));
  if (header.expiresAt !== 0n && header.expiresAt < nowSec) {
    return { domain, address: null, expiresAt: null };
  }
  return {
    domain,
    address: String(header.owner),
    expiresAt:
      header.expiresAt === 0n ? null : new Date(Number(header.expiresAt) * 1000).toISOString(),
  };
}

/**
 * Reverse resolution: Solana wallet address -> verified primary .skr domain.
 * Always double-checks forward ownership per seeker-domains spec.
 */
export async function resolveSkrReverse(walletAddress: string): Promise<{
  address: string;
  domain: string | null;
  isPrimary: boolean;
}> {
  try {
    const encoder = getAddressEncoder();
    const [mainDomainPda] = await getProgramDerivedAddress({
      programAddress: TLD_HOUSE_PROGRAM_ADDRESS,
      seeds: ["main_domain", encoder.encode(address(walletAddress))],
    });
    const raw = await fetchAccountDataBase64(String(mainDomainPda));
    if (!raw) {
      return { address: walletAddress, domain: null, isPrimary: false };
    }
    const decoded = decodeMainDomain(raw);
    if (!decoded || decoded.tld !== ".skr") {
      return { address: walletAddress, domain: null, isPrimary: false };
    }
    const forward = await resolveSkrForward(decoded.domain);
    if (!forward.address || forward.address !== walletAddress) {
      return { address: walletAddress, domain: null, isPrimary: false };
    }
    return { address: walletAddress, domain: forward.domain, isPrimary: true };
  } catch {
    return { address: walletAddress, domain: null, isPrimary: false };
  }
}
