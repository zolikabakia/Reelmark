package app.reelmark.camera.colour

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** #150-#152: RM Log, LUT interpolation, the .cube reader and the generated looks. */
class ColourTest {
    // ---- RM Log ----

    @Test
    fun rmLogHitsItsDocumentedPoints() {
        assertEquals(0.95, RmLog.encode(1.0), 1e-9)
        assertEquals(0.06, RmLog.encode(0.0), 1e-9)
        assertEquals(0.752, RmLog.encode(0.18), 1e-3)
        // one stop more light is 0.08 more code above the toe
        assertEquals(0.08, RmLog.encode(0.36) - RmLog.encode(0.18), 1e-9)
    }

    @Test
    fun rmLogToeMeetsTheLogPartSmoothly() {
        val c = RmLog.CUT
        assertEquals(RmLog.encode(c * (1 - 1e-9)), RmLog.encode(c), 1e-6)
        val slopeBelow = (RmLog.encode(c) - RmLog.encode(c * 0.999)) / (c * 0.001)
        val slopeAbove = (RmLog.encode(c * 1.001) - RmLog.encode(c)) / (c * 0.001)
        assertEquals(1.0, slopeBelow / slopeAbove, 1e-2)
    }

    @Test
    fun rmLogDecodesWhatItEncodes() {
        for (x in listOf(0.0, 0.0005, RmLog.CUT, 0.01, 0.18, 0.5, 1.0, 2.0))
            assertEquals(x, RmLog.decode(RmLog.encode(x)), 1e-9 + x * 1e-9)
    }

    @Test
    fun cameraCurveRunsFromBlackToWhiteAndRises() {
        val c = RmLog.cameraCurve(64)
        assertEquals(128, c.size)
        assertEquals(0f, c[0]); assertEquals(RmLog.BLACK.toFloat(), c[1], 1e-6f)
        assertEquals(1f, c[126]); assertEquals(RmLog.WHITE.toFloat(), c[127], 1e-6f)
        for (i in 1 until 64) assertTrue("x rises at $i", c[2 * i] > c[2 * i - 2])
    }

    @Test
    fun gamutFitKeepsLumaAndHue() {
        val rgb = doubleArrayOf(1.4, 0.5, 0.2)
        val y = Gamut.luma(1.4, 0.5, 0.2)
        Gamut.fit(rgb)
        assertEquals(1.0, rgb[0], 1e-9)
        assertEquals(y, Gamut.luma(rgb[0], rgb[1], rgb[2]), 1e-9)
        // the order of the channels (the hue's direction) is kept
        assertTrue(rgb[0] > rgb[1] && rgb[1] > rgb[2])
    }

    // ---- interpolation ----

    private fun identity(n: Int) = Lut.of("id", n) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b }

    @Test
    fun identityTableReturnsItsInputBothWays() {
        val l = identity(17)
        val o = FloatArray(3)
        for (interp in Lut.Interp.entries) {
            l.sample(0.123f, 0.77f, 0.5f, interp, o)
            assertArrayEquals(floatArrayOf(0.123f, 0.77f, 0.5f), o, 1e-5f)
        }
    }

    /** A table where tetrahedral and trilinear differ: the product r*g*b is linear along each
     *  axis, so trilinear is exact; tetrahedral cuts across the cube and isn't. */
    @Test
    fun tetrahedralAndTrilinearAreDifferentMethods() {
        val l = Lut.of("p", 2) { r, g, b, o -> o[0] = r * g * b; o[1] = 0.0; o[2] = 0.0 }
        val o = FloatArray(3)
        l.sample(0.5f, 0.5f, 0.5f, Lut.Interp.TRILINEAR, o)
        assertEquals(0.125f, o[0], 1e-6f)
        l.sample(0.5f, 0.5f, 0.5f, Lut.Interp.TETRAHEDRAL, o)
        assertEquals(0.5f, o[0], 1e-6f)   // on the grey diagonal: halfway between black and white
    }

    @Test
    fun tetrahedralKeepsGreysGrey() {
        // a table that shifts colours off grey only away from the diagonal
        val l = Lut.of("tint", 9) { r, g, b, o -> val m = (r + g + b) / 3; o[0] = m + (r - m) * 2; o[1] = m + (g - m) * 2; o[2] = m + (b - m) * 2 }
        val o = FloatArray(3)
        l.sample(0.37f, 0.37f, 0.37f, Lut.Interp.TETRAHEDRAL, o)
        assertEquals(o[0], o[1], 1e-6f); assertEquals(o[1], o[2], 1e-6f)
    }

    @Test
    fun tiledLayoutHoldsEverySlice() {
        val t = Lut.Tiles(33)
        assertEquals(6, t.cols); assertEquals(6, t.rows)
        assertEquals(198, t.width)
        val l = identity(5)
        val tex = l.texelsTiled()
        val tl = Lut.Tiles(5)   // 3 x 2 tiles of 5 x 5
        // blue index 4 (the last slice) is tile (1, 1); its red 4, green 0 corner
        val x = 1 * 5 + 4
        val y = 1 * 5 + 0
        val o = (y * tl.width + x) * 4
        assertEquals(255, tex[o].toInt() and 0xFF)        // red 1.0
        assertEquals(0, tex[o + 1].toInt() and 0xFF)      // green 0
        assertEquals(255, tex[o + 2].toInt() and 0xFF)    // blue 1.0
    }

    // ---- .cube ----

    private fun cube3(n: Int, f: (Double, Double, Double) -> Triple<Double, Double, Double>, head: String = ""): String {
        val sb = StringBuilder("# test\nTITLE \"Test\"\n$head LUT_3D_SIZE $n\n")
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            val (x, y, z) = f(r / (n - 1.0), g / (n - 1.0), b / (n - 1.0))
            sb.append("$x $y $z\n")
        }
        return sb.toString()
    }

    @Test
    fun readsA3dCube() {
        val r = CubeParser.parse(cube3(17, { r, g, b -> Triple(1 - r, g, b) }), "x") as CubeParser.Result.Good
        assertEquals(17, r.lut.size)
        assertEquals("Test", r.title)
        val o = FloatArray(3)
        r.lut.sample(0.25f, 0.5f, 0.75f, Lut.Interp.TETRAHEDRAL, o)
        assertArrayEquals(floatArrayOf(0.75f, 0.5f, 0.75f), o, 1e-5f)
    }

    @Test
    fun readsA1dCubeAsPerChannelCurves() {
        val n = 33
        val sb = StringBuilder("LUT_1D_SIZE $n\n")
        for (i in 0 until n) { val v = i / (n - 1.0); sb.append("${v * v} $v ${1 - v}\n") }
        val r = CubeParser.parse(sb, "c") as CubeParser.Result.Good
        assertTrue(r.oneD)
        val o = FloatArray(3)
        r.lut.sample(0.5f, 0.25f, 1f, Lut.Interp.TETRAHEDRAL, o)
        assertEquals(0.25f, o[0], 2e-3f)
        assertEquals(0.25f, o[1], 1e-5f)
        assertEquals(0f, o[2], 1e-5f)
    }

    @Test
    fun domainIsScaledToZeroToOne() {
        val r = CubeParser.parse(cube3(2, { r, g, b -> Triple(r, g, b) }, "DOMAIN_MIN 0 0 0\nDOMAIN_MAX 2 2 2\n"), "d") as CubeParser.Result.Good
        val o = FloatArray(3)
        // the table covers inputs 0..2: our 1.0 is halfway along it, our 0.5 a quarter
        r.lut.sample(1f, 1f, 1f, Lut.Interp.TETRAHEDRAL, o)
        assertEquals(0.5f, o[0], 1e-5f)
        r.lut.sample(0.5f, 0.5f, 0.5f, Lut.Interp.TETRAHEDRAL, o)
        assertEquals(0.25f, o[0], 1e-5f)
    }

    @Test
    fun badFilesAreRefusedWithAReasonNeverAnException() {
        val bad = listOf(
                "" to "no",
                "LUT_3D_SIZE 2\n0 0 0\n" to "rows",
                "LUT_3D_SIZE 1\n0 0 0\n" to "3D size",
                "LUT_3D_SIZE 300\n" to "no table",
                "LUT_3D_SIZE 2\n" + "0 0 0\n".repeat(7) + "0 0\n" to "three numbers",
                "LUT_3D_SIZE 2\n" + "0 0 nan\n".repeat(8) to "not a number",
                "LUT_3D_SIZE 2\n" + "0 0 1e9\n".repeat(8) to "out of range",
                "LUT_1D_SIZE 4\nLUT_3D_SIZE 2\n0 0 0\n" to "both",
                "LUT_3D_SIZE x\n" to "whole number",
                "LUT_3D_SIZE 2\n" + "0 0 0\n".repeat(9) to "more rows",
                "DOMAIN_MAX 0 0 0\nLUT_3D_SIZE 2\n" + "0 0 0\n".repeat(8) to "DOMAIN_MAX",
        )
        for ((text, why) in bad) {
            val r = CubeParser.parse(text, "b")
            assertTrue("refused: $text", r is CubeParser.Result.Bad)
            assertTrue("'${(r as CubeParser.Result.Bad).why}' says $why", r.why.contains(why, ignoreCase = true))
        }
    }

    @Test
    fun safeNamesStayInTheFolder() {
        assertEquals("evil.cube", LutLibrary.safeName("../../evil.cube"))
        assertEquals("a_b.cube", LutLibrary.safeName("a:b"))
        assertEquals("LUT.cube", LutLibrary.safeName("..."))
    }

    // ---- looks and the plan ----

    @Test
    fun looksPutMidGreyWhereTheySay() {
        val o = DoubleArray(3)
        for (l in Looks.ALL) {
            val g = RmLog.encode(0.18)
            Looks.apply(l, g, g, g, o)
            // graded looks (0.4.0: warmth, tints, lifted blacks) move grey and black on purpose:
            // their grey stays near its place, their black sits at the lift
            if (l.warmth != 0.0 || l.shadows != null || l.highlights != null || l.lift != 0.0) {
                assertEquals(l.title, Transfer.rec709(l.grey), o.average(), 0.06)
                Looks.apply(l, RmLog.encode(0.0), RmLog.encode(0.0), RmLog.encode(0.0), o)
                assertTrue(l.title, o.all { it in l.lift - 1e-6..l.lift + 0.03 })
                continue
            }
            assertEquals(l.title, Transfer.rec709(l.grey), o[0], 1e-6)
            // clip stays white, black stays black
            Looks.apply(l, RmLog.encode(1.0), RmLog.encode(1.0), RmLog.encode(1.0), o)
            assertEquals(1.0, o[1], 1e-6)
            Looks.apply(l, RmLog.encode(0.0), RmLog.encode(0.0), RmLog.encode(0.0), o)
            assertEquals(0.0, o[2], 1e-6)
        }
    }

    @Test
    fun monoLookHasNoColour() {
        val o = DoubleArray(3)
        Looks.apply(Looks.find("rmmono")!!, 0.8, 0.5, 0.3, o)
        assertEquals(o[0], o[1], 1e-9); assertEquals(o[1], o[2], 1e-9)
    }

    @Test
    fun planDecidesWhereTheLutGoes() {
        val none = ColourPlan(ColourPlan.Mode.NONE, "b:rm709", Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD)
        assertFalse(none.previewLut); assertFalse(none.recordLut); assertEquals(ColourPlan.Convert.NONE, none.convert)
        assertNull(ColourPlan.convertTable(none.convert))
        val look = none.copy(mode = ColourPlan.Mode.LOOK)
        assertTrue(look.previewLut); assertTrue(look.recordLut); assertEquals(ColourPlan.Convert.FROM_SRGB, look.convert)
        val log = look.copy(mode = ColourPlan.Mode.LOG, source = ColourPlan.Source.CURVE)
        assertTrue(log.previewLut); assertFalse(log.recordLut); assertTrue(log.cameraCurve)
        assertEquals(ColourPlan.Convert.NONE, log.convert)   // the camera already gives RM Log
        assertFalse(log.copy(measureLook = false).analysisLut)
        assertEquals("RM Log (on screen: RM Rich)", log.describe("RM Rich"))
        assertEquals("Look: RM Rich", look.describe("RM Rich"))
    }

    @Test
    fun srgbConversionTableIsRmLogOfLinearLight() {
        val t = ColourPlan.convertTable(ColourPlan.Convert.FROM_SRGB)!!
        assertEquals(RmLog.encode(1.0).toFloat(), t[255], 1e-6f)
        assertEquals(RmLog.encode(Transfer.srgbToLinear(118 / 255.0)).toFloat(), t[118], 1e-6f)
        val h = ColourPlan.convertTable(ColourPlan.Convert.FROM_HLG)!!
        // HLG reference white (0.75) lands on RM Log's clip
        assertTrue(abs(h[191] - RmLog.WHITE.toFloat()) < 0.01f)
    }
}
