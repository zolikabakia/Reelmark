package app.reelmark.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #58: each clip watches its own frames; a slow end of one clip never stops the next.
 *  Times are like SystemClock.uptimeMillis() (large, never 0). */
class FrameWatchTest {
    /** Runs [w] for 7 seconds from [start] at [perSecond] frames a second; true if it warned. */
    private fun run(w: FrameWatch, start: Long, perSecond: Long): Boolean {
        var frames = 0L
        var flagged = false
        for (t in start..start + 6000 step 1000) {
            flagged = w.update(t, frames, 24) or flagged
            frames += perSecond
        }
        return flagged
    }

    @Test
    fun slowClipIsFlagged() {
        val w = FrameWatch()
        w.reset(T0)
        assertTrue(run(w, T0, 10))   // 10 of 24 frames a second
    }

    @Test
    fun steadyClipIsNotFlagged() {
        val w = FrameWatch()
        w.reset(T0)
        assertFalse(run(w, T0, 24))
    }

    /** Fails without the per-clip reset: clip 2's frame count starts again at 0, which against
     *  clip 1's last count reads as a slow second, on top of clip 1's slow last second. */
    @Test
    fun nextClipStartsClean() {
        val w = FrameWatch()
        // clip 1: two good seconds (48 frames), then a slow last second (5 frames): one slow
        // second, one short of a warning
        w.reset(T0)
        w.update(T0, 0, 24)
        w.update(T0 + 1000, 24, 24)
        w.update(T0 + 2000, 48, 24)
        assertFalse(w.update(T0 + 3000, 48 + 5, 24))
        // clip 2 at a steady 24 fps, its own frame count from 0: no warning
        val c2 = T0 + 10_000
        w.reset(c2)
        assertFalse(run(w, c2, 24))
    }

    /** Also with a clock that starts at 0 (0 is a real time; "not yet" is -1). */
    @Test
    fun timeZeroIsARealTime() {
        val w = FrameWatch()
        w.reset(0)
        w.update(0, 0, 24)
        w.update(1000, 24, 24)
        w.update(2000, 48, 24)
        // two slow seconds after the settle time: flagged on the second
        assertFalse(w.update(3000, 50, 24))
        assertTrue(w.update(4000, 52, 24))
    }

    private companion object {
        const val T0 = 5_000_000L
    }
}
