import assert from "node:assert/strict";
import test from "node:test";
import {
  DEVNET_USDC_MINT,
  MAINNET_USDC_MINT,
  parsePayLinkParams,
  renderPayCheckoutHtml,
} from "../src/payPage.js";

const SAMPLE_WALLET = "C2XxYCNWBxdJS7SarF6pJz7aCAHTJSDZGEd56oLnSPhB";
const SAMPLE_REF = "DN2ukrDjXuypAU3QB8QrQDnvk12J2nqv69esDSAtniNq";

test("parsePayLinkParams resolves canonical Mainnet USDC mint and builds valid Solana Pay URI", () => {
  const url = new URL(
    `https://vigil.dejanmna.my.id/pay?to=${SAMPLE_WALLET}&a=1.81&t=USDC&ref=${SAMPLE_REF}&l=Dinner&p=Friend+1&f=Rp+33.333`,
  );
  const parsed = parsePayLinkParams(url);
  assert.ok(parsed);
  assert.equal(parsed.recipient, SAMPLE_WALLET);
  assert.equal(parsed.amount, "1.81");
  assert.equal(parsed.tokenSymbol, "USDC");
  assert.equal(parsed.splMint, MAINNET_USDC_MINT);
  assert.equal(parsed.reference, SAMPLE_REF);
  assert.equal(parsed.label, "Dinner");
  assert.equal(parsed.participant, "Friend 1");
  assert.equal(parsed.fiatLabel, "Rp 33.333");
  assert.equal(parsed.cluster, "mainnet");
  assert.ok(parsed.solanaPayUri.startsWith(`solana:${SAMPLE_WALLET}?`));
  assert.ok(parsed.solanaPayUri.includes(`spl-token=${MAINNET_USDC_MINT}`));
  assert.ok(parsed.solanaPayUri.includes(`reference=${SAMPLE_REF}`));

  const html = renderPayCheckoutHtml(parsed, url.origin);
  assert.ok(html.includes('property="og:title" content="Dinner: Rp 33.333 (1.81 USDC)"'));
  assert.ok(html.includes("Open Solana Wallet"));
  assert.ok(html.includes("Copy address"));
});

test("parsePayLinkParams supports Devnet cluster and escapes untrusted HTML", () => {
  const url = new URL(
    `https://vigil.dejanmna.my.id/pay?to=${SAMPLE_WALLET}&a=0.05&t=USDC&c=devnet&l=%3Cscript%3Ealert(1)%3C/script%3E`,
  );
  const parsed = parsePayLinkParams(url);
  assert.ok(parsed);
  assert.equal(parsed.cluster, "devnet");
  assert.equal(parsed.splMint, DEVNET_USDC_MINT);

  const html = renderPayCheckoutHtml(parsed, url.origin);
  assert.ok(!html.includes("<script>alert(1)</script>"));
  assert.ok(html.includes("&lt;script&gt;alert(1)&lt;/script&gt;"));
  assert.ok(html.includes("Solana Devnet"));
});

test("parsePayLinkParams rejects invalid Solana recipient addresses", () => {
  const badUrl = new URL("https://vigil.dejanmna.my.id/pay?to=not-a-wallet&a=1.0");
  assert.equal(parsePayLinkParams(badUrl), null);
});
