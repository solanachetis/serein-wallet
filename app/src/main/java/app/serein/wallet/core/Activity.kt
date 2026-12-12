package app.serein.wallet.core

import androidx.annotation.StringRes
import app.serein.wallet.R
import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
data class TokenBal(val accountIndex: Int, val mint: String, val owner: String?, val uiAmount: Double?, val decimals: Int?)

/** The few fields of a transaction the activity list reads. */
@Serializable
data class ChainTx(
    val signature: String,
    val blockTime: Long?,
    val failed: Boolean,
    val accountKeys: List<String>,
    val preBalances: List<Long>,
    val postBalances: List<Long>,
    val fee: Long,
    val preTokenBalances: List<TokenBal>,
    val postTokenBalances: List<TokenBal>,
)

@Serializable
enum class ActivityKind { SWAP, BUY, SELL, RECEIVED, SENT, STAKE, OTHER }

/** What a line says. Saved with the activity list, so it is a stable code plus its values, not a sentence. */
@Serializable
enum class ActivityTitle(@StringRes val text: Int) {
    STAKE_OUT(R.string.act_stake_out), STAKE_IN(R.string.act_stake_in), STAKE_END(R.string.act_stake_end),
    BUY(R.string.act_buy), SELL(R.string.act_sell), SWAP(R.string.act_swap),
    RECEIVED_FROM(R.string.act_received_from), RECEIVED(R.string.act_received),
    SENT_TO(R.string.act_sent_to), SENT(R.string.act_sent),
    FAILED(R.string.act_failed), APP(R.string.act_app),
}

/** Older lines added under the ones already listed, without listing a transaction twice. */
fun mergeOlder(shown: List<ActivityLine>, older: List<ActivityLine>): List<ActivityLine> {
    val seen = shown.mapTo(HashSet()) { it.signature }
    return shown + older.filter { seen.add(it.signature) }
}

/** One line of the activity list, already written for people. */
@Serializable
data class ActivityLine(
    val signature: String,
    val kind: ActivityKind,
    val titleKey: ActivityTitle = ActivityTitle.APP,
    /** The values the title needs: an amount like "0,13 SOL", a name, a token symbol. */
    val titleArgs: List<String> = emptyList(),
    /** "+0,5 SOL", "−25 USDC", "" when only the fee moved. */
    val amount: String,
    /** The main asset that moved and how much, to show a dollar value next to it. */
    val mint: String?,
    val quantity: Double,
    val positive: Boolean,
    val failed: Boolean,
    val blockTime: Long?,
    /** The other side, when there is one person on the other side. */
    val counterparty: String?,
    val feeLamports: Long,
) {
    val title: Txt get() = Txt(titleKey.text, *titleArgs.toTypedArray())
}

/**
 * Turns a transaction into one plain line: "Sent 0.13 SOL to Marc", "Received 20 USDC from 7xK9…9fQa",
 * "Swap SOL → USDC". Works only from balance changes, so it never needs to know which app was used.
 */
object ActivityText {
    private const val LAMPORTS = 1_000_000_000.0
    private const val DUST = 1e-9
    private const val STAKE_PROGRAM = "Stake11111111111111111111111111111111111111"

    private fun tokenDeltas(tx: ChainTx, owner: String): MutableMap<String, Double> {
        val out = LinkedHashMap<String, Double>()
        tx.postTokenBalances.filter { it.owner == owner }.forEach { out[it.mint] = (out[it.mint] ?: 0.0) + (it.uiAmount ?: 0.0) }
        tx.preTokenBalances.filter { it.owner == owner }.forEach { out[it.mint] = (out[it.mint] ?: 0.0) - (it.uiAmount ?: 0.0) }
        return out
    }

    /** The biggest opposite move of the same asset by someone else: the other side. */
    private fun counterparty(tx: ChainTx, owner: String, mint: String, ownerGot: Boolean): String? {
        var best: Pair<String, Double>? = null
        if (mint == Programs.WSOL_MINT) {
            tx.accountKeys.forEachIndexed { i, k ->
                if (k == owner) return@forEachIndexed
                val d = ((tx.postBalances.getOrElse(i) { 0 }) - (tx.preBalances.getOrElse(i) { 0 })) / LAMPORTS
                val moved = if (ownerGot) -d else d
                if (moved > DUST && (best == null || moved > best!!.second)) best = k to moved
            }
        } else {
            val others = LinkedHashMap<String, Double>()
            tx.postTokenBalances.filter { it.mint == mint && it.owner != null && it.owner != owner }
                .forEach { others[it.owner!!] = (others[it.owner] ?: 0.0) + (it.uiAmount ?: 0.0) }
            tx.preTokenBalances.filter { it.mint == mint && it.owner != null && it.owner != owner }
                .forEach { others[it.owner!!] = (others[it.owner] ?: 0.0) - (it.uiAmount ?: 0.0) }
            for ((who, d) in others) {
                val moved = if (ownerGot) -d else d
                if (moved > DUST && (best == null || moved > best!!.second)) best = who to moved
            }
        }
        return best?.first
    }

    /** A 0-decimal token moved by exactly one: an NFT or a collectible. */
    private fun isSingleNft(tx: ChainTx, mint: String, d: Double): Boolean {
        if (mint == Programs.WSOL_MINT || abs(abs(d) - 1) > DUST) return false
        return (tx.postTokenBalances + tx.preTokenBalances).firstOrNull { it.mint == mint }?.decimals == 0
    }

    fun describe(tx: ChainTx, owner: String, symbolOf: (String) -> String, nameOf: (String) -> String): ActivityLine {
        fun line(kind: ActivityKind, title: ActivityTitle, args: List<String>, amount: String, mint: String?, qty: Double, positive: Boolean, who: String? = null) =
            ActivityLine(tx.signature, kind, title, args, amount, mint, qty, positive, tx.failed, tx.blockTime, who, tx.fee)

        val idx = tx.accountKeys.indexOf(owner)
        val deltas = tokenDeltas(tx, owner)
        if (idx >= 0) {
            // The network fee is not a transfer: add it back when this wallet paid it.
            val feeBack = if (idx == 0) tx.fee else 0
            val sol = (tx.postBalances.getOrElse(idx) { 0 } - tx.preBalances.getOrElse(idx) { 0 } + feeBack) / LAMPORTS
            // Wrapped SOL and SOL are the same thing for the person.
            deltas[Programs.WSOL_MINT] = (deltas[Programs.WSOL_MINT] ?: 0.0) + sol
        }
        // Small SOL moves that open or close token accounts are not what the person did.
        val tokenMoved = deltas.any { (m, d) -> m != Programs.WSOL_MINT && abs(d) > DUST }
        val moves = deltas.filter { (m, d) -> abs(d) > if (m == Programs.WSOL_MINT && tokenMoved) 0.0025 else DUST }
        val ins = moves.filter { it.value > 0 }.entries.sortedByDescending { it.value }
        val outs = moves.filter { it.value < 0 }.entries.sortedBy { it.value }
        fun qty(v: Double, mint: String) = "${Fmt.amount(abs(v))} ${symbolOf(mint)}"

        if (!tx.failed && STAKE_PROGRAM in tx.accountKeys) {
            outs.firstOrNull { it.key == Programs.WSOL_MINT }?.let {
                return line(ActivityKind.STAKE, ActivityTitle.STAKE_OUT, emptyList(), "−${qty(it.value, it.key)}", it.key, abs(it.value), false)
            }
            ins.firstOrNull { it.key == Programs.WSOL_MINT }?.let {
                return line(ActivityKind.STAKE, ActivityTitle.STAKE_IN, emptyList(), "+${qty(it.value, it.key)}", it.key, it.value, true)
            }
            return line(ActivityKind.STAKE, ActivityTitle.STAKE_END, emptyList(), "", null, 0.0, false)
        }

        if (!tx.failed && ins.isNotEmpty() && outs.isNotEmpty()) {
            val i = ins.first()
            val o = outs.first()
            if (isSingleNft(tx, i.key, i.value) && !isSingleNft(tx, o.key, o.value)) {
                return line(ActivityKind.BUY, ActivityTitle.BUY, listOf(symbolOf(i.key)), "−${qty(o.value, o.key)}", o.key, abs(o.value), false)
            }
            if (isSingleNft(tx, o.key, o.value) && !isSingleNft(tx, i.key, i.value)) {
                return line(ActivityKind.SELL, ActivityTitle.SELL, listOf(symbolOf(o.key)), "+${qty(i.value, i.key)}", i.key, i.value, true)
            }
            // A swap is neither money in nor money out: "2.1 SOL → 130 USDC", shown without + or green.
            return line(ActivityKind.SWAP, ActivityTitle.SWAP, listOf(symbolOf(o.key), symbolOf(i.key)), "${qty(o.value, o.key)} → ${qty(i.value, i.key)}", i.key, i.value, true)
        }
        if (!tx.failed && ins.isNotEmpty()) {
            val i = ins.first()
            val from = counterparty(tx, owner, i.key, true)
            val (title, args) = if (from != null) ActivityTitle.RECEIVED_FROM to listOf(qty(i.value, i.key), nameOf(from))
            else ActivityTitle.RECEIVED to listOf(qty(i.value, i.key))
            return line(ActivityKind.RECEIVED, title, args, "+${qty(i.value, i.key)}", i.key, i.value, true, from)
        }
        if (!tx.failed && outs.isNotEmpty()) {
            val o = outs.first()
            val to = counterparty(tx, owner, o.key, false)
            val (title, args) = if (to != null) ActivityTitle.SENT_TO to listOf(qty(o.value, o.key), nameOf(to))
            else ActivityTitle.SENT to listOf(qty(o.value, o.key))
            return line(ActivityKind.SENT, title, args, "−${qty(o.value, o.key)}", o.key, abs(o.value), false, to)
        }
        return line(ActivityKind.OTHER, if (tx.failed) ActivityTitle.FAILED else ActivityTitle.APP, emptyList(), "", null, 0.0, false)
    }
}
