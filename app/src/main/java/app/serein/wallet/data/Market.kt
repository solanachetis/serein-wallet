package app.serein.wallet.data

import app.serein.wallet.core.MarketCheck
import app.serein.wallet.core.TopHolder
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.net.URLEncoder

/** A token's public data from CoinGecko, as the relay shapes it. */
@Serializable
data class TokenInfo(
    val mint: String,
    val symbol: String? = null,
    val name: String? = null,
    val image: String? = null,
    val coinId: String? = null,
    val priceUsd: Double? = null,
    val change24hPct: Double? = null,
    val liquidityUsd: Double? = null,
)

data class Priced<T>(val value: T, val cachedAt: Long, val stale: Boolean)

data class PricePoint(val usd: Double?, val change24hPct: Double?)

/** A token found by name, with the figures of its most liquid pool. */
data class FoundToken(
    val mint: String,
    val symbol: String?,
    val name: String?,
    val image: String?,
    val coinId: String?,
    val priceUsd: Double?,
    val liquidityUsd: Double?,
    val volume24hUsd: Double?,
)

/** Prices, charts and logos from CoinGecko, through the relay (which keeps the API key and caches 60 s). */
class Market(private val relay: Relay) {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /**
     * Name, logo and price of each mint. The relay takes 30 at a time: longer lists go in several calls,
     * up to [MAX_MINTS] tokens (a wallet full of airdropped junk should not cost 20 calls).
     */
    fun tokens(mints: List<String>): Priced<List<TokenInfo>> {
        val parts = mints.distinct().take(MAX_MINTS).chunked(CHUNK).map { tokensChunk(it) }
        return Priced(parts.flatMap { it.value }, parts.minOfOrNull { it.cachedAt } ?: System.currentTimeMillis(), parts.any { it.stale })
    }

    private fun tokensChunk(mints: List<String>): Priced<List<TokenInfo>> {
        val r = relay.get("/api/market?kind=tokens&mints=${enc(mints.joinToString(","))}")
        val list = r["tokens"].arr?.mapNotNull { t ->
            TokenInfo(
                mint = t["mint"].str ?: return@mapNotNull null,
                symbol = t["symbol"].str,
                name = t["name"].str,
                image = t["image"].str,
                coinId = t["coinId"].str,
                priceUsd = t["priceUsd"].dbl,
                change24hPct = t["change24hPct"].dbl,
                liquidityUsd = t["liquidityUsd"].dbl,
            )
        }.orEmpty()
        return Priced(list, r["cachedAt"].lng ?: System.currentTimeMillis(), r["stale"].bool == true)
    }

    fun prices(ids: List<String>): Map<String, PricePoint> = ids.distinct().take(MAX_MINTS).chunked(CHUNK).flatMap { part ->
        val r = relay.get("/api/market?kind=price&ids=${enc(part.joinToString(","))}")
        r["prices"].obj?.map { (k, v) -> k to PricePoint(v["usd"].dbl, v["change24hPct"].dbl) }.orEmpty()
    }.toMap()

    /** Onchain prices by mint, for tokens CoinGecko doesn't list as coins (price alerts on long-tail tokens). */
    fun tokenPrices(mints: List<String>): Map<String, PricePoint> = mints.distinct().take(MAX_MINTS).chunked(CHUNK).flatMap { part ->
        val r = relay.get("/api/market?kind=tprice&mints=${enc(part.joinToString(","))}")
        r["prices"].obj?.map { (k, v) -> k to PricePoint(v["usd"].dbl, v["change24hPct"].dbl) }.orEmpty()
    }.toMap()

    private fun points(r: kotlinx.serialization.json.JsonElement): List<Pair<Long, Double>> = r["points"].arr?.mapNotNull { p ->
        val a = p.arr ?: return@mapNotNull null
        val t = a.getOrNull(0).lng ?: return@mapNotNull null
        val v = a.getOrNull(1).dbl ?: return@mapNotNull null
        t to v
    }.orEmpty()

    /** Price line of any Solana token, listed or not, from its trades on chain (CoinGecko onchain OHLCV). */
    fun tokenChart(mint: String, days: Int): Priced<List<Pair<Long, Double>>> {
        val r = relay.get("/api/market?kind=ohlcv&mint=${enc(mint)}&days=$days")
        return Priced(points(r), r["cachedAt"].lng ?: System.currentTimeMillis(), r["stale"].bool == true)
    }

    fun check(mint: String): MarketCheck {
        val r = relay.get("/api/market?kind=check&mint=${enc(mint)}")
        val c = r["check"].obj ?: throw IllegalStateException("No market check in the answer")
        return MarketCheck(
            mint = c["mint"].str ?: mint,
            listed = c["listed"].bool == true,
            symbol = c["symbol"].str,
            name = c["name"].str,
            priceUsd = c["priceUsd"].dbl,
            liquidityUsd = c["liquidityUsd"].dbl,
            volume24hUsd = c["volume24hUsd"].dbl,
            fdvUsd = c["fdvUsd"].dbl,
            gtScore = c["gtScore"].dbl,
            verified = c["verified"].bool == true,
            holders = c["holders"].lng,
            top10Pct = c["top10Pct"].dbl,
            topHolders = c["topHolders"].arr?.map { TopHolder(it["pct"].dbl, it["label"].str) }.orEmpty(),
            mintAuthority = c["mintAuthority"].bool,
            freezeAuthority = c["freezeAuthority"].bool,
            honeypot = c["honeypot"].bool,
            firstTradedAt = c["firstTradedAt"].lng,
            buys24h = c["buys24h"].lng,
            sells24h = c["sells24h"].lng,
            traders24h = c["traders24h"].lng,
            checkedAt = r["cachedAt"].lng ?: System.currentTimeMillis(),
        )
    }

    /** Solana tokens whose name or symbol matches [query], most liquid first. */
    fun search(query: String): List<FoundToken> {
        val r = relay.get("/api/market?kind=search&q=${enc(query.trim())}")
        return r["tokens"].arr?.mapNotNull { t ->
            FoundToken(
                mint = t["mint"].str ?: return@mapNotNull null,
                symbol = t["symbol"].str,
                name = t["name"].str,
                image = t["image"].str,
                coinId = t["coinId"].str,
                priceUsd = t["priceUsd"].dbl,
                liquidityUsd = t["liquidityUsd"].dbl,
                volume24hUsd = t["volume24hUsd"].dbl,
            )
        }.orEmpty()
    }

    /** Price points for 1, 7 or 30 days: (time in ms, price in dollars). */
    fun chart(coinId: String, days: Int): Priced<List<Pair<Long, Double>>> {
        val r = relay.get("/api/market?kind=chart&id=${enc(coinId)}&days=$days")
        return Priced(points(r), r["cachedAt"].lng ?: System.currentTimeMillis(), r["stale"].bool == true)
    }

    companion object {
        /** What the relay accepts in one call. */
        const val CHUNK = 30
        /** Most tokens priced for one wallet. */
        const val MAX_MINTS = 120
    }
}

data class SwapOrder(
    val transaction: String?,
    val requestId: String?,
    val inUnits: Long?,
    val outUnits: Long?,
    val priceImpactPct: Double?,
    val feeBps: Int?,
    val inUsd: Double?,
    val outUsd: Double?,
    val error: String?,
)

data class SwapExecution(val ok: Boolean, val signature: String?, val error: String?)

/** Token exchange through the relay (Jupiter). The wallet signs on the phone; the relay only passes it on. */
class Swaps(private val relay: Relay) {
    fun order(inputMint: String, outputMint: String, units: Long, taker: String): SwapOrder {
        val r = relay.post("/api/swap", buildJsonObject {
            put("action", "order"); put("inputMint", inputMint); put("outputMint", outputMint)
            put("amount", units.toString()); put("taker", taker)
        })
        return SwapOrder(
            transaction = r["transaction"].str,
            requestId = r["requestId"].str,
            inUnits = r["inAmount"].str?.toLongOrNull(),
            outUnits = r["outAmount"].str?.toLongOrNull(),
            priceImpactPct = r["priceImpactPct"].dbl,
            feeBps = r["feeBps"].lng?.toInt(),
            inUsd = r["inUsdValue"].dbl,
            outUsd = r["outUsdValue"].dbl,
            error = r["errorMessage"].str,
        )
    }

    fun execute(signedTransactionBase64: String, requestId: String): SwapExecution {
        val r = relay.post("/api/swap", buildJsonObject {
            put("action", "execute"); put("signedTransaction", signedTransactionBase64); put("requestId", requestId)
        })
        return SwapExecution(r["status"].str == "Success", r["signature"].str, r["error"].str)
    }
}
