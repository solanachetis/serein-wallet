/**
 * Solana JSON-RPC for the app: only the read, simulate and send methods a wallet needs, so the relay's
 * RPC key cannot be used as a general-purpose endpoint. Signing never happens here: the phone's wallet
 * app signs, and this only forwards the signed transaction.
 */
import { BodyError, clientIp, json, rateLimit, readJson, sameOrigin, tooMany } from "./http.ts";

const PUBLIC_RPC = "https://api.mainnet-beta.solana.com";
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

export const ALLOWED_METHODS = new Set([
  "getLatestBlockhash",
  "getBalance",
  "getAccountInfo",
  "getMultipleAccounts",
  "getTokenAccountsByOwner",
  "getSignatureStatuses",
  // Who holds an NFT: the owner of a .skr name kept as an NFT.
  "getTokenLargestAccounts",
  "getSignaturesForAddress",
  "getTransaction",
  "getMinimumBalanceForRentExemption",
  "getFeeForMessage",
  "isBlockhashValid",
  "simulateTransaction",
  "sendTransaction",
]);

/** SOLANA_RPC_URL may be a full URL or a bare Helius key; without it, the public endpoint. */
export function rpcUrl(raw: string | undefined): string {
  const v = raw?.trim();
  if (!v) return PUBLIC_RPC;
  if (/^https:\/\//i.test(v)) return v;
  if (UUID.test(v)) return `https://mainnet.helius-rpc.com/?api-key=${v}`;
  return PUBLIC_RPC;
}

type RpcCall = { jsonrpc?: string; id?: unknown; method?: unknown; params?: unknown };

function rpcError(id: unknown, code: number, message: string, status: number): Response {
  return json({ jsonrpc: "2.0", id: id ?? null, error: { code, message } }, status);
}

export async function handleRpc(request: Request, rawUrl: string | undefined): Promise<Response> {
  if (!sameOrigin(request)) return json({ error: "Forbidden origin." }, 403);
  const ip = clientIp(request);
  const busy = () => rpcError(null, 429, "Too many requests", 429);

  let body: RpcCall | RpcCall[];
  try {
    body = await readJson<RpcCall | RpcCall[]>(request, 65_536);
  } catch (e) {
    return json({ error: e instanceof BodyError ? e.message : "Invalid request." }, e instanceof BodyError ? e.status : 400);
  }
  const calls = Array.isArray(body) ? body : [body];
  if (calls.length === 0 || calls.length > 10) return json({ error: "Invalid batch size." }, 400);
  for (const c of calls) {
    if (!c || typeof c !== "object" || typeof c.method !== "string" || !ALLOWED_METHODS.has(c.method)) {
      return rpcError(c && typeof c === "object" ? c.id : null, -32601, "Method not allowed", 400);
    }
  }
  // Each call in a batch counts against the per-IP budget; sends have their own, smaller one.
  for (const c of calls) {
    const rl = rateLimit(`rpc:${ip}`, 120, 60_000);
    if (!rl.allowed) return tooMany(rl.retryAfterSec, { jsonrpc: "2.0", id: null, error: { code: 429, message: "Too many requests" } });
    if (c.method === "sendTransaction" && !rateLimit(`rpc-send:${ip}`, 10, 60_000).allowed) return busy();
  }

  try {
    const upstream = await fetch(rpcUrl(rawUrl), {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
      signal: AbortSignal.timeout(10_000),
    });
    const text = await upstream.text();
    // An error page must never leak the RPC URL (it can hold the key).
    const safe = upstream.ok ? text : text.replace(/https?:\/\/[^\s"'<>]+/gi, "[redacted-url]");
    return new Response(safe, { status: upstream.status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store" } });
  } catch (e) {
    const timeout = e instanceof Error && (e.name === "TimeoutError" || e.name === "AbortError");
    return rpcError(null, -32000, timeout ? "RPC timeout" : "RPC unavailable", timeout ? 504 : 502);
  }
}
