package app.reelmark.camera

import android.content.pm.ActivityInfo
import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.WebmTiming
import net.sourceforge.opencamera.cameracontroller.CameraController2
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.0: the person's requests and the fixes of review cycle 20 (#494-#504). Each test was checked to fail with
 *  its fix reverted (build/r36_revert.py, output in build/r36_revert.txt). */
class Release130Test {

    // ---- #498 zoom ----

    @Test
    fun aPhysicalLensZoomsByItsCropRegionWhereTheCameraTakesOne() {
        assertNull("crop region listed, a digital zoom: it zooms", CameraController2.reelmarkPhysicalZoomRefusal(true, 4f))
        assertNotNull("no crop region for a physical lens", CameraController2.reelmarkPhysicalZoomRefusal(false, 4f))
        assertNotNull("no digital zoom", CameraController2.reelmarkPhysicalZoomRefusal(true, 1f))
        // 2x of a 4000x3000 array: its centred half
        assertArrayEquals(intArrayOf(1000, 750, 3000, 2250), CameraController2.reelmarkCropFor(4000, 3000, 2f))
        assertArrayEquals("never under 1x", intArrayOf(0, 0, 4000, 3000), CameraController2.reelmarkCropFor(4000, 3000, 0.5f))
    }

    @Test
    fun aLensWhoseZoomRunsFrom1xTo1xCantZoom() {
        assertFalse("the emulator's back lens: 1.0x to 1.0x", ControlRules.zoomUseful(1f, 1f))
        assertTrue(ControlRules.zoomUseful(1f, 2f))
    }

    @Test
    fun reelmarksOwnZoomCropsThePictureItTakes() {
        assertEquals(2f, DigitalZoom.clamp(2.04f), 1e-4f)
        assertEquals("at most 4x", DigitalZoom.MAX, DigitalZoom.clamp(9f), 1e-4f)
        assertEquals("never under 1x", 1f, DigitalZoom.clamp(0.3f), 1e-4f)
        val steps = DigitalZoom.steps()
        assertEquals(1f, steps.first(), 1e-4f)
        assertEquals(DigitalZoom.MAX, steps.last(), 1e-4f)
        // the pipeline: 2x shows the centred half of the same crop, both ways
        val one = FramePipeline.mapping(1080, 1920, 0, false, 1080, 1920)
        val two = FramePipeline.mapping(1080, 1920, 0, false, 1080, 1920, 2f)
        assertEquals((one[2] - one[0]) / 2, two[2] - two[0], 1e-4f)
        assertEquals(0.25f, two[0], 1e-4f)
        assertEquals(0.75f, two[2], 1e-4f)
        // a photo: the centred half of its 4:3 crop
        assertArrayEquals(intArrayOf(1020, 771, 2040, 1530), PhotoRules.crop(4080, 3072, PhotoRules.Aspect.A4_3, 2f))
        assertTrue("a zoomed photo is cropped even when its shape is right", PhotoRules.needsCrop(4080, 3060, PhotoRules.Aspect.A4_3, 2f))
        // a take can't come straight from the camera while zoomed
        assertFalse(TakeKind.direct(false, false, app.reelmark.camera.rec.Formats.VideoCodec.HEVC10, noLook = true, allowed = true,
                gpuTenBit = false, gpuHlg = false, zoomed = true))
        assertTrue(TakeKind.direct(false, false, app.reelmark.camera.rec.Formats.VideoCodec.HEVC10, noLook = true, allowed = true,
                gpuTenBit = false, gpuHlg = false, zoomed = false))
    }

    // ---- #499 the meter's chain ----

    @Test
    fun theMeterChainSumsUpEachStageFromTheSoundToTheScreen() {
        val c = MeterChain("test", everyNs = 1_000_000_000L)
        val ms = 1_000_000L
        // captured at 0, read at 10 ms, on the meter at 30, drawn at 40
        assertNull(c.note(0, 10 * ms, 30 * ms, 40 * ms))
        val line = c.note(1000 * ms, 1020 * ms, 1040 * ms, 1060 * ms, nowNs = 2000 * ms)
        assertNotNull("summed up once a second has passed", line)
        assertTrue(line!!, line.contains("sound to screen 50 ms on average, the longest 60 ms"))
        assertTrue(line, line.contains("read after 15"))
        // MediaRecorder gives no capture time: the whole chain can't be measured, the rest can
        val m = MeterChain("mp4")
        m.note(-1, 10 * ms, 20 * ms, 30 * ms)
        assertTrue(m.summary(), m.summary().contains("not measurable"))
        assertTrue(m.summary(), m.summary().contains("on the meter after 10"))
    }

    @Test
    fun theMeterReadsAlongsideAnMp4TakeOnlyWhileItHearsTheMicrophone() {
        // the first 0.8 s: given the benefit of the doubt
        assertTrue(MeterChain.tapLive(nowMs = 500, lastHeardMs = -1, startedMs = 0))
        // heard within 1.5 s: live
        assertTrue(MeterChain.tapLive(nowMs = 5000, lastHeardMs = 4000, startedMs = 0))
        // only exact zeros since (Android silencing a second reader): MediaRecorder's peak instead
        assertFalse(MeterChain.tapLive(nowMs = 5000, lastHeardMs = -1, startedMs = 0))
        assertFalse(MeterChain.tapLive(nowMs = 5000, lastHeardMs = 3000, startedMs = 0))
    }

    @Test
    fun aWebmBlocksCaptureAndReadTimesReachTheMeter() {
        val s = WebmTiming.LevelSum()
        s.add(1000, 0.5, 480, capturedNs = 123_000_000L, readAtNs = 130_000_000L)
        val t = s.take()
        assertEquals(123_000_000.0, t[3], 0.5)
        assertEquals(130_000_000.0, t[4], 0.5)
        assertEquals("the newest times kept until a newer block", 123_000_000.0, s.take()[3], 0.5)
    }

    // ---- #503 Media and the viewer turn again with auto-rotate off ----

    @Test
    fun offTheCameraScreenAutoRotateOffKeepsTheSystemsOwnRule() {
        assertEquals("the camera screen: fixed (#489)", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
                SettingsScreen.orientationRequest(-1, false, 0, autoRotate = false, userRotation = 0, place = SettingsScreen.Companion.Place.CAMERA))
        assertEquals("Media and Settings: the system's own rule, its rotate button offered", ActivityInfo.SCREEN_ORIENTATION_FULL_USER,
                SettingsScreen.orientationRequest(-1, false, 0, autoRotate = false, userRotation = 0, place = SettingsScreen.Companion.Place.OTHER_TAB))
        assertEquals("the viewer follows the phone", ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR,
                SettingsScreen.orientationRequest(0, false, 0, autoRotate = false, userRotation = 0, place = SettingsScreen.Companion.Place.VIEWER))
    }

    // ---- #501, #504 messages sideways ----

    @Test
    fun withAPanelOpenASidewaysMessageHasThePicturesWidth() {
        val d = 2.625f
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2400f - 24 * d, 1080f, 16f / 9f, d)   // the navigation bar at the side
        assertTrue(land.side)
        val tcBottom = ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)[1]
        val t = ControlRules.landscapeToast(land, tcBottom, d, panelOpen = true)
        val width = t[2] / d
        assertTrue("a 60-character message fits ($width dp; it was cut to ~17 characters)", width >= 60 * 7f)
        val height = (if (t.getOrElse(5) { 0f } > 0f) ControlRules.TOAST_SLIM_PAD_DP + ControlRules.TOAST_SLIM_LINE_DP
        else ControlRules.TOAST_PAD_DP + ControlRules.TOAST_LINE_DP) * d
        val box = floatArrayOf(t[0] - t[2] / 2, t[1], t[0] + t[2] / 2, t[1] + height)
        val p = land.pic
        assertFalse("clear of the picture", box[1] < p[3] && box[3] > p[1] && box[0] < p[2] && box[2] > p[0])
        assertFalse("clear of the panel", box[2] > ControlRules.landscapePanel(land, tcBottom, d)[0] &&
                box[0] < ControlRules.landscapePanel(land, tcBottom, d)[2] && box[3] > ControlRules.landscapePanel(land, tcBottom, d)[1])
    }

    @Test
    fun aLowBandBesideThePictureTakesASlimMessage() {
        // the emulator's phone turned sideways: the picture centred with bands of 29 dp above and below it, too low
        // for the usual 36 dp message, which then lay over the timecode cut to ~17 characters
        val d = 2.625f
        val pic = floatArrayOf(440f, 77f, 1908f, 940f)
        val land = ControlRules.Landscape(true, pic, floatArrayOf(2000f, 0f, 2200f, 1017f), floatArrayOf(2200f, 0f, 2336f, 1017f),
                floatArrayOf(0f, 0f, 430f, 1017f), floatArrayOf(0f, 0f, 0f, 0f))
        val t = ControlRules.landscapeToast(land, 120f, d, panelOpen = true)
        assertEquals("slim", 1f, t[5], 0f)
        assertTrue("the picture's width (${t[2] / d} dp)", t[2] >= pic[2] - pic[0] - 20 * d)
        val bottom = t[1] + (ControlRules.TOAST_SLIM_PAD_DP + ControlRules.TOAST_SLIM_LINE_DP) * d
        assertTrue("in the band above the picture ($bottom <= ${pic[1]})", t[1] >= 0f && bottom <= pic[1])
    }

    @Test
    fun inTheStripsAMessageLiesInAnEmptyPlaceOrTheReadoutsFade() {
        val d = 2f
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2560f, 1600f, 16f / 9f, d)
        assertFalse(land.side)
        val t = ControlRules.landscapeToast(land, land.info[3], d)
        assertEquals("no panel: not over the readouts", 0f, t[4], 0f)
        assertTrue("under the bottom strip's row", t[1] >= land.info2[1] + ControlRules.LAND_BOTTOM_DP * d)
        val open = ControlRules.landscapeToast(land, land.info[3], d, panelOpen = true)
        assertEquals("a panel open: over the top strip, the readouts faded", 1f, open[4], 0f)
    }

    // ---- #497 the monitoring tools' settings ----

    @Test
    fun aToolAlreadyOnShowsItsSettingsRatherThanTurningOff() {
        // level on (settings shown), then zebra on: zebra's settings
        assertEquals(true to 5, ControlRules.toolTap(5, on = false, shown = 6, hasOptions = true))
        // a tap on the level, still on: its settings again, it stays on (1.2.x turned it off)
        assertEquals(true to 6, ControlRules.toolTap(6, on = true, shown = 5, hasOptions = true))
        // a tap on the tool whose settings show: off
        assertEquals(false to -1, ControlRules.toolTap(6, on = true, shown = 6, hasOptions = true))
        // false colour has no settings: a tap on it while on turns it off, the shown settings stay
        assertEquals(false to 5, ControlRules.toolTap(0, on = true, shown = 5, hasOptions = false))
    }

    // ---- #500 a slimmer histogram sideways ----

    @Test
    fun theHistogramIsSlimmerInTheSidewaysColumn() {
        // 1.4.0 (#531): the person asked for the room back; it grows with the column, at most 110 dp
        val d = 2.625f
        val r = ControlRules.landscapeInfoRows(0f, 1000f * d, d)
        assertTrue("at most its maximum", (r[5] - r[4]) / d <= LayoutRules.LAND_HIST_MAX_DP + 0.01f)
        val short = ControlRules.landscapeInfoRows(0f, 310f * d, d)
        assertTrue("its least on a column with no room to spare", (short[5] - short[4]) / d <= 32f)
    }
}
