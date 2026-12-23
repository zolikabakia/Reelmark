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
 *  Assumes a steady camera: the frames are not aligned. Plain Kotlin, unit-tested; ARGB ints. */
object ExposureFusion {
    const val STEP = 16

    /** What the rows are blended with: the blended broad brightness and each frame's own, on
     *  the grid, and where each pixel falls between the grid's cell centres. */
    class Plan(val w: Int, val h: Int, val sw: Int, val sh: Int, val base: FloatArray, val means: List<FloatArray>,
               internal val x0: IntArray, internal val x1: IntArray, internal val tx: FloatArray, val step: Int)

    private fun wellExposed(c: Float): Float = exp(-((c - 0.5f) * (c - 0.5f)) / (2 * 0.2f * 0.2f))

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
    fun plan(w: Int, h: Int, frames: List<(Int, Int) -> Int>, step: Int = STEP, sample: Int = 4): Plan {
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
                        val p = px(x, y)
                        r += (p shr 16 and 0xFF)
                        g += (p shr 8 and 0xFF)
                        b += (p and 0xFF)
                        n++
                        x += sample
                    }
                    y += sample
                }
                if (n == 0) {
                    val p = px(minOf(cx * step, w - 1), minOf(cy * step, h - 1))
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

    /** Blends row [y] of the frames ([rows], one per frame) into [out]. */
    fun fuseRow(y: Int, rows: List<IntArray>, p: Plan, out: IntArray) {
        val n = rows.size
        val fy = ((y + 0.5f) / p.step - 0.5f).coerceIn(0f, (p.sh - 1).toFloat())
        val y0 = fy.toInt()
        val y1 = minOf(y0 + 1, p.sh - 1)
        val ty = fy - y0
        val sw = p.sw
        fun up(g: FloatArray, x: Int, c: Int): Float {
            val a = g[(y0 * sw + p.x0[x]) * 3 + c] * (1 - p.tx[x]) + g[(y0 * sw + p.x1[x]) * 3 + c] * p.tx[x]
            val b = g[(y1 * sw + p.x0[x]) * 3 + c] * (1 - p.tx[x]) + g[(y1 * sw + p.x1[x]) * 3 + c] * p.tx[x]
            return a * (1 - ty) + b * ty
        }
        val px = FloatArray(3)
        for (x in 0 until p.w) {
            var den = 0f
            var dr = 0f
            var dg = 0f
            var db = 0f
            for (k in 0 until n) {
                val v = rows[k][x]
                px[0] = (v shr 16 and 0xFF) / 255f
                px[1] = (v shr 8 and 0xFF) / 255f
                px[2] = (v and 0xFF) / 255f
                val mu = (px[0] + px[1] + px[2]) / 3
                val sd = sqrt(((px[0] - mu) * (px[0] - mu) + (px[1] - mu) * (px[1] - mu) + (px[2] - mu) * (px[2] - mu)) / 3)
                val fw = wellExposed(px[0]) * wellExposed(px[1]) * wellExposed(px[2]) * (sd + 0.05f) + 1e-6f
                val m = p.means[k]
                dr += fw * (px[0] - up(m, x, 0))
                dg += fw * (px[1] - up(m, x, 1))
                db += fw * (px[2] - up(m, x, 2))
                den += fw
            }
            fun ch(base: Float, d: Float) = ((base + d / den) * 255f).roundToInt().coerceIn(0, 255)
            out[x] = (0xFF shl 24) or (ch(up(p.base, x, 0), dr) shl 16) or (ch(up(p.base, x, 1), dg) shl 8) or ch(up(p.base, x, 2), db)
        }
    }

    /** Fuses whole frames of [w] x [h] ARGB pixels (the same size); null when they differ. */
    fun fuse(frames: List<IntArray>, w: Int, h: Int, step: Int = STEP): IntArray? {
        if (frames.isEmpty() || frames.any { it.size != w * h }) return null
        val p = plan(w, h, frames.map { f -> { x: Int, y: Int -> f[y * w + x] } }, step)
        val out = IntArray(w * h)
        val row = IntArray(w)
        for (y in 0 until h) {
            fuseRow(y, frames.map { f -> f.copyOfRange(y * w, (y + 1) * w) }, p, row)
            System.arraycopy(row, 0, out, y * w, w)
        }
        return out
    }
}
