/**
 * Jupiter swaps (order, then execute). The relay only asks Jupiter for an unsigned transaction and
 * forwards the transaction the phone's wallet app signed. The optional Jupiter key stays here.
 */
import { BodyError, clientIp, isSolanaAddress, json, rateLimit, readJson, sameOrigin, tooMany } from "./http.ts";

const JUP_BASE = "https://api.jup.ag/swap/v2";

type SwapBody =
  | { action: "order"; inputMint?: unknown; outputMint?: unknown; amount?: unknown; taker?: unknown }
  | { action: "execute"; signedTransaction?: unknown; requestId?: unknown };

export async function handleSwap(request: Request, jupiterKey: string | undefined): Promise<Response> {
  if (!sameOrigin(request)) return json({ error: "Forbidden origin." }, 403);
  const rl = rateLimit(`swap:${clientIp(request)}`, 40, 60_000);
  if (!rl.allowed) return tooMany(rl.retryAfterSec, { error: "Too many swap requests. Please wait a moment." });

  let body: SwapBody;
  try {
    body = await readJson<SwapBody>(request, 16_384);
  } catch (e) {
    return json({ error: e instanceof BodyError ? e.message : "Invalid request." }, e instanceof BodyError ? e.status : 400);
  }
  const auth: Record<string, string> = jupiterKey?.trim() ? { "x-api-key": jupiterKey.trim() } : {};

  try {
    if (body?.action === "order") {
      const { inputMint, outputMint, amount, taker } = body;
      if (!isSolanaAddress(inputMint) || !isSolanaAddress(outputMint) || inputMint === outputMint) {
        return json({ error: "Invalid token pair." }, 400);
      }
      if (typeof amount !== "string" || !/^[1-9][0-9]{0,24}$/.test(amount)) return json({ error: "Invalid amount." }, 400);
      if (taker !== undefined && !isSolanaAddress(taker)) return json({ error: "Invalid wallet." }, 400);
      const params = new URLSearchParams({ inputMint, outputMint, amount });
      if (taker) params.set("taker", taker);
      const res = await fetch(`${JUP_BASE}/order?${params}`, { headers: auth, signal: AbortSignal.timeout(8_000) });
      const j = (await res.json().catch(() => ({}))) as Record<string, unknown>;
      if (!res.ok) {
        return json({ error: String(j.error ?? j.errorMessage ?? `Jupiter HTTP ${res.status}`) }, res.status === 429 ? 429 : 502);
      }
      return json({
        transaction: j.transaction ?? null,
        requestId: j.requestId ?? null,
        inAmount: j.inAmount ?? null,
        outAmount: j.outAmount ?? null,
        // `priceImpact` is already a percentage; `priceImpactPct` is a fraction.
        priceImpactPct: j.priceImpact != null ? Number(j.priceImpact) : j.priceImpactPct != null ? Number(j.priceImpactPct) * 100 : null,
        router: j.router ?? null,
        feeBps: j.feeBps ?? null,
        inUsdValue: j.inUsdValue ?? null,
        outUsdValue: j.outUsdValue ?? null,
        errorMessage: j.errorMessage ?? j.error ?? null,
      });
    }

    if (body?.action === "execute") {
      const { signedTransaction, requestId } = body;
      if (
        typeof signedTransaction !== "string" ||
        signedTransaction.length > 12_000 ||
        !/^[A-Za-z0-9+/=]+$/.test(signedTransaction) ||
        typeof requestId !== "string" ||
        !/^[A-Za-z0-9_-]{1,200}$/.test(requestId)
      ) {
        return json({ error: "Invalid signed transaction." }, 400);
      }
      const res = await fetch(`${JUP_BASE}/execute`, {
        method: "POST",
        headers: { ...auth, "Content-Type": "application/json" },
        body: JSON.stringify({ signedTransaction, requestId }),
        signal: AbortSignal.timeout(30_000),
      });
      const j = (await res.json().catch(() => ({}))) as Record<string, unknown>;
      return json(
        {
          status: j.status ?? (res.ok ? "Unknown" : "Failed"),
          signature: j.signature ?? null,
          code: j.code ?? null,
          error: j.error != null ? String(j.error) : null,
          inputAmountResult: j.inputAmountResult ?? null,
          outputAmountResult: j.outputAmountResult ?? null,
        },
        res.ok ? 200 : 502,
      );
    }
    return json({ error: "Unknown action." }, 400);
  } catch (e) {
    const timeout = e instanceof Error && (e.name === "TimeoutError" || e.name === "AbortError");
    return json({ error: timeout ? "Jupiter timed out, please retry." : "Swap service unavailable." }, 504);
  }
}
