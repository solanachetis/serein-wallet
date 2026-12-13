package app.serein.wallet.core

import app.serein.wallet.R
import kotlinx.serialization.Serializable

/** How far the wallet trusts a token. */
@Serializable
enum class TokenTrust { KNOWN, UNVERIFIED, SUSPICIOUS, BLOCKED }

/** Why a token isn't fully trusted. Saved with the wallet snapshot, so it is a stable code, not a sentence. */
@Serializable
enum class TokenWhy { SCAM, REPORTED, IMPERSONATES, LURE, NO_PRICE, LOW_LIQUIDITY, NOT_LISTED, LOW_VOLUME, CONCENTRATED, HONEYPOT }

@Serializable
data class TokenVerdict(val trust: TokenTrust, val why: TokenWhy? = null, val symbol: String? = null) {
    /** The reason in the person's language; a generic one when there is no specific reason. */
    fun text(): Txt = when (why) {
        TokenWhy.SCAM -> Txt(R.string.safe_scam)
        TokenWhy.REPORTED -> Txt(R.string.safe_reported)
        TokenWhy.IMPERSONATES -> Txt(R.string.safe_impersonates, symbol.orEmpty())
        TokenWhy.LURE -> Txt(R.string.safe_lure)
        TokenWhy.NO_PRICE -> Txt(R.string.safe_no_price)
        TokenWhy.LOW_LIQUIDITY -> Txt(R.string.safe_low_liquidity)
        TokenWhy.NOT_LISTED -> Txt(R.string.safe_not_listed)
        TokenWhy.LOW_VOLUME -> Txt(R.string.safe_low_volume)
        TokenWhy.CONCENTRATED -> Txt(R.string.safe_concentrated)
        TokenWhy.HONEYPOT -> Txt(R.string.safe_honeypot)
        null -> Txt(if (trust == TokenTrust.UNVERIFIED) R.string.safe_no_price else R.string.safe_generic_scam)
    }
}

/** One wallet among a token's largest holders: its share in percent, and CoinGecko's label if it has one. */
@Serializable
data class TopHolder(val pct: Double? = null, val label: String? = null)

/**
 * What the market says about a token, from CoinGecko's onchain data (GeckoTerminal): trust score, liquidity,
 * trading, holders and who controls the supply. [listed] false means no pool CoinGecko indexes trades it.
 */
@Serializable
data class MarketCheck(
    val mint: String,
    val listed: Boolean,
    val symbol: String? = null,
    val name: String? = null,
    val priceUsd: Double? = null,
    val liquidityUsd: Double? = null,
    val volume24hUsd: Double? = null,
    val fdvUsd: Double? = null,
    val gtScore: Double? = null,
    val verified: Boolean = false,
    val holders: Long? = null,
    val top10Pct: Double? = null,
    val topHolders: List<TopHolder> = emptyList(),
    val mintAuthority: Boolean? = null,
    val freezeAuthority: Boolean? = null,
    val honeypot: Boolean? = null,
    /** When its first pool opened (epoch ms); only known when CoinGecko lists all its pools. */
    val firstTradedAt: Long? = null,
    /** Buys, sells and wallets trading over the last 24 h, across its pools. */
    val buys24h: Long? = null,
    val sells24h: Long? = null,
    val traders24h: Long? = null,
    val checkedAt: Long = 0,
)

/**
 * Spots fake and worthless tokens before they reach the total or a send screen.
 * A short list of well-known tokens, a block list of known scams, and a few plain rules.
 */
object TokenSafety {
    /** Well-known tokens, by their one real address. */
    val KNOWN: Map<String, String> = mapOf(
        Programs.WSOL_MINT to "SOL",
        "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v" to "USDC",
        "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB" to "USDT",
        "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3" to "SKR",
        "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN" to "JUP",
        "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" to "BONK",
        "jtojtomepa8beP8AuQc6eXt5FriJwfFMwQx2v2f9mCL" to "JTO",
        "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3" to "PYTH",
        "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm" to "WIF",
        "mSoLzYCxHdYgdzU16g5QSh3i5K3z3KZK7ytfqcJm7So" to "mSOL",
        "J1toso1uCk3RLmjorhTtrVwY9HJ7X8V9yYac6Y7kGCPn" to "JitoSOL",
    )

    /** Known scam tokens. Kept small on purpose; the rules below catch most new ones. */
    val BLOCKED: Set<String> = setOf(
        // A fake "USDC" sent to many Seeker wallets.
        "GcWRWosocdUrJQ88RW3wTGC5y5EXqNxFUmCPe1LktprZ",
    )

    /** Letters of other alphabets that look like Latin capitals: "UЅDC" with a Cyrillic Ѕ. */
    private val LOOKALIKES = mapOf(
        'А' to 'A', 'В' to 'B', 'С' to 'C', 'Е' to 'E', 'Н' to 'H', 'І' to 'I', 'Ј' to 'J', 'К' to 'K', 'М' to 'M',
        'О' to 'O', 'Р' to 'P', 'Ѕ' to 'S', 'Т' to 'T', 'Х' to 'X', 'У' to 'Y', 'Ү' to 'Y', 'Ԁ' to 'D', 'Ԛ' to 'Q', 'Ԝ' to 'W',
        'Α' to 'A', 'Β' to 'B', 'Ε' to 'E', 'Ζ' to 'Z', 'Η' to 'H', 'Ι' to 'I', 'Κ' to 'K', 'Μ' to 'M', 'Ν' to 'N',
        'Ο' to 'O', 'Ρ' to 'P', 'Τ' to 'T', 'Υ' to 'Y', 'Χ' to 'X',
    )

    /**
     * A symbol as it reads to the eye: wide letters made plain, look-alike letters of other alphabets made Latin,
     * and nothing but letters and digits left ("$USDC", "U.S.D.C", "USDC" with an invisible space: all "USDC").
     */
    internal fun plainSymbol(symbol: String): String =
        java.text.Normalizer.normalize(symbol, java.text.Normalizer.Form.NFKC).uppercase(java.util.Locale.ROOT)
            .map { LOOKALIKES[it] ?: it }.filter { it.isLetterOrDigit() }.joinToString("")

    /**
     * Names only the real token may use, written plain (see [plainSymbol]). Declared after the
     * look-alike letters: an object's fields are set up from top to bottom.
     */
    private val RESERVED = (KNOWN.values + listOf("WSOL", "SOLANA", "USD", "USDC.E", "PYUSD", "SEEKER")).map { plainSymbol(it) }.toSet()

    /** Latin letters mixed with Cyrillic or Greek ones in one symbol: no real token does that. */
    private fun mixesAlphabets(symbol: String): Boolean {
        val scripts = symbol.filter { it.isLetter() }.map { Character.UnicodeScript.of(it.code) }.toSet()
        return Character.UnicodeScript.LATIN in scripts &&
            (Character.UnicodeScript.CYRILLIC in scripts || Character.UnicodeScript.GREEK in scripts)
    }

    /** Words scam tokens use to lure people to a website. */
    private val LURES = Regex("(airdrop|claim|reward|bonus|visit|voucher|gift|\\.com|\\.io|\\.xyz|\\.app|https?:|www\\.|t\\.me)", RegexOption.IGNORE_CASE)

    /** True when [text] uses the words scam tokens lure people with. */
    fun isLure(text: String): Boolean = LURES.containsMatchIn(text)

    fun verdict(
        mint: String,
        symbol: String?,
        name: String?,
        priceUsd: Double?,
        liquidityUsd: Double?,
        reported: Set<String> = emptySet(),
    ): TokenVerdict {
        if (mint in BLOCKED) return TokenVerdict(TokenTrust.BLOCKED, TokenWhy.SCAM)
        if (mint in reported) return TokenVerdict(TokenTrust.BLOCKED, TokenWhy.REPORTED)
        if (mint in KNOWN) return TokenVerdict(TokenTrust.KNOWN)
        val sym = plainSymbol(symbol.orEmpty())
        if (sym.isNotEmpty() && (sym in RESERVED || mixesAlphabets(symbol.orEmpty()))) {
            return TokenVerdict(TokenTrust.SUSPICIOUS, TokenWhy.IMPERSONATES, sym)
        }
        if (LURES.containsMatchIn(symbol.orEmpty()) || LURES.containsMatchIn(name.orEmpty())) {
            return TokenVerdict(TokenTrust.SUSPICIOUS, TokenWhy.LURE)
        }
        if (priceUsd == null) return TokenVerdict(TokenTrust.UNVERIFIED, TokenWhy.NO_PRICE)
        if (liquidityUsd != null && liquidityUsd < 1_000) {
            return TokenVerdict(TokenTrust.UNVERIFIED, TokenWhy.LOW_LIQUIDITY)
        }
        return TokenVerdict(TokenTrust.KNOWN)
    }

    /** Below this much money in its pools, a token's price means little and selling it may be impossible. */
    const val MIN_LIQUIDITY_USD = 1_000.0
    /** Below this, the market is small: a modest sale moves the price. */
    const val SMALL_LIQUIDITY_USD = 25_000.0
    /** Under this much traded in 24 h, almost nobody trades the token. */
    const val MIN_VOLUME_USD = 100.0
    /** One wallet (not a known pool or exchange) holding this share can crash the price alone. */
    const val ONE_HOLDER_PCT = 50.0
    const val TOP10_PCT = 80.0
    const val LOW_SCORE = 30.0
    /** A token trading for less than this is brand new: many scam tokens live only a few hours. */
    const val NEW_TOKEN_MS = 24 * 60 * 60 * 1000L
    /** Fewer wallets than this trading a token with real volume: a handful of wallets may be making the volume. */
    const val FEW_TRADERS = 10L
    /** This many buys and not one sale in 24 h: selling it back may be blocked. */
    const val NO_SELL_BUYS = 10L
    /** A market check older than this is read again. */
    const val CHECK_MAX_AGE_MS = 6 * 60 * 60 * 1000L

    /** The largest share held by one wallet that CoinGecko doesn't label as a pool, exchange or burn address. */
    fun biggestUnlabeled(c: MarketCheck): Double? = c.topHolders.filter { it.label == null }.mapNotNull { it.pct }.maxOrNull()

    /**
     * What the market check means for the person, worst first. Well-known tokens (USDC, SKR…) keep only the
     * honeypot alarm: their issuers hold mint and freeze rights by design.
     */
    fun marketWarnings(c: MarketCheck, wellKnown: Boolean): List<Warning> {
        val out = mutableListOf<Warning>()
        if (c.honeypot == true) out += Warning(Severity.STOP, Txt(R.string.mc_honeypot), Txt(R.string.mc_honeypot_why))
        if (wellKnown) return out
        if (!c.listed) return out + Warning(Severity.CAREFUL, Txt(R.string.mc_not_listed), Txt(R.string.mc_not_listed_why))
        val liq = c.liquidityUsd
        when {
            liq == null || liq < MIN_LIQUIDITY_USD -> out += Warning(Severity.STOP, Txt(R.string.mc_no_liquidity), Txt(R.string.mc_no_liquidity_why, Fmt.usdShort(liq ?: 0.0)))
            liq < SMALL_LIQUIDITY_USD -> out += Warning(Severity.CAREFUL, Txt(R.string.mc_small_liquidity), Txt(R.string.mc_small_liquidity_why, Fmt.usdShort(liq)))
        }
        val vol = c.volume24hUsd
        if (vol != null && vol < MIN_VOLUME_USD) out += Warning(Severity.CAREFUL, Txt(R.string.mc_no_volume), Txt(R.string.mc_no_volume_why, Fmt.usd(vol)))
        val one = biggestUnlabeled(c)
        val top10 = c.top10Pct
        when {
            one != null && one >= ONE_HOLDER_PCT -> out += Warning(Severity.CAREFUL, Txt(R.string.mc_one_holder, Fmt.share(one)), Txt(R.string.mc_one_holder_why))
            top10 != null && top10 >= TOP10_PCT -> out += Warning(Severity.CAREFUL, Txt(R.string.mc_top10, Fmt.share(top10)), Txt(R.string.mc_top10_why))
        }
        if (c.freezeAuthority == true) out += Warning(Severity.CAREFUL, Txt(R.string.mc_freeze), Txt(R.string.mc_freeze_why))
        if (c.mintAuthority == true) out += Warning(Severity.CAREFUL, Txt(R.string.mc_mint), Txt(R.string.mc_mint_why))
        val score = c.gtScore
        if (score != null && score < LOW_SCORE) out += Warning(Severity.CAREFUL, Txt(R.string.mc_low_score, score.toInt()), Txt(R.string.mc_low_score_why))
        val first = c.firstTradedAt
        val now = if (c.checkedAt > 0) c.checkedAt else System.currentTimeMillis()
        if (first != null && now - first in 0 until NEW_TOKEN_MS) {
            val minutes = (now - first) / 60_000
            val age = if (minutes < 60) "${minutes.coerceAtLeast(1)}\u00A0min" else "${minutes / 60}\u00A0h"
            out += Warning(Severity.CAREFUL, Txt(R.string.mc_new_token), Txt(R.string.mc_new_token_why, age))
        }
        val traders = c.traders24h
        if (traders != null && traders < FEW_TRADERS && vol != null && vol >= MIN_VOLUME_USD) {
            out += Warning(Severity.CAREFUL, Txt(R.string.mc_few_traders), Txt(R.string.mc_few_traders_why, traders))
        }
        val buys = c.buys24h
        if (buys != null && buys >= NO_SELL_BUYS && c.sells24h == 0L) {
            out += Warning(Severity.CAREFUL, Txt(R.string.mc_no_sells), Txt(R.string.mc_no_sells_why, buys))
        }
        return out.sortedBy { it.severity.ordinal }
    }

    /**
     * Lowers a token's trust when the market check shows its price can't be relied on, so it leaves the total.
     * Never raises it: a scam stays a scam whatever its market looks like.
     */
    fun withMarket(v: TokenVerdict, c: MarketCheck?, wellKnown: Boolean): TokenVerdict {
        if (c == null || wellKnown || v.trust != TokenTrust.KNOWN) return v
        val one = biggestUnlabeled(c)
        return when {
            c.honeypot == true -> TokenVerdict(TokenTrust.SUSPICIOUS, TokenWhy.HONEYPOT)
            !c.listed -> TokenVerdict(TokenTrust.UNVERIFIED, TokenWhy.NOT_LISTED)
            (c.liquidityUsd ?: 0.0) < MIN_LIQUIDITY_USD -> TokenVerdict(TokenTrust.UNVERIFIED, TokenWhy.LOW_LIQUIDITY)
            c.volume24hUsd != null && c.volume24hUsd < MIN_VOLUME_USD -> TokenVerdict(TokenTrust.UNVERIFIED, TokenWhy.LOW_VOLUME)
            one != null && one >= ONE_HOLDER_PCT -> TokenVerdict(TokenTrust.UNVERIFIED, TokenWhy.CONCENTRATED)
            else -> v
        }
    }

    /** Sites people mean to visit, and the lookalikes scammers register. */
    private val REAL_SITES = listOf("serein.men", "solanamobile.com", "solana.com", "jup.ag", "phantom.com", "phantom.app", "solflare.com", "coingecko.com", "solscan.io", "magiceden.io", "tensor.trade")
    val BLOCKED_SITES: Set<String> = setOf("solana-mobile.app", "seeker-airdrop.com", "jup-ag.app", "phantom-wallet.app")

    /** The official site of a well-known Solana name, over https: "jup.ag", "app.phantom.com". */
    fun isRealSite(url: String): Boolean {
        if (!url.trim().startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { java.net.URI(url.trim()).host?.lowercase()?.removePrefix("www.") }.getOrNull() ?: return false
        return REAL_SITES.any { host == it || host.endsWith(".$it") }
    }

    /** For a link found in a QR code: null if the site looks fine, a warning otherwise. */
    fun siteWarning(url: String): Txt? {
        val host = runCatching { java.net.URI(url.trim()).host?.lowercase()?.removePrefix("www.") }.getOrNull()
            ?: return Txt(R.string.site_unreadable)
        if (!url.trim().startsWith("https://", ignoreCase = true)) return Txt(R.string.site_no_https)
        if (host in BLOCKED_SITES) return Txt(R.string.site_blocked)
        // Letters of other alphabets, written as-is or encoded ("xn--"): a look-alike of another address.
        if (host.any { it.code > 127 } || host.split('.').any { it.startsWith("xn--") }) return Txt(R.string.site_lookalike)
        if (REAL_SITES.any { host == it || host.endsWith(".$it") }) return null
        // Same brand word on another domain: "jup-ag.app", "solanamobile-claim.com".
        val brands = listOf("serein", "solana", "seeker", "jup", "phantom", "solflare", "coingecko", "solscan", "magiceden", "tensor")
        if (brands.any { host.contains(it) }) return Txt(R.string.site_imitates)
        if (Regex("airdrop|claim|reward|bonus|gift|free|drop").containsMatchIn(host)) return Txt(R.string.site_gifts)
        return null
    }
}
