package app.reelmark.camera

/** Lens taps while a camera is opening (#197). The engine ignores a camera change while one is
 *  opening, so a tap then must not change the app's lens either: it waits, and the last tap
 *  waiting is opened once the camera now opening is set up (or has failed). Pure; unit-tested. */
internal class LensTaps<L : Any> {
    enum class Action { NOTHING, OPEN_NOW, WAIT }

    /** The lens tapped while a camera was opening, if any (the last such tap wins). */
    var waiting: L? = null
        private set

    /** The whole decision for a tap on [lens], in selectLens's order (#207): nothing during a
     *  take; a tap on the lens already chosen ([current], perhaps still opening) cancels any tap
     *  waiting, so the last tap wins; otherwise open now, or wait while a camera is [opening]. */
    fun select(lens: L, current: L?, opening: Boolean, recording: Boolean, capturing: Boolean = false): Action {
        // during a take, or a Photo capture, long exposure, interval run or DNG still, the open
        // camera can't change: the app's lens doesn't either (#336)
        if (recording || capturing) return Action.NOTHING
        if (lens == current) {
            waiting = null
            return Action.NOTHING
        }
        return if (tap(lens, opening)) Action.OPEN_NOW else Action.WAIT
    }

    /** A tap on [lens]: true if it can be opened now; false if it waits ([opening]: a camera is
     *  being opened right now). */
    fun tap(lens: L, opening: Boolean): Boolean {
        if (!opening) {
            waiting = null
            return true
        }
        waiting = lens
        return false
    }

    /** The camera being opened is set up or has failed: the lens to open next, if one waits and
     *  it isn't the one now open ([current]). Also asked once more just after a set-up, for a tap
     *  made during the set-up itself (below Android 14 the engine sets up before it counts the
     *  camera as open, #210). */
    enum class AfterSetUp { DONE, CHECK_AGAIN, OPEN }

    /** Just after a set-up (#210, #222): a tap made during the set-up itself waits while the
     *  engine still counts the camera as opening ([busy], below Android 14), so it is looked at
     *  again ([tries] so far, every 100 ms, up to [maxTries]) and opened once the camera is open;
     *  it is never dropped while it waits. */
    fun afterSetUp(busy: Boolean, tries: Int, maxTries: Int = 20): AfterSetUp = when {
        waiting == null -> AfterSetUp.DONE
        !busy -> AfterSetUp.OPEN
        tries < maxTries -> AfterSetUp.CHECK_AGAIN
        else -> AfterSetUp.DONE   // still opening after 2 s: the next set-up or failure opens it
    }

    fun settled(current: L?): L? {
        val w = waiting ?: return null
        waiting = null
        return if (w == current) null else w
    }
}
