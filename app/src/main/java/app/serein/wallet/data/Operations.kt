package app.serein.wallet.data

import app.serein.wallet.core.Change
import app.serein.wallet.core.Instructions
import app.serein.wallet.core.LegacyTransaction
import app.serein.wallet.core.Messages
import app.serein.wallet.core.Programs
import app.serein.wallet.core.SimulationReader
import app.serein.wallet.core.UserMessage
import app.serein.wallet.core.WatchedAccount
import app.serein.wallet.core.associatedTokenAddress
import app.serein.wallet.core.messageOf
import app.serein.wallet.core.accountCount
import app.serein.wallet.core.staticAccountKeys
import com.solana.publickey.SolanaPublicKey
import com.solana.transaction.TransactionInstruction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Base64
import kotlin.math.abs

/** What a transaction would really do to the wallet, checked by running it on the network without sending it. */
data class Preview(
    val changes: List<Change>,
    val feeLamports: Long,
    /** Set when the network would refuse it: nothing must be signed. */
    val refusal: UserMessage?,
) {
    fun out(mint: String): Double = -(changes.firstOrNull { it.mint == mint }?.amount ?: 0.0).coerceAtMost(0.0)
    fun into(mint: String): Double = (changes.firstOrNull { it.mint == mint }?.amount ?: 0.0).coerceAtLeast(0.0)
}

/**
 * Builds, checks and follows the wallet's transactions. Every signature still goes through [WalletLink].
 * The suspend functions do their network work off the main thread, so any screen can call them directly.
 */
class Operations(private val rpc: Rpc) {

    suspend fun sendInstructions(owner: String, holding: Holding, to: String, units: Long): List<TransactionInstruction> = withContext(Dispatchers.IO) {
        val from = SolanaPublicKey.from(owner)
        val dest = SolanaPublicKey.from(to)
        if (holding.isSol) return@withContext listOf(Instructions.transferSol(from, dest, units))
        val program = SolanaPublicKey.from(holding.tokenProgram ?: Programs.TOKEN.base58())
        val mint = SolanaPublicKey.from(holding.mint)
        val ata = associatedTokenAddress(dest, mint, program)
        listOf(
            // Opens the recipient's account for this token if needed; does nothing if it exists.
            Instructions.createAtaIdempotent(from, ata, dest, mint, program),
            Instructions.transferChecked(SolanaPublicKey.from(holding.tokenAccount!!), mint, ata, from, units, holding.decimals, program),
        )
    }

    fun compile(owner: String, instructions: List<TransactionInstruction>): ByteArray =
        LegacyTransaction.compile(SolanaPublicKey.from(owner), SolanaPublicKey.from(rpc.latestBlockhash()), instructions)

    /**
     * Runs [transaction] on the network without sending it and reads, from fresh balances, what would leave
     * and arrive in the wallet. [extraMints] are tokens the wallet does not hold yet but could receive.
     */
    suspend fun preview(owner: String, transaction: ByteArray, extraMints: List<Pair<String, String>> = emptyList()): Preview = withContext(Dispatchers.IO) {
        val (lamports, accounts) = rpc.balanceAndTokens(owner)
        val watched = accounts.map { WatchedAccount(it.address, it.mint, it.decimals, it.units, it.delegate, it.delegatedUnits, it.closeAuthority) }.toMutableList()
        for ((mint, program) in extraMints) {
            if (accounts.any { it.mint == mint }) continue
            val ata = associatedTokenAddress(SolanaPublicKey.from(owner), SolanaPublicKey.from(mint), SolanaPublicKey.from(program)).base58()
            watched += WatchedAccount(ata, mint, decimalsHint(mint), 0)
        }
        // The network reports on at most as many accounts as the transaction touches. Accounts it lists
        // directly come first, then new accounts it may open, then the rest (reachable through lookup tables).
        val keys = staticAccountKeys(transaction).toSet()
        val held = accounts.size
        val ordered = watched.filter { it.address in keys } +
            watched.drop(held).filter { it.address !in keys } +
            watched.take(held).filter { it.address !in keys }
        val limited = ordered.take((accountCount(transaction) - 1).coerceIn(0, 40))
        val sim = rpc.simulate(transaction, listOf(owner) + limited.map { it.address })
        val fee = runCatching { rpc.feeForMessage(messageOf(transaction)) }.getOrNull() ?: 5_000L
        if (sim.err != null) return@withContext Preview(emptyList(), fee, Messages.ofSimulation(sim.err, sim.logs))
        // Without a report on every account, nothing can be checked: nothing is signed.
        if (!sim.complete) return@withContext Preview(emptyList(), fee, Messages.UNCHECKED)
        val changes = SimulationReader.changes(lamports, sim.lamports.firstOrNull(), limited, sim.data.drop(1))
        // A transaction that gives someone else a hold on a token account is refused, even if no balance moves.
        if (SimulationReader.handedOver(owner, limited, sim.data.drop(1)).isNotEmpty()) return@withContext Preview(changes, fee, Messages.HANDS_OVER)
        Preview(changes, fee, null)
    }

    /** Waits until the network confirms [signature]. False if it is still not there after ~40 s. */
    suspend fun waitConfirmed(signature: String): Boolean = withContext(Dispatchers.IO) {
        repeat(40) {
            val s = runCatching { rpc.status(signature) }.getOrNull()
            if (s == "failed") throw Messages.REFUSED
            if (s == "confirmed" || s == "finalized") return@withContext true
            delay(1_000)
        }
        false
    }

    companion object {
        /** Decimals for tokens the wallet does not hold yet; only used to read a simulation. */
        fun decimalsHint(mint: String): Int = when (mint) {
            "EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v", "Es9vMFrzaCERmJfrF4H2FYD4KCoNkY11McCe8BenwNYB",
            "JUPyiwrYJFskUPiHa7hkeR8VUtAeFoSYbKedZNsDvCN", "EKpQGSJtjMFqKZ9KQanSqYXRcF8fBopzLHYxdM65zcjm",
            "SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3", "HZ1JovNiVvGrGNiiYvEozEVgZ58xaU3RKwX8eACQBCt3",
            -> 6
            "DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263" -> 5
            else -> 9
        }

        fun base64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        fun fromBase64(text: String): ByteArray = Base64.getDecoder().decode(text)

        /**
         * True when the simulation shows more leaving than the person asked for: another token, or more SOL than
         * the amount, the fee and the opening of the recipient's account.
         */
        fun leavesMoreThanAsked(p: Preview, mint: String, amount: Double, isSol: Boolean): Boolean {
            val solAllowance = (if (isSol) amount else 0.0) + p.feeLamports / 1e9 + 0.0025
            if (p.out(Programs.WSOL_MINT) > solAllowance + 1e-9) return true
            if (!isSol && p.out(mint) > amount + 1e-9) return true
            return p.changes.any { it.amount < 0 && it.mint != mint && it.mint != Programs.WSOL_MINT && abs(it.amount) > 0 }
        }
    }
}
