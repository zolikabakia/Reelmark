package app.reelmark.camera

/** What a tap and a long press on the picture do (the person's request, 0.4.0; more actions and
 *  the hold time in 0.5.0): each is a setting, and touch on the picture can be turned off
 *  altogether. A long press locks focus and exposure (AE/AF lock); a tap, or another long press,
 *  releases it. Without a tap the camera's continuous autofocus follows the subject by itself.
 *  Pure; unit-tested. */
object TouchRules {
    enum class Tap(val key: String, val title: String) {
        OFF("off", "Nothing"),
        FOCUS("focus", "Focus there"),
        FOCUS_EXPOSURE("focus_exposure", "Focus and expose there"),
        SHUTTER("shutter", "Record / take a picture"),
        HIDE_UI("hide_ui", "Hide or show the controls"),
        EXPOSURE("exposure", "Exposure: upper half brighter, lower half darker (half a stop)");

        companion object {
            fun of(k: String?) = entries.firstOrNull { it.key == k } ?: FOCUS_EXPOSURE
        }
    }

    enum class Hold(val key: String, val title: String) {
        OFF("off", "Nothing"),
        LOCK("lock", "Lock focus and exposure (AE/AF lock)"),
        SHUTTER("shutter", "Record / take a picture"),
        FOCUS("focus", "Focus there"),
        HIDE_UI("hide_ui", "Hide or show the controls"),
        RESET("reset", "Everything back to automatic");

        companion object {
            fun of(k: String?) = entries.firstOrNull { it.key == k } ?: LOCK
        }
    }

    /** A double tap on the picture (0.5.1). */
    enum class DoubleTap(val key: String, val title: String) {
        OFF("off", "Nothing"),
        AUTOFOCUS("autofocus", "Back to continuous autofocus (ends an AE/AF lock)");

        companion object {
            fun of(k: String?) = entries.firstOrNull { it.key == k } ?: AUTOFOCUS
        }
    }

    enum class Act { NOTHING, FOCUS, LOCK, UNLOCK, SHUTTER, HIDE_UI, EV_UP, EV_DOWN, RESET, AUTOFOCUS }

    /** A double tap on the picture: back to continuous autofocus, also from an AE/AF lock. */
    fun doubleTap(touchOn: Boolean, d: DoubleTap): Act =
            if (touchOn && d == DoubleTap.AUTOFOCUS) Act.AUTOFOCUS else Act.NOTHING

    /** Whether a tap at ([x], [y]) in a [w] x [h] picture is in the person's upper half (1.1.4,
     *  #436): with the labels turned ([turnDeg], the screen kept upright, the phone sideways) the
     *  person's top is the screen's left (-90), right (90) or bottom (180). Pure; unit-tested. */
    fun upperHalf(x: Float, y: Float, w: Float, h: Float, turnDeg: Float): Boolean = when (Math.round(turnDeg / 90f) * 90) {
        -90, 270 -> x < w / 2
        90, -270 -> x > w / 2
        180, -180 -> y > h / 2
        else -> y < h / 2
    }

    /** A tap at ([x], [y]) in the engine's camera view's own coordinates, in the picture box's
     *  (1.1.6, #454): the view ([viewW] x [viewH]) sits at ([left], [top]) in the box, scaled up,
     *  centred and cropped, and may be turned 180 degrees ([rotationDeg], Flip) or mirrored
     *  ([scaleX] < 0, a front lens shown unmirrored); both about its centre. Pure; unit-tested. */
    fun boxPoint(x: Float, y: Float, viewW: Float, viewH: Float, left: Float, top: Float, rotationDeg: Float, scaleX: Float): FloatArray {
        var px = x
        var py = y
        if (scaleX < 0) px = viewW - px
        if (Math.round(((rotationDeg % 360f) + 360f) % 360f) == 180) {
            px = viewW - px
            py = viewH - py
        }
        return floatArrayOf(left + px, top + py)
    }

    /** A view's place and transform, as the tap needs it (1.1.7, #461). */
    data class Geom(val w: Float, val h: Float, val left: Float, val top: Float, val rotation: Float, val scaleX: Float) {
        companion object {
            fun of(v: android.view.View) = Geom(v.width.toFloat(), v.height.toFloat(), v.left.toFloat(), v.top.toFloat(), v.rotation, v.scaleX)
        }
    }

    /** The call site's rule (1.1.7, #461): whether a tap at ([x], [y]) in the camera [view]'s own
     *  coordinates is in the person's upper half of the picture box [host]. The view's place and
     *  size come from the view; Flip (a 180-degree turn) and the front lens's mirror from the host,
     *  where Settings sets them (the view's own are always 0 and 1, so #454 read nothing: Android
     *  hands the view the tap already undone through the host's turn, and the person's top stayed
     *  swapped with Flip on). The view is centred in the host, so its centre is the host's.
     *  Pure; unit-tested. */
    fun tapIsUpper(x: Float, y: Float, view: Geom, host: Geom, turnDeg: Float): Boolean {
        val p = boxPoint(x, y, view.w, view.h, view.left, view.top, host.rotation, host.scaleX)
        return upperHalf(p[0], p[1], host.w, host.h, turnDeg)
    }

    /** A tap on the picture; [upperHalf]: it was in the picture's upper half. */
    fun tap(touchOn: Boolean, tap: Tap, locked: Boolean, upperHalf: Boolean = true): Act = when {
        !touchOn -> Act.NOTHING
        locked -> Act.UNLOCK
        else -> when (tap) {
            Tap.OFF -> Act.NOTHING
            Tap.FOCUS, Tap.FOCUS_EXPOSURE -> Act.FOCUS
            Tap.SHUTTER -> Act.SHUTTER
            Tap.HIDE_UI -> Act.HIDE_UI
            Tap.EXPOSURE -> if (upperHalf) Act.EV_UP else Act.EV_DOWN
        }
    }

    /** A long press on the picture. */
    fun hold(touchOn: Boolean, hold: Hold, locked: Boolean): Act = when {
        !touchOn || hold == Hold.OFF -> Act.NOTHING
        locked -> Act.UNLOCK
        else -> when (hold) {
            Hold.LOCK -> Act.LOCK
            Hold.SHUTTER -> Act.SHUTTER
            Hold.FOCUS -> Act.FOCUS
            Hold.HIDE_UI -> Act.HIDE_UI
            Hold.RESET -> Act.RESET
            Hold.OFF -> Act.NOTHING
        }
    }

    /** The long-press time choices, ms (the hold for AE/AF lock and the other long-press actions). */
    val HOLD_MS = intArrayOf(250, 400, 500, 750, 1000, 1500)

    /** Exposure compensation steps that make half a stop, for a camera with [stepEv] per step. */
    fun halfStopSteps(stepEv: Float): Int = maxOf(1, Math.round(0.5f / maxOf(0.01f, stepEv)))
}
