# VIGIL — On-Chain Liquidity & Rug-Radar Companion for Solana Seeker

> **Track:** Long Tail Hackathon — Seeker Mobile Apps with CoinGecko Data  
> **Built natively for Android & Solana Seeker** from the official Solana Mobile `kotlin-compose-minimal` template (`Kotlin`, `Jetpack Compose`, `Seeker Connect 0.2.0`).

**VIGIL** turns a Solana Seeker phone into a pocket-ready, haptic-alerted **Solana DEX liquidity & rug-risk radar**. Before signing a mobile swap or while holding volatile SPL tokens away from a desktop terminal, VIGIL analyzes live CoinGecko & GeckoTerminal pool telemetry into a transparent **0–100 Risk / Health Score**, delivers tactile threat-level haptic pulses and native Android notifications, verifies **Seeker Genesis Token (SGT)** ownership on-chain, and lets traders cryptographically **sign risk attestations** or **stamp immutable SPL Memo v2 records on Solana Devnet** via **Seeker Connect (MWA 2.0)**.

---

## Screenshots (Live on Android Emulator + Fake Wallet)

| Live CoinGecko & DEX Radar | Token Risk Audit & 24h OHLCV | Seeker Connect + Signed Proof | Seeker Guardian & SGT Verifier |
| :---: | :---: | :---: | :---: |
| ![Radar Live](docs/screenshots/01_radar_live.png) | ![Token Risk Audit](docs/screenshots/02_token_audit.png) | ![Wallet Connected and Signed](docs/screenshots/03_wallet_signed.png) | ![Seeker Guardian](docs/screenshots/05_seeker_guardian.png) |

---

## Installable APK & Demo Video

- **Installable Signed Android APK (`1.41 MB` R8-optimized native release):**  
  Included at [`release/vigil-seeker-v1.0.0.apk`](release/vigil-seeker-v1.0.0.apk) *(attach to your GitHub Release before submitting on Superteam Earn)*.
- **Demo Video (Live Emulator + Fake Wallet Connect & Sign Walkthrough):**  
  Included at [`demo/vigil-seeker-demo.mp4`](demo/vigil-seeker-demo.mp4) *(upload publicly to YouTube / Loom / X and paste the public link into your Superteam Earn submission)*.

---

## How CoinGecko API is Used

CoinGecko and GeckoTerminal data drive VIGIL's core decision engine — not merely passive price labels:

1. **Key-Free APK Security Architecture (Proxy-First):**
   - **Zero CoinGecko API keys are ever bundled inside the Android APK or committed to GitHub.**
   - All market and on-chain DEX requests route through the included Node.js/TypeScript backend proxy (`proxy/`), which holds `COINGECKO_API_KEY` strictly server-side via `.env`, enforces in-memory response caching (`CACHE_TTL_MS`), and supports **CoinGecko Analyst / Pro** (`pro-api.coingecko.com/api/v3` + `/onchain/...`), **CoinGecko Demo** (`api.coingecko.com/api/v3`), or keyless public tiers.
   - If a reviewer sideloads the standalone `.apk` without running the local proxy first, the app falls back gracefully to keyless public CoinGecko & GeckoTerminal endpoints so live data works out of the box.
2. **Endpoints Consumed:**
   - **Market Overview & 7-Day Sparkline:** `GET /coins/markets?vs_currency=usd&ids=solana,jupiter-exchange-solana,bonk,seeker&sparkline=true&price_change_percentage=24h` — powers live `SOL`, `SKR` (Solana Mobile ecosystem token), `JUP`, and `BONK` telemetry plus live USD valuation of connected wallet balances.
   - **Solana Trending DEX Pools:** `GET /networks/solana/trending_pools?include=base_token,dex` — feeds the live Radar feed across PumpSwap, Raydium, Meteora, and Orca.
   - **Deep Mint Audit & Top Pools:** `GET /networks/solana/tokens/{mint}?include=top_pools` — powers instant mint-address rug audits.
   - **24h Hourly OHLCV Candles:** `GET /networks/solana/pools/{pool}/ohlcv/hour?aggregate=1&limit=24` — rendered natively in Compose `Canvas` inside the Token Risk Audit Sheet.
   - **Live Pool Search:** `GET /search/pools?query={q}&network=solana&include=base_token,dex` — instant token/pool search.
3. **Deterministic 7-Signal Liquidity & Rug-Risk Engine (`proxy/src/riskEngine.ts` & `RiskScorer.kt`):**
   - Computes a `0–100` risk score (`healthScore = 100 - riskScore`) from live CoinGecko/GeckoTerminal attributes:
     - Pool liquidity depth (`reserve_in_usd`)
     - Pool deployment age (`pool_created_at`)
     - FDV-to-liquidity overhang (`fdv_usd / reserve_in_usd`)
     - 1h buy/sell order-flow skew (`transactions.h1.buys` vs `sells`)
     - Active 1h / 24h drawdown velocity
     - Abnormal 24h volume-to-liquidity turnover on shallow pools
     - Unindexed long-tail status (`coingecko_coin_id == null`)
4. **Data Attribution:**
   - Every data-bearing screen and audit sheet displays clickable CoinGecko & GeckoTerminal attribution linking directly to [CoinGecko API](https://www.coingecko.com/en/api) and [GeckoTerminal](https://www.geckoterminal.com).

---

## How Solana Mobile is Used

1. **Official Solana Mobile Template & Native Android Craft:**
   - Scaffolded directly via `npx solana-mobile@latest create -t kotlin-compose-minimal`.
   - 100% native **Kotlin + Jetpack Compose** (no wrapped webview/PWA), R8-minified to `1.41 MB`, custom adaptive launcher icon, clean Material 3 Obsidian Ledger dark theme, and dApp Store readiness.
2. **Seeker Connect (`com.solanamobile:seeker-connect:0.2.0` / MWA 2.0):**
   - Official `SeekerConnectButton`, `SeekerConnectDialogs`, `MwaSeekerLink`, and `SharedPreferencesAuthorizationCache`.
   - **`connect()`**: Authorizes Seed Vault, Phantom, Solflare, or the official Solana Mobile **Fake Wallet** on Android emulators.
   - **`signMessages()`**: Signs structured, timestamped **VIGIL Risk Attestations** binding live CoinGecko SOL/USD + token risk score to the connected wallet (zero SOL required).
   - **`signAndSendTransactions()`**: Constructs a pure-Kotlin Solana Legacy **SPL Memo v2** transaction (`MemoSq4gqABAXKb96qnH8TysNcWxMyWCqXgDLGmfcHr`) via live Devnet `getLatestBlockhash`, broadcasts it through Seeker Connect, and links directly to Solana Explorer (Devnet), paired with a 1-tap Devnet SOL faucet helper.
3. **Seeker Hardware & Seeker Genesis Token (SGT) Verification:**
   - Queries Solana Token-2022 accounts (`TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb`) for membership in the official **Seeker Genesis Token (SGT)** group (`GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te`) and inspects device hardware (`Build.MANUFACTURER` / `Build.MODEL`) alongside live **SKR** CoinGecko pricing.
   - Verified Seeker / SGT holders unlock **Seeker Guardian Tier** (`12` Guard Sentinel alert slots vs `4` Standard). Includes a transparent **"Preview Seeker Guardian (Emulator)"** switch in the Seeker tab so reviewers on standard emulators can test both tiers.
4. **Phone-Only Native Utility:**
   - **Tactile Threat Haptics (`HapticEngine.kt`):** Distinct Android `VibrationEffect` waveforms for Low, Moderate, High, and Critical rug-risk tokens.
   - **Shake-to-Refresh Radar (`ShakeDetector.kt`):** Native Android `SensorManager` accelerometer gesture refreshes live CoinGecko pools on a physical shake.
   - **Native Android Guard Sentinel (`NotificationHelper.kt`):** Arms persistent price-drop and risk-score thresholds that fire real Android high-priority heads-up notifications + haptics.

---

## Setup & Running Locally

### Prerequisites
- Node.js 20+
- JDK 17 or 21 + Android SDK (API 37)
- Android device or emulator with Solana Mobile **Fake Wallet** (`npx solana-mobile@latest device install fakewallet`)

### 1. Run the CoinGecko Backend Proxy
```bash
cd proxy
cp .env.example .env
# Optional: set COINGECKO_API_KEY and COINGECKO_TIER=pro (or demo) in proxy/.env
npm install
npm run build
npm test
npm start
```
The proxy listens on `http://0.0.0.0:3001`. For Android emulator testing, forward the port via ADB:
```bash
adb reverse tcp:3001 tcp:3001
```
*(You can also 1-click deploy `proxy/` to Render using the included `render.yaml` and enter the HTTPS URL in the app's **Seeker → CoinGecko Proxy Endpoint** card.)*

### 2. Build & Run the Android App
```bash
cd android
# Ensure local.properties points to your Android SDK path
./gradlew testDebugUnitTest assembleRelease
adb install -r -g app/build/outputs/apk/release/app-release.apk
```

### 3. Test Connect & Sign with Fake Wallet (Emulator)
1. Install Fake Wallet: `npx solana-mobile@latest device install fakewallet --grant`
2. Open **VIGIL** → browse live Solana pools on **Radar** → tap any pool to open the haptic Risk Audit Sheet & 24h OHLCV chart.
3. Open **Wallet** tab → tap **Connect with Seeker** → approve in Fake Wallet → tap **Sign Risk Attestation Message (MWA)** (or **Airdrop 1 SOL** → **Devnet Memo Tx**).
4. Open **Guards** tab → tap **Test Alert & Haptic** to fire a live native Android heads-up notification.
5. Open **Seeker** tab → inspect SGT Token-2022 verification, live SKR CoinGecko price, and toggle **Preview Seeker Guardian (Emulator)**.

---

## Project Structure

```text
vigil-seeker/
├── proxy/                  # Node.js/TypeScript CoinGecko & GeckoTerminal Proxy + Risk Engine
│   ├── src/                # server.ts, coingecko.ts, riskEngine.ts, solanaRpc.ts, types.ts
│   ├── test/               # Automated unit tests (4/4 passing)
│   └── .env.example        # Environment template (zero real keys)
├── android/                # Native Kotlin + Jetpack Compose + Seeker Connect Android App
│   └── app/src/main/java/com/vigilseeker/app/
│       ├── MainActivity.kt
│       ├── VigilViewModel.kt
│       ├── data/           # VigilApiClient, SolanaRpcClient, RiskScorer, GuardAlertStore
│       ├── util/           # HapticEngine, ShakeDetector, NotificationHelper
│       └── ui/             # Obsidian Ledger Theme, Canvas charts, 4 native screens
├── release/                # Signed R8-minified APK (vigil-seeker-v1.0.0.apk)
├── docs/screenshots/       # Live emulator screenshots
├── demo/                   # Live recorded demo video
├── render.yaml             # 1-click Render deployment blueprint for proxy/
└── .env.example
```

---

## Data Attribution

- Market data powered by [CoinGecko](https://www.coingecko.com/en/api).
- On-chain Solana DEX pool data provided by [GeckoTerminal](https://www.geckoterminal.com).
