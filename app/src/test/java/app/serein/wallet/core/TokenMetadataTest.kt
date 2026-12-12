package app.serein.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Test

class TokenMetadataTest {
    /** A metadata account as Metaplex lays it out: key, update authority, mint, then name and symbol padded with zeros. */
    private fun account(name: String, symbol: String, key: Byte = 4): ByteArray {
        fun field(s: String, size: Int): ByteArray {
            val b = s.toByteArray(Charsets.UTF_8).copyOf(size)
            return byteArrayOf(size.toByte(), 0, 0, 0) + b
        }
        return byteArrayOf(key) + ByteArray(64) + field(name, 32) + field(symbol, 10) + ByteArray(20)
    }

    /** Checked against the chain: this NFT's metadata account, derived by Metaplex's rule. */
    @Test fun findsTheMetadataAccount() = runBlocking {
        assertEquals("2kR1zGpowSG2pUyTyeX6XNvS3Fs374XM37RiGiHwWcNa", TokenMetadata.address("FH5jvGCCHn4MmEFVjhdvrTXGXi3vKSKWArPeKkMEEt3"))
    }

    @Test fun readsNameAndSymbolWithoutPadding() {
        assertEquals("DealSeeker Shop v1.3.3" to "", TokenMetadata.parse(account("DealSeeker Shop v1.3.3", "")))
        assertEquals("Bonk" to "Bonk", TokenMetadata.parse(account("Bonk", "Bonk")))
    }

    @Test fun refusesWhatIsNotMetadata() {
        assertNull(TokenMetadata.parse(account("Bonk", "Bonk", key = 1)))
        assertNull(TokenMetadata.parse(ByteArray(10)))
        assertNull(TokenMetadata.parse(byteArrayOf(4) + ByteArray(64) + byteArrayOf(-1, -1, -1, 127)))
    }

    @Test fun nftsShowTheirNameCurrenciesTheirSymbol() {
        assertEquals("DealSeeker Shop v1.3.3", TokenMetadata.label("DealSeeker Shop v1.3.3", "", nft = true))
        assertEquals("Mad Lad #42", TokenMetadata.label("Mad Lad #42", "MAD", nft = true))
        assertEquals("BONK", TokenMetadata.label("Bonk", "BONK", nft = false))
        assertEquals("Bonk", TokenMetadata.label("Bonk", "", nft = false))
    }

    @Test fun luresAndAddressesKeepTheAddress() {
        assertNull(TokenMetadata.label("Claim 500 USDC at solgift.io", "GIFT", nft = true))
        assertNull(TokenMetadata.label("Free NFT", "visit-site.com", nft = true))
        assertNull(TokenMetadata.label("6V8Wd6jVJgAuQMBHNBcYznCiP12kwTJhbJmPbh3d", "", nft = true))
        assertNull(TokenMetadata.label("", "", nft = true))
    }
}
