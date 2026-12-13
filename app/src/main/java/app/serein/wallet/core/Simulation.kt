package app.serein.wallet.core

import com.solana.publickey.SolanaPublicKey
import java.math.BigInteger
import kotlin.math.abs

/** One account of the wallet as it stands now, before the transaction: its balance and who else may act on it. */
data class WatchedAccount(
    val address: String,
    val mint: String,
    val decimals: Int,
    val units: Long,
    val delegate: String? = null,
    val delegatedUnits: BigInteger = BigInteger.ZERO,
    val closeAuthority: String? = null,
)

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
        // No wallet account after the simulation means it was emptied and closed: all its SOL left.
        val sol = ((postLamports ?: 0L) - preLamports) / 1e9
        if (abs(sol) > 0) out[Programs.WSOL_MINT] = sol
        watched.forEachIndexed { i, w ->
            val after = tokenUnits(postData.getOrNull(i)) ?: 0L
            val d = fromBaseUnits(after - w.units, w.decimals)
            if (abs(d) > 0) out[w.mint] = (out[w.mint] ?: 0.0) + d
        }
        return out.map { Change(it.key, it.value) }
    }

    /**
     * The tokens whose account the transaction would hand to someone else, while no balance moves: a new owner,
     * a new or larger permission to spend (delegate), or a new right to close it. Layout of a token account
     * (Token and Token-2022): owner at 32, delegate at 72, delegated amount at 121, close authority at 129.
     */
    fun handedOver(owner: String, watched: List<WatchedAccount>, postData: List<ByteArray?>): List<String> =
        watched.mapIndexedNotNull { i, w ->
            // Closed, or never opened: nobody holds it.
            val data = postData.getOrNull(i)?.takeIf { it.size >= 165 } ?: return@mapIndexedNotNull null
            val newOwner = SolanaPublicKey(data.copyOfRange(32, 64)).base58()
            val delegate = optionKey(data, 72)
            val delegated = BigInteger(java.lang.Long.toUnsignedString(u64(data, 121)))
            val close = optionKey(data, 129)
            val risky = newOwner != owner ||
                (delegate != null && (delegate != w.delegate || delegated > w.delegatedUnits)) ||
                (close != null && close != owner && close != w.closeAuthority)
            if (risky) w.mint else null
        }.distinct()

    /** A COption<Pubkey>: a 4-byte tag (1 when set) then the 32-byte key. */
    private fun optionKey(data: ByteArray, at: Int): String? {
        if (data[at].toInt() != 1 || data[at + 1].toInt() != 0 || data[at + 2].toInt() != 0 || data[at + 3].toInt() != 0) return null
        return SolanaPublicKey(data.copyOfRange(at + 4, at + 36)).base58()
    }

    private fun u64(data: ByteArray, at: Int): Long {
        var v = 0L
        for (i in 7 downTo 0) v = (v shl 8) or (data[at + i].toLong() and 0xFF)
        return v
    }
}
