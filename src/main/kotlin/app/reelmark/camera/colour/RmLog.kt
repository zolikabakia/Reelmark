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

/** RM Log's three strengths (1.1.0, #301): the same curve with fewer or more stops in its code
 *  range. Log low keeps more contrast (about 8 stops above the toe), Log is RM Log itself (about
 *  9.7), Log strong is flatter (about 12) for the widest scenes. White (0.95) and black (0.06) stay
 *  where RM Log has them; only the code per stop ([step]) changes, so the toe and its smooth join
 *  follow from it as in [RmLog]. */
enum class LogStrength(val key: String, val title: String, val step: Double) {
    LOW("low", "Log low", 0.10),
    NORMAL("normal", "Log", RmLog.STEP),
    STRONG("strong", "Log strong", 0.065);

    val cut: Double get() = 2.0.pow((RmLog.BLACK + step / ln(2.0) - RmLog.WHITE) / step)
    val slope: Double get() = step / (cut * ln(2.0))
    val cutCode: Double get() = RmLog.BLACK + slope * cut

    fun encode(x: Double): Double = if (x >= cut) RmLog.WHITE + step * log2(x) else RmLog.BLACK + slope * x

    fun decode(y: Double): Double = if (y >= cutCode) 2.0.pow((y - RmLog.WHITE) / step) else (y - RmLog.BLACK) / slope

    /** A code of this strength as RM Log's own code, so any look made for RM Log applies (the view
     *  LUT on screen, and a look in the clip). */
    fun toRmLog(y: Double): Double = if (this == NORMAL) y else RmLog.encode(decode(y).coerceAtLeast(0.0))

    /** The curve as TONEMAP_CURVE points, as [RmLog.cameraCurve]. */
    fun cameraCurve(points: Int = 64): FloatArray {
        val n = points.coerceIn(2, 1024)
        val out = FloatArray(n * 2)
        for (i in 0 until n) {
            val y = RmLog.BLACK + (RmLog.WHITE - RmLog.BLACK) * i / (n - 1)
            val x = if (i == 0) 0.0 else if (i == n - 1) 1.0 else decode(y).coerceIn(0.0, 1.0)
            out[2 * i] = x.toFloat()
            out[2 * i + 1] = y.toFloat()
        }
        return out
    }

    /** Stops of light the log part holds above the toe. */
    val stops: Double get() = -log2(cut)

    companion object {
        fun of(key: String) = entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

/** Colour profiles (1.1.0, #301): the tone curve a clip is recorded with, in one choice. Standard
 *  and Flat are the camera's own curves (no colour pipeline); Log low, Log and Log strong are RM Log
 *  at its three strengths, made in the camera's tone curve where the lens takes one (else on the
 *  GPU), recorded as log while the screen shows the chosen look (RM Log to Rec.709 by default), so
 *  log looks normal while monitoring. A profile sets the colour mode, the camera curve and the
 *  strength together; picture styles (looks with a curve) and the LUT tool still change each part,
 *  and the profile shown is the one those settings amount to. Pure; unit-tested. */
object ColourProfile {
    enum class P(val key: String, val title: String) {
        STANDARD("standard", "Standard (the camera's own curve)"),
        FLAT("flat", "Flat (the camera's own flat curve)"),
        LOG_LOW("loglow", "Log low (RM Log, more contrast)"),
        LOG("log", "Log (RM Log)"),
        LOG_STRONG("logstrong", "Log strong (RM Log, widest range)");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: STANDARD
        }
    }

    /** The settings a profile sets: colour mode, the camera's curve (rec709 | flat), the log
     *  strength; the look (LUT) stays as chosen, RM Log to Rec.709 when none is. A look in the clip
     *  stays a look in the clip under Standard and Flat. */
    fun settings(p: P, colourMode: String, lut: String): Map<String, String> = buildMap {
        when (p) {
            P.STANDARD -> {
                put("color", "rec709")
                if (colourMode == "log") put("colour_mode", "none")
            }
            // Flat is the camera's own flat picture as it is: no look over it (#386: a look applied
            // to a flat picture decoded as sRGB, or the RM Log curve winning while the row said Flat)
            P.FLAT -> {
                put("color", "flat")
                if (colourMode != "none") put("colour_mode", "none")
            }
            else -> {
                put("color", "rec709")
                put("colour_mode", "log")
                put("log_strength", when (p) { P.LOG_LOW -> "low"; P.LOG_STRONG -> "strong"; else -> "normal" })
                if (lut.isEmpty()) put("lut", "b:rm709")
            }
        }
    }

    /** The profile the settings amount to now: [colourMode] is the mode really in use. A look in
     *  the clip is made from the standard picture or RM Log, never the flat curve, so it shows as
     *  Standard (#386). */
    fun current(colourMode: String, color: String, strength: String): P = when {
        colourMode == "log" -> when (LogStrength.of(strength)) { LogStrength.LOW -> P.LOG_LOW; LogStrength.STRONG -> P.LOG_STRONG; else -> P.LOG }
        colourMode == "look" -> P.STANDARD
        color == "flat" -> P.FLAT
        else -> P.STANDARD
    }

    /** The profile row (#386): from the mode in use, so with HLG (no look or log, [blocked]) it
     *  never says Log while nothing is recorded as log. */
    fun shown(storedMode: String, blocked: Boolean, color: String, strength: String): P =
            current(if (blocked) "none" else storedMode, color, strength)

    /** Whether the camera is asked for its own flat curve: only with no look or log in use; with
     *  them the picture is the standard one or RM Log (#386). */
    fun cameraFlat(planActive: Boolean, color: String): Boolean = !planActive && color == "flat"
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

    /** HLG to Rec.709 SDR (1.1.8, #471), what an HLG take's proxy and stills get, as the GPU does it
     *  (ColourShader): scene light by the BT.2100 inverse OETF with reference white (75 % HLG) at
     *  1.0, BT.2020 to BT.709 primaries, the highlights rolled off on the luminance ([shoulder]:
     *  reference white near 91 % of the code, the HLG peak near 98 %, where 1.1.8 clipped everything
     *  above reference white), colours outside Rec.709 brought towards grey of the same luminance
     *  (Gamut.fit, not each channel clipped, which shifted their hue; 1.2.2, #475), then the BT.709
     *  OETF. Pure; unit-tested. */
    fun hlgTo709(r: Double, g: Double, b: Double): DoubleArray {
        val s = ColourPlan.HLG_SCALE
        val lr = hlgToLinear(r) * s
        val lg = hlgToLinear(g) * s
        val lb = hlgToLinear(b) * s
        val m = BT2020_TO_709
        val o = doubleArrayOf(m[0] * lr + m[1] * lg + m[2] * lb, m[3] * lr + m[4] * lg + m[5] * lb, m[6] * lr + m[7] * lg + m[8] * lb)
        val y = Gamut.luma(o[0], o[1], o[2])
        if (y > 0.0) {
            val k = shoulder(y) / y
            for (i in 0..2) o[i] *= k
        }
        Gamut.fit(o)
        return doubleArrayOf(rec709(o[0]), rec709(o[1]), rec709(o[2]))
    }

    /** Where the highlights' roll-off starts (linear light, reference white 1.0). */
    const val KNEE = 0.65

    /** The highlights' roll-off (1.2.2, #475): unchanged up to [KNEE], then bending smoothly (the
     *  same slope at the knee) towards 1.0, which it never reaches: reference white (1.0) to 0.825,
     *  the HLG peak (about 3.8) to about 0.965. Pure; unit-tested. */
    fun shoulder(y: Double): Double = if (y <= KNEE) y else KNEE + (1.0 - KNEE) * (y - KNEE) / ((y - KNEE) + (1.0 - KNEE))

    /** Linear BT.2020 to BT.709 primaries (ITU-R BT.2087), rows. */
    val BT2020_TO_709 = doubleArrayOf(
            1.6605, -0.5876, -0.0728,
            -0.1246, 1.1329, -0.0083,
            -0.0182, -0.1006, 1.1187)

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
