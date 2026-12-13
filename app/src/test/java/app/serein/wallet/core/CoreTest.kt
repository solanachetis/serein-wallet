package app.serein.wallet.core

import app.serein.wallet.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import kotlin.random.Random

private const val A = "7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAsU"
private const val B = "9WzDXwBbmkg8ZTbNMqUxvQRAyrZzDsGYdLVL9zYtAWWM"
private const val USDC = "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v"

/** Tests that read formatted numbers pin the language, so they pass on any machine. */
abstract class InFrench {
    @Before fun french() { Fmt.locale = Locale.FRANCE }
    @After fun reset() { Fmt.locale = null }
}

class FormatTest : InFrench() {
    @Test fun pricesAndMarketFiguresInFrench() {
        assertEquals("0,01108 $", plain(Fmt.price(0.011079)))
        assertEquals("478 k$", plain(Fmt.usdShort(477_598.0)))
        assertEquals("1,2 M$", plain(Fmt.usdShort(1_234_567.0)))
        assertEquals("48,7 %", plain(Fmt.share(48.66)))
        assertEquals("46 233", plain(Fmt.count(46_233)))
    }

    @Test fun dollarsInFrench() {
        assertEquals("1 234,56 $", plain(Fmt.usd(1234.56)))
        assertTrue(' ' !in Fmt.usd(1234.56) && ' ' !in Fmt.token(0.13, "SOL"))
        assertEquals("0,13 $", plain(Fmt.usd(0.13)))
        assertEquals("−4,10 $", plain(Fmt.usd(-4.1)))
        assertEquals("0,0003 $", plain(Fmt.usd(0.0003)))
        assertEquals("+1,5 %", plain(Fmt.pct(1.5)))
        assertEquals("−3,2 %", plain(Fmt.pct(-3.2)))
        // A change that rounds to zero has no sign: "0,0 %", never "−0,0 %".
        assertEquals("0,0 %", plain(Fmt.pct(-0.01)))
        assertEquals("0,0 %", plain(Fmt.pct(0.0)))
    }

    @Test fun addressLikeNames() {
        assertTrue(Fmt.looksLikeAddress("6V8Wd6jVJgAuQMBHNBcYznCiP12kwTJhbJmPbh3d"))
        assertFalse(Fmt.looksLikeAddress("Moonwalk Fitness"))
        assertFalse(Fmt.looksLikeAddress("WorldCup"))
    }

    @Test fun typedAmounts() {
        assertEquals(0.5, Fmt.parseAmount("0,5")!!, 0.0)
        assertEquals(1000.25, Fmt.parseAmount("1 000,25")!!, 1e-9)
        assertNull(Fmt.parseAmount("abc"))
        assertNull(Fmt.parseAmount("1,2,3"))
        assertNull(Fmt.parseAmount("-1"))
        assertNull(Fmt.parseAmount("0"))
    }

    @Test fun baseUnitsWithoutDrift() {
        assertEquals(130_000_000L, toBaseUnits(0.13, 9))
        assertEquals(100_000L, toBaseUnits(0.1, 6))
        assertEquals(0.13, fromBaseUnits(130_000_000L, 9), 0.0)
    }

    @Test fun addressShortForm() {
        assertEquals("7xKX\u2060…\u2060gAsU", Fmt.short(A))
    }

    @Test fun backInATextField() {
        assertEquals("1234,5", Fmt.plain(1234.5))
        assertEquals("0,5", Fmt.localDecimal("0.5"))
    }
}

class FormatEnglishTest {
    @Before fun english() { Fmt.locale = Locale.US }
    @After fun reset() { Fmt.locale = null }

    @Test fun dollarsInEnglish() {
        assertEquals("$1,234.56", Fmt.usd(1234.56))
        assertEquals("$0.13", Fmt.usd(0.13))
        assertEquals("−$4.10", Fmt.usd(-4.1))
        assertEquals("< $0.0001", Fmt.usd(0.00001))
        assertEquals("+1.5%", Fmt.pct(1.5))
        assertEquals("0.0%", Fmt.pct(-0.01))
        assertEquals("$1,000", Fmt.usdWhole(1000.0))
        assertEquals("0.13\u00A0SOL", Fmt.token(0.13, "SOL"))
    }

    @Test fun pricesAndMarketFiguresInEnglish() {
        assertEquals("$0.01108", Fmt.price(0.011079))
        assertEquals("$0.0091", Fmt.price(0.0091))
        assertEquals("$0.000001868", Fmt.price(0.0000018679))
        assertEquals("$0.50", Fmt.price(0.5))
        assertEquals("$61.80", Fmt.price(61.8))
        assertEquals("$478K", Fmt.usdShort(477_598.0))
        assertEquals("$1.2M", Fmt.usdShort(1_234_567.0))
        assertEquals("$420", Fmt.usdShort(420.0))
        assertEquals("48.7%", Fmt.share(48.66))
        assertEquals("46,233", Fmt.count(46_233))
    }

    @Test fun alertTargetsStayApartForCheapTokens() {
        val price = 0.01108
        val targets = listOf(1.05, 1.10, 0.95, 0.90).map { app.serein.wallet.ui.nice(price * it) }
        assertEquals(4, targets.distinct().size)
        assertEquals("$0.0116", Fmt.price(targets[0]))
        assertEquals("$0.0122", Fmt.price(targets[1]))
        assertEquals(65.0, app.serein.wallet.ui.nice(61.8 * 1.05), 1e-9)
    }

    @Test fun typedAmountsInEnglish() {
        assertEquals(0.5, Fmt.parseAmount("0.5")!!, 0.0)
        assertEquals(1000.25, Fmt.parseAmount("1,000.25")!!, 1e-9)
        assertEquals(0.5, Fmt.parseAmount("0,5")!!, 0.0) // a French habit still works
        assertNull(Fmt.parseAmount("1,2,3"))
        // A single comma is a decimal mark: never read 1,000 times too big.
        assertEquals(0.005, Fmt.parseAmount("0,005")!!, 0.0)
        assertEquals(0.25, Fmt.parseAmount("0,250")!!, 0.0)
        assertEquals(1.5, Fmt.parseAmount("1,500")!!, 0.0)
        assertEquals(1.0, Fmt.parseAmount("1,000")!!, 0.0)
        // Thousands only when unmistakable.
        assertEquals(1_000_000.0, Fmt.parseAmount("1,000,000")!!, 0.0)
        assertNull(Fmt.parseAmount("0,000,001"))
    }

    @Test fun hugeAmountsAreRefusedNotCut() {
        try {
            toBaseUnits(1e11, 9) // 10^20 units: more than 64 bits hold
            org.junit.Assert.fail("expected a refusal")
        } catch (e: UserMessage) {
            assertEquals(Messages.INSUFFICIENT, e)
        }
    }

    @Test fun backInATextField() {
        assertEquals("1234.5", Fmt.plain(1234.5))
        assertEquals("0.5", Fmt.localDecimal("0.5"))
    }
}

class AddressTest {
    @Test fun validAndInvalid() {
        assertTrue(isValidAddress(A))
        assertFalse(isValidAddress("7xKXtg2CW87d97TXJSDpbD5jBkheTqA83TZRuJosgAs0")) // 0 is not base58
        assertFalse(isValidAddress("bonjour"))
        assertNull(AddressInput.parse("pas une adresse"))
    }

    @Test fun invisibleCharactersAreRemovedAndReported() {
        val r = AddressInput.parse("​$A‮")!!
        assertEquals(A, r.address)
        assertTrue(r.hadHiddenCharacters)
    }

    @Test fun solanaPayLink() {
        val r = AddressInput.parse("solana:$A?amount=1.5&label=Marc&spl-token=$USDC")!!
        assertEquals(A, r.address)
        assertEquals(1.5, r.amountFromLink!!, 0.0)
        assertEquals("Marc", r.labelFromLink)
        assertEquals(USDC, r.tokenFromLink)
    }

    @Test fun threeChoicesOneRight() {
        repeat(20) { seed ->
            val c = AddressCheck.choices(A, Random(seed))
            assertEquals(3, c.size)
            assertEquals(1, c.count { it == Fmt.short(A) })
            // Every decoy keeps one end right: both ends must be compared.
            c.filter { it != Fmt.short(A) }.forEach { assertTrue(it.startsWith(A.take(4)) || it.endsWith(A.takeLast(4))) }
        }
    }

    @Test fun lookalikeOfAKnownAddress() {
        val fake = A.take(4) + B.drop(4).dropLast(4) + A.takeLast(4)
        assertEquals(A to "Marc", AddressCheck.lookalike(fake, mapOf(A to "Marc")))
        assertNull(AddressCheck.lookalike(A, mapOf(A to "Marc")))
        assertNull(AddressCheck.lookalike(B, mapOf(A to "Marc")))
    }
}

class SendChecksTest : InFrench() {
    private fun draft(
        amount: Double = 0.1, usd: Double? = 15.0, known: Map<String, String> = mapOf(B to "Marc"), to: String = B,
        kind: RecipientKind = RecipientKind.WALLET, limit: Double? = 500.0, sentToday: Double = 0.0, sol: Double = 1.0,
        verdict: TokenVerdict = TokenVerdict(TokenTrust.KNOWN), clipboardChanged: Boolean = false, isSol: Boolean = true,
        balance: Double = 1.0, total: Double = 150.0,
    ) = SendDraft(
        owner = A, recipient = Recipient(to), recipientKind = kind, symbol = if (isSol) "SOL" else "USDC", isSol = isSol,
        amount = amount, amountUsd = usd, tokenBalance = balance, solBalance = sol, walletTotalUsd = total, known = known,
        verdict = verdict, sentTodayUsd = sentToday, dailyLimitUsd = limit, clipboardChanged = clipboardChanged,
    )

    private fun titles(d: SendDraft) = SendChecks.run(d).map { it.severity to it.title }

    @Test fun normalSendToAContactHasNoWarning() = assertEquals(emptyList<Any>(), titles(draft()))

    @Test fun insufficientBalanceStops() {
        val w = SendChecks.run(draft(amount = 2.0, usd = 300.0, limit = null))
        assertTrue(w.any { it.severity == Severity.STOP && it.title == Txt(R.string.chk_balance) })
    }

    @Test fun keepsSolForFees() {
        val w = SendChecks.run(draft(amount = 0.9995))
        assertTrue(w.any { it.severity == Severity.STOP && it.title == Txt(R.string.chk_reserve) })
    }

    @Test fun firstSendAndHalfTheBalanceAreCareful() {
        val w = SendChecks.run(draft(known = emptyMap(), usd = 100.0, amount = 0.6))
        assertTrue(w.any { it.severity == Severity.CAREFUL && it.title == Txt(R.string.chk_first) })
        assertTrue(w.any { it.severity == Severity.CAREFUL && it.title == Txt(R.string.chk_half) && it.detail == Txt(R.string.chk_half_do, 66) })
        assertTrue(w.none { it.severity == Severity.STOP })
    }

    @Test fun dailyLimitStops() {
        val w = SendChecks.run(draft(usd = 60.0, limit = 100.0, sentToday = 50.0))
        assertTrue(w.any { it.severity == Severity.STOP && it.title == Txt(R.string.chk_limit) && it.detail == Txt(R.string.chk_limit_do, Fmt.usd(50.0)) })
    }

    @Test fun selfTokenAccountProgramAndClipboardStop() {
        assertTrue(SendChecks.run(draft(to = A)).any { it.severity == Severity.STOP })
        assertTrue(SendChecks.run(draft(kind = RecipientKind.TOKEN_ACCOUNT)).any { it.severity == Severity.STOP })
        assertTrue(SendChecks.run(draft(kind = RecipientKind.PROGRAM)).any { it.severity == Severity.STOP })
        assertTrue(SendChecks.run(draft(clipboardChanged = true)).any { it.severity == Severity.STOP })
    }

    @Test fun poisonedAddressStops() {
        val fake = B.take(4) + A.drop(4).dropLast(4) + B.takeLast(4)
        val w = SendChecks.run(draft(to = fake))
        assertTrue(w.any { it.severity == Severity.STOP && it.title == Txt(R.string.chk_lookalike, "Marc") })
    }

    @Test fun tinySolToANewAddressStops() {
        val w = SendChecks.run(draft(amount = 0.0005, usd = 0.07, kind = RecipientKind.NEW_ADDRESS))
        assertTrue(w.any { it.severity == Severity.STOP && it.title == Txt(R.string.chk_too_small_new) })
    }

    @Test fun suspiciousTokenIsCareful() {
        val verdict = TokenVerdict(TokenTrust.SUSPICIOUS, TokenWhy.LURE)
        val w = SendChecks.run(draft(isSol = false, verdict = verdict, usd = null))
        assertTrue(w.any { it.severity == Severity.CAREFUL && it.title == Txt(R.string.chk_suspicious) && it.detail == verdict.text() })
    }
}

class TokenSafetyTest {
    @Test fun verdicts() {
        assertEquals(TokenTrust.BLOCKED, TokenSafety.verdict("GcWRWosocdUrJQ88RW3wTGC5y5EXqNxFUmCPe1LktprZ", "USDC", "USD Coin", 1.0, 1e6).trust)
        assertEquals(TokenTrust.KNOWN, TokenSafety.verdict(USDC, "USDC", "USD Coin", 1.0, 1e9).trust)
        assertEquals(TokenTrust.SUSPICIOUS, TokenSafety.verdict(B, "USDC", "USD Coin", 1.0, 1e6).trust)
        assertEquals(TokenTrust.SUSPICIOUS, TokenSafety.verdict(B, "GIFT", "Claim at solgift.com", null, null).trust)
        assertEquals(TokenTrust.UNVERIFIED, TokenSafety.verdict(B, "ABC", "Abc", null, null).trust)
        assertEquals(TokenTrust.UNVERIFIED, TokenSafety.verdict(B, "ABC", "Abc", 2.0, 50.0).trust)
        assertEquals(TokenTrust.KNOWN, TokenSafety.verdict(B, "ABC", "Abc", 2.0, 50_000.0).trust)
        assertEquals(TokenTrust.BLOCKED, TokenSafety.verdict(B, "ABC", "Abc", 2.0, 50_000.0, reported = setOf(B)).trust)
    }

    @Test fun qrLinks() {
        assertNull(TokenSafety.siteWarning("https://jup.ag/swap"))
        assertEquals(Txt(R.string.site_no_https), TokenSafety.siteWarning("http://jup.ag"))
        assertNotNull(TokenSafety.siteWarning("https://jup-ag.app/claim"))
        assertNotNull(TokenSafety.siteWarning("https://seeker-airdrop.com"))
        assertNotNull(TokenSafety.siteWarning("https://free-drop.xyz"))
        // Serein's own site is the real one; its name elsewhere is not.
        assertNull(TokenSafety.siteWarning("https://serein.men"))
        assertTrue(TokenSafety.isRealSite("https://serein.men/"))
        assertEquals(Txt(R.string.site_imitates), TokenSafety.siteWarning("https://serein-wallet.app"))
        // Look-alike letters, encoded or not.
        assertEquals(Txt(R.string.site_lookalike), TokenSafety.siteWarning("https://xn--jup-0bd.ag"))
        assertEquals(Txt(R.string.site_lookalike), TokenSafety.siteWarning("https://app.xn--80ak6aa92e.com"))
    }

    @Test fun disguisedSymbols() {
        // "$USDC", "U.S.D.C", wide letters, an invisible space, a Cyrillic "Ѕ": all read as USDC to the eye.
        listOf("\$USDC", "U.S.D.C", "ＵＳＤＣ", "US\u200BDC", "U\u0405DC", "usdc").forEach { sym ->
            val v = TokenSafety.verdict(B, sym, "Coin", 1.0, 1e6)
            assertEquals(sym, TokenTrust.SUSPICIOUS, v.trust)
            assertEquals(sym, TokenWhy.IMPERSONATES, v.why)
        }
        // Latin mixed with Cyrillic, whatever the word.
        assertEquals(TokenWhy.IMPERSONATES, TokenSafety.verdict(B, "B\u041ENK", "Coin", 1.0, 1e6).why)
        // A plain new name, or one wholly in another alphabet, is not an imitation.
        assertEquals(TokenTrust.KNOWN, TokenSafety.verdict(B, "ABC", "Abc", 2.0, 50_000.0).trust)
        assertEquals(TokenTrust.KNOWN, TokenSafety.verdict(B, "\u041F\u0415\u041F\u042D", "Coin", 2.0, 50_000.0).trust)
    }
}

class ActivityTextTest : InFrench() {
    private val symbols = { m: String -> if (m == USDC) "USDC" else if (m == Programs.WSOL_MINT) "SOL" else "???" }
    private val names = { a: String -> if (a == B) "Marc" else Fmt.short(a) }
    private fun tx(pre: List<Long>, post: List<Long>, preT: List<TokenBal> = emptyList(), postT: List<TokenBal> = emptyList(), failed: Boolean = false) =
        ChainTx("sig", 1_700_000_000, failed, listOf(A, B, "11111111111111111111111111111111"), pre, post, 5_000, preT, postT)

    @Test fun sentSolToAContact() {
        val l = ActivityText.describe(tx(listOf(1_000_000_000, 0, 1), listOf(869_995_000, 130_000_000, 1)), A, symbols, names)
        assertEquals(ActivityKind.SENT, l.kind)
        assertEquals(ActivityTitle.SENT_TO, l.titleKey)
        assertEquals(listOf("0,13 SOL", "Marc"), l.titleArgs.map(::plain))
        assertEquals("−0,13 SOL", plain(l.amount))
    }

    @Test fun receivedUsdc() {
        val l = ActivityText.describe(
            tx(listOf(1, 1, 1), listOf(1, 1, 1), listOf(TokenBal(1, USDC, B, 50.0, 6)), listOf(TokenBal(1, USDC, B, 30.0, 6), TokenBal(2, USDC, A, 20.0, 6))),
            A, symbols, names,
        )
        assertEquals(ActivityTitle.RECEIVED_FROM, l.titleKey)
        assertEquals(listOf("20 USDC", "Marc"), l.titleArgs.map(::plain))
        assertTrue(l.positive)
    }

    @Test fun swap() {
        val l = ActivityText.describe(
            tx(listOf(1_000_000_000, 0, 1), listOf(899_995_000, 0, 1), emptyList(), listOf(TokenBal(2, USDC, A, 15.0, 6))),
            A, symbols, names,
        )
        assertEquals(Txt(R.string.act_swap, "SOL", "USDC"), l.title)
        // Both sides, no "+": a swap isn't money coming in.
        assertTrue(l.amount.contains("SOL →") && l.amount.endsWith("USDC") && !l.amount.startsWith("+"))
    }

    @Test fun failed() {
        val l = ActivityText.describe(tx(listOf(1_000_000_000, 0, 1), listOf(999_995_000, 0, 1), failed = true), A, symbols, names)
        assertEquals(ActivityTitle.FAILED, l.titleKey)
        assertTrue(l.failed)
    }
}

class ErrorsTest {
    @Test fun networkDown() {
        assertEquals(Messages.OFFLINE, Messages.of(UnknownHostException("x")))
        assertEquals(Messages.OFFLINE, Messages.of(SocketTimeoutException()))
        assertEquals(Messages.OFFLINE, Messages.of(IOException("reset")))
    }

    @Test fun busyAndDown() {
        assertEquals(Messages.BUSY, Messages.of(HttpStatusException(429)))
        assertEquals(Messages.BUSY, Messages.of(RpcException(429, "Too many")))
        assertEquals(Messages.SERVICE_DOWN, Messages.of(HttpStatusException(503)))
    }

    @Test fun simulationErrors() {
        assertEquals(Messages.EXPIRED, Messages.ofSimulation("\"BlockhashNotFound\"", emptyList()))
        assertEquals(Messages.FEES, Messages.ofSimulation("\"InsufficientFundsForFee\"", emptyList()))
        assertEquals(Messages.INSUFFICIENT, Messages.ofSimulation("{\"InstructionError\":[0,{\"Custom\":1}]}", listOf("Transfer: insufficient lamports 5, need 10")))
        assertEquals(Messages.INSUFFICIENT, Messages.ofSimulation("{\"InstructionError\":[1,{\"Custom\":1}]}", listOf("Program log: Error: insufficient funds")))
        assertEquals(Messages.TOO_SMALL_FOR_NEW, Messages.ofSimulation("{\"InsufficientFundsForRent\":{\"account_index\":1}}", emptyList()))
        assertEquals(Messages.REFUSED, Messages.ofSimulation("{\"InstructionError\":[0,\"InvalidAccountData\"]}", emptyList()))
    }

    @Test fun neverTechnical() {
        val m = Messages.of(IllegalStateException("NullPointer at 0x00ff"))
        // Never the exception's own text: always a written message.
        assertEquals(Messages.UNKNOWN, m)
        assertTrue(m.title.args.isEmpty() && m.action.args.isEmpty())
    }
}

class SimulationTest {
    @Test fun readsTokenAmountAndNetChanges() {
        val data = ByteArray(165).also { d -> val v = 2_500_000L; for (i in 0 until 8) d[64 + i] = (v ushr (8 * i)).toByte() }
        assertEquals(2_500_000L, SimulationReader.tokenUnits(data))
        val w = listOf(WatchedAccount("acc", USDC, 6, 5_000_000))
        val ch = SimulationReader.changes(1_000_000_000, 999_995_000, w, listOf(data))
        assertEquals(-0.000005, ch.first { it.mint == Programs.WSOL_MINT }.amount, 1e-12)
        assertEquals(-2.5, ch.first { it.mint == USDC }.amount, 1e-12)
    }

    @Test fun walletClosedMeansAllSolLeft() {
        // No wallet account after the simulation: emptied to zero and closed.
        val ch = SimulationReader.changes(2_000_000_000, null, emptyList(), emptyList())
        assertEquals(-2.0, ch.first { it.mint == Programs.WSOL_MINT }.amount, 1e-12)
    }

    private fun tokenAccount(owner: String, delegate: String? = null, delegated: Long = 0, close: String? = null): ByteArray {
        val d = ByteArray(165)
        com.solana.publickey.SolanaPublicKey.from(owner).bytes.copyInto(d, 32)
        delegate?.let { d[72] = 1; com.solana.publickey.SolanaPublicKey.from(it).bytes.copyInto(d, 76) }
        for (i in 0 until 8) d[121 + i] = (delegated ushr (8 * i)).toByte()
        close?.let { d[129] = 1; com.solana.publickey.SolanaPublicKey.from(it).bytes.copyInto(d, 133) }
        return d
    }

    @Test fun handingTokensOverIsSeen() {
        val w = listOf(WatchedAccount("acc", USDC, 6, 5_000_000))
        // Unchanged: still the wallet's, nobody else can act on it.
        assertTrue(SimulationReader.handedOver(A, w, listOf(tokenAccount(A))).isEmpty())
        // Closed or never opened.
        assertTrue(SimulationReader.handedOver(A, w, listOf(null)).isEmpty())
        // A new owner, a new permission to spend, a new right to close: all seen.
        assertEquals(listOf(USDC), SimulationReader.handedOver(A, w, listOf(tokenAccount(B))))
        assertEquals(listOf(USDC), SimulationReader.handedOver(A, w, listOf(tokenAccount(A, delegate = B, delegated = 1))))
        assertEquals(listOf(USDC), SimulationReader.handedOver(A, w, listOf(tokenAccount(A, close = B))))
        // A permission that was already there and doesn't grow is not new.
        val given = listOf(WatchedAccount("acc", USDC, 6, 5_000_000, delegate = B, delegatedUnits = java.math.BigInteger.valueOf(100)))
        assertTrue(SimulationReader.handedOver(A, given, listOf(tokenAccount(A, delegate = B, delegated = 100))).isEmpty())
        assertEquals(listOf(USDC), SimulationReader.handedOver(A, given, listOf(tokenAccount(A, delegate = B, delegated = 101))))
    }
}

class DailyTest : InFrench() {
    @Test fun streakGrowsAndRestartsWithoutPunishment() {
        var s = Streak()
        s = s.visit(100); assertEquals(1, s.count)
        s = s.visit(100); assertEquals(1, s.count)
        s = s.visit(101); assertEquals(2, s.count)
        s = s.visit(105); assertEquals(1, s.count)
        assertEquals(Txt(R.string.streak_hello), s.text())
        assertEquals(Txt(R.string.streak_days, 6), Streak(6, 1).text())
    }

    @Test fun goalProgress() {
        assertEquals(0.5f, Goal(1000.0).progress(500.0), 0f)
        assertEquals(1f, Goal(1000.0).progress(5000.0), 0f)
        assertEquals(Txt(R.string.goal_reach, "1\u202F000\u00A0$"), Goal(1000.0).title())
        assertEquals(Txt(R.string.raw_text, "Vacances"), Goal(1000.0, "Vacances").title())
    }

    @Test fun factsChangeEachDay() {
        assertTrue(DailyFacts.index(1, 12) != DailyFacts.index(2, 12))
        assertEquals(0, DailyFacts.index(12, 12))
        assertTrue(DailyFacts.index(-5, 12) in 0 until 12)
    }
}

class TxTest {
    @Test fun base58RoundTrip() {
        val bytes = Base58.decode(A)!!
        assertEquals(32, bytes.size)
        assertEquals(A, Base58.encode(bytes))
        assertEquals("1112", Base58.encode(byteArrayOf(0, 0, 0, 1)))
    }

    @Test fun legacyTransferHeader() {
        val from = com.solana.publickey.SolanaPublicKey.from(A)
        val to = com.solana.publickey.SolanaPublicKey.from(B)
        val tx = LegacyTransaction.compile(from, from, listOf(Instructions.transferSol(from, to, 1_000)))
        assertEquals(1, tx[0].toInt()) // one signature slot
        val msg = messageOf(tx)
        assertEquals(1, msg[0].toInt()) // 1 signer
        assertEquals(0, msg[1].toInt()) // 0 read-only signers
        assertEquals(1, msg[2].toInt()) // 1 read-only non-signer (system program)
        assertEquals(listOf(A, B, "11111111111111111111111111111111"), staticAccountKeys(tx))
        assertEquals(3, accountCount(tx))
    }

    /** A v0 message also counts the accounts it takes from lookup tables: the simulation limit depends on it. */
    @Test fun v0CountsLookupAccounts() {
        val msg = byteArrayOf(0x80.toByte(), 1, 0, 0, 1) + ByteArray(32) + ByteArray(32) + // version, header, 1 key, blockhash
            byteArrayOf(1, 0, 1, 0, 2, 9, 9) + // 1 instruction: program 0, accounts [0], data [9, 9]
            byteArrayOf(1) + ByteArray(32) + byteArrayOf(2, 4, 5, 1, 6) // 1 table: 2 writable, 1 read-only
        val tx = byteArrayOf(1) + ByteArray(64) + msg
        assertEquals(1, staticAccountKeys(tx).size)
        assertEquals(4, accountCount(tx))
    }
}

/** The app uses no-break spaces; the tests read them as plain spaces. */
private fun plain(s: String) = s.replace(' ', ' ').replace(' ', ' ')

class PoolWatchTest {
    private val tail = "5z3EqYQo9HiCEs3R84RCDMu2n7anpDMxRhdK8PSWmrRC"
    private val hour = 3_600_000L
    private val t0 = 1_800_000_000_000L

    private fun run(state: PoolWatchState, usd: Double?, at: Long) =
        PoolWatch.update(state, listOf(tail), if (usd == null) emptyMap() else mapOf(tail to usd), at)

    @Test fun halfTheMoneyGoneWithinADayWarnsOnce() {
        var (s, d) = run(PoolWatchState(), 400_000.0, t0)
        assertTrue(d.isEmpty())
        run(s, 380_000.0, t0 + hour).let { s = it.first; assertTrue(it.second.isEmpty()) }
        run(s, 150_000.0, t0 + 5 * hour).let { (next, drops) ->
            s = next
            assertEquals(listOf(PoolDrop(tail, 400_000.0, 150_000.0)), drops)
        }
        // Still low an hour later: no second warning that day.
        run(s, 140_000.0, t0 + 6 * hour).let { s = it.first; assertTrue(it.second.isEmpty()) }
    }

    @Test fun slowOrSmallChangesStayQuiet() {
        // Half gone, but against a reading more than a day old: forgotten, so no warning.
        val (s, _) = run(PoolWatchState(), 400_000.0, t0)
        assertTrue(run(s, 150_000.0, t0 + 25 * hour).second.isEmpty())
        // A pool that never held $1,000 is too small to tell.
        val (tiny, _) = run(PoolWatchState(), 900.0, t0)
        assertTrue(run(tiny, 100.0, t0 + hour).second.isEmpty())
        // A missed answer is not a drop, and the past readings stay.
        val (kept, drops) = run(s, null, t0 + hour)
        assertTrue(drops.isEmpty())
        assertEquals(1, kept.samples[tail]?.size)
        // A token no longer held is forgotten.
        assertTrue(PoolWatch.update(s, emptyList(), emptyMap(), t0 + hour).first.samples.isEmpty())
    }

    @Test fun watchesOnlyLesserKnownTokensHeld() {
        val demo = app.serein.wallet.demo.Demo.snapshot(t0)
        // SOL, USDC and SKR are well known; SOLDROP is a scam already.
        assertTrue(PoolWatch.watched(demo).isEmpty())
        val withTail = demo.copy(holdings = demo.holdings + app.serein.wallet.data.Holding(
            mint = tail, symbol = "TAIL", name = "Tail", amount = 10.0, units = 10_000_000, decimals = 6, tokenAccount = "acc",
        ))
        assertEquals(listOf(tail), PoolWatch.watched(withTail))
        assertTrue(PoolWatch.watched(null).isEmpty())
    }
}
