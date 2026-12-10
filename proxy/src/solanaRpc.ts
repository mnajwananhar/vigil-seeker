import type { WalletSgtStatus } from "./types.js";

// Official Solana Mobile Seeker Genesis Token (SGT) Token-2022 Group Address
export const SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te";
const TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";

async function rpcCall<T>(rpcUrl: string, method: string, params: unknown[]): Promise<T> {
  const res = await fetch(rpcUrl, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ jsonrpc: "2.0", id: 1, method, params }),
    signal: AbortSignal.timeout(10_000),
  });
  if (!res.ok) throw new Error(`Solana RPC HTTP ${res.status}`);
  const body = (await res.json()) as { result?: T; error?: { message?: string } };
  if (body.error) throw new Error(body.error.message ?? "Solana RPC error");
  return body.result as T;
}

/**
 * Verifies whether a Solana address holds a genuine Seeker Genesis Token (SGT)
 * by inspecting Token-2022 accounts and checking TokenGroupMember extension group ownership.
 */
export async function verifySeekerGenesisToken(
  address: string,
  network: "mainnet" | "devnet" = "mainnet"
): Promise<WalletSgtStatus> {
  const rpcUrl =
    network === "mainnet"
      ? process.env.SOLANA_MAINNET_RPC_URL ?? "https://api.mainnet-beta.solana.com"
      : process.env.SOLANA_RPC_URL ?? "https://api.devnet.solana.com";

  try {
    const accountsRes = await rpcCall<{
      value: Array<{
        account: {
          data: {
            parsed?: {
              info?: {
                mint?: string;
                tokenAmount?: { uiAmount?: number; amount?: string };
              };
            };
          };
        };
      }>;
    }>(rpcUrl, "getTokenAccountsByOwner", [
      address,
      { programId: TOKEN_2022_PROGRAM_ID },
      { encoding: "jsonParsed" },
    ]);

    const candidateMints = (accountsRes?.value ?? [])
      .filter((a) => Number(a.account.data.parsed?.info?.tokenAmount?.amount ?? "0") >= 1)
      .map((a) => a.account.data.parsed?.info?.mint)
      .filter((m): m is string => typeof m === "string" && m.length > 20)
      .slice(0, 20);

    if (candidateMints.length > 0) {
      const mintAccounts = await rpcCall<{
        value: Array<{
          data?: {
            parsed?: {
              info?: {
                extensions?: Array<{
                  extension?: string;
                  state?: { group?: string };
                }>;
              };
            };
          };
        } | null>;
      }>(rpcUrl, "getMultipleAccounts", [candidateMints, { encoding: "jsonParsed" }]);

      for (let i = 0; i < (mintAccounts?.value?.length ?? 0); i++) {
        const extensions = mintAccounts.value[i]?.data?.parsed?.info?.extensions ?? [];
        const groupMember = extensions.find(
          (ext) =>
            ext.extension === "tokenGroupMember" && ext.state?.group === SGT_GROUP_ADDRESS
        );
        if (groupMember) {
          return {
            address,
            hasSgt: true,
            sgtMint: candidateMints[i],
            checkedGroupAddress: SGT_GROUP_ADDRESS,
            network,
            verifiedAt: new Date().toISOString(),
          };
        }
      }
    }
  } catch {
    // Non-fatal: return unverified status cleanly when RPC is rate-limited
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
