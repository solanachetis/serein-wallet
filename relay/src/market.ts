/**
 * CoinGecko for the Serein app. The app never holds the API key: it asks this relay, which calls
 * CoinGecko, keeps only the fields the app shows, and caches each answer for 60 s so that many
 * phones asking the same thing cost one CoinGecko call.
 *
 * Kinds (GET /api/market?kind=...):
 *   tokens  mints=a,b,...   name, logo, price, 24 h change, liquidity for the wallet's tokens
 *   price   ids=a,b,...     coin prices (price alerts on listed coins)
 *   chart   id, days        coin price line (1, 7 or 30 days)
 *   ohlcv   mint, days      price line for ANY Solana token, listed or not (onchain OHLCV)
 *   check   mint            "Market check": trust score, liquidity, volume, holders, authorities,
 *                           first trade, buys, sells and traders over 24 h
 *   search  q               long-tail token search across Solana pools
 *   tprice  mints=a,b,...   onchain prices by mint (price alerts on long-tail tokens)
 */

import { json, tooMany } from "./http.ts";

export const CG_BASE = "https://pro-api.coingecko.com/api/v3";
export const CACHE_MS = 60_000;
export const MAX_MINTS = 30;
const BASE58 = /^[1-9A-HJ-NP-Za-km-z]{32,44}$/;
const COIN_ID = /^[a-z0-9-]{1,64}$/;
const SEARCH = /^[\p{L}\p{N} .$_-]{2,40}$/u;

export type Days = 1 | 7 | 30;
export type MarketQuery =
  | { kind: "tokens"; mints: string[] }
  | { kind: "price"; ids: string[] }
  | { kind: "chart"; id: string; days: Days }
  | { kind: "ohlcv"; mint: string; days: Days }
  | { kind: "check"; mint: string }
  | { kind: "search"; q: string }
  | { kind: "tprice"; mints: string[] };

/** Thrown by the fetcher; `status` is CoinGecko's HTTP status. */
export class CgError extends Error {
  status: number;
  constructor(status: number) {
    super(`CoinGecko HTTP ${status}`);
    this.status = status;
  }
}

export type Fetcher = (path: string) => Promise<unknown>;

function list(raw: string | null): string[] {
  return [...new Set((raw ?? "").split(",").map((m) => m.trim()).filter(Boolean))];
}

function days(raw: string | null): Days | null {
  const d = Number(raw);
  return d === 1 || d === 7 || d === 30 ? d : null;
}

/** Reads and checks the query string; returns an error text the app can show as is. */
export function parseMarketQuery(params: URLSearchParams): MarketQuery | { error: string } {
  const kind = params.get("kind");
  switch (kind) {
    case "tokens":
    case "tprice": {
      const mints = list(params.get("mints"));
      if (mints.length === 0 || mints.length > MAX_MINTS) return { error: `Send 1 to ${MAX_MINTS} mints.` };
      if (!mints.every((m) => BASE58.test(m))) return { error: "Invalid mint address." };
      return { kind, mints: mints.sort() };
    }
    case "price": {
      const ids = list(params.get("ids"));
      if (ids.length === 0 || ids.length > MAX_MINTS || !ids.every((i) => COIN_ID.test(i))) {
        return { error: `Send 1 to ${MAX_MINTS} coin ids.` };
      }
      return { kind, ids: ids.sort() };
    }
    case "chart": {
      const id = params.get("id") ?? "";
      const d = days(params.get("days"));
      if (!COIN_ID.test(id)) return { error: "Invalid coin id." };
      if (!d) return { error: "days must be 1, 7 or 30." };
      return { kind, id, days: d };
    }
    case "ohlcv":
    case "check": {
      const mint = params.get("mint") ?? "";
      if (!BASE58.test(mint)) return { error: "Invalid mint address." };
      if (kind === "check") return { kind, mint };
      const d = days(params.get("days"));
      if (!d) return { error: "days must be 1, 7 or 30." };
      return { kind, mint, days: d };
    }
    case "search": {
      const q = (params.get("q") ?? "").trim();
      if (!SEARCH.test(q) && !BASE58.test(q)) return { error: "Type 2 to 40 letters or a token address." };
      return { kind, q: q.toLowerCase() };
    }
  }
  return { error: "Unknown kind." };
}

export function cacheKey(q: MarketQuery): string {
  switch (q.kind) {
    case "tokens":
    case "tprice":
      return `${q.kind}:${q.mints.join(",")}`;
    case "price":
      return `price:${q.ids.join(",")}`;
    case "chart":
      return `chart:${q.id}:${q.days}`;
    case "ohlcv":
      return `ohlcv:${q.mint}:${q.days}`;
    case "check":
      return `check:${q.mint}`;
    case "search":
      return `search:${q.q}`;
  }
}

/** Keeps at most `max` points, always the first and the last, so a chart stays light on a phone. */
export function downsample(points: [number, number][], max = 120): [number, number][] {
  if (points.length <= max) return points;
  const step = (points.length - 1) / (max - 1);
  const out: [number, number][] = [];
  for (let i = 0; i < max; i++) out.push(points[Math.round(i * step)]);
  return out;
}

function num(v: unknown): number | null {
  const n = typeof v === "string" ? Number(v) : typeof v === "number" ? v : NaN;
  return Number.isFinite(n) ? n : null;
}

function text(v: unknown, max: number): string | null {
  return typeof v === "string" && v.trim() ? v.trim().slice(0, max) : null;
}

function yesNo(v: unknown): boolean | null {
  return v === "yes" ? true : v === "no" ? false : null;
}

/** Only https images from CoinGecko's own hosts reach the app. */
export function safeImage(url: unknown): string | null {
  if (typeof url !== "string") return null;
  try {
    const u = new URL(url);
    if (u.protocol !== "https:") return null;
    return /(^|\.)coingecko\.com$/.test(u.hostname) ? u.toString() : null;
  } catch {
    return null;
  }
}

function coinId(v: unknown): string | null {
  return typeof v === "string" && COIN_ID.test(v) ? v : null;
}

type Attrs = Record<string, unknown>;
const attrs = (o: unknown): Attrs => ((o as { data?: { attributes?: Attrs } })?.data?.attributes ?? {}) as Attrs;

/** Onchain OHLCV timeframes: about 24 to 42 candles whatever the period. */
const FRAMES: Record<Days, { tf: string; aggregate: number; limit: number }> = {
  1: { tf: "hour", aggregate: 1, limit: 24 },
  7: { tf: "hour", aggregate: 4, limit: 42 },
  30: { tf: "day", aggregate: 1, limit: 30 },
};

/** [time s, open, high, low, close, volume] candles, newest first, to [time ms, close] points, oldest first. */
/**
 * From a token's pools (CoinGecko lists up to 20, most money first): when it first traded, and how it
 * traded over the last 24 h across them. Traders are counted per pool, so one wallet trading in two
 * pools counts twice: the figure can only be too high, never too low. The first trade is only given
 * when the list holds every pool: with 20 or more, an older pool may be missing from it.
 */
export function poolStats(json: unknown): { firstTradedAt: number | null; buys24h: number | null; sells24h: number | null; traders24h: number | null } {
  const pools = (json as { data?: { attributes?: Attrs }[] })?.data;
  let first: number | null = null;
  let buys = 0;
  let sells = 0;
  let traders = 0;
  let seen = false;
  for (const p of Array.isArray(pools) ? pools.slice(0, 20) : []) {
    const a = p?.attributes ?? {};
    const t = Date.parse(String(a.pool_created_at ?? ""));
    if (Number.isFinite(t) && t > 0 && (first === null || t < first)) first = t;
    const h = (a.transactions as Attrs | undefined)?.h24 as Attrs | undefined;
    if (h && typeof h === "object") {
      seen = true;
      buys += num(h.buys) ?? 0;
      sells += num(h.sells) ?? 0;
      traders += num(h.unique_traders) ?? (num(h.buyers) ?? 0) + (num(h.sellers) ?? 0);
    }
  }
  const all = Array.isArray(pools) && pools.length < 20;
  return { firstTradedAt: all ? first : null, buys24h: seen ? buys : null, sells24h: seen ? sells : null, traders24h: seen ? traders : null };
}

export function closes(json: unknown): [number, number][] {
  const raw = (json as { data?: { attributes?: { ohlcv_list?: unknown[] } } })?.data?.attributes?.ohlcv_list ?? [];
  const pts: [number, number][] = [];
  for (const c of raw) {
    if (!Array.isArray(c)) continue;
    const t = num(c[0]);
    const close = num(c[4]);
    if (t !== null && close !== null && close > 0) pts.push([t * 1000, close]);
  }
  return pts.sort((a, b) => a[0] - b[0]);
}

export async function runMarketQuery(q: MarketQuery, cg: Fetcher): Promise<unknown> {
  switch (q.kind) {
    case "price": {
      const json = (await cg(
        `/simple/price?ids=${q.ids.join(",")}&vs_currencies=usd&include_24hr_change=true`,
      )) as Record<string, { usd?: number; usd_24h_change?: number }>;
      const prices: Record<string, { usd: number | null; change24hPct: number | null }> = {};
      for (const id of q.ids) prices[id] = { usd: num(json?.[id]?.usd), change24hPct: num(json?.[id]?.usd_24h_change) };
      return { prices };
    }

    case "chart": {
      const json = (await cg(`/coins/${q.id}/market_chart?vs_currency=usd&days=${q.days}`)) as { prices?: unknown[] };
      const pts = (json?.prices ?? []).filter(
        (p): p is [number, number] => Array.isArray(p) && Number.isFinite(p[0]) && Number.isFinite(p[1]),
      );
      return { id: q.id, days: q.days, points: downsample(pts) };
    }

    case "ohlcv": {
      const f = FRAMES[q.days];
      const tail = `?aggregate=${f.aggregate}&limit=${f.limit}&currency=usd`;
      // The token's own line across its pools; if CoinGecko has none, its most liquid pool's line.
      let points: [number, number][] = [];
      try {
        points = closes(await cg(`/onchain/networks/solana/tokens/${q.mint}/ohlcv/${f.tf}${tail}`));
      } catch (e) {
        if (!(e instanceof CgError) || e.status >= 500) throw e;
      }
      let source = "token";
      if (points.length < 2) {
        const pools = (await cg(`/onchain/networks/solana/tokens/${q.mint}/pools?page=1`)) as { data?: { attributes?: Attrs }[] };
        const pool = text(pools?.data?.[0]?.attributes?.address, 64);
        if (pool && BASE58.test(pool)) {
          points = closes(await cg(`/onchain/networks/solana/pools/${pool}/ohlcv/${f.tf}${tail}&token=${q.mint}`));
          source = "pool";
        }
      }
      return { mint: q.mint, days: q.days, points, source };
    }

    case "check": {
      let token: Attrs;
      try {
        token = attrs(await cg(`/onchain/networks/solana/tokens/${q.mint}`));
      } catch (e) {
        // Not on any pool CoinGecko indexes: that itself is the answer.
        if (e instanceof CgError && e.status === 404) return { check: { mint: q.mint, listed: false } };
        throw e;
      }
      const [info, top, pools] = await Promise.all([
        cg(`/onchain/networks/solana/tokens/${q.mint}/info`).then(attrs).catch(() => ({}) as Attrs),
        cg(`/onchain/networks/solana/tokens/${q.mint}/top_holders`).then(attrs).catch(() => ({}) as Attrs),
        cg(`/onchain/networks/solana/tokens/${q.mint}/pools?page=1`).then(poolStats).catch(() => poolStats(null)),
      ]);
      const holders = (info.holders ?? {}) as { count?: unknown; distribution_percentage?: Record<string, unknown> };
      const topList = Array.isArray(top.holders) ? (top.holders as Attrs[]) : [];
      return {
        check: {
          mint: q.mint,
          listed: true,
          symbol: text(token.symbol, 16),
          name: text(token.name, 48),
          image: safeImage(token.image_url),
          coinId: coinId(token.coingecko_coin_id),
          priceUsd: num(token.price_usd),
          liquidityUsd: num(token.total_reserve_in_usd),
          volume24hUsd: num((token.volume_usd as Attrs | undefined)?.h24),
          fdvUsd: num(token.fdv_usd),
          marketCapUsd: num(token.market_cap_usd),
          gtScore: num(info.gt_score),
          verified: info.gt_verified === true,
          holders: num(holders.count),
          top10Pct: num(holders.distribution_percentage?.top_10),
          topHolders: topList.slice(0, 5).map((h) => ({ pct: num(h.percentage), label: text(h.label, 40) })),
          mintAuthority: yesNo(info.mint_authority),
          freezeAuthority: yesNo(info.freeze_authority),
          honeypot: yesNo(info.is_honeypot),
          ...pools,
        },
      };
    }

    case "search": {
      const json = (await cg(
        `/onchain/search/pools?query=${encodeURIComponent(q.q)}&network=solana&include=base_token&page=1`,
      )) as { data?: { attributes?: Attrs; relationships?: { base_token?: { data?: { id?: string } } } }[]; included?: { id?: string; attributes?: Attrs }[] };
      const included = new Map<string, Attrs>();
      for (const t of json?.included ?? []) if (typeof t?.id === "string" && t.attributes) included.set(t.id, t.attributes);
      // One line per token, from its most liquid pool.
      const best = new Map<string, Record<string, unknown>>();
      for (const p of json?.data ?? []) {
        const id = p?.relationships?.base_token?.data?.id ?? "";
        const mint = id.startsWith("solana_") ? id.slice(7) : "";
        if (!BASE58.test(mint)) continue;
        const a = p.attributes ?? {};
        const t = included.get(id) ?? {};
        const liquidityUsd = num(a.reserve_in_usd);
        const prev = best.get(mint);
        if (prev && (num(prev.liquidityUsd) ?? 0) >= (liquidityUsd ?? 0)) continue;
        best.set(mint, {
          mint,
          symbol: text(t.symbol, 16),
          name: text(t.name, 48),
          image: safeImage(t.image_url),
          coinId: coinId(t.coingecko_coin_id),
          priceUsd: num(a.base_token_price_usd),
          liquidityUsd,
          volume24hUsd: num((a.volume_usd as Attrs | undefined)?.h24),
        });
      }
      const tokens = [...best.values()]
        .sort((x, y) => (num(y.liquidityUsd) ?? 0) - (num(x.liquidityUsd) ?? 0))
        .slice(0, 10);
      return { tokens };
    }

    case "tprice": {
      const a = attrs(
        await cg(`/onchain/simple/networks/solana/token_price/${q.mints.join(",")}?include_24hr_price_change=true`),
      );
      const lower = (o: unknown) =>
        new Map(Object.entries((o ?? {}) as Record<string, unknown>).map(([k, v]) => [k.toLowerCase(), v]));
      const p = lower(a.token_prices);
      const c = lower(a.h24_price_change_percentage);
      const prices: Record<string, { usd: number | null; change24hPct: number | null }> = {};
      for (const m of q.mints) prices[m] = { usd: num(p.get(m.toLowerCase())), change24hPct: num(c.get(m.toLowerCase())) };
      return { prices };
    }

    case "tokens": {
      // Metadata, logo and pool price from the onchain API; the coin price (all markets) and 24 h change when listed.
      const [onchain, simple] = await Promise.all([
        cg(`/onchain/networks/solana/tokens/multi/${q.mints.join(",")}`).catch(() => null),
        cg(`/simple/token_price/solana?contract_addresses=${q.mints.join(",")}&vs_currencies=usd&include_24hr_change=true`).catch(
          () => null,
        ),
      ]);
      const changes = new Map<string, { usd: number | null; change: number | null }>();
      for (const [k, v] of Object.entries((simple ?? {}) as Record<string, { usd?: number; usd_24h_change?: number }>)) {
        changes.set(k.toLowerCase(), { usd: num(v?.usd), change: num(v?.usd_24h_change) });
      }
      const byMint = new Map<string, Attrs>();
      for (const d of (onchain as { data?: { attributes?: Attrs }[] })?.data ?? []) {
        const a = d?.attributes;
        if (a && typeof a.address === "string") byMint.set(a.address, a);
      }
      const tokens = q.mints.map((mint) => {
        const a = byMint.get(mint);
        const c = changes.get(mint.toLowerCase());
        return {
          mint,
          symbol: text(a?.symbol, 16),
          name: text(a?.name, 48),
          image: safeImage(a?.image_url),
          coinId: coinId(a?.coingecko_coin_id),
          priceUsd: c?.usd ?? num(a?.price_usd) ?? null,
          change24hPct: c?.change ?? null,
          liquidityUsd: num(a?.total_reserve_in_usd),
        };
      });
      return { tokens };
    }
  }
}

export function coingeckoFetcher(apiKey: string): Fetcher {
  return async (path) => {
    const res = await fetch(`${CG_BASE}${path}`, {
      headers: { accept: "application/json", "x-cg-pro-api-key": apiKey },
      signal: AbortSignal.timeout(10_000),
    });
    if (!res.ok) throw new CgError(res.status);
    return res.json();
  };
}

/** Answers kept per Worker instance; a stale one is still served if CoinGecko is down. */
const cache = new Map<string, { at: number; body: unknown }>();

export async function handleMarket(request: Request, apiKey: string | undefined, rateOk: boolean, retryAfter: number): Promise<Response> {
  if (!rateOk) return tooMany(retryAfter);
  const q = parseMarketQuery(new URL(request.url).searchParams);
  if ("error" in q) return json({ error: q.error }, 400);
  const key = cacheKey(q);
  const hit = cache.get(key);
  const headers = { "Cache-Control": "public, max-age=60" };
  if (hit && Date.now() - hit.at < CACHE_MS) return json({ ...(hit.body as object), cachedAt: hit.at }, 200, headers);
  if (!apiKey) return json({ error: "Market data is not configured." }, 503);
  try {
    const body = await runMarketQuery(q, coingeckoFetcher(apiKey));
    const at = Date.now();
    cache.set(key, { at, body });
    if (cache.size > 500) cache.delete(cache.keys().next().value as string);
    return json({ ...(body as object), cachedAt: at }, 200, headers);
  } catch (err) {
    console.error("market", q.kind, err instanceof Error ? err.message : String(err));
    if (hit) return json({ ...(hit.body as object), cachedAt: hit.at, stale: true }, 200, headers);
    const busy = err instanceof CgError && err.status === 429;
    return json({ error: busy ? "Market data is busy, retry in a minute." : "Market data is unavailable right now." }, busy ? 429 : 502);
  }
}
