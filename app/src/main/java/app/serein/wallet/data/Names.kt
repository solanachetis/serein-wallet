package app.serein.wallet.data

import app.serein.wallet.core.Base58
import com.solana.publickey.ProgramDerivedAddress
import com.solana.publickey.SolanaPublicKey
import java.security.MessageDigest
import java.util.Locale

/**
 * Seeker ID names ("lea.skr"), read straight from the chain: the AllDomains name service, the same records
 * every Seeker wallet reads. No extra server: the app derives the name's account and reads it through the relay.
 */
object SkrNames {
    private val ANS = SolanaPublicKey.from("ALTNSZ46uaAUU7XUV6awvdorLGqAsPwa9shm7h4uP2FK")
    private val TLD_HOUSE_PROGRAM = SolanaPublicKey.from("TLDHkysf5pCnKsVA4gXpNvmy7psXLPEu4LAdDJthT9S")
    private val NAME_HOUSE_PROGRAM = SolanaPublicKey.from("NH3uX6FtVE2fNREAioP7hm5RaozotZxeL6khU1EHx51")
    private const val TLD = ".skr"
    private val ZERO = ByteArray(32)
    // Plain letters, digits, "_" and "-" only: a letter of another alphabet could imitate someone else's name.
    private val NAME = Regex("^[a-z0-9_-]{1,63}\\.skr$")

    /** "Lea.SKR " → "lea"; null when the text is not a .skr name. */
    fun label(raw: String): String? {
        val t = raw.trim().lowercase(Locale.ROOT)
        return if (NAME.matches(t)) t.removeSuffix(TLD) else null
    }

    private fun hashed(name: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(("ALT Name Service$name").toByteArray(Charsets.UTF_8))

    private suspend fun pda(seeds: List<ByteArray>, program: SolanaPublicKey): SolanaPublicKey =
        SolanaPublicKey(ProgramDerivedAddress.find(seeds, program).getOrThrow().bytes)

    private suspend fun nameAccount(name: String, parent: SolanaPublicKey?): SolanaPublicKey =
        pda(listOf(hashed(name), ZERO, parent?.bytes ?: ZERO), ANS)

    /** The account that holds the record of "[label].skr". */
    suspend fun domainAccount(label: String): SolanaPublicKey = nameAccount(label, nameAccount(TLD, nameAccount("ANS", null)))

    /** When a name has been turned into an NFT, its record points here instead of to a person. */
    suspend fun nftRecord(domain: SolanaPublicKey): SolanaPublicKey {
        val tldHouse = pda(listOf("tld_house".toByteArray(), TLD.toByteArray()), TLD_HOUSE_PROGRAM)
        val nameHouse = pda(listOf("name_house".toByteArray(), tldHouse.bytes), NAME_HOUSE_PROGRAM)
        return pda(listOf("nft_record".toByteArray(), nameHouse.bytes, domain.bytes), NAME_HOUSE_PROGRAM)
    }

    private fun u64(b: ByteArray, at: Int): Long = (0 until 8).fold(0L) { acc, i -> acc or ((b[at + i].toLong() and 0xFF) shl (8 * i)) }

    /**
     * The wallet address behind "[label].skr", or null when no one holds that name (or it has expired).
     * [read] returns an account's raw data (null if it doesn't exist); [largestHolder] the token account that
     * holds an NFT. Both call the network, so call this off the main thread.
     */
    suspend fun resolve(
        label: String,
        read: (String) -> ByteArray?,
        largestHolder: (String) -> String?,
        now: Long = System.currentTimeMillis(),
    ): String? {
        val domain = domainAccount(label)
        // Record: 8-byte tag, parent (32), owner (32), class (32), expiry in seconds (u64), …
        val record = read(domain.base58()) ?: return null
        if (record.size < 112) return null
        val expires = u64(record, 104)
        if (expires != 0L && expires * 1000 < now) return null
        val owner = record.copyOfRange(40, 72)
        if (owner.all { it.toInt() == 0 }) return null
        if (!owner.contentEquals(nftRecord(domain).bytes)) return Base58.encode(owner)
        // A name held as an NFT belongs to whoever holds the NFT. NFT record: tag (8), state (1), bump (1),
        // name account (32), owner (32), NFT mint (32), …; state 1 means active.
        val nft = read(Base58.encode(owner)) ?: return null
        if (nft.size < 106 || nft[8].toInt() != 1) return null
        val holder = largestHolder(Base58.encode(nft.copyOfRange(74, 106))) ?: return null
        // Token account: mint (32), then owner (32).
        val account = read(holder) ?: return null
        if (account.size < 64) return null
        return Base58.encode(account.copyOfRange(32, 64))
    }
}
