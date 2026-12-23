package app.reelmark.camera

/** Watches how many frames reach the clip's encoder each second. Reset at every clip's start,
 *  so a slow second at the end of one clip never counts against the next (#58).
 *  Plain Kotlin, unit-tested.
 */
internal class FrameWatch {
    private var start = 0L
    private var lastCheck = 0L
    private var lastCount = 0L
    private var slow = 0

    fun reset(nowMs: Long) {
        start = nowMs
        lastCheck = -1   // not yet: -1, as 0 is a real time (#94)
        lastCount = 0
        slow = 0
    }

    /** Feed the frame count; returns true when frames are being dropped. */
    fun update(nowMs: Long, frames: Long, fps: Int): Boolean {
        if (lastCheck < 0) {
            lastCheck = nowMs
            lastCount = frames
            return false
        }
        if (nowMs - lastCheck < 1000)
            return false
        val got = (frames - lastCount) * 1000f / (nowMs - lastCheck)
        lastCheck = nowMs
        lastCount = frames
        if (nowMs - start > SETTLE_MS && got < fps * 0.7f)
            return ++slow >= SLOW_SECONDS
        slow = 0
        return false
    }

    companion object {
        /** Seconds below 70 % of the frame rate in a row before frames count as dropped. */
        const val SLOW_SECONDS = 2
        /** The first moments of a clip are ignored (the encoder settles). */
        const val SETTLE_MS = 1500L
    }
}
