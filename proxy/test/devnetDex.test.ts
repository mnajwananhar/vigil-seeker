import assert from "node:assert/strict";
import test from "node:test";
import {
  SPL_TOKEN_PROGRAM_ID,
  base64ToBytes,
  buildDevnetSwapTx,
  compileLegacyTransaction,
  deriveAssociatedTokenAccount,
  deriveDevnetMirrorMint,
  encodePubkey,
  getDevnetVaultSigner,
  ixBurn,
  ixCreateAccountWithSeed,
  ixCreateAssociatedTokenAccountIdempotent,
  ixInitializeMint2,
  ixMintTo,
  ixSystemTransfer,
  parseDevnetMirrorMemo,
  parseDevnetMirrorMintAccountData,
  resolveDevnetMirrorMints,
} from "../src/devnetDex.js";

const SAMPLE_USER = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
const USDC_MAINNET = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const JUP_MAINNET = "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN";
const BONK_MAINNET = "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263";
const SKR_MAINNET = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3";
const SAMPLE_BLOCKHASH = "4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi";

test("getDevnetVaultSigner is deterministic and derives a valid 32-byte Solana Ed25519 address", async () => {
  const s1 = await getDevnetVaultSigner("unit-test-secret");
  const s2 = await getDevnetVaultSigner("unit-test-secret");
  assert.equal(s1.publicKeyBase58, s2.publicKeyBase58);
  assert.equal(s1.publicKeyBytes.length, 32);

  const other = await getDevnetVaultSigner("other-secret");
  assert.notEqual(s1.publicKeyBase58, other.publicKeyBase58);
});

test("deriveDevnetMirrorMint creates deterministic <=32B seeds and distinct SPL mint addresses", async () => {
  const vault = await getDevnetVaultSigner("unit-test-secret");
  const jup1 = await deriveDevnetMirrorMint(JUP_MAINNET, vault.publicKeyBase58);
  const jup2 = await deriveDevnetMirrorMint(JUP_MAINNET, vault.publicKeyBase58);
  const bonk = await deriveDevnetMirrorMint(BONK_MAINNET, vault.publicKeyBase58);
  const skr = await deriveDevnetMirrorMint(SKR_MAINNET, vault.publicKeyBase58);

  assert.equal(jup1.devnetMint, jup2.devnetMint);
  assert.equal(jup1.seed, jup2.seed);
  assert.ok(new TextEncoder().encode(jup1.seed).length <= 32, "Seed must be <= 32 UTF-8 bytes");
  assert.notEqual(jup1.devnetMint, bonk.devnetMint);
  assert.notEqual(jup1.devnetMint, skr.devnetMint);
  assert.notEqual(bonk.devnetMint, skr.devnetMint);
});

test("parseDevnetMirrorMintAccountData recovers exact 32-byte canonical Mainnet mint from 82B SPL Mint", async () => {
  const vault = await getDevnetVaultSigner("unit-test-secret");
  const mirror = await deriveDevnetMirrorMint(JUP_MAINNET, vault.publicKeyBase58);

  const rawMintAccount = new Uint8Array(82);
  const view = new DataView(rawMintAccount.buffer);
  view.setUint32(0, 1, true); // COption::Some(mintAuthority)
  rawMintAccount.set(vault.publicKeyBytes, 4);
  view.setBigUint64(36, 52_410_000n, true); // supply
  rawMintAccount[44] = 6; // decimals
  rawMintAccount[45] = 1; // is_initialized = true
  view.setUint32(46, 1, true); // COption::Some(freezeAuthority = mainnetMint)
  rawMintAccount.set(encodePubkey(JUP_MAINNET), 50);

  const decoded = parseDevnetMirrorMintAccountData(
    rawMintAccount,
    mirror.devnetMint,
    vault.publicKeyBase58
  );
  assert.ok(decoded);
  assert.equal(decoded.devnetMint, mirror.devnetMint);
  assert.equal(decoded.mainnetMint, JUP_MAINNET);
  assert.equal(decoded.decimals, 6);

  // Reject mints whose mintAuthority is NOT our Devnet Vault
  const wrongVault = await getDevnetVaultSigner("someone-else");
  assert.equal(
    parseDevnetMirrorMintAccountData(rawMintAccount, mirror.devnetMint, wrongVault.publicKeyBase58),
    null
  );
});

test("compileLegacyTransaction builds partial Ed25519-signed Devnet BUY & SELL txs within 1232B MTU", async () => {
  const vault = await getDevnetVaultSigner("unit-test-secret");
  const mirror = await deriveDevnetMirrorMint(JUP_MAINNET, vault.publicKeyBase58);
  const userAta = await deriveAssociatedTokenAccount(SAMPLE_USER, mirror.devnetMint);

  // 1. Atomic first-time Devnet BUY (CreateAccountWithSeed + InitializeMint2 + Transfer + CreateATAIdempotent + MintTo)
  const buyCompiled = await compileLegacyTransaction({
    feePayer: SAMPLE_USER,
    recentBlockhash: SAMPLE_BLOCKHASH,
    coSigners: [vault],
    instructions: [
      ixSystemTransfer(SAMPLE_USER, vault.publicKeyBase58, 100_000_000n),
      ixCreateAccountWithSeed({
        fundingPubkey: vault.publicKeyBase58,
        createdPubkey: mirror.devnetMint,
        basePubkey: vault.publicKeyBase58,
        seed: mirror.seed,
        lamports: 1_461_600n,
        space: 82n,
        ownerProgramId: SPL_TOKEN_PROGRAM_ID,
      }),
      ixInitializeMint2({
        mintPubkey: mirror.devnetMint,
        decimals: 6,
        mintAuthorityPubkey: vault.publicKeyBase58,
        freezeAuthorityMainnetMint: null,
      }),
      ixCreateAssociatedTokenAccountIdempotent({
        payerPubkey: SAMPLE_USER,
        ataPubkey: userAta,
        ownerPubkey: SAMPLE_USER,
        mintPubkey: mirror.devnetMint,
      }),
      ixMintTo({
        mintPubkey: mirror.devnetMint,
        destinationAta: userAta,
        mintAuthorityPubkey: vault.publicKeyBase58,
        amountRaw: 52_412_800n,
      }),
    ],
  });

  const wireBytes = base64ToBytes(buyCompiled.transactionBase64);
  assert.ok(wireBytes.length < 1232, `BUY tx fits Solana 1232B MTU (got ${wireBytes.length}B)`);
  assert.equal(wireBytes[0], 2, "Requires exactly 2 signatures: [0] user MWA, [1] Devnet Vault");
  assert.equal(buyCompiled.accountKeys[0], SAMPLE_USER);
  assert.equal(buyCompiled.accountKeys[1], vault.publicKeyBase58);

  // Slot [0] must be 64 zero bytes awaiting MWA signAndSendTransactions
  const slot0 = wireBytes.slice(1, 65);
  assert.ok(slot0.every((b) => b === 0), "Slot [0] must be empty 64B placeholder for user wallet");

  // Slot [1] must be a cryptographically valid Ed25519 signature by Devnet Vault over messageBytes!
  const slot1 = wireBytes.slice(65, 129);
  assert.ok(slot1.some((b) => b !== 0), "Slot [1] must be populated by Vault co-signer");
  const vaultVerifyKey = await crypto.subtle.importKey(
    "raw",
    vault.publicKeyBytes,
    { name: "Ed25519" },
    false,
    ["verify"]
  );
  const validVaultSig = await crypto.subtle.verify(
    "Ed25519",
    vaultVerifyKey,
    slot1,
    buyCompiled.messageBytes
  );
  assert.equal(validVaultSig, true, "Vault Ed25519 signature in slot [1] must verify over Message");

  // 2. Atomic Devnet SELL (Burn + SystemTransfer from Vault back to User)
  const sellCompiled = await compileLegacyTransaction({
    feePayer: SAMPLE_USER,
    recentBlockhash: SAMPLE_BLOCKHASH,
    coSigners: [vault],
    instructions: [
      ixBurn({
        sourceAta: userAta,
        mintPubkey: mirror.devnetMint,
        ownerPubkey: SAMPLE_USER,
        amountRaw: 52_412_800n,
      }),
      ixSystemTransfer(vault.publicKeyBase58, SAMPLE_USER, 99_700_000n),
    ],
  });
  const sellBytes = base64ToBytes(sellCompiled.transactionBase64);
  assert.ok(sellBytes.length < 600);
  const validSellSig = await crypto.subtle.verify(
    "Ed25519",
    vaultVerifyKey,
    sellBytes.slice(65, 129),
    sellCompiled.messageBytes
  );
  assert.equal(validSellSig, true, "Vault Ed25519 signature on SELL tx must verify over Message");
});

test("buildDevnetSwapTx supports full SPL-to-SPL swaps (USDC -> JUP) within 1232B MTU", async () => {
  const vault = await getDevnetVaultSigner();
  const inMirror = await deriveDevnetMirrorMint(USDC_MAINNET, vault.publicKeyBase58);
  const outMirror = await deriveDevnetMirrorMint(JUP_MAINNET, vault.publicKeyBase58);

  const built = await buildDevnetSwapTx({
    userPublicKey: SAMPLE_USER,
    quoteResponse: {
      cluster: "devnet",
      swapKind: "spl_to_spl",
      inputMint: USDC_MAINNET,
      outputMint: JUP_MAINNET,
      inMainnetMint: USDC_MAINNET,
      inDevnetMint: inMirror.devnetMint,
      inTokenDecimals: 6,
      outMainnetMint: JUP_MAINNET,
      outDevnetMint: outMirror.devnetMint,
      outDevnetMintSeed: outMirror.seed,
      outTokenDecimals: 6,
      inAmount: "25000000", // 25 USDC
      outAmount: "41250000", // 41.25 JUP
      vaultPublicKey: vault.publicKeyBase58,
    },
    clientDevnetState: {
      recentBlockhash: SAMPLE_BLOCKHASH,
      lastValidBlockHeight: 123456,
      inMintExists: true,
      outMintExists: false,
      vaultLamports: "500000000",
    },
  });

  const wire = base64ToBytes(built.swapTransaction);
  assert.ok(wire.length < 1232, `SPL->SPL tx fits Solana 1232B MTU (got ${wire.length}B)`);
  assert.equal(wire[0], 2, "Requires exactly 2 signatures: [0] user MWA, [1] Devnet Vault");
  assert.equal(built.mainnetMint, JUP_MAINNET);
  assert.equal(built.devnetMint, outMirror.devnetMint);
  assert.ok(wire.slice(1, 65).every((b) => b === 0), "Slot [0] must stay zeroed for user wallet");
  assert.ok(wire.slice(65, 129).some((b) => b !== 0), "Slot [1] must carry Vault Ed25519 signature");
});

test("v2 Devnet mirror mints omit freezeAuthority (35B InitializeMint2) and reverse-resolve cleanly", async () => {
  const vault = await getDevnetVaultSigner();
  const usdcMirror = await deriveDevnetMirrorMint(USDC_MAINNET, vault.publicKeyBase58);
  assert.ok(usdcMirror.seed.startsWith("v2:"), "v2 mirror mints must use freeze-free v2 seed prefix");

  const initIx = ixInitializeMint2({
    mintPubkey: usdcMirror.devnetMint,
    decimals: 6,
    mintAuthorityPubkey: vault.publicKeyBase58,
    freezeAuthorityMainnetMint: null,
  });
  assert.equal(initIx.data.length, 35, "InitializeMint2 with freezeAuthority=None must be exactly 35 bytes");
  assert.equal(initIx.data[0], 20, "Opcode 20 = InitializeMint2");
  assert.equal(initIx.data[34], 0, "Byte 34 = COption::None (zero freeze authority)");

  const resolved = await resolveDevnetMirrorMints([usdcMirror.devnetMint]);
  const hit = resolved.get(usdcMirror.devnetMint);
  assert.ok(hit, "Canonical v2 mirror mint must reverse-resolve without freezeAuthority tag");
  assert.equal(hit.mainnetMint, USDC_MAINNET);
  assert.equal(hit.decimals, 6);

  // Arbitrary Pump.fun / long-tail tokens embed VIGIL_M2 memo so they resolve universally with zero freeze authority
  const punchMint = "NV2RYH954cTJ3ckFUpvfqaQXU4ARqqDH3562nFSpump";
  const punchMirror = await deriveDevnetMirrorMint(punchMint, vault.publicKeyBase58);
  const rpcMemoFormat = `[98] VIGIL_M2:${punchMirror.devnetMint}:${punchMint}`;
  assert.equal(parseDevnetMirrorMemo(rpcMemoFormat, punchMirror.devnetMint), punchMint);
  assert.equal(parseDevnetMirrorMemo(rpcMemoFormat, usdcMirror.devnetMint), null);
});
