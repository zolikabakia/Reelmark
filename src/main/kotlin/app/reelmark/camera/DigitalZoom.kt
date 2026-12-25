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

    /** What a zoom asked for by the volume key, a pinch or the panel drives (1.3.2, #505, #508). */
    enum class Way { CAMERA, CROP, NONE }

    /** The lens's own zoom where it has one; else Reelmark's crop, except in slow motion, whose take comes straight
     *  from the camera uncropped (so a crop would change only the preview, #508). Pure; unit-tested. */
    fun way(cameraCanZoom: Boolean, slowMotion: Boolean): Way = when {
        cameraCanZoom -> Way.CAMERA
        slowMotion -> Way.NONE
        else -> Way.CROP
    }

    /** One volume key press of Reelmark's zoom (1.3.2, #505). */
    const val KEY_STEP = 0.2f

    /** The zoom after a volume key press ([dir] +1 or -1) from [f]. Pure; unit-tested. */
    fun keyStep(f: Float, dir: Int): Float = clamp(f + dir * KEY_STEP)

    /** Where a point ([x], [y]) of a [w] x [h] view showing the picture zoomed by [zoom] lies in the camera's whole
     *  frame, in the same view's pixels: the centre plus the distance from it over the zoom (1.3.2, #507: a tap is
     *  focused and metered where it lands on the zoomed picture). Pure; unit-tested. */
    fun toFrame(x: Float, y: Float, w: Float, h: Float, zoom: Float): FloatArray {
        val z = maxOf(1f, zoom)
        return floatArrayOf(w / 2 + (x - w / 2) / z, h / 2 + (y - h / 2) / z)
    }

    /** A touch from ([downX], [downY]) to ([upX], [upY]) on a [w] x [h] view showing the picture zoomed by [zoom]: a
     *  swipe (null) when it moved more than [tol] on the screen, else where its end lies on the whole frame, for the
     *  focus (1.3.3, #516: 1.3.2 mapped every point, so at 4x a swipe four times as long still counted as a tap).
     *  Pure; unit-tested. */
    fun tapPoint(downX: Float, downY: Float, upX: Float, upY: Float, w: Float, h: Float, zoom: Float, tol: Float): FloatArray? {
        val dx = upX - downX
        val dy = upY - downY
        if (dx * dx + dy * dy > tol * tol) return null
        return toFrame(upX, upY, w, h, zoom)
    }

    /** The panel's ruler: every step from 1x to [MAX]. Pure; unit-tested. */
    fun steps(): FloatArray = FloatArray(((MAX - 1f) / STEP).roundToInt() + 1) { 1f + it * STEP }
}
