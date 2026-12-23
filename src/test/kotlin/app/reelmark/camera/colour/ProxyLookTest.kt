package app.reelmark.camera.colour

import app.reelmark.camera.rec.FramePipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #212, a look in the proxy only: which target gets the LUT in each mode, the press refusal
 *  while the LUT loads, the take's note, and the warm-up covering the proxy's program. */
class ProxyLookTest {
    private fun plan(mode: ColourPlan.Mode, lookInProxy: Boolean = true, lut: String? = "b:rmrich") =
            ColourPlan(mode, lut, Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD, lookInProxy)

    @Test
    fun whichTargetGetsTheLut() {
        // Log in clip with Look in proxy: the clip stays RM Log, the proxy and the screen carry the look
        val log = plan(ColourPlan.Mode.LOG)
        assertFalse(log.recordLut)
        assertTrue(log.proxyLut)
        assertTrue(log.previewLut)
        // ... switched off: both are RM Log, as before
        assertFalse(plan(ColourPlan.Mode.LOG, lookInProxy = false).proxyLut)
        // Look in clip: clip and proxy both carry it, whatever the switch says
        assertTrue(plan(ColourPlan.Mode.LOOK).recordLut)
        assertTrue(plan(ColourPlan.Mode.LOOK).proxyLut)
        assertTrue(plan(ColourPlan.Mode.LOOK, lookInProxy = false).proxyLut)
        // No LUT (and HLG, which forces No LUT, #164): neither
        assertFalse(plan(ColourPlan.Mode.NONE).proxyLut)
        assertFalse(plan(ColourPlan.Mode.NONE).recordLut)
        // no LUT chosen: nothing to bake in
        assertFalse(plan(ColourPlan.Mode.LOG, lut = null).proxyLut)
        // the default is on
        assertTrue(ColourPlan(ColourPlan.Mode.LOG, "b:rmrich", Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD).proxyLut)
    }

    @Test
    fun aProxyThatNeedsTheLutWaitsForItAtThePress() {   // #160 for the proxy
        val log = plan(ColourPlan.Mode.LOG)
        assertTrue(log.lutAtPress(proxy = true))
        assertFalse(log.lutAtPress(proxy = false))   // no proxy: the clip is RM Log, nothing to wait for
        assertEquals("The look is still loading: press again in a moment", LutState.refusal(log, false, false, "RM Rich", proxy = true))
        assertNull(LutState.refusal(log, false, false, "RM Rich", proxy = false))
        assertNull(LutState.refusal(log, false, true, "RM Rich", proxy = true))
        // a LUT that can't be read and only the proxy wants never blocks the take (#214)
        assertNull(LutState.refusal(log, true, false, "RM Rich", proxy = true))
        // with the switch off the proxy needs nothing
        assertNull(LutState.refusal(plan(ColourPlan.Mode.LOG, false), false, false, "RM Rich", proxy = true))
    }

    @Test
    fun theNoteSaysWhatTheProxyCarries() {
        assertEquals("Clip: RM Log; proxy: look RM Rich", LutState.note(plan(ColourPlan.Mode.LOG), true, "RM Rich", proxy = true))
        // not on the GPU at the press: not named
        assertEquals("RM Log", LutState.note(plan(ColourPlan.Mode.LOG), false, "RM Rich", proxy = true))
        // no proxy, or the switch off: as before
        assertEquals("RM Log (on screen: RM Rich)", LutState.note(plan(ColourPlan.Mode.LOG), true, "RM Rich", proxy = false))
        assertEquals("RM Log (on screen: RM Rich)", LutState.note(plan(ColourPlan.Mode.LOG, false), true, "RM Rich", proxy = true))
        assertEquals("Look: RM Rich", LutState.note(plan(ColourPlan.Mode.LOOK), true, "RM Rich", proxy = true))
    }

    @Test
    fun theProxysProgramIsWarmedUp() {   // #189: no compile during a take
        for (lut3d in listOf(true, false)) {
            val warmed = FramePipeline.warmCombos().mapNotNull { FramePipeline.programKey(it.convert, it.lut, it.interp, lut3d) }.toSet()
            val p = plan(ColourPlan.Mode.LOG)
            // the proxy target: colour on, the LUT on; the clip target: colour on, the LUT off
            for (interp in Lut.Interp.entries) {
                assertTrue(FramePipeline.programKey(p.convert, true, interp, lut3d) in warmed)
                assertTrue(FramePipeline.programKey(p.convert, false, interp, lut3d) in warmed)
            }
        }
    }
}
