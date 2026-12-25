package app.reelmark.camera

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The white balance the camera's auto mode is using, as kelvin and tint (1.4.0, #526). Read from each frame's white
 *  balance gains (CaptureResult.COLOR_CORRECTION_GAINS) and the lens's colour matrices: the gains give the light's
 *  colour in the camera's own RGB (its neutral), the matrices take that to CIE xy (DNG's way: the two reference
 *  matrices blended by inverse temperature, a few rounds), and xy gives the correlated colour temperature and the
 *  distance from the black-body line (Duv), which is the tint. Without matrices an approximate curve of the gains'
 *  blue to red ratio is used. 1.3.x showed the engine's conversion, which reads a camera's gains (green near 1) as
 *  15000 K whatever the light, and a tint of 0. Pure; unit-tested. */
object WbEstimate {
    /** A kelvin and tint estimate. */
    data class Wb(val kelvin: Double, val tint: Double)

    /** The tint for a Duv of 1: Reelmark's tint runs -50..50, so a Duv of 1/60 (a strongly green or magenta light)
     *  reads 50. A light above the black-body line (greenish) is corrected with less green: a positive tint, as a
     *  manual tint set the same way. */
    const val TINT_PER_DUV = 3000.0

    const val MIN_K = 1500.0
    const val MAX_K = 15000.0

    /** CIE 1960 uv of a black body at [k] kelvin (Krystek's approximation, 1000-15000 K). */
    fun planckUv(k: Double): DoubleArray {
        val u = (0.860117757 + 1.54118254e-4 * k + 1.28641212e-7 * k * k) / (1 + 8.42420235e-4 * k + 7.08145163e-7 * k * k)
        val v = (0.317398726 + 4.22806245e-5 * k + 4.20481691e-8 * k * k) / (1 - 2.89741816e-5 * k + 1.61456053e-7 * k * k)
        return doubleArrayOf(u, v)
    }

    fun uvToXy(u: Double, v: Double): DoubleArray {
        val dn = 2 * u - 8 * v + 4
        return doubleArrayOf(3 * u / dn, 2 * v / dn)
    }

    fun xyToUv(x: Double, y: Double): DoubleArray {
        val dn = -2 * x + 12 * y + 3
        return doubleArrayOf(4 * x / dn, 6 * y / dn)
    }

    /** The correlated colour temperature (kelvin) and Duv of the colour at [x], [y]: the nearest point of the black-body
     *  line in uv, searched in mired; Duv positive above the line (greenish), negative below (magenta). */
    fun cctDuv(x: Double, y: Double): DoubleArray {
        val uv = xyToUv(x, y)
        fun dist2(m: Double): Double {
            val p = planckUv(1e6 / m)
            return (uv[0] - p[0]) * (uv[0] - p[0]) + (uv[1] - p[1]) * (uv[1] - p[1])
        }
        val lo = 1e6 / MAX_K
        val hi = 1e6 / MIN_K
        var best = lo
        var bestD = Double.MAX_VALUE
        var m = lo
        while (m <= hi) {
            val dd = dist2(m)
            if (dd < bestD) { bestD = dd; best = m }
            m += 2.0
        }
        var step = 1.0
        repeat(12) {
            for (cand in doubleArrayOf(best - step, best + step)) {
                if (cand < lo || cand > hi) continue
                val dd = dist2(cand)
                if (dd < bestD) { bestD = dd; best = cand }
            }
            step /= 2
        }
        val k = 1e6 / best
        val p = planckUv(k)
        val duv = sqrt(bestD) * (if (uv[1] >= p[1]) 1 else -1)
        return doubleArrayOf(k, duv)
    }

    /** A reference light's colour temperature from its EXIF light source code (SENSOR_REFERENCE_ILLUMINANT1 and 2). */
    fun illuminantKelvin(code: Int): Double = when (code) {
        1, 4, 9 -> 5500.0
        2 -> 4200.0
        3, 17 -> 2856.0
        10 -> 6500.0
        11 -> 7500.0
        12 -> 6430.0
        13 -> 5000.0
        14 -> 4150.0
        15 -> 3450.0
        18 -> 4874.0
        19 -> 6774.0
        20 -> 5503.0
        21 -> 6504.0
        22 -> 7504.0
        23 -> 5003.0
        24 -> 3200.0
        else -> 6504.0
    }

    /** The light's CIE xy from the camera's white balance [gains] (red, green, blue, as the camera applies them) and
     *  its colour matrices ([cm1], [cm2]: CIE XYZ to the camera's RGB, row by row, for reference lights at [k1] and
     *  [k2] kelvin): the camera's neutral (one over each gain) taken to XYZ by the matrix blended for the temperature
     *  found so far, by inverse temperature as DNG does. Null without a matrix or for gains that make no light. */
    fun lightXy(gains: DoubleArray, cm1: DoubleArray?, cm2: DoubleArray?, k1: Double, k2: Double): DoubleArray? {
        val m1 = cm1 ?: return null
        if (gains.size < 3 || gains.any { it <= 0.0 }) return null
        val n = doubleArrayOf(1 / gains[0], 1 / gains[1], 1 / gains[2])
        var k = 5000.0
        var xy: DoubleArray? = null
        repeat(6) {
            val m = if (cm2 == null || abs(k1 - k2) < 1) m1 else {
                val w = ((1 / k - 1 / k2) / (1 / k1 - 1 / k2)).coerceIn(0.0, 1.0)
                DoubleArray(9) { i -> w * m1[i] + (1 - w) * cm2[i] }
            }
            val xyz = solve3(m, n) ?: return xy
            val s = xyz[0] + xyz[1] + xyz[2]
            if (s <= 0) return xy
            val p = doubleArrayOf(xyz[0] / s, xyz[1] / s)
            xy = p
            k = cctDuv(p[0], p[1])[0]
        }
        return xy
    }

    /** The approximate light from the gains alone (no colour matrices): a typical phone sensor's blue to red gain
     *  ratio by colour temperature, interpolated in mired. Tint unknown (0). */
    fun kelvinFromRatio(blueOverRed: Double): Double {
        val t = RATIO_CURVE
        if (blueOverRed >= t[0].first) return t[0].second
        for (i in 1 until t.size) {
            val (r0, k0) = t[i - 1]
            val (r1, k1) = t[i]
            if (blueOverRed >= r1) {
                val f = (blueOverRed - r0) / (r1 - r0)
                val m = 1e6 / k0 + f * (1e6 / k1 - 1e6 / k0)
                return 1e6 / m
            }
        }
        return t.last().second
    }

    /** Blue gain over red gain by kelvin, warm to cool (a typical phone sensor's auto white balance). */
    private val RATIO_CURVE = listOf(2.6 to 2300.0, 2.1 to 2850.0, 1.6 to 3500.0, 1.25 to 4000.0, 0.95 to 5000.0,
            0.78 to 5500.0, 0.64 to 6500.0, 0.55 to 7500.0, 0.45 to 9000.0, 0.35 to 12000.0)

    /** The estimate from the four gains (red, green even, green odd, blue) and the lens's matrices; null without gains. */
    fun estimate(rggb: FloatArray?, cm1: DoubleArray?, cm2: DoubleArray?, illum1: Int, illum2: Int): Wb? {
        if (rggb == null || rggb.size < 4 || rggb.any { it <= 0f }) return null
        val g = doubleArrayOf(rggb[0].toDouble(), (rggb[1] + rggb[2]) / 2.0, rggb[3].toDouble())
        val xy = lightXy(g, cm1, cm2, illuminantKelvin(illum1), if (illum2 > 0) illuminantKelvin(illum2) else illuminantKelvin(illum1))
        if (xy != null) {
            val cd = cctDuv(xy[0], xy[1])
            return Wb(cd[0].coerceIn(MIN_K, MAX_K), (cd[1] * TINT_PER_DUV).coerceIn(-50.0, 50.0))
        }
        return Wb(kelvinFromRatio(g[2] / g[0]).coerceIn(MIN_K, MAX_K), 0.0)
    }

    /** The values shown, smoothed so they don't flicker (1.4.0, #526): each new estimate moves the shown light part of
     *  the way ([alpha]) in mired, and the readout changes only when it has moved [holdK] kelvin (in [stepK] steps) or
     *  [holdTint] tint from what it shows. */
    class Smoother(private val alpha: Double = 0.25, private val stepK: Int = 50, private val holdK: Int = 100, private val holdTint: Int = 2) {
        private var mired = -1.0
        private var tint = 0.0
        var shownK = -1
            private set
        var shownTint = 0
            private set

        /** A new estimate; true when what is shown changed. */
        fun add(w: Wb): Boolean {
            val m = 1e6 / w.kelvin
            if (mired < 0) {
                mired = m
                tint = w.tint
            } else {
                mired += alpha * (m - mired)
                tint += alpha * (w.tint - tint)
            }
            val k = ((1e6 / mired) / stepK).roundToInt() * stepK
            val t = tint.roundToInt()
            if (shownK < 0) {
                shownK = k
                shownTint = t
                return true
            }
            var changed = false
            if (abs(k - shownK) >= holdK) {
                shownK = k
                changed = true
            }
            if (abs(t - shownTint) >= holdTint) {
                shownTint = t
                changed = true
            }
            return changed
        }

        fun reset() {
            mired = -1.0
            tint = 0.0
            shownK = -1
            shownTint = 0
        }

        private var lens: String? = null
        private var wasAuto = false

        /** The lens in use ([lensKey]) and whether white balance is on auto ([auto]), each tick (1.4.1, #540): a new lens,
         *  or auto turned on again, starts afresh, its first reading shown as it is; 1.4.0 slid from the old value over
         *  about a second. */
        fun track(lensKey: String?, auto: Boolean) {
            if (lensKey != lens || (auto && !wasAuto)) reset()
            lens = lensKey
            wasAuto = auto
        }
    }

    /** The white balance and tint readouts (1.4.1, #541): on auto, the camera's estimate, or a dash until its gains have
     *  come (1.4.0 showed the manual value under the A badge); manual, the values set. */
    fun readout(auto: Boolean, s: Smoother, manualK: Int, manualTint: Int): Pair<String, String> {
        if (!auto) return "${manualK}K" to signed(manualTint)
        if (s.shownK <= 0) return DASH to DASH
        return "${s.shownK}K" to signed(s.shownTint)
    }

    const val DASH = "\u2013"

    private fun signed(t: Int) = (if (t > 0) "+" else "") + t

    /** [m] (3 x 3, row by row) solved for [b]: m x = b; null when singular. */
    fun solve3(m: DoubleArray, b: DoubleArray): DoubleArray? {
        val det = m[0] * (m[4] * m[8] - m[5] * m[7]) - m[1] * (m[3] * m[8] - m[5] * m[6]) + m[2] * (m[3] * m[7] - m[4] * m[6])
        if (abs(det) < 1e-12) return null
        val inv = doubleArrayOf(
                (m[4] * m[8] - m[5] * m[7]), -(m[1] * m[8] - m[2] * m[7]), (m[1] * m[5] - m[2] * m[4]),
                -(m[3] * m[8] - m[5] * m[6]), (m[0] * m[8] - m[2] * m[6]), -(m[0] * m[5] - m[2] * m[3]),
                (m[3] * m[7] - m[4] * m[6]), -(m[0] * m[7] - m[1] * m[6]), (m[0] * m[4] - m[1] * m[3]))
        return DoubleArray(3) { r -> (inv[r * 3] * b[0] + inv[r * 3 + 1] * b[1] + inv[r * 3 + 2] * b[2]) / det }
    }
}
