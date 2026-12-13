import assert from "node:assert/strict";
import test from "node:test";
import {
  SPL_TOKEN_PROGRAM_ID,
  base64ToBytes,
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
  parseDevnetMirrorMintAccountData,
} from "../src/devnetDex.js";

const SAMPLE_USER = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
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
        freezeAuthorityMainnetMint: JUP_MAINNET,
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
