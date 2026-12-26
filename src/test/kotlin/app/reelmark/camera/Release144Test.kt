package app.reelmark.camera

import net.sourceforge.opencamera.cameracontroller.ReelmarkBurstClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.4: the validation of 1.4.3 (#561-#573). Each logic test was checked to fail with its fix reverted
 *  (build/r47_revert.py, output in build/r47_revert.txt); the layout items are also checked in screenshots. */
class Release144Test {

    private val d = 2.625f   // 1080x2400 at 420 dpi, turned: 2400 x 1080
    private fun land(ratio: Float) = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2400f, 1080f, ratio, d)

    // ---- #561 a column popover over the left readout column where no band beside the picture holds it ----

    @Test
    fun aPopoverOnASixteenNineFrameOpensOffThePicture() {
        for (ratio in listOf(16f / 9f, 2.39f)) {
            val l = land(ratio)
            val pic = l.pic
            val safe = floatArrayOf(21f, 21f, 2379f, 1059f)
            val bands = LayoutRules.freeBands(pic, safe, l.info[2] - ControlRules.LAND_INSET_DP * d, l.ctrl[0])
            // the white balance popover, 436 x 945 px, opened from the column's grid: beside it, it lies over the picture
            val anchor = floatArrayOf(l.info[0] + 40f, 300f, l.info[2] - 40f, 360f)
            val beside = LayoutRules.popover(anchor, 436f, 945f, safe, LayoutRules.Side.RIGHT, 6 * d)
            val inBand = LayoutRules.popoverInBand(beside, anchor, pic, bands, 6 * d)
            assertTrue("ratio $ratio: no band holds it", LayoutRules.overlaps(inBand, pic))
            val room = floatArrayOf(safe[0], safe[1], pic[0] - 6 * d, safe[3])
            val r = LayoutRules.popoverOverColumn(inBand, anchor, room, 120 * d)
            assertNotNull(r)
            r!!
            assertFalse("ratio $ratio: off the picture", LayoutRules.overlaps(r, pic))
            assertTrue("inside the room", r[0] >= room[0] - 0.01f && r[2] <= room[2] + 0.01f && r[1] >= room[1] && r[3] <= room[3])
            assertEquals("narrowed to the room", minOf(436f, room[2] - room[0]), r[2] - r[0], 0.01f)
        }
        // a room narrower than the smallest popover: none
        assertNull(LayoutRules.popoverOverColumn(floatArrayOf(0f, 0f, 400f, 500f), floatArrayOf(0f, 0f, 10f, 10f), floatArrayOf(0f, 0f, 100f, 900f), 120f))
    }

    // ---- #562 / #567 the sideways strip: the pill in it and clear of the picture, Photo's tabs hugging the shutter ----

    @Test
    fun theSidewaysPillSitsInTheStripAndPhotoTabsHugTheShutter() {
        val l = land(16f / 9f)
        val tr = ControlRules.tabsRect(2400f, ControlRules.LAND_TABS_DP * d, 2400f)
        val midY = 540f
        for (photo in listOf(false, true)) {
            val (pill, tabs) = LayoutRules.sidewaysStrip(tr[0], tr[1], 0f, 1080f, 120f, 80f, photo, midY, d)
            assertTrue("the pill inside the strip", pill[0] >= tr[0] && pill[2] <= tr[1])
            assertFalse("the pill clear of the picture", LayoutRules.overlaps(pill, l.pic))
            assertTrue("the tabs under the pill", tabs[1] >= pill[3])
            if (photo) {
                assertEquals("four tabs of 58 dp", 4 * 58f * d, tabs[3] - tabs[1], 0.01f)
                assertEquals("centred on the shutter: two tabs level with it", midY, (tabs[1] + tabs[3]) / 2, 0.01f)
            } else assertEquals("Video's tabs down the strip", 1080f, tabs[3], 0f)
        }
    }

    // ---- #563 the zoom pill at its own size ----

    @Test
    fun theZoomPillIsAtLeastFortyDpTallAndAboveTheMiddle() {
        val s = LayoutRules.zoomPillSize(100f, 20 * d, d)
        assertTrue(s[1] >= 40 * d)
        assertEquals(100f + 28 * d, s[0], 0.01f)
        val c = LayoutRules.zoomPillCentre(floatArrayOf(0f, 0f, 1000f, 600f))
        assertEquals(500f, c[0], 0f)
        assertTrue("above the middle", c[1] < 300f)
        // the picture's screen box back in the person's frame (the inverse of toScreen)
        for (turn in listOf(0, 90, 180, 270)) {
            val sc = ControlRules.toScreen(123f, 456f, turn, 1080f, 2400f)
            val p = ControlRules.toPerson(sc[0], sc[1], turn, 1080f, 2400f)
            assertEquals("turn $turn", 123f, p[0], 0.01f)
            assertEquals("turn $turn", 456f, p[1], 0.01f)
        }
    }

    // ---- #564 no take level after the stop ----

    @Test
    fun aTakeLevelPostedBeforeTheStopIsNotShownAfterIt() {
        assertTrue(MeterChain.takeLevelShows(recording = true, takeMeterOn = true, readerShowing = false))
        assertFalse("stopping: still recording, the take's meter off", MeterChain.takeLevelShows(recording = true, takeMeterOn = false, readerShowing = false))
        assertFalse(MeterChain.takeLevelShows(recording = true, takeMeterOn = true, readerShowing = true))
    }

    // ---- #565 the meter heard as the recording hears ----

    @Test
    fun theMeterSourcesOffsetIsMeasuredAndApplied() {
        assertEquals(-3.5f, MeterChain.sourceOffset(-30f, -33.5f)!!, 0.001f)
        assertNull("too little sound to compare", MeterChain.sourceOffset(-80f, -78f))
        assertNull("beyond what a source does", MeterChain.sourceOffset(-20f, -50f))
        assertEquals(-23.5f, MeterChain.calibrated(-20f, -3.5f), 0.001f)
        assertEquals("silence stays silence", -90f, MeterChain.calibrated(-90f, 6f), 0f)
        assertEquals("never past full scale", 0f, MeterChain.calibrated(-2f, 6f), 0f)
        assertEquals("meter_offset_10_5", MeterChain.offsetKey(10, 5))
    }

    // ---- #568 the narrow top bar ----

    @Test
    fun aNarrowTopBarKeepsTheChipWhole() {
        val narrow = ControlRules.topRow(498f, d)   // 540 px wide less the edges
        assertTrue(narrow.narrow)
        assertTrue(narrow.button < 40 * d)
        val normal = ControlRules.topRow(1040f, d)
        assertFalse(normal.narrow)
        assertEquals(40 * d, normal.button, 0f)
        // the timecode's room grows in the narrow bar
        fun timecodeW(t: ControlRules.TopRow, w: Float) = w - (t.edge + t.gap + t.chip) - (t.edge + 2 * t.gap + 2 * t.button)
        assertTrue(timecodeW(narrow, 498f) > timecodeW(ControlRules.TopRow(false, minOf(116 * d, 498f * 0.28f), 40 * d, 8 * d, 8 * d), 498f))
        // the chip: the icon goes first, then the words get smaller, never cut
        assertEquals(true to 1f, ControlRules.chipFit(300f, 60f, 100f))
        val tight = ControlRules.chipFit(160f, 60f, 100f)
        assertFalse(tight.first)
        assertEquals(1f, tight.second, 0f)
        val tighter = ControlRules.chipFit(100f, 60f, 100f)
        assertFalse(tighter.first)
        assertTrue(tighter.second < 1f)
        assertEquals("3h46", ControlRules.shortRemaining(3 * 3600 + 46 * 60 + 16))
        assertEquals("12:05", ControlRules.shortRemaining(12 * 60 + 5))
    }

    // ---- #569 the pill fits the picture ----

    @Test
    fun theClockPillFitsANarrowPicture() {
        // a 9:16 picture 176 px wide at 540x1200: the pill in its width, two lines
        val room = 176f - 8 * d
        val fit = LayoutRules.pillFit(160f, 90f, 60f, 14f, room)
        assertTrue(fit.first <= room)
        assertEquals(2, fit.second)
    }

    // ---- #570 one caption size per row ----

    @Test
    fun aRowsCaptionsShareOneScale() {
        assertEquals("the smallest any cell needs", 0.62f, ControlRules.rowLabelScale(listOf(1f, 0.8f, 0.62f, 0.9f)), 0f)
        assertEquals(1f, ControlRules.rowLabelScale(emptyList()), 0f)
        assertEquals("never below the smallest size", ControlRules.LABEL_MIN, ControlRules.rowLabelScale(listOf(0.2f)), 0f)
    }

    // ---- #571 a refused burst start ----

    @Test
    fun aRefusedBurstStartIsNoticed() {
        assertTrue("turned away at once", PhotoRules.burstRefused(burstOn = true, arrived = 0, takingPhoto = false, sinceMs = 300))
        assertFalse("still taking its first", PhotoRules.burstRefused(burstOn = true, arrived = 0, takingPhoto = true, sinceMs = 1000))
        assertTrue("nothing after 3 s", PhotoRules.burstRefused(burstOn = true, arrived = 0, takingPhoto = true, sinceMs = 3000))
        assertFalse("a picture came", PhotoRules.burstRefused(burstOn = true, arrived = 1, takingPhoto = false, sinceMs = 5000))
        assertFalse(PhotoRules.burstRefused(burstOn = false, arrived = 0, takingPhoto = false, sinceMs = 5000))
    }

    // ---- #572 the burst's clock never bunches two captures ----

    @Test
    fun burstCapturesNeverBunchAfterAWait() {
        val i = 100L
        // steady: each runnable fires on time; building the request (8 ms) doesn't stretch the interval
        var slot = 0L - i
        slot = ReelmarkBurstClock.slot(slot, i, 0L)
        assertEquals(0L, slot)
        assertEquals(92L, ReelmarkBurstClock.delayToNext(slot, i, 8L))
        slot = ReelmarkBurstClock.slot(slot, i, 100L)
        assertEquals(100L, slot)
        // a wait for the save queue: the runnable fires at 450; the next capture a whole interval after it
        slot = ReelmarkBurstClock.slot(slot, i, 450L)
        assertEquals(450L, slot)
        assertTrue("never bunched", ReelmarkBurstClock.delayToNext(slot, i, 455L) >= i - 10)
    }
}
