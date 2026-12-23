package app.reelmark.camera

import app.reelmark.camera.ui.RulerView
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a tap on a ruler does: a centre tap on a ruler at rest changes nothing, so auto white
 *  balance, exposure and focus stay auto (#110); a centre tap that stops a fling settles it, so
 *  the frame rate under the bubble applies (#81); a tap to one side steps a tick. */
class RulerTapTest {
    @Test
    fun centreTapOnARulerAtRestDoesNothing() {
        assertEquals(RulerView.TAP_NOTHING, RulerView.tapAction(0, false))
    }

    @Test
    fun centreTapThatStopsAFlingSettles() {
        assertEquals(RulerView.TAP_SETTLE, RulerView.tapAction(0, true))
    }

    /** #147: a cancelled gesture on a ruler at rest (a back swipe across it) changes nothing;
     *  after a drag, or one that stopped a fling, it settles. Fails with the old always-settle. */
    @Test
    fun cancelOnARulerAtRestDoesNothing() {
        assertEquals(RulerView.TAP_NOTHING, RulerView.cancelAction(false, false))
        assertEquals(RulerView.TAP_SETTLE, RulerView.cancelAction(true, false))
        assertEquals(RulerView.TAP_SETTLE, RulerView.cancelAction(false, true))
    }

    /** #147: a side tap at the ruler's end is no step, so it changes nothing. */
    @Test
    fun sideTapAtTheEndIsNoStep() {
        assertEquals(0, RulerView.stepWithin(10, 1, 0, 10))
        assertEquals(RulerView.TAP_NOTHING, RulerView.tapAction(RulerView.stepWithin(0, -1, 0, 10), false))
        assertEquals(1, RulerView.stepWithin(5, 1, 0, 10))
    }

    @Test
    fun sideTapsStep() {
        assertEquals(1, RulerView.tapAction(1, false))
        assertEquals(-1, RulerView.tapAction(-1, true))
    }
}
