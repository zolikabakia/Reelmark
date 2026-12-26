package app.reelmark.camera

import net.sourceforge.opencamera.cameracontroller.ReelmarkBurstClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.5: the validation of 1.4.4 (#574-#583). Each logic test was checked to fail with its fix reverted
 *  (build/r48_revert.py, output in build/r48_revert.txt; #574's shell rule in build/r48_metercase.txt). */
class Release145Test {

    private val d = 2.625f

    // ---- #575 a refused burst stops the camera's burst; the limit grows with the exposure ----

    @Test
    fun aRefusedBurstStopsTheCamerasBurstAndWaitsForALongExposure() {
        // (the stop first, while a picture is being taken: PhotoRules.refuseSteps since 1.4.7, #591)
        assertEquals(PhotoRules.RefuseStep.STOP_CAMERA_BURST, PhotoRules.refuseSteps(cameraBusy = true).first())
        assertEquals(11_000L, PhotoRules.burstStartLimitMs(4000))
        assertFalse("a 4 s exposure: not refused at 3 s", PhotoRules.burstRefused(true, 0, takingPhoto = true, sinceMs = 3000, exposureMs = 4000))
        assertTrue("nor long after it", PhotoRules.burstRefused(true, 0, takingPhoto = true, sinceMs = 11_000, exposureMs = 4000))
        assertTrue("no exposure known: 3 s", PhotoRules.burstRefused(true, 0, takingPhoto = true, sinceMs = 3000))
    }

    // ---- #576 opaque over the readouts ----

    @Test
    fun aPopoverOverTheReadoutsIsOpaque() {
        assertEquals(0xFF, LayoutRules.popoverAlpha(overColumn = true))
        assertEquals(0xF2, LayoutRules.popoverAlpha(overColumn = false))
    }

    // ---- #577 the column room ends above the rotate and hide buttons ----

    @Test
    fun aTallPopoverStopsAboveTheColumnsButtons() {
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2400f, 1080f, 16f / 9f, d)
        val rows = ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)
        val safe = floatArrayOf(21f, 21f, 2379f, 1059f)
        val room = LayoutRules.columnRoom(safe, land.pic[0], rows[10], d)
        assertEquals("6 dp above the buttons", rows[10] - 6 * d, room[3], 0.01f)
        // the 945 px white balance popover over the column: clear of the buttons and of the picture
        val r = LayoutRules.popoverOverColumn(floatArrayOf(491f, 21f, 927f, 966f), floatArrayOf(0f, 300f, 400f, 360f), room, 110 * d)
        assertNotNull(r)
        assertTrue("clear of the buttons", r!![3] <= rows[10] - 6 * d + 0.01f)
        assertFalse(LayoutRules.overlaps(r, land.pic))
    }

    // ---- #578 turned layouts: the picture in the person's frame ----

    @Test
    fun turnedTheBandsAndRoomUseThePictureWhereItIs() {
        // the screen upright (1080 x 2400), the controls turned a quarter: the picture's screen box seen in the person's frame
        val screenBox = floatArrayOf(134f, 352f, 947f, 1797f)
        val pic = LayoutRules.personBox(screenBox, 90, 1080f, 2400f)
        assertEquals(352f, pic[0], 0.01f)
        assertEquals(1080f - 947f, pic[1], 0.01f)
        assertEquals(1797f, pic[2], 0.01f)
        assertEquals(1080f - 134f, pic[3], 0.01f)
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2400f, 1080f, 16f / 9f, d)
        val rows = ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)
        val room = LayoutRules.columnRoom(floatArrayOf(21f, 21f, 2379f, 1059f), pic[0], rows[10], d)
        val r = LayoutRules.popoverOverColumn(floatArrayOf(500f, 21f, 936f, 966f), floatArrayOf(0f, 300f, 400f, 360f), room, 110 * d)
        assertNotNull("the room left of the turned picture holds a narrowed popover", r)
        assertFalse("off the picture", LayoutRules.overlaps(r!!, pic))
    }

    // ---- #580 the burst clock catches up on small lateness ----

    @Test
    fun theBurstClockCatchesUpOnSmallLatenessButNotAfterAWait() {
        val i = 100L
        var slot = -i
        val got = mutableListOf<Long>()
        for (fired in listOf(0L, 103L, 206L, 309L)) {
            slot = ReelmarkBurstClock.slot(slot, i, fired)
            got += slot
        }
        assertEquals(listOf(0L, 100L, 200L, 300L), got)
        // a real wait: fired at 700, the next a whole interval after it
        slot = ReelmarkBurstClock.slot(slot, i, 700L)
        assertEquals(700L, slot)
        assertEquals(95L, ReelmarkBurstClock.delayToNext(slot, i, 705L))
    }

    // ---- #581 the pill's size and room ----

    @Test
    fun theClockPillIsSizedInDpAndFittedToThePicture() {
        assertEquals("font scale 2.0 doesn't enlarge it", 12f * d, LayoutRules.pillTextPx(d, 2.0f), 0.001f)
        // a 9:16 picture 176 px wide at 540x1200: the room inside it
        val room = LayoutRules.uprightPillRoom(182f, 358f, d)
        assertTrue(room <= 176f)
        // the pill's words at that size fit the room: the clock and battery measured about 7 and 4 characters wide
        val px = LayoutRules.pillTextPx(d, 2.0f)
        val fit = LayoutRules.pillFit(12 * px * 0.55f, 7 * px * 0.55f, 4 * px * 0.55f, 14f, room)
        assertTrue("no wider than the picture", fit.first <= 176f)
    }

    // ---- #582 the short sideways column ----

    @Test
    fun aShortColumnDropsTheTinyHistogramAndKeepsTheMeterTidy() {
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 1200f, 540f, 16f / 9f, d)
        val rows = ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)
        assertEquals("the histogram left out", 0f, rows[5] - rows[4], 0.01f)
        val mh = rows[7] - rows[6]
        val ma = ControlRules.meterAcross(mh, d)
        if (ma[2] > 0f) assertTrue("labels only where a bar holds them (7 dp since 1.4.6, #588)", ma[1] >= 7 * d)
        val used = ma[0] * 2 + ma[1] * 2 + 3 * d + (if (ma[3] > 0f) ControlRules.METER_SCALE_DP * d else 0f)
        assertTrue("nothing runs past the strip", used <= mh + 0.5f)
        // a low strip: no labels, no scale
        val low = ControlRules.meterAcross(20 * d, d)
        assertEquals(0f, low[2], 0f)
        assertEquals(0f, low[3], 0f)
        // the full phone column keeps both
        val full = ControlRules.meterAcross(60 * d, d)
        assertEquals(1f, full[2], 0f)
        assertEquals(1f, full[3], 0f)
        // a tall column keeps its histogram
        val tall = ControlRules.landscapeInfoRows(0f, 1000f, d)
        assertTrue(tall[5] - tall[4] > 0f)
    }

    // ---- #583 the other upright branch on a short screen ----

    @Test
    fun aShortUprightScreenKeepsTheLandscapePicture() {
        // 540x1200 at 420 dpi: the rows between the status bar and the tabs
        val rows = LayoutRules.uprightLandscapeRows(21f, 1200f - 21f - LayoutRules.UP_TABS_DP * d, 0f, 540f, 16f / 9f, false, d)
        assertEquals("the picture its whole height (1.4.4: none)", 540f / (16f / 9f), rows[1], 0.5f)
        assertEquals("the storage card left out (a chip in the top bar)", 0f, rows[5], 0f)
        // a 420 dp split screen: only the panel's room gives way; the card stays and the picture gets the rest
        val split = ControlRules.uprightRows(0f, 420 * d, 1080f / (16f / 9f), (84 + 58 + 52) * d, 70 * d, 124 * d, false, 48 * d, 120 * d, d)
        assertEquals(1f, split[5], 0f)
        assertEquals((420 - 194 - 70 - 4) * d, split[1], 0.5f)
        // a tall phone keeps the card and its rows as before
        val tall = LayoutRules.uprightLandscapeRows(68f, 2400f - 68f - LayoutRules.UP_TABS_DP * d, 0f, 1080f, 16f / 9f, false, d)
        assertEquals(1f, tall[5], 0f)
        assertEquals(1080f / (16f / 9f), tall[1], 0.5f)
    }

    // ---- #583 the other upright branch's top row ----

    @Test
    fun theTopRowsMarginIsTheSameAtFullWidthAndSmallerWhenNarrow() {
        fun margin(t: ControlRules.TopRow) = t.edge + 2 * t.gap + 2 * t.button
        assertEquals("104 dp at full width, as before", 104 * d, margin(ControlRules.topRow(1040f, d)), 0.01f)
        assertTrue(margin(ControlRules.topRow(498f, d)) < 104 * d)
    }
}
