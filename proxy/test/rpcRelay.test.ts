import test from "node:test";
import assert from "node:assert/strict";
import {
  ALLOWED_RELAY_RPC_METHODS,
  SGT_GROUP_ADDRESS,
  SGT_MINT_AUTHORITY,
  isOfficialSgtMintInfo,
  relaySolanaJsonRpc,
} from "../src/solanaRpc.js";

test("relaySolanaJsonRpc blocks disallowed admin/node methods with 403", async () => {
  const res = await relaySolanaJsonRpc("mainnet", {
    jsonrpc: "2.0",
    id: 1,
    method: "getClusterNodes",
    params: [],
  });
  assert.equal(res.status, 403);
  assert.ok(res.body.includes("not allowed"));
});

test("relaySolanaJsonRpc blocks oversized batches (> 25 items) with 400", async () => {
  const batch = Array.from({ length: 26 }, (_, i) => ({
    jsonrpc: "2.0",
    id: i + 1,
    method: "getSlot",
    params: [],
  }));
  const res = await relaySolanaJsonRpc("devnet", batch);
  assert.equal(res.status, 400);
});

test("relaySolanaJsonRpc rejects malformed empty payloads with 400", async () => {
  const res = await relaySolanaJsonRpc("devnet", []);
  assert.equal(res.status, 400);
});

test("ALLOWED_RELAY_RPC_METHODS includes essential wallet and broadcast methods", () => {
  assert.equal(ALLOWED_RELAY_RPC_METHODS.has("sendTransaction"), true);
  assert.equal(ALLOWED_RELAY_RPC_METHODS.has("getLatestBlockhash"), true);
  assert.equal(ALLOWED_RELAY_RPC_METHODS.has("getTokenAccountsByOwner"), true);
  assert.equal(ALLOWED_RELAY_RPC_METHODS.has("getBalance"), true);
  assert.equal(ALLOWED_RELAY_RPC_METHODS.has("getSignatureStatuses"), true);
});

test("isOfficialSgtMintInfo accepts real live SGT schema and rejects spoofed Token-2022 mints", () => {
  assert.equal(
    isOfficialSgtMintInfo({
      mintAuthority: SGT_MINT_AUTHORITY,
      extensions: [
        { extension: "metadataPointer", state: { metadataAddress: SGT_GROUP_ADDRESS } },
        { extension: "tokenGroupMember", state: { group: SGT_GROUP_ADDRESS } },
      ],
    }),
    true
  );
  // Spoofed group member without official mintAuthority -> rejected
  assert.equal(
    isOfficialSgtMintInfo({
      mintAuthority: "11111111111111111111111111111111",
      extensions: [
        { extension: "metadataPointer", state: { metadataAddress: SGT_GROUP_ADDRESS } },
        { extension: "tokenGroupMember", state: { group: SGT_GROUP_ADDRESS } },
      ],
    }),
    false
  );
  // Missing metadataPointer -> rejected
  assert.equal(
    isOfficialSgtMintInfo({
      mintAuthority: SGT_MINT_AUTHORITY,
      extensions: [
        { extension: "tokenGroupMember", state: { group: SGT_GROUP_ADDRESS } },
      ],
    }),
    false
  );
});
