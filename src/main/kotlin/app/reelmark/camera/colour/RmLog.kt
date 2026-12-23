package app.reelmark.camera.colour

import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow

/** RM Log, Reelmark's own log curve (docs/COLOUR.md). It maps the camera's linear light x
 *  (0 = black, 1 = the brightest the sensor holds at the current exposure, 0.18 = mid grey when
 *  exposed normally) to a code value y in [0, 1]:
 *
 *  - above the toe:  y = WHITE + STEP * log2(x)          (STEP code per stop of light)
 *  - the toe:        y = BLACK + SLOPE * x               (a straight line from black)
 *
 *  The toe meets the log part at x = CUT with the same value and slope, so the curve and its
 *  inverse are smooth. With WHITE 0.95, STEP 0.08 and BLACK 0.06: x = 1 gives 0.95, mid grey
 *  0.18 gives 0.752, and the log part covers 9.7 stops below clip before the toe takes over.
 *  Codes below 0.06 and above 0.95 stay free for footroom and highlights pushed by grading.
 *
 *  Primaries are the camera's own Rec.709 primaries; RM Log changes only the tone, never the
 *  colour. Wide colours that leave the Rec.709 range in a look are brought back along the line to
 *  grey (hue and lightness kept), see [Gamut.fit].
 */
object RmLog {
    const val WHITE = 0.95
    const val STEP = 0.08
    const val BLACK = 0.06

    /** Where the toe meets the log part: log2(CUT) = (BLACK + STEP / ln 2 - WHITE) / STEP. */
    val CUT: Double = 2.0.pow((BLACK + STEP / ln(2.0) - WHITE) / STEP)

    /** The toe's slope, the log part's slope at CUT. */
    val SLOPE: Double = STEP / (CUT * ln(2.0))

    /** The code value at CUT. */
    val CUT_CODE: Double = BLACK + SLOPE * CUT

    fun encode(x: Double): Double = if (x >= CUT) WHITE + STEP * log2(x) else BLACK + SLOPE * x

    fun decode(y: Double): Double = if (y >= CUT_CODE) 2.0.pow((y - WHITE) / STEP) else (y - BLACK) / SLOPE

    /** The curve as TONEMAP_CURVE points (x0, y0, x1, y1, ...) for a camera that takes a contrast
     *  curve: [points] points spaced evenly in RM Log code, so the dark end gets as many as the
     *  bright end. Starts at (0, BLACK) and ends at (1, WHITE). */
    fun cameraCurve(points: Int = 64): FloatArray {
        val n = points.coerceIn(2, 1024)
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            val y = BLACK + (WHITE - BLACK) * i / (n - 1)
            val x = if (i == 0) 0.0 else if (i == n - 1) 1.0 else decode(y).coerceIn(0.0, 1.0)
            out[2 * i] = x.toFloat()
            out[2 * i + 1] = y.toFloat()
        }
        return out
    }
}

/** Transfer functions of open standards, used to convert the camera's other outputs to RM Log. */
object Transfer {
    /** IEC 61966-2-1 (sRGB) code value to linear light. */
    fun srgbToLinear(v: Double): Double = if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)

    /** ITU-R BT.709 OETF: linear scene light to code value. */
    fun rec709(x: Double): Double = when {
        x <= 0.0 -> 0.0
        x < 0.018 -> 4.5 * x
        else -> 1.099 * x.pow(0.45) - 0.099
    }

    /** ITU-R BT.2100 HLG inverse OETF: code value to normalised scene light (0..1, where 1 is the
     *  HLG peak, about 12 times reference white). */
    fun hlgToLinear(v: Double): Double {
        val a = 0.17883277
        val b = 1 - 4 * a
        val c = 0.5 - a * ln(4 * a)
        return if (v <= 0.5) v * v / 3 else (kotlin.math.exp((v - c) / a) + b) / 12
    }
}

/** Reelmark's gamut handling: colours outside 0..1 are brought towards grey of the same
 *  luminance (Rec.709 weights) until they fit, instead of clipping each channel (which shifts
 *  hue). The luminance itself is clipped to 0..1 first. */
object Gamut {
    fun luma(r: Double, g: Double, b: Double) = 0.2126 * r + 0.7152 * g + 0.0722 * b

    fun fit(rgb: DoubleArray) {
        val y = luma(rgb[0], rgb[1], rgb[2]).coerceIn(0.0, 1.0)
        var t = 1.0
        for (c in rgb) {
            val d = c - y
            if (c > 1.0 && d > 0) t = minOf(t, (1.0 - y) / d)
            if (c < 0.0 && d < 0) t = minOf(t, (0.0 - y) / d)
        }
        for (i in 0..2) rgb[i] = (y + t * (rgb[i] - y)).coerceIn(0.0, 1.0)
    }
}
