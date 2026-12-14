/**
 * Authenticated CoinGecko Pro WebSocket G1 (OnchainSimpleTokenPrice) Relay
 * running on Cloudflare Workers WebSocketPair.
 *
 * Zero API keys ever ship in the Android APK: this Worker opens the authenticated
 * upstream socket to wss://stream.coingecko.com/v1 using env.COINGECKO_API_KEY,
 * handles CoinGecko's G1 subscribe handshake, normalizes live Solana ticks, and
 * answers client JSON ping heartbeats every 30s to defeat Cloudflare's 100s idle drop.
 */

const BASE58_MINT = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const G1_IDENTIFIER = JSON.stringify({ channel: "OnchainSimpleTokenPrice" });

// Ambient declarations for Cloudflare Workers WebSocketPair runtime
interface CfWebSocket {
  accept(): void;
  send(data: string): void;
  close(code?: number, reason?: string): void;
  addEventListener(type: string, listener: (event: any) => void): void;
  readonly readyState: number;
}

declare class WebSocketPair {
  0: CfWebSocket;
  1: CfWebSocket;
}

export function normalizeSubscribedMints(rawMints: unknown): string[] {
  if (!Array.isArray(rawMints)) return [];
  const unique = new Set<string>();
  for (const item of rawMints) {
    if (typeof item === "string") {
      const m = item.trim();
      if (BASE58_MINT.test(m)) {
        unique.add(m);
        if (unique.size >= 80) break;
      }
    }
  }
  return Array.from(unique);
}

export interface NormalizedLiveTick {
  type: "tick";
  mint: string;
  priceUsd: number;
  change24h: number | null;
  vol24h: number | null;
  liqUsd: number | null;
  ts: number;
}

/**
 * Parses a CoinGecko WebSocket G1 message frame into a compact client tick payload.
 * Returns null for control/handshake/non-G1 frames.
 */
export function parseCoinGeckoG1Tick(raw: Record<string, any>): NormalizedLiveTick | null {
  if (!raw || raw.c !== "G1") return null;
  const mint = typeof raw.ta === "string" ? raw.ta.trim() : "";
  const price = Number(raw.p);
  if (!BASE58_MINT.test(mint) || !Number.isFinite(price) || price <= 0) {
    return null;
  }
  const optNum = (v: unknown): number | null => {
    const n = Number(v);
    return v !== null && v !== undefined && Number.isFinite(n) ? n : null;
  };
  return {
    type: "tick",
    mint,
    priceUsd: price,
    change24h: optNum(raw.pp),
    vol24h: optNum(raw.v),
    liqUsd: optNum(raw.m),
    ts: Number.isFinite(Number(raw.t)) ? Number(raw.t) * 1000 : Date.now(),
  };
}

export async function handleLivePriceWebSocket(
  request: Request,
  apiKey: string | undefined
): Promise<Response> {
  const upgrade = request.headers.get("Upgrade") ?? "";
  if (upgrade.toLowerCase() !== "websocket") {
    return new Response(
      JSON.stringify({ error: "Expected WebSocket Upgrade header on /ws/live" }),
      { status: 426, headers: { "Content-Type": "application/json" } }
    );
  }
  const cleanKey = (apiKey ?? "").trim();
  if (!cleanKey) {
    return new Response(
      JSON.stringify({ error: "CoinGecko Pro API key is not configured on Worker" }),
      { status: 503, headers: { "Content-Type": "application/json" } }
    );
  }

  // Dial outbound authenticated WebSocket to CoinGecko Pro Stream v1 BEFORE accepting client upgrade
  // so upstream failures return HTTP 502/503 instead of a 101 -> 1011 reconnect storm.
  let upstream: CfWebSocket | undefined;
  let upstreamStatus = 502;
  try {
    const upstreamResp = (await fetch(
      `https://stream.coingecko.com/v1?x_cg_pro_api_key=${encodeURIComponent(cleanKey)}`,
      {
        headers: {
          Upgrade: "websocket",
          "User-Agent": "VIGIL-Seeker-Proxy/6.0",
        },
        signal: AbortSignal.timeout(8_000),
      }
    )) as unknown as { webSocket?: CfWebSocket; status: number };
    upstreamStatus = upstreamResp.status || 502;
    upstream = upstreamResp.webSocket;
  } catch (err) {
    return new Response(
      JSON.stringify({
        error: err instanceof Error ? err.message : "Upstream WebSocket dial failed",
      }),
      { status: 503, headers: { "Content-Type": "application/json" } }
    );
  }

  if (!upstream) {
    return new Response(
      JSON.stringify({
        error: "Upstream rejected WebSocket upgrade",
        upstreamStatus,
      }),
      { status: upstreamStatus === 429 ? 503 : 502, headers: { "Content-Type": "application/json" } }
    );
  }

  const pair = new WebSocketPair();
  const client = pair[0];
  const server = pair[1];
  server.accept();
  upstream.accept();

  let subscribedChannel = false;
  let pendingMints: string[] = [];

  // Optional initial ?mints= query param so clients can subscribe immediately on connect
  const url = new URL(request.url);
  const initialRaw = (url.searchParams.get("mints") ?? "").trim();
  if (initialRaw) {
    pendingMints = normalizeSubscribedMints(initialRaw.split(","));
  }

  const pushSetTokens = (mints: string[]) => {
    if (!upstream || !subscribedChannel || mints.length === 0) return;
    try {
      upstream.send(
        JSON.stringify({
          command: "message",
          identifier: G1_IDENTIFIER,
          data: JSON.stringify({
            "network_id:token_addresses": mints.map((m) => `solana:${m}`),
            action: "set_tokens",
          }),
        })
      );
    } catch {
      // ignore send errors on closing socket
    }
  };

  let closed = false;
  const closeBoth = (code = 1000, reason = "closed") => {
    if (closed) return;
    closed = true;
    try {
      server.close(code, reason);
    } catch {
      // ignore
    }
    try {
      upstream?.close(code, reason);
    } catch {
      // ignore
    }
  };

  upstream.addEventListener("message", (event: { data?: string }) => {
    if (typeof event.data !== "string") return;
    let msg: Record<string, any>;
    try {
      msg = JSON.parse(event.data);
    } catch {
      return;
    }

    // Step 1: CoinGecko welcomes with code 3000 -> subscribe to G1 channel
    if (msg.code === 3000 || msg.type === "welcome") {
      try {
        upstream?.send(JSON.stringify({ command: "subscribe", identifier: G1_IDENTIFIER }));
      } catch {
        // ignore
      }
      return;
    }

    // Step 2: CoinGecko confirms subscription -> push any queued mints
    if (msg.type === "confirm_subscription" || msg.code === 2000) {
      if (!subscribedChannel) {
        subscribedChannel = true;
        try {
          server.send(JSON.stringify({ type: "ready", channel: "G1", ts: Date.now() }));
        } catch {
          // ignore
        }
        if (pendingMints.length > 0) {
          pushSetTokens(pendingMints);
        }
      }
      return;
    }

    // Step 3: Live price tick packet
    const tick = parseCoinGeckoG1Tick(msg);
    if (tick) {
      try {
        server.send(JSON.stringify(tick));
      } catch {
        // ignore
      }
    }
  });

  server.addEventListener("message", (event: { data?: string }) => {
    if (typeof event.data !== "string") return;
    let msg: Record<string, any>;
    try {
      msg = JSON.parse(event.data);
    } catch {
      return;
    }

    // Application-level heartbeat (defeats Cloudflare 100s idle drop)
    if (msg.type === "ping") {
      try {
        server.send(JSON.stringify({ type: "pong", ts: Date.now() }));
      } catch {
        // ignore
      }
      return;
    }

    if (msg.type === "subscribe") {
      const mints = normalizeSubscribedMints(msg.mints);
      pendingMints = mints;
      if (subscribedChannel && mints.length > 0) {
        pushSetTokens(mints);
        try {
          server.send(JSON.stringify({ type: "subscribed", count: mints.length, ts: Date.now() }));
        } catch {
          // ignore
        }
      }
    }
  });

  server.addEventListener("close", () => closeBoth(1000, "client_closed"));
  server.addEventListener("error", () => closeBoth(1011, "client_error"));
  upstream.addEventListener("close", () => closeBoth(1001, "upstream_closed"));
  upstream.addEventListener("error", () => closeBoth(1011, "upstream_error"));

  return new Response(null, { status: 101, webSocket: client } as any);
}
