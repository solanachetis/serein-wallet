package app.serein.wallet.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature

private fun hex(s: String): ByteArray = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

/** A real Ed25519 key from the JDK, to check Serein's verifier against an independent signer. */
private class JdkKey {
    private val pair: KeyPair = KeyPairGenerator.getInstance("Ed25519").generateKeyPair()
    /** The raw 32-byte public key is the end of its X.509 encoding. */
    val publicKey: ByteArray = pair.public.encoded.takeLast(32).toByteArray()
    val address: String = Base58.encode(publicKey)

    fun sign(message: ByteArray): ByteArray =
        Signature.getInstance("Ed25519").run { initSign(pair.private); update(message); sign() }
}

class Ed25519Test {
    @Test fun rfc8032FirstVector() {
        val pk = hex("d75a980182b10ab7d54bfed3c964073a0ee172f3daa62325af021a68f707511a")
        val sig = hex(
            "e5564300c360ac729086e2cc806e828a84877f1eb8e5d974d873e065224901555fb8821590a33bacc61e39701cf9b46bd25bf5f0595bbe24655141438e7a100b",
        )
        assertTrue(Ed25519.verify(pk, ByteArray(0), sig))
        assertFalse(Ed25519.verify(pk, byteArrayOf(1), sig))
    }

    @Test fun agreesWithTheJdkSigner() {
        repeat(5) { i ->
            val key = JdkKey()
            val message = "message $i ".repeat(i * 7).encodeToByteArray()
            val sig = key.sign(message)
            assertTrue(Ed25519.verify(key.publicKey, message, sig))
            assertFalse(Ed25519.verify(key.publicKey, message + 0, sig))
            assertFalse(Ed25519.verify(JdkKey().publicKey, message, sig))
            val bent = sig.copyOf().also { it[10] = (it[10] + 1).toByte() }
            assertFalse(Ed25519.verify(key.publicKey, message, bent))
        }
    }

    @Test fun refusesBadSizes() {
        assertFalse(Ed25519.verify(ByteArray(31), ByteArray(0), ByteArray(64)))
        assertFalse(Ed25519.verify(ByteArray(32), ByteArray(0), ByteArray(63)))
    }
}

class SignInTest {
    private fun siws(address: String, nonce: String, domain: String = SignIn.DOMAIN) =
        """
        $domain wants you to sign in with your Solana account:
        $address

        Sign in to Serein.

        URI: ${SignIn.URI}
        Version: 1
        Chain ID: mainnet
        Nonce: $nonce
        Issued At: 2026-12-09T14:00:00Z
        """.trimIndent().encodeToByteArray()

    @Test fun acceptsTheWalletsSignature() {
        val key = JdkKey()
        val nonce = SignIn.nonce()
        val message = siws(key.address, nonce)
        assertTrue(SignIn.accept(key.address, key.publicKey, message, key.sign(message), nonce))
    }

    @Test fun refusesAnythingElse() {
        val key = JdkKey()
        val nonce = SignIn.nonce()
        val message = siws(key.address, nonce)
        val sig = key.sign(message)
        // Replayed from another sign-in.
        assertFalse(SignIn.accept(key.address, key.publicKey, message, sig, SignIn.nonce()))
        // Signed for another site.
        val other = siws(key.address, nonce, domain = "evil.example")
        assertFalse(SignIn.accept(key.address, key.publicKey, other, key.sign(other), nonce))
        // Address that isn't the signer's.
        val stranger = JdkKey()
        assertFalse(SignIn.accept(stranger.address, key.publicKey, message, sig, nonce))
        // Signature by someone else.
        assertFalse(SignIn.accept(key.address, key.publicKey, message, stranger.sign(message), nonce))
    }

    @Test fun noncesAreFreshAndLongEnough() {
        val seen = (1..200).map { SignIn.nonce() }
        assertTrue(seen.all { it.length == 16 && it.all(Char::isLetterOrDigit) })
        assertTrue(seen.toSet().size == seen.size)
    }
}
