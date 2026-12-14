# Serein

**A calm Solana wallet for the Seeker that checks every token before you touch it.**

Serein is a native Android app (Kotlin, Jetpack Compose) for the Solana Seeker. It shows your balance in dollars and lets you send, receive and swap. It never holds your keys: every signature goes through Seeker Connect to Seed Vault Wallet.

The long tail of Solana is where people get hurt: tokens with no market, lookalikes of real tokens, supplies one wallet controls. Serein reads CoinGecko's onchain data for **any** Solana token, not only listed coins, and puts it in plain words right where you decide: on the token's page, in the swap screen and in price alerts.

- **Download the APK:** [latest release](../../releases/latest)
- **Demo video (3 min):** [Watch on YouTube](https://youtu.be/nL2Dy2kKxOw)
- **Try it without a wallet:** open the app and tap **Try the demo wallet**. It shows a made-up wallet and never signs anything.

| Home | Market check | Swap search | Send to a .skr name |
|---|---|---|---|
| ![Home](docs/screenshots/1-home.png) | ![Market check of SKR](docs/screenshots/2-market-check.png) | ![Token search with two SKR lookalikes blocked](docs/screenshots/3-token-search.png) | ![Sending to lea.skr](docs/screenshots/4-send-skr.png) |

All four screenshots come from demo mode. The market figures for SKR and its two lookalikes are real CoinGecko data from December 11, 2026.

## What it does

- **Send in 3 steps (who, how much, check).** Paste an address, scan a QR code or type a Seeker ID name like `lea.skr`.
- **Receive** with a QR code and the full address.
- **Swap** through Jupiter. Your own tokens come first, plus a search over every Solana token CoinGecko tracks onchain. After the swap, a receipt shows what left and what arrived.
- **Assets.** One page per token with a price chart and a **Market check** card.
- **Activity.** Past transactions in plain words ("Received 0.5 SOL from 7xK…9fQ", "Swap SOL → USDC").
- **Price alerts** on any token you hold, listed coin or long-tail token, plus an optional daily summary.
- **Liquidity watch** on the lesser-known tokens you hold. When the money in a token's pools falls by half within 24 h, often a sign its creators are taking it out, Serein sends one calm warning, at most once a day per token. Checked about once an hour from CoinGecko Onchain; SOL and well-known tokens are left out ([`core/PoolWatch.kt`](app/src/main/java/app/serein/wallet/core/PoolWatch.kt)).
- **Check before you act.** From Home, check any token's market before buying it. From Security, check a link or QR code someone sent you against known fake sites.
- **Security tab.** App lock (fingerprint or PIN), a daily send limit, and token approvals you can revoke.
  - **Street / Travel mode:** a $50 daily limit, amounts hidden in the app and the widget, and the lock at every return.
  - **Pause sends:** blocks every send and swap until you lift it, like freezing a bank card.
- **Home screen widget** with the balance and its 24 h change.
- **In English**, whatever the phone's language.

### Checks before every signature

Before your wallet app opens to sign, Serein simulates the transaction on the network (nothing is sent) and writes what will leave your wallet in one sentence. It then stops or warns on:

- an address that changed in the clipboard after you copied it;
- a lookalike of an address you already used (address poisoning);
- invisible characters hidden in a pasted address;
- a token account or a program address instead of a wallet;
- a first send to a new address, or more than half of the balance;
- a send over your daily limit;
- a token that is a known scam, imitates a well-known token, or has no market (see the Market check below).

You confirm the recipient by the first 4 and last 4 characters of its address.

## How the CoinGecko API is used

Every CoinGecko call goes through Serein's relay ([`relay/`](relay/)), so the API key never ships in the APK. The relay keeps only the fields the app shows and caches answers for 60 seconds.

| CoinGecko endpoint | What Serein does with it | Code |
|---|---|---|
| `/onchain/networks/solana/tokens/multi/{addresses}` and `/simple/token_price/solana` | Names, logos, prices, 24 h change and liquidity of every token in the wallet. Asked in batches of 30, up to 120 tokens. The liquidity watch reads the same liquidity about once an hour. | [`relay/src/market.ts`](relay/src/market.ts), [`data/Market.kt`](app/src/main/java/app/serein/wallet/data/Market.kt), [`data/Portfolio.kt`](app/src/main/java/app/serein/wallet/data/Portfolio.kt), [`core/PoolWatch.kt`](app/src/main/java/app/serein/wallet/core/PoolWatch.kt) |
| `/onchain/networks/solana/tokens/{address}` | Market check: price, liquidity in its pools, 24 h volume, FDV and market cap. | [`relay/src/market.ts`](relay/src/market.ts), [`core/TokenSafety.kt`](app/src/main/java/app/serein/wallet/core/TokenSafety.kt) |
| `/onchain/networks/solana/tokens/{address}/info` | Market check: trust score (GeckoTerminal score), holder count, mint authority, freeze authority, honeypot flag. | same |
| `/onchain/networks/solana/tokens/{address}/top_holders` | Market check: share held by the top 10, and the largest holder CoinGecko does not label as a pool, exchange or burn address. | same |
| `/onchain/networks/solana/tokens/{address}/ohlcv/{timeframe}`, falling back to `/tokens/{address}/pools` + `/pools/{pool}/ohlcv/{timeframe}` | Price chart (1 day, 7 days, 30 days) for any Solana token, listed on CoinGecko or not. | [`ui/AssetsScreen.kt`](app/src/main/java/app/serein/wallet/ui/AssetsScreen.kt) |
| `/onchain/search/pools?network=solana` | Token search in Swap and Alerts: one line per token from its most liquid pool, with liquidity and volume. | [`ui/TokenPicker.kt`](app/src/main/java/app/serein/wallet/ui/TokenPicker.kt), [`ui/SwapScreen.kt`](app/src/main/java/app/serein/wallet/ui/SwapScreen.kt) |
| `/onchain/simple/networks/solana/token_price/{addresses}` | Price alerts on long-tail tokens, by token address. | [`work/Notifications.kt`](app/src/main/java/app/serein/wallet/work/Notifications.kt), [`ui/AlertsScreen.kt`](app/src/main/java/app/serein/wallet/ui/AlertsScreen.kt) |
| `/simple/price` | Price alerts and the daily summary for listed coins. | same |
| `/coins/{id}/market_chart` | Price chart of listed coins (SOL, USDC, SKR…). | [`ui/AssetsScreen.kt`](app/src/main/java/app/serein/wallet/ui/AssetsScreen.kt) |

### What the Market check decides

The data feeds Serein's token verdict in [`core/TokenSafety.kt`](app/src/main/java/app/serein/wallet/core/TokenSafety.kt). Each rule becomes a plain sentence with what to do:

| Signal from CoinGecko | Serein's reaction |
|---|---|
| Honeypot flag | Stop: the token may be impossible to sell. |
| Not tracked onchain at all | Warning: no market data. |
| Less than $1,000 in its pools | Stop. Less than $25,000: careful. |
| Less than $100 traded in 24 h | Warning: hard to sell. |
| One unlabelled wallet holds 50 % or more, or the top 10 hold 80 % or more | Warning: a few wallets can crash the price. |
| Freeze authority still set | Warning: the creator can freeze your tokens. |
| Mint authority still set | Warning: the creator can make more. |
| Trust score under 30 | Warning. |

In Swap, Serein refuses to build a swap into a token with a "stop" verdict or no market. Any token Serein doesn't know needs an extra "I understand the risk" tick. Search results that reuse the symbol of a well-known token (a fake "SKR" with $20M claimed liquidity, say) are marked in red and cannot be chosen. The real token is marked "Known token".

Every screen that shows CoinGecko data carries a "Powered by CoinGecko API" link to the API page, the wording CoinGecko's [attribution guide](https://brand.coingecko.com/resources/attribution-guide) gives for both price and onchain data. It sits next to the data: Home, Assets, every token page, Swap and its token search, Send, Activity and Alerts.

## How Solana Mobile is used

- **Built on Solana Mobile's official template.** Serein starts from [`kotlin-compose-minimal`](https://github.com/solana-mobile/templates/tree/main/mobile/kotlin-compose-minimal), generated with `npx solana-mobile create`.
- **Seeker Connect 0.2.0** (Mobile Wallet Adapter 2.1.1 underneath) is the only way to the keys ([`data/WalletLink.kt`](app/src/main/java/app/serein/wallet/data/WalletLink.kt)).
  - Connecting is **Sign in with Solana**. Serein checks the Ed25519 signature before it trusts the address ([`core/SignIn.kt`](app/src/main/java/app/serein/wallet/core/SignIn.kt)).
  - Every send, swap and revoke is signed and sent by Seed Vault Wallet on the Seeker, or by any MWA wallet on another Android phone. Serein never sees a private key.
- **Seeker ID names (`.skr`).** Typing `name.skr` in Send resolves it on chain through AllDomains' name service, including names wrapped as NFTs, and shows the address underneath ([`data/Names.kt`](app/src/main/java/app/serein/wallet/data/Names.kt)). The 4 + 4 character check still applies to the resolved address.
- **SKR** is in the default token list. Its lookalikes are caught by the rules above.
- **Made for the Seeker.**
  - Fingerprint lock on the power button (`androidx.biometric`).
  - Screenshots are blocked on sensitive screens (`FLAG_SECURE`).
  - CameraX QR scanner.
  - WorkManager for alerts.
  - A home screen widget.
- **Solana dApp Store.** The release APK is signed with a key kept outside the repository ([`build-release.ps1`](build-release.ps1)).

## Built during the Long Tail hackathon

All the code in this repository was written during the hackathon (December 1–15, 2026).

- **Native app.** Work on Serein started on December 7, 2026 as a native Android wallet.
- **Move onto the template.** During the hackathon it was moved onto Solana Mobile's official Kotlin Compose template (`kotlin-compose-minimal`), so the wallet connection is the standard Seeker Connect one.
- **Added for the hackathon:**
  - the CoinGecko onchain features above (Market check, charts and alerts for any token, long-tail swap search, portfolios over 30 tokens);
  - the dedicated relay;
  - `.skr` names;
  - English;
  - the demo mode for judges.

## Architecture

```
app/src/main/java/app/serein/wallet/
  core/      Pure logic, unit-tested: send checks, token verdicts, formatting, transaction parsing, Sign in with Solana
  data/      Relay client (RPC, market, swap), portfolio, Seeker Connect link, .skr names, local storage
  ui/        Compose screens: Home, Assets, Activity, Alerts, Security, Send, Receive, Swap
  demo/      The demo wallet: made-up balances, real market data snapshots, signs nothing
  work/      WorkManager jobs: price alerts and the daily summary
  widget/    Home screen widget
relay/       Cloudflare Worker: CoinGecko, Solana RPC and Jupiter behind one address, keys as secrets
```

The relay is the only server the app sends requests to; the one exception is token logos, which load straight from CoinGecko's image server (HTTPS, `*.coingecko.com` only). The relay's address is pinned in [`network_security_config.xml`](app/src/main/res/xml/network_security_config.xml), and it stores nothing: no accounts, no database, no address logs. Details and routes: [`relay/README.md`](relay/README.md).

## Build and run

You need JDK 17 or later (Android Studio's bundled JBR works) and the Android SDK with platform 37.

```sh
./gradlew :app:testDebugUnitTest   # 91 unit tests
./gradlew :app:assembleDebug       # app/build/outputs/apk/debug/app-debug.apk
```

A debug build talks to a relay on your computer. Run it, then forward the port to the phone over USB:

```sh
cd relay
npm install
cp .env.example .env    # fill in COINGECKO_API_KEY and SOLANA_RPC_URL
npm test                # 12 unit tests, no network
npm run dev             # http://localhost:3120
adb reverse tcp:3120 tcp:3120
```

The keys the relay needs are listed in [`relay/.env.example`](relay/.env.example). None of them is in the app.

### Release build

`./gradlew :app:assembleRelease` builds a minified APK that talks to the deployed relay (`relayRelease` in [`app/build.gradle.kts`](app/build.gradle.kts)).

- **Signing key:** the build signs with the keystore named by `SEREIN_KEYSTORE`, using the password in `SEREIN_KEYSTORE_PASSWORD`.
- **Without a key:** the APK comes out unsigned, never debug-signed.
- **On Windows:** [`build-release.ps1`](build-release.ps1) asks for the password and keeps it out of every file.

### Testing with a real wallet

- **On a Seeker:** connect with Seed Vault Wallet.
- **On another Android phone:** any Mobile Wallet Adapter wallet works.
- **Before you sign:** Serein shows the simulated result first, and nothing leaves the wallet until you approve it in the wallet app.

## License

- **Code:** [MIT](LICENSE).
- **Fonts:** Barlow Condensed and Montserrat, under the SIL Open Font License 1.1. Their licenses ship in the app under Security › Privacy, widget and licenses › Open-source licenses.
- **Market data:** [CoinGecko](https://www.coingecko.com/en/api).
