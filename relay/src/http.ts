/** Small HTTP helpers shared by the routes: JSON answers, per-IP limits, origin and body checks. */

export function json(body: unknown, status = 200, headers: Record<string, string> = {}): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store", ...headers },
  });
}

export function tooMany(retryAfterSec: number, body: unknown = { error: "Too many requests. Please wait a moment." }): Response {
  return json(body, 429, { "Retry-After": String(retryAfterSec) });
}

export function clientIp(request: Request): string {
  return (
    request.headers.get("cf-connecting-ip")?.trim() ||
    request.headers.get("x-forwarded-for")?.split(",")[0]?.trim() ||
    "unknown"
  );
}

/**
 * A per-IP budget kept in this Worker instance's memory. It is approximate (each instance counts
 * on its own) and stores nothing else: the IP is forgotten when its window ends.
 */
const buckets = new Map<string, { count: number; resetAt: number }>();

export function rateLimit(key: string, limit: number, windowMs: number): { allowed: boolean; retryAfterSec: number } {
  const now = Date.now();
  if (buckets.size > 2000) {
    for (const [k, v] of buckets) if (v.resetAt <= now) buckets.delete(k);
  }
  const entry = buckets.get(key);
  if (!entry || entry.resetAt <= now) {
    buckets.set(key, { count: 1, resetAt: now + windowMs });
    return { allowed: true, retryAfterSec: 0 };
  }
  if (entry.count >= limit) {
    return { allowed: false, retryAfterSec: Math.max(1, Math.ceil((entry.resetAt - now) / 1000)) };
  }
  entry.count++;
  return { allowed: true, retryAfterSec: 0 };
}

/** The app sends the relay's own address as Origin; a browser page on another site cannot. */
export function sameOrigin(request: Request): boolean {
  const origin = request.headers.get("origin");
  if (!origin) return false;
  try {
    return new URL(origin).host === new URL(request.url).host;
  } catch {
    return false;
  }
}

export class BodyError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

/** Reads a JSON body of at most `maxBytes`. */
export async function readJson<T>(request: Request, maxBytes: number): Promise<T> {
  const declared = Number(request.headers.get("content-length") || "0");
  if (declared > maxBytes) throw new BodyError("Request payload too large.", 413);
  const raw = await request.text();
  if (raw.length > maxBytes) throw new BodyError("Request payload too large.", 413);
  try {
    return JSON.parse(raw) as T;
  } catch {
    throw new BodyError("Invalid JSON.", 400);
  }
}

const B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz";

/** A Solana address: base58 text that decodes to exactly 32 bytes. */
export function isSolanaAddress(value: unknown): value is string {
  if (typeof value !== "string" || value.length < 32 || value.length > 44) return false;
  let n = 0n;
  for (const ch of value) {
    const d = B58.indexOf(ch);
    if (d < 0) return false;
    n = n * 58n + BigInt(d);
  }
  let bytes = 0;
  while (n > 0n) {
    n >>= 8n;
    bytes++;
  }
  let zeros = 0;
  while (zeros < value.length && value[zeros] === "1") zeros++;
  return bytes + zeros === 32;
}
