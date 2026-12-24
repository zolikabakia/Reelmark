package app.reelmark.camera

import android.Manifest
import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.Hud
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** 1.1.6: the fixes of review cycle 18. Each test was checked to fail with its fix reverted
 *  (build/r29_revert.py; its output in build/r29_revert.txt). */
class Release116Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- #448 on a short screen an open panel never covers the tools ----

    @Test
    fun anOpenPanelLeavesTheToolsClearOnAShortScreen() {
        val d = 2.625f   // 1080x1920 at 420 dpi with three-button navigation: ~731 dp tall
        val top = 24 * d + 60 * d
        val bottom = 1920 - 48 * d - 64 * d
        val controlsH = (84 + 58 + 52) * d
        fun rows(open: Boolean) = ControlRules.uprightRows(top, bottom, 1080 / (16f / 9f), controlsH, 70 * d, 124 * d, open, 48 * d, 120 * d, d)
        val closed = rows(false)
        val open = rows(true)
        for (i in 0..4) assertEquals("row $i the same open or closed", closed[i], open[i], 0.01f)
        assertTrue("the panel under the tools (${open[4]} vs ${open[2] + controlsH})", open[4] >= open[2] + controlsH - 0.01f)
        assertTrue("and on the screen", open[4] + 124 * d <= bottom + 0.01f)
    }

    // ---- #452 Peak shows every block's transient ----

    private class FakeMic(val samples: ShortArray, val r: AudioMeter.Run) : AudioMeter.Reader {
        var pos = 0
        override fun read(buf: ShortArray, off: Int, len: Int): Int {
            if (pos >= samples.size) {
                r.running = false
                return -1
            }
            val n = minOf(len, samples.size - pos)
            System.arraycopy(samples, pos, buf, off, n)
            pos += n
            return n
        }
    }

    @Test
    fun aLoudSampleInTheFirstOfThreeBlocksShowsInPeak() {
        val s = ShortArray(48 * 30) { (0.05 * 32767 * sin(2 * PI * 1000 * it / 48000.0)).toInt().toShort() }
        s[5] = 30000   // in the first 10 ms block; the report comes after the third
        val r = AudioMeter.Run()
        var last = Float.NaN
        AudioMeter.loop(FakeMic(s, r), 1, false, r) { l, _ -> last = l }
        assertEquals(20 * kotlin.math.log10(30000 / 32768.0), last.toDouble(), 0.1)
    }

    // ---- #454 the upper half is judged in the picture box ----

    @Test
    fun theTapIsJudgedInThePictureBox() {
        // a 1080 x 608 box upright holding the camera view 1080 x 1920, centred (top -656)
        val p = TouchRules.boxPoint(540f, 700f, 1080f, 1920f, 0f, -656f, 0f, 1f)
        assertTrue("near the box's top", TouchRules.upperHalf(p[0], p[1], 1080f, 608f, 0f))
        val flipped = TouchRules.boxPoint(540f, 700f, 1080f, 1920f, 0f, -656f, 180f, 1f)
        assertFalse("Flip (turned 180): the lower half", TouchRules.upperHalf(flipped[0], flipped[1], 1080f, 608f, 0f))
        val mirrored = TouchRules.boxPoint(900f, 960f, 1080f, 1920f, 0f, -656f, 0f, -1f)
        assertFalse("labels turned 90 (top at the right), mirrored: the left, lower", TouchRules.upperHalf(mirrored[0], mirrored[1], 1080f, 608f, 90f))
    }

    // ---- #450 in a very narrow window the round buttons stay reachable ----

    @Test
    fun aVeryNarrowWindowKeepsTheRoundButtonsInTheCardsPlace() {
        val d = 2f
        // 260 dp wide between the bars: histogram 52 dp, card 67.6 dp at the centre, meters from 202 dp
        val r = ControlRules.barsRoundButtons(0f, 52 * d, 130 * d, 67.6f * d, 26.2f * d, 0f, 40 * d, d, metersL = 202 * d)
        val cardL = 130 * d - 33.8f * d - 6 * d
        val cardR = 130 * d + 33.8f * d + 6 * d
        assertEquals("in the card's place", 3f, r[0], 0f)
        assertTrue("big enough to tap (${r[1] / d} dp)", r[1] >= 28 * d)
        assertTrue("within the card's place", r[2] >= cardL - 0.01f && r[3] + r[1] <= cardR + 0.01f)
        assertTrue("side by side", r[2] + r[1] <= r[3])
    }

    // ---- #453 each granted permission's block is forgotten ----

    @Test
    fun aGrantedPhotosPermissionForgetsItsBlock() {
        val keys = OnboardingScreen.blockedToClear(2, 34) { it == Manifest.permission.READ_MEDIA_IMAGES }
        assertTrue(keys.toString(), "blocked_" + Manifest.permission.READ_MEDIA_IMAGES in keys)
        assertFalse("videos not granted: its block stays", "blocked_" + Manifest.permission.READ_MEDIA_VIDEO in keys)
    }

    // ---- #456 the peak hold never freezes on a clock that went back ----

    @Test
    fun thePeakHoldLetsGoWhateverTheClock() {
        assertFalse("held for 1.5 s", Hud.Meters.peakReleases(-30f, -10f, 1_000L, 2_400L))
        assertTrue("then let go", Hud.Meters.peakReleases(-30f, -10f, 1_000L, 2_600L))
        assertTrue("a louder level at once", Hud.Meters.peakReleases(-5f, -10f, 1_000L, 1_001L))
        assertTrue("the time read before the peak's (a clock set back): let go", Hud.Meters.peakReleases(-30f, -10f, 1_000_000L, 400_000L))
    }

    // ---- #457 the WebM level never loses a block ----

    @Test
    fun theWebmLevelCountsEveryBlock() {
        val sum = WebmTiming.LevelSum()
        val blocks = 100_000
        val adder = Thread { repeat(blocks) { sum.add(16384, 100 * 0.25, 100) } }
        var counted = 0L
        var badRms = 0
        adder.start()
        while (adder.isAlive) {
            val t = sum.take()
            if (t[2] > 0 && kotlin.math.abs(t[1] - 0.5) > 1e-9) badRms++
            counted += t[2].toLong()
        }
        adder.join()
        counted += sum.take()[2].toLong()
        assertEquals("every sample counted", blocks * 100L, counted)
        assertEquals("every take's rms right", 0, badRms)
    }

    // ---- #458 a camera on a clock of its own keeps its frames after a resume ----

    @Test
    fun framesOnAnotherClockAreKeptAfterAResume() {
        val s = 1_000_000_000L
        val ms = 1_000_000L
        val rule = FramePipeline.StampRule()
        rule.held = true
        rule.release(10 * s, 12 * s)
        assertEquals("a clock from 0: kept", 1 * ms, rule.stamp(1 * ms))
        assertEquals(34 * ms, rule.stamp(34 * ms))
        val m = 50 * s
        val r2 = FramePipeline.StampRule()
        r2.release(m, m + 30 * ms)
        assertEquals("judged on the monotonic resume only", m + 20 * ms, r2.stamp(m + 20 * ms))
    }
}
