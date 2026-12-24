package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** 1.2.1: the re-fixes of #479 and #480 (#481-#485). Each test was checked to fail with its fix
 *  reverted (build/r34_revert.py; its output in build/r34_revert.txt).
 *
 *  The level is tested against a physical model written here, not the drawing's own formula (the
 *  1.2.0 sweep compared the drawing with itself, so it couldn't see the line tilt the wrong way):
 *  a phone turned counter-clockwise by t degrees (as its user sees it) reads gravity
 *  (g sin t, g cos t); the camera turns with it, so the world turns clockwise by t in its picture;
 *  Android's display rotation q turns the drawn screen against the phone, so a direction at angle a
 *  on the phone's upright screen lies at a - 90 q on the screen (y down, clockwise positive); the
 *  picture box's mirror maps an angle a to 180 - a and its Flip adds 180. */
class Release121Test {
    private val g = 9.81f

    private fun w180(a: Double): Double {
        var x = a % 360.0
        if (x > 180) x -= 360.0
        if (x <= -180) x += 360.0
        return x
    }

    private fun w90(a: Double): Double {
        var x = w180(a)
        if (x > 90) x -= 180.0
        if (x <= -90) x += 180.0
        return x
    }

    /** The model: where the world's horizontal lies in the picture on the screen. */
    private fun horizonOnScreen(t: Double, q: Int, flip: Boolean, mirror: Boolean): Double {
        var a = t - 90.0 * q
        if (mirror) a = 180.0 - a
        if (flip) a += 180.0
        return a
    }

    /** The model: world-up on the screen (the phone's own up, (0, -1) upright, the phone turned by t
     *  and the screen by q): a unit vector, y down. */
    private fun upOnScreen(t: Double, q: Int): DoubleArray {
        val a = Math.toRadians(-90.0 + t - 90.0 * q)   // up is -90 degrees; the world turns clockwise by t
        return doubleArrayOf(cos(a), sin(a))
    }

    /** The drawing's result taken to the screen through the picture box (the model's own mapping). */
    private fun boxToScreen(x: Float, y: Float, flip: Boolean, mirror: Boolean): DoubleArray {
        var a = x.toDouble()
        var b = y.toDouble()
        if (mirror) a = -a
        if (flip) { a = -a; b = -b }
        return doubleArrayOf(a, b)
    }

    private fun gravity(t: Double) = floatArrayOf((g * sin(Math.toRadians(t))).toFloat(), (g * cos(Math.toRadians(t))).toFloat())

    @Test
    fun tiltingThePhoneCounterClockwiseTurnsTheLineClockwise() {
        val gr = gravity(30.0)
        val geo = Level.geometry(gr[0], gr[1], 0, 0f, false, false)
        val a = Math.toDegrees(atan2(geo.line[1].toDouble(), geo.line[0].toDouble()))
        assertEquals("30 degrees counter-clockwise: the line turned 30 degrees clockwise (its right end lower)", 30.0, w90(a), 0.05)
    }

    @Test
    fun theLineLiesOnThePicturesHorizonInEveryQuarterAndTurn() {
        for (t in listOf(-170.0, -100.0, -60.0, -30.0, -5.0, 0.0, 12.0, 30.0, 45.0, 75.0, 90.0, 135.0, 180.0))
            for (q in 0..3) for (turn in listOf(0f, -45f, -90f, 90f, 180f)) for (flip in listOf(false, true)) for (mirror in listOf(false, true)) {
                val gr = gravity(t)
                val geo = Level.geometry(gr[0], gr[1], q, turn, flip, mirror)
                val s = boxToScreen(geo.line[0], geo.line[1], flip, mirror)
                val drawn = Math.toDegrees(atan2(s[1], s[0]))
                assertEquals("phone $t, display $q, turn $turn, flip $flip, mirror $mirror", 0.0,
                        w90(drawn - horizonOnScreen(t, q, flip, mirror)), 0.05)
            }
    }

    @Test
    fun theBubbleSitsOnTheRaisedSideWhateverFlipAndTheMirror() {
        for (t in listOf(-40.0, -10.0, 10.0, 40.0, 80.0, 100.0)) for (q in 0..3) for (turn in listOf(0f, -90f, 90f, 180f, -30f))
            for (flip in listOf(false, true)) for (mirror in listOf(false, true)) {
                val gr = gravity(t)
                val geo = Level.geometry(gr[0], gr[1], q, turn, flip, mirror)
                val b = boxToScreen(geo.u[0] * geo.raised, geo.u[1] * geo.raised, flip, mirror)
                // the model: the person's horizontal on the screen, and how far world-up leans along it
                val ua = Math.toRadians(turn.toDouble())
                val up = upOnScreen(t, q)
                val lean = up[0] * cos(ua) + up[1] * sin(ua)
                assertEquals("bubble x, phone $t, display $q, turn $turn, flip $flip, mirror $mirror", lean * cos(ua), b[0], 0.001)
                assertEquals("bubble y", lean * sin(ua), b[1], 0.001)
            }
        // upright, the phone turned counter-clockwise: its right side is up, the bubble goes right
        val gr = gravity(20.0)
        assertTrue(Level.geometry(gr[0], gr[1], 0, 0f, false, false).raised > 0f)
    }

    @Test
    fun theTiltBarMovesThePersonsDownWhateverFlipAndTheMirror() {
        for (turn in listOf(0f, 90f, -90f, 180f)) for (flip in listOf(false, true)) for (mirror in listOf(false, true)) {
            val geo = Level.geometry(0f, g, 0, turn, flip, mirror)
            val d = boxToScreen(geo.v[0], geo.v[1], flip, mirror)
            val va = Math.toRadians(turn + 90.0)
            assertEquals("turn $turn, flip $flip, mirror $mirror", cos(va), d[0], 0.001)
            assertEquals(sin(va), d[1], 0.001)
        }
    }

    @Test
    fun levelMeansThePicturesHorizonAlongThePersonsHorizontal() {
        // the screen kept upright, the phone exactly sideways (counter-clockwise), the labels turned 90
        val gr = gravity(90.0)
        assertTrue(Level.isLevel(Level.geometry(gr[0], gr[1], 0, 90f, false, false).offLevel))
        val g5 = gravity(85.0)
        assertTrue("5 degrees off", abs(Level.geometry(g5[0], g5[1], 0, 90f, false, false).offLevel) > 4f)
        // upright and level, mirrored: still level
        assertTrue(Level.isLevel(Level.geometry(0f, g, 0, 0f, false, true).offLevel))
    }

    // ---- #481 an open panel never covers the picture sideways (fit, bars) ----

    private fun overlaps(a: FloatArray, b: FloatArray) = a[0] < b[2] - 0.5f && b[0] < a[2] - 0.5f && a[1] < b[3] - 0.5f && b[1] < a[3] - 0.5f

    private class Screen(val name: String, val w: Float, val h: Float, val d: Float)

    private val screens = listOf(
            Screen("phone 1080x2400", 2400f, 1080f, 2.625f),
            Screen("phone 1080x2340, three-button bar at the side", 2340f - 48 * 2.625f, 1080f, 2.625f),
            Screen("tablet 1600x2560", 2560f, 1600f, 2f),
            Screen("tablet 1200x1920", 1920f, 1200f, 1.5f))

    private fun tcBottom(land: ControlRules.Landscape, d: Float) =
            if (land.side) ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)[1] else land.info[3]

    @Test
    fun anOpenPanelNeverCoversThePicture() {
        for (sc in screens) for (lay in listOf(ControlRules.PreviewLayout.FIT, ControlRules.PreviewLayout.BARS)) {
            val land = ControlRules.landscapeLayout(lay, 0f, 0f, sc.w, sc.h, 16f / 9f, sc.d)
            val p = ControlRules.landscapePanel(land, tcBottom(land, sc.d), sc.d)
            assertTrue("${sc.name} $lay: clear of the picture", !overlaps(p, land.pic))
            assertTrue("${sc.name} $lay: on the screen", p[0] >= 0f && p[2] <= sc.w && p[1] >= 0f && p[3] <= sc.h)
            assertTrue("${sc.name} $lay: tall enough for its ruler (${(p[3] - p[1]) / sc.d} dp)", p[3] - p[1] >= 84 * sc.d)
            if (sc.name.startsWith("phone")) assertTrue("${sc.name} $lay: a phone keeps the column", land.side)
            // in the strip the ruler (66 dp) and two chip rows a finger can hit (the emulator's tablet run
            // at 100 dp gave rows of 22 dp with words 6 dp high)
            if (!land.side) assertTrue("${sc.name} $lay: the strip's panel holds its rows (${(p[3] - p[1]) / sc.d} dp)", p[3] - p[1] >= 140 * sc.d)
        }
    }

    // ---- #484 the left column fits a short window ----

    @Test
    fun theLeftColumnFitsAShortWindow() {
        val d = 2.625f
        val top = 10 * d
        val bottom = top + 300 * d
        val r = ControlRules.landscapeInfoRows(top, bottom, d)
        for (i in 0 until 6) {
            assertTrue("row $i inside", r[i * 2] >= top - 0.01f && r[i * 2 + 1] <= bottom + 0.01f)
            if (i > 0) assertTrue("row $i after row ${i - 1}", r[i * 2] >= r[i * 2 - 1])
        }
    }

    // ---- #485 a message sideways never lies on the picture ----

    @Test
    fun aMessageSidewaysIsClearOfThePicture() {
        for (sc in screens) {
            val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, sc.w, sc.h, 16f / 9f, sc.d)
            val t = ControlRules.landscapeToast(land, tcBottom(land, sc.d), sc.d)
            val box = floatArrayOf(t[0] - t[2] / 2, t[1], t[0] + t[2] / 2, t[1] + 36 * sc.d)   // one line
            assertTrue("${sc.name}: clear of the picture", !overlaps(box, land.pic))
        }
    }

    @Test
    fun aChipsWordsAreMadeSmallerWithRoomToSpareNotCut() {
        // "16 MB/min" a hair wider than the column: scaled to exactly the width, the measured text came
        // out a fraction of a pixel over and lost its last letter on the emulator's phone
        val base = 32.8f
        val max = 120f
        for (w in listOf(120.5f, 122f, 130f, 150f)) {
            val size = ControlRules.fittingTextSize(base, w, max, 22f)
            assertTrue("$w: smaller", size < base)
            assertTrue("$w: room to spare (${w * size / base} of $max)", w * size / base <= max * 0.95f)
        }
        assertEquals("short words keep their size", base, ControlRules.fittingTextSize(base, 80f, max, 22f), 0f)
        assertEquals("never below the floor", 22f, ControlRules.fittingTextSize(base, 400f, max, 22f), 0f)
    }
}
