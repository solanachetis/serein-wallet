package app.serein.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityPagingTest {
    private fun line(signature: String, time: Long) = ActivityLine(
        signature = signature, kind = ActivityKind.RECEIVED, amount = "+1 SOL", mint = null, quantity = 1.0,
        positive = true, failed = false, blockTime = time, counterparty = null, feeLamports = 5_000,
    )

    @Test fun olderLinesGoUnderWithoutRepeats() {
        val shown = listOf(line("c", 30), line("b", 20))
        // A transaction that landed between two reads can come back in the older page: it is listed once.
        val older = listOf(line("b", 20), line("a", 10))
        assertEquals(listOf("c", "b", "a"), mergeOlder(shown, older).map { it.signature })
    }

    @Test fun emptyOlderPageChangesNothing() {
        val shown = listOf(line("b", 20))
        assertEquals(shown, mergeOlder(shown, emptyList()))
        assertEquals(listOf("a"), mergeOlder(emptyList(), listOf(line("a", 10))).map { it.signature })
    }
}
