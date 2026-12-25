package app.reelmark.camera

import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.FaceBoxes
import net.sourceforge.opencamera.cameracontroller.CameraController2
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.2: the fixes from the validation of 1.3.0 and 1.3.1 (#505-#511). Each test was checked to fail with its fix
 *  reverted (build/r38_revert.py, output in build/r38_revert.txt). */
class Release132Test {

    // ---- #505 the volume key drives the same zoom as a pinch and the panel ----

    @Test
    fun theVolumeKeyZoomsByReelmarksCropWhereTheLensCant() {
        assertEquals("the lens's own zoom first", DigitalZoom.Way.CAMERA, DigitalZoom.way(cameraCanZoom = true, slowMotion = false))
        assertEquals("else Reelmark's crop (1.3.0 said 'This lens can't zoom')", DigitalZoom.Way.CROP,
                DigitalZoom.way(cameraCanZoom = false, slowMotion = false))
        assertEquals("one press up: 1.2x", 1.2f, DigitalZoom.keyStep(1f, +1), 1e-4f)
        assertEquals("never under 1x", 1f, DigitalZoom.keyStep(1f, -1), 1e-4f)
        assertEquals("never over the most", DigitalZoom.MAX, DigitalZoom.keyStep(DigitalZoom.MAX, +1), 1e-4f)
    }

    // ---- #506 the fused HDR picture is zoomed; DNGs keep the whole frame ----

    @Test
    fun aFusedHdrIsCroppedByTheZoomAndADngIsNot() {
        assertEquals(2f, PhotoSaver.zoomFor(PhotoSaver.Kind.FUSED, 2f), 0f)
        assertEquals(2f, PhotoSaver.zoomFor(PhotoSaver.Kind.PROCESSED, 2f), 0f)
        assertEquals("the camera's RAW keeps the sensor's whole frame", 1f, PhotoSaver.zoomFor(PhotoSaver.Kind.DNG, 2f), 0f)
    }

    // ---- #507 taps and faces through the zoom crop ----

    @Test
    fun aTapAndAFaceAreMappedThroughTheZoom() {
        // a tap at the corner of a 1000 x 2000 view showing the picture at 2x is three quarters of the way in the frame
        assertArrayEquals(floatArrayOf(750f, 1500f), DigitalZoom.toFrame(1000f, 2000f, 1000f, 2000f, 2f), 1e-3f)
        assertArrayEquals("the centre stays", floatArrayOf(500f, 1000f), DigitalZoom.toFrame(500f, 1000f, 1000f, 2000f, 2f), 1e-3f)
        // a face at 600..700 x 1200..1400 of the whole frame is drawn twice as far from the centre at 2x
        val f = FaceBoxes.FaceRects(IntArray(4), intArrayOf(600, 1200, 700, 1400))
        assertArrayEquals(floatArrayOf(700f, 1400f, 900f, 1800f), FaceBoxes.onCanvas(f, 0f, 0f, FloatArray(4), 1000f, 2000f, 2f), 1e-3f)
        assertArrayEquals("1x as before", floatArrayOf(600f, 1200f, 700f, 1400f), FaceBoxes.onCanvas(f, 0f, 0f, FloatArray(4)), 1e-3f)
        // a physical lens zoomed by its crop region: the engine maps taps and faces through that region
        assertEquals(CameraController2.VIEWABLE_PHYSICAL_CROP, CameraController2.viewableRectSource(false, true, false, false, true))
        assertEquals("unchanged without it", CameraController2.VIEWABLE_REQUEST_CROP, CameraController2.viewableRectSource(false, true, false, false))
    }

    // ---- #508 slow motion isn't cropped, so neither is its preview ----

    @Test
    fun inSlowMotionThePreviewIsTheTakesShapeAndPinchCropsNothing() {
        assertEquals(DigitalZoom.Way.NONE, DigitalZoom.way(cameraCanZoom = false, slowMotion = true))
        assertEquals("the lens's own zoom still works", DigitalZoom.Way.CAMERA, DigitalZoom.way(cameraCanZoom = true, slowMotion = true))
        assertEquals("a slow-motion take is the camera's 16:9", 16.0 / 9, AspectRules.takeRatio(2.39, slowMotion = true), 1e-9)
        assertEquals(2.39, AspectRules.takeRatio(2.39, slowMotion = false), 1e-9)
    }

    // ---- #509 the last picture of a held burst ----

    @Test
    fun aReleasedBurstsLastPictureStaysTheBurstsUntilItIsIn() {
        val h = PhotoRules.HoldNames()
        h.start()
        assertEquals("RM_1_B02", h.next("RM_1", 2))
        h.release(inFlight = true)
        assertFalse("no longer held", h.active)
        assertTrue("the picture being taken is still the burst's", h.burstPicture)
        assertEquals("RM_1_B02", h.name)
        h.pictureDone()
        assertFalse("then the next press is an ordinary one", h.burstPicture)
        assertNull(h.name)
        // released with nothing in flight: at once
        h.start()
        h.next("RM_2", 3)
        h.release(inFlight = false)
        assertFalse(h.burstPicture)
    }

    // ---- #510 the sound still queued at a VP9 take's stop ----

    @Test
    fun theSoundStillQueuedAtTheStopGoesInBeforeTheEnd() {
        val q = java.util.concurrent.LinkedBlockingQueue<Int>(3)
        for (i in 1..3) assertEquals(0, WebmTiming.offerDropOldest(q, i))
        assertEquals("bounded: a fourth drops the oldest, never waits (1.3.3, #513)", 1, WebmTiming.offerDropOldest(q, 4))
        assertEquals("all of them, oldest first", listOf(2, 3, 4), WebmTiming.drainForEnd(q))
        assertTrue("the queue then empty", q.isEmpty())
        assertTrue(WebmTiming.SOUND_QUEUE_BLOCKS in 50..200)
    }

    // ---- #511 one fallback for an unreadable custom ratio ----

    @Test
    fun anUnreadableCustomRatioFallsBackAlikeForTheClipAndTheGuide() {
        val clip = AspectRules.videoRatio("custom", "not a ratio")
        assertEquals(16.0 / 9, clip, 1e-9)
        assertEquals("the frame lines the same", clip.toFloat(), AspectRules.guideRatio("custom", "not a ratio"), 1e-4f)
        assertEquals(2.39f, AspectRules.guideRatio("custom", "2.39:1"), 1e-4f)
        assertEquals(1.85f, AspectRules.guideRatio("1.85", ""), 1e-4f)
    }
}
