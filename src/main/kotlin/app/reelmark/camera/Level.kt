package app.reelmark.camera

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.sqrt

/** The level (the person's request, 0.4.0): how far the picture is turned from the horizon (roll)
 *  and tipped forward or back (tilt), from the gravity sensor, as the screen is turned. Drawn on
 *  the picture in the style chosen in Settings, in the accent colour when level. Pure; tested. */
object Level {
    enum class Style(val key: String, val title: String) {
        OFF("off", "Off"),
        HORIZON("horizon", "Horizon line"),
        HORIZON_TILT("horizon_tilt", "Horizon line and tilt"),
        BUBBLE("bubble", "Bubble"),
        TICKS("ticks", "Edge marks");

        companion object {
            fun of(k: String?) = entries.firstOrNull { it.key == k } ?: HORIZON
        }
    }

    /** Within this many degrees, the picture counts as level. */
    const val LEVEL_DEG = 1f

    /** [a] degrees folded into -180..180. */
    fun wrap180(a: Float): Float {
        var x = a % 360f
        if (x > 180f) x -= 360f
        if (x <= -180f) x += 360f
        return x
    }

    /** [a] degrees folded into -90..90 (1.2.0, #480): a horizon line has no direction, so a roll
     *  and the same roll plus 180 are the same line. */
    fun wrap90(a: Float): Float {
        var x = wrap180(a)
        if (x > 90f) x -= 180f
        if (x <= -90f) x += 180f
        return x
    }

    /** The roll to draw with inside the labels' turned canvas (1.2.0, #480), so the line on the
     *  screen is the world's horizon at every moment: [screenRoll] is the roll against the screen
     *  ([roll] with the display rotation only), [turnDeg] the turn the canvas is drawn with now
     *  (GlyphTurn.deg, animated, not its target: measured against the target and drawn in the
     *  animated turn, the line was off by the turn still to go, and a quarter change swung it), and
     *  the picture box may be turned 180 degrees ([host180], Flip) or mirrored ([hostMirror], a front
     *  lens shown unmirrored), which the drawing undoes (a mirror tilted the horizon the wrong way).
     *  The line drawn at -result in the turned canvas then lies at -[screenRoll] on the screen, and
     *  the bubble's offset keeps its side. Pure; unit-tested. */
    fun drawRoll(screenRoll: Float, turnDeg: Float, host180: Boolean, hostMirror: Boolean): Float = wrap180(when {
        !host180 && !hostMirror -> screenRoll + turnDeg
        host180 && !hostMirror -> screenRoll + turnDeg + 180f
        !host180 -> -180f - screenRoll + turnDeg
        else -> turnDeg - screenRoll
    })

    /** Where a line drawn at angle [theta] in the turned canvas lies on the screen (degrees, y down):
     *  the turn [turnDeg], then the picture box's mirror and 180-degree turn. For checks. */
    fun onScreenAngle(theta: Float, turnDeg: Float, host180: Boolean, hostMirror: Boolean): Float {
        var a = theta + turnDeg
        if (hostMirror) a = 180f - a
        if (host180) a += 180f
        return wrap180(a)
    }

    /** Gravity smoothed in the phone's own axes (1.2.0, #480): smoothing the roll after its quarter
     *  was chosen swung the line through the angles in between at every quarter change; the
     *  vector doesn't jump when the screen or the labels turn. Not thread-safe: the sensor and the
     *  drawing both run on the UI thread. */
    class Gravity {
        var x = 0f
            private set
        var y = 0f
            private set
        var z = 0f
            private set
        var known = false
            private set

        fun add(gx: Float, gy: Float, gz: Float, k: Float = 0.3f) {
            if (!known) {
                x = gx; y = gy; z = gz
                known = true
                return
            }
            x += (gx - x) * k
            y += (gy - y) * k
            z += (gz - z) * k
        }

        fun reset() {
            known = false
        }
    }

    /** Gravity ([gx], [gy] in the phone's own axes) as the screen shows it, for the display
     *  rotation [rotation] (0-3, quarter turns): x to the right of the screen, y down it. */
    fun onScreen(gx: Float, gy: Float, rotation: Int): Pair<Float, Float> = when (rotation and 3) {
        1 -> -gy to gx
        2 -> -gx to -gy
        3 -> gy to -gx
        else -> gx to gy
    }

    /** The roll, in degrees: 0 when the screen's bottom edge is level, positive when the picture
     *  is turned clockwise. */
    fun roll(gx: Float, gy: Float, rotation: Int): Float {
        val (sx, sy) = onScreen(gx, gy, rotation)
        return Math.toDegrees(atan2(sx.toDouble(), sy.toDouble())).toFloat()
    }

    /** The quarter (0-3) the person sees the screen in: the display rotation [displayRot] and the
     *  labels' turn [turnDeg] (GlyphTurn: what the screen didn't turn with the phone) together, so
     *  with the screen locked upright and the phone sideways the horizon is the person's (1.1.4,
     *  #435: it read ~90 degrees and never level). */
    fun personRotation(displayRot: Int, turnDeg: Float): Int {
        val deg = (displayRot and 3) * 90 + Math.round(turnDeg / 90f) * 90
        return (((deg / 90) % 4) + 4) % 4
    }

    /** The tilt, in degrees: 0 when the phone stands upright, positive when its top leans back. */
    fun tilt(gx: Float, gy: Float, gz: Float): Float =
            Math.toDegrees(atan2(gz.toDouble(), sqrt((gx * gx + gy * gy).toDouble()))).toFloat()

    fun isLevel(deg: Float) = abs(deg) < LEVEL_DEG

    /** The phone lies (nearly) flat: the roll means nothing then, and the level shows only tilt. */
    fun flat(tiltDeg: Float) = abs(tiltDeg) > 70f
}
