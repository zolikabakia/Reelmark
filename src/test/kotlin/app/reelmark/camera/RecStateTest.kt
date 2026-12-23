package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Test

/** #135: a late 'idle' (the answer to an earlier stop) must not end a take pressed since. */
class RecStateTest {
    @Test
    fun lateIdleLeavesANewTakeAlone() {
        var s = RecState.STARTING               // press
        s = RecState.STOPPING                   // press again while starting: stop queued
        s = s.afterStartFailed()                // the start failed
        assertEquals(RecState.IDLE, s)
        s = RecState.STARTING                   // press again before the queued stop ran
        s = s.afterIdle()                       // the old stop answers: nothing was running
        assertEquals("the new take is still starting", RecState.STARTING, s)
        s = s.afterStarted()                    // the new take started
        assertEquals(RecState.RECORDING, s)
    }

    @Test
    fun idleEndsAStop() {
        assertEquals(RecState.IDLE, RecState.STOPPING.afterIdle())
        assertEquals(RecState.STOPPING, RecState.STOPPING.afterStarted())
    }
}
