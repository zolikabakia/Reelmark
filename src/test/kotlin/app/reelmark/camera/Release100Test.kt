package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer

/** 1.0.0: the fix round after review cycle 15 (#354-#365). */
class Release100Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    @Test
    fun rawFramesAreCopiedOutAndCountedForThePress() {
        // #354: a frame's rows copied out of a padded camera buffer, the padding dropped
        val rowBytes = 6
        val stride = 8
        val src = ByteBuffer.allocate(stride * 3)
        for (y in 0 until 3) for (x in 0 until stride) src.put(y * stride + x, (if (x < rowBytes) y * 10 + x else 99).toByte())
        val out = RawRules.copyRows(src, stride, rowBytes, 3, direct = false)
        val got = ByteArray(out.remaining()).also { out.get(it) }
        assertArrayEquals(byteArrayOf(0, 1, 2, 3, 4, 5, 10, 11, 12, 13, 14, 15, 20, 21, 22, 23, 24, 25), got)
        // the last row may end without its padding (the camera's buffer is often that short)
        val short = ByteBuffer.allocate(stride * 2 + rowBytes)
        assertEquals(rowBytes * 3, RawRules.copyRows(short, stride, rowBytes, 3, direct = false).remaining())
        // #355: a bracket of 7 with 2 frames still to write doesn't fit a budget of 8; nothing held, it does
        assertFalse(RawRules.pressFits(2, 7, 8))
        assertTrue(RawRules.pressFits(0, 7, 8))
        assertTrue(RawRules.pressFits(1, 1, 2))
        assertFalse(RawRules.pressFits(2, 1, 2))   // a ~45 MP lens: a third quick RAW press waits
        assertTrue(RawRules.pressFits(8, 0, 8))    // a press without RAW is never held up
    }

    @Test
    fun aDirectTakeStartsOnlyOnceTheSessionCarriesItsSurface() {
        val a = Any()
        val b = Any()
        assertTrue(TakeKind.directStartable(a, a))
        assertFalse(TakeKind.directStartable(a, b))    // #359: the new surface isn't in the session yet
        assertFalse(TakeKind.directStartable(null, a))
        assertFalse(TakeKind.directStartable(null, null))
    }

    @Test
    fun aSlowFormatIsTriedAgainAndDngStillsStayOnTheDirectRoute() {
        // #360: slow during a take: JPEG, but every 5th still tries HEIC again; a fast try brings it back
        StillSpeed.resetRetries()
        StillSpeed.store(Formats.Still.HEIC, 6300, recording = true)
        val got = (1..5).map { StillSpeed.usable(Formats.Still.HEIC, recording = true) }
        assertEquals(List(4) { Formats.Still.JPEG } + Formats.Still.HEIC, got)
        StillSpeed.store(Formats.Still.HEIC, 180, recording = true)
        assertEquals(Formats.Still.HEIC, StillSpeed.usable(Formats.Still.HEIC, recording = true))
        assertFalse(StillSpeed.retryDue(0))
        assertTrue(StillSpeed.retryDue(10))
        // #361: on the direct route a DNG still is allowed (its own RAW session), JPEG isn't
        assertNull(TakeKind.stillRefusal(direct = true, sessionFeedsPipeline = false, needsPipeline = false))
        assertTrue(TakeKind.stillRefusal(direct = true, sessionFeedsPipeline = true, needsPipeline = true) != null)
    }

    @Test
    fun theBoxFollowsADirectTakeAndTheTabsKeepOutOfTheInset() {
        // #362: before the press the box is what a direct take will record, whatever Clip shape says
        for (shape in listOf(true, false)) {
            assertTrue(TakeKind.boxVertical(direct = true, directRotation = 90, shapeVertical = shape))
            assertFalse(TakeKind.boxVertical(direct = true, directRotation = 0, shapeVertical = shape))
            assertEquals(shape, TakeKind.boxVertical(direct = false, directRotation = 90, shapeVertical = shape))
            // the same as the take records
            assertEquals(TakeKind.playsVertical(1920, 1080, true, 90), TakeKind.boxVertical(true, 90, shape))
        }
        // #363: a 120 px inset on the right: the tabs end where it starts, the strip covers it
        val w = 2340f
        val railW = 205f
        val r = ControlRules.tabsRect(w - 120, railW, w)
        assertEquals(w - 120 - railW, r[0], 0f)
        assertEquals(w - 120, r[1], 0f)
        assertEquals(w - 120, r[2], 0f)
        assertEquals(w, r[3], 0f)
        // ...and on the left, left-handed: after the flip the tabs start at x >= 120
        val (_, insetR) = ControlRules.layoutInsets(120, 0, mirrored = true)
        val m = ControlRules.tabsRect(w - insetR, railW, w)
        assertTrue(ControlRules.mirrorX(m[1], w, mirrored = true) >= 120f)
        assertEquals(0f, ControlRules.mirrorX(m[3], w, mirrored = true), 0f)
    }

    @Test
    fun aLensTapWaitsOnlyForACaptureNotForSaves() {
        // #364: pictures still being saved or fused don't hold the lens
        assertFalse(PhotoMode.capturingIn(PhotoMode.State.SAVING))
        assertFalse(PhotoMode.capturingIn(PhotoMode.State.IDLE))
        assertTrue(PhotoMode.capturingIn(PhotoMode.State.CAPTURING))
        assertTrue(PhotoMode.capturingIn(PhotoMode.State.COUNTDOWN))
        assertTrue(PhotoMode.capturingIn(PhotoMode.State.INTERVAL))
        assertTrue(PhotoMode.capturingIn(PhotoMode.State.STACKING))
    }
}
