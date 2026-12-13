/** Run with `npm test` (Node 22.18+ runs TypeScript directly). No network: CoinGecko is faked. */
import { test } from "node:test";
import assert from "node:assert/strict";
import { CgError, cacheKey, closes, downsample, parseMarketQuery, poolStats, runMarketQuery, safeImage, type Fetcher } from "../src/market.ts";
import { isSolanaAddress, sameOrigin } from "../src/http.ts";
import { rpcUrl } from "../src/rpc.ts";
import worker from "../src/index.ts";

const SKR = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3";
const USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v";
const POOL = "VY1ZQXjqBwvuWgVfTfhqanJe96GGoQrX7xZZDrWPGiT";
const q = (s: string) => parseMarketQuery(new URLSearchParams(s));

/** A fake CoinGecko: answers by path prefix, records every call. */
function fake(routes: Record<string, unknown | (() => unknown)>): Fetcher & { calls: string[] } {
  const calls: string[] = [];
  const f = (async (path: string) => {
    calls.push(path);
    for (const [prefix, v] of Object.entries(routes)) {
      if (path.startsWith(prefix)) {
        const out = typeof v === "function" ? (v as () => unknown)() : v;
        if (out instanceof Error) throw out;
        return out;
      }
    }
    throw new CgError(404);
  }) as Fetcher & { calls: string[] };
  f.calls = calls;
  return f;
}

test("query parsing accepts the app's kinds and rejects bad input", () => {
  assert.deepEqual(q(`kind=tokens&mints=${USDC},${SKR},${SKR}`), { kind: "tokens", mints: [USDC, SKR].sort() });
  assert.deepEqual(q(`kind=ohlcv&mint=${SKR}&days=7`), { kind: "ohlcv", mint: SKR, days: 7 });
  assert.deepEqual(q(`kind=check&mint=${SKR}`), { kind: "check", mint: SKR });
  assert.deepEqual(q("kind=search&q=Seeker"), { kind: "search", q: "seeker" });
  assert.deepEqual(q(`kind=tprice&mints=${SKR}`), { kind: "tprice", mints: [SKR] });
  assert.ok("error" in q("kind=ohlcv&mint=nope&days=7"));
  assert.ok("error" in q(`kind=ohlcv&mint=${SKR}&days=3`));
  assert.ok("error" in q("kind=search&q=a"));
  assert.ok("error" in q("kind=search&q=<script>"));
  assert.ok("error" in q(`kind=tokens&mints=${Array(31).fill(0).map((_, i) => SKR.slice(0, 40) + String(i).padStart(4, "1")).join(",")}`));
  assert.ok("error" in q("kind=whatever"));
  assert.equal(cacheKey({ kind: "ohlcv", mint: SKR, days: 30 }), `ohlcv:${SKR}:30`);
});

test("addresses, images and RPC URLs are checked", () => {
  assert.ok(isSolanaAddress(SKR));
  assert.ok(isSolanaAddress("So11111111111111111111111111111111111111112"));
  assert.ok(!isSolanaAddress(SKR.slice(0, 40)));
  assert.ok(!isSolanaAddress("0OIl" + SKR.slice(4)));
  assert.equal(safeImage("https://coin-images.coingecko.com/x.png"), "https://coin-images.coingecko.com/x.png");
  assert.equal(safeImage("https://evil.example/x.png"), null);
  assert.equal(safeImage("http://coin-images.coingecko.com/x.png"), null);
  assert.equal(rpcUrl(undefined), "https://api.mainnet-beta.solana.com");
  assert.equal(rpcUrl("http://plain.example"), "https://api.mainnet-beta.solana.com");
  assert.match(rpcUrl("123e4567-e89b-12d3-a456-426614174000"), /^https:\/\/mainnet\.helius-rpc\.com\/\?api-key=/);
});

test("same-origin check", () => {
  const r = (origin?: string) => new Request("https://relay.example/api/rpc", { method: "POST", headers: origin ? { origin } : {} });
  assert.ok(sameOrigin(r("https://relay.example")));
  assert.ok(!sameOrigin(r("https://other.example")));
  assert.ok(!sameOrigin(r()));
});

test("OHLCV candles become oldest-first [ms, close] points", () => {
  const json = { data: { attributes: { ohlcv_list: [[200, 1, 1, 1, 0.5, 9], [100, 1, 1, 1, 0.4, 9], [300, 1, 1, 1, 0, 9], ["x"]] } } };
  assert.deepEqual(closes(json), [[100_000, 0.4], [200_000, 0.5]]);
  assert.equal(downsample(Array.from({ length: 500 }, (_, i) => [i, i] as [number, number])).length, 120);
});

test("ohlcv falls back to the most liquid pool when the token has no line", async () => {
  const cg = fake({
    [`/onchain/networks/solana/tokens/${SKR}/ohlcv/`]: { data: { attributes: { ohlcv_list: [] } } },
    [`/onchain/networks/solana/tokens/${SKR}/pools`]: { data: [{ attributes: { address: POOL } }] },
    [`/onchain/networks/solana/pools/${POOL}/ohlcv/hour`]: { data: { attributes: { ohlcv_list: [[2, 0, 0, 0, 2, 0], [1, 0, 0, 0, 1, 0]] } } },
  });
  const out = (await runMarketQuery({ kind: "ohlcv", mint: SKR, days: 1 }, cg)) as { points: number[][]; source: string };
  assert.equal(out.source, "pool");
  assert.deepEqual(out.points, [[1000, 1], [2000, 2]]);
  assert.ok(cg.calls.at(-1)!.includes(`&token=${SKR}`));
});

test("market check keeps the fields the app needs and caps lists", async () => {
  const cg = fake({
    [`/onchain/networks/solana/tokens/${SKR}/info`]: {
      data: { attributes: { gt_score: 68, gt_verified: true, holders: { count: 46233, distribution_percentage: { top_10: "41.2" } }, mint_authority: "yes", freeze_authority: "no", is_honeypot: "unknown" } },
    },
    [`/onchain/networks/solana/tokens/${SKR}/top_holders`]: {
      data: { attributes: { holders: Array.from({ length: 10 }, (_, i) => ({ percentage: String(10 - i), label: i === 0 ? "Exchange" : null, address: "x" })) } },
    },
    [`/onchain/networks/solana/tokens/${SKR}/pools`]: {
      data: [
        { attributes: { pool_created_at: "2026-01-20T19:21:08Z", transactions: { h24: { buys: 347, sells: 867, buyers: 54, sellers: 214, unique_traders: 249 } } } },
        { attributes: { pool_created_at: "2026-01-19T08:00:00Z", transactions: { h24: { buys: "3", sells: "1", buyers: 2, sellers: 1 } } } },
        { attributes: { pool_created_at: "not a date" } },
      ],
    },
    [`/onchain/networks/solana/tokens/${SKR}`]: {
      data: { attributes: { symbol: "SKR", name: "Seeker", image_url: "https://evil.example/a.png", price_usd: "0.0082", total_reserve_in_usd: "486643.5", volume_usd: { h24: "54507.7" }, coingecko_coin_id: "seeker" } },
    },
  });
  const { check } = (await runMarketQuery({ kind: "check", mint: SKR }, cg)) as { check: Record<string, unknown> };
  assert.equal(check.listed, true);
  assert.equal(check.gtScore, 68);
  assert.equal(check.holders, 46233);
  assert.equal(check.top10Pct, 41.2);
  assert.equal(check.liquidityUsd, 486643.5);
  assert.equal(check.volume24hUsd, 54507.7);
  assert.equal(check.mintAuthority, true);
  assert.equal(check.freezeAuthority, false);
  assert.equal(check.honeypot, null);
  assert.equal(check.image, null);
  assert.equal((check.topHolders as unknown[]).length, 5);
  assert.equal(check.firstTradedAt, Date.parse("2026-01-19T08:00:00Z"));
  assert.equal(check.buys24h, 350);
  assert.equal(check.sells24h, 868);
  assert.equal(check.traders24h, 252);
  assert.ok(!JSON.stringify(check).includes('"address"'));
});

test("no first trade when the pool list may be missing older pools", () => {
  const pool = (day: number) => ({ attributes: { pool_created_at: `2026-01-${String(day).padStart(2, "0")}T00:00:00Z`, transactions: { h24: { buys: 1, sells: 1, unique_traders: 2 } } } });
  const full = poolStats({ data: Array.from({ length: 20 }, (_, i) => pool(i + 1)) });
  assert.equal(full.firstTradedAt, null);
  assert.equal(full.traders24h, 40);
  assert.equal(poolStats({ data: [pool(5), pool(3)] }).firstTradedAt, Date.parse("2026-01-03T00:00:00Z"));
  assert.deepEqual(poolStats(null), { firstTradedAt: null, buys24h: null, sells24h: null, traders24h: null });
});

test("market check still answers when the pools can't be read", async () => {
  const cg = fake({
    [`/onchain/networks/solana/tokens/${SKR}/pools`]: () => new CgError(500),
    [`/onchain/networks/solana/tokens/${SKR}/info`]: { data: { attributes: {} } },
    [`/onchain/networks/solana/tokens/${SKR}/top_holders`]: { data: { attributes: {} } },
    [`/onchain/networks/solana/tokens/${SKR}`]: { data: { attributes: { symbol: "SKR", total_reserve_in_usd: "1000" } } },
  });
  const { check } = (await runMarketQuery({ kind: "check", mint: SKR }, cg)) as { check: Record<string, unknown> };
  assert.equal(check.listed, true);
  assert.equal(check.liquidityUsd, 1000);
  assert.equal(check.firstTradedAt, null);
  assert.equal(check.traders24h, null);
});

test("market check says 'not listed' for a token no pool knows", async () => {
  const out = await runMarketQuery({ kind: "check", mint: SKR }, fake({}));
  assert.deepEqual(out, { check: { mint: SKR, listed: false } });
});

test("search keeps one line per token, from its most liquid pool", async () => {
  const pool = (mint: string, reserve: string, price: string) => ({
    attributes: { reserve_in_usd: reserve, base_token_price_usd: price, volume_usd: { h24: "10" } },
    relationships: { base_token: { data: { id: `solana_${mint}` } } },
  });
  const cg = fake({
    "/onchain/search/pools": {
      data: [pool(SKR, "1000", "0.008"), pool(SKR, "463633", "0.0082"), pool(USDC, "5", "1"), { relationships: { base_token: { data: { id: "eth_0xabc" } } } }],
      included: [{ id: `solana_${SKR}`, attributes: { symbol: "SKR", name: "Seeker" } }],
    },
  });
  const { tokens } = (await runMarketQuery({ kind: "search", q: "seeker" }, cg)) as { tokens: Record<string, unknown>[] };
  assert.equal(tokens.length, 2);
  assert.equal(tokens[0].mint, SKR);
  assert.equal(tokens[0].liquidityUsd, 463633);
  assert.equal(tokens[0].symbol, "SKR");
  assert.match(cg.calls[0], /query=seeker&network=solana/);
});

test("onchain prices by mint", async () => {
  const cg = fake({
    "/onchain/simple/networks/solana/token_price/": {
      data: { attributes: { token_prices: { [SKR]: "0.0082" }, h24_price_change_percentage: { [SKR]: "-3.3" } } },
    },
  });
  const out = await runMarketQuery({ kind: "tprice", mints: [SKR, USDC] }, cg);
  assert.deepEqual(out, { prices: { [SKR]: { usd: 0.0082, change24hPct: -3.3 }, [USDC]: { usd: null, change24hPct: null } } });
});

test("the Worker routes, refuses foreign origins and hides missing keys", async () => {
  const env = {};
  const health = await worker.fetch(new Request("https://relay.example/health"), env);
  assert.equal(health.status, 200);
  assert.equal(((await health.json()) as { configured: boolean }).configured, false);
  const app = { headers: { origin: "https://relay.example" } };
  const market = await worker.fetch(new Request(`https://relay.example/api/market?kind=check&mint=${SKR}`, app), env);
  assert.equal(market.status, 503);
  const bad = await worker.fetch(new Request("https://relay.example/api/market?kind=nope", app), env);
  assert.equal(bad.status, 400);
  // Market data is only for the app, like the other routes.
  const foreign = await worker.fetch(new Request(`https://relay.example/api/market?kind=check&mint=${SKR}`), env);
  assert.equal(foreign.status, 403);
  const evil = await worker.fetch(new Request(`https://relay.example/api/market?kind=check&mint=${SKR}`, { headers: { origin: "https://evil.example" } }), env);
  assert.equal(evil.status, 403);
  const rpc = await worker.fetch(new Request("https://relay.example/api/rpc", { method: "POST", headers: { origin: "https://evil.example" }, body: "{}" }), env);
  assert.equal(rpc.status, 403);
  const method = await worker.fetch(
    new Request("https://relay.example/api/rpc", {
      method: "POST",
      headers: { origin: "https://relay.example" },
      body: JSON.stringify({ jsonrpc: "2.0", id: 1, method: "requestAirdrop", params: [] }),
    }),
    env,
  );
  assert.equal(method.status, 400);
  const swap = await worker.fetch(
    new Request("https://relay.example/api/swap", {
      method: "POST",
      headers: { origin: "https://relay.example" },
      body: JSON.stringify({ action: "order", inputMint: SKR, outputMint: SKR, amount: "1" }),
    }),
    env,
  );
  assert.equal(swap.status, 400);
  assert.equal((await worker.fetch(new Request("https://relay.example/nope"), env)).status, 404);
});
