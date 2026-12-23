package app.reelmark.camera.colour

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.Reader
import java.nio.file.Files
import kotlin.math.abs

/** Review cycle 5: the LUT loader's state (#160), the streaming .cube reader and import (#167,
 *  #173, #175), interpolation against an independent reference (#174) and the 10-bit table
 *  (#177). */
class LoaderAndTableTest {
    // ---- #160: which LUT the pipeline has ----

    private val lutA = Lut.of("A", 2) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b }
    private val lutB = Lut.of("B", 2) { r, g, b, o -> o[0] = 1 - r; o[1] = g; o[2] = b }
    private val look = ColourPlan(ColourPlan.Mode.LOOK, "f:a.cube", Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD)

    @Test
    fun aLateResultForAnOlderChoiceNeverReplacesTheCurrentLut() {
        val s = LutState()
        s.want("A")
        assertTrue(s.needsLoad)
        assertTrue(s.result("A", lutA))
        assertSame(lutA, s.current)
        // A, then B, then A again while B is still loading: B's late result is ignored
        s.want("B")
        assertNull(s.current)          // B isn't loaded: no LUT rather than the wrong one
        s.want("A")
        assertSame(lutA, s.current)    // A is still the loaded one
        assertFalse(s.result("B", lutB))
        assertSame(lutA, s.current)
        // a late failure of an older choice doesn't clear the current one either
        assertFalse(s.result("B", null))
        assertSame(lutA, s.current)
        assertFalse(s.failed)
    }

    @Test
    fun aPressWithoutTheLookOnTheGpuIsRefusedAndTheNoteIsHonest() {
        val s = LutState()
        s.want("f:a.cube")
        // still loading
        assertEquals("The look is still loading: press again in a moment", LutState.refusal(look, s.failed, false, "a"))
        // loaded, not yet uploaded: still refused
        s.result("f:a.cube", lutA)
        assertNotNull(LutState.refusal(look, s.failed, false, "a"))
        // on the GPU: allowed, and the note names it
        assertNull(LutState.refusal(look, s.failed, true, "a"))
        assertEquals("Look: a", LutState.note(look, true, "a"))
        // never named when it isn't on the GPU
        assertEquals("RM Log", LutState.note(look, false, "a"))
        assertEquals("RM Log", LutState.note(look.copy(mode = ColourPlan.Mode.LOG), false, "a"))
        // a file that can't be read: refused with the reason
        val t = LutState()
        t.want("f:gone.cube")
        t.result("f:gone.cube", null)
        assertTrue(t.failed)
        assertTrue(LutState.refusal(look, t.failed, false, "gone")!!.contains("can't be read"))
        // 'Log in clip' records no LUT: never refused for it
        assertNull(LutState.refusal(look.copy(mode = ColourPlan.Mode.LOG), false, false, "a"))
        assertNull(LutState.refusal(look.copy(mode = ColourPlan.Mode.NONE), false, false, "a"))
    }

    // ---- #167, #173: the streaming reader ----

    /** A Reader of one endless line, counting what it gave out. */
    private class Endless : Reader() {
        var given = 0L
        override fun read(buf: CharArray, off: Int, len: Int): Int {
            java.util.Arrays.fill(buf, off, off + len, '7')
            given += len
            return len
        }
        override fun close() = Unit
    }

    @Test
    fun anEndlessLineIsRefusedAfterAFewKilobytes() {
        val r = Endless()
        val res = CubeParser.parse(r, "x")
        assertTrue(res is CubeParser.Result.Bad)
        assertTrue((res as CubeParser.Result.Bad).why.contains("longer than"))
        assertTrue("read ${r.given} chars", r.given <= 16 * 1024)
    }

    @Test
    fun aByteOrderMarkAndWindowsLineEndsAreRead() {
        val text = "\uFEFF# c\r\nLUT_3D_SIZE 2\r\n" + (0 until 8).joinToString("") { i ->
            "${i and 1} ${(i shr 1) and 1} ${(i shr 2) and 1}\r\n"
        }
        val r = CubeParser.parse(text, "bom")
        assertTrue((r as? CubeParser.Result.Bad)?.why ?: "", r is CubeParser.Result.Good)
        // old Mac line ends too
        assertTrue(CubeParser.parse(text.replace("\r\n", "\r"), "cr") is CubeParser.Result.Good)
    }

    private fun cube(n: Int, f: (Double, Double, Double) -> Triple<Double, Double, Double>): String {
        val sb = StringBuilder("LUT_3D_SIZE $n\n")
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) {
            val (x, y, z) = f(r / (n - 1.0), g / (n - 1.0), b / (n - 1.0))
            sb.append(x).append(' ').append(y).append(' ').append(z).append('\n')
        }
        return sb.toString()
    }

    private val smooth = { r: Double, g: Double, b: Double -> Triple(r * g + b * b * 0.5, 0.3 * g + 0.7 * r * r * b, 0.5 * r + g * b * b * 0.5) }

    @Test
    fun usualSizesParseAndLargerOnesAreRefused() {
        for (n in intArrayOf(17, 33, 65)) {
            val r = CubeParser.parse(java.io.StringReader(cube(n, smooth)), "s$n")
            assertTrue("$n points", r is CubeParser.Result.Good)
            val o = FloatArray(3)
            (r as CubeParser.Result.Good).lut.sample(1f, 1f, 1f, Lut.Interp.TETRAHEDRAL, o)
            assertEquals(1.5f, o[0], 1e-5f)
        }
        val big = CubeParser.parse("LUT_3D_SIZE 129\n0 0 0\n", "big")
        assertTrue((big as CubeParser.Result.Bad).why.contains("2..65"))
    }

    // ---- #167, #175: the import ----

    private fun tempDir(): File = Files.createTempDirectory("rmluts").toFile()

    /** Gives [n] bytes of [text] (repeated) and then fails like storage or a provider can. */
    private class Failing(private val text: ByteArray, private val n: Int) : InputStream() {
        private var i = 0
        override fun read(): Int {
            if (i >= n) throw IOException("storage full")
            return text[i++ % text.size].toInt() and 0xFF
        }
    }

    @Test
    fun aFailedImportLeavesNoFile() {
        val d = tempDir()
        val good = cube(2) { r, g, b -> Triple(r, g, b) }.toByteArray()
        val msg = LutLibrary.importStream(d, "half.cube", Failing(good, good.size / 2))
        assertTrue(msg, msg.contains("couldn't be saved"))
        assertEquals(emptyList<String>(), d.list()!!.toList())
        // a file that isn't a LUT: refused, nothing kept
        val bad = LutLibrary.importStream(d, "x.cube", "LUT_3D_SIZE 2\n0 0\n".byteInputStream())
        assertTrue(bad, bad.contains("isn't a usable LUT"))
        assertEquals(emptyList<String>(), d.list()!!.toList())
        // a good one: exactly its .cube, no temp file left
        val ok = LutLibrary.importStream(d, "good.cube", good.inputStream())
        assertTrue(ok, ok.startsWith("Imported good"))
        assertEquals(listOf("good.cube"), d.list()!!.toList())
        d.deleteRecursively()
    }

    @Test
    fun aTooLargeImportStopsAtTheCapAndLeavesNoFile() {
        val d = tempDir()
        val endless = object : InputStream() {
            var given = 0L
            override fun read(): Int { given++; return '0'.code }
            override fun read(b: ByteArray, off: Int, len: Int): Int { java.util.Arrays.fill(b, off, off + len, '0'.code.toByte()); given += len; return len }
        }
        val msg = LutLibrary.importStream(d, "huge.cube", endless)
        assertTrue(msg, msg.contains("too large"))
        assertTrue(endless.given <= CubeParser.MAX_BYTES + (1 shl 16))
        assertEquals(emptyList<String>(), d.list()!!.toList())
        d.deleteRecursively()
    }

    // ---- #174: tetrahedral interpolation against an independent reference ----

    /** The value of a [size]-point table made from [f] at p, by plain barycentric coordinates in
     *  whichever of the cell's six tetrahedra (along the grey diagonal) holds p, found by solving
     *  the 3x3 system for each, not by the fraction-ordering shortcut [Lut] uses. */
    private fun reference(size: Int, f: (Double, Double, Double) -> Triple<Double, Double, Double>, p: DoubleArray, ch: Int): Double {
        val n1 = size - 1
        val q = DoubleArray(3) { (p[it].coerceIn(0.0, 1.0)) * n1 }
        val base = IntArray(3) { minOf(kotlin.math.floor(q[it]).toInt(), n1 - 1) }
        val fr = DoubleArray(3) { q[it] - base[it] }
        fun value(c: IntArray): Double {
            val t = f((base[0] + c[0]) / n1.toDouble(), (base[1] + c[1]) / n1.toDouble(), (base[2] + c[2]) / n1.toDouble())
            return when (ch) { 0 -> t.first; 1 -> t.second; else -> t.third }
        }
        val perms = listOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 1), intArrayOf(1, 0, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1), intArrayOf(2, 1, 0))
        for (perm in perms) {
            val v = Array(4) { IntArray(3) }
            for (k in 1..3) { v[k] = v[k - 1].copyOf(); v[k][perm[k - 1]] = 1 }
            // p - v0 = sum l_k (v_k - v0): columns e1, e2, e3
            val m = Array(3) { row -> DoubleArray(3) { col -> v[col + 1][row].toDouble() } }
            val det = det3(m)
            val l = DoubleArray(3) { k ->
                val mk = Array(3) { row -> DoubleArray(3) { col -> if (col == k) fr[row] else m[row][col] } }
                det3(mk) / det
            }
            if (l.all { it >= -1e-9 } && l.sum() <= 1 + 1e-9)
                return (1 - l.sum()) * value(v[0]) + l[0] * value(v[1]) + l[1] * value(v[2]) + l[2] * value(v[3])
        }
        error("no tetrahedron holds $fr")
    }

    private fun det3(m: Array<DoubleArray>) =
            m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1]) - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0]) +
                    m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0])

    @Test
    fun tetrahedralMatchesBarycentricInAllSixTetrahedraAndAtTheEdges() {
        val size = 5
        val lut = Lut.of("smooth", size) { r, g, b, o -> val t = smooth(r, g, b); o[0] = t.first; o[1] = t.second; o[2] = t.third }
        val o = FloatArray(3)
        val fracs = doubleArrayOf(0.7, 0.4, 0.15)
        val perms = listOf(intArrayOf(0, 1, 2), intArrayOf(0, 2, 1), intArrayOf(1, 0, 2), intArrayOf(1, 2, 0), intArrayOf(2, 0, 1), intArrayOf(2, 1, 0))
        val points = ArrayList<DoubleArray>()
        for (cell in intArrayOf(0, 1, 3)) for (perm in perms)   // every ordering, in a low, middle and the top cell
            points += DoubleArray(3) { (cell + fracs[perm[it]]) / (size - 1.0) }
        // the edges: 0, 1, below 0 and above 1 (clamped), and the top cell's far corner
        for (e in listOf(0.0, 1.0, -0.1, 1.1)) points += doubleArrayOf(e, e, e)
        points += doubleArrayOf(1.0, 0.0, -0.1); points += doubleArrayOf(1.1, 0.5, 0.25); points += doubleArrayOf(0.0, 1.0, 0.6)
        for (p in points) {
            lut.sample(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), Lut.Interp.TETRAHEDRAL, o)
            for (ch in 0..2) {
                val want = reference(size, smooth, p, ch)
                assertEquals("(${p.joinToString()}) channel $ch", want, o[ch].toDouble(), 2e-5)
            }
        }
        // the points really cover all six orderings of the fractions
        val seen = points.take(18).map { p ->
            val q = DoubleArray(3) { p[it] * (size - 1) - kotlin.math.floor(p[it] * (size - 1)) }
            (0..2).sortedByDescending { q[it] }.joinToString("")
        }.toSet()
        assertEquals(6, seen.size)
    }

    // ---- #177: the 10-bit table ----

    @Test
    fun tenBitTablesKeepEveryNodeWithinHalfACode() {
        val n = 65
        val lut = Lut.of("smooth", n) { r, g, b, o -> val t = smooth(r, g, b); o[0] = t.first.coerceIn(0.0, 1.0); o[1] = t.second; o[2] = t.third }
        val words = lut.packed3d10
        assertEquals(n * n * n * 4, words.size)
        val o = FloatArray(3)
        var worst = 0.0
        var worst8 = 0.0
        for (i in 0 until n * n * n step 7) {
            val r = i % n; val g = (i / n) % n; val b = i / (n * n)
            lut.sample(r / (n - 1f), g / (n - 1f), b / (n - 1f), Lut.Interp.TRILINEAR, o)
            val w = (words[i * 4].toInt() and 0xFF) or ((words[i * 4 + 1].toInt() and 0xFF) shl 8) or
                    ((words[i * 4 + 2].toInt() and 0xFF) shl 16) or ((words[i * 4 + 3].toInt() and 0xFF) shl 24)
            assertEquals(3, w ushr 30)   // opaque
            for (ch in 0..2) {
                val v = ((w ushr (10 * ch)) and 1023) / 1023.0
                val want = o[ch].toDouble().coerceIn(0.0, 1.0)
                worst = maxOf(worst, abs(v - want))
                worst8 = maxOf(worst8, abs(Math.round(want * 255) / 255.0 - want))
            }
        }
        assertTrue("largest 10-bit error $worst", worst < 1 / 1023.0)
        assertTrue("an 8-bit table would be off by more ($worst8)", worst8 > 1 / 1023.0)
        // the tiled layout (OpenGL ES 3 without 3D external sampling) is 10-bit too
        Lut.Tiles(n).let { assertEquals(it.width * it.height * 4, lut.packedTiled10.size) }
    }
}
