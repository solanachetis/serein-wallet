package app.serein.wallet.core

import com.solana.publickey.ProgramDerivedAddress
import com.solana.publickey.SolanaPublicKey
import com.solana.transaction.AccountMeta
import com.solana.transaction.TransactionInstruction
import java.io.ByteArrayOutputStream
import java.math.BigInteger

/** Base58, the alphabet Solana uses for addresses and signatures. */
object Base58 {
    private const val ALPHABET = "123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz"
    private val BASE = BigInteger.valueOf(58)

    fun encode(bytes: ByteArray): String {
        var n = BigInteger(1, bytes)
        val sb = StringBuilder()
        while (n.signum() > 0) {
            val (q, r) = n.divideAndRemainder(BASE)
            sb.append(ALPHABET[r.toInt()])
            n = q
        }
        bytes.takeWhile { it.toInt() == 0 }.forEach { _ -> sb.append('1') }
        return sb.reverse().toString()
    }

    /** Null when [text] holds a character outside the alphabet. */
    fun decode(text: String): ByteArray? {
        var n = BigInteger.ZERO
        for (c in text) {
            val i = ALPHABET.indexOf(c)
            if (i < 0) return null
            n = n.multiply(BASE).add(BigInteger.valueOf(i.toLong()))
        }
        val body = n.toByteArray().let { if (it.size > 1 && it[0].toInt() == 0) it.copyOfRange(1, it.size) else it }
        val zeros = text.takeWhile { it == '1' }.length
        val core = if (n.signum() == 0) ByteArray(0) else body
        return ByteArray(zeros) + core
    }
}

/** The programs this wallet builds instructions for. */
object Programs {
    val SYSTEM: SolanaPublicKey = SolanaPublicKey.from("11111111111111111111111111111111")
    val TOKEN: SolanaPublicKey = SolanaPublicKey.from("TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA")
    val TOKEN_2022: SolanaPublicKey = SolanaPublicKey.from("TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb")
    val ASSOCIATED_TOKEN: SolanaPublicKey = SolanaPublicKey.from("ATokenGPvbdGVxr1b2hvZbsiqW5xWH25efTNsLJA8knL")
    const val WSOL_MINT = "So11111111111111111111111111111111111111112"
}

/** A valid Solana address is 32 bytes once decoded. */
fun isValidAddress(text: String): Boolean {
    val t = text.trim()
    if (t.length !in 32..44) return false
    return Base58.decode(t)?.size == 32
}

private fun u64le(v: Long): ByteArray = ByteArray(8) { i -> ((v ushr (8 * i)) and 0xFF).toByte() }
private fun u32le(v: Int): ByteArray = ByteArray(4) { i -> ((v ushr (8 * i)) and 0xFF).toByte() }

/** The few instructions a simple wallet needs, written out byte by byte. */
object Instructions {
    fun transferSol(from: SolanaPublicKey, to: SolanaPublicKey, lamports: Long): TransactionInstruction =
        TransactionInstruction(
            Programs.SYSTEM,
            listOf(AccountMeta(from, true, true), AccountMeta(to, false, true)),
            u32le(2) + u64le(lamports),
        )

    /** Creates the recipient's token account if it does not exist yet; does nothing otherwise. */
    fun createAtaIdempotent(
        payer: SolanaPublicKey, ata: SolanaPublicKey, owner: SolanaPublicKey, mint: SolanaPublicKey, tokenProgram: SolanaPublicKey,
    ): TransactionInstruction = TransactionInstruction(
        Programs.ASSOCIATED_TOKEN,
        listOf(
            AccountMeta(payer, true, true),
            AccountMeta(ata, false, true),
            AccountMeta(owner, false, false),
            AccountMeta(mint, false, false),
            AccountMeta(Programs.SYSTEM, false, false),
            AccountMeta(tokenProgram, false, false),
        ),
        byteArrayOf(1),
    )

    fun transferChecked(
        source: SolanaPublicKey, mint: SolanaPublicKey, destination: SolanaPublicKey, owner: SolanaPublicKey,
        amount: Long, decimals: Int, tokenProgram: SolanaPublicKey,
    ): TransactionInstruction = TransactionInstruction(
        tokenProgram,
        listOf(
            AccountMeta(source, false, true),
            AccountMeta(mint, false, false),
            AccountMeta(destination, false, true),
            AccountMeta(owner, true, false),
        ),
        byteArrayOf(12) + u64le(amount) + byteArrayOf(decimals.toByte()),
    )

    /** Removes the spending permission another app holds on one of the wallet's token accounts. */
    fun revoke(tokenAccount: SolanaPublicKey, owner: SolanaPublicKey, tokenProgram: SolanaPublicKey): TransactionInstruction =
        TransactionInstruction(
            tokenProgram,
            listOf(AccountMeta(tokenAccount, false, true), AccountMeta(owner, true, false)),
            byteArrayOf(5),
        )
}

/** The token account that holds [mint] for [owner], at the address every wallet agrees on. */
suspend fun associatedTokenAddress(owner: SolanaPublicKey, mint: SolanaPublicKey, tokenProgram: SolanaPublicKey): SolanaPublicKey {
    val pda = ProgramDerivedAddress.find(listOf(owner.bytes, tokenProgram.bytes, mint.bytes), Programs.ASSOCIATED_TOKEN).getOrThrow()
    return SolanaPublicKey(pda.bytes)
}

/**
 * Compiles a legacy transaction with empty signature slots, fee payer first. Written by hand: web3-solana 0.3.1
 * `Message.Builder` writes a wrong header when an account is writable in one place and read-only in another.
 */
object LegacyTransaction {
    fun compile(feePayer: SolanaPublicKey, blockhash: SolanaPublicKey, instructions: List<TransactionInstruction>): ByteArray {
        class Meta(val key: SolanaPublicKey, var signer: Boolean, var writable: Boolean)
        val metas = LinkedHashMap<String, Meta>()
        fun add(key: SolanaPublicKey, signer: Boolean, writable: Boolean) {
            val m = metas.getOrPut(key.base58()) { Meta(key, false, false) }
            m.signer = m.signer || signer
            m.writable = m.writable || writable
        }
        add(feePayer, signer = true, writable = true)
        instructions.forEach { ix ->
            ix.accounts.forEach { add(it.publicKey, it.isSigner, it.isWritable) }
            add(ix.programId, signer = false, writable = false)
        }
        val all = metas.values.toList()
        val ordered = listOf(all.first()) + all.drop(1).sortedBy {
            when {
                it.signer && it.writable -> 0
                it.signer -> 1
                it.writable -> 2
                else -> 3
            }
        }
        val index = ordered.withIndex().associate { (i, m) -> m.key.base58() to i }

        val out = ByteArrayOutputStream()
        val signers = ordered.count { it.signer }
        writeShortVec(out, signers)
        repeat(signers) { out.write(ByteArray(64)) }
        out.write(signers)
        out.write(ordered.count { it.signer && !it.writable })
        out.write(ordered.count { !it.signer && !it.writable })
        writeShortVec(out, ordered.size)
        ordered.forEach { out.write(it.key.bytes) }
        out.write(blockhash.bytes)
        writeShortVec(out, instructions.size)
        for (ix in instructions) {
            out.write(index.getValue(ix.programId.base58()))
            writeShortVec(out, ix.accounts.size)
            ix.accounts.forEach { out.write(index.getValue(it.publicKey.base58())) }
            writeShortVec(out, ix.data.size)
            out.write(ix.data)
        }
        return out.toByteArray()
    }
}

private fun writeShortVec(out: ByteArrayOutputStream, n: Int) {
    var rest = n
    while (true) {
        val b = rest and 0x7F
        rest = rest ushr 7
        if (rest == 0) { out.write(b); return }
        out.write(b or 0x80)
    }
}

/** Reads a compact-u16 at [offset]; returns the value and how many bytes it used. */
fun readShortVec(bytes: ByteArray, offset: Int): Pair<Int, Int> {
    var value = 0
    var size = 0
    while (true) {
        val b = bytes[offset + size].toInt() and 0xFF
        value = value or ((b and 0x7F) shl (7 * size))
        size++
        if (b and 0x80 == 0) return value to size
    }
}

/** The message part of a serialized transaction (legacy or v0): what the network charges fees on. */
fun messageOf(transaction: ByteArray): ByteArray {
    val (count, used) = readShortVec(transaction, 0)
    return transaction.copyOfRange(used + 64 * count, transaction.size)
}

/** The account keys a transaction's message lists directly (lookup tables not included). */
fun staticAccountKeys(transaction: ByteArray): List<String> {
    val msg = messageOf(transaction)
    var p = if (msg[0].toInt() and 0x80 != 0) 1 else 0 // v0 messages start with a version byte
    p += 3 // header
    val (n, used) = readShortVec(msg, p)
    p += used
    return (0 until n).map { i -> Base58.encode(msg.copyOfRange(p + 32 * i, p + 32 * (i + 1))) }
}

/**
 * How many accounts the transaction touches: its own list plus those taken from lookup tables (v0).
 * A simulation can report on at most this many accounts.
 */
fun accountCount(transaction: ByteArray): Int {
    val msg = messageOf(transaction)
    val v0 = msg[0].toInt() and 0x80 != 0
    var p = (if (v0) 1 else 0) + 3
    val (n, used) = readShortVec(msg, p)
    p += used + 32 * n + 32 // keys, then the recent blockhash
    if (!v0) return n
    fun skipVec(): Int { val (len, u) = readShortVec(msg, p); p += u + len; return len }
    val (instructions, iu) = readShortVec(msg, p)
    p += iu
    repeat(instructions) { p += 1; skipVec(); skipVec() } // program index, accounts, data
    val (tables, tu) = readShortVec(msg, p)
    p += tu
    var loaded = 0
    repeat(tables) { p += 32; loaded += skipVec(); loaded += skipVec() } // table address, writable, readonly
    return n + loaded
}
