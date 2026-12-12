package app.serein.wallet.core

import kotlin.math.abs

/** One account of the wallet as it stands now, before the transaction. */
data class WatchedAccount(val address: String, val mint: String, val decimals: Int, val units: Long)

/** What a transaction would really change in the wallet, read from a simulation. */
data class Change(val mint: String, val amount: Double)

object SimulationReader {
    /** The token amount stored in a token account (Token and Token-2022): 8 bytes at offset 64. */
    fun tokenUnits(data: ByteArray?): Long? {
        if (data == null || data.size < 72) return null
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (data[64 + i].toLong() and 0xFF)
        return v
    }

    /**
     * Net changes: SOL (fee included) and each token, negative when it leaves the wallet.
     * [postLamports] is the wallet's SOL after the simulation; [postData] the token accounts' data after it,
     * in the order of [watched]; null data means the account is closed or was never opened.
     */
    fun changes(preLamports: Long, postLamports: Long?, watched: List<WatchedAccount>, postData: List<ByteArray?>): List<Change> {
        val out = LinkedHashMap<String, Double>()
        if (postLamports != null) {
            val d = (postLamports - preLamports) / 1e9
            if (abs(d) > 0) out[Programs.WSOL_MINT] = d
        }
        watched.forEachIndexed { i, w ->
            val after = tokenUnits(postData.getOrNull(i)) ?: 0L
            val d = fromBaseUnits(after - w.units, w.decimals)
            if (abs(d) > 0) out[w.mint] = (out[w.mint] ?: 0.0) + d
        }
        return out.map { Change(it.key, it.value) }
    }
}
