package app.reelmark.camera.colour

import kotlin.math.pow

/** Reelmark's built-in looks, generated here (no table is copied from anywhere). Each takes RM Log
 *  in and gives Rec.709 out:
 *
 *  1. RM Log is decoded to linear light x.
 *  2. A tone curve with a soft shoulder: t(x) = (1 + K) x^p / (x^p + K), so t(0) = 0, t(1) = 1
 *     (the camera's clip stays white), p sets the contrast and K is solved so mid grey 0.18
 *     lands on [Look.grey].
 *  3. Saturation around Rec.709 luminance; then (0.4.0) warmth (red up, blue down), a tint
 *     added to the shadows and another to the highlights, weighted by luminance; then [Gamut.fit].
 *  4. The BT.709 transfer function, then lifted blacks (a faded, matte bottom) where asked.
 *  The four looks before 0.4.0 use none of step 3's additions, so they are unchanged.
 */
object Looks {
    class Look(val id: String, val title: String, val contrast: Double, val grey: Double, val saturation: Double,
               val warmth: Double = 0.0, val shadows: DoubleArray? = null, val highlights: DoubleArray? = null,
               val lift: Double = 0.0)

    private fun rgb(r: Double, g: Double, b: Double) = doubleArrayOf(r, g, b)

    val ALL = listOf(
            Look("rm709", "RM Log to Rec.709", 1.20, 0.20, 1.00),
            Look("rmsoft", "RM Soft", 1.05, 0.21, 0.90),
            Look("rmrich", "RM Rich", 1.35, 0.19, 1.15),
            Look("rmmono", "RM Mono", 1.25, 0.20, 0.00),
            // 0.4.0: more of Reelmark's own looks (the person's request)
            Look("rmfilm", "RM Film", 1.15, 0.19, 0.92, warmth = 0.03, shadows = rgb(-0.010, 0.004, 0.012),
                    highlights = rgb(0.020, 0.008, -0.012), lift = 0.03),
            Look("rmwarm", "RM Cine Warm", 1.25, 0.19, 1.05, warmth = 0.07),
            Look("rmcool", "RM Cine Cool", 1.25, 0.19, 1.00, warmth = -0.07),
            Look("rmbleach", "RM Bleach", 1.50, 0.17, 0.45),
            Look("rmteal", "RM Teal and Orange", 1.30, 0.19, 1.10, shadows = rgb(-0.030, 0.010, 0.030),
                    highlights = rgb(0.040, 0.012, -0.030)),
            Look("rmmonohc", "RM Mono Contrast", 1.60, 0.18, 0.00),
            Look("rmmonowarm", "RM Mono Warm", 1.20, 0.20, 0.00, shadows = rgb(0.012, 0.004, -0.010),
                    highlights = rgb(0.030, 0.012, -0.025)),
            Look("rmpastel", "RM Pastel", 0.95, 0.23, 0.75, lift = 0.06),
            Look("rmpunch", "RM High Contrast", 1.55, 0.19, 1.20),
            Look("rmfade", "RM Faded", 1.05, 0.21, 0.80, lift = 0.08),
            Look("rmnight", "RM Day for Night", 1.30, 0.10, 0.40, warmth = -0.12),
            Look("rmvivid", "RM Vivid", 1.30, 0.20, 1.35),
            Look("rmportrait", "RM Portrait", 1.10, 0.21, 0.90, warmth = 0.03, highlights = rgb(0.015, 0.006, -0.008)),
            Look("rmlandscape", "RM Landscape", 1.30, 0.19, 1.25, shadows = rgb(-0.008, 0.0, 0.010)),
    )

    const val SIZE = 33

    fun find(id: String) = ALL.firstOrNull { it.id == id }

    /** The look's K for its contrast and grey (see the formula above). */
    fun k(l: Look): Double {
        val u = 0.18.pow(l.contrast)
        return (1 - l.grey) * u / (l.grey - u)
    }

    /** One RM Log value per channel through the look, into [out] (Rec.709 code values). */
    fun apply(l: Look, r: Double, g: Double, b: Double, out: DoubleArray) {
        val k = k(l)
        fun tone(y: Double): Double {
            val x = RmLog.decode(y).coerceAtLeast(0.0)
            val xp = x.pow(l.contrast)
            return (1 + k) * xp / (xp + k)
        }
        out[0] = tone(r); out[1] = tone(g); out[2] = tone(b)
        val lum = Gamut.luma(out[0], out[1], out[2])
        for (i in 0..2) out[i] = lum + l.saturation * (out[i] - lum)
        if (l.warmth != 0.0) {
            out[0] *= 1 + l.warmth
            out[2] *= 1 - l.warmth
        }
        val sh = l.shadows
        val hi = l.highlights
        if (sh != null || hi != null) {
            val y = lum.coerceIn(0.0, 1.0)
            // strongest a third and two thirds of the way up, nothing at black or white, so black
            // stays black and the camera's clip stays white
            val ws = 6.75 * y * (1 - y) * (1 - y)
            val wh = 6.75 * y * y * (1 - y)
            for (i in 0..2) out[i] += (sh?.get(i) ?: 0.0) * ws + (hi?.get(i) ?: 0.0) * wh
        }
        Gamut.fit(out)
        for (i in 0..2) out[i] = Transfer.rec709(out[i])
        if (l.lift > 0) for (i in 0..2) out[i] = l.lift + (1 - l.lift) * out[i]
    }

    fun lut(l: Look): Lut = Lut.of(l.title, SIZE) { r, g, b, o -> apply(l, r, g, b, o) }
}
