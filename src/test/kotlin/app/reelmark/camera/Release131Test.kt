package app.reelmark.camera

import net.sourceforge.opencamera.cameracontroller.CameraController2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.1: the three requests left from 1.3.0 (#494, #495, #496). Each test was checked to fail with its fix reverted
 *  (build/r37_revert.py, output in build/r37_revert.txt). */
class Release131Test {

    // ---- #495 the preview isn't stopped around a still without the flash ----

    @Test
    fun aStillWithTheFlashOffLeavesThePreviewRunning() {
        assertFalse("flash off: the preview keeps running", CameraController2.reelmarkStopPreviewForStill(false, false, "flash_off"))
        assertFalse("a torch", CameraController2.reelmarkStopPreviewForStill(false, false, "flash_torch"))
        assertTrue("a flash that may fire: stopped as upstream", CameraController2.reelmarkStopPreviewForStill(false, false, "flash_on"))
        assertTrue(CameraController2.reelmarkStopPreviewForStill(false, false, "flash_auto"))
        assertFalse("never in video mode", CameraController2.reelmarkStopPreviewForStill(true, false, "flash_on"))
        assertFalse("never in an extension session", CameraController2.reelmarkStopPreviewForStill(false, true, "flash_on"))
    }

    // ---- #496 holding the shutter ----

    @Test
    fun aHeldBurstTakesItsNextPictureOnlyWhenEverythingAllows() {
        // held, 3 of 50 taken, the shutter free, RAW fits, 120 ms since the last, up to 10 a second: due
        assertTrue(PhotoRules.holdShotDue(true, 3, 50, true, true, 120, 10))
        assertFalse("too soon for the rate", PhotoRules.holdShotDue(true, 3, 50, true, true, 80, 10))
        assertFalse("released", PhotoRules.holdShotDue(false, 3, 50, true, true, 500, 10))
        assertFalse("the most taken", PhotoRules.holdShotDue(true, 50, 50, true, true, 500, 10))
        assertFalse("the last picture still being taken", PhotoRules.holdShotDue(true, 3, 50, false, true, 500, 10))
        assertFalse("the RAW rules say wait", PhotoRules.holdShotDue(true, 3, 50, true, false, 500, 10))
        assertEquals("RM_20261225_021252_849_B07", PhotoRules.burstName("RM_20261225_021252_849", 7))
    }

    @Test
    fun aBurstIsOneTileInMedia() {
        fun f(id: Long, name: String, mime: String = "image/jpeg") = MediaItems.PhotoFile(id, name, mime, 100 + id, 1000, 4000, 3000)
        // the press's picture keeps its name; the burst's next ones carry _B02, _B03 ...
        val files = listOf(f(1, "RM_20261225_021252_849.jpg"), f(2, "RM_20261225_021252_849_B02.jpg"), f(3, "RM_20261225_021252_849_B03.jpg"),
                f(4, "RM_20261225_021252_849_B03.dng", "image/x-adobe-dng"), f(5, "RM_20261225_021300_014.jpg"))
        val shots = MediaItems.group(files)
        assertEquals("the burst and the single picture", 2, shots.size)
        val burst = shots.first { it.files.size == 4 }
        assertEquals("RM_20261225_021252_849", burst.base)
        assertEquals("Burst of 3, RAW + JPEG", burst.label)
        assertEquals("a single picture's label is as before", "JPEG", shots.first { it.files.size == 1 }.label)
        assertEquals("RM_1_2_3", MediaItems.groupBase("RM_1_2_3.jpg"))
    }

    // ---- #494 custom ratios ----

    @Test
    fun aTypedRatioIsReadAsLongOverShortWithinItsRange() {
        assertEquals(2.39, AspectRules.parse("2.39:1")!!, 1e-9)
        assertEquals(65.0 / 24, AspectRules.parse("65:24")!!, 1e-9)
        assertEquals("4:5 is its own shape standing up", 1.25, AspectRules.parse("4:5")!!, 1e-9)
        assertEquals(1.85, AspectRules.parse("1.85")!!, 1e-9)
        assertEquals(16.0 / 9, AspectRules.parse(" 16x9 ")!!, 1e-9)
        assertEquals(2.0, AspectRules.parse("0.5")!!, 1e-9)
        assertEquals(2.39, AspectRules.parse("2,39")!!, 1e-9)
        assertNull("beyond 3:1", AspectRules.parse("5:1"))
        assertNull(AspectRules.parse("abc"))
        assertNull(AspectRules.parse("0:1"))
        assertNull(AspectRules.parse("1:2:3"))
        assertNull(AspectRules.parse(""))
        assertEquals("2.39:1", AspectRules.label(2.39))
    }

    @Test
    fun theVideoFrameTakesItsRatioThroughThePipeline() {
        assertEquals(65.0 / 24, AspectRules.videoRatio("custom", "65:24"), 1e-9)
        assertEquals("an unreadable custom ratio falls back to 16:9", 16.0 / 9, AspectRules.videoRatio("custom", "nonsense"), 1e-9)
        assertEquals(2.39, AspectRules.videoRatio("2.39", ""), 1e-9)
        assertTrue(AspectRules.cropped(2.39))
        assertFalse(AspectRules.cropped(16.0 / 9))
        // a 1080p clip of 2.39:1 and of 65:24, landscape and vertical
        assertEquals(1920 to 804, ClipShape.size(1920, 0, 0, upright = false, vertical = false, ratio = 2.39))
        assertEquals(1920 to 708, ClipShape.size(1920, 0, 0, upright = false, vertical = false, ratio = 65.0 / 24))
        assertEquals(804 to 1920, ClipShape.size(1920, 0, 0, upright = true, vertical = true, ratio = 2.39))
        assertEquals("16:9 as before", 1920 to 1080, ClipShape.size(1920, 0, 0, upright = false, vertical = false))
        // the cropped frame can't come straight from the camera
        assertFalse(TakeKind.direct(false, false, app.reelmark.camera.rec.Formats.VideoCodec.HEVC10, noLook = true, allowed = true,
                gpuTenBit = false, gpuHlg = false, zoomed = AspectRules.cropped(2.39)))
    }

    @Test
    fun aCustomPhotoShapeIsCroppedOnSavingAndKeptInPresets() {
        PhotoRules.customRatio = 1.25
        val c = PhotoRules.crop(3072, 4080, PhotoRules.Aspect.CUSTOM)   // an upright photo
        assertEquals("4:5 standing up", 0.8, c[2].toDouble() / c[3], 0.005)
        assertTrue(PhotoRules.needsCrop(3072, 4080, PhotoRules.Aspect.CUSTOM))
        for (k in listOf(Prefs.VIDEO_FRAME, Prefs.VIDEO_FRAME_CUSTOM, Prefs.PHOTO_CUSTOM_RATIO, Prefs.SHUTTER_HOLD, Prefs.HOLD_RATE,
                Prefs.HOLD_MAX, Prefs.HOLD_FORMAT))
            assertTrue("$k kept in presets", k in Presets.KEYS)
    }
}
