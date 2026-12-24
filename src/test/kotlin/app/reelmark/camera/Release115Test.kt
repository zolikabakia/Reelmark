package app.reelmark.camera

import net.sourceforge.opencamera.cameracontroller.CameraController2
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.1.5: the re-fixes of #420 (#446) and #99 (#447). Each test was checked to fail with its fix
 *  reverted (build/r28_revert.py). */
class Release115Test {

    // ---- #446 a picture decoded at more than 8 bits fits the canvas ----

    @Test
    fun aWidePictureIsBudgetedAtEightBytesAPixel() {
        // a ~16 MP 16-bit PNG or 10-bit HEIF comes out as RGBA_F16 (8 bytes a pixel): ~132 MB
        // whole, over a canvas's 100 MB, under a 4-byte budget
        for (mime in listOf("image/png", "image/heif", "image/avif", "image/x-adobe-dng", null)) {
            val s = ViewerRules.sampleSize(5000, 3300, 7680, ViewerRules.maxDecodePixels(mime))
            val bytes = (5000L / s) * (3300L / s) * 8
            assertTrue("$mime at 1/$s: $bytes bytes drawn", ViewerRules.drawable(bytes))
        }
        // a JPEG is always 8-bit: the 4-byte budget keeps its detail
        assertEquals(4, ViewerRules.decodeBytesPerPixel("image/jpeg"))
        assertEquals(2, ViewerRules.sampleSize(8000, 6000, 7680, ViewerRules.maxDecodePixels("image/jpeg")))
    }

    @Test
    fun aBitmapOverTheCanvasLimitIsNotDrawn() {
        assertTrue(ViewerRules.drawable(96_000_000L))
        assertFalse("~16 MP at 8 bytes a pixel", ViewerRules.drawable(131_000_000L))
        assertFalse("nothing decoded", ViewerRules.drawable(0L))
        val s = ViewerRules.shrinkScale(131_000_000L)
        assertTrue("scaled to fit", ViewerRules.drawable((131_000_000L * s * s).toLong()))
        assertEquals(1.0, ViewerRules.shrinkScale(50_000_000L), 0.0)
    }

    // ---- #447 with lens correction off, a template's crop region is ignored ----

    @Test
    fun aTemplatesCropRegionDoesNotHideThePreCorrectionFrame() {
        // a phone's template carries a crop region; the engine zooms by CONTROL_ZOOM_RATIO (no crop of its own)
        assertEquals(CameraController2.VIEWABLE_PRE_CORRECTION,
                CameraController2.viewableRectSource(false, true, true, true))
        assertEquals("no pre-correction array: the active one", CameraController2.VIEWABLE_ACTIVE,
                CameraController2.viewableRectSource(false, true, true, false))
        assertEquals("the engine's own zoom crop still wins", CameraController2.VIEWABLE_APP_CROP,
                CameraController2.viewableRectSource(true, true, true, true))
        assertEquals("correction on: the request's crop as before", CameraController2.VIEWABLE_REQUEST_CROP,
                CameraController2.viewableRectSource(false, true, false, true))
        assertEquals(CameraController2.VIEWABLE_ACTIVE, CameraController2.viewableRectSource(false, false, false, true))
    }
}
