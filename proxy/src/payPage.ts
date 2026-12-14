const BASE58_ADDR = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const POSITIVE_AMOUNT = /^\d+(?:\.\d{1,9})?$/;

export const MAINNET_USDC_MINT = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
export const DEVNET_USDC_MINT = "4zMMC9srt5Ri5X14GAgXhaHii3GnPAEERYPJgZJDncDU";

export interface PayLinkParams {
  recipient: string;
  amount: string | null;
  tokenSymbol: string;
  splMint: string | null;
  reference: string | null;
  label: string;
  participant: string | null;
  fiatLabel: string | null;
  cluster: "mainnet" | "devnet";
  solanaPayUri: string;
}

function escapeHtml(raw: string): string {
  return raw
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;")
    .replace(/'/g, "&#39;");
}

function shortAddr(addr: string): string {
  if (addr.length <= 12) return addr;
  return `${addr.slice(0, 6)}...${addr.slice(-6)}`;
}

export function parsePayLinkParams(url: URL): PayLinkParams | null {
  const recipient = (url.searchParams.get("to") ?? url.searchParams.get("r") ?? "").trim();
  if (!BASE58_ADDR.test(recipient)) return null;

  const cluster: "mainnet" | "devnet" =
    (url.searchParams.get("c") ?? url.searchParams.get("cluster") ?? "").toLowerCase() === "devnet"
      ? "devnet"
      : "mainnet";

  const rawAmount = (url.searchParams.get("a") ?? url.searchParams.get("amount") ?? "").trim();
  const amount = rawAmount && POSITIVE_AMOUNT.test(rawAmount) && Number(rawAmount) > 0 ? rawAmount : null;

  const rawToken = (url.searchParams.get("t") ?? url.searchParams.get("token") ?? "SOL")
    .trim()
    .toUpperCase()
    .slice(0, 12);
  const tokenSymbol = rawToken || "SOL";

  const explicitMint = (url.searchParams.get("m") ?? url.searchParams.get("mint") ?? "").trim();
  let splMint: string | null = BASE58_ADDR.test(explicitMint) ? explicitMint : null;
  if (!splMint && tokenSymbol === "USDC") {
    splMint = cluster === "devnet" ? DEVNET_USDC_MINT : MAINNET_USDC_MINT;
  }

  const rawRef = (url.searchParams.get("ref") ?? url.searchParams.get("reference") ?? "").trim();
  const reference = BASE58_ADDR.test(rawRef) ? rawRef : null;

  const label = (url.searchParams.get("l") ?? url.searchParams.get("label") ?? "VIGIL Payment")
    .trim()
    .slice(0, 64) || "VIGIL Payment";
  const participant = (url.searchParams.get("p") ?? url.searchParams.get("for") ?? "")
    .trim()
    .slice(0, 40) || null;
  const fiatLabel = (url.searchParams.get("f") ?? url.searchParams.get("fiat") ?? "")
    .trim()
    .slice(0, 32) || null;

  const queryParts: string[] = [];
  if (amount) queryParts.push(`amount=${encodeURIComponent(amount)}`);
  if (splMint) queryParts.push(`spl-token=${encodeURIComponent(splMint)}`);
  if (reference) queryParts.push(`reference=${encodeURIComponent(reference)}`);
  if (label) queryParts.push(`label=${encodeURIComponent(label)}`);
  const msg = participant ? `${label} (${participant})` : label;
  if (msg) queryParts.push(`message=${encodeURIComponent(msg)}`);
  const solanaPayUri = queryParts.length > 0 ? `solana:${recipient}?${queryParts.join("&")}` : `solana:${recipient}`;

  return {
    recipient,
    amount,
    tokenSymbol,
    splMint,
    reference,
    label,
    participant,
    fiatLabel,
    cluster,
    solanaPayUri,
  };
}

export function renderPayCheckoutHtml(params: PayLinkParams, origin: string): string {
  const cryptoDisplay = params.amount ? `${params.amount} ${params.tokenSymbol}` : `Pay in ${params.tokenSymbol}`;
  const ogTitle = params.fiatLabel && params.amount
    ? `${params.label}: ${params.fiatLabel} (${cryptoDisplay})`
    : `${params.label}: ${cryptoDisplay}`;
  const ogDesc = params.participant
    ? `Request for ${params.participant} to ${shortAddr(params.recipient)} on Solana. Tap to pay with Phantom, Solflare, or VIGIL.`
    : `Solana payment request to ${shortAddr(params.recipient)}. Tap to pay with Phantom, Solflare, or VIGIL.`;
  const iconUrl = `${origin.replace(/\/+$/, "")}/vex-icon.png`;

  const safeTitle = escapeHtml(params.label);
  const safeOgTitle = escapeHtml(ogTitle);
  const safeOgDesc = escapeHtml(ogDesc);
  const safeCrypto = escapeHtml(cryptoDisplay);
  const safeFiat = params.fiatLabel ? escapeHtml(params.fiatLabel) : "";
  const safeParticipant = params.participant ? escapeHtml(params.participant) : "";
  const safeRecipient = escapeHtml(params.recipient);
  const safeShortRecipient = escapeHtml(shortAddr(params.recipient));
  const safeSolanaUri = escapeHtml(params.solanaPayUri);
  const safeAmountRaw = params.amount ? escapeHtml(params.amount) : "";
  const isDevnet = params.cluster === "devnet";

  return `<!DOCTYPE html>
<html lang="en">
<head>
  <meta charset="utf-8" />
  <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover" />
  <title>${safeOgTitle} | VIGIL</title>
  <meta name="theme-color" content="#121110" />
  <meta property="og:type" content="website" />
  <meta property="og:site_name" content="VIGIL on Solana" />
  <meta property="og:title" content="${safeOgTitle}" />
  <meta property="og:description" content="${safeOgDesc}" />
  <meta property="og:image" content="${escapeHtml(iconUrl)}" />
  <meta name="twitter:card" content="summary" />
  <meta name="twitter:title" content="${safeOgTitle}" />
  <meta name="twitter:description" content="${safeOgDesc}" />
  <meta name="twitter:image" content="${escapeHtml(iconUrl)}" />
  <link rel="icon" type="image/png" href="${escapeHtml(iconUrl)}" />
  <style>
    * { box-sizing: border-box; margin: 0; padding: 0; }
    body {
      font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Inter, sans-serif;
      background: radial-gradient(circle at 50% -10%, rgba(255, 102, 26, 0.18), transparent 52%), #121110;
      color: #F6F3EE;
      min-height: 100vh;
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 20px 16px;
    }
    .card {
      width: 100%;
      max-width: 420px;
      background: #1B1917;
      border: 1px solid rgba(255, 255, 255, 0.08);
      border-radius: 24px;
      padding: 24px 20px;
      box-shadow: 0 24px 64px rgba(0, 0, 0, 0.45);
    }
    .brand-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
      margin-bottom: 20px;
    }
    .brand {
      display: flex;
      align-items: center;
      gap: 10px;
      font-weight: 800;
      font-size: 15px;
      letter-spacing: 0.02em;
    }
    .brand img {
      width: 30px;
      height: 30px;
      border-radius: 9px;
    }
    .net-pill {
      font-size: 11px;
      font-weight: 700;
      padding: 5px 10px;
      border-radius: 999px;
      background: ${isDevnet ? "rgba(245, 158, 11, 0.16)" : "rgba(52, 211, 153, 0.14)"};
      color: ${isDevnet ? "#FBBF24" : "#34D399"};
    }
    .title {
      font-size: 20px;
      font-weight: 800;
      letter-spacing: -0.02em;
      text-align: center;
    }
    .for-line {
      margin-top: 6px;
      text-align: center;
      font-size: 13px;
      color: #A8A095;
    }
    .amount-box {
      margin: 20px 0;
      padding: 20px 16px;
      border-radius: 18px;
      background: #24211E;
      border: 1px solid rgba(255, 255, 255, 0.06);
      text-align: center;
    }
    .crypto {
      font-size: 32px;
      font-weight: 800;
      letter-spacing: -0.03em;
      color: #F6F3EE;
      font-variant-numeric: tabular-nums;
    }
    .fiat {
      margin-top: 6px;
      font-size: 15px;
      font-weight: 600;
      color: #FF7A38;
    }
    .primary-btn {
      display: flex;
      align-items: center;
      justify-content: center;
      width: 100%;
      height: 52px;
      border-radius: 14px;
      background: #FF661A;
      color: #141210;
      font-size: 15px;
      font-weight: 800;
      text-decoration: none;
      border: none;
      cursor: pointer;
      transition: transform 0.12s ease, opacity 0.12s ease;
    }
    .primary-btn:active { transform: scale(0.98); opacity: 0.92; }
    .action-row {
      display: grid;
      grid-template-columns: ${params.amount ? "1fr 1fr" : "1fr"};
      gap: 10px;
      margin-top: 10px;
    }
    .sec-btn {
      height: 44px;
      border-radius: 12px;
      background: #282522;
      border: 1px solid rgba(255, 255, 255, 0.08);
      color: #F6F3EE;
      font-size: 13px;
      font-weight: 700;
      cursor: pointer;
    }
    .sec-btn:active { background: #332F2B; }
    .meta-box {
      margin-top: 16px;
      padding: 13px 14px;
      border-radius: 14px;
      background: rgba(255, 255, 255, 0.03);
      border: 1px solid rgba(255, 255, 255, 0.06);
      font-size: 12px;
      color: #A8A095;
      line-height: 1.5;
    }
    .addr-line {
      margin-top: 4px;
      font-family: ui-monospace, SFMono-Regular, Menlo, monospace;
      color: #E7E2DA;
      font-size: 11.5px;
      word-break: break-all;
    }
    .hint {
      margin-top: 14px;
      text-align: center;
      font-size: 11.5px;
      color: #857D73;
      line-height: 1.45;
    }
    .toast {
      position: fixed;
      bottom: 24px;
      left: 50%;
      transform: translateX(-50%);
      background: #2C2925;
      color: #F6F3EE;
      border: 1px solid rgba(255, 102, 26, 0.45);
      padding: 10px 16px;
      border-radius: 999px;
      font-size: 13px;
      font-weight: 600;
      opacity: 0;
      pointer-events: none;
      transition: opacity 0.18s ease;
    }
    .toast.show { opacity: 1; }
  </style>
</head>
<body>
  <main class="card">
    <div class="brand-row">
      <div class="brand">
        <img src="${escapeHtml(iconUrl)}" alt="VIGIL" />
        <span>VIGIL Split Pay</span>
      </div>
      <span class="net-pill">${isDevnet ? "Solana Devnet" : "Solana Mainnet"}</span>
    </div>

    <h1 class="title">${safeTitle}</h1>
    ${safeParticipant ? `<p class="for-line">Share for <strong style="color:#F6F3EE">${safeParticipant}</strong></p>` : `<p class="for-line">Pay to <strong style="color:#F6F3EE">${safeShortRecipient}</strong></p>`}

    <div class="amount-box">
      <div class="crypto">${safeCrypto}</div>
      ${safeFiat ? `<div class="fiat">${safeFiat}</div>` : ""}
    </div>

    <a class="primary-btn" href="${safeSolanaUri}">Open Solana Wallet</a>

    <div class="action-row">
      <button class="sec-btn" type="button" onclick="copyText('${safeRecipient}', 'Wallet address copied')">Copy address</button>
      ${params.amount ? `<button class="sec-btn" type="button" onclick="copyText('${safeAmountRaw}', 'Exact amount copied')">Copy ${safeAmountRaw} ${escapeHtml(params.tokenSymbol)}</button>` : ""}
    </div>

    <div class="meta-box">
      <div>Recipient wallet</div>
      <div class="addr-line">${safeRecipient}</div>
    </div>

    <p class="hint">
      Works with Phantom, Solflare, Backpack, and VIGIL.<br />
      Once confirmed on Solana, the host's split bill updates automatically.
    </p>
  </main>

  <div id="toast" class="toast"></div>
  <script>
    let toastTimer;
    function copyText(val, msg) {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        navigator.clipboard.writeText(val).then(function() { showToast(msg); }).catch(function() { fallbackCopy(val, msg); });
      } else {
        fallbackCopy(val, msg);
      }
    }
    function fallbackCopy(val, msg) {
      var ta = document.createElement('textarea');
      ta.value = val;
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      try { document.execCommand('copy'); showToast(msg); } catch (e) {}
      document.body.removeChild(ta);
    }
    function showToast(msg) {
      var el = document.getElementById('toast');
      el.textContent = msg;
      el.classList.add('show');
      clearTimeout(toastTimer);
      toastTimer = setTimeout(function() { el.classList.remove('show'); }, 2200);
    }
  </script>
</body>
</html>`;
}
