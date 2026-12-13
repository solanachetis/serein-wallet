package app.serein.wallet.core

/**
 * Blurs a camera frame a little, so the round dots of a "dotted" QR code (the style many wallets show)
 * melt back into the squares a reader looks for.
 *
 * One per thread: the buffers are reused from frame to frame, and the array returned by [soften] is
 * overwritten by the next call.
 */
class FrameSoftener {
    private var sums = IntArray(0)
    private var out = ByteArray(0)

    /**
     * Averages each pixel with its neighbours up to [radius] away, from the luminance plane [luminance]
     * (rows of [rowStride] bytes). Returns [width]x[height] bytes packed row after row, or null when the
     * frame is shorter than it claims or too large to sum safely.
     */
    fun soften(luminance: ByteArray, rowStride: Int, width: Int, height: Int, radius: Int): ByteArray? {
        if (width <= 0 || height <= 0 || radius < 0 || rowStride < width) return null
        // 255 x 8 million stays under Int.MAX_VALUE.
        if (width.toLong() * height > MAX_PIXELS) return null
        if (luminance.size.toLong() < rowStride.toLong() * (height - 1) + width) return null
        val n = width * height
        if (out.size != n) out = ByteArray(n)
        if (radius == 0) {
            for (y in 0 until height) System.arraycopy(luminance, y * rowStride, out, y * width, width)
            return out
        }
        // Summed-area table with a leading row and column of zeros: any box sum costs four reads.
        val sw = width + 1
        val size = sw * (height + 1)
        if (sums.size != size) sums = IntArray(size) else sums.fill(0, 0, sw)
        for (y in 0 until height) {
            var row = 0
            val src = y * rowStride
            val above = y * sw
            val here = above + sw
            sums[here] = 0
            for (x in 0 until width) {
                row += luminance[src + x].toInt() and 0xFF
                sums[here + x + 1] = sums[above + x + 1] + row
            }
        }
        for (y in 0 until height) {
            val y0 = maxOf(0, y - radius)
            val y1 = minOf(height, y + radius + 1)
            for (x in 0 until width) {
                val x0 = maxOf(0, x - radius)
                val x1 = minOf(width, x + radius + 1)
                val s = sums[y1 * sw + x1] - sums[y0 * sw + x1] - sums[y1 * sw + x0] + sums[y0 * sw + x0]
                out[y * width + x] = (s / ((y1 - y0) * (x1 - x0))).toByte()
            }
        }
        return out
    }

    private companion object {
        const val MAX_PIXELS = 8_000_000L
    }
}
