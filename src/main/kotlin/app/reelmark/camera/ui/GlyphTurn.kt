package app.reelmark.camera.ui

/** Labels and icons that turn in place with the phone (1.1.2, #413): when the screen stays upright
 *  (auto-rotate off) and the phone is held sideways, the camera screen's icons, readouts, tab
 *  labels and toasts turn a quarter so they read upright to the person; the layout stays. [deg]
 *  is the turn drawn now (clockwise degrees on the canvas), animated by the activity. */
object GlyphTurn {
    @Volatile var deg = 0f

    /** The turn the glyphs need: the phone turned [deviceDeg] clockwise from upright (-1: not
     *  known), the screen's content turned [displayDeg] by the system to follow it; what is left
     *  over is turned back, as a quarter turn (0, 90, 180 or -90). */
    fun target(deviceDeg: Int, displayDeg: Int, screenFollows: Boolean = false): Float {
        // the screen turns with the phone itself (auto-rotate on, nothing locked): the labels stay
        // level; turning them too swung them a quarter and back on every turn (1.1.4, #433)
        if (deviceDeg < 0 || screenFollows) return 0f
        val m = (((deviceDeg + displayDeg) % 360) + 360) % 360
        return when (m) {
            90 -> -90f
            180 -> 180f
            270 -> 90f
            else -> 0f
        }
    }

    /** The way to animate from [from] to [to]: the shorter way round (to, or to plus or less 360). */
    fun shortest(from: Float, to: Float): Float {
        var d = (to - from) % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return from + d
    }

    /** Whether a turn of [deg] is nearer a quarter than level: a box's sides swap (1.1.3, #418). */
    fun quarter(deg: Float): Boolean {
        val r = ((deg % 180f) + 180f) % 180f
        return r in 45f..135f
    }

    /** The box content of a [w] x [h] view is drawn in, turned by [deg]: the sides swapped for a
     *  quarter turn, so the content lays itself out upright to the person (a card stacks, a meter
     *  stands up) instead of shrinking. Pure; unit-tested. */
    fun box(w: Float, h: Float, deg: Float): FloatArray = if (quarter(deg)) floatArrayOf(h, w) else floatArrayOf(w, h)

    /** Draws a view's content turned in place with the phone (#418): [draw] gets the box to lay out
     *  in (see [box]), its origin at the box's corner, already turned. */
    inline fun withTurn(c: android.graphics.Canvas, w: Float, h: Float, draw: (bw: Float, bh: Float) -> Unit) {
        val g = deg
        if (g == 0f) {
            draw(w, h)
            return
        }
        val b = box(w, h, g)
        c.save()
        c.rotate(g, w / 2, h / 2)
        c.translate((w - b[0]) / 2, (h - b[1]) / 2)
        draw(b[0], b[1])
        c.restore()
    }

    /** How far content of [w] x [h] must shrink to fit its own box when turned by [deg]. */
    fun fitScale(w: Float, h: Float, deg: Float): Float {
        if (w <= 0f || h <= 0f) return 1f
        val r = Math.toRadians(deg.toDouble())
        val c = kotlin.math.abs(Math.cos(r)).toFloat()
        val s = kotlin.math.abs(Math.sin(r)).toFloat()
        // the turned box's size against the box itself
        val tw = w * c + h * s
        val th = w * s + h * c
        return minOf(1f, w / tw, h / th)
    }
}
