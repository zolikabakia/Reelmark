package app.reelmark.camera

import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** HDR by exposure fusion (#273): differently exposed frames of one scene blended pixel by pixel,
 *  each weighted by how well exposed and how colourful it is there (after Mertens, Kautz and Van
 *  Reeth). Two bands, so a 12 MP picture needs no full pyramids and shows no halos:
 *  - the broad brightness: each frame's mean colour on a coarse grid (every [STEP] pixels),
 *    blended with weights that are blurred so they change smoothly;
 *  - the detail (each pixel less its frame's broad brightness), blended with each pixel's own
 *    weight, so edges come from the frame that shows them best.
 *  The single-band version (one blurred weight map for everything, as the person's other app
 *  does) left a bright halo around a high-contrast object on the emulator's test scene: the
 *  version tried offline on the same four frames (build/r16_hdrproto.py) has none.
 *  Assumes a steady camera: the frames are not aligned. Plain Kotlin, unit-tested; ARGB ints.
 *
 *  0.5.2 (real-phone run 3: a 4-frame HDR at 4624x3472 hadn't finished after 60 s): the
 *  well-exposedness comes from a 256-entry table (the channels are 8-bit) instead of three exp()
 *  a pixel and frame, the grid is interpolated once per row instead of six times a pixel and frame,
 *  and rows can be fused on several threads ([fuseRow] keeps no state between calls). */
object ExposureFusion {
    const val STEP = 16

    /** A frame's pixel at (x, y), ARGB: a plain interface, so no pixel is boxed (0.5.2: a
     *  generic lambda took 2 s of a 16 MP HDR on the emulator just for that). */
    fun interface PixelAt {
        fun at(x: Int, y: Int): Int
    }

    /** What the rows are blended with: the blended broad brightness and each frame's own, on
     *  the grid, and where each pixel falls between the grid's cell centres. */
    class Plan(val w: Int, val h: Int, val sw: Int, val sh: Int, val base: FloatArray, val means: List<FloatArray>,
               internal val x0: IntArray, internal val x1: IntArray, internal val tx: FloatArray, val step: Int)

    private fun wellExposed(c: Float): Float = exp(-((c - 0.5f) * (c - 0.5f)) / (2 * 0.2f * 0.2f))

    /** [wellExposed] of each 8-bit channel value (0.5.2). */
    private val WELL = FloatArray(256) { wellExposed(it / 255f) }

    private fun blur(src0: FloatArray, sw: Int, sh: Int): FloatArray {
        var src = src0
        repeat(2) {
            val dst = FloatArray(src.size)
            for (sy in 0 until sh) for (sx in 0 until sw) {
                var acc = 0f
                var n = 0
                for (dy in -2..2) for (dx in -2..2) {
                    val x = sx + dx
                    val y = sy + dy
                    if (x in 0 until sw && y in 0 until sh) {
                        acc += src[y * sw + x]
                        n++
                    }
                }
                dst[sy * sw + sx] = acc / n
            }
            src = dst
        }
        return src
    }

    /** Works out the grid for [frames] of [w] x [h], each read through its pixel function (x, y
     *  -> ARGB), sampled every [sample] pixels inside each cell. */
    fun plan(w: Int, h: Int, frames: List<PixelAt>, step: Int = STEP, sample: Int = 4): Plan {
        val sw = maxOf(1, (w + step - 1) / step)
        val sh = maxOf(1, (h + step - 1) / step)
        val means = ArrayList<FloatArray>()
        val weights = ArrayList<FloatArray>()
        for (px in frames) {
            val m = FloatArray(sw * sh * 3)
            val wt = FloatArray(sw * sh)
            for (cy in 0 until sh) for (cx in 0 until sw) {
                var r = 0f
                var g = 0f
                var b = 0f
                var n = 0
                var y = cy * step + sample / 2
                while (y < minOf(h, (cy + 1) * step)) {
                    var x = cx * step + sample / 2
                    while (x < minOf(w, (cx + 1) * step)) {
                        val p = px.at(x, y)
                        r += (p shr 16 and 0xFF)
                        g += (p shr 8 and 0xFF)
                        b += (p and 0xFF)
                        n++
                        x += sample
                    }
                    y += sample
                }
                if (n == 0) {
                    val p = px.at(minOf(cx * step, w - 1), minOf(cy * step, h - 1))
                    r = (p shr 16 and 0xFF).toFloat(); g = (p shr 8 and 0xFF).toFloat(); b = (p and 0xFF).toFloat(); n = 1
                }
                val i = cy * sw + cx
                r /= n * 255f; g /= n * 255f; b /= n * 255f
                m[i * 3] = r; m[i * 3 + 1] = g; m[i * 3 + 2] = b
                val mu = (r + g + b) / 3
                val sat = sqrt(((r - mu) * (r - mu) + (g - mu) * (g - mu) + (b - mu) * (b - mu)) / 3)
                wt[i] = (sat + 0.05f) * wellExposed(r) * wellExposed(g) * wellExposed(b)
            }
            means += m
            weights += blur(wt, sw, sh)
        }
        val base = FloatArray(sw * sh * 3)
        for (i in 0 until sw * sh) {
            var sum = 1e-6f
            for (k in frames.indices) sum += weights[k][i]
            for (c in 0..2) {
                var acc = 0f
                for (k in frames.indices) acc += weights[k][i] * means[k][i * 3 + c]
                base[i * 3 + c] = acc / sum
            }
        }
        // where each column falls between the cell centres
        val x0 = IntArray(w)
        val x1 = IntArray(w)
        val tx = FloatArray(w)
        for (x in 0 until w) {
            val f = ((x + 0.5f) / step - 0.5f).coerceIn(0f, (sw - 1).toFloat())
            x0[x] = f.toInt()
            x1[x] = minOf(x0[x] + 1, sw - 1)
            tx[x] = f - x0[x]
        }
        return Plan(w, h, sw, sh, base, means, x0, x1, tx, step)
    }

    /** One grid row at image row [y]: the grid interpolated between its two nearest rows, [sw] x 3. */
    private fun gridRow(g: FloatArray, y0: Int, y1: Int, ty: Float, sw: Int, out: FloatArray) {
        val a = y0 * sw * 3
        val b = y1 * sw * 3
        for (i in 0 until sw * 3) out[i] = g[a + i] * (1 - ty) + g[b + i] * ty
    }

    /** Blends row [y] of the frames ([rows], one per frame) into [out]. Keeps no state between
     *  calls, so rows can be fused on several threads at once. */
    fun fuseRow(y: Int, rowList: List<IntArray>, p: Plan, out: IntArray) {
        val rows = rowList.toTypedArray()
        val n = rows.size
        val fy = ((y + 0.5f) / p.step - 0.5f).coerceIn(0f, (p.sh - 1).toFloat())
        val y0 = fy.toInt()
        val y1 = minOf(y0 + 1, p.sh - 1)
        val ty = fy - y0
        val sw = p.sw
        val baseRow = FloatArray(sw * 3)
        gridRow(p.base, y0, y1, ty, sw, baseRow)
        val meanRows = Array(n) { k -> FloatArray(sw * 3).also { gridRow(p.means[k], y0, y1, ty, sw, it) } }
        val well = WELL
        val x0s = p.x0
        val x1s = p.x1
        val txs = p.tx
        for (x in 0 until p.w) {
            val i0 = x0s[x] * 3
            val i1 = x1s[x] * 3
            val t = txs[x]
            val u = 1 - t
            var den = 0f
            var dr = 0f
            var dg = 0f
            var db = 0f
            for (k in 0 until n) {
                val v = rows[k][x]
                val ir = v shr 16 and 0xFF
                val ig = v shr 8 and 0xFF
                val ib = v and 0xFF
                val r = ir / 255f
                val g = ig / 255f
                val b = ib / 255f
                val mu = (r + g + b) / 3
                val sd = sqrt(((r - mu) * (r - mu) + (g - mu) * (g - mu) + (b - mu) * (b - mu)) / 3)
                val fw = well[ir] * well[ig] * well[ib] * (sd + 0.05f) + 1e-6f
                val m = meanRows[k]
                dr += fw * (r - (m[i0] * u + m[i1] * t))
                dg += fw * (g - (m[i0 + 1] * u + m[i1 + 1] * t))
                db += fw * (b - (m[i0 + 2] * u + m[i1 + 2] * t))
                den += fw
            }
            val br = baseRow[i0] * u + baseRow[i1] * t
            val bg = baseRow[i0 + 1] * u + baseRow[i1 + 1] * t
            val bb = baseRow[i0 + 2] * u + baseRow[i1 + 2] * t
            out[x] = (0xFF shl 24) or (ch(br, dr / den) shl 16) or (ch(bg, dg / den) shl 8) or ch(bb, db / den)
        }
    }

    private fun ch(base: Float, d: Float) = ((base + d) * 255f).roundToInt().coerceIn(0, 255)

    /** Fuses whole frames of [w] x [h] ARGB pixels (the same size); null when they differ. */
    fun fuse(frames: List<IntArray>, w: Int, h: Int, step: Int = STEP): IntArray? {
        if (frames.isEmpty() || frames.any { it.size != w * h }) return null
        val p = plan(w, h, frames.map { f -> PixelAt { x, y -> f[y * w + x] } }, step)
        val out = IntArray(w * h)
        val row = IntArray(w)
        for (y in 0 until h) {
            fuseRow(y, frames.map { f -> f.copyOfRange(y * w, (y + 1) * w) }, p, row)
            System.arraycopy(row, 0, out, y * w, w)
        }
        return out
    }
}
