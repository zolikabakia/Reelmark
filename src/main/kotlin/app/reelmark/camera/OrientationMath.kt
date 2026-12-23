package app.reelmark.camera

import kotlin.math.abs

/** Which quarter turn (0, 90, 180, 270) the phone is held in, from the motion sensor's degrees,
 *  with hysteresis. Plain Kotlin, unit-tested (#76).
 */
internal object OrientationMath {
    /** How far (degrees) the reading may move from the current quarter before it changes. */
    const val KEEP = 55

    /** The quarter after a reading of [deg] (0..359) when the current one is [prev] (-1 = not
     *  known yet). The current quarter is kept while the reading is within [KEEP] degrees of it;
     *  otherwise the nearest quarter is taken, however far away (a flip from one landscape side
     *  to the other included). */
    fun next(prev: Int, deg: Int): Int {
        val d = ((deg % 360) + 360) % 360
        if (prev >= 0 && abs(((d - prev + 540) % 360) - 180) <= KEEP)
            return prev
        return ((d + 45) / 90 % 4) * 90
    }
}
