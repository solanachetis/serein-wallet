package app.serein.wallet.data

import app.serein.wallet.core.ActivityLine
import app.serein.wallet.core.ActivityText
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.MarketCheck
import app.serein.wallet.core.Programs
import app.serein.wallet.core.TokenMetadata
import app.serein.wallet.core.TokenSafety
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.TokenVerdict
import app.serein.wallet.core.fromBaseUnits
import kotlinx.serialization.Serializable
import java.math.BigInteger
import java.util.concurrent.Callable
import java.util.concurrent.Executors

/** One asset of the wallet. SOL itself has no token account. */
@Serializable
data class Holding(
    val mint: String,
    val symbol: String,
    val name: String,
    val image: String? = null,
    val coinId: String? = null,
    val amount: Double,
    val units: Long,
    val decimals: Int,
    val priceUsd: Double? = null,
    val change24hPct: Double? = null,
    val liquidityUsd: Double? = null,
    val tokenAccount: String? = null,
    val tokenProgram: String? = null,
    val verdict: TokenVerdict = TokenVerdict(TokenTrust.KNOWN),
    /** CoinGecko's onchain market check, for tokens Serein doesn't already know. */
    val check: MarketCheck? = null,
) {
    val isSol: Boolean get() = tokenAccount == null
    val valueUsd: Double? get() = priceUsd?.let { it * amount }
    /** Only trusted tokens count in the total: a scam token can show any price it likes. */
    val counted: Boolean get() = verdict.trust == TokenTrust.KNOWN && priceUsd != null
    val key: String get() = tokenAccount ?: "sol"
}

/** Another app's right to spend one of the wallet's tokens without asking again. */
@Serializable
data class Permission(
    val account: String,
    val tokenProgram: String,
    val mint: String,
    val symbol: String,
    val delegate: String,
    val amount: Double,
    val unlimited: Boolean,
)

@Serializable
data class Snapshot(
    val owner: String,
    val holdings: List<Holding>,
    val permissions: List<Permission>,
    val lamports: Long,
    /** When the balances were read from the network. */
    val savedAt: Long,
    /** When CoinGecko last gave the prices (older when it did not answer). */
    val pricesAt: Long,
) {
    val totalUsd: Double get() = holdings.filter { it.counted }.sumOf { it.valueUsd ?: 0.0 }

    /** Dollar change over 24 h of what the wallet holds now. */
    val change24hUsd: Double
        get() = holdings.filter { it.counted && it.change24hPct != null }.sumOf { h ->
            val v = h.valueUsd ?: 0.0
            val c = h.change24hPct!!
            if (c <= -100) 0.0 else v * c / (100 + c)
        }

    val change24hPct: Double? get() = (totalUsd - change24hUsd).takeIf { it > 0 }?.let { change24hUsd / it * 100 }
    val solAmount: Double get() = lamports / 1e9
    fun holding(mint: String): Holding? = holdings.firstOrNull { it.mint == mint && (mint != Programs.WSOL_MINT || it.isSol) }
}

private val checkPool = Executors.newFixedThreadPool(4)

/** Reads the wallet from the network and prices it with CoinGecko. */
class PortfolioLoader(private val rpc: Rpc, private val market: Market) {
    companion object {
        const val MAX_CHECKS = 10
    }

    /**
     * Balances always come from the network. If CoinGecko does not answer, the last known prices from
     * [previous] are kept, and [Snapshot.pricesAt] tells how old they are.
     */
    fun load(owner: String, reported: Set<String>, previous: Snapshot?, now: Long = System.currentTimeMillis()): Snapshot {
        val (lamports, accounts) = rpc.balanceAndTokens(owner)
        // NFTs (0 decimals, exactly 1) are not money: they stay out of this list.
        val fungible = accounts.filter { it.units > 0 && !(it.decimals == 0 && it.units == 1L) }
        val mints = (listOf(Programs.WSOL_MINT) + fungible.map { it.mint }).distinct()

        val priced = runCatching { market.tokens(mints) }.getOrNull()
        val info: Map<String, TokenInfo> = priced?.value?.associateBy { it.mint }
            ?: previous?.holdings?.associate { it.mint to TokenInfo(it.mint, it.symbol, it.name, it.image, it.coinId, it.priceUsd, it.change24hPct, it.liquidityUsd) }
            ?: emptyMap()
        val pricesAt = priced?.cachedAt ?: previous?.pricesAt ?: 0L

        val sol = info[Programs.WSOL_MINT]
        val holdings = mutableListOf(
            Holding(
                mint = Programs.WSOL_MINT, symbol = "SOL", name = "Solana", image = sol?.image, coinId = "solana",
                amount = lamports / 1e9, units = lamports, decimals = 9,
                priceUsd = sol?.priceUsd, change24hPct = sol?.change24hPct, liquidityUsd = sol?.liquidityUsd,
            ),
        )
        for (a in fungible) {
            val i = info[a.mint]
            val known = TokenSafety.KNOWN[a.mint]
            val symbol = (if (a.mint == Programs.WSOL_MINT) "wSOL" else known ?: i?.symbol?.trim()?.take(12)) ?: Fmt.short(a.mint)
            holdings += Holding(
                mint = a.mint,
                symbol = symbol,
                // A "name" that is just a run of address characters says nothing: the symbol reads better.
                name = (if (a.mint == Programs.WSOL_MINT) "Wrapped SOL" else i?.name?.trim()?.takeUnless { Fmt.looksLikeAddress(it) }?.take(40)) ?: symbol,
                image = i?.image,
                coinId = if (a.mint == Programs.WSOL_MINT) "solana" else i?.coinId,
                amount = fromBaseUnits(a.units, a.decimals),
                units = a.units,
                decimals = a.decimals,
                priceUsd = i?.priceUsd,
                change24hPct = i?.change24hPct,
                liquidityUsd = i?.liquidityUsd,
                tokenAccount = a.address,
                tokenProgram = a.program,
                verdict = TokenSafety.verdict(a.mint, i?.symbol, i?.name, i?.priceUsd, i?.liquidityUsd, reported),
            )
        }
        // Tokens Serein doesn't know but that show a price: their price only counts if CoinGecko's onchain data
        // shows a real market behind it. A check is kept 6 hours; at most MAX_CHECKS new ones per refresh.
        val earlier = previous?.holdings?.mapNotNull { it.check }?.associateBy { it.mint }.orEmpty()
        val toCheck = holdings.filter { !it.isSol && it.mint !in TokenSafety.KNOWN && it.verdict.trust == TokenTrust.KNOWN }
        val checks = HashMap<String, MarketCheck>()
        toCheck.forEach { h -> earlier[h.mint]?.let { checks[h.mint] = it } }
        toCheck.filter { h -> checks[h.mint]?.let { now - it.checkedAt < TokenSafety.CHECK_MAX_AGE_MS } != true }
            .take(MAX_CHECKS)
            .map { h -> checkPool.submit(Callable { runCatching { market.check(h.mint) }.getOrNull() }) }
            .forEach { f -> f.get()?.let { checks[it.mint] = it } }
        val checked = holdings.map { h ->
            val c = checks[h.mint] ?: return@map h
            h.copy(check = c, verdict = TokenSafety.withMarket(h.verdict, c, wellKnown = false))
        }
        val ordered = listOf(checked.first()) + checked.drop(1).sortedWith(
            compareByDescending<Holding> { it.counted }.thenByDescending { it.valueUsd ?: 0.0 },
        )
        val unlimited = BigInteger.ONE.shiftLeft(63)
        val permissions = accounts.filter { it.delegate != null && it.delegatedUnits.signum() > 0 }.map { a ->
            Permission(
                account = a.address,
                tokenProgram = a.program,
                mint = a.mint,
                symbol = ordered.firstOrNull { it.mint == a.mint }?.symbol ?: TokenSafety.KNOWN[a.mint] ?: Fmt.short(a.mint),
                delegate = a.delegate!!,
                amount = a.delegatedUnits.toBigDecimal().movePointLeft(a.decimals).toDouble(),
                unlimited = a.delegatedUnits >= unlimited,
            )
        }
        return Snapshot(owner, ordered, permissions, lamports, now, pricesAt)
    }

    /**
     * One page of transactions, each written as one plain line: the latest ones, or with [before] the ones older
     * than that signature. Symbols of tokens no longer held are looked up once.
     */
    suspend fun activityPage(owner: String, snapshot: Snapshot?, nameOf: (String) -> String, limit: Int = 15, before: String? = null): ActivityPage {
        val sigs = rpc.signatures(owner, limit, before)
        val txs = rpc.transactions(sigs.map { it.signature }).mapIndexed { i, tx -> tx?.copy(blockTime = tx.blockTime ?: sigs[i].blockTime) }
        val symbols = HashMap<String, String>()
        snapshot?.holdings?.forEach { symbols[it.mint] = it.symbol }
        symbols[Programs.WSOL_MINT] = "SOL"
        TokenSafety.KNOWN.forEach { (m, s) -> symbols.putIfAbsent(m, s) }
        val missing = txs.filterNotNull().flatMap { it.preTokenBalances + it.postTokenBalances }.map { it.mint }.distinct().filter { it !in symbols }
        if (missing.isNotEmpty()) {
            runCatching { market.tokens(missing) }.getOrNull()?.value?.forEach { t -> t.symbol?.let { symbols[t.mint] = it.trim().take(12) } }
        }
        // Still unnamed, mostly NFTs CoinGecko doesn't list: the name their creator wrote on chain, read in one call.
        // Only the tokens a line will name: a transaction also lists many tokens that didn't move for this wallet.
        val shown = LinkedHashSet<String>()
        txs.filterNotNull().forEach { tx -> ActivityText.describe(tx, owner, { m -> shown += m; m }, nameOf) }
        val unnamed = shown.filter { it !in symbols }.take(limit * 2)
        if (unnamed.isNotEmpty()) {
            val decimals = txs.filterNotNull().flatMap { it.preTokenBalances + it.postTokenBalances }.associate { it.mint to it.decimals }
            runCatching {
                val data = rpc.accountsData(unnamed.map { TokenMetadata.address(it) })
                unnamed.zip(data).forEach { (mint, bytes) ->
                    val (name, symbol) = bytes?.let { TokenMetadata.parse(it) } ?: return@forEach
                    TokenMetadata.label(name, symbol, nft = decimals[mint] == 0)?.let { symbols[mint] = it }
                }
            }
        }
        val symbolOf = { mint: String -> symbols[mint] ?: Fmt.short(mint) }
        val lines = txs.filterNotNull().map { ActivityText.describe(it, owner, symbolOf, nameOf) }
        // A full page may have older transactions behind it; a shorter one reached the wallet's first transaction.
        return ActivityPage(lines, last = sigs.lastOrNull()?.signature ?: before, more = sigs.size >= limit)
    }
}

/** One page of history: its lines, where the next older page starts, and whether there may be one. */
data class ActivityPage(val lines: List<ActivityLine>, val last: String?, val more: Boolean)
