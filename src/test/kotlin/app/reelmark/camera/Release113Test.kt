package app.reelmark.camera

import app.reelmark.camera.ui.GlyphTurn
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 1.1.3: the re-fixes of #408 (#415, #416), #410 (#417) and #413 (#418). */
class Release113Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- #415 TalkBack reaches every control of the viewer ----

    @Test
    fun theViewersControlsAreListedForTalkBack() {
        val clip = ViewerRules.controls(photo = false, hasProxy = true, hasProcessed = false, hasRaw = false)
        assertEquals(listOf(ViewerRules.Control.BACK, ViewerRules.Control.OPEN_IN, ViewerRules.Control.POSITION, ViewerRules.Control.FRAME_BACK,
                ViewerRules.Control.PLAY, ViewerRules.Control.FRAME_FORWARD, ViewerRules.Control.SOUND, ViewerRules.Control.PROXY), clip)
        assertFalse("no proxy, no proxy control", ViewerRules.Control.PROXY in ViewerRules.controls(false, false, false, false))
        val pair = ViewerRules.controls(photo = true, hasProxy = false, hasProcessed = true, hasRaw = true)
        assertEquals(listOf(ViewerRules.Control.BACK, ViewerRules.Control.OPEN_IN, ViewerRules.Control.PROCESSED, ViewerRules.Control.RAW), pair)
        fun l(c: ViewerRules.Control, playing: Boolean = false, muted: Boolean = false, proxy: Boolean = false, raw: Boolean = false) =
                ViewerRules.label(c, playing, muted, proxy, raw, "JPEG", "00:00:01:00", "00:00:05:00")
        assertEquals("Close the viewer", l(ViewerRules.Control.BACK))
        assertEquals("Play", l(ViewerRules.Control.PLAY))
        assertEquals("Pause", l(ViewerRules.Control.PLAY, playing = true))
        assertEquals("Sound off", l(ViewerRules.Control.SOUND, muted = true))
        assertEquals("Position 00:00:01:00 of 00:00:05:00", l(ViewerRules.Control.POSITION))
        assertEquals("Showing the JPEG", l(ViewerRules.Control.PROCESSED))
        assertEquals("Showing the RAW", l(ViewerRules.Control.RAW, raw = true))
        // every control has words of its own
        val all = ViewerRules.Control.entries.map { l(it) }
        assertEquals(all.size, all.toSet().size)
    }

    // ---- #416 a new clip starts afresh, a WebM steps by its own frame ----

    @Test
    fun theNextClipStartsAfresh() {
        val s = ViewerRules.ClipState()
        s.wantedMs = 4_200
        s.durationMs = 5_000
        s.frameMs = 41.7
        s.videoW = 1920
        s.videoH = 1080
        s.prepared = true
        s.scrubbing = true
        s.reset()
        assertEquals(-1L, s.wantedMs)
        assertEquals(0L, s.durationMs)
        assertEquals(ViewerRules.DEFAULT_FRAME_MS, s.frameMs, 1e-9)
        assertEquals(16, s.videoW)
        assertEquals(9, s.videoH)
        assertFalse(s.prepared)
        assertFalse(s.scrubbing)
    }

    @Test
    fun aWebmStepsByItsOwnFrame() {
        assertEquals(41.667, ViewerRules.frameMsFromRate(24f), 1e-3)
        assertEquals(1000.0 / 23.976, ViewerRules.frameMsFromRate(23.976f), 1e-3)
        assertEquals(ViewerRules.DEFAULT_FRAME_MS, ViewerRules.frameMsFromRate(0f), 1e-9)
        // the first frames' times of a 24 fps clip, one a bit late
        val us = listOf(0L, 41_667L, 83_333L, 125_000L, 170_000L, 208_333L)
        assertEquals(41.667, ViewerRules.frameMsFromStamps(us), 0.01)
        assertEquals(ViewerRules.DEFAULT_FRAME_MS, ViewerRules.frameMsFromStamps(listOf(5L)), 1e-9)
    }

    // ---- #417 the meter during a take moves as it does when idle ----

    @Test
    fun theTakesMeterHasTheIdleMetersBallistics() {
        for (vu in listOf(true, false)) {
            // the same steady tone, 400 ms of it: idle in 10 ms blocks, in a take as 40 ms polls of
            // the recorder's peak
            val idle = AudioMeter.Ballistics(vu)
            val take = AudioMeter.Ballistics(vu)
            val peak = 0.5
            val rms = peak / 1.414
            var a = 0f
            var b = 0f
            repeat(40) { a = idle.next(peak, rms, 10.0) }
            repeat(10) { b = take.next(peak, peak / 1.414, 40.0) }
            assertEquals("${if (vu) "VU" else "Peak"}: the same level after the same time", a, b, 1e-4f)
            // and on the way up, at 100 ms
            val idle2 = AudioMeter.Ballistics(vu)
            val take2 = AudioMeter.Ballistics(vu)
            repeat(10) { a = idle2.next(peak, rms, 10.0) }
            repeat(2) { b = take2.next(peak, peak / 1.414, 50.0) }
            assertEquals(a, b, 1e-4f)
        }
        // the same scale: a full-scale sine reads 0 dB either way
        assertEquals(0f, AudioMeter.Ballistics(false).next(1.0, 0.707, 40.0), 1e-3f)
        val vu = AudioMeter.Ballistics(true)
        var v = 0f
        repeat(200) { v = vu.next(1.0, 1.0 / 1.414, 40.0) }
        assertEquals(0f, v, 0.01f)
        assertEquals(-90f, AudioMeter.Ballistics(false).next(0.0, 0.0, 40.0), 0f)
    }

    // ---- #418 the rest of the camera screen's text turns ----

    @Test
    fun aTurnedViewLaysOutInTheSwappedBox() {
        assertFalse(GlyphTurn.quarter(0f))
        assertTrue(GlyphTurn.quarter(90f))
        assertTrue(GlyphTurn.quarter(-90f))
        assertFalse(GlyphTurn.quarter(180f))
        assertFalse("early in the turn's animation", GlyphTurn.quarter(30f))
        // the storage card (190 x 48 dp) turned a quarter lays out in a 48 x 190 box: stacked
        assertArrayEquals(floatArrayOf(48f, 190f), GlyphTurn.box(190f, 48f, 90f), 0f)
        assertArrayEquals(floatArrayOf(190f, 48f), GlyphTurn.box(190f, 48f, 180f), 0f)
        assertArrayEquals(floatArrayOf(190f, 48f), GlyphTurn.box(190f, 48f, 0f), 0f)
    }
}
