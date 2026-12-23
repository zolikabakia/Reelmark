package app.reelmark.camera.colour

import kotlin.math.pow

/** Reelmark's built-in looks, generated here (no table is copied from anywhere). Each takes RM Log
 *  in and gives Rec.709 out:
 *
 *  1. RM Log is decoded to linear light x.
 *  2. A tone curve with a soft shoulder: t(x) = (1 + K) x^p / (x^p + K), so t(0) = 0, t(1) = 1
 *     (the camera's clip stays white), p sets the contrast and K is solved so mid grey 0.18
 *     lands on [Look.grey].
 *  3. Saturation around Rec.709 luminance, then [Gamut.fit].
 *  4. The BT.709 transfer function.
 */
object Looks {
    class Look(val id: String, val title: String, val contrast: Double, val grey: Double, val saturation: Double)

    val ALL = listOf(
            Look("rm709", "RM Log to Rec.709", 1.20, 0.20, 1.00),
            Look("rmsoft", "RM Soft", 1.05, 0.21, 0.90),
            Look("rmrich", "RM Rich", 1.35, 0.19, 1.15),
            Look("rmmono", "RM Mono", 1.25, 0.20, 0.00),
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
        Gamut.fit(out)
        for (i in 0..2) out[i] = Transfer.rec709(out[i])
    }

    fun lut(l: Look): Lut = Lut.of(l.title, SIZE) { r, g, b, o -> apply(l, r, g, b, o) }
}
