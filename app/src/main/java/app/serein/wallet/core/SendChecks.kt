package app.serein.wallet.core

import androidx.annotation.StringRes
import app.serein.wallet.R
import java.net.URLDecoder
import kotlin.random.Random

/** STOP blocks the send; CAREFUL asks the person to confirm they checked. */
enum class Severity { STOP, CAREFUL }

data class Warning(val severity: Severity, val title: Txt, val detail: Txt)

/** An address the person pasted, scanned or picked, once cleaned up. */
data class Recipient(
    val address: String,
    val hadHiddenCharacters: Boolean = false,
    val amountFromLink: Double? = null,
    val labelFromLink: String? = null,
    val tokenFromLink: String? = null,
    /** The Seeker ID name it was found from ("lea.skr"), if any. */
    val skrName: String? = null,
)

object AddressInput {
    /** Zero-width, direction-changing and soft-hyphen characters: invisible, but they change what is pasted. */
    private val INVISIBLE = Regex("[\\u00AD\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u2064\\u2066-\\u2069\\uFEFF]")

    /** Accepts a bare address or a Solana Pay link ("solana:ADDR?amount=1.5&label=Marc"). Null without a valid address. */
    fun parse(raw: String): Recipient? {
        val hidden = INVISIBLE.containsMatchIn(raw)
        var t = INVISIBLE.replace(raw, "").trim()
        var params = emptyMap<String, String>()
        if (t.startsWith("solana:", ignoreCase = true)) {
            t = t.substring(7)
            val q = t.indexOf('?')
            if (q >= 0) {
                params = t.substring(q + 1).split('&').mapNotNull { p ->
                    val kv = p.split('=', limit = 2)
                    if (kv.size == 2) kv[0] to runCatching { URLDecoder.decode(kv[1], "UTF-8") }.getOrDefault("") else null
                }.toMap()
                t = t.substring(0, q)
            }
        }
        t = t.trim()
        if (!isValidAddress(t)) return null
        return Recipient(
            address = t,
            hadHiddenCharacters = hidden,
            amountFromLink = params["amount"]?.toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() },
            labelFromLink = params["label"]?.take(40)?.ifBlank { null },
            tokenFromLink = params["spl-token"]?.takeIf { isValidAddress(it) },
        )
    }
}

object AddressCheck {
    private const val B58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /**
     * Three "ABCD…WXYZ" choices, one of them right. Each decoy keeps one end of the real address, so the
     * person has to compare both the first 4 and the last 4 characters with what the recipient gave them.
     */
    fun choices(address: String, random: Random = Random.Default): List<String> {
        val real = Fmt.short(address)
        val set = linkedSetOf(real)
        var keepStart = random.nextBoolean()
        while (set.size < 3) {
            val fake = String(CharArray(4) { B58[random.nextInt(B58.length)] })
            set += if (keepStart) "${address.take(4)}${Fmt.SHORT_JOIN}$fake" else "$fake${Fmt.SHORT_JOIN}${address.takeLast(4)}"
            keepStart = !keepStart
        }
        return set.toList().shuffled(random)
    }

    /**
     * An address that starts and ends like one the person already uses, without being it: the trap of
     * "address poisoning", where a scammer sends a tiny amount from a lookalike so it shows up in the history.
     * Returns the real address it imitates and its name.
     */
    fun lookalike(address: String, known: Map<String, String>): Pair<String, String>? =
        known.entries.firstOrNull { (k, _) ->
            k != address && k.take(4) == address.take(4) && k.takeLast(4) == address.takeLast(4)
        }?.toPair()
}

/** What the network says the recipient address is. */
enum class RecipientKind { WALLET, NEW_ADDRESS, TOKEN_ACCOUNT, PROGRAM }

/** Everything the send checks look at. Amounts in token units, values in dollars. */
data class SendDraft(
    val owner: String,
    val recipient: Recipient,
    val recipientKind: RecipientKind,
    val symbol: String,
    val isSol: Boolean,
    val amount: Double,
    val amountUsd: Double?,
    val tokenBalance: Double,
    val solBalance: Double,
    val walletTotalUsd: Double,
    /** Contacts and past recipients: address → name ("Marc", or "7xK9…9fQa" when unnamed). */
    val known: Map<String, String>,
    val verdict: TokenVerdict,
    val sentTodayUsd: Double,
    /** Null when the person turned the daily limit off. */
    val dailyLimitUsd: Double?,
    /** The clipboard changed by itself right after the paste. */
    val clipboardChanged: Boolean = false,
)

object SendChecks {
    /** Network fees stay well under this; it also keeps the account open. */
    const val SOL_RESERVE = 0.001
    /** The smallest SOL amount a brand-new address can receive (the account must stay open). */
    const val MIN_SOL_NEW_ADDRESS = 0.00089088

    fun run(d: SendDraft): List<Warning> {
        val out = mutableListOf<Warning>()
        fun stop(t: Txt, x: Txt) = out.add(Warning(Severity.STOP, t, x))
        fun careful(t: Txt, x: Txt) = out.add(Warning(Severity.CAREFUL, t, x))
        fun stop(@StringRes t: Int, @StringRes x: Int) = stop(Txt(t), Txt(x))
        fun careful(@StringRes t: Int, @StringRes x: Int) = careful(Txt(t), Txt(x))
        val to = d.recipient.address

        if (to == d.owner) stop(R.string.chk_self, R.string.chk_self_do)
        when (d.recipientKind) {
            RecipientKind.TOKEN_ACCOUNT -> stop(R.string.chk_token_account, R.string.chk_token_account_do)
            RecipientKind.PROGRAM -> stop(R.string.chk_program, R.string.chk_program_do)
            else -> Unit
        }
        if (d.clipboardChanged) stop(R.string.chk_clipboard, R.string.chk_clipboard_do)
        AddressCheck.lookalike(to, d.known)?.let { (_, name) ->
            stop(Txt(R.string.chk_lookalike, name), Txt(R.string.chk_lookalike_do))
        }
        if (d.recipient.hadHiddenCharacters) careful(R.string.chk_hidden, R.string.chk_hidden_do)

        if (d.amount <= 0) stop(R.string.chk_empty, R.string.chk_empty_do)
        if (d.amount > d.tokenBalance + 1e-12) {
            stop(Txt(R.string.chk_balance), Txt(R.string.chk_balance_do, Fmt.token(d.tokenBalance, d.symbol)))
        } else if (d.isSol && d.amount > d.solBalance - SOL_RESERVE) {
            stop(Txt(R.string.chk_reserve), Txt(R.string.chk_reserve_do, Fmt.token(SOL_RESERVE, "SOL")))
        }
        if (!d.isSol && d.solBalance < 0.00001) stop(R.string.chk_no_fee_sol, R.string.chk_no_fee_sol_do)
        if (d.isSol && d.recipientKind == RecipientKind.NEW_ADDRESS && d.amount < MIN_SOL_NEW_ADDRESS) {
            stop(R.string.chk_too_small_new, R.string.chk_too_small_new_do)
        }

        val limit = d.dailyLimitUsd
        if (limit != null) {
            if (d.amountUsd == null) {
                careful(R.string.chk_limit_unpriced, R.string.chk_limit_unpriced_do)
            } else if (d.sentTodayUsd + d.amountUsd > limit + 1e-9) {
                val left = (limit - d.sentTodayUsd).coerceAtLeast(0.0)
                stop(Txt(R.string.chk_limit), Txt(R.string.chk_limit_do, Fmt.usd(left)))
            }
        }

        if (to !in d.known && d.recipientKind != RecipientKind.TOKEN_ACCOUNT && d.recipientKind != RecipientKind.PROGRAM) {
            careful(R.string.chk_first, R.string.chk_first_do)
        }
        if (d.amountUsd != null && d.walletTotalUsd > 0 && d.amountUsd > d.walletTotalUsd * 0.5) {
            val pct = (d.amountUsd / d.walletTotalUsd * 100).toInt().coerceAtMost(100)
            careful(Txt(R.string.chk_half), Txt(R.string.chk_half_do, pct))
        }
        when (d.verdict.trust) {
            TokenTrust.SUSPICIOUS, TokenTrust.BLOCKED -> careful(Txt(R.string.chk_suspicious), d.verdict.text())
            TokenTrust.UNVERIFIED -> careful(Txt(R.string.chk_unknown_token), d.verdict.text())
            TokenTrust.KNOWN -> Unit
        }
        return out
    }
}
