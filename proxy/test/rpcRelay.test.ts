import test from "node:test";
import assert from "node:assert/strict";
import { ALLOWED_RELAY_RPC_METHODS, relaySolanaJsonRpc } from "../src/solanaRpc.js";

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
