package app.reelmark.camera

/** Where the screen's recording stands, and how it moves when the recorder reports back.
 *  Plain Kotlin, unit-tested; the screen (CineActivity) keeps the current state.
 */
internal enum class RecState {
    IDLE, STARTING, RECORDING, STOPPING;

    /** True from the press that starts a clip until that clip is finished. */
    val busy: Boolean get() = this != IDLE

    /** The recorder started a take: recording, unless a stop is already queued behind it. */
    fun afterStarted(): RecState = if (this == STARTING) RECORDING else this

    /** A stop found nothing running (#78). It answers a stop, so it only ends STOPPING: a take
     *  pressed since, still STARTING, is left alone (#135). */
    fun afterIdle(): RecState = if (this == STOPPING) IDLE else this

    /** The start failed: nothing is recording (#78). */
    fun afterStartFailed(): RecState = IDLE

    /** A take ended (saved or not). */
    fun afterStopped(): RecState = IDLE
}
