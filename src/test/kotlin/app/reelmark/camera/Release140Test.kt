package app.reelmark.camera

import app.reelmark.camera.rec.WebmTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** 1.4.0: the layout overhaul and the 1.3.5 phone test's findings (#526-#537), and #524, #525. Each test was checked to
 *  fail with its fix reverted (build/r42_revert.py, output in build/r42_revert.txt). */
class Release140Test {

    // ---- #526 the auto white balance shown as the camera uses it ----

    /** CIE XYZ to linear sRGB, a stand-in sensor's colour matrix. */
    private val xyzToRgb = doubleArrayOf(3.2406, -1.5372, -0.4986, -0.9689, 1.8758, 0.0415, 0.0557, -0.2040, 1.0570)

    /** The white balance gains (r, g, g, b) such a camera applies under a light at [k] kelvin, [duv] off the black-body line. */
    private fun gainsFor(k: Double, duv: Double = 0.0): FloatArray {
        val p = WbEstimate.planckUv(k)
        val p2 = WbEstimate.planckUv(k + 10)
        // the normal to the line in uv, pointing up (towards green)
        var nx = -(p2[1] - p[1])
        var ny = p2[0] - p[0]
        val len = kotlin.math.sqrt(nx * nx + ny * ny)
        nx /= len
        ny /= len
        if (ny < 0) { nx = -nx; ny = -ny }
        val xy = WbEstimate.uvToXy(p[0] + nx * duv, p[1] + ny * duv)
        val xyz = doubleArrayOf(xy[0] / xy[1], 1.0, (1 - xy[0] - xy[1]) / xy[1])
        val rgb = DoubleArray(3) { r -> xyzToRgb[r * 3] * xyz[0] + xyzToRgb[r * 3 + 1] * xyz[1] + xyzToRgb[r * 3 + 2] * xyz[2] }
        val g = rgb[1]
        return floatArrayOf((g / rgb[0]).toFloat(), 1f, 1f, (g / rgb[2]).toFloat())
    }

    @Test
    fun theAutoWhiteBalanceReadsTheLightNot15000K() {
        for (k in doubleArrayOf(2850.0, 4000.0, 5500.0, 6500.0)) {
            val w = WbEstimate.estimate(gainsFor(k), xyzToRgb, xyzToRgb, 17, 21)!!
            assertEquals("$k K read back", k, w.kelvin, k * 0.02)
            assertEquals("no tint on the black-body line", 0.0, w.tint, 2.0)
        }
        val green = WbEstimate.estimate(gainsFor(5000.0, 0.01), xyzToRgb, xyzToRgb, 17, 21)!!
        assertTrue("a greenish light reads a positive (magenta) tint: ${green.tint}", green.tint > 20)
        val pink = WbEstimate.estimate(gainsFor(5000.0, -0.01), xyzToRgb, xyzToRgb, 17, 21)!!
        assertTrue("a pinkish one a negative tint: ${pink.tint}", pink.tint < -20)
        // a camera that lists no colour matrices: the gains' blue to red ratio
        val warm = WbEstimate.estimate(floatArrayOf(1.25f, 1f, 1f, 2.6f), null, null, 21, 0)!!
        assertEquals(2850.0, warm.kelvin, 150.0)
    }

    @Test
    fun theShownWhiteBalanceDoesNotFlicker() {
        val s = WbEstimate.Smoother()
        assertTrue(s.add(WbEstimate.Wb(5000.0, 0.0)))
        val first = s.shownK
        var changes = 0
        repeat(40) { i -> if (s.add(WbEstimate.Wb(if (i % 2 == 0) 5080.0 else 4920.0, if (i % 2 == 0) 1.0 else -1.0))) changes++ }
        assertEquals("a small wobble isn't shown", 0, changes)
        assertEquals(first, s.shownK)
        repeat(30) { s.add(WbEstimate.Wb(3200.0, 0.0)) }
        assertEquals("a real change is", 3200.0, s.shownK.toDouble(), 100.0)
    }

    // ---- #527 the clock and battery ----

    @Test
    fun theClockAndBatteryPillSaysTimeBatteryAndCharging() {
        assertEquals("15:21  82%\u00A0\u26A1\uFE0E", LayoutRules.statusLine("15:21", 82, true))
        assertEquals("15:21  82%", LayoutRules.statusLine("15:21", 82, false))
        assertEquals("15:21", LayoutRules.statusLine("15:21", -1, false))
    }

    // ---- #528, #529, #530 one even safe area ----

    @Test
    fun theSafeAreaIsEvenAndClearOfTheCutoutAndCorners() {
        val d = 2.625f
        val base = LayoutRules.BASE_MARGIN_DP * d
        // sideways on the test phone: the cutout on the left (132 px), rounded corners (~100 px), the gesture bar gone
        val m = LayoutRules.safeMargins(floatArrayOf(132f, 0f, 0f, 0f), floatArrayOf(100f, 100f, 100f, 100f), base)
        assertEquals("the left as the right", m[0], m[2], 0f)
        assertEquals("the top as the bottom", m[1], m[3], 0f)
        assertEquals("clear of the cutout", 132f, m[0], 0f)
        assertTrue("clear of the corners", m[1] >= 100f * LayoutRules.CORNER_SHARE)
        // 1.3.x: 10 px above the column, 75 px below it (the gesture bar)
        val bars = LayoutRules.safeMargins(floatArrayOf(0f, 10f, 0f, 75f), FloatArray(4), base)
        assertEquals(bars[1], bars[3], 0f)
        // a box's corner that far in along both edges is inside a rounded corner of that radius
        val r = 100f
        val c = r * LayoutRules.CORNER_SHARE
        val dx = r - c
        assertTrue("inside the arc", dx * dx + dx * dx <= r * r)
        // the readouts' cells (and their A badges) stay inside the safe area sideways
        val w = 2400f
        val h = 1080f
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, m[0], m[1], w - m[2], h - m[3], 16f / 9, d)
        assertTrue(land.info[0] >= m[0] && land.ctrl[2] <= w - m[2] + 0.5f && land.tabs[2] <= w - m[2] + 0.5f)
    }

    // ---- #531 the histogram takes the column's room ----

    @Test
    fun theHistogramGrowsWithTheColumn() {
        val d = 2.625f
        // the test phone sideways: 1080 px, the safe margins and the column's 12 dp padding
        val top = 21f + 12 * d
        val r = ControlRules.landscapeInfoRows(top, 1080f - 21f - 12 * d, d)
        val hist = (r[5] - r[4]) / d
        assertTrue("well over 1.3.x's 30 dp (about 50 px): $hist dp", hist >= 50f)
        assertTrue(hist <= LayoutRules.LAND_HIST_MAX_DP + 0.01f)
        val tall = ControlRules.landscapeInfoRows(0f, 2000f, 4f)
        assertEquals("at most its maximum", LayoutRules.LAND_HIST_MAX_DP, (tall[5] - tall[4]) / 4f, 0.01f)
    }

    // ---- #532 the level line ----

    @Test
    fun theLevelLineHasAColourAStrengthAndAnOutline() {
        val accent = 0xFFFFB43A.toInt()
        assertEquals(listOf("white", "amber", "green", "red", "cyan", "magenta"), LayoutRules.LEVEL_COLOURS.keys.toList())
        val (c, w, o) = LayoutRules.levelLook("cyan", "bold", false, accent)
        assertEquals(LayoutRules.LEVEL_COLOURS.getValue("cyan").second, c)
        assertTrue("thicker than 1.3.x's 2 dp", w > 2f)
        assertTrue("a dark outline", o > 0f)
        assertEquals("at level, the accent", accent, LayoutRules.levelLook("white", "normal", true, accent).first)
        assertNotEquals("an amber line turns another colour at level", accent, LayoutRules.levelLook("amber", "normal", true, accent).first)
    }

    // ---- #533 the themes ----

    @Test
    fun theThemesAreReadableAndHighContrastIsStrict() {
        for (p in Look.PALETTES) {
            assertTrue("${p.key}: text on panels AA", Look.contrast(p.text, p.panel) >= 4.5)
            assertTrue("${p.key}: dim text on panels AA", Look.contrast(p.textDim, p.panel) >= 4.5)
            val acc = Look.accentFor(p, 0xFFFFB43A.toInt(), true)
            assertTrue("${p.key}: the accent on the window", Look.contrast(acc, p.bg) >= 3.0)
        }
        val hc = Look.palette("contrast")
        assertTrue("pure black and white", hc.bg == 0xFF000000.toInt() && hc.text == 0xFFFFFFFF.toInt())
        assertTrue("AAA text", Look.contrast(hc.text, hc.panel) >= 7.0)
        assertTrue("heavier strokes", hc.strokeScale > 1f)
        assertEquals("its one bright accent whatever is chosen", hc.accent, Look.accentFor(hc, 0xFF5B8CFF.toInt(), false))
        assertEquals("purple's own accent with the default chosen", Look.palette("purple").accent, Look.accentFor(Look.palette("purple"), 0xFFFFB43A.toInt(), true))
        assertTrue(Look.PALETTES.map { it.key }.containsAll(listOf("graphite", "purple", "pink", "contrast")))
    }

    // ---- #534 the shutter while a still is taken ----

    @Test
    fun aStillShowsABusyRingNotTheStopSquare() {
        assertEquals(PhotoRules.ShutterLook.BUSY, PhotoRules.shutterLook(PhotoMode.State.CAPTURING, false))
        assertEquals(PhotoRules.ShutterLook.BUSY, PhotoRules.shutterLook(PhotoMode.State.SAVING, false))
        assertEquals(PhotoRules.ShutterLook.READY, PhotoRules.shutterLook(PhotoMode.State.IDLE, false))
        assertEquals(PhotoRules.ShutterLook.COUNTING, PhotoRules.shutterLook(PhotoMode.State.COUNTDOWN, false))
        assertEquals("interval pictures stop with a press", PhotoRules.ShutterLook.STOP, PhotoRules.shutterLook(PhotoMode.State.INTERVAL, false))
        assertEquals("a held burst too", PhotoRules.ShutterLook.STOP, PhotoRules.shutterLook(PhotoMode.State.CAPTURING, true))
    }

    // ---- #535 popovers beside their control, sized to what they hold ----

    @Test
    fun aPopoverSitsBesideItsControlInsideTheSafeArea() {
        val d = 2.625f
        val safe = floatArrayOf(132f, 31f, 2400f - 132f, 1080f - 31f)
        // a readout in the left column: a column popover to its right, centred on it
        val cell = floatArrayOf(160f, 300f, 560f, 400f)
        val sz = LayoutRules.popoverSize(true, true, 1, 5, true, (safe[3] - safe[1]) / d).map { it * d }
        val p = LayoutRules.popover(cell, sz[0], sz[1], safe, LayoutRules.Side.RIGHT, 6 * d)
        assertTrue("right of the column", p[0] >= cell[2])
        assertTrue("inside the safe area", p[1] >= safe[1] && p[3] <= safe[3] && p[2] <= safe[2])
        assertTrue("narrower than the 1.3.x column popover covering the readouts", p[2] - p[0] < 220 * d)
        // a tool near the bottom: moved up only as far as needed
        val low = LayoutRules.popover(floatArrayOf(2100f, 1000f, 2300f, 1060f), sz[0], sz[1], safe, LayoutRules.Side.LEFT, 6 * d)
        assertEquals(safe[3], low[3], 0.5f)
        assertTrue(low[2] <= 2100f)
        // upright: a strip as wide as a ruler and its keys, not the screen's width
        val strip = LayoutRules.popoverSize(false, true, 1, 3, true, 400f)
        assertTrue(strip[0] < 400f && strip[1] < 140f)
    }

    // ---- #536 the recording direction lock ----

    @Test
    fun theRecordingDirectionLockFixesTheClipNotTheControls() {
        assertEquals("off: as the phone is held", 90, ClipShape.lockedDeg(-1, 90))
        assertEquals("upright, held sideways", 0, ClipShape.lockedDeg(0, 90))
        assertTrue("an upright clip though held sideways", ClipShape.vertical(ClipShape.Mode.AUTO, ClipShape.lockedDeg(0, 90), false))
        assertFalse("a sideways clip though held upright", ClipShape.vertical(ClipShape.Mode.AUTO, ClipShape.lockedDeg(1, 0), false))
        assertEquals(ClipShape.deviceDegFor(3), ClipShape.lockedDeg(3, 0))
        assertNotEquals("the two sideways directions differ", ClipShape.lockedDeg(1, 0), ClipShape.lockedDeg(3, 0))
        assertEquals("", ClipShape.lockShort(-1))
        assertTrue(ClipShape.lockShort(1).isNotEmpty())
    }

    // ---- #537 only the controls turn ----

    @Test
    fun thePictureKeepsItsBoxWhenOnlyTheControlsTurn() {
        val d = 2.625f
        val m = floatArrayOf(21f, 21f, 21f, 21f)
        for (layout in ControlRules.PreviewLayout.entries) {
            // upright with a vertical clip, and turned sideways with a landscape clip: the same box on the screen
            val upright = LayoutRules.screenPicture(layout, 1080f, 2400f, m, true, 0, 16f / 9, d, false)
            val turned = LayoutRules.screenPicture(layout, 1080f, 2400f, m, false, -90, 16f / 9, d, false)
            for (i in 0 until 4) assertEquals("$layout edge $i", upright[i], turned[i], 0.5f)
            // the landscape clip laid out unturned on the upright screen would be the small box 1.3.x passed through
            val small = LayoutRules.screenPicture(layout, 1080f, 2400f, m, false, 0, 16f / 9, d, false)
            if (layout != ControlRules.PreviewLayout.FILL) assertTrue("$layout", (small[3] - small[1]) < (upright[3] - upright[1]) * 0.6f)
        }
        // the screen locked sideways, the phone upright: as sideways with a landscape clip unturned
        val a = LayoutRules.screenPicture(ControlRules.PreviewLayout.FIT, 2400f, 1080f, m, true, 90, 16f / 9, d, false)
        val b = LayoutRules.screenPicture(ControlRules.PreviewLayout.FIT, 2400f, 1080f, m, false, 0, 16f / 9, d, false)
        for (i in 0 until 4) assertEquals(b[i], a[i], 0.5f)
    }

    // ---- #524 the silence notes rate-limited ----

    @Test
    fun manyShortStretchesGiveAFewLines() {
        var t = 0L
        val out = ArrayList<String>()
        val n = WebmTiming.NoteLimiter(nowMs = { t }) { out.add(it) }
        repeat(100) { i ->
            n.note("stretch $i")
            t += 10
        }
        n.flush()
        assertTrue("100 notes in a second: ${out.size} lines", out.size <= 3)
        assertEquals("the first at once", "stretch 0", out[0])
        assertTrue("the rest counted: ${out.last()}", out.last().contains("held back"))
    }

    // ---- #525 the end of stream has a deadline ----

    @Test
    fun anEncoderThatNeverTakesTheEndOfStreamIsGivenUpOn() {
        var t = 0L
        var tries = 0
        val ok = WebmTiming.queueEnd({ tries++; t += 10; false }, {}, { t })
        assertFalse(ok)
        assertTrue("within its deadline: $t ms", t <= WebmTiming.END_LIMIT_MS + 20)
        assertTrue(tries > 10)
        var n = 0
        assertTrue("taken at the fifth try", WebmTiming.queueEnd({ ++n >= 5 }, {}, { 0L }))
        assertEquals(5, n)
    }
}
