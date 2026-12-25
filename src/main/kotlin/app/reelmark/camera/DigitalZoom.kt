package app.reelmark.camera

import kotlin.math.roundToInt

/** Reelmark's own zoom (1.3.0, #498): where the lens itself can't zoom (the engine leaves a phone's physical
 *  lenses without zoom unless the camera takes a crop region for them, and some lenses list 1.0x to 1.0x),
 *  the picture is cropped in Reelmark's GPU pipeline and on saving: the preview, takes, photos and stills
 *  alike. Up to [MAX], in [STEP] steps; back to 1x for a new lens. A direct take (camera to encoder) can't be
 *  cropped, so none is made while zoomed. */
object DigitalZoom {
    const val MAX = 4f
    const val STEP = 0.1f

    /** The zoom now (1 = none). */
    @Volatile var factor = 1f
        private set

    val on: Boolean get() = factor > 1.001f

    /** Sets the zoom, kept to a step in 1..[MAX]; returns what it is now. */
    fun set(f: Float): Float {
        factor = clamp(f)
        return factor
    }

    fun reset() {
        factor = 1f
    }

    /** [f] kept to a step in 1..[MAX]. Pure; unit-tested. */
    fun clamp(f: Float): Float = ((f / STEP).roundToInt() * STEP).coerceIn(1f, MAX)

    /** The panel's ruler: every step from 1x to [MAX]. Pure; unit-tested. */
    fun steps(): FloatArray = FloatArray(((MAX - 1f) / STEP).roundToInt() + 1) { 1f + it * STEP }
}
