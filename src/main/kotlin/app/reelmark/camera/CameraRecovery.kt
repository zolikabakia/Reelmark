package app.reelmark.camera

/** What to do when the camera stops with an error, or a reopen can't open it (#201, #208, #209).
 *  Pure; unit-tested.
 *
 *  - A larger recording stream stored for this lens and resolution, not yet marked failed: fall
 *    back to the standard stream first (#133), whatever the count.
 *  - Otherwise reopen, at most [maxTries] times in a row, then give up and say so.
 *  - The count starts again only once a camera has run well for [healthyMs] after its set-up, so
 *    a camera that fails soon after every set-up isn't reopened for ever (#208). */
internal class CameraRecovery(private val maxTries: Int = 2, private val healthyMs: Long = 5000) {
    enum class Step { STANDARD_STREAM, REOPEN, GIVE_UP }

    /** Reopens since the camera last ran well. */
    var tries = 0
        private set
    private var setUpAt = -1L

    /** A camera was set up at [now] (ms). */
    fun setUp(now: Long) {
        setUpAt = now
    }

    /** The camera failed at [now]: stopped with an error, or a reopen couldn't open it. */
    fun failed(now: Long, largerStreamToDrop: Boolean): Step {
        if (setUpAt >= 0 && now - setUpAt >= healthyMs) tries = 0   // it had run well: a new run of errors
        setUpAt = -1
        if (largerStreamToDrop) return Step.STANDARD_STREAM
        if (tries >= maxTries) return Step.GIVE_UP
        tries++
        return Step.REOPEN
    }

    /** The person asked for a camera again (a lens tap, back to the app): try afresh. */
    fun reset() {
        tries = 0
        setUpAt = -1
    }
}
