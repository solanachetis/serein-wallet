package app.serein.wallet.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameSoftenerTest {
    private fun u(b: Byte) = b.toInt() and 0xFF

    @Test fun evenFrameStaysTheSame() {
        val w = 7; val h = 5
        val out = FrameSoftener().soften(ByteArray(w * h) { 200.toByte() }, w, w, h, 3)!!
        assertEquals(w * h, out.size)
        assertArrayEquals(ByteArray(w * h) { 200.toByte() }, out)
    }

    @Test fun oneBrightDotSpreadsOverItsSquare() {
        // A white dot on black, like one module of a dark-mode code.
        val w = 9; val h = 9
        val frame = ByteArray(w * h).also { it[4 * w + 4] = 225.toByte() }
        val out = FrameSoftener().soften(frame, w, w, h, 1)!!
        assertEquals(25, u(out[4 * w + 4])) // 225 shared over 3x3
        assertEquals(25, u(out[3 * w + 3]))
        assertEquals(25, u(out[5 * w + 5]))
        assertEquals(0, u(out[2 * w + 4])) // two rows away: untouched
    }

    @Test fun edgesAverageOnlyWhatIsInside() {
        val w = 4; val h = 1
        val frame = byteArrayOf(0, 90.toByte(), 0, 0)
        val out = FrameSoftener().soften(frame, w, w, h, 1)!!
        assertEquals(45, u(out[0])) // (0 + 90) / 2, nothing to the left
        assertEquals(30, u(out[1])) // (0 + 90 + 0) / 3
    }

    @Test fun paddedRowsAreSkipped() {
        // Camera rows can be longer than the picture; the padding must not leak in.
        val w = 3; val h = 2; val stride = 5
        val frame = ByteArray(stride * h) { if (it % stride < w) 60 else 250.toByte() }
        val out = FrameSoftener().soften(frame, stride, w, h, 1)!!
        assertArrayEquals(ByteArray(w * h) { 60 }, out)
    }

    @Test fun radiusZeroOnlyPacksTheRows() {
        val frame = byteArrayOf(1, 2, 9, 3, 4, 9)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4), FrameSoftener().soften(frame, 3, 2, 2, 0))
    }

    @Test fun frameShorterThanClaimedGivesNothing() {
        assertNull(FrameSoftener().soften(ByteArray(10), 200, 200, 200, 3))
    }

    @Test fun hugeFrameIsLeftAlone() {
        // Sums could overflow past 8 million pixels; such a frame is not softened.
        assertNull(FrameSoftener().soften(ByteArray(0), 4000, 4000, 3000, 3))
    }

    @Test fun sameSoftenerServesFramesOfOtherSizes() {
        val s = FrameSoftener()
        assertEquals(12, s.soften(ByteArray(12) { 9 }, 4, 4, 3, 1)!!.size)
        assertEquals(4, s.soften(ByteArray(4) { 9 }, 2, 2, 2, 1)!!.size)
        assertEquals(9, u(s.soften(ByteArray(4) { 9 }, 2, 2, 2, 1)!![3]))
    }
}
