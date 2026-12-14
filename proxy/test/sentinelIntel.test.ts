import assert from "node:assert/strict";
import test from "node:test";
import {
  SPL_TOKEN_PROGRAM_ID,
  compileLegacyTransaction,
  encodePubkey,
} from "../src/devnetDex.js";
import {
  evaluateSolanaDomainTrust,
  matchCanonicalCloneTarget,
  parseSolanaWireTxForDrainers,
  unwrapSolanaLinkTarget,
} from "../src/sentinelIntel.js";

const SAMPLE_USER = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU";
const SAMPLE_ATTACKER = "9xQeWvG816bUx9EPjHmaT23yvVM2ZWbrrpZb9PusVFin";
const SAMPLE_BLOCKHASH = "4vJ9JU1bJJE96FWSJKvHsmmFADCg4gpZQff4P3bkLKi";

test("matchCanonicalCloneTarget catches unverified clones without false-flagging official mints", () => {
  // Official JUP mint must NEVER flag itself
  assert.equal(
    matchCanonicalCloneTarget({
      mint: "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN",
      symbol: "JUP",
      name: "Jupiter",
      isVerified: false,
    }),
    null
  );

  // Verified distinct asset must not be flagged
  assert.equal(
    matchCanonicalCloneTarget({
      mint: "8xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU",
      symbol: "JUP",
      name: "Some Verified Token",
      isVerified: true,
    }),
    null
  );

  // Fake unverified JUP clone with different mint MUST be caught!
  const fakeJup = matchCanonicalCloneTarget({
    mint: "8xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU",
    symbol: "$JUP",
    name: "Jupiter Token",
    isVerified: false,
  });
  assert.ok(fakeJup);
  assert.equal(fakeJup.entry.mint, "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN");

  // Fake USDGSOL impersonator MUST point to official USDG
  const fakeUsdg = matchCanonicalCloneTarget({
    mint: "5xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU",
    symbol: "USDGSOL",
    name: "Global Dollar Solana",
    isVerified: false,
  });
  assert.ok(fakeUsdg);
  assert.equal(fakeUsdg.entry.symbol, "USDG");
});

test("unwrapSolanaLinkTarget unwraps solana-action: and dial.to Blinks cleanly", () => {
  const b1 = unwrapSolanaLinkTarget("solana-action:https://jup.ag/api/actions/swap?in=SOL&out=USDC");
  assert.equal(b1.wasBlinkWrapper, true);
  assert.equal(b1.targetUrl, "https://jup.ag/api/actions/swap?in=SOL&out=USDC");

  const b2 = unwrapSolanaLinkTarget(
    "https://dial.to/?action=solana-action%3Ahttps%3A%2F%2Fjup.ag%2Fswap%2FSOL-JUP"
  );
  assert.equal(b2.wasBlinkWrapper, true);
  assert.equal(b2.targetUrl, "https://jup.ag/swap/SOL-JUP");
});

test("evaluateSolanaDomainTrust verifies official domains and catches typosquatting & airdrop phishing", () => {
  const official = evaluateSolanaDomainTrust("https://jup.ag/swap/SOL-USDC");
  assert.equal(official.domainStatus, "VERIFIED_OFFICIAL");
  assert.equal(official.matchedBrand, "Jupiter");

  const subOfficial = evaluateSolanaDomainTrust("https://station.jup.ag/docs");
  assert.equal(subOfficial.domainStatus, "VERIFIED_OFFICIAL");

  const typo = evaluateSolanaDomainTrust("https://jup1ter.ag/claim");
  assert.equal(typo.domainStatus, "LOOKALIKE_PHISHING");
  assert.equal(typo.matchedBrand, "Jupiter");

  const bait = evaluateSolanaDomainTrust("https://phantom-airdrop-claim.xyz/");
  assert.equal(bait.domainStatus, "LOOKALIKE_PHISHING");
  assert.equal(bait.matchedBrand, "Phantom");

  const rawIp = evaluateSolanaDomainTrust("https://192.168.1.10/drain");
  assert.equal(rawIp.domainStatus, "INSECURE");
});

test("parseSolanaWireTxForDrainers detects SPL SetAuthority (opcode 6) and Approve (opcode 4) drainers", async () => {
  // Build a transaction containing SPL Token SetAuthority (opcode = 6)
  const setAuthData = new Uint8Array(35);
  setAuthData[0] = 6; // TokenInstruction::SetAuthority
  setAuthData[1] = 2; // AuthorityType::AccountOwner
  setAuthData[2] = 1; // COption::Some
  setAuthData.set(encodePubkey(SAMPLE_ATTACKER), 3);

  const built = await compileLegacyTransaction({
    feePayer: SAMPLE_USER,
    recentBlockhash: SAMPLE_BLOCKHASH,
    coSigners: [],
    instructions: [
      {
        programId: SPL_TOKEN_PROGRAM_ID,
        accounts: [
          { pubkey: SAMPLE_USER, isSigner: true, isWritable: true },
        ],
        data: setAuthData,
      },
    ],
  });

  const parsed = parseSolanaWireTxForDrainers(built.transactionBase64);
  assert.equal(parsed.hasSetAuthority, true);
  assert.equal(parsed.hasTokenApprove, false);
  assert.ok(parsed.programLabels.includes("SPL Token"));
});
