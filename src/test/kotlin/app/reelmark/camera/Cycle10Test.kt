package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import app.reelmark.camera.ui.FaceBoxes
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review cycle 10: face boxes on the faces (#225), no prepare while the codec decision waits for
 *  the encoder list (#226), a press during a pending prepare (#230), the lens-correction mode in
 *  the log (#231). */
class Cycle10Test {
    @Test
    fun faceBoxesAreDrawnWhereTheFaceIsInTheView() {   // #225
        // a 1080x1920 preview view, of which the canvas shows from (40, 100): a face in the middle
        // of the picture is -150..150 x -200..200 in camera units; the engine maps it into the
        // view (face.temp) at the view's centre, 540x960, scaled by the view's size
        val face = FaceBoxes.FaceRects(intArrayOf(-150, -200, 150, 200), intArrayOf(459, 768, 621, 1152))
        val box = FaceBoxes.onCanvas(face, 40f, 100f, FloatArray(4))
        assertArrayEquals(floatArrayOf(419f, 668f, 581f, 1052f), box, 0f)
        // its centre is the view's centre moved by the canvas offset: on the face, not near the corner
        assertEquals(540f - 40f, (box[0] + box[2]) / 2, 0f)
        assertEquals(960f - 100f, (box[1] + box[3]) / 2, 0f)
        // a face at the right edge of the view (landscape or turned, the engine's matrix has
        // already put it there) stays at the canvas's right edge
        val edge = FaceBoxes.FaceRects(intArrayOf(800, -100, 1000, 100), intArrayOf(970, 900, 1080, 1020))
        assertEquals(1080f - 40f, FaceBoxes.onCanvas(edge, 40f, 100f, FloatArray(4))[2], 0f)
    }

    @Test
    fun nothingIsPreparedWhileTheCodecDecisionWaits() {   // #226
        // a 10-bit or HLG codec is decided from the encoder list: not before it is built
        assertFalse(Formats.prepareNow(Formats.VideoCodec.HDR_HLG, encoderListReady = false))
        assertFalse(Formats.prepareNow(Formats.VideoCodec.HEVC10, encoderListReady = false))
        assertTrue(Formats.prepareNow(Formats.VideoCodec.HDR_HLG, encoderListReady = true))
        // an 8-bit codec never waits (the start stays as fast as before)
        assertTrue(Formats.prepareNow(Formats.VideoCodec.H264, encoderListReady = false))
        assertTrue(Formats.prepareNow(Formats.VideoCodec.HEVC, encoderListReady = false))
    }

    @Test
    fun aPressDuringAPendingProxyPrepareGoesByTheSetting() {   // #230
        // Proxy turned on: the prepared take has none, the take being prepared has one
        val pending = TakeProxy.whilePreparing(prepared = false, pendingProxy = true)
        assertNull(pending)
        assertTrue(TakeProxy.atPress(pending, setting = true))   // the press counts the proxy
        // and turned off again
        assertFalse(TakeProxy.atPress(TakeProxy.whilePreparing(prepared = true, pendingProxy = false), setting = false))
        // the same choice: what is prepared stands
        assertEquals(true, TakeProxy.whilePreparing(prepared = true, pendingProxy = true))
        assertEquals(false, TakeProxy.whilePreparing(prepared = false, pendingProxy = false))
        assertNull(TakeProxy.whilePreparing(prepared = null, pendingProxy = true))
    }

    @Test
    fun theLensCorrectionModeIsNamedForTheLog() {   // #231
        assertEquals("not offered by this lens (left unset)", LensCatalog.correctionName(-1))
        assertEquals("off", LensCatalog.correctionName(LensCatalog.correctionMode(true, false)))
        assertEquals("fast", LensCatalog.correctionName(LensCatalog.correctionMode(true, true)))
        assertEquals("not offered by this lens (left unset)", LensCatalog.correctionName(LensCatalog.correctionMode(false, true)))
    }
}
