package app.serein.wallet.core

import com.solana.publickey.ProgramDerivedAddress
import com.solana.publickey.SolanaPublicKey

/**
 * The name and symbol a token's creator wrote in its Metaplex metadata account, read straight from the chain.
 * Used only for tokens CoinGecko doesn't know, mostly NFTs: "DealSeeker Shop v1.3.3" rather than "FH5j…EEt3".
 */
object TokenMetadata {
    private val PROGRAM = SolanaPublicKey.from("metaqbxxUerdq28cj1RbAWkYQm3ybzjb6a8bt518x1s")

    /** First byte of a metadata account (Metaplex's Key::MetadataV1). */
    private const val METADATA_V1: Byte = 4

    /** Where the metadata of [mint] lives. */
    suspend fun address(mint: String): String {
        val seeds = listOf("metadata".toByteArray(Charsets.UTF_8), PROGRAM.bytes, SolanaPublicKey.from(mint).bytes)
        return SolanaPublicKey(ProgramDerivedAddress.find(seeds, PROGRAM).getOrThrow().bytes).base58()
    }

    /** Name and symbol from the account's bytes, without their padding; null when the bytes aren't token metadata. */
    fun parse(data: ByteArray): Pair<String, String>? {
        if (data.isEmpty() || data[0] != METADATA_V1) return null
        var at = 1 + 32 + 32 // key, update authority, mint
        fun text(max: Int): String? {
            if (at + 4 > data.size) return null
            val n = (data[at].toInt() and 0xFF) or ((data[at + 1].toInt() and 0xFF) shl 8) or
                ((data[at + 2].toInt() and 0xFF) shl 16) or ((data[at + 3].toInt() and 0xFF) shl 24)
            if (n < 0 || n > max || at + 4 + n > data.size) return null
            val s = String(data, at + 4, n, Charsets.UTF_8)
            at += 4 + n
            return s.replace("\u0000", "").trim()
        }
        val name = text(200) ?: return null
        val symbol = text(50) ?: return null
        return name to symbol
    }

    /**
     * What a line shows for the token: the name for an NFT, the symbol for a currency, whichever exists.
     * Null when the creator's words read like a lure ("Claim 500 USDC at …"): then the address stays.
     */
    fun label(name: String, symbol: String, nft: Boolean): String? {
        val n = name.take(32).trim()
        val s = symbol.take(12).trim()
        val shown = if (nft) n.ifEmpty { s } else s.ifEmpty { n }
        return shown.takeIf { it.isNotEmpty() && !TokenSafety.isLure(n) && !TokenSafety.isLure(s) && !Fmt.looksLikeAddress(it) }
    }
}
