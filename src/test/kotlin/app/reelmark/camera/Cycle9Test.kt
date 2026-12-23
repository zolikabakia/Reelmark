package app.reelmark.camera

import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.LutState
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review cycle 9: a refused HLG surface doesn't flip the bit depth (#213), a LUT only the proxy
 *  wants never blocks the take (#214), the rules go by the take's real proxy (#215), a tap made
 *  during a set-up is looked at again (#222). */
class Cycle9Test {
    private val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304) { _, _ -> 60.0 }
    private val hevc10 = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304) { _, _ -> 60.0 }

    @Test
    fun aRefusedHlgSurfaceFallsBackToHevc10LikeTheRecorder() {   // #213
        val enc = listOf(avc, hevc10)
        // the GPU refused the HLG tag (hlgSurface false) on a phone with 10-bit surfaces: the
        // recorder records HEVC 10-bit, so the screen keeps its 10-bit surfaces (no flip loop)
        val real = Formats.recorded(Formats.VideoCodec.HDR_HLG, enc, 35, 1920, 1080, 30, true, false, true)
        assertEquals(Formats.VideoCodec.HEVC10, real)
        assertTrue(real!!.tenBit)
        // no 10-bit encoder: H.264
        assertEquals(Formats.VideoCodec.H264, Formats.recorded(Formats.VideoCodec.HDR_HLG, listOf(avc), 35, 1920, 1080, 30, true, false, true))
        // a plain HEVC 10-bit choice is unchanged
        assertEquals(Formats.VideoCodec.HEVC10, Formats.recorded(Formats.VideoCodec.HEVC10, enc, 35, 1920, 1080, 30, false, false, true))
    }

    @Test
    fun theHookResetKeepsTheHlgRefusal() {   // #213: the app's own rebuilds reset the hooks
        ClipRecorder.hlgSurfaceRefused = true
        CineActivity.resetTestHooks()
        assertTrue(ClipRecorder.hlgSurfaceRefused)
        ClipRecorder.hlgSurfaceRefused = false
    }

    private fun plan(mode: ColourPlan.Mode, lookInProxy: Boolean = true) =
            ColourPlan(mode, "f:missing.cube", Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD, lookInProxy)

    @Test
    fun aLutOnlyTheProxyWantsNeverBlocksTheTake() {   // #214
        val log = plan(ColourPlan.Mode.LOG)
        // can't be read, wanted by the proxy only: the take starts, with a warning
        assertNull(LutState.refusal(log, failed = true, uploaded = false, title = "missing", proxy = true))
        assertEquals("The LUT missing can't be read: the proxy records without the look",
                LutState.proxyWarning(log, failed = true, title = "missing", proxy = true))
        // ... and the note doesn't name the look (it isn't on the GPU)
        assertEquals("RM Log", LutState.note(log, uploaded = false, title = "missing", proxy = true))
        // still loading: the take waits, as #212 asks
        assertNotNull(LutState.refusal(log, failed = false, uploaded = false, title = "missing", proxy = true))
        // "Look in clip" still refuses a LUT that can't be read, and warns about no proxy
        val look = plan(ColourPlan.Mode.LOOK)
        assertNotNull(LutState.refusal(look, failed = true, uploaded = false, title = "missing", proxy = true))
        assertNull(LutState.proxyWarning(look, failed = true, title = "missing", proxy = true))
        // no warning without a proxy, with the switch off, or a LUT that loaded
        assertNull(LutState.proxyWarning(log, failed = true, title = "missing", proxy = false))
        assertNull(LutState.proxyWarning(plan(ColourPlan.Mode.LOG, false), failed = true, title = "missing", proxy = true))
        assertNull(LutState.proxyWarning(log, failed = false, title = "missing", proxy = true))
    }

    @Test
    fun theRulesGoByTheTakesRealProxy() {   // #215
        // Proxy on, but the recorder couldn't prepare one: the take has none
        assertFalse(TakeProxy.atPress(prepared = false, setting = true))
        val log = ColourPlan(ColourPlan.Mode.LOG, "b:rmrich", Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD, true)
        val proxy = TakeProxy.atPress(prepared = false, setting = true)
        // so a loading LUT doesn't hold the take, and the note doesn't promise a proxy look
        assertNull(LutState.refusal(log, false, false, "RM Rich", proxy))
        assertEquals("RM Log (on screen: RM Rich)", LutState.note(log, true, "RM Rich", proxy))
        // nothing prepared yet: the recorder builds the take from the setting
        assertTrue(TakeProxy.atPress(prepared = null, setting = true))
        assertFalse(TakeProxy.atPress(prepared = null, setting = false))
        assertTrue(TakeProxy.atPress(prepared = true, setting = true))
        // a proxy the press counted on that failed to start: the notes are rewritten
        assertTrue(TakeProxy.rewriteNotes(atPress = true, started = false))
        assertFalse(TakeProxy.rewriteNotes(atPress = true, started = true))
        assertFalse(TakeProxy.rewriteNotes(atPress = false, started = false))
    }

    @Test
    fun aTapMadeDuringTheSetUpWaitsUntilTheCameraIsOpen() {   // #222 (#210's order below Android 14)
        val t = LensTaps<String>()
        // the record test's lens chosen inside onCameraSetup, still counted as opening: it waits
        assertEquals(LensTaps.Action.WAIT, t.select("F1", "B1", opening = true, recording = false))
        // just after the set-up the engine still counts the camera as opening: look again, keep the tap
        assertEquals(LensTaps.AfterSetUp.CHECK_AGAIN, t.afterSetUp(busy = true, tries = 0))
        assertEquals("F1", t.waiting)
        assertEquals(LensTaps.AfterSetUp.CHECK_AGAIN, t.afterSetUp(busy = true, tries = 19))
        // once open, it is opened
        assertEquals(LensTaps.AfterSetUp.OPEN, t.afterSetUp(busy = false, tries = 3))
        assertEquals("F1", t.settled("B1"))
        // nothing waiting: nothing to do; still opening after 2 s: left to the next set-up
        assertEquals(LensTaps.AfterSetUp.DONE, t.afterSetUp(busy = false, tries = 0))
        t.select("F2", "B1", opening = true, recording = false)
        assertEquals(LensTaps.AfterSetUp.DONE, t.afterSetUp(busy = true, tries = 20))
        assertEquals("F2", t.waiting)
    }
}
