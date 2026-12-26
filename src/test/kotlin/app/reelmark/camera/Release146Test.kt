package app.reelmark.camera

import net.sourceforge.opencamera.cameracontroller.ReelmarkBurstClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.4.6: the validation of 1.4.5 (#584-#590). Each logic test was checked to fail with its fix reverted, the call sites
 *  included (build/r49_revert.py, output in build/r49_revert.txt). */
class Release146Test {

    private val d = 2.625f

    // ---- #584 a stop before the burst has started cancels it; a picture after a refusal stops it again ----

    @Test
    fun aStopBeforeTheBurstStartsCancelsIt() {
        assertFalse("a stop asked during the precapture or the focus", ReelmarkBurstClock.startRunning(true))
        assertTrue(ReelmarkBurstClock.startRunning(false))
        val g = PhotoRules.RefusalGate()
        g.refused(0L, 3000L)
        assertTrue("a picture after the refusal is the refused burst's", g.latePicture(800L))
        assertFalse("not after the wait", g.latePicture(3000L))
    }

    // ---- #585 the refused burst's completion frees the shutter and leaves a new press alone ----

    @Test
    fun theRefusedBurstsCompletionIsItsOwn() {
        val g = PhotoRules.RefusalGate()
        g.refused(0L, 3000L)
        assertTrue("busy until the last capture is in", g.busy(100L))
        assertTrue("its completion", g.completion(500L))
        assertFalse(g.busy(600L))
        assertFalse("the next press's completion is the press's", g.completion(900L))
        // no completion in time: the shutter is freed, and a late one is a new press's
        val h = PhotoRules.RefusalGate()
        h.refused(0L, 3000L)
        assertFalse(h.timedOut(2999L))
        assertTrue(h.timedOut(3000L))
        assertFalse(h.completion(3100L))
    }

    // ---- #587 the call sites ----

    @Test
    fun aRefusalRunsItsStepsInOrder() {
        val did = mutableListOf<String>()
        PhotoRules.runRefusal(object : PhotoRules.RefuseOps {
            override fun stopCameraBurst() { did += "stop camera burst" }
            override fun clearBurstFlag() { did += "clear flag" }
            override fun waitForLastCapture() { did += "wait for the last capture" }
            override fun freeShutter() { did += "free shutter" }   // (abstract since 1.4.8, #595; not run when the camera is busy)
            override fun endHold() { did += "end hold" }
        })
        assertEquals(listOf("stop camera burst", "clear flag", "wait for the last capture", "end hold"), did)
    }

    @Test
    fun thePopoverIsOpaqueExactlyWhenMovedOverTheColumn() {
        val room = floatArrayOf(21f, 21f, 480f, 900f)
        val beside = floatArrayOf(491f, 21f, 927f, 966f)
        assertEquals("left where it was", 0xF2, LayoutRules.popoverBackingAlpha(beside, beside, room))
        val inside = floatArrayOf(100f, 21f, 400f, 500f)
        assertEquals("in its own place inside the column's room: not moved there", 0xF2, LayoutRules.popoverBackingAlpha(inside, inside, room))
        assertEquals("moved over the column", 0xFF, LayoutRules.popoverBackingAlpha(floatArrayOf(78f, 21f, 474f, 896f), beside, room))
        assertEquals("moved, but not into the column (a band)", 0xF2, LayoutRules.popoverBackingAlpha(floatArrayOf(1500f, 21f, 1900f, 400f), beside, room))
        assertEquals("no column", 0xF2, LayoutRules.popoverBackingAlpha(floatArrayOf(78f, 21f, 474f, 896f), beside, null))
    }

    /** The source of the camera screen's own code, for the wiring checks. */
    private fun src(name: String) = File("src/main/kotlin/app/reelmark/camera/$name").readText()

    @Test
    fun theCallSitesUseTheTestedRules() {
        val pm = src("PhotoMode.kt")
        val refuse = pm.substring(pm.indexOf("private fun refuseHoldBurst"), pm.indexOf("private val refusal = "))
        assertTrue("the refusal runs PhotoRules' steps", refuse.contains("PhotoRules.runRefusal("))
        assertTrue("a late picture is checked first in onJpeg",
                pm.substring(pm.indexOf("fun onJpeg(data: ByteArray)")).substringBefore("gotPicture()").contains("refusal.latePicture("))
        assertTrue("onCompleted asks the gate first",
                pm.substring(pm.indexOf("fun onCompleted() = a.ui.post")).substringBefore("intervalCapturing = false").contains("refusal.completion("))
        val ca = src("CineActivity.kt")
        assertTrue("the popover's alpha from its placement", ca.contains("panel.setBackingAlpha(LayoutRules.popoverBackingAlpha(r0, rb, room))"))
        val branch = ca.substring(ca.indexOf("val bar = LayoutRules.uprightLandscapeTop("))
        assertTrue("the landscape-clip top bar from LayoutRules", branch.startsWith("val bar = LayoutRules.uprightLandscapeTop(left, right, top, !card, d)"))
        assertTrue(branch.contains("place(timecode, bar.timecode[0], bar.timecode[1], bar.timecode[2], bar.timecode[3], m)"))
        assertTrue(branch.contains("place(storage, bar.chip[0], bar.chip[1], bar.chip[2], bar.chip[3], m)"))
    }

    // ---- #588 the real meter row keeps its scale ----

    @Test
    fun thePhonesMeterRowKeepsItsScaleAndLabels() {
        for (inset in listOf(0f, 21f)) {
            val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, inset, inset, 2400f - inset, 1080f - inset, 16f / 9f, d)
            val rows = ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)
            val ma = ControlRules.meterAcross(rows[7] - rows[6], d)
            assertEquals("the dB scale (row ${(rows[7] - rows[6]) / d} dp)", 1f, ma[3], 0f)
            assertEquals("the channel labels", 1f, ma[2], 0f)
            assertTrue("nothing past the strip", ma[0] * 2 + ma[1] * 2 + 3 * d + ControlRules.METER_SCALE_DP * d <= rows[7] - rows[6] + 0.5f)
        }
        // a strip of 36-38 dp (1.4.5's row) keeps its scale too
        assertEquals(1f, ControlRules.meterAcross(36 * d, d)[3], 0f)
    }

    // ---- #589 the landscape-clip top bar: the timecode after the chip ----

    @Test
    fun theTimecodeStartsAfterTheChip() {
        for (dp in 300..420 step 10) {
            val w = dp * d
            val bar = LayoutRules.uprightLandscapeTop(0f, w, 0f, true, d)
            assertTrue("$dp dp: no overlap", bar.chip[2] <= bar.timecode[0])
            assertTrue("$dp dp: clear of the buttons", bar.timecode[2] <= bar.rotate[0])
        }
        // at 540 px the timecode as wide as the vertical clip's top bar gives it
        val w = 498f
        val t = ControlRules.topRow(w, d)
        val vertical = (w - t.edge - 2 * t.gap - 2 * t.button) - (t.edge + t.gap + t.chip)
        val bar = LayoutRules.uprightLandscapeTop(0f, w, 0f, true, d)
        assertTrue(bar.timecode[2] - bar.timecode[0] >= vertical - 0.01f)
        // no chip: centred between margins as wide as the buttons
        val none = LayoutRules.uprightLandscapeTop(0f, 1040f, 0f, false, d)
        assertEquals(none.timecode[0], 1040f - none.timecode[2], 0.01f)
        assertEquals(0f, none.chip[2], 0f)
    }

    // ---- #586 left-handed, a box read off the screen back in the unmirrored frame ----

    @Test
    fun turnedWithThePictureUnderTheColumnThePopoverStaysOverTheColumn() {
        // the controls turned (turn b right-handed, turn a left-handed): the picture's edge at 352 px, under the column
        // whose backing ends at 461 px; the room runs to the column's edge
        val room = LayoutRules.columnRoom(floatArrayOf(68f, 21f, 2379f, 1059f), 352f, 940f, d, 461f)
        assertEquals(461f, room[2], 0f)
        val r = LayoutRules.popoverOverColumn(floatArrayOf(491f, 21f, 927f, 966f), floatArrayOf(68f, 300f, 461f, 360f), room, 110 * d)
        assertTrue("a narrowed popover holds", r != null)
        assertTrue("no further right than the column", r!![2] <= 461f)
        // a picture clear of the column: the room still runs to the picture
        assertEquals(600f - 6 * d, LayoutRules.columnRoom(floatArrayOf(68f, 21f, 2379f, 1059f), 600f, 940f, d, 461f)[2], 0.01f)
    }

    @Test
    fun aMirroredBoxIsMirroredBack() {
        val b = LayoutRules.unmirror(floatArrayOf(100f, 10f, 400f, 300f), 2400f)
        assertEquals(2000f, b[0], 0f)
        assertEquals(2300f, b[2], 0f)
        assertEquals(10f, b[1], 0f)
        val same = floatArrayOf(1f, 2f, 3f, 4f)
        assertTrue(LayoutRules.unmirror(same, 0f).contentEquals(same))
    }
}
