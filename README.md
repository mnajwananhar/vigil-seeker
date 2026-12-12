# VIGIL v4.1 — Liquid-Glass On-Chain Liquidity & Rug-Radar Companion for Solana Seeker

> **Track:** Long Tail Hackathon — Seeker Mobile Apps with CoinGecko Data  
> **Built natively for Android & Solana Seeker** from the official Solana Mobile `kotlin-compose-minimal` template (`Kotlin`, `Jetpack Compose`, `Coil`, `Seeker Connect 0.2.0`).

**VIGIL v4.1** turns a Solana Seeker phone into a pocket-ready **Solana DEX liquidity & rug-risk radar** crafted in a luminous **Liquid-Glass** native mobile finance design system (pearl-glacier atmospheric mist canvas, translucent `vigilGlass` frosted cards with specular top-left light rims, floating frosted bottom dock with scroll-edge fade mist, editorial Cobalt hairline underline tabs, Deep Cobalt `#0052FF` accent, tabular `Plus Jakarta Sans`, **100% live CoinGecko/GeckoTerminal/DexScreener token logos + real DEX micro-badges**, **custom semantic vector safety icons**, official **CoinGecko & GeckoTerminal brand attribution marks**, and a **brushed anodized titanium Solana Seeker Pass** card). Launch straight into live Solana Markets to inspect CoinGecko & GeckoTerminal telemetry driving a unified **0–100 Safety Score Engine**, **interactive touch-scrubbing `1H` | `24H` | `7D` OHLCV area charts**, a **CoinGecko Global vs Solana DEX price-spread detector**, a **live Solana Mainnet Portfolio X-Ray**, **native Seeker Connect (MWA 2.0)** Base58 signing & Devnet SPL Memo stamping, a **Liquid-Glass Alert Trigger Studio** with live spot delta + one-thumb presets + clean native heads-up Android alerts (custom Cobalt V-shield icon + threat haptics + shake-to-refresh), on-chain **Token-2022 Seeker Genesis Token (SGT)** verification, and a pinnable **frosted translucent glass 4×2 Android Home Screen Widget** with circular `SOL` & `SKR` logos and top-risk alert strip.

---

## Screenshots (Live on Android Emulator + Official Fake Wallet)

| Android Home Screen Widget | Interactive OHLCV & Global–DEX Spread | Mainnet Portfolio X-Ray (`toly.sol`) |
| :---: | :---: | :---: |
| ![Home Widget](docs/screenshots/00_home_widget.png) | ![Token Audit & Spread](docs/screenshots/02_token_audit.png) | ![Mainnet X-Ray](docs/screenshots/03_mainnet_xray.png) |

| Live CoinGecko DEX Radar | Native Heads-Up Sentinel Alert | Seeker Guardian & SGT Verifier |
| :---: | :---: | :---: |
| ![Radar Live](docs/screenshots/01_radar_live.png) | ![Heads-Up Alert](docs/screenshots/04_guards_alert.png) | ![Seeker Guardian](docs/screenshots/05_seeker_guardian.png) |

---

## Installable APK & Demo Video

- **Installable Signed Android APK (`2.41 MB` R8-optimized native release with Liquid-Glass UI, Coil real token logos, official DEX & CoinGecko/GeckoTerminal brand icons, brushed titanium Seeker Pass art, custom fonts & native vector icons):**  
  Included at [`release/vigil-seeker-v4.0.0.apk`](release/vigil-seeker-v4.0.0.apk) *(attach to your GitHub Release before submitting on Superteam Earn)*.
- **Full Feature-by-Feature Launch Film (`1920x1080`, 60fps CFR BT.709 H.264, `2m 51s`, `40.7 MB`, Host-GPU Live Emulator + Fake Wallet, `-14.0 LUFS` Broadcast Audio):**  
  Included at [`demo/vigil-seeker-demo.mp4`](demo/vigil-seeker-demo.mp4) *(10-act dark-to-light 60fps editorial walkthrough film in `Instrument Serif` + `Plus Jakarta Sans` explaining every tab, feature, and button with full uncropped handset framing, 3 selective gentle focuses, 1-shot tap ripples, local Qwen3-TTS narration, and 100% Whisper word-synced subtitles from Home Screen icon launch through frosted-glass 4×2 Home Widget payoff)*.

---

## How CoinGecko API is Used

CoinGecko and GeckoTerminal power VIGIL's core analytical engine across every screen — never just passive price text:

1. **Key-Free APK Security Architecture (Hosted Cloudflare Workers Proxy):**
   - **Zero CoinGecko API keys are ever bundled inside the Android APK or committed to GitHub.**
   - All market and on-chain DEX requests route by default through our live hosted **Cloudflare Workers** backend proxy (`https://vigil-coingecko-proxy.mnajwananhardej.workers.dev`, source in `proxy/src/worker.ts` + `proxy/wrangler.toml`), which holds `COINGECKO_API_KEY` strictly as an encrypted server-side Cloudflare secret (`wrangler secret put COINGECKO_API_KEY`), enforces response caching (`CACHE_TTL_MS`), and queries **CoinGecko Analyst / Pro** (`pro-api.coingecko.com/api/v3` + `/onchain/...`).
   - Reviewers can also run `proxy/` locally on Node.js (`proxy/src/server.ts`) or point **Seeker → Developer & proxy** to their own endpoint; if any proxy is unreachable, the app falls back gracefully to keyless public CoinGecko & GeckoTerminal feeds.
2. **Endpoints Consumed:**
   - **Market Overview & 7-Day Sparklines:** `GET /coins/markets?vs_currency=usd&ids=solana,jupiter-exchange-solana,bonk,seeker&sparkline=true&price_change_percentage=24h` — powers live `SOL`, `SKR`, `JUP`, `BONK`, and the Android Home Screen Widget (`GET /api/v1/widget`).
   - **Solana Trending DEX Pools:** `GET /networks/solana/trending_pools?include=base_token,dex` — feeds the live Radar feed across PumpSwap, Raydium, Meteora, and Orca.
   - **Multi-Timeframe OHLCV Candles (`1H` | `24H` | `7D`):** `GET /networks/solana/pools/{pool}/ohlcv/{minute|hour}` — rendered natively in Jetpack Compose `Canvas` with **live finger touch-scrubbing crosshair**, exact candle price, and UTC timestamps.
   - **CoinGecko Global vs Solana DEX Spread Detector:** Cross-references CoinGecko global spot price (`/simple/price`) against live GeckoTerminal Solana DEX pool execution price (`dexSpreadPct`) to detect on-chain price dislocations (`DEX_PRICE_DISLOCATION` signal).
   - **Mainnet Portfolio X-Ray (`GET /api/v1/wallet/:address/xray`):** Queries live Solana Mainnet RPC SPL token accounts (e.g., `toly.sol`) and batch-audits holdings via GeckoTerminal `/networks/solana/tokens/multi/{mints}` + CoinGecko `SOL/USD`, computing total USD value, portfolio health score, and flagging high-risk meme holdings with 1-tap drill-down into each token's full risk dossier.
   - **Instant Mint & Symbol Search:** `GET /search/pools?query={q}&network=solana&include=base_token,dex` — instant pool lookup by ticker (e.g., `BONK`) or Solana mint address.
3. **Deterministic 8-Signal Liquidity & Rug-Risk Engine (`proxy/src/riskEngine.ts` & `RiskScorer.kt`):**
   - Computes a transparent `0–100` risk score (`healthScore = 100 - riskScore`) from live CoinGecko/GeckoTerminal attributes:
     - Pool liquidity depth (`reserve_in_usd`)
     - Pool deployment age (`pool_created_at`)
     - FDV-to-liquidity overhang (`fdv_usd / reserve_in_usd`)
     - 1h buy/sell order-flow skew (`transactions.h1.buys` vs `sells`)
     - Active 1h / 24h drawdown velocity
     - Abnormal 24h volume-to-liquidity turnover on shallow pools
     - Unindexed long-tail status (`coingecko_coin_id == null`)
     - CoinGecko Global vs Solana DEX price dislocation (`|dexSpreadPct| >= 4%`)
4. **Mandatory Data Attribution:**
   - Every data-bearing screen, audit sheet, and the Android Home Screen Widget displays CoinGecko & GeckoTerminal attribution linking directly to [CoinGecko API](https://www.coingecko.com/en/api) and [GeckoTerminal](https://www.geckoterminal.com).

---

## How Solana Mobile is Used

1. **Official Solana Mobile Template & Native Android Craft:**
   - Scaffolded directly via `npx solana-mobile@latest create -t kotlin-compose-minimal`.
   - 100% native **Kotlin + Jetpack Compose** (no WebView/PWA wrapper), R8-minified to `2.4 MB` including 9 self-hosted TTF fonts (`Space Grotesk`, `Plus Jakarta Sans`, `IBM Plex Mono`), 25+ custom `VectorDrawable` icons/emblems (including semantic risk icons and custom monochrome V-shield status-bar icon), bespoke adaptive launcher icon, brushed anodized titanium Seeker Pass texture, official CoinGecko/GeckoTerminal/DEX brand marks, and dApp Store readiness.
2. **Seeker Connect (`com.solanamobile:seeker-connect:0.2.0` / MWA 2.0):**
   - Official `SeekerConnectButton`, `SeekerConnectDialogs`, `MwaSeekerLink`, and `SharedPreferencesAuthorizationCache`.
   - **`connect()`**: Authorizes Seed Vault, Phantom, Solflare, or the official Solana Mobile **Fake Wallet** on Android emulators.
   - **`signMessages()`**: Signs structured, timestamped **VIGIL Risk Attestations** binding live CoinGecko SOL/USD + token risk score to the connected wallet (zero SOL required).
   - **`signAndSendTransactions()`**: Constructs a pure-Kotlin Solana Legacy **SPL Memo v2** transaction (`MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr`) via live Devnet `getLatestBlockhash`, broadcasts through Seeker Connect, and links to Solana Explorer (Devnet), paired with a 1-tap Devnet SOL faucet helper.
3. **Seeker Hardware & Seeker Genesis Token (SGT) Verification:**
   - Queries Solana Token-2022 accounts (`TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb`) for membership in the official **Seeker Genesis Token (SGT)** group (`GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te`) and inspects device hardware (`Build.MANUFACTURER` / `Build.MODEL`) alongside live **SKR** CoinGecko pricing.
   - Verified Seeker / SGT holders unlock **Seeker Guardian Tier** (`12` Guard Sentinel slots vs `4` Standard). Includes a transparent **"Preview Seeker Guardian (Emulator)"** toggle in the Seeker tab so reviewers on standard emulators can inspect both tiers.
4. **Phone-Only Native Utility:**
   - **Android Home Screen Widget (`VigilHomeWidgetProvider.kt`):** Pin directly from the Seeker tab (`AppWidgetManager.requestPinAppWidget`) for always-on SOL/SKR/threat glanceability with a live `REFRESH` action and 1-tap launch.
   - **Tactile Threat Haptics (`HapticEngine.kt`):** Distinct Android `VibrationEffect` waveforms calibrated for Low, Moderate, High, and Critical risk tiers.
   - **Shake-to-Refresh Radar (`ShakeDetector.kt`):** Native Android `SensorManager` accelerometer gesture refreshes live CoinGecko pools on a physical shake.
   - **Native Android Heads-Up Alerts (`NotificationHelper.kt`):** Arms persistent price-drop and risk-score thresholds firing real high-priority Android heads-up notifications + haptics.

---

## Setup & Running Locally

### Prerequisites
- Node.js 20+
- JDK 17 or 21 + Android SDK (API 37)
- Android device or emulator with Solana Mobile **Fake Wallet** (`npx solana-mobile@latest device install fakewallet`)

### 1. CoinGecko Backend Proxy (Hosted Live + Local Option)
The signed APK already points out of the box to our live hosted **Cloudflare Workers** proxy (`https://vigil-coingecko-proxy.mnajwananhardej.workers.dev`, verify via `/api/v1/health`) holding our CoinGecko Analyst Pro key strictly as an encrypted server-side secret. To self-host on Cloudflare Workers or run locally:
```bash
cd proxy
cp .env.example .env
# Optional: set COINGECKO_API_KEY and COINGECKO_TIER=pro (or demo) in proxy/.env
npm install
npm run build
npm test
npm start
```
To deploy your own Cloudflare Workers edge instance:
```bash
cd proxy
wrangler deploy
wrangler secret put COINGECKO_API_KEY
```
*(You can also 1-click deploy `proxy/` to Render using the included `render.yaml`, or forward local port 3001 via `adb reverse tcp:3001 tcp:3001` and enter your URL in **Seeker → Developer & proxy**.)*

### 2. Build & Run the Android App
```bash
cd android
# Ensure local.properties points to your Android SDK path
./gradlew testDebugUnitTest assembleRelease
adb install -r -g app/build/outputs/apk/release/app-release.apk
```

### 3. Test All v4.1 Features on Emulator + Fake Wallet
1. Install Fake Wallet: `npx solana-mobile@latest device install fakewallet --grant`
2. Open **VIGIL** from the Android launcher → on **Markets**, switch the editorial underline filters (`All` / `Safe` / `Caution` / `High Risk`), search `BONK`, and tap `JUP` → switch `1H` / `24H` / `7D` → **drag across the OHLCV chart to scrub candles** → inspect the **CoinGecko Global vs Solana DEX Spread** bar → tap **Set -10% price alert**.
3. On **Wallet**, tap **Try toly.sol** to run a live Solana Mainnet SPL Portfolio X-Ray → tap any flagged holding (e.g., `MUSK`) to open its Risk Dossier. Then tap **Connect with Seeker** → approve in Fake Wallet → tap **Sign proof** to log a Base58 Risk Attestation.
4. On **Alerts**, use the Liquid-Glass Trigger Studio (`Price drop` / `Price target` / `Safety risk` editorial underline tabs + one-thumb presets) and tap the top-right notification bell icon to preview a clean native Android heads-up notification with custom Cobalt V-shield + haptics.
5. On **Seeker**, inspect SGT Token-2022 status, live `SKR` price, toggle **Preview Guardian mode** inside **Developer & proxy** to unlock 12 alert slots on the brushed titanium Seeker Pass, then tap **Pin home screen widget** → confirm **Add to home screen** → test live `Sync` and 1-tap launch from the frosted translucent glass 4×2 Home Widget.

---

## Project Structure

```text
vigil-seeker/
├── proxy/                  # CoinGecko & GeckoTerminal Proxy (Cloudflare Workers + Express Node) + 8-Signal Risk Engine
│   ├── src/                # worker.ts, server.ts, coingecko.ts, riskEngine.ts, solanaRpc.ts, runtimeEnv.ts, types.ts
│   ├── test/               # Automated unit tests (4/4 passing)
│   ├── wrangler.toml       # Cloudflare Workers deployment config (zero secrets)
│   └── .env.example        # Environment template (zero real keys)
├── android/                # Native Kotlin + Jetpack Compose + Seeker Connect Android App
│   └── app/src/main/java/com/vigilseeker/app/
│       ├── MainActivity.kt
│       ├── VigilViewModel.kt
│       ├── data/           # VigilApiClient, SolanaRpcClient, RiskScorer, GuardAlertStore
│       ├── widget/         # VigilHomeWidgetProvider (Native Android AppWidget)
│       ├── util/           # HapticEngine, ShakeDetector, NotificationHelper
│       └── ui/             # Native Flagship Finance Theme, Coil Token Logos, Interactive OHLCV Area Chart, 4 screens
├── release/                # Signed R8-minified APK (vigil-seeker-v4.0.0.apk, 2.4 MB)
├── docs/screenshots/       # 6 verified live emulator screenshots
├── demo/                   # 1080p cinematic feature-by-feature demo video
├── render.yaml             # 1-click Render deployment blueprint for proxy/
└── .env.example
```

---

## Data Attribution

- Market data powered by [CoinGecko](https://www.coingecko.com/en/api).
- On-chain Solana DEX pool data provided by [GeckoTerminal](https://www.geckoterminal.com).
