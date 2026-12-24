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
