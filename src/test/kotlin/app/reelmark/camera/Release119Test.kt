package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.1.9: the re-fix of #469 (#473), through PhotoMode.closePlan, which onCameraClosed carries out.
 *  Checked to fail with the fix reverted (build/r32_revert.py; its output in build/r32_revert.txt). */
class Release119Test {

    @Test
    fun aLongExposureCutShortGivesItsAeLockBackAndSavesItsFrames() {
        // the stack locked the exposure (it was unlocked before) and has 30 frames
        val p = PhotoMode.closePlan(PhotoMode.State.STACKING, 30, aeLockNow = true, aeLockBefore = false)
        assertFalse("AE lock back as it was before the stack", p.aeLock)
        assertTrue("the frames stacked so far are saved", p.saveStack)
        assertEquals(PhotoMode.State.SAVING, p.state)
        assertTrue(p.message, p.message.contains("30 frames"))
        // a person's own AE lock from before the stack stays on
        assertTrue(PhotoMode.closePlan(PhotoMode.State.STACKING, 30, aeLockNow = true, aeLockBefore = true).aeLock)
    }

    @Test
    fun aLongExposureWithNoFramesSaysNothingWasSaved() {
        val p = PhotoMode.closePlan(PhotoMode.State.STACKING, 0, aeLockNow = true, aeLockBefore = false)
        assertFalse(p.aeLock)
        assertFalse(p.saveStack)
        assertEquals(PhotoMode.State.IDLE, p.state)
        assertTrue(p.message, p.message.contains("nothing saved"))
    }

    @Test
    fun otherPressesEndAndLeaveAeLockAlone() {
        val c = PhotoMode.closePlan(PhotoMode.State.CAPTURING, 0, aeLockNow = true, aeLockBefore = false)
        assertEquals(PhotoMode.State.IDLE, c.state)
        assertTrue("not the stack's: the person's lock stays", c.aeLock)
        assertFalse(c.saveStack)
        val idle = PhotoMode.closePlan(PhotoMode.State.IDLE, 0, aeLockNow = false, aeLockBefore = true)
        assertEquals("idle: nothing happens", PhotoMode.State.IDLE, idle.state)
        assertEquals(PhotoMode.State.SAVING, PhotoMode.closePlan(PhotoMode.State.SAVING, 0, false, false).state)
    }
}
