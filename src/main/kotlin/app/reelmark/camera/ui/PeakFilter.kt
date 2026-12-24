package app.reelmark.camera.ui

/** Reelmark's focus peaking (1.1.0, #298): edges in focus, found so that sensor noise doesn't
 *  sparkle. The picture's brightness is softened a little (a 3x3 binomial blur), its sharpness
 *  measured (a 4-neighbour Laplacian of the softened picture), and only responses well above the
 *  picture's own noise level count: the noise level is taken from the median response (most pixels
 *  are flat), and the threshold is the higher of a multiple of it and a top percentile, both set by
 *  the sensitivity. A lone pixel above it is noise; an edge has neighbours. Plain Kotlin, no
 *  allocation once the buffers are made; unit-tested. */
object PeakFilter {
    /** Sensitivity 1 (only the sharpest edges) to 10 (fine detail too); 5 is the default. */
    const val MIN = 1
    const val MAX = 10

    /** The noise multiple and the top fraction kept for sensitivity [s]. */
    fun params(s: Int): Pair<Double, Double> {
        val t = (s.coerceIn(MIN, MAX) - MIN) / (MAX - MIN).toDouble()   // 0 strict .. 1 loose
        return (7.5 - 4.5 * t) to (0.995 - 0.045 * t)
    }

    /** Buffers for a [w] x [h] picture, made once and reused. */
    class Work(val w: Int, val h: Int) {
        val blur = IntArray(w * h)
        val lap = IntArray(w * h)
        val hist = IntArray(1024)
    }

    /** Marks the edges in focus of [luma] (0..255, [w] x [h], row-major) in [out] (1 = edge, else
     *  0) at sensitivity [sens]; returns how many pixels were marked. */
    fun edges(luma: IntArray, w: Int, h: Int, sens: Int, out: ByteArray, k: Work): Int {
        java.util.Arrays.fill(out, 0, w * h, 0)
        if (w < 5 || h < 5) return 0
        val blur = k.blur
        val lap = k.lap
        val hist = k.hist
        for (y in 1 until h - 1) {
            var i = y * w + 1
            for (x in 1 until w - 1) {
                blur[i] = (luma[i - w - 1] + 2 * luma[i - w] + luma[i - w + 1] + 2 * luma[i - 1] + 4 * luma[i] + 2 * luma[i + 1] +
                        luma[i + w - 1] + 2 * luma[i + w] + luma[i + w + 1]) shr 4
                i++
            }
        }
        java.util.Arrays.fill(lap, 0)
        java.util.Arrays.fill(hist, 0)
        var n = 0
        for (y in 2 until h - 2) {
            var i = y * w + 2
            for (x in 2 until w - 2) {
                val c = 4 * blur[i] - blur[i - 1] - blur[i + 1] - blur[i - w] - blur[i + w]
                val v = minOf(1023, (if (c < 0) -c else c) * 4)
                lap[i] = v
                hist[v]++
                n++
                i++
            }
        }
        if (n == 0) return 0
        fun percentile(p: Double): Int {
            val want = p * n
            var acc = 0L
            for (v in 0 until 1024) {
                acc += hist[v]
                if (acc >= want) return v
            }
            return 1023
        }
        val (mult, top) = params(sens)
        val sigma = percentile(0.5) / 0.6745   // the noise level, from the median response
        val thr = maxOf(percentile(top).toDouble(), mult * sigma, 8.0).toInt()
        var marked = 0
        for (y in 2 until h - 2) {
            var i = y * w + 2
            for (x in 2 until w - 2) {
                if (lap[i] > thr) {
                    var support = 0
                    if (lap[i - w - 1] > thr) support++
                    if (lap[i - w] > thr) support++
                    if (lap[i - w + 1] > thr) support++
                    if (lap[i - 1] > thr) support++
                    if (lap[i + 1] > thr) support++
                    if (lap[i + w - 1] > thr) support++
                    if (lap[i + w] > thr) support++
                    if (lap[i + w + 1] > thr) support++
                    if (support >= 2) {
                        out[i] = 1
                        marked++
                    }
                }
                i++
            }
        }
        return marked
    }

    /** Brightness 0..255 of an ARGB pixel (Rec. 709 weights). */
    fun luma(p: Int): Int = (((p shr 16) and 0xFF) * 54 + ((p shr 8) and 0xFF) * 183 + (p and 0xFF) * 19) shr 8
}

/** The sensitivity choices Settings offers (#298). */
object PeakFilterLevels {
    val values = listOf(2, 4, 5, 7, 9)
    val titles = listOf("Only the sharpest edges", "Strict", "Normal", "Fine detail", "Finest detail")
}
