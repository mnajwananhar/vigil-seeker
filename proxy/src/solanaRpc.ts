import { fetchMarketOverview, fetchMultiTokenMetrics } from "./coingecko.js";
import { assessPoolRisk, classifyRiskLevel } from "./riskEngine.js";
import { getEnv } from "./runtimeEnv.js";
import { fetchJupiterShield } from "./securityClients.js";
import type { WalletHoldingXray, WalletSgtStatus, WalletXrayResponse } from "./types.js";

// Official Solana Mobile Seeker Genesis Token (SGT) Token-2022 Group Address
export const SGT_GROUP_ADDRESS = "GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te";
const SPL_TOKEN_PROGRAM_ID = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA";
const TOKEN_2022_PROGRAM_ID = "TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb";
const NATIVE_SOL_MINT = "So11111111111111111111111111111111111111112";
const ATTRIBUTION = "Market data by CoinGecko and GeckoTerminal";

function getMainnetRpcs(): string[] {
  const custom = getEnv("SOLANA_MAINNET_RPC_URL")?.trim();
  return [
    custom || "https://api.mainnet-beta.solana.com",
    "https://solana-rpc.publicnode.com",
  ];
}

function getDevnetRpcs(): string[] {
  const custom = getEnv("SOLANA_RPC_URL")?.trim();
  return [custom || "https://api.devnet.solana.com"];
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

/**
 * Verifies whether a Solana address holds a genuine Seeker Genesis Token (SGT)
 * by inspecting Token-2022 accounts and checking TokenGroupMember extension group ownership.
 */
export async function verifySeekerGenesisToken(
  address: string,
  network: "mainnet" | "devnet" = "mainnet"
): Promise<WalletSgtStatus> {
  const rpcs = network === "mainnet" ? getMainnetRpcs() : getDevnetRpcs();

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
    }>(rpcs, "getTokenAccountsByOwner", [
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
      }>(rpcs, "getMultipleAccounts", [candidateMints, { encoding: "jsonParsed" }]);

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
    // Non-fatal fallback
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

/**
 * Full Portfolio X-Ray: fetches live SOL + SPL + Token-2022 balances for ANY Solana wallet,
 * values every holding via CoinGecko / GeckoTerminal, and computes a value-weighted Portfolio Health Score.
 */
export async function scanWalletPortfolioXray(
  address: string,
  network: "mainnet" | "devnet" = "mainnet"
): Promise<WalletXrayResponse> {
  const rpcs = network === "mainnet" ? getMainnetRpcs() : getDevnetRpcs();

  const [marketRes, balRes] = await Promise.all([
    fetchMarketOverview(),
    rpcCall<{ value: number }>(rpcs, "getBalance", [address]),
  ]);

  // Run SPL & Token-2022 queries sequentially to avoid triggering public RPC burst 429s
  const splRes = await rpcCall<{ value: any[] }>(rpcs, "getTokenAccountsByOwner", [
    address,
    { programId: SPL_TOKEN_PROGRAM_ID },
    { encoding: "jsonParsed" },
  ]).catch(() => ({ value: [] }));

  const t22Res = await rpcCall<{ value: any[] }>(rpcs, "getTokenAccountsByOwner", [
    address,
    { programId: TOKEN_2022_PROGRAM_ID },
    { encoding: "jsonParsed" },
  ]).catch(() => ({ value: [] }));

  const solPrice = marketRes.data.solPriceUsd;
  const solBalance = (balRes?.value ?? 0) / 1_000_000_000;
  const solValueUsd = solBalance * solPrice;

  // Aggregate non-zero fungible SPL balances by mint
  const balanceByMint = new Map<string, number>();
  for (const acc of [...(splRes?.value ?? []), ...(t22Res?.value ?? [])]) {
    const info = acc?.account?.data?.parsed?.info;
    const mint: string | undefined = info?.mint;
    const decimals: number = Number(info?.tokenAmount?.decimals ?? 0);
    const uiAmount: number = Number(info?.tokenAmount?.uiAmount ?? 0);
    // Exclude NFTs (decimals == 0 && amount == 1) and dust
    if (!mint || !Number.isFinite(uiAmount) || uiAmount <= 0 || (decimals === 0 && uiAmount === 1)) {
      continue;
    }
    balanceByMint.set(mint, (balanceByMint.get(mint) ?? 0) + uiAmount);
  }

  // Prioritize well-known Solana blue-chips first, then remaining SPL accounts (up to 30)
  const priorityMints = new Set([
    "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", // USDC
    "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB", // USDT
    "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", // JUP
    "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263", // BONK
    "4k3Dyjzvzp8eMZWUXbBCjEvwSkkk59S5iCNLY3QrkX6R", // RAY
    "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm", // WIF
    "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So",  // mSOL
    "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn", // JitoSOL
  ]);
  const allMints = Array.from(balanceByMint.keys());
  const prioritized = [
    ...allMints.filter((m) => priorityMints.has(m)),
    ...allMints.filter((m) => !priorityMints.has(m)),
  ];
  const mintList = prioritized.slice(0, 30);
  const [tokenMetrics, shieldOutcome] = await Promise.all([
    fetchMultiTokenMetrics(mintList),
    fetchJupiterShield(mintList),
  ]);
  const shieldMap = shieldOutcome.data ?? new Map();

  const holdings: WalletHoldingXray[] = [];

  if (solBalance > 0) {
    holdings.push({
      mint: NATIVE_SOL_MINT,
      symbol: "SOL",
      name: "Solana",
      imageUrl: marketRes.data.solImageUrl ?? null,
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

  for (const [mint, balance] of balanceByMint.entries()) {
    const m = tokenMetrics.get(mint);
    const shieldWarnings = shieldMap.get(mint) ?? [];
    const shieldFlags: string[] = shieldWarnings.map((w: { type: string }) => w.type);
    const hasCriticalShield = shieldWarnings.some(
      (w: { severity: string }) => w.severity === "critical"
    );

    if (!m || m.priceUsd <= 0) {
      // Surface unpriced/suspicious token accounts as quarantined dust instead of hiding silently
      if (shieldFlags.length > 0) {
        holdings.push({
          mint,
          symbol: mint.slice(0, 4).toUpperCase(),
          name: "Unverified SPL Token",
          imageUrl: null,
          balance,
          priceUsd: 0,
          valueUsd: 0,
          priceChange24h: 0,
          liquidityUsd: 0,
          riskScore: hasCriticalShield ? 90 : 65,
          healthScore: hasCriticalShield ? 10 : 35,
          riskLevel: hasCriticalShield ? "CRITICAL" : "HIGH",
          isNativeSol: false,
          securityFlags: shieldFlags,
          isVerified: false,
          isSpamOrDust: true,
        });
      }
      continue;
    }

    const valueUsd = balance * m.priceUsd;
    const isDust = valueUsd < 0.25;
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

    const boostedRisk = Math.min(
      100,
      assessment.riskScore + (hasCriticalShield ? 30 : shieldFlags.length > 0 ? 10 : 0)
    );
    const boostedLevel = classifyRiskLevel(boostedRisk);
    const isSpamOrDust = isDust || (hasCriticalShield && valueUsd < 5);

    holdings.push({
      mint,
      symbol: m.symbol,
      name: m.name,
      imageUrl: m.imageUrl,
      balance,
      priceUsd: m.priceUsd,
      valueUsd,
      priceChange24h: 0,
      liquidityUsd: m.liquidityUsd,
      riskScore: boostedRisk,
      healthScore: 100 - boostedRisk,
      riskLevel: boostedLevel,
      isNativeSol: false,
      securityFlags: shieldFlags,
      isVerified: Boolean(m.coingeckoCoinId) && shieldFlags.length === 0,
      isSpamOrDust,
    });
  }

  holdings.sort((a, b) => b.valueUsd - a.valueUsd);
  const topHoldings = holdings.slice(0, 20);
  const totalValueUsd = topHoldings.reduce((acc, h) => acc + h.valueUsd, 0);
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
    portfolioHealthScore: finalHealth,
    highRiskCount,
    tokenCount: topHoldings.length,
    holdings: topHoldings,
    scannedAt: new Date().toISOString(),
    attribution: ATTRIBUTION,
  };
}
