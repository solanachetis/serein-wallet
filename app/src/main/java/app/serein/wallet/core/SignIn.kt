package app.serein.wallet.core

import java.security.SecureRandom

/**
 * Sign in with Solana (SIWS): when Serein links a wallet, the wallet signs a short message that names
 * Serein and a fresh random code. Serein checks the signature here, on the phone, before trusting the address.
 * The message moves no funds and costs nothing.
 */
object SignIn {
    const val DOMAIN = "serein-wallet.pages.dev"
    const val URI = "https://serein-wallet.pages.dev"

    /** A fresh code for one sign-in, so an old signature can't be replayed. */
    fun nonce(random: SecureRandom = SecureRandom()): String {
        val alphabet = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (1..16).map { alphabet[random.nextInt(alphabet.length)] }.joinToString("")
    }

    /** True when [signature] is [publicKey]'s Ed25519 signature of [message]. */
    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean =
        runCatching { Ed25519.verify(publicKey, message, signature) }.getOrDefault(false)

    /**
     * Checks what the wallet sent back: the signature is valid for [address], and the signed text is the one
     * Serein asked for (its domain and this sign-in's [nonce]). Anything else is refused.
     */
    fun accept(address: String, publicKey: ByteArray, signedMessage: ByteArray, signature: ByteArray, nonce: String): Boolean {
        if (Base58.encode(publicKey) != address) return false
        val text = signedMessage.decodeToString()
        if (!text.startsWith("$DOMAIN wants you to sign in")) return false
        if (!text.contains(address) || !text.contains("Nonce: $nonce")) return false
        return verify(publicKey, signedMessage, signature)
    }
}
