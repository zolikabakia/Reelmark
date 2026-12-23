package app.reelmark.camera

import app.reelmark.camera.rec.FramePipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** #193: every debug test hook is reset at a fresh start, so one run's hook never leaks into
 *  the next run in the same process (a self-test after a still_oom record test). */
class TestHooksTest {
    @Test
    fun resetClearsTheHooksAddedSinceCycle5() {
        Stills.oomForTest = true
        ColourController.loadDelayForTestMs = 4000
        CineActivity.forceHlgProfileForTest = true
        FramePipeline.pboOomOnceForTest = true
        FramePipeline.tiledLutForTest = true
        CineActivity.errorThenDropForTest = true
        FramePipeline.hlgRefusedForTest = true
        CineActivity.errorLoopForTest = true
        CineActivity.failReopenForTest = true
        app.reelmark.camera.rec.ClipRecorder.forceHlgForTest = true
        app.reelmark.camera.rec.ClipRecorder.hlgPrepareFailOnceForTest = true
        CineActivity.resetTestHooks()
        assertFalse(CineActivity.errorLoopForTest)
        assertFalse(CineActivity.failReopenForTest)
        assertFalse(app.reelmark.camera.rec.ClipRecorder.forceHlgForTest)
        assertFalse(app.reelmark.camera.rec.ClipRecorder.hlgPrepareFailOnceForTest)
        assertFalse(CineActivity.errorThenDropForTest)
        assertFalse(FramePipeline.hlgRefusedForTest)
        assertFalse(Stills.oomForTest)
        assertEquals(0L, ColourController.loadDelayForTestMs)
        assertFalse(CineActivity.forceHlgProfileForTest)
        assertFalse(FramePipeline.pboOomOnceForTest)
        assertFalse(FramePipeline.tiledLutForTest)
    }
}
