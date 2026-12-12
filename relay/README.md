# Serein relay

The only server the Serein app talks to. It is one Cloudflare Worker with no storage.

- **Keys stay off the phone.** The APK holds no API key. The CoinGecko, Solana RPC and Jupiter keys are Worker secrets.
- **Answers are trimmed.** Only the fields the app shows reach the phone, and logos must be `https` URLs on CoinGecko's own hosts.
- **Nothing is stored.** No accounts, no database, no address logs. Per-IP request counts live in memory for one minute.
- **Nothing is signed here.** For swaps and sends, the relay passes on the transaction the user's wallet app already signed on the phone.

## Routes

### `GET /api/market?kind=…` (CoinGecko, cached 60 s)

| kind | Parameters | CoinGecko endpoints | Used in the app for |
|---|---|---|---|
| `tokens` | `mints` (1–30) | `/onchain/networks/solana/tokens/multi/{mints}`, `/simple/token_price/solana` | Names, logos, prices, 24 h change and liquidity of the wallet's tokens |
| `price` | `ids` (1–30) | `/simple/price` | Price alerts on listed coins |
| `chart` | `id`, `days` (1, 7, 30) | `/coins/{id}/market_chart` | Price chart of a listed coin |
| `ohlcv` | `mint`, `days` (1, 7, 30) | `/onchain/networks/solana/tokens/{mint}/ohlcv/{timeframe}`, falling back to `/tokens/{mint}/pools` + `/pools/{pool}/ohlcv/{timeframe}` | Price chart of **any** Solana token, listed or not |
| `check` | `mint` | `/onchain/networks/solana/tokens/{mint}`, `/tokens/{mint}/info`, `/tokens/{mint}/top_holders` | The "Market check" card: trust score, liquidity, 24 h volume, holder count and concentration, mint and freeze authority |
| `search` | `q` (2–40 characters, or a mint) | `/onchain/search/pools?network=solana` | Finding long-tail tokens to swap to |
| `tprice` | `mints` (1–30) | `/onchain/simple/networks/solana/token_price/{mints}` | Price alerts on long-tail tokens, by mint |

The app asks for at most 30 mints per call and splits longer lists.

### `POST /api/rpc` (Solana JSON-RPC)

- **Allowed methods:** only the read, simulate and send methods a wallet needs (list in `src/rpc.ts`). Batches of up to 10 calls.
- **Origin:** requests must carry the relay's own address as `Origin`, as the app does.
- **Rate limits:** 120 calls a minute per IP, of which at most 10 `sendTransaction`.

### `POST /api/swap` (Jupiter Swap API v2)

- **`{ "action": "order", inputMint, outputMint, amount, taker }`** returns an unsigned transaction and a quote.
- **`{ "action": "execute", signedTransaction, requestId }`** forwards the transaction the user signed.
- **Rate limit:** 40 requests a minute per IP.

### `GET /health`

Reports whether market data is configured. It never returns the key.

## Run it locally

Needs Node 22.18 or later.

```sh
npm install
cp .env.example .env      # then fill in COINGECKO_API_KEY and SOLANA_RPC_URL (Jupiter's key is optional)
npm test                  # unit tests, no network
npm run dev               # http://localhost:3120
```

To use the local relay from a debug build on a phone over USB:

```sh
adb reverse tcp:3120 tcp:3120
```

## Deploy

Deploys use [`cf`](https://developers.cloudflare.com/cf/), Cloudflare's CLI.

```sh
npx cf auth login
npx cf deploy --secrets-file .env
```

The Worker is named `serein-relay`. Point the release build at its address with `relayRelease` in `app/build.gradle.kts`, and update the pinned domain in `app/src/main/res/xml/network_security_config.xml`.
