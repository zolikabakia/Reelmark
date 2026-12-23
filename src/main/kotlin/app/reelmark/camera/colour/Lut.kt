package app.reelmark.camera.colour

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A 3D colour look-up table: [size] points per axis, the output RGB of every input
 *  (r, g, b) grid point, red changing fastest (the .cube order). Inputs are 0..1. Immutable. */
class Lut(val name: String, val size: Int, private val data: FloatArray) {
    init {
        require(size in MIN_SIZE..MAX_SIZE) { "LUT size $size" }
        require(data.size == size * size * size * 3) { "LUT data ${data.size} for size $size" }
    }

    enum class Interp { TETRAHEDRAL, TRILINEAR }

    private fun at(r: Int, g: Int, b: Int, ch: Int) = data[((b * size + g) * size + r) * 3 + ch]

    /** The table's value for input (r, g, b) into [out]. */
    fun sample(r: Float, g: Float, b: Float, interp: Interp, out: FloatArray) {
        val n1 = size - 1
        val pr = r.coerceIn(0f, 1f) * n1
        val pg = g.coerceIn(0f, 1f) * n1
        val pb = b.coerceIn(0f, 1f) * n1
        val r0 = minOf(floor(pr).toInt(), n1 - 1)
        val g0 = minOf(floor(pg).toInt(), n1 - 1)
        val b0 = minOf(floor(pb).toInt(), n1 - 1)
        val fr = pr - r0
        val fg = pg - g0
        val fb = pb - b0
        for (ch in 0..2) out[ch] = if (interp == Interp.TRILINEAR) trilinear(r0, g0, b0, fr, fg, fb, ch)
        else tetrahedral(r0, g0, b0, fr, fg, fb, ch)
    }

    private fun trilinear(r0: Int, g0: Int, b0: Int, fr: Float, fg: Float, fb: Float, ch: Int): Float {
        fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
        val c00 = lerp(at(r0, g0, b0, ch), at(r0 + 1, g0, b0, ch), fr)
        val c10 = lerp(at(r0, g0 + 1, b0, ch), at(r0 + 1, g0 + 1, b0, ch), fr)
        val c01 = lerp(at(r0, g0, b0 + 1, ch), at(r0 + 1, g0, b0 + 1, ch), fr)
        val c11 = lerp(at(r0, g0 + 1, b0 + 1, ch), at(r0 + 1, g0 + 1, b0 + 1, ch), fr)
        return lerp(lerp(c00, c10, fg), lerp(c01, c11, fg), fb)
    }

    /** Tetrahedral interpolation: the unit cube is split into six tetrahedra along its grey
     *  diagonal; the input's tetrahedron is chosen by the order of its fractions, and its four
     *  corners are weighted by the differences of those fractions. Neutral inputs only touch the
     *  grey diagonal, so a grey ramp stays grey. */
    private fun tetrahedral(r0: Int, g0: Int, b0: Int, fr: Float, fg: Float, fb: Float, ch: Int): Float {
        val c000 = at(r0, g0, b0, ch)
        val c111 = at(r0 + 1, g0 + 1, b0 + 1, ch)
        return when {
            fr >= fg && fg >= fb -> (1 - fr) * c000 + (fr - fg) * at(r0 + 1, g0, b0, ch) + (fg - fb) * at(r0 + 1, g0 + 1, b0, ch) + fb * c111
            fr >= fb && fb >= fg -> (1 - fr) * c000 + (fr - fb) * at(r0 + 1, g0, b0, ch) + (fb - fg) * at(r0 + 1, g0, b0 + 1, ch) + fg * c111
            fb >= fr && fr >= fg -> (1 - fb) * c000 + (fb - fr) * at(r0, g0, b0 + 1, ch) + (fr - fg) * at(r0 + 1, g0, b0 + 1, ch) + fg * c111
            fg >= fr && fr >= fb -> (1 - fg) * c000 + (fg - fr) * at(r0, g0 + 1, b0, ch) + (fr - fb) * at(r0 + 1, g0 + 1, b0, ch) + fb * c111
            fg >= fb && fb >= fr -> (1 - fg) * c000 + (fg - fb) * at(r0, g0 + 1, b0, ch) + (fb - fr) * at(r0, g0 + 1, b0 + 1, ch) + fr * c111
            else -> (1 - fb) * c000 + (fb - fg) * at(r0, g0, b0 + 1, ch) + (fg - fr) * at(r0, g0 + 1, b0 + 1, ch) + fr * c111
        }
    }

    /** Applies the table to ARGB pixels in place (alpha kept), with a per-channel [pre] curve
     *  (256 entries, 0..1) first if given: the analysis copy and still previews use this. */
    fun apply(pixels: IntArray, interp: Interp, pre: FloatArray? = null) {
        val o = FloatArray(3)
        for (i in pixels.indices) {
            val p = pixels[i]
            val ri = (p shr 16) and 0xFF
            val gi = (p shr 8) and 0xFF
            val bi = p and 0xFF
            val r = pre?.get(ri) ?: (ri / 255f)
            val g = pre?.get(gi) ?: (gi / 255f)
            val b = pre?.get(bi) ?: (bi / 255f)
            sample(r, g, b, interp, o)
            pixels[i] = (p and 0xFF000000.toInt()) or (to8(o[0]) shl 16) or (to8(o[1]) shl 8) or to8(o[2])
        }
    }

    /** The texels, packed once (on whichever thread asks first: the LUT loader, so the GL thread
     *  only uploads). */
    val packed3d: ByteArray by lazy { texels3d() }
    val packedTiled: ByteArray by lazy { texelsTiled() }

    /** The same as 10-bit texels (RGB10_A2, little-endian words) for 10-bit pipelines (#177). */
    val packed3d10: ByteArray by lazy { to10(texels3dIndex()) }
    val packedTiled10: ByteArray by lazy { to10(texelsTiledIndex()) }

    /** Grid indices (r, g, b packed as one int) in 3D texture order. */
    private fun texels3dIndex(): IntArray = IntArray(size * size * size) { it }

    /** Grid indices in the tiled 2D order (-1: an unused corner of the texture). */
    private fun texelsTiledIndex(): IntArray {
        val t = Tiles(size)
        val out = IntArray(t.width * t.height) { -1 }
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size)
            out[((b / t.cols) * size + g) * t.width + (b % t.cols) * size + r] = (b * size + g) * size + r
        return out
    }

    private fun to10(order: IntArray): ByteArray {
        val out = ByteArray(order.size * 4)
        for ((o, i) in order.withIndex()) {
            var word = 3 shl 30
            if (i >= 0) for (ch in 0..2) word = word or (to10(data[i * 3 + ch]) shl (10 * ch))
            out[o * 4] = word.toByte()
            out[o * 4 + 1] = (word shr 8).toByte()
            out[o * 4 + 2] = (word shr 16).toByte()
            out[o * 4 + 3] = (word ushr 24).toByte()
        }
        return out
    }

    /** One table value as the 10-bit texel channel the GPU reads back as value ± 1/2046. */
    internal fun texel10(i: Int, ch: Int): Int = to10(data[i * 3 + ch])

    /** RGBA8 texels for a 3D texture (width = height = depth = size, red fastest). */
    fun texels3d(): ByteArray {
        val out = ByteArray(size * size * size * 4)
        for (i in 0 until size * size * size) {
            for (ch in 0..2) out[i * 4 + ch] = to8(data[i * 3 + ch]).toByte()
            out[i * 4 + 3] = -1
        }
        return out
    }

    /** RGBA8 texels for a 2D texture holding the blue slices as tiles, [Tiles.cols] across. */
    fun texelsTiled(): ByteArray {
        val t = Tiles(size)
        val out = ByteArray(t.width * t.height * 4)
        for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
            val x = (b % t.cols) * size + r
            val y = (b / t.cols) * size + g
            val o = (y * t.width + x) * 4
            for (ch in 0..2) out[o + ch] = to8(at(r, g, b, ch)).toByte()
            out[o + 3] = -1
        }
        return out
    }

    /** The tiled layout of a [size]-point table in a 2D texture. */
    class Tiles(val size: Int) {
        val cols = ceil(sqrt(size.toDouble())).toInt()
        val rows = (size + cols - 1) / cols
        val width = cols * size
        val height = rows * size
    }

    companion object {
        const val MIN_SIZE = 2
        const val MAX_SIZE = 65   // 65 points: ~3 MB a table; larger ones are refused (#167)

        private fun to8(v: Float) = (v.coerceIn(0f, 1f) * 255f).roundToInt()
        private fun to10(v: Float) = (v.coerceIn(0f, 1f) * 1023f).roundToInt()

        /** A table made from a function of (r, g, b) in 0..1 that fills an RGB out array. */
        fun of(name: String, size: Int, f: (Double, Double, Double, DoubleArray) -> Unit): Lut {
            val data = FloatArray(size * size * size * 3)
            val o = DoubleArray(3)
            var i = 0
            for (b in 0 until size) for (g in 0 until size) for (r in 0 until size) {
                f(r / (size - 1.0), g / (size - 1.0), b / (size - 1.0), o)
                for (ch in 0..2) data[i++] = o[ch].toFloat()
            }
            return Lut(name, size, data)
        }

        /** A per-channel 1D curve ([curve] values per channel, interleaved RGB, evenly spaced over
         *  0..1) as a 3D table of [size] points: exact at every grid point, linear in between. */
        fun from1d(name: String, curve: FloatArray, size: Int = 65): Lut {
            val n = curve.size / 3
            require(n >= 2 && curve.size == n * 3) { "1D LUT data" }
            fun c(v: Double, ch: Int): Double {
                val p = v * (n - 1)
                val i = minOf(floor(p).toInt(), n - 2)
                val f = p - i
                return curve[i * 3 + ch] * (1 - f) + curve[(i + 1) * 3 + ch] * f
            }
            return of(name, size) { r, g, b, o ->
                o[0] = c(r, 0); o[1] = c(g, 1); o[2] = c(b, 2)
            }
        }
    }
}
