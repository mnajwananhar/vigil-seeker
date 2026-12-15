import test from "node:test";
import assert from "node:assert/strict";
import {
  buildWalletFlowGraphFromHistory,
  classifySolanaEntity,
  computeHolderClusters,
  mergeSecondHopFlows,
} from "../src/bubbleGraph.js";
import type { WalletHistoryItem } from "../src/types.js";

const TARGET = "6q4KgefPg35vmhoPMvP8BKEYAYtKYK7JMtqAE1xNrPFw";
const BINANCE = "5tzFkiKscXHK5ZXCGbXZxdw7gTjjD1mBwuoFbhUvuAi9";
const FRIEND_A = "7gRzyykeMj1Cy2STp2sTLLiboQH8W5nSMVqwYg4iNgbc";
const CIRCULAR_B = "FkTagj9m2n3p4q5r6s7t8u9v1w2x3y4z5A6B7C8DFLX8";
const DUST_BOT = "DuStBoT1111111111111111111111111111111111111";

test("classifySolanaEntity distinguishes CEX hot wallets, LP pools, burn sinks, and private wallets", () => {
  assert.equal(classifySolanaEntity(BINANCE).entityType, "CEX");
  assert.equal(classifySolanaEntity(BINANCE).label, "Binance");
  assert.equal(classifySolanaEntity("1nc1nerator11111111111111111111111111111111").entityType, "BURN");
  assert.equal(classifySolanaEntity(FRIEND_A, "Raydium Authority V4 Pool").entityType, "LP_POOL");
  assert.equal(classifySolanaEntity(FRIEND_A, null, "675kPX9MHTjS2zt1qfr1NYHuzeLXfQM9H24wFSUt1Mp8").entityType, "LP_POOL");
  assert.equal(classifySolanaEntity(FRIEND_A).entityType, "WALLET");
});

test("buildWalletFlowGraphFromHistory filters dust spam, flags circular loops, and detects CEX funding origin", () => {
  const history: WalletHistoryItem[] = [
    {
      signature: "sig_binance_in",
      blockTimeMs: 1700000100000,
      status: "Confirmed",
      kind: "RECEIVE",
      title: "Received SOL",
      subtitle: "From Binance",
      primarySymbol: "SOL",
      primaryMint: "So11111111111111111111111111111111111111112",
      primaryImageUrl: null,
      primaryDelta: 5.0,
      primaryUsdValue: 750,
      secondarySymbol: null,
      secondaryMint: null,
      secondaryDelta: null,
      counterparty: BINANCE,
      protocol: null,
      feeSol: 0.000005,
      memo: null,
      network: "mainnet",
      explorerUrl: "https://solscan.io/tx/sig_binance_in",
    },
    {
      signature: "sig_dust_poison",
      blockTimeMs: 1700000200000,
      status: "Confirmed",
      kind: "RECEIVE",
      title: "Received SOL",
      subtitle: "Dust",
      primarySymbol: "SOL",
      primaryMint: "So11111111111111111111111111111111111111112",
      primaryImageUrl: null,
      primaryDelta: 0.000001,
      primaryUsdValue: 0.00015,
      secondarySymbol: null,
      secondaryMint: null,
      secondaryDelta: null,
      counterparty: DUST_BOT,
      protocol: null,
      feeSol: 0.000005,
      memo: null,
      network: "mainnet",
      explorerUrl: "https://solscan.io/tx/sig_dust_poison",
    },
    {
      signature: "sig_circ_out",
      blockTimeMs: 1700000300000,
      status: "Confirmed",
      kind: "SEND",
      title: "Sent SOL",
      subtitle: "To circular",
      primarySymbol: "SOL",
      primaryMint: "So11111111111111111111111111111111111111112",
      primaryImageUrl: null,
      primaryDelta: -2.0,
      primaryUsdValue: 300,
      secondarySymbol: null,
      secondaryMint: null,
      secondaryDelta: null,
      counterparty: CIRCULAR_B,
      protocol: null,
      feeSol: 0.000005,
      memo: null,
      network: "mainnet",
      explorerUrl: "https://solscan.io/tx/sig_circ_out",
    },
    {
      signature: "sig_circ_in",
      blockTimeMs: 1700000400000,
      status: "Confirmed",
      kind: "RECEIVE",
      title: "Received SOL",
      subtitle: "From circular",
      primarySymbol: "SOL",
      primaryMint: "So11111111111111111111111111111111111111112",
      primaryImageUrl: null,
      primaryDelta: 1.5,
      primaryUsdValue: 225,
      secondarySymbol: null,
      secondaryMint: null,
      secondaryDelta: null,
      counterparty: CIRCULAR_B,
      protocol: null,
      feeSol: 0.000005,
      memo: null,
      network: "mainnet",
      explorerUrl: "https://solscan.io/tx/sig_circ_in",
    },
  ];

  const graph = buildWalletFlowGraphFromHistory({
    address: TARGET,
    network: "mainnet",
    items: history,
    solPriceUsd: 150,
    genesisFunder: {
      address: BINANCE,
      solAmount: 5.0,
      signature: "sig_binance_in",
      blockTimeMs: 1700000100000,
    },
  });

  assert.equal(graph.filteredDustCount, 1);
  assert.equal(graph.nodes.some((n) => n.address === DUST_BOT), false);
  assert.equal(graph.fundingSourceLabel, "Binance");
  assert.equal(graph.circularWalletCount, 1);
  const circNode = graph.nodes.find((n) => n.address === CIRCULAR_B);
  assert.ok(circNode);
  assert.equal(circNode.isCircular, true);
  assert.equal(circNode.direction, "BIDIRECTIONAL");
});

test("computeHolderClusters merges transitive insider links via Union-Find and ignores LP/CEX nodes", () => {
  const w1 = "WaLLet1111111111111111111111111111111111111";
  const w2 = "WaLLet2222222222222222222222222222222222222";
  const w3 = "WaLLet3333333333333333333333333333333333333";
  const lp = "5Q544fKrFoe6tsEbD7S8EmxGTJYAKtTVhAW5Q5pge4j1";
  const sharedFunder = "FunDeR9999999999999999999999999999999999999";

  const map = computeHolderClusters({
    tokenAddress: "ToKeN11111111111111111111111111111111111111",
    holders: [
      { rank: 1, ownerAddress: lp, tokenAccountAddress: null, label: "Raydium Vault", entityType: "LP_POOL", percentage: 25.0, valueUsd: 250000, funderAddress: null, funderLabel: null },
      { rank: 2, ownerAddress: w1, tokenAccountAddress: null, label: "WaLL...1111", entityType: "WALLET", percentage: 7.5, valueUsd: 75000, funderAddress: sharedFunder, funderLabel: "FunD...9999" },
      { rank: 3, ownerAddress: w2, tokenAccountAddress: null, label: "WaLL...2222", entityType: "WALLET", percentage: 6.0, valueUsd: 60000, funderAddress: sharedFunder, funderLabel: "FunD...9999" },
      { rank: 4, ownerAddress: w3, tokenAccountAddress: null, label: "WaLL...3333", entityType: "WALLET", percentage: 4.5, valueUsd: 45000, funderAddress: null, funderLabel: null },
    ],
    rawEdges: [
      { fromAddr: w1, toAddr: w2, kind: "SHARED_FUNDER", evidence: "Both funded by FunD...9999", sharedFunderAddress: sharedFunder, sampleSignature: "sig1" },
      { fromAddr: w2, toAddr: w3, kind: "DIRECT_TRANSFER", evidence: "Direct transfer", sharedFunderAddress: null, sampleSignature: "sig2" },
      // Attempted false-positive edge into LP pool must be discarded
      { fromAddr: w1, toAddr: lp, kind: "DIRECT_TRANSFER", evidence: "LP swap", sharedFunderAddress: null, sampleSignature: "sig3" },
    ],
  });

  assert.equal(map.linkedClusterCount, 1);
  assert.equal(map.largestClusterWallets, 3);
  assert.equal(map.largestClusterPct, 18);
  assert.equal(map.clusterRiskLevel, "CRITICAL");
  assert.equal(map.edges.some((e) => e.fromId === lp || e.toId === lp), false);
  const lpNode = map.nodes.find((n) => n.address === lp);
  assert.equal(lpNode?.clusterId, null);
  assert.equal(lpNode?.excludedFromRisk, true);
});

test("mergeSecondHopFlows adds hop-2 nodes, filters dust, and detects cross-edges to existing nodes", () => {
  const HOP2_ORIGIN = "HoP2oRiGiN111111111111111111111111111111111";
  const base = buildWalletFlowGraphFromHistory({
    address: TARGET,
    network: "mainnet",
    items: [
      {
        signature: "sig_friend_in",
        blockTimeMs: 1700000100000,
        status: "Confirmed",
        kind: "RECEIVE",
        title: "Received SOL",
        subtitle: "From friend",
        primarySymbol: "SOL",
        primaryMint: "So11111111111111111111111111111111111111112",
        primaryImageUrl: null,
        primaryDelta: 3.0,
        primaryUsdValue: 450,
        secondarySymbol: null,
        secondaryMint: null,
        secondaryDelta: null,
        counterparty: FRIEND_A,
        protocol: null,
        feeSol: 0.000005,
        memo: null,
        network: "mainnet",
        explorerUrl: "https://solscan.io/tx/sig_friend_in",
      },
      {
        signature: "sig_circ_out",
        blockTimeMs: 1700000200000,
        status: "Confirmed",
        kind: "SEND",
        title: "Sent SOL",
        subtitle: "To peer",
        primarySymbol: "SOL",
        primaryMint: "So11111111111111111111111111111111111111112",
        primaryImageUrl: null,
        primaryDelta: -1.5,
        primaryUsdValue: 225,
        secondarySymbol: null,
        secondaryMint: null,
        secondaryDelta: null,
        counterparty: CIRCULAR_B,
        protocol: null,
        feeSol: 0.000005,
        memo: null,
        network: "mainnet",
        explorerUrl: "https://solscan.io/tx/sig_circ_out",
      },
    ],
    solPriceUsd: 150,
  });

  const merged = mergeSecondHopFlows(base, [
    // Real Hop-2 origin feeding FRIEND_A
    { parentId: FRIEND_A, counterpartyAddress: HOP2_ORIGIN, direction: "IN", solAmount: 10, usdValue: 1500, txCount: 2, lastTxMs: 1700000050000, sampleSignature: "sig_h2_1" },
    // Cross-edge: same Hop-2 origin also funded CIRCULAR_B!
    { parentId: CIRCULAR_B, counterpartyAddress: HOP2_ORIGIN, direction: "IN", solAmount: 4, usdValue: 600, txCount: 1, lastTxMs: 1700000060000, sampleSignature: "sig_h2_2" },
    // Dust must be ignored
    { parentId: FRIEND_A, counterpartyAddress: DUST_BOT, direction: "IN", solAmount: 0.00001, usdValue: 0.001, txCount: 1, lastTxMs: 1700000070000, sampleSignature: "sig_h2_dust" },
  ]);

  assert.equal(merged.depth, 2);
  assert.equal(merged.hop2NodeCount, 1);
  assert.equal(merged.nodes.some((n) => n.address === DUST_BOT), false);
  const h2 = merged.nodes.find((n) => n.address === HOP2_ORIGIN);
  assert.ok(h2);
  assert.equal(h2.hop, 2);
  // Must have BOTH cross-edges: HOP2_ORIGIN -> FRIEND_A and HOP2_ORIGIN -> CIRCULAR_B
  assert.equal(merged.edges.some((e) => e.fromId === HOP2_ORIGIN && e.toId === FRIEND_A), true);
  assert.equal(merged.edges.some((e) => e.fromId === HOP2_ORIGIN && e.toId === CIRCULAR_B), true);
});
