package app.reelmark.camera

import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.LutLibrary
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.Transfer
import app.reelmark.camera.rec.ColourShader
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.AnalysisRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 1.1.8: the fixes of review cycle 19. Each test was checked to fail with its fix reverted
 *  (build/r31_revert.py; its output in build/r31_revert.txt). */
class Release118Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- #469 the camera closing mid-capture frees the shutter ----

    @Test
    fun aPressBeingTakenEndsWhenTheCameraCloses() {
        for (s in listOf(PhotoMode.State.CAPTURING, PhotoMode.State.INTERVAL, PhotoMode.State.COUNTDOWN, PhotoMode.State.STACKING))
            assertEquals("$s", PhotoMode.State.IDLE, PhotoMode.stateAfterClose(s))
        assertEquals("pictures in hand are still saved", PhotoMode.State.SAVING, PhotoMode.stateAfterClose(PhotoMode.State.SAVING))
        assertEquals(PhotoMode.State.IDLE, PhotoMode.stateAfterClose(PhotoMode.State.IDLE))
    }

    // ---- #471 an HLG take's proxy and stills are turned into Rec.709 SDR ----

    @Test
    fun anHlgSessionsDerivedPicturesAreConvertedToRec709() {
        assertEquals(ColourPlan.Convert.HLG_TO_709, TakeKind.derivedConvert(Formats.VideoCodec.HDR_HLG, TakeKind.RANGE_HLG10))
        assertEquals("a still: the session decides", ColourPlan.Convert.HLG_TO_709, TakeKind.derivedConvert(null, TakeKind.RANGE_HLG10))
        assertEquals("an SDR session: nothing", ColourPlan.Convert.NONE, TakeKind.derivedConvert(Formats.VideoCodec.HDR_HLG, 0L))
        assertEquals("a look or log converts already", ColourPlan.Convert.FROM_HLG,
                TakeKind.derivedConvert(Formats.VideoCodec.HDR_HLG, TakeKind.RANGE_HLG10, ColourPlan.Convert.FROM_HLG))
        assertTrue("the GPU draws it", ColourShader.fragment(false, ColourPlan.Convert.HLG_TO_709, false, Lut.Interp.TETRAHEDRAL).contains("c = hlgTo709(c);"))
    }

    @Test
    fun hlgToRec709KeepsWhiteAndGrey() {
        // 1.2.2 (#475): reference white sits under SDR white with room for the highlights above it
        // (1.1.8 put it at 1.0 and clipped everything brighter), and colours outside BT.709 go towards
        // grey of the same luminance (Gamut.fit) instead of each channel being clipped
        val white = Transfer.hlgTo709(0.75, 0.75, 0.75)   // HLG reference white
        for (c in white) assertEquals("reference white near 91 % of SDR", 0.91, c, 0.02)
        val grey = Transfer.hlgTo709(0.378, 0.378, 0.378)   // 18 % of reference white in HLG
        for (c in grey) assertEquals("mid grey as Rec.709's (under the roll-off)", Transfer.rec709(0.18), c, 0.01)
        val red = Transfer.hlgTo709(0.75, 0.0, 0.0)
        assertTrue("BT.2020 red stays the reddest channel", red[0] > red[1] && red[0] > red[2])
        for (c in red) assertTrue("inside 0..1", c in 0.0..1.0)
        // an orange keeps its hue order after the primaries' change
        val orange = Transfer.hlgTo709(0.75, 0.5, 0.0)
        assertTrue("red over green over blue", orange[0] > orange[1] && orange[1] > orange[2])
    }

    // ---- #470 the LUT in use isn't deleted during a take ----

    @Test
    fun theLutInUseWaitsForTheTakeToStop() {
        assertNotNull(LutLibrary.deleteRefusal("i:Film.cube", "i:Film.cube", recording = true))
        assertNull("not recording: it may go", LutLibrary.deleteRefusal("i:Film.cube", "i:Film.cube", recording = false))
        assertNull("another LUT: it may go", LutLibrary.deleteRefusal("i:Other.cube", "i:Film.cube", recording = true))
    }

    // ---- #462 a very short screen never grows the picture over the tools ----

    @Test
    fun aVeryShortScreenKeepsThePanelClearOfTheTools() {
        val d = 2.625f
        val bottom = 420 * d   // the rows area only ~420 dp tall (split screen)
        val controlsH = (84 + 58 + 52) * d
        val pictureMax = 1080 / (16f / 9f)
        for (open in listOf(false, true)) {
            val r = ControlRules.uprightRows(0f, bottom, pictureMax, controlsH, 70 * d, 124 * d, open, 48 * d, 120 * d, d)
            assertTrue("the picture never past its room (${r[1] / d} dp)", r[1] <= pictureMax && r[1] >= 0f)
            assertTrue("the panel under the tools", r[4] >= r[2] + controlsH - 0.01f)
            assertTrue("the storage row on the screen", r[3] + 70 * d <= bottom + 0.01f)
        }
    }

    // ---- #463 a WebM take's meter is VU from its kind ----

    @Test
    fun theTakeMetersBallisticsComeFromTheTakesKind() {
        assertTrue(AudioMeter.takeVu(vuChosen = true, webm = true))
        assertFalse("MP4: only a peak", AudioMeter.takeVu(vuChosen = true, webm = false))
        assertFalse("Peak chosen", AudioMeter.takeVu(vuChosen = false, webm = true))
    }

    // ---- #464 one full scale for the WebM peak and rms ----

    @Test
    fun theWebmPeakUsesTheFullScaleOfItsRms() {
        val s = WebmTiming.LevelSum()
        s.add(16384, 0.25 * 100, 100)
        val t = s.take()
        assertEquals("half scale", 0.5, t[0], 1e-12)
        assertEquals("as its rms", t[1], t[0], 1e-12)
        s.add(32768, 1.0, 1)
        assertEquals(1.0, s.take()[0], 1e-12)
    }

    // ---- #472 an empty WebM poll isn't silence ----

    @Test
    fun emptyPollsDontPumpTheTakeMeter() {
        for (vu in listOf(true, false)) {
            val full = AudioMeter.Ballistics(vu)
            val gappy = AudioMeter.Ballistics(vu)
            var a = 0f
            var b: Float? = null
            // a steady sine (peak 0.5, rms 0.354) for 400 ms: 10 full polls of 40 ms, or polls that
            // alternate empty and full (each full one then holds 80 ms of sound)
            repeat(10) { a = AudioMeter.takeReading(full, doubleArrayOf(0.5, 0.3536, 40.0), 40.0) ?: a }
            repeat(5) {
                b = AudioMeter.takeReading(gappy, doubleArrayOf(0.0, 0.0, 0.0), 40.0) ?: b
                b = AudioMeter.takeReading(gappy, doubleArrayOf(0.5, 0.3536, 80.0), 40.0) ?: b
            }
            assertEquals("${if (vu) "VU" else "Peak"}: within 0.5 dB of all-full", a, b ?: -90f, 0.5f)
        }
        assertEquals("an MP4 reading (no length) is timed by its poll", -6.02f,
                AudioMeter.takeReading(AudioMeter.Ballistics(false), doubleArrayOf(0.5, -1.0), 40.0) ?: 0f, 0.05f)
    }

    // ---- #468 the camera screen's work stops behind the other tabs ----

    @Test
    fun theCameraScreensWorkRunsOnlyOnTheCameraTab() {
        assertTrue(AnalysisRules.runs(toolOn = true, cameraTab = true, resumed = true))
        assertFalse("Media or Settings shown", AnalysisRules.runs(toolOn = true, cameraTab = false, resumed = true))
        assertFalse("in the background", AnalysisRules.runs(toolOn = true, cameraTab = true, resumed = false))
        assertFalse("the tool off", AnalysisRules.runs(toolOn = false, cameraTab = true, resumed = true))
    }
}
