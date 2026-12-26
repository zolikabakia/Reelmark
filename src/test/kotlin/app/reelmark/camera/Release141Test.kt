package app.reelmark.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.1: the re-fixes and small items from the validation of 1.4.0 (#538-#545). Each test was checked to fail with its
 *  fix reverted (build/r43_revert.py, output in build/r43_revert.txt). */
class Release141Test {

    // ---- #538 the clock and battery pill is never cut ----

    @Test
    fun thePillFitsItsWordsOrStacksThem() {
        // one line where it fits
        assertEquals(Triple(130f, 1, 1f), LayoutRules.pillFit(110f, 50f, 40f, 20f, 300f))
        // no room for one line: the battery under the clock, as wide as the wider of the two
        assertEquals(Triple(70f, 2, 1f), LayoutRules.pillFit(110f, 50f, 40f, 20f, 100f))
        // not even that: stacked in all the room there is, the words made smaller (1.4.2, #549)
        val narrow = LayoutRules.pillFit(110f, 50f, 40f, 20f, 60f)
        assertEquals(60f, narrow.first, 0.01f)
        assertEquals(2, narrow.second)
        // the clock never breaks inside itself, only before the battery
        assertEquals("4:05\u00A0PM  82%", LayoutRules.statusLine("4:05 PM", 82, false))
    }

    // ---- #539 popovers: visible, clear of the pill, the frame-rate one compact ----

    @Test
    fun aPopoverKeepsClearOfTheClockPill() {
        val safe = floatArrayOf(0f, 0f, 2400f, 1080f)
        val pill = floatArrayOf(1100f, 30f, 1300f, 90f)
        // overlapping it: moved below it
        val r = LayoutRules.clearOf(floatArrayOf(1000f, 20f, 1400f, 600f), pill, safe, 16f)!!
        assertEquals(106f, r[1], 0.01f)
        assertEquals("its size kept", 580f, r[3] - r[1], 0.01f)
        // clear of it already: unchanged
        val away = floatArrayOf(100f, 20f, 500f, 600f)
        assertArrayEquals(away, LayoutRules.clearOf(away, pill, safe, 16f), 0f)
        // no room above or below: the pill must step aside
        assertNull(LayoutRules.clearOf(floatArrayOf(1000f, 0f, 1400f, 1080f), pill, safe, 16f))
    }

    @Test
    fun theFrameRatePopoverIsCompact() {
        // 1.4.0: a ruler 300 dp long, two columns of chips (5 sizes and the size line; 7 timelapse choices)
        val before = LayoutRules.popoverSize(true, true, 2, 7, false, 1000f)
        // 1.4.1: a ruler of the 3 rates offered, one column: the 5 sizes and one timelapse chip
        val after = LayoutRules.popoverSize(true, true, 1, 6, false, 1000f, rulerValues = 3)
        assertTrue("narrower: ${after[0]} dp", after[0] <= before[0] * 0.7f)
        assertTrue("shorter: ${after[1]} dp", after[1] <= before[1] * 0.85f)
        assertTrue("about half the area", after[0] * after[1] <= before[0] * before[1] * 0.6f)
        assertEquals("a short ruler for a few steps", 160f, LayoutRules.rulerLength(3), 0f)
        assertEquals("a long one for many", LayoutRules.RULER_LEN_DP, LayoutRules.rulerLength(28), 0f)
        // the one timelapse chip steps through the choices and back to off
        val lapse = TakeKind.LAPSE_S.toList()
        assertEquals(lapse[1], PhotoRules.nextLapse(0.0, lapse), 0.0)
        assertEquals(0.0, PhotoRules.nextLapse(lapse.last(), lapse), 0.0)
    }

    // ---- #540 the white balance estimate starts afresh ----

    @Test
    fun aNewLensOrAutoAgainShowsTheFirstReadingAsItIs() {
        val s = WbEstimate.Smoother()
        s.track("0/", true)
        s.add(WbEstimate.Wb(5000.0, 0.0))
        repeat(5) { s.add(WbEstimate.Wb(5000.0, 0.0)) }
        s.track("1/2", true)   // another lens
        s.add(WbEstimate.Wb(3000.0, 5.0))
        assertEquals("not slid from 5000 K", 3000, s.shownK)
        assertEquals(5, s.shownTint)
        s.track("1/2", false)   // manual
        s.track("1/2", true)    // auto again
        s.add(WbEstimate.Wb(6500.0, 0.0))
        assertEquals(6500, s.shownK)
        // the same lens, still on auto: smoothed as before
        s.track("1/2", true)
        s.add(WbEstimate.Wb(3000.0, 0.0))
        assertTrue(s.shownK > 3000)
    }

    // ---- #541 a dash until the camera's gains come ----

    @Test
    fun autoWithNoGainsShowsADashNotTheManualValue() {
        val s = WbEstimate.Smoother()
        assertEquals(WbEstimate.DASH to WbEstimate.DASH, WbEstimate.readout(true, s, 5600, 0))
        assertEquals("manual: the values set", "5600K" to "+3", WbEstimate.readout(false, s, 5600, 3))
        s.add(WbEstimate.Wb(4200.0, -2.0))
        assertEquals("4200K" to "-2", WbEstimate.readout(true, s, 5600, 0))
    }

    // ---- #543 the popover's form before the layout ----

    @Test
    fun thePopoversFormIsKnownBeforeTheLayout() {
        assertTrue("sideways, the left column: a column", LayoutRules.popoverColumn(true, side = true, fromCell = true))
        assertTrue("sideways, the strips, a tool: a column beside the rail", LayoutRules.popoverColumn(true, side = false, fromCell = false))
        assertFalse("sideways, the strips, a readout: a strip under it", LayoutRules.popoverColumn(true, side = false, fromCell = true))
        assertFalse("upright: a strip", LayoutRules.popoverColumn(false, side = true, fromCell = false))
    }

    // ---- #545 one source for the upright rows ----

    @Test
    fun theTurnedPictureUsesTheUprightScreensOwnRows() {
        val d = 2.625f
        val m = floatArrayOf(21f, 68f, 21f, 68f)
        val contentBottom = 2400f - m[3] - LayoutRules.UP_TABS_DP * d
        for (layout in ControlRules.PreviewLayout.entries) {
            // the landscape clip upright, as the camera screen lays it out from uprightLandscapeRows
            val rows = LayoutRules.uprightLandscapeRows(m[1], contentBottom, m[0], 1080f - m[2], 16f / 9, false, d)
            val fill = layout == ControlRules.PreviewLayout.FILL
            val screen = ControlRules.previewBox(layout, m[0], if (fill) m[1] else rows[0], 1080f - m[2],
                    if (fill) contentBottom else rows[0] + rows[1], 16f / 9, rows[0], rows[0] + rows[1], topAligned = true)
            val kept = LayoutRules.screenPicture(layout, 1080f, 2400f, m, false, 0, 16f / 9, d, false)
            assertArrayEquals("$layout", screen, kept, 0.5f)
        }
        assertEquals("the picture starts under the timecode row", 68f + LayoutRules.UP_TC_DP * d,
                LayoutRules.uprightLandscapeRows(68f, 2000f, 21f, 1059f, 16f / 9, false, d)[0], 200f)
    }
}
