package app.serein.wallet.data

import android.content.Context
import androidx.activity.ComponentActivity
import app.serein.wallet.core.Base58
import app.serein.wallet.core.Messages
import app.serein.wallet.core.SignIn
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerConnectPresenter
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.SeekerSignInPayload
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import java.time.Instant

/**
 * The only door to the keys: Seeker Connect, which speaks Mobile Wallet Adapter with Seed Vault Wallet on the
 * Seeker (or any MWA wallet elsewhere). Serein builds a transaction, the wallet shows it and signs it;
 * the keys never come here.
 */
class WalletLink(context: Context, private val store: Store) {
    private val seeker = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity(name = "Serein", uri = SignIn.URI, icon = "icon.png"),
            chain = "solana:mainnet",
        ),
        MwaSeekerLink(context),
        SharedPreferencesAuthorizationCache(context),
        // Serein shows its own messages, in the person's language: no extra dialog on top.
        SeekerConnectPresenter.None,
    )

    /** Picks up the wallet authorization saved by an earlier session, so signing doesn't ask to connect again. */
    suspend fun restore() {
        runCatching { seeker.restore() }
    }

    /**
     * Opens the wallet so the person picks an account and signs in (Sign in with Solana). Serein checks the
     * signature before trusting the address. Returns the address.
     */
    suspend fun connect(host: ComponentActivity, statement: String): String {
        val nonce = SignIn.nonce()
        val result = wallet {
            seeker.signIn(
                host,
                SeekerSignInPayload(
                    domain = SignIn.DOMAIN,
                    statement = statement,
                    uri = SignIn.URI,
                    version = "1",
                    chainId = "mainnet",
                    nonce = nonce,
                    issuedAt = Instant.now().toString(),
                ),
            )
        }
        if (!SignIn.accept(result.address, result.publicKey, result.signedMessage, result.signature, nonce)) {
            runCatching { seeker.disconnect() }
            throw Messages.SIGN_IN_INVALID
        }
        store.walletName = seeker.authorization.value?.accounts?.firstOrNull { it.address == result.address }?.label
        return result.address
    }

    /** Asks the wallet to forget Serein: it will ask again next time. */
    suspend fun disconnect() {
        runCatching { seeker.disconnect() }
        store.authToken = null
    }

    /**
     * Has the wallet sign [build]'s transaction and send it. [build] runs once the wallet is open, so the
     * transaction gets a fresh blockhash right before signing. Returns the transaction signature.
     */
    suspend fun signAndSend(host: ComponentActivity, owner: String, build: suspend () -> ByteArray): String = wallet {
        seeker.transact(host) { auth ->
            if (auth.accounts.none { it.address == owner }) throw Messages.WRONG_ACCOUNT
            val signatures = signAndSendTransactions(listOf(build()), SeekerSignAndSendOptions())
            Base58.encode(signatures.firstOrNull() ?: throw Messages.DECLINED)
        }
    }

    /** Has the wallet sign [transaction] without sending it (for exchanges, sent through the exchange service). */
    suspend fun signOnly(host: ComponentActivity, owner: String, transaction: ByteArray): ByteArray = wallet {
        seeker.transact(host) { auth ->
            if (auth.accounts.none { it.address == owner }) throw Messages.WRONG_ACCOUNT
            signTransactions(listOf(transaction)).firstOrNull() ?: throw Messages.DECLINED
        }
    }

    /** Turns Seeker Connect's errors into Serein's messages; Serein's own errors pass through. */
    private suspend fun <T> wallet(block: suspend () -> T): T = try {
        block()
    } catch (e: SeekerConnectException) {
        throw when (e.code) {
            SeekerConnectException.Code.NO_WALLET_FOUND -> Messages.NO_WALLET
            else -> Messages.DECLINED
        }
    }
}
