package app.reelmark.camera

/** What a tap and a long press on the picture do (the person's request, 0.4.0): each is a
 *  setting, and touch on the picture can be turned off altogether. A long press locks focus and
 *  exposure (AE/AF lock); a tap, or another long press, releases it. Without a tap the camera's
 *  continuous autofocus follows the subject by itself. Pure; unit-tested. */
object TouchRules {
    enum class Tap(val key: String, val title: String) {
        OFF("off", "Nothing"),
        FOCUS("focus", "Focus there"),
        FOCUS_EXPOSURE("focus_exposure", "Focus and expose there");

        companion object {
            fun of(k: String?) = entries.firstOrNull { it.key == k } ?: FOCUS_EXPOSURE
        }
    }

    enum class Hold(val key: String, val title: String) {
        OFF("off", "Nothing"),
        LOCK("lock", "Lock focus and exposure (AE/AF lock)");

        companion object {
            fun of(k: String?) = entries.firstOrNull { it.key == k } ?: LOCK
        }
    }

    enum class Act { NOTHING, FOCUS, LOCK, UNLOCK }

    /** A tap on the picture. */
    fun tap(touchOn: Boolean, tap: Tap, locked: Boolean): Act = when {
        !touchOn -> Act.NOTHING
        locked -> Act.UNLOCK
        tap == Tap.OFF -> Act.NOTHING
        else -> Act.FOCUS
    }

    /** A long press on the picture. */
    fun hold(touchOn: Boolean, hold: Hold, locked: Boolean): Act = when {
        !touchOn || hold == Hold.OFF -> Act.NOTHING
        locked -> Act.UNLOCK
        else -> Act.LOCK
    }
}
