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

    /** Where the level's parts go (1.2.1, #482, #483), in the picture box's own coordinates (the
     *  overlay is drawn inside the box, which Flip turns 180 degrees and the front lens's mirror
     *  flips): [line] the horizon's direction, [u] the person's horizontal (the labels' turn) and [v]
     *  their down, all unit vectors (x right, y down); [raised] how far the person's horizontal tips
     *  up to the right (-1..1, the bubble's side); [offLevel] the horizon in the picture against the
     *  person's horizontal, -90..90 degrees (0: level). */
    class Geometry(val line: FloatArray, val u: FloatArray, val v: FloatArray, val raised: Float, val offLevel: Float)

    private fun dir(deg: Float): FloatArray {
        val a = Math.toRadians(deg.toDouble())
        return floatArrayOf(kotlin.math.cos(a).toFloat(), kotlin.math.sin(a).toFloat())
    }

    /** A screen direction as the picture box draws it (#483): its Flip (a half turn) and mirror undone. */
    fun toBox(x: Float, y: Float, flip: Boolean, mirror: Boolean): FloatArray {
        var a = x
        var b = y
        if (flip) { a = -a; b = -b }
        if (mirror) a = -a
        return floatArrayOf(a, b)
    }

    /** An angle drawn in the picture box, as it lies on the screen (degrees, y down). */
    fun boxToScreen(deg: Float, flip: Boolean, mirror: Boolean): Float {
        var a = deg
        if (mirror) a = 180f - a
        if (flip) a += 180f
        return wrap180(a)
    }

    /** The level for gravity ([gx], [gy], in the phone's own axes), the display rotation
     *  [displayRot], the labels' turn drawn now [turnDeg] and the picture box's [flip] and [mirror]
     *  (1.2.1, #482, #483). The horizon is where the world's level lies in the camera's picture:
     *  turning the phone counter-clockwise by a (gx > 0) turns the world clockwise in the picture, so
     *  the line lies at +roll in the picture's own frame (1.2.0 drew it at -roll, turning with the
     *  phone), and it is drawn in the box like the picture itself, so it follows Flip and the mirror
     *  as the picture does. The bubble and the tilt bar are about the phone, not the picture: the
     *  raised side and the lean back are worked out on the screen and drawn through Flip and the
     *  mirror undone (1.2.0 left the bubble on the wrong side mirrored and the tilt bar upside down
     *  with Flip). Pure; unit-tested against a physical model. */
    fun geometry(gx: Float, gy: Float, displayRot: Int, turnDeg: Float, flip: Boolean, mirror: Boolean): Geometry {
        val s = roll(gx, gy, displayRot)   // the world's horizon in the picture, as the screen shows it
        val line = dir(s)
        val uScreen = dir(turnDeg)
        val vScreen = dir(turnDeg + 90f)
        val u = toBox(uScreen[0], uScreen[1], flip, mirror)
        val v = toBox(vScreen[0], vScreen[1], flip, mirror)
        // world-up on the screen is the horizon's normal pointing up: (sin s, -cos s); along u
        val raised = kotlin.math.sin(Math.toRadians((s - turnDeg).toDouble())).toFloat()
        val off = wrap90(boxToScreen(s, flip, mirror) - turnDeg)
        return Geometry(line, u, v, raised, off)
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
