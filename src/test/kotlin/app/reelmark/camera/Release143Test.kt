package app.reelmark.camera

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.3: the 1.4.0 heavy phone test's findings (#551-#560). Each logic test was checked to fail with its fix reverted
 *  (build/r46_revert.py, output in build/r46_revert.txt); the layout items are also checked in screenshots. */
class Release143Test {

    // ---- #551 the meter's own reader: a low-latency source and the smallest buffer; idle at the stop ----

    @Test
    fun theMeterReadsFromALowLatencySourceFirst() {
        val camcorder = 5
        val s = MeterChain.meterSources(camcorder, 33).toList()
        assertEquals("voice performance, unprocessed, voice recognition, then the recording's own",
                listOf(MeterChain.VOICE_PERFORMANCE, MeterChain.UNPROCESSED, MeterChain.VOICE_RECOGNITION, camcorder), s)
        // before Android 10 there is no voice performance source
        assertFalse(MeterChain.VOICE_PERFORMANCE in MeterChain.meterSources(camcorder, 28).toList())
        // the recording's own source once only
        val vr = MeterChain.meterSources(MeterChain.VOICE_RECOGNITION, 33).toList()
        assertEquals(vr.distinct(), vr)
        assertEquals(MeterChain.VOICE_RECOGNITION, vr.last())
    }

    @Test
    fun theMeterReaderUsesTheSmallestBuffer() {
        assertEquals(3840, MeterChain.meterBufferBytes(3840))
    }

    @Test
    fun theMeterShowsItsOwnReaderOutsideATakeAndWhenItHears() {
        assertTrue("idle: the reader's levels", MeterChain.readerShows(takeMeterOn = false, readerHeard = false))
        assertTrue("in a take, the reader heard: the reader (the faster one)", MeterChain.readerShows(takeMeterOn = true, readerHeard = true))
        assertFalse("in a take, the reader silent: the take's meter", MeterChain.readerShows(takeMeterOn = true, readerHeard = false))
    }

    // ---- #553 sideways the picture is centred between the columns as drawn; popovers go beside it first ----

    @Test
    fun thePictureIsCentredBetweenTheVisibleColumns() {
        val d = 2.625f
        for (ratio in listOf(16f / 9f, 2.39f, 4f / 3f)) {
            val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2400f, 1080f, ratio, d)
            assertTrue(land.side)
            val leftEdge = land.info[2] - ControlRules.LAND_INSET_DP * d   // the left column's backing
            val leftGap = land.pic[0] - leftEdge
            val rightGap = land.ctrl[0] - land.pic[2]
            assertEquals("ratio $ratio: equal room left and right", leftGap, rightGap, 0.5f)
        }
    }

    @Test
    fun aPopoverOpensInTheFreeBandBesideThePicture() {
        val pic = floatArrayOf(100f, 0f, 500f, 300f)
        val safe = floatArrayOf(0f, 0f, 700f, 300f)
        val bands = LayoutRules.freeBands(pic, safe, 0f, 700f)
        assertArrayEquals(floatArrayOf(0f, 0f, 100f, 300f), bands[0], 0f)
        assertArrayEquals(floatArrayOf(500f, 0f, 700f, 300f), bands[1], 0f)
        // a popover 150 x 100 over the picture, opened from the right column: moved into the right band
        val r0 = floatArrayOf(300f, 100f, 450f, 200f)
        val anchor = floatArrayOf(700f, 120f, 760f, 180f)
        val r = LayoutRules.popoverInBand(r0, anchor, pic, bands, 6f)
        assertTrue("clear of the picture", r[0] >= pic[2])
        assertTrue("inside the band", r[2] <= 700f - 6f + 0.01f)
        assertEquals("the same size", 150f, r[2] - r[0], 0.01f)
        assertEquals("level with its opener", 150f, (r[1] + r[3]) / 2, 0.01f)
        // strips above and below the picture: the bands lie between them, not over them
        val strips = LayoutRules.freeBands(pic, floatArrayOf(0f, -100f, 700f, 400f), 0f, 700f, -40f, 350f)
        assertEquals(-40f, strips[0][1], 0f)
        assertEquals(350f, strips[3][3], 0f)
        // too wide for either band: over the picture, as before
        val wide = floatArrayOf(200f, 100f, 450f, 200f)
        assertArrayEquals(wide, LayoutRules.popoverInBand(wide, anchor, pic, bands, 6f), 0f)
        // not over the picture: left where it is
        val clear = floatArrayOf(520f, 10f, 600f, 60f)
        assertArrayEquals(clear, LayoutRules.popoverInBand(clear, anchor, pic, bands, 6f), 0f)
    }

    // ---- #554 Photo sideways: the tabs grouped around the shutter ----

    @Test
    fun photoTabsAreAGroupAroundTheShutter() {
        val g = LayoutRules.tabGroup(500f, 4, 76f, 0f, 1000f)
        assertEquals(348f, g[0], 0.01f)
        assertEquals(652f, g[1], 0.01f)
        // near the edge the group stays inside
        val e = LayoutRules.tabGroup(80f, 4, 76f, 0f, 1000f)
        assertEquals(0f, e[0], 0.01f)
        assertEquals(304f, e[1], 0.01f)
    }

    // ---- #556 the torch is a tool of its own; focus says AF or MF ----

    @Test
    fun theTorchIsAToolInEveryModeAndOrientation() {
        for (photo in listOf(false, true)) for (land in listOf(false, true))
            assertTrue("photo $photo, sideways $land", CineActivity.T_TORCH in CineActivity.toolOrderFor(photo, land).toList())
        // sideways the record button and the shutter keep the same middle slots
        val pl = CineActivity.toolOrderFor(photo = true, landscape = true)
        val vl = CineActivity.toolOrderFor(photo = false, landscape = true)
        assertEquals(vl.size, pl.size)
        val mid = vl.indices.filter { vl[it] == -1 }
        assertEquals(listOf(vl.size / 2 - 1, vl.size / 2), mid)
        assertEquals(mid, pl.indices.filter { pl[it] == -1 })
    }

    @Test
    fun focusShowsAfOrMf() {
        assertEquals("AF", ControlRules.focusBadge(true))
        assertEquals("MF", ControlRules.focusBadge(false))
    }

    // ---- #560 the upright readout captions fit their cells ----

    @Test
    fun aReadoutCaptionShrinksThenShortens() {
        assertEquals("room enough: full size", 1f, ControlRules.labelScale(100f, 20f, 150f), 0f)
        assertEquals("a little short: smaller, to fit exactly", 0.75f, ControlRules.labelScale(100f, 20f, 90f), 0.001f)
        assertEquals("far too short: the smallest size", ControlRules.LABEL_MIN, ControlRules.labelScale(100f, 20f, 30f), 0f)
        // below the smallest size the caption is shortened: as many letters as fit with the ellipsis, at least one
        val w = { k: Int -> k * 10f + 6f }
        assertEquals(4, ControlRules.labelKeep(4, 50f, 40f, w))
        assertEquals(2, ControlRules.labelKeep(4, 30f, 40f, w))
        assertEquals(1, ControlRules.labelKeep(4, 5f, 40f, w))
        // before shortening with an ellipsis, a caption's short form
        assertEquals("SHTR", ControlRules.shortLabel("SHUTTER"))
        assertEquals("TINT", ControlRules.shortLabel("TINT"))
    }

    // ---- #557 a held burst at the rate set ----

    @Test
    fun aHeldBurstCapturesAtItsRate() {
        assertEquals(100, PhotoRules.burstIntervalMs(10))
        assertEquals(66, PhotoRules.burstIntervalMs(15))
        assertEquals(500, PhotoRules.burstIntervalMs(2))
        assertEquals(1000, PhotoRules.burstIntervalMs(0))
        assertEquals(50, PhotoRules.burstIntervalMs(100))
        // the rate reached, between the burst's first and last pictures
        assertEquals(10.0, PhotoRules.reachedRate(11, 0L, 1000L), 1e-9)
        assertEquals(0.0, PhotoRules.reachedRate(1, 0L, 1000L), 0.0)
        assertEquals(10.0, PhotoRules.burstRate(10, 1000L), 1e-9)
        // the camera's continuous burst for processed pictures; RAW keeps the RAW rules' pace
        assertTrue(PhotoRules.continuousBurst(raw = false, single = true))
        assertFalse(PhotoRules.continuousBurst(raw = true, single = true))
        assertFalse(PhotoRules.continuousBurst(raw = false, single = false))
        // the next capture waits while too many pictures wait to be saved
        assertTrue(PhotoRules.holdQueueAccepts(PhotoRules.HOLD_QUEUE_MAX - 1, 1))
        assertFalse(PhotoRules.holdQueueAccepts(PhotoRules.HOLD_QUEUE_MAX, 1))
    }
}
