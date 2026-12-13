package app.serein.wallet.data

import app.serein.wallet.core.HttpStatusException
import app.serein.wallet.core.Messages
import app.serein.wallet.core.Programs
import app.serein.wallet.core.RecipientKind
import app.serein.wallet.core.TokenTrust
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.UnknownHostException

private const val OWNER = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
private const val FAKE_USDC = "GcWRWosocdUrJQ88RW3wTGC5y5EXqNxFUmCPe1LktprZ"
private const val USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

/** Answers RPC calls by method name, like the relay would. */
private class FakeRelay(
    val rpc: (String) -> String,
    val market: (String) -> String = { throw UnknownHostException("down") },
) : Transport {
    // Rpc.batch calls send() from several threads at once.
    val headersSeen: MutableList<Map<String, String>> = java.util.Collections.synchronizedList(mutableListOf())
    override fun send(method: String, url: String, body: String?, headers: Map<String, String>): String {
        headersSeen += headers
        if (url.contains("/api/market")) return market(url)
        val c = Json.parseToJsonElement(body!!).jsonObject
        val id = c["id"]!!.jsonPrimitive.int
        val r = rpc(c["method"]!!.jsonPrimitive.content)
        return if (r.startsWith("ERR")) """{"jsonrpc":"2.0","id":$id,"error":{"code":-32002,"message":"${r.drop(3)}"}}"""
        else """{"jsonrpc":"2.0","id":$id,"result":$r}"""
    }
}

private fun tokenAccounts(vararg items: String) = """{"value":[${items.joinToString(",")}]}"""
private fun tokenAccount(address: String, mint: String, amount: String, decimals: Int, delegate: String? = null) = """
  {"pubkey":"$address","account":{"data":{"parsed":{"info":{"mint":"$mint","owner":"$OWNER",
   "tokenAmount":{"amount":"$amount","decimals":$decimals,"uiAmount":0}${if (delegate != null) ""","delegate":"$delegate","delegatedAmount":{"amount":"18446744073709551615","decimals":$decimals}""" else ""}}}}}}
"""

class RpcTest {
    @Test fun sendsTheRelayOriginAndReadsBalances() {
        val fake = FakeRelay({ m ->
            when (m) {
                "getBalance" -> """{"value":2500000000}"""
                else -> tokenAccounts()
            }
        })
        val (lamports, accounts) = Rpc(Relay("https://relay.example", fake)).balanceAndTokens(OWNER)
        assertEquals(2_500_000_000L, lamports)
        assertTrue(accounts.isEmpty())
        assertEquals("https://relay.example", fake.headersSeen.first()["Origin"])
    }

    @Test fun rateLimitedBecomesBusy() {
        val t = Transport { _, _, _, _ -> throw HttpStatusException(429) }
        try {
            Rpc(Relay("https://r", t)).latestBlockhash()
            fail()
        } catch (e: Throwable) {
            assertEquals(Messages.BUSY, Messages.of(e))
        }
    }

    @Test fun networkCutBecomesOffline() {
        val t = Transport { _, _, _, _ -> throw UnknownHostException("no network") }
        try {
            Rpc(Relay("https://r", t)).balanceAndTokens(OWNER)
            fail()
        } catch (e: Throwable) {
            assertEquals(Messages.OFFLINE, Messages.of(e))
        }
    }

    @Test fun recipientKinds() {
        fun kind(answer: String) = Rpc(Relay("https://r", FakeRelay({ answer }))).recipientKind(OWNER)
        assertEquals(RecipientKind.NEW_ADDRESS, kind("""{"value":null}"""))
        assertEquals(RecipientKind.WALLET, kind("""{"value":{"owner":"11111111111111111111111111111111","executable":false,"lamports":1}}"""))
        assertEquals(RecipientKind.TOKEN_ACCOUNT, kind("""{"value":{"owner":"${Programs.TOKEN.base58()}","executable":false,"lamports":1}}"""))
        assertEquals(RecipientKind.PROGRAM, kind("""{"value":{"owner":"BPFLoaderUpgradeab1e11111111111111111111111","executable":true,"lamports":1}}"""))
    }

    @Test fun simulationErrorIsReadable() {
        val rpc = Rpc(Relay("https://r", FakeRelay({ """{"value":{"err":"BlockhashNotFound","logs":[],"accounts":null}}""" })))
        val sim = rpc.simulate(ByteArray(10), listOf(OWNER))
        assertEquals(Messages.EXPIRED, Messages.ofSimulation(sim.err!!, sim.logs))
    }
}

class PortfolioTest {
    private val rpcAnswers = { m: String ->
        when (m) {
            "getBalance" -> """{"value":1000000000}"""
            else -> tokenAccounts(
                tokenAccount("Acc1111111111111111111111111111111111111111", USDC, "25000000", 6, delegate = "Dele111111111111111111111111111111111111111"),
                tokenAccount("Acc2222222222222222222222222222222222222222", FAKE_USDC, "1000000000", 6),
            ).let { if (m == "getTokenAccountsByOwner") it else it }
        }
    }

    @Test fun scamTokenIsNotCountedAndOpenPermissionIsFound() {
        // Only the first token-account call (Token) answers with accounts. The calls run on several threads at
        // once, so "first" is taken atomically: a plain flag let both calls answer, now and then (USDC twice).
        val first = java.util.concurrent.atomic.AtomicBoolean(true)
        val fake = FakeRelay(
            rpc = { m -> if (m == "getTokenAccountsByOwner" && !first.getAndSet(false)) tokenAccounts() else rpcAnswers(m) },
            market = { """{"tokens":[{"mint":"${Programs.WSOL_MINT}","symbol":"SOL","priceUsd":100,"change24hPct":10},{"mint":"$USDC","symbol":"USDC","priceUsd":1,"liquidityUsd":1e9},{"mint":"$FAKE_USDC","symbol":"USDC","priceUsd":1,"liquidityUsd":5e5}],"cachedAt":1000}""" },
        )
        val relay = Relay("https://r", fake)
        val s = PortfolioLoader(Rpc(relay), Market(relay)).load(OWNER, emptySet(), null, now = 5000)
        assertEquals(125.0, s.totalUsd, 1e-9) // 1 SOL x 100 + 25 USDC; the fake USDC is left out
        assertEquals(TokenTrust.BLOCKED, s.holdings.first { it.mint == FAKE_USDC }.verdict.trust)
        assertEquals(1, s.permissions.size)
        assertTrue(s.permissions.first().unlimited)
        assertEquals(1000L, s.pricesAt)
    }

    @Test fun coinGeckoDownKeepsLastKnownPrices() {
        val relay = Relay("https://r", FakeRelay({ m -> if (m == "getBalance") """{"value":2000000000}""" else tokenAccounts() }))
        val previous = Snapshot(
            OWNER, listOf(Holding(Programs.WSOL_MINT, "SOL", "Solana", coinId = "solana", amount = 1.0, units = 1_000_000_000, decimals = 9, priceUsd = 80.0)),
            emptyList(), 1_000_000_000, savedAt = 10, pricesAt = 10,
        )
        val s = PortfolioLoader(Rpc(relay), Market(relay)).load(OWNER, emptySet(), previous, now = 99)
        assertEquals(160.0, s.totalUsd, 1e-9) // new balance, last known price
        assertEquals(10L, s.pricesAt) // "Mis à jour il y a…" uses the old price time
        assertFalse(s.holdings.isEmpty())
    }
}

class SkrNamesTest {
    private fun record(owner: ByteArray, expires: Long = 0): ByteArray = ByteArray(200).also { b ->
        owner.copyInto(b, 40)
        for (i in 0 until 8) b[104 + i] = ((expires ushr (8 * i)) and 0xFF).toByte()
    }
    private fun key(s: String) = app.serein.wallet.core.Base58.decode(s)!!

    @Test fun readsOnlySkrNames() {
        assertEquals("lea", SkrNames.label("  Lea.SKR "))
        assertEquals("nina-7_x", SkrNames.label("nina-7_x.skr"))
        assertEquals(null, SkrNames.label("lea.sol"))
        assertEquals(null, SkrNames.label(".skr"))
        assertEquals(null, SkrNames.label("le a.skr"))
        // Only plain letters: a Cyrillic "а" could pass for someone else's "a".
        assertEquals(null, SkrNames.label("lе\u0430.skr"))
        assertEquals(null, SkrNames.label("léa.skr"))
        assertEquals(null, SkrNames.label(OWNER))
    }

    /** Same accounts as the AllDomains reference library (@onsol/tldparser). */
    @Test fun derivesTheSameAccountsAsAllDomains() = kotlinx.coroutines.runBlocking {
        assertEquals("CFXoyWhfSB9aaEXqYwXH9MzmogibWyTAQ9cbm2aJc4E1", SkrNames.domainAccount("toly").base58())
        assertEquals("8xjuFwMEDZcZcifUQ7KxAyneMvBrNAarU8tfnKHg1H3J", SkrNames.domainAccount("solanamobile").base58())
    }

    @Test fun resolvesAPlainName() = kotlinx.coroutines.runBlocking {
        val domain = SkrNames.domainAccount("lea").base58()
        val reads = mapOf(domain to record(key(OWNER)))
        assertEquals(OWNER, SkrNames.resolve("lea", { reads[it] }, { null }))
        assertEquals(null, SkrNames.resolve("marc", { reads[it] }, { null }))
    }

    @Test fun expiredNameResolvesToNothing() = kotlinx.coroutines.runBlocking {
        val domain = SkrNames.domainAccount("lea").base58()
        val now = 2_000_000_000_000L
        val reads = mapOf(domain to record(key(OWNER), expires = now / 1000 - 60))
        assertEquals(null, SkrNames.resolve("lea", { reads[it] }, { null }, now))
        val later = mapOf(domain to record(key(OWNER), expires = now / 1000 + 60))
        assertEquals(OWNER, SkrNames.resolve("lea", { later[it] }, { null }, now))
    }

    @Test fun nameHeldAsAnNftBelongsToTheNftHolder() = kotlinx.coroutines.runBlocking {
        val domainKey = SkrNames.domainAccount("lea")
        val nftRecord = SkrNames.nftRecord(domainKey).base58()
        val mint = USDC
        val holderAccount = FAKE_USDC
        val nft = ByteArray(170).also { it[8] = 1; key(mint).copyInto(it, 74) }
        val tokenAccount = ByteArray(165).also { key(mint).copyInto(it, 0); key(OWNER).copyInto(it, 32) }
        val reads = mapOf(domainKey.base58() to record(key(nftRecord)), nftRecord to nft, holderAccount to tokenAccount)
        assertEquals(OWNER, SkrNames.resolve("lea", { reads[it] }, { m -> if (m == mint) holderAccount else null }))
        val inactive = reads + (nftRecord to nft.copyOf().also { it[8] = 2 })
        assertEquals(null, SkrNames.resolve("lea", { inactive[it] }, { holderAccount }))
    }
}

class MarketCheckTest {
    private val mint = "5z3EqYQo9HiCEs3R84RCDMu2n7anpDMxRhdK8PSWmrRC"
    private val healthy = app.serein.wallet.core.MarketCheck(
        mint = mint, listed = true, priceUsd = 0.011, liquidityUsd = 477_598.0, volume24hUsd = 39_960.0, gtScore = 69.7,
        holders = 68_379, top10Pct = 49.8, topHolders = listOf(app.serein.wallet.core.TopHolder(16.2), app.serein.wallet.core.TopHolder(6.4, "LP")),
        mintAuthority = false, freezeAuthority = false,
    )
    private val ok = app.serein.wallet.core.TokenVerdict(TokenTrust.KNOWN)
    private fun ids(c: app.serein.wallet.core.MarketCheck, known: Boolean = false) =
        app.serein.wallet.core.TokenSafety.marketWarnings(c, known).map { it.title.id }

    @Test fun healthyMarketSaysNothing() {
        assertTrue(ids(healthy).isEmpty())
        assertEquals(ok, app.serein.wallet.core.TokenSafety.withMarket(ok, healthy, wellKnown = false))
    }

    @Test fun thinMarketIsFlaggedWorstFirst() {
        val thin = healthy.copy(liquidityUsd = 420.0, volume24hUsd = 12.0, gtScore = 12.0, freezeAuthority = true, mintAuthority = true,
            topHolders = listOf(app.serein.wallet.core.TopHolder(91.0, "LP"), app.serein.wallet.core.TopHolder(62.0)))
        val w = app.serein.wallet.core.TokenSafety.marketWarnings(thin, wellKnown = false)
        assertEquals(app.serein.wallet.core.Severity.STOP, w.first().severity)
        assertEquals(
            listOf(app.serein.wallet.R.string.mc_no_liquidity, app.serein.wallet.R.string.mc_no_volume, app.serein.wallet.R.string.mc_one_holder,
                app.serein.wallet.R.string.mc_freeze, app.serein.wallet.R.string.mc_mint, app.serein.wallet.R.string.mc_low_score),
            w.map { it.title.id },
        )
        // The pool ("LP") holding 91% is not "one wallet": the 62% one is.
        assertEquals(listOf<Any>(app.serein.wallet.core.Fmt.share(62.0)), w[2].title.args.toList())
        assertEquals(app.serein.wallet.core.TokenWhy.LOW_LIQUIDITY, app.serein.wallet.core.TokenSafety.withMarket(ok, thin, false).why)
    }

    @Test fun marketDecidesWhetherAPriceCounts() {
        val S = app.serein.wallet.core.TokenSafety
        assertEquals(app.serein.wallet.core.TokenWhy.NOT_LISTED, S.withMarket(ok, healthy.copy(listed = false), false).why)
        assertEquals(app.serein.wallet.core.TokenWhy.LOW_VOLUME, S.withMarket(ok, healthy.copy(volume24hUsd = 40.0), false).why)
        assertEquals(app.serein.wallet.core.TokenWhy.CONCENTRATED, S.withMarket(ok, healthy.copy(topHolders = listOf(app.serein.wallet.core.TopHolder(55.0))), false).why)
        assertEquals(TokenTrust.SUSPICIOUS, S.withMarket(ok, healthy.copy(honeypot = true), false).trust)
        // Never raises trust, and leaves well-known tokens alone (USDC's issuer can freeze and mint by design).
        val scam = app.serein.wallet.core.TokenVerdict(TokenTrust.BLOCKED, app.serein.wallet.core.TokenWhy.SCAM)
        assertEquals(scam, S.withMarket(scam, healthy, false))
        assertEquals(ok, S.withMarket(ok, healthy.copy(liquidityUsd = 10.0), wellKnown = true))
        assertTrue(ids(healthy.copy(freezeAuthority = true, mintAuthority = true), known = true).isEmpty())
        assertEquals(listOf(app.serein.wallet.R.string.mc_honeypot), ids(healthy.copy(honeypot = true), known = true))
    }

    @Test fun brandNewThinlyTradedTokenIsFlagged() {
        val now = 1_800_000_000_000L
        val young = healthy.copy(firstTradedAt = now - 5 * 3_600_000L, checkedAt = now, traders24h = 6, buys24h = 40, sells24h = 0)
        val w = app.serein.wallet.core.TokenSafety.marketWarnings(young, wellKnown = false)
        assertEquals(
            listOf(app.serein.wallet.R.string.mc_new_token, app.serein.wallet.R.string.mc_few_traders, app.serein.wallet.R.string.mc_no_sells),
            w.map { it.title.id },
        )
        assertEquals(listOf<Any>("5\u00A0h"), w[0].detail.args.toList())
        assertEquals(listOf<Any>("40\u00A0min"), app.serein.wallet.core.TokenSafety.marketWarnings(young.copy(firstTradedAt = now - 40 * 60_000L), false)[0].detail.args.toList())
        // Weeks old, many wallets, sales on both sides: nothing to say. Nor for a well-known token.
        val settled = healthy.copy(firstTradedAt = now - 30 * 86_400_000L, checkedAt = now, traders24h = 226, buys24h = 375, sells24h = 341)
        assertTrue(ids(settled).isEmpty())
        assertTrue(ids(young, known = true).isEmpty())
        // Few wallets but almost no volume: the "no volume" warning already says it.
        assertFalse(app.serein.wallet.R.string.mc_few_traders in ids(healthy.copy(traders24h = 3, volume24hUsd = 50.0)))
        // These signals warn; they don't take the token out of the total.
        assertEquals(ok, app.serein.wallet.core.TokenSafety.withMarket(ok, young, wellKnown = false))
    }

    @Test fun marketCheckReadsFirstTradeAndTraders() {
        val fake = FakeRelay(rpc = { "{}" }, market = {
            """{"check":{"mint":"$mint","listed":true,"firstTradedAt":1768936868000,"buys24h":375,"sells24h":341,"traders24h":226},"cachedAt":9}"""
        })
        val c = Market(Relay("https://r", fake)).check(mint)
        assertEquals(1_768_936_868_000L, c.firstTradedAt)
        assertEquals(375L, c.buys24h)
        assertEquals(341L, c.sells24h)
        assertEquals(226L, c.traders24h)
        val bare = Market(Relay("https://r", FakeRelay(rpc = { "{}" }, market = { """{"check":{"mint":"$mint","listed":true},"cachedAt":9}""" }))).check(mint)
        assertEquals(null, bare.firstTradedAt)
        assertEquals(null, bare.traders24h)
    }

    @Test fun walletWithManyTokensIsPricedInChunksOf30() {
        val asked = mutableListOf<String>()
        val fake = FakeRelay(rpc = { "{}" }, market = { url -> asked += url; """{"tokens":[],"cachedAt":1}""" })
        val mints = (1..75).map { i -> app.serein.wallet.core.Base58.encode(ByteArray(32) { (i + it).toByte() }) }
        Market(Relay("https://r", fake)).tokens(mints)
        assertEquals(3, asked.size)
        val many = (1..300).map { i -> app.serein.wallet.core.Base58.encode(ByteArray(32) { (i * 7 + it).toByte() }) }
        asked.clear()
        Market(Relay("https://r", fake)).tokens(many)
        assertEquals(Market.MAX_MINTS / Market.CHUNK, asked.size)
    }

    @Test fun unknownTokenWithThinMarketLeavesTheTotal() {
        val longTail = "5z3EqYQo9HiCEs3R84RCDMu2n7anpDMxRhdK8PSWmrRC"
        val fake = FakeRelay(
            rpc = { m ->
                when (m) {
                    "getBalance" -> """{"value":1000000000}"""
                    else -> tokenAccounts(tokenAccount("Acc3333333333333333333333333333333333333333", longTail, "1000000000", 6))
                }
            },
            market = { url ->
                when {
                    "kind=check" in url -> """{"check":{"mint":"$longTail","listed":true,"priceUsd":0.5,"liquidityUsd":300,"volume24hUsd":20},"cachedAt":7}"""
                    else -> """{"tokens":[{"mint":"${Programs.WSOL_MINT}","symbol":"SOL","priceUsd":100},{"mint":"$longTail","symbol":"TAIL","name":"Tail","priceUsd":0.5,"liquidityUsd":300000}],"cachedAt":7}"""
                }
            },
        )
        val relay = Relay("https://r", fake)
        val s = PortfolioLoader(Rpc(relay), Market(relay)).load(OWNER, emptySet(), null, now = 5000)
        val tail = s.holdings.first { it.mint == longTail }
        assertEquals(app.serein.wallet.core.TokenWhy.LOW_LIQUIDITY, tail.verdict.why)
        assertEquals(300.0, tail.check!!.liquidityUsd!!, 0.0)
        assertEquals(100.0, s.totalUsd, 1e-9) // its 1 000 TAIL at $0.50 are left out
    }
}

class AlertTest {
    @Test
    fun sameWaitingAlertIsFound() {
        val list = listOf(
            PriceAlert(1, "solana", "SOL", above = true, targetUsd = 150.0),
            PriceAlert(2, "", "BONK", above = false, targetUsd = 0.000012, mint = FAKE_USDC),
            PriceAlert(3, "jupiter", "JUP", above = true, targetUsd = 1.2, triggered = true),
        )
        assertTrue(list.hasWaiting("solana", "So111", above = true, target = 150.0))
        assertFalse(list.hasWaiting("solana", "So111", above = false, target = 150.0))
        assertFalse(list.hasWaiting("solana", "So111", above = true, target = 151.0))
        assertTrue(list.hasWaiting(null, FAKE_USDC, above = false, target = 0.000012))
        assertFalse(list.hasWaiting(null, USDC, above = false, target = 0.000012))
        // Reached alerts don't count: the same target can be set again.
        assertFalse(list.hasWaiting("jupiter", "JUP", above = true, target = 1.2))
    }
}
