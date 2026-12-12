package app.serein.wallet.core

import app.serein.wallet.data.Snapshot
import kotlinx.serialization.Serializable

/** The money in a token's pools at one moment, as CoinGecko read it. */
@Serializable
data class PoolSample(val at: Long, val usd: Double)

/** What the watch remembers between two checks: recent readings per token, and when each last warned. */
@Serializable
data class PoolWatchState(
    val samples: Map<String, List<PoolSample>> = emptyMap(),
    val warnedAt: Map<String, Long> = emptyMap(),
)

/** A token whose pools lost at least half their money within a day. */
data class PoolDrop(val mint: String, val fromUsd: Double, val toUsd: Double)

/**
 * Watches the money behind the lesser-known tokens the wallet holds. When most of it leaves a token's pools
 * in a short time, its creators are often taking the money out: holders can't sell at any fair price after that.
 * One calm warning per token and per day, never more.
 */
object PoolWatch {
    /** Readings older than this are forgotten: the watch compares within one day. */
    const val WINDOW_MS = 24 * 60 * 60 * 1000L
    /** Warn when at least this share of the money is gone. */
    const val DROP = 0.5
    /** A pool that never held this much was already too small to tell a drop from noise. */
    const val MIN_USD = 1_000.0
    /** At most one warning per token in this time. */
    const val QUIET_MS = 24 * 60 * 60 * 1000L
    private const val MAX_SAMPLES = 48

    /** The tokens worth watching: held, not SOL, not one of the well-known tokens, not already flagged as a scam. */
    fun watched(snapshot: Snapshot?): List<String> = snapshot?.holdings.orEmpty()
        .filter { h ->
            h.amount > 0 && !h.isSol && h.mint !in TokenSafety.KNOWN &&
                h.verdict.trust != TokenTrust.BLOCKED && h.verdict.trust != TokenTrust.SUSPICIOUS
        }
        .map { it.mint }
        .distinct()

    /**
     * Adds the new [readings] (money in pools, by mint) for the [watched] tokens, forgets everything else, and
     * returns the tokens whose money fell by half or more against their highest reading of the last day.
     * A token with no reading this time keeps its past readings: a missed answer is not a drop.
     */
    fun update(state: PoolWatchState, watched: Collection<String>, readings: Map<String, Double>, now: Long): Pair<PoolWatchState, List<PoolDrop>> {
        val keep = watched.toSet()
        val samples = mutableMapOf<String, List<PoolSample>>()
        val warnedAt = state.warnedAt.filterKeys { it in keep }.filterValues { now - it < QUIET_MS }.toMutableMap()
        val drops = mutableListOf<PoolDrop>()
        for (mint in keep) {
            val past = state.samples[mint].orEmpty().filter { now - it.at in 0 until WINDOW_MS }
            val usd = readings[mint]
            if (usd == null || !usd.isFinite() || usd < 0) {
                if (past.isNotEmpty()) samples[mint] = past
                continue
            }
            val peak = past.maxOfOrNull { it.usd }
            if (peak != null && peak >= MIN_USD && usd <= peak * (1 - DROP) && mint !in warnedAt) {
                drops += PoolDrop(mint, peak, usd)
                warnedAt[mint] = now
            }
            samples[mint] = (past + PoolSample(now, usd)).takeLast(MAX_SAMPLES)
        }
        return PoolWatchState(samples, warnedAt) to drops
    }
}
