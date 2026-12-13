package app.serein.wallet.core

import app.serein.wallet.R
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/**
 * Numbers in the person's language. French: "1 234,56 $", "0,13 SOL", "+1,5 %", with no-break spaces (narrow
 * between thousands, normal before the unit) so a line never ends with "1" and starts with "000" or a lone "$".
 * English: "$1,234.56", "0.13 SOL", "+1.5%".
 */
object Fmt {
    /** Set by tests. The app is in English only, so it formats in English whatever the phone's language. */
    var locale: Locale? = null
    private val french: Boolean get() = locale?.language == "fr"

    private const val NNBSP = ' '
    private const val NBSP = ' '

    private fun symbols() = if (french) {
        DecimalFormatSymbols(Locale.FRANCE).apply { groupingSeparator = NNBSP; decimalSeparator = ',' }
    } else {
        DecimalFormatSymbols(Locale.US).apply { groupingSeparator = ','; decimalSeparator = '.' }
    }

    private fun pattern(decimals: Int, minDecimals: Int = 0) =
        DecimalFormat("#,##0" + if (decimals > 0) "." + "0".repeat(minDecimals) + "#".repeat(decimals - minDecimals) else "", symbols())
            .apply { roundingMode = RoundingMode.HALF_UP }

    private fun dollars(body: String, negative: Boolean): String {
        val sign = if (negative) "−" else ""
        return if (french) "$sign$body$NBSP$" else "$sign$$body"
    }

    /** Dollars: 2 decimals from 1 $, more for tiny values so they never show as "0,00 $". */
    fun usd(v: Double): String {
        val a = abs(v)
        val body = when {
            a == 0.0 -> "0"
            a >= 0.01 -> pattern(2, 2).format(a)
            a >= 0.0001 -> pattern(4).format(a)
            else -> return if (french) "< 0,0001$NBSP$" else "< $0.0001"
        }
        return dollars(body, v < 0)
    }

    /**
     * One token's price: like [usd] from 1 $, with 4 significant digits below, so a token worth a cent reads
     * "$0.01108", not "$0.01", and its chart's low and high differ.
     */
    fun price(v: Double): String {
        val a = abs(v)
        if (a >= 1 || a == 0.0) return usd(v)
        val decimals = (3 - kotlin.math.floor(kotlin.math.log10(a)).toInt()).coerceIn(2, 12)
        return dollars(pattern(decimals, 2).format(a), v < 0)
    }

    /** Large dollar figures in short: "$487K", "$1.2M" / "487 k$", "1,2 M$". */
    fun usdShort(v: Double): String {
        val a = abs(v)
        val (n, unit) = when {
            a >= 1e9 -> a / 1e9 to (if (french) "${NBSP}Md" else "B")
            a >= 1e6 -> a / 1e6 to (if (french) "${NBSP}M" else "M")
            a >= 1e3 -> a / 1e3 to (if (french) "${NBSP}k" else "K")
            else -> return usdWhole(Math.round(v).toDouble())
        }
        val body = pattern(if (n < 10) 1 else 0).format(n) + unit
        return if (french) "${if (v < 0) "−" else ""}$body$" else "${if (v < 0) "−" else ""}$$body"
    }

    /** A share of a whole: "48.7%" / "48,7 %". */
    fun share(v: Double): String = pattern(1).format(v) + if (french) "$NBSP%" else "%"

    /** A count: "46,233" / "46 233". */
    fun count(v: Long): String = pattern(0).format(v)

    /** "+12,30 $" / "−4,10 $". */
    fun usdSigned(v: Double): String = (if (v >= 0) "+" else "−") + usd(abs(v))

    /** A token quantity: up to 4 significant decimals below 1, 2 decimals above 1 000. */
    fun amount(v: Double): String {
        val a = abs(v)
        val s = when {
            a == 0.0 -> "0"
            a >= 1000 -> pattern(2).format(a)
            a >= 1 -> pattern(4).format(a)
            else -> {
                val bd = BigDecimal(a).round(java.math.MathContext(4, RoundingMode.HALF_UP))
                pattern(9).format(bd)
            }
        }
        return (if (v < 0) "−" else "") + s
    }

    fun token(v: Double, symbol: String): String = "${amount(v)}$NBSP$symbol"

    /** A round dollar amount without decimals when they are zero: "1 000 $", but "12,50 $". */
    fun usdWhole(v: Double): String = usd(v).replace(",00$NBSP$", "$NBSP$").let { if (french) it else it.removeSuffix(".00") }

    /** A number to put back in a text field: no grouping at all, "1000,5" in French, "1000.5" in English. */
    fun plain(v: Double): String = amount(v).filterNot { it == ' ' || it == NBSP || it == NNBSP || (!french && it == ',') }

    /** A plain "1234.5" (BigDecimal.toPlainString) with the person's decimal mark: "1234,5" in French. */
    fun localDecimal(plain: String): String = if (french) plain.replace('.', ',') else plain

    /** "+1,5 %" / "+1.5%". */
    fun pct(v: Double): String = (if (isFlat(v)) "" else if (v > 0) "+" else "−") + pattern(1, 1).format(abs(v)) + if (french) "$NBSP%" else "%"

    /** A change too small to show with one decimal: "0,0 %", not "−0,0 %". */
    fun isFlat(pct: Double): Boolean = abs(pct) < 0.05

    /** "7xK9…9fQa": first 4 and last 4 characters, the part people compare. */
    fun short(address: String): String = if (address.length <= 10) address else "${address.take(4)}$SHORT_JOIN${address.takeLast(4)}"

    /** "…" held to both halves by invisible word joiners: "8gnz…6CpW" never breaks across two lines. */
    const val SHORT_JOIN = "\u2060…\u2060"

    /** True for a long run of address characters with no space: a token "name" that is really an address. */
    fun looksLikeAddress(text: String): Boolean = text.length >= 32 && text.all { it in BASE58 }

    private const val BASE58 = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"

    /** The address in groups of 4, easier to read aloud and compare. */
    fun grouped(address: String): String = address.chunked(4).joinToString(" ")

    /**
     * Parses what a person types: "0,5", "0.5", "1 000,25", "1,000.25". Null if it is not a positive number.
     * With both separators, the last one is the decimal point. Commas alone: thousands separators in English
     * when every group after them has 3 digits ("1,000"), a decimal point otherwise ("0,5").
     */
    fun parseAmount(text: String): Double? {
        var t = text.trim().filterNot { it == ' ' || it == NBSP || it == NNBSP }
        t = when {
            t.contains(',') && t.contains('.') ->
                if (t.lastIndexOf(',') > t.lastIndexOf('.')) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            t.contains(',') -> {
                val parts = t.split(',')
                when {
                    // One comma is a decimal mark, whatever the language: "0,005" is 0.005, never 5. A phone's
                    // number pad often only has a comma, and a typed amount may err small, never 1,000 times too big.
                    parts.size == 2 -> t.replace(',', '.')
                    // Thousands only when unmistakable: "1,000,000".
                    parts[0].length in 1..3 && !parts[0].startsWith("0") && parts.drop(1).all { it.length == 3 } -> t.replace(",", "")
                    else -> return null
                }
            }
            else -> t
        }
        if (t.isEmpty() || t.count { it == '.' } > 1 || !t.all { it.isDigit() || it == '.' }) return null
        return t.toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
    }

    /** "3 min ago", "2 h ago", "just now". */
    fun ago(millis: Long, now: Long = System.currentTimeMillis()): Txt {
        val s = (now - millis) / 1000
        return when {
            s < 60 -> Txt(R.string.ago_now)
            s < 3600 -> Txt(R.string.ago_min, s / 60)
            s < 86_400 -> Txt(R.string.ago_hours, s / 3600)
            else -> Txt(R.string.ago_days, s / 86_400)
        }
    }
}

/** Converts a token amount to its smallest unit (lamports for SOL), without floating-point drift. */
/**
 * [amount] in the token's smallest units. An amount too big to be written on 64 bits is more than any balance:
 * it is refused as such, never cut down silently into another number.
 */
fun toBaseUnits(amount: Double, decimals: Int): Long = try {
    BigDecimal(amount.toString()).movePointRight(decimals).setScale(0, RoundingMode.DOWN).longValueExact()
} catch (_: ArithmeticException) {
    throw Messages.INSUFFICIENT
}

fun fromBaseUnits(units: Long, decimals: Int): Double = BigDecimal(units).movePointLeft(decimals).toDouble()
