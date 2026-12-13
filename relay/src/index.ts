/**
 * Serein relay: the only server the Serein app talks to. It keeps the API keys (CoinGecko, Solana RPC,
 * Jupiter) out of the APK, trims answers to what the app shows, and stores nothing: no accounts,
 * no database, no logs of addresses. Per-IP request counts live in memory for one minute.
 */
import { clientIp, json, rateLimit, sameOrigin } from "./http.ts";
import { handleMarket } from "./market.ts";
import { handleRpc } from "./rpc.ts";
import { handleSwap } from "./swap.ts";

export interface Env {
  /** CoinGecko Pro API key (Analyst plan or higher for the onchain holder and OHLCV endpoints). */
  COINGECKO_API_KEY?: string;
  /** Solana RPC URL, or a bare Helius API key. Optional: the public endpoint otherwise. */
  SOLANA_RPC_URL?: string;
  /** Optional Jupiter API key; swaps work without one. */
  JUPITER_API_KEY?: string;
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const { pathname } = new URL(request.url);
    try {
      if (pathname === "/api/market" && request.method === "GET") {
        // Like the other routes: only the app, which sends the relay's own address as Origin.
        if (!sameOrigin(request)) return json({ error: "Forbidden origin." }, 403);
        const rl = rateLimit(`market:${clientIp(request)}`, 60, 60_000);
        return await handleMarket(request, env.COINGECKO_API_KEY?.trim(), rl.allowed, rl.retryAfterSec);
      }
      if (pathname === "/api/rpc" && request.method === "POST") return await handleRpc(request, env.SOLANA_RPC_URL);
      if (pathname === "/api/swap" && request.method === "POST") return await handleSwap(request, env.JUPITER_API_KEY);
      if (pathname === "/" || pathname === "/health") {
        return json({ ok: true, service: "serein-relay", marketData: "CoinGecko", configured: Boolean(env.COINGECKO_API_KEY) });
      }
      return json({ error: "Not found." }, 404);
    } catch (e) {
      console.error("relay", e instanceof Error ? e.message : String(e));
      return json({ error: "Unexpected error." }, 500);
    }
  },
};
