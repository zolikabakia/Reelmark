package app.reelmark.camera

import android.Manifest
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.GlyphTurn
import app.reelmark.camera.ui.Hud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 1.1.4: the fixes of review cycle 17 (#419-#441, #26). Each test was checked to fail with its
 *  fix reverted (build/r27_revert.py). */
class Release114Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    private val d = 2.625f   // 420 dpi

    // ---- #432 an open panel doesn't move the upright rows; #425 a tablet's gaps are capped ----

    @Test
    fun anOpenPanelMovesNothingUpright() {
        // 1080x2340 at 420 dpi, a 16:9 clip: the rows under the 60 dp timecode row, over the tabs
        val top = 24 * d + 60 * d
        val bottom = 2340 - 48 * d - 64 * d
        fun rows(open: Boolean) = ControlRules.uprightRows(top, bottom, 1080 / (16f / 9f), (84 + 58 + 52) * d, 70 * d,
                124 * d, open, 48 * d, 120 * d, d)
        val closed = rows(false)
        val open = rows(true)
        for (i in 0..3)
            assertEquals("row $i the same with the panel open", closed[i], open[i], 0.01f)
        assertEquals("the picture keeps its whole height", 1080 / (16f / 9f), open[1], 0.5f)
        assertTrue("the panel under the tools", open[4] >= open[2] + (84 + 58 + 52) * d)
        assertTrue("and on the screen", open[4] + 124 * d <= bottom + 0.01f)
    }

    @Test
    fun aTabletsGapsAreCappedAndTheBlockCentred() {
        val d = 2f
        val top = 100f
        val bottom = 2560f - 200f
        val r = ControlRules.uprightRows(top, bottom, 1600 / (16f / 9f), (84 + 58 + 52) * d, 70 * d, 124 * d, false, 48 * d, 120 * d, d)
        val gap = r[2] - (r[0] + r[1])
        assertEquals("the gap between picture and controls at most 48 dp", 48 * d, gap, 0.01f)
        val lead = r[0] - top - gap
        val tail = bottom - (r[3] + maxOf(70 * d, 124 * d + 6 * d))   // the room under the tools (#448)
        assertEquals("what is left centres the block", lead, tail, 0.5f)
    }

    // ---- #433 no label turn when the screen follows the phone ----

    @Test
    fun noLabelTurnWhenTheScreenFollows() {
        assertEquals(0f, GlyphTurn.target(90, 0, screenFollows = true), 0f)
        assertEquals(0f, GlyphTurn.target(270, 0, screenFollows = true), 0f)
        assertEquals("locked upright, the labels still turn", -90f, GlyphTurn.target(90, 0, screenFollows = false), 0f)
    }

    // ---- #434 a turned toast stays on the screen ----

    @Test
    fun aTurnedToastIsKeptOnTheScreen() {
        assertEquals("a centre near the top is pushed down", 300f, ControlRules.clampCentre(100f, 250f, 50f, 2000f), 0.01f)
        assertEquals("near the bottom, pushed up", 1750f, ControlRules.clampCentre(1990f, 250f, 50f, 2000f), 0.01f)
        assertEquals("inside, unchanged", 900f, ControlRules.clampCentre(900f, 250f, 50f, 2000f), 0.01f)
        assertEquals("longer than the room: centred", 1025f, ControlRules.clampCentre(10f, 1500f, 50f, 2000f), 0.01f)
    }

    // ---- #435 the level when sideways with the screen locked ----

    @Test
    fun theLevelIsThePersonsWhenSidewaysAndLocked() {
        // the screen locked upright (rotation 0), the phone held left side up: labels turned -90
        val q = Level.personRotation(0, -90f)
        assertEquals(3, q)
        // gravity along the screen's -x when held that way: level
        assertEquals(0f, Level.roll(-9.8f, 0f, q), 0.01f)
        assertEquals("upright, nothing changes", 0, Level.personRotation(0, 0f))
        assertEquals("the screen turned, the labels not", 1, Level.personRotation(1, 0f))
    }

    // ---- #436 the upper half is the person's ----

    @Test
    fun theUpperHalfIsThePersons() {
        val w = 1000f
        val h = 2000f
        assertTrue(TouchRules.upperHalf(500f, 100f, w, h, 0f))
        assertFalse(TouchRules.upperHalf(500f, 1900f, w, h, 0f))
        assertTrue("left side up: the screen's left", TouchRules.upperHalf(100f, 1000f, w, h, -90f))
        assertFalse(TouchRules.upperHalf(900f, 1000f, w, h, -90f))
        assertTrue("right side up: the screen's right", TouchRules.upperHalf(900f, 1000f, w, h, 90f))
        assertTrue("upside down: the screen's bottom", TouchRules.upperHalf(500f, 1900f, w, h, 180f))
    }

    // ---- #438 the idle meter counts every sample it reads ----

    /** A microphone giving [blocks] of 10 ms, [perRead] at a time (the rest waiting for readNow). */
    private class FakeMic(val samples: ShortArray, val perRead: Int, val r: AudioMeter.Run) : AudioMeter.Reader {
        var pos = 0
        var pending = 0
        override fun read(buf: ShortArray, off: Int, len: Int): Int {
            if (pos >= samples.size) {
                r.running = false
                return -1
            }
            val n = minOf(len, samples.size - pos)
            System.arraycopy(samples, pos, buf, off, n)
            pos += n
            pending = (perRead - 1) * len
            return n
        }

        override fun readNow(buf: ShortArray, off: Int, len: Int): Int {
            if (pending <= 0 || pos >= samples.size) return 0
            val n = minOf(len, samples.size - pos, pending)
            System.arraycopy(samples, pos, buf, off, n)
            pos += n
            pending -= n
            return n
        }
    }

    private fun meter(samples: ShortArray, perRead: Int, vu: Boolean): Float {
        val r = AudioMeter.Run()
        var last = Float.NaN
        AudioMeter.loop(FakeMic(samples, perRead, r), 1, vu, r) { l, _ -> last = l }
        return last
    }

    private fun sine(ms: Int, amp: Double) = ShortArray(48 * ms) { (amp * 32767 * sin(2 * PI * 1000 * it / 48000.0)).toInt().toShort() }

    @Test
    fun theVuRisesAsFastWhenThePhoneGives20msAtATime() {
        val s = sine(240, 0.5)   // 240 ms: a report at the end both ways (every 30 ms / every 40 ms)
        val by10 = meter(s, 1, true)
        val by20 = meter(s, 2, true)
        assertEquals("the same sound, the same needle", by10, by20, 0.05f)
        assertTrue("still rising", by10 < -6.5f)
    }

    @Test
    fun aLoudSampleInEitherHalfShowsInPeak() {
        val s = sine(40, 0.05)
        s[48 * 20 + 5] = 30000   // in the 10 ms read() of the last 20 ms delivery
        val ppm = meter(s, 2, false)
        assertEquals(20 * kotlin.math.log10(30000 / 32768.0), ppm.toDouble(), 0.1)
    }

    // ---- #431 a take's VU from the real rms ----

    @Test
    fun aTakesVuIsTheIdleMetersForAnySound() {
        // a square wave: the rms is the peak, so the peak's sine equivalent read it 3 dB low
        val ms = 120
        val sq = ShortArray(48 * ms) { if ((it / 24) % 2 == 0) 16384 else -16384 }
        val idle = meter(sq, 1, true)
        val bal = AudioMeter.Ballistics(true)
        var take = 0f
        for (poll in 0 until ms / 40) {
            var sumSq = 0.0
            for (i in 0 until 48 * 40) { val v = sq[poll * 48 * 40 + i] / 32768.0; sumSq += v * v }
            val rms = AudioMeter.rmsOf(sumSq, 48L * 40)
            take = bal.next(0.5, AudioMeter.takeRms(0.5, rms), 40.0)
        }
        assertEquals(0.5, AudioMeter.rmsOf(0.25 * 100, 100), 1e-9)
        assertEquals("the take's needle where the idle one is", idle, take, 0.1f)
        assertEquals("no rms from the recorder: the peak's sine equivalent", 0.5 / 1.414, AudioMeter.takeRms(0.5, -1.0), 1e-9)
    }

    // ---- #440 the key frame after a resume isn't stamped inside the pause ----

    @Test
    fun framesExposedBeforeTheResumeAreLeftOut() {
        val ms = 1_000_000L
        val rule = FramePipeline.StampRule()
        assertEquals(1_000 * ms, rule.stamp(1_000 * ms))
        rule.held = true
        assertEquals(-1L, rule.stamp(1_500 * ms))
        val resume = 3_000 * ms
        rule.release(resume, resume + 50_000 * ms)
        assertEquals("exposed in the pause: left out", -1L, rule.stamp(resume - 30 * ms))
        val first = rule.stamp(resume + 3 * ms)
        assertTrue("the first kept frame at or after the resume", first >= resume)
        assertEquals(resume + 40 * ms, rule.stamp(resume + 40 * ms))
    }

    @Test
    fun aPacedTakesFirstFrameAfterAResumeIsNeverEarlier() {
        val ms = 1_000_000L
        val rule = FramePipeline.StampRule()
        val pace = 1_001_000_000_000L / 30_000L   // ~33.37 ms (29.97)
        rule.setPace(pace)
        rule.stamp(1_000 * ms)
        rule.held = true
        // the frames reach the rule on the monotonic clock (#458); the resume a third of a frame past a
        // grid slot, so the stall rule's nearest slot for the first frame lies before it
        val resume = 1_000 * ms + 240 * pace + 10 * ms
        rule.release(resume, resume + 7_000 * ms)
        assertEquals(-1L, rule.stamp(resume - 10 * ms))
        val first = rule.stamp(resume + 1 * ms)
        assertTrue("paced, still never before the resume ($first)", first >= resume)
    }

    // ---- #441 the needle falls at one speed whatever the call rate ----

    @Test
    fun theNeedleFallsAtOneSpeed() {
        var a = 0f
        repeat(5) { a = Hud.Meters.fall(a, -60f, 40.0) }
        var b = 0f
        repeat(8) { b = Hud.Meters.fall(b, -60f, 25.0) }
        assertEquals("200 ms either way", a, b, 0.01f)
        assertEquals("rising at once", -3f, Hud.Meters.fall(-40f, -3f, 40.0), 0f)
    }

    // ---- #422 a take's track is judged on all its parts ----

    @Test
    fun onePartThatStaysKeepsTheTrack() {
        val steps = MediaItems.trackSteps(listOf("take1" to listOf(MediaItems.Deleted.FAILED),
                "take1" to listOf(MediaItems.Deleted.DELETED), "take2" to listOf(MediaItems.Deleted.DELETED)))
        assertEquals(MediaItems.TrackStep.KEEP, steps["take1"])
        assertEquals(MediaItems.TrackStep.NOW, steps["take2"])
    }

    // ---- #423 the permission asked is the one missing ----

    @Test
    fun theMissingPermissionIsAsked() {
        val granted = setOf(Manifest.permission.READ_MEDIA_VIDEO)
        assertEquals(Manifest.permission.READ_MEDIA_IMAGES, OnboardingScreen.firstMissing(2, 34) { it in granted })
        assertNull(OnboardingScreen.firstMissing(2, 34) { true })
    }

    // ---- #424 sound waits for the microphone's clock, but not past the stop ----

    @Test
    fun soundIsHeldForTheClockUntilTheStop() {
        val t = WebmTiming.SoundTimeline(48000, 1)
        t.begin(1_000_000L, fallback = true, micFrame = 0)
        assertTrue(t.holding(1_050_000L))
        assertFalse("at most HOLD_US", t.holding(1_000_000L + WebmTiming.HOLD_US))
        t.endHold()
        assertFalse("the take stops: no more waiting", t.holding(1_010_000L))
        val clocked = WebmTiming.SoundTimeline(48000, 1)
        clocked.begin(1_000_000L, fallback = false, micFrame = 0)
        assertFalse("the microphone's own clock: nothing held", clocked.holding(1_010_000L))
    }

    // ---- #426 sideways between the bars at 360 dp: the buttons never over the card or meters ----

    @Test
    fun narrowBarsHideTheButtonsRatherThanCoverAnything() {
        val d = 2f
        // 360 dp wide: a 50 dp histogram from 8 dp, a 150 dp card in the middle, meters from 300 dp
        val r = ControlRules.barsRoundButtons(8 * d, 50 * d, 180 * d, 150 * d, 40 * d, 0f, 40 * d, d, metersL = 300 * d)
        val cardL = 180 * d - 75 * d - 6 * d
        val cardR = 180 * d + 75 * d + 6 * d
        assertEquals("one each side of the card", 2f, r[0], 0f)
        assertTrue("small but usable", r[1] >= 28 * d)
        assertTrue("left clear of the card", r[2] + r[1] <= cardL + 0.01f)
        assertTrue("right clear of the card", r[3] >= cardR - 0.01f)
        assertTrue("right clear of the meters", r[3] + r[1] <= 300 * d - 6 * d + 0.01f)
    }

    @Test
    fun noRoomAtAllHidesTheButtons() {
        val d = 2f
        val r = ControlRules.barsRoundButtons(8 * d, 100 * d, 180 * d, 150 * d, 10 * d, 0f, 40 * d, d, metersL = 262 * d)
        assertEquals(3f, r[0], 0f)
    }

    // ---- #428 a muxer that fails at its end keeps a take that holds data ----

    @Test
    fun aTakeWithDataIsKeptWhenTheEndFails() {
        assertTrue(WebmTiming.keepAfterStopFailure(5_000_000L, writeFailed = false))
        assertTrue(WebmTiming.keepAfterStopFailure(0L, writeFailed = true))
        assertFalse(WebmTiming.keepAfterStopFailure(0L, writeFailed = false))
    }

    // ---- #420 a huge picture is decoded smaller ----

    @Test
    fun aHugePictureIsDecodedWithinTheCanvasLimit() {
        assertEquals(1, ViewerRules.sampleSize(4000, 3000, 4096, 24_000_000L))
        // 200 MP square-ish: the pixels decide, not the side
        val s = ViewerRules.sampleSize(16384, 12288, 16384, 24_000_000L)
        assertTrue(16384L / s * (12288L / s) <= 24_000_000L)
        assertEquals("the long side decides", 3, ViewerRules.sampleSize(12000, 1000, 4096, 24_000_000L))
    }

    // ---- #419 the redraw loop stops when nothing moves ----

    @Test
    fun theViewerStopsTickingWhenIdle() {
        assertFalse(ViewerRules.keepTicking(playing = false, scrubbing = false))
        assertTrue(ViewerRules.keepTicking(playing = true, scrubbing = false))
        assertTrue(ViewerRules.keepTicking(playing = false, scrubbing = true))
    }

    // ---- #26 the proxy's sound and picture lie side by side ----

    @Test
    fun theProxysSamplesAreInterleaved() {
        val video = (0 until 30).map { it * 33_333L }
        val audio = (0 until 47).map { it * 21_333L }
        val order = ClipRecorder.interleaved(video, audio)
        assertEquals(77, order.size)
        val times = order.map { it.second }
        for (i in 1 until times.size)
            assertTrue("in time order at $i", times[i] >= times[i - 1])
        assertTrue("sound before the first frame's successor", order.indexOfFirst { it.first } < 3)
    }
}
