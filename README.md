# VIGIL

Android security bodyguard and daily Solana trading app built natively for Solana Seeker (Kotlin + Jetpack Compose).

On desktop, Solana traders have browser extensions to catch fake sites and bad tokens. On mobile, you get a contract address or claim link on X, Telegram, or WhatsApp and have to bounce between four tabs just to check it. Most people do not bother and end up signing blind.

VIGIL fixes that at the Android OS level.

- **Demo Video (2m 54s):** [Watch on X](https://x.com/dejanmna90jm/status/2132969547426926933) | [YouTube Mirror](https://youtu.be/6X-OIR8qjNo) | [Backup Channel](https://www.youtube.com/@argmna2416)
- **Installable APK:** [GitHub Releases](https://github.com/mnajwananhar/vigil-seeker/releases/latest) or [`release/vigil-seeker-v1.0.0.apk`](release/vigil-seeker-v1.0.0.apk)

---

## Three Core Pillars

### 1. Scan Any Screen (OS-Level Android Overlay)
Turn on Screen Radar once inside **Settings -> Quick Scan, Widget & Alerts**. After that, VIGIL works over X, Telegram, WhatsApp, Chrome, or Gallery without copying text or switching apps.
- **Hold Power 2s (Android Digital Assistant):** Freezes the current screen, reads QR codes, Solana contract addresses (including wrapped multi-line CAs), `.skr` names, and URLs via `AssistStructure` and ML Kit OCR/Barcode, runs a live 0.1 SOL round-trip exit test on Jupiter plus CoinGecko fair-price checks, and floats the audit right over the app.
- **Quick Settings Tile (`VIGIL Scan`):** Swipe down the Android control panel and tap the VIGIL tile to collapse the shade, run the scan sweep, and automatically audit copied CAs, links, or `.skr` names right over any app.

| Screen Scan & Widget Setup | Floating Audit over X (`Hold Power 2s`) | Phishing Blocked over X (`Quick Tile`) |
| :---: | :---: | :---: |
| ![Quick Scan Setup](docs/screenshots/25_quick_scan_setup.png) | ![Floating Bonk Audit](docs/screenshots/01_scan_bonk_over_x.png) | ![Floating Phishing Block](docs/screenshots/02_scan_phishing_x.png) |

### 2. On-Chain Bubble Forensics & 3-Layer Wallet Watch
- **Token Chart, Safety & Bubble Map:** Open any token to inspect native OHLCV pool charts, live exit cost, mint/freeze authority, CoinGecko fair-price spread, and an interactive holder graph of the top 32 holders (transfers and shared funders checked across the top 16 non-pool wallets). Tap **Connected only** to hide independent wallets and isolate linked insider rings.
- **Wallet Watch:** Follow any Solana wallet or `.skr` domain, search across 100+ held tokens with live USD pricing, open **Flow Map**, and tap **Trace deeper** to expand funding trees up to Layer 3. Set price alerts, exit plans, and background push notifications.

| Token OHLCV Chart & Overview | Live Safety & Exit Simulation | Bubble Map (`Connected only`) |
| :---: | :---: | :---: |
| ![Token OHLCV Chart](docs/screenshots/27_token_chart_ohlcv.png) | ![Token Safety](docs/screenshots/03_token_safety.png) | ![Bubble Forensics](docs/screenshots/04_bubble_forensics.png) |

| Wallet Watch (`106 Tokens`) | Layer 3 Funding Flow |
| :---: | :---: |
| ![Wallet Watch](docs/screenshots/05_wallet_watch.png) | ![Watch Layer 3](docs/screenshots/06_watch_layer3.png) |

### 3. Phone-to-Phone NFC Tap-to-Pay & Send Guard
- **NFC Tap-to-Pay:** Open **Receive**, optionally enter a USD amount (`$5` converts live to SOL or USDC), and VIGIL broadcasts a Solana Pay URI over Android Host Card Emulation (`AID D2760000850101`) alongside a dynamic QR code. Touch two phones top-to-top to hand the payment straight into the sender's Send screen.
- **Send Guard & Receipt:** Validates recipient accounts on-chain, blocks over-balance transfers, highlights the first 6 and last 6 characters (`6+6`) before signing via Mobile Wallet Adapter, and shows a confirmed receipt with a Solscan link.

| Receive (`$5` QR + Active NFC) | Send Guard Review (`6+6`) | Confirmed MWA Receipt |
| :---: | :---: | :---: |
| ![Receive NFC QR](docs/screenshots/07_receive_nfc_qr.png) | ![Send Review 6+6](docs/screenshots/08_send_guard_review.png) | ![Confirmed Receipt](docs/screenshots/09_confirmed_receipt.png) |

---

## Full App Walkthrough

Outside the three core pillars, VIGIL covers the rest of your daily mobile workflow across five tabs:

- **News:** Live Solana and crypto news feed with ticker tags and search.
- **Markets:** CoinGecko Pro & GeckoTerminal Trending, Volume, New, Watchlist, and **24/7 Tokenized Stocks on Solana** (Circle, Apple, NVIDIA, SpaceX, Coinbase, Tesla, SP500) with safety seals on every row.
- **Wallet:** Real Mobile Wallet Adapter 2.1.1 + Seeker Connect (Solflare, Phantom, Seed Vault), **Hide balances**, Jupiter **Swap**, multi-token **Batch Sell**, **SOL Liquid Staking (`Earn`)**, and **Manage token accounts** (reclaim rent from empty accounts and burn dust).
- **Security & Widget:** **Link & Blink Firewall** that intercepts phishing clones before Chrome opens, **6-digit PIN App Lock** + biometrics + Android `FLAG_SECURE`, Mainnet/Devnet switch, and a pinnable **Android Home Screen Widget**.

| Solana News | CoinGecko Markets | Tokenized Stocks |
| :---: | :---: | :---: |
| ![Solana News](docs/screenshots/10_solana_news.png) | ![Markets Trending](docs/screenshots/11_markets_trending.png) | ![Tokenized Stocks](docs/screenshots/12_tokenized_stocks.png) |

| Markets Watchlist | Scan QR & CA / Blink | Connected Wallet |
| :---: | :---: | :---: |
| ![Markets Watchlist](docs/screenshots/28_markets_watchlist.png) | ![Scan QR Tab](docs/screenshots/31_scan_qr_tab.png) | ![Wallet Home](docs/screenshots/13_wallet_home.png) |

| Hide Balances Privacy Mode | Jupiter Swap | Multi-Token Batch Sell |
| :---: | :---: | :---: |
| ![Hide Balances](docs/screenshots/22_wallet_hide_balances.png) | ![Jupiter Swap](docs/screenshots/14_swap_jupiter.png) | ![Batch Sell](docs/screenshots/21_batch_sell.png) |

| SOL Liquid Staking | Manage Token Accounts | Price & Liquidity Alerts |
| :---: | :---: | :---: |
| ![SOL Earn](docs/screenshots/15_sol_earn.png) | ![Token Accounts](docs/screenshots/29_token_accounts.png) | ![Price Alerts](docs/screenshots/20_alerts_exit_plans.png) |

| Jupiter Trigger Exit Plans | Phishing Blocked (Link Firewall) | Verified Protocol Domain |
| :---: | :---: | :---: |
| ![Exit Plans](docs/screenshots/26_exit_plans.png) | ![Link Firewall](docs/screenshots/16_link_firewall.png) | ![Verified Link](docs/screenshots/24_link_firewall_safe.png) |

| 6-Digit PIN & `FLAG_SECURE` | Categorized Settings |
| :---: | :---: |
| ![Security PIN](docs/screenshots/17_security_pin.png) | ![Settings](docs/screenshots/19_settings_quick_scan.png) |

| Widget Setup (`Watched Tokens`) | Pinned Android Home Screen Widget |
| :---: | :---: |
| ![Widget Config](docs/screenshots/30_widget_config.png) | ![Pinned Home Widget](docs/screenshots/18_home_widget.png) |

---

## How CoinGecko Data Is Used

All CoinGecko Pro and GeckoTerminal requests route through our hosted Cloudflare Workers proxy (source in `proxy/`). The CoinGecko API key lives only in Cloudflare Workers secrets (`COINGECKO_TIER=pro`), with zero keys inside the APK or this repository.

- **Markets & Tokenized Stocks (`/api/v1/markets`, `/api/v1/feed`):** Pulls GeckoTerminal `/onchain/networks/solana/trending_pools` and `/new_pools` for Solana DEX radar, plus CoinGecko `/coins/markets?category=xstocks-ecosystem` and `prestocks-ecosystem` for 24/7 tokenized Solana stocks.
- **Fair-Price Check & OHLCV Charts:** Compares CoinGecko `/simple/price` global spot prices against live Solana DEX quotes inside every token dossier and floating screen audit, and renders `/onchain/networks/solana/pools/{pool}/ohlcv` charts natively in Jetpack Compose.
- **Portfolio & Whale Valuations (`/api/v1/tokens/multi`, `/api/v1/wallet/:address/xray`):** Prices 100+ SPL tokens in connected wallets and watched whale wallets in real time.
- **News & Home Widget (`/api/v1/news`, `/api/v1/widget`):** Feeds Solana news articles and `SOL`, `JUP`, `BONK`, `SKR` prices with 7-day sparklines to the native Android Home Screen Widget.

---

## How Solana Mobile Is Used

- **Mobile Wallet Adapter 2.1.1 & Seeker Connect:** Connects Solflare, Phantom, or Seed Vault with zero seed phrase imports. Signs and sends real SOL transfers, Jupiter swaps, batch sells, liquid staking, token account closures, and Jupiter Trigger exit plans on Mainnet or Devnet.
- **Phone-Only Hardware Features:** Android `VoiceInteractionService` (Hold Power 2s), `TileService` (Quick Settings scan tile), `HostApduService` + `NfcAdapter.ReaderMode` (phone-to-phone NFC Solana Pay), `AppWidgetProvider` (Home Screen Widget), `WorkManager` background push alerts, and `BiometricPrompt` + `FLAG_SECURE`.
- **On-Chain Forensics:** Live Solana RPC account & ATA history striping (PublicNode + ZAN) powering Token Bubble Maps and 3-layer Wallet Watch funding trees.
- **Seeker Features:** Bidirectional `.skr` domain resolution (`/api/v1/skr/resolve`, `/api/v1/skr/reverse`), Token-2022 **Seeker Genesis Token (SGT)** verification (`GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te`), and signed release build config ready for the Solana dApp Store.

---

## Run & Test Locally

### Option A: Install the APK (Fastest for Judges)
Download the signed APK from [GitHub Releases](https://github.com/mnajwananhar/vigil-seeker/releases/latest) (or [`release/vigil-seeker-v1.0.0.apk`](release/vigil-seeker-v1.0.0.apk)). It connects to our hosted proxy out of the box, so you only need **Solflare**, **Phantom**, or **Seed Vault** installed on an Android phone or Seeker.

```bash
adb install -r release/vigil-seeker-v1.0.0.apk
```

Quick test flow (safe on Devnet, no real funds needed):
1. **Screen Scan:** Open **Settings -> Quick Scan, Widget & Alerts**, set VIGIL as Digital Assistant (enable screen context & screenshot) or tap **Add tile**. Open X, Telegram, WhatsApp, or Chrome on any Solana CA, QR code, or URL and hold Power 2s to freeze and audit the screen (or copy any CA/link and tap **VIGIL Scan** in Quick Settings).
2. **Markets & Bubble Forensics:** On **Markets**, browse **Trending**, **Stocks**, and **Watchlist**. Open any token to inspect the OHLCV chart and **Exit simulation**, switch to **Holders**, open **Full screen**, and toggle **Connected only**.
3. **Wallet Watch & Alerts:** Open **Alerts -> Wallet Watch**, inspect a whale wallet, open **Flow Map**, and tap **Trace deeper** up to Layer 3. Switch to **Price Alerts** or **Exit Plans** to view live guards.
4. **Real Connect & Sign on Devnet:** Go to **Settings -> Network -> Solana Devnet**, then open **Wallet -> Connect wallet** (Solflare, Phantom, or Seed Vault). Test **Receive** (`$5` dynamic QR / NFC), **Send** (verify Send Guard `6+6` review and sign a Devnet transfer), **Hide balances**, **Swap**, **Batch Sell**, **Earn**, and **Manage token accounts**.
5. **Home Screen Widget & Security:** Open **Settings -> Quick Scan, Widget & Alerts -> Home screen widget**, choose **Watched tokens** (or **Wallet portfolio**), and tap **Pin to home screen**. Open **Settings -> Security & Privacy** to test the **6-digit PIN** lock and **Link & Blink Firewall**.

### Option B: Build from Source

**1. Backend Proxy (`proxy/`)**
```bash
cd proxy
cp .env.example .env
# Add your COINGECKO_API_KEY in proxy/.env if running locally
npm install
npm test
npm run build
npm start
```
To deploy to Cloudflare Workers:
```bash
cd proxy
npx wrangler deploy
npx wrangler secret put COINGECKO_API_KEY
```

**2. Android App (`android/`, requires JDK 17+ and Android SDK API 37)**
```bash
cd android
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Attribution

- Market, tokenized stock, global spot, and news data powered by [CoinGecko](https://www.coingecko.com/en/api).
- On-chain Solana DEX pools, OHLCV candles, and multi-token pricing provided by [GeckoTerminal](https://www.geckoterminal.com).
