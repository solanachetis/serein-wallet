package app.serein.wallet.demo

import app.serein.wallet.core.ActivityKind
import app.serein.wallet.core.ActivityLine
import app.serein.wallet.core.Change
import app.serein.wallet.core.Fmt
import app.serein.wallet.core.Goal
import app.serein.wallet.core.Programs
import app.serein.wallet.core.Streak
import app.serein.wallet.core.TokenTrust
import app.serein.wallet.core.TokenVerdict
import app.serein.wallet.core.TokenWhy
import app.serein.wallet.core.ActivityTitle
import app.serein.wallet.core.MarketCheck
import app.serein.wallet.core.TopHolder
import app.serein.wallet.data.Contact
import app.serein.wallet.data.FoundToken
import app.serein.wallet.data.Holding
import app.serein.wallet.data.PriceAlert
import app.serein.wallet.data.Priced
import app.serein.wallet.data.Preview
import app.serein.wallet.data.Snapshot
import app.serein.wallet.data.SwapOrder
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.sin

/**
 * A made-up wallet, opened in one tap from the first screen ("Try the demo wallet") so anyone can explore
 * Serein without a funded wallet, and used for the store screenshots so no real balance or address is shown.
 * Read-only: [WalletModel.demo] keeps it in memory, saves nothing, and every sign button stops before the wallet.
 * Every address below was drawn at random and belongs to no one.
 */
object Demo {
    const val OWNER = "7KhGRJq9F6f3HWpydii9y9J16v4ykD4eNayYe1tXssBD"
    private const val MARC = "CFeghBjGMUDGbCU1xScUbFoKwC3ZwJRPYnm6CrhHgH6i"
    private const val LEA = "8Zj1uzWoCoExyXNJDVYbsK4TvUcxESujLGLY3i3yoxyu"
    private const val OTHER = "7MfdsNNM71xNBY1FEGypEbQF4mZ6EpKWnL9K8V7AE3W5"
    private const val USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"
    private const val SKR = "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3"
    private const val SCAM = "EGvmciQH9TwhKz9fdNSfW4Mr7jc4H93eHfgeBVSSWK3A"
    /** PONKE: a real long-tail Solana token, with figures as CoinGecko showed them on 11 December 2026. */
    private const val PONKE = "5z3EqYQo9HiCEs3R84RCDMu2n7anpDMxRhdK8PSWmrRC"
    private const val PONKE_PRICE = 0.01108
    private const val TOKEN_PROGRAM = "TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA"

    val contacts = listOf(Contact("Léa", LEA), Contact("Marc", MARC))
    val alerts = listOf(
        PriceAlert(3, "solana", "SOL", above = true, targetUsd = 60.0, triggered = true, triggeredAt = System.currentTimeMillis() - 2 * 3_600_000L),
        PriceAlert(1, "solana", "SOL", above = true, targetUsd = 70.0),
        PriceAlert(2, "solana", "SOL", above = false, targetUsd = 55.0),
    )
    val goal = Goal(1_000.0)
    fun streak(today: Long) = Streak(12, today)

    /** Seeker ID names known to the demo: the two contacts. Any other name is "not found". */
    fun skrName(label: String): String? = when (label) {
        "lea" -> LEA
        "marc" -> MARC
        else -> null
    }

    private const val SOL_PRICE = 61.80

    fun snapshot(now: Long = System.currentTimeMillis()): Snapshot = Snapshot(
        owner = OWNER,
        holdings = listOf(
            Holding(
                mint = Programs.WSOL_MINT, symbol = "SOL", name = "Solana",
                image = "https://coin-images.coingecko.com/coins/images/21629/large/solana.jpg?1696520989",
                coinId = "solana", amount = 8.4213, units = 8_421_300_000, decimals = 9,
                priceUsd = SOL_PRICE, change24hPct = 2.4, liquidityUsd = 1.6e10,
            ),
            Holding(
                mint = USDC, symbol = "USDC", name = "USD Coin",
                image = "https://coin-images.coingecko.com/coins/images/6319/large/USDC.png?1769615602",
                coinId = "usd-coin", amount = 250.0, units = 250_000_000, decimals = 6,
                priceUsd = 0.9999, change24hPct = 0.01, liquidityUsd = 3e8,
                tokenAccount = "4487akBtCFUcb5SaYh3wtF8oBGKXRSGeXhauADujM8bW", tokenProgram = TOKEN_PROGRAM,
            ),
            Holding(
                mint = SKR, symbol = "SKR", name = "Seeker",
                image = "https://coin-images.coingecko.com/coins/images/70974/large/seeker-logo.jpg?1764922774",
                coinId = "seeker", amount = 12_500.0, units = 12_500_000_000, decimals = 6,
                priceUsd = 0.0091, change24hPct = 3.1, liquidityUsd = 5e5,
                tokenAccount = "StA3Xv1KTSVxuvvEkNRGHWmXbMGPhr3RiyNWVpgThpN", tokenProgram = TOKEN_PROGRAM,
            ),
            Holding(
                mint = SCAM, symbol = "SOLDROP", name = "SOLDROP",
                amount = 5_000.0, units = 5_000_000_000, decimals = 6,
                tokenAccount = "H4A8zXJBq7dmkBmyKP1eAEjj9u57hQAZQFXbDx4jZGD1", tokenProgram = TOKEN_PROGRAM,
                verdict = TokenVerdict(TokenTrust.BLOCKED, TokenWhy.SCAM),
            ),
        ),
        permissions = emptyList(),
        lamports = 8_421_300_000,
        savedAt = now - 60_000,
        pricesAt = now - 60_000,
    )

    /** Seconds since 1970 for a day before today ([daysAgo]) at a given time. */
    private fun at(daysAgo: Long, hour: Int, minute: Int): Long =
        LocalDate.now().minusDays(daysAgo).atTime(LocalTime.of(hour, minute)).atZone(ZoneId.systemDefault()).toEpochSecond()

    fun activity(): List<ActivityLine> {
        fun line(sig: String, kind: ActivityKind, title: ActivityTitle, args: List<String>, amount: String, mint: String, qty: Double, plus: Boolean, time: Long, who: String?) =
            ActivityLine(sig, kind, title, args, amount, mint, qty, plus, failed = false, blockTime = time, counterparty = who, feeLamports = 5_000)
        val sol = Programs.WSOL_MINT
        return listOf(
            line("2bg57DEPyFZXBp69geQhafkKbWSsJZDosw7wiTcfTWRJqdJMdkhDm3WvkzNnWSTj3Xo377rLzJkoDjGgX5kn6okE", ActivityKind.SENT,
                ActivityTitle.SENT_TO, listOf(Fmt.token(0.5, "SOL"), "Marc"), "−${Fmt.token(0.5, "SOL")}", sol, 0.5, false, at(0, 9, 12), MARC),
            line("4Rftc6B1dWthzozC8tCZ4UqjRfrAUduNQoVfBMpHE8zL4oiQrCQB35XJmUqZWNRmWCtVDsirNoLzDFsTtVHFoK5F", ActivityKind.RECEIVED,
                ActivityTitle.RECEIVED_FROM, listOf(Fmt.token(120.0, "USDC"), "Léa"), "+${Fmt.token(120.0, "USDC")}", USDC, 120.0, true, at(0, 8, 40), LEA),
            line("65Bsu1yV8UTgytHPmeHCoh3skMFv5VUcUu1frwvU7VBt76PrGaATsp4LGeEqUquA8nHV1p5p84zSZ9HJjyYLWrFD", ActivityKind.SWAP,
                ActivityTitle.SWAP, listOf("SOL", "USDC"), "${Fmt.token(2.1, "SOL")} → ${Fmt.token(130.0, "USDC")}", USDC, 130.0, true, at(1, 18, 5), null),
            line("5ryAgR1J9P3jvKrWGQYmscSX2PRWorjQvF2pQPhF3pJP4M2FWrocfLH28ZN9a9b7AnLfwppLbV5dALNz8MpbVmo", ActivityKind.RECEIVED,
                ActivityTitle.RECEIVED_FROM, listOf(Fmt.token(2.0, "SOL"), Fmt.short(OTHER)), "+${Fmt.token(2.0, "SOL")}", sol, 2.0, true, at(1, 11, 30), OTHER),
            line("jqai9WkpTBxZhr7yZ2QM9eG1rvy3i7wn9a74ZZa3AzcnDFwsvfH2QqU8rXGEKA4rHntHAQDETK9G7QQmwGfnDcc", ActivityKind.SENT,
                ActivityTitle.SENT_TO, listOf(Fmt.token(1_000.0, "SKR"), "Léa"), "−${Fmt.token(1_000.0, "SKR")}", SKR, 1_000.0, false, at(3, 20, 15), LEA),
            line("2Xjmwdv7YCAsuhvPDsa69eNR2DpJUSqoBufqNsgSEFuaPAVzAvYA6o2puqLWVyH7LCmZ2wroztcwT8kSsNNuBiVi", ActivityKind.RECEIVED,
                ActivityTitle.RECEIVED_FROM, listOf(Fmt.token(13_500.0, "SKR"), Fmt.short(OTHER)), "+${Fmt.token(13_500.0, "SKR")}", SKR, 13_500.0, true, at(5, 14, 2), OTHER),
        )
    }

    /** A calm, believable price line that ends on today's price. */
    fun chart(coinId: String, days: Int, now: Long = System.currentTimeMillis()): Priced<List<Pair<Long, Double>>> {
        val last = when (coinId) { "solana" -> SOL_PRICE; "seeker" -> 0.0091; "ponke" -> PONKE_PRICE; else -> 1.0 }
        val n = 96
        val span = days * 86_400_000L
        val drift = when (days) { 1 -> 0.024; 7 -> 0.061; else -> 0.12 }
        val points = (0 until n).map { i ->
            val t = i / (n - 1.0)
            val wave = 0.012 * sin(t * 2 * PI * 2.3) + 0.006 * sin(t * 2 * PI * 7.1 + 1.3) + 0.003 * sin(t * 2 * PI * 17.0)
            val endWave = 0.012 * sin(2 * PI * 2.3) + 0.006 * sin(2 * PI * 7.1 + 1.3) + 0.003 * sin(2 * PI * 17.0)
            val v = last * (1 - drift * (1 - t) + wave - endWave * t)
            (now - span + (span * t).toLong()) to v
        }
        return Priced(points, now, stale = false)
    }

    /** The onchain price line of a token: the same calm demo line, ending on its demo price. */
    fun tokenChart(mint: String, days: Int, now: Long = System.currentTimeMillis()): Priced<List<Pair<Long, Double>>> {
        val price = snapshot(now).holdings.firstOrNull { it.mint == mint }?.priceUsd ?: 1.0
        val base = chart("usd-coin", days, now)
        return Priced(base.value.map { (t, v) -> t to v * price }, now, stale = false)
    }

    private fun ponkeCheck(now: Long) = MarketCheck(
        mint = PONKE, listed = true, symbol = "PONKE", name = "Ponke", priceUsd = PONKE_PRICE,
        liquidityUsd = 477_598.0, volume24hUsd = 39_960.0, fdvUsd = 6_154_954.0, gtScore = 69.7, verified = true,
        holders = 68_379, top10Pct = 49.8,
        topHolders = listOf(TopHolder(16.2), TopHolder(8.5), TopHolder(6.4, "LP"), TopHolder(3.8), TopHolder(3.1)),
        mintAuthority = true, freezeAuthority = false, buys24h = 375, sells24h = 341, traders24h = 226, checkedAt = now - 60_000,
    )

    /** CoinGecko's onchain market check, as it read on 11 December 2026 for the demo's tokens. */
    fun check(mint: String, now: Long = System.currentTimeMillis()): MarketCheck = when (mint) {
        PONKE -> ponkeCheck(now)
        SKR -> MarketCheck(
            mint = SKR, listed = true, symbol = "SKR", name = "Seeker", priceUsd = 0.0091, liquidityUsd = 487_128.0,
            volume24hUsd = 54_632.0, gtScore = 68.0, verified = true, holders = 46_233, top10Pct = 61.4,
            topHolders = listOf(TopHolder(48.7), TopHolder(5.1), TopHolder(1.7)), mintAuthority = true, freezeAuthority = false,
            buys24h = 4_966, sells24h = 13_677, traders24h = 3_262, checkedAt = now - 60_000,
        )
        USDC -> MarketCheck(
            mint = USDC, listed = true, symbol = "USDC", name = "USD Coin", priceUsd = 1.0, liquidityUsd = 2.87e8,
            volume24hUsd = 5.23e8, gtScore = 79.2, verified = true, holders = 9_642_784, top10Pct = 41.3,
            mintAuthority = true, freezeAuthority = true, buys24h = 36_186, sells24h = 35_841, traders24h = 8_281, checkedAt = now - 60_000,
        )
        else -> MarketCheck(mint = mint, listed = false, checkedAt = now - 60_000)
    }

    /** Search results as CoinGecko gave them for "seeker" on 11 December 2026: the real SKR, and two lookalikes. */
    fun search(query: String): List<FoundToken> {
        val q = query.trim().lowercase()
        val all = listOf(
            FoundToken("2Q1vCwW9hN2bcC8a8d4qhZgMyegMgZHPm2E6ivQpeyo2", "SKR", "Seeker", null, null, 0.0091, 19_876_600.0, 126_311.0),
            FoundToken("2ar83cybCAUs3cR5KyLgECkzDvaqocYzvfftTzicnb6V", "SKR", "Seeker", null, null, 0.0090, 15_832_233.0, 64.0),
            FoundToken(SKR, "SKR", "Seeker", "https://coin-images.coingecko.com/coins/images/70974/large/seeker-logo.jpg?1764922774", "seeker", 0.0091, 464_726.0, 19_165.0),
            FoundToken(PONKE, "PONKE", "Ponke", "https://coin-images.coingecko.com/coins/images/33929/large/ponke-logo.png?1747200908", "ponke", PONKE_PRICE, 477_598.0, 39_960.0),
        )
        return all.filter { q.length >= 2 && (it.symbol.orEmpty().lowercase().contains(q) || it.name.orEmpty().lowercase().contains(q)) }
    }

    /** What the network check would show for a plain send: the amount leaves, plus a tiny fee. */
    fun sendPreview(mint: String, amount: Double): Preview = Preview(listOf(Change(mint, -amount)), feeLamports = 5_000, refusal = null)

    /** A swap quote at today's demo prices, minus a small price move. */
    fun swapOrder(inUsd: Double, outPriceUsd: Double, outDecimals: Int): SwapOrder {
        val out = inUsd * 0.998 / outPriceUsd
        val outUnits = (out * Math.pow(10.0, outDecimals.toDouble())).toLong()
        return SwapOrder(
            transaction = "demo", requestId = "demo", inUnits = null, outUnits = outUnits,
            priceImpactPct = 0.02, feeBps = 0, inUsd = inUsd, outUsd = out * outPriceUsd, error = null,
        )
    }

    fun swapPreview(giveMint: String, amount: Double, receiveMint: String, out: Double): Preview =
        Preview(listOf(Change(giveMint, -amount), Change(receiveMint, out)), feeLamports = 5_000, refusal = null)
}
