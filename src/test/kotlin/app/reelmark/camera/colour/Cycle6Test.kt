package app.reelmark.camera.colour

import app.reelmark.camera.rec.FramePipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Review cycle 6: a deleted LUT's table never comes back for a new file of its name (#186),
 *  the warm-up covers every program a target can draw with (#189), and the LUT texture's bit
 *  depth rule (#177, #196). */
class Cycle6Test {
    private val v1 = Lut.of("v1", 2) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b }

    @Test
    fun aForgottenLutIsLoadedAgain() {   // #186
        val s = LutState()
        s.want("f:Show.cube")
        s.result("f:Show.cube", v1)
        s.want(null)                      // No LUT
        s.forget("f:Show.cube")           // Show.cube deleted
        s.want("f:Show.cube")             // a new Show.cube chosen
        assertTrue(s.needsLoad)
        assertNull(s.current)
        // forgetting another id leaves the loaded one alone
        val t = LutState()
        t.want("f:A.cube")
        t.result("f:A.cube", v1)
        t.forget("f:B.cube")
        assertSame(v1, t.current)
    }

    private fun cube(scale: Double) = buildString {
        append("LUT_3D_SIZE 2\n")
        for (b in 0..1) for (g in 0..1) for (r in 0..1) append("${r * scale} ${g * scale} ${b * scale}\n")
    }

    @Test
    fun aReimportedNameLoadsTheNewTable() {   // #186
        val d = Files.createTempDirectory("rmluts6").toFile()
        LutLibrary.useFolderForTests(d)
        try {
            File(d, "Show.cube").writeText(cube(1.0))
            val o = FloatArray(3)
            LutLibrary.load("f:Show.cube")!!.sample(1f, 1f, 1f, Lut.Interp.TETRAHEDRAL, o)
            assertEquals(1f, o[0], 1e-6f)
            val before = LutLibrary.identity("f:Show.cube")
            assertTrue(LutLibrary.delete("f:Show.cube"))
            // the colourist's new file, same name and the same length as the old one
            File(d, "Show.cube").writeText(cube(0.5).padEnd(cube(1.0).length))
            assertNotEquals(before, LutLibrary.identity("f:Show.cube"))   // a load still running at the delete can't match it
            LutLibrary.load("f:Show.cube")!!.sample(1f, 1f, 1f, Lut.Interp.TETRAHEDRAL, o)
            assertEquals(0.5f, o[0], 1e-6f)
        } finally {
            d.deleteRecursively()
        }
    }

    @Test
    fun theWarmUpCoversEveryProgramATargetCanUse() {   // #189
        for (lut3d in listOf(true, false)) {
            val warmed = FramePipeline.warmCombos().mapNotNull { FramePipeline.programKey(it.convert, it.lut, it.interp, lut3d) }.toSet()
            for (c in ColourPlan.Convert.entries) for (i in Lut.Interp.entries) for (lut in listOf(true, false)) {
                if (c == ColourPlan.Convert.HLG_TO_709 && lut) continue   // never drawn with a LUT (#471)
                val key = FramePipeline.programKey(c, lut, i, lut3d) ?: continue   // the plain program is always there
                assertTrue("$key is warmed up", key in warmed)
            }
        }
        // a 'Log in clip' clip target: the conversion without the LUT
        assertTrue(FramePipeline.programKey(ColourPlan.Convert.FROM_SRGB, false, Lut.Interp.TETRAHEDRAL, true) != null)
    }

    @Test
    fun theLutTextureIsTenBitOnlyOnTenBitSurfacesWithOpenGlEs3() {   // #177, #196
        assertTrue(FramePipeline.lutTenBit(es3 = true, surfaces10 = true))
        assertFalse(FramePipeline.lutTenBit(es3 = true, surfaces10 = false))
        assertFalse(FramePipeline.lutTenBit(es3 = false, surfaces10 = true))   // no RGB10_A2 textures on ES 2
    }
}
