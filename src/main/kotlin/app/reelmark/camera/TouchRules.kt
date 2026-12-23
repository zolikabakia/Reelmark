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
