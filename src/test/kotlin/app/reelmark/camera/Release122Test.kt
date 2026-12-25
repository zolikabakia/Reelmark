package app.reelmark.camera

import android.content.pm.ActivityInfo
import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Gamut
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.Transfer
import app.reelmark.camera.rec.ColourShader
import app.reelmark.camera.ui.GlyphTurn
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

/** 1.2.2: the orientation and upright-screen fixes from the person's phone test (#488-#493) and the
 *  rest of the open list (#475-#478, #486, #487). Each test was checked to fail with its fix reverted
 *  (build/r35_revert.py, output in build/r35_revert.txt). */
class Release122Test {

    private class Screen(val name: String, val w: Float, val h: Float, val d: Float, val top: Float, val bottom: Float)

    /** Upright phones and tablets (px), with their status bar and the space under the tabs. */
    private val upright = listOf(
            Screen("phone 1080x2400", 1080f, 2400f, 2.625f, 32 * 2.625f, 24 * 2.625f),
            Screen("phone 1080x2340", 1080f, 2340f, 2.625f, 32 * 2.625f, 24 * 2.625f),
            Screen("tablet 1600x2560", 1600f, 2560f, 2f, 24 * 2f, 24 * 2f),
            Screen("tablet 1200x1920", 1200f, 1920f, 1.5f, 24 * 1.5f, 24 * 1.5f))

    private fun overlaps(a: FloatArray, b: FloatArray) = a[0] < b[2] - 0.5f && b[0] < a[2] - 0.5f && a[1] < b[3] - 0.5f && b[1] < a[3] - 0.5f

    // ---- #488 one behaviour whatever keeps the screen upright, no snap ----

    @Test
    fun theRotateButtonKeptUprightActsAsAutoRotateOff() {
        for (dev in listOf(0, 90, 180, 270)) {
            val byButton = ClipShape.effectiveDeg(rotateTo = 0, testDeg = -1, sensorDeg = dev)
            val bySystem = ClipShape.effectiveDeg(rotateTo = -1, testDeg = -1, sensorDeg = dev)
            assertEquals("held at $dev: the same turn for the clip", bySystem, byButton)
            assertEquals("held at $dev: the same clip shape", ClipShape.vertical(ClipShape.Mode.AUTO, bySystem, false),
                    ClipShape.vertical(ClipShape.Mode.AUTO, byButton, false))
            // the controls' turn and so the layout: neither lets the screen follow
            val turn = GlyphTurn.target(dev, 0, screenFollows = false).toInt()
            assertEquals("held at $dev: laid out for the person", dev % 180 != 0, ControlRules.personLandscape(false, turn))
        }
        // lying flat (not known): the button still decides
        assertEquals(270, ClipShape.effectiveDeg(1, -1, -1))
    }

    @Test
    fun aSlowTurnChangesTheScreenOnceEachWayAndTheClipWithIt() {
        // the motion sensor's degrees in 5-degree steps to a quarter turn and back, with the screen kept
        // upright by the rotate button and by the system: the clip's shape and the layout change at the
        // same step, once on the way (past 55 degrees) and once back (under 35)
        val sweep = (0..90 step 5) + (85 downTo 0 step 5)
        for (rotateTo in listOf(0, -1)) {
            var dev = -1
            var lastLand: Boolean? = null
            val changes = mutableListOf<Int>()
            for (deg in sweep) {
                dev = OrientationMath.next(dev, (360 - deg) % 360)
                val turn = GlyphTurn.target(dev, 0, screenFollows = false).toInt()
                val land = ControlRules.personLandscape(false, turn)
                val vertical = ClipShape.vertical(ClipShape.Mode.AUTO, ClipShape.effectiveDeg(rotateTo, -1, dev), false)
                assertEquals("rotate_to $rotateTo at $deg degrees: the clip's shape goes with the layout", !land, vertical)
                if (lastLand != null && land != lastLand) changes += deg
                lastLand = land
            }
            assertEquals("rotate_to $rotateTo: once each way, at the turn points", listOf(60, 30), changes)
        }
    }

    // ---- #489 no system rotate button over the tabs ----

    @Test
    fun theScreenKeptByAutoRotateOffIsAskedForAsFixed() {
        val p = SettingsScreen.orientationRequest(-1, false, 0, autoRotate = false, userRotation = 0)
        assertEquals("auto-rotate off: upright, fixed", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, p)
        assertEquals("kept sideways by the system", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
                SettingsScreen.orientationRequest(-1, false, 0, autoRotate = false, userRotation = 1))
        assertEquals("auto-rotate on: follows the phone", ActivityInfo.SCREEN_ORIENTATION_FULL_USER,
                SettingsScreen.orientationRequest(-1, false, 0, autoRotate = true, userRotation = 0))
        assertEquals("the rotate button first", ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
                SettingsScreen.orientationRequest(3, false, 0, autoRotate = false, userRotation = 0))
    }

    // ---- the person's frame ----

    @Test
    fun theTurnedFrameLiesOnTheScreenAsViewRotationTurnsIt() {
        val w = 1080f
        val h = 2400f
        // turned 90 (clockwise): the person's top is the screen's right, so their up points right
        val o = ControlRules.toScreen(100f, 100f, 90, w, h)
        val up = ControlRules.toScreen(100f, 99f, 90, w, h)
        assertEquals(1f, up[0] - o[0], 1e-4f)
        assertEquals(0f, up[1] - o[1], 1e-4f)
        // their frame's corners are the screen's
        for (turn in listOf(0, 90, 180, -90)) {
            val pw = if (turn % 180 != 0) h else w
            val ph = if (turn % 180 != 0) w else h
            for ((x, y) in listOf(0f to 0f, pw to 0f, 0f to ph, pw to ph)) {
                val s = ControlRules.toScreen(x, y, turn, w, h)
                assertTrue("turn $turn corner on the screen", (s[0] == 0f || s[0] == w) && (s[1] == 0f || s[1] == h))
            }
        }
        // the status bar (the screen's top) is at the person's left turned 90, at their right turned -90
        assertEquals(24f, ControlRules.personInsets(0f, 24f, 0f, 16f, 90)[0])
        assertEquals(24f, ControlRules.personInsets(0f, 24f, 0f, 16f, -90)[2])
        assertEquals(16f, ControlRules.personInsets(0f, 24f, 0f, 16f, 180)[1])
    }

    // ---- #490 kept upright, phone sideways: the whole screen used ----

    @Test
    fun heldSidewaysWithTheScreenUprightTheScreenIsLaidOutSideways() {
        for (sc in upright.take(2)) for (turn in listOf(90, -90)) {
            assertTrue(ControlRules.personLandscape(false, turn))
            // laid out sideways the status bar is hidden, as on a screen turned sideways (1.2.2)
            val ins = ControlRules.personInsets(0f, 0f, 0f, sc.bottom, turn)
            val pw = sc.h
            val ph = sc.w
            val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, ins[0], ins[1], pw - ins[2], ph - ins[3], 16f / 9f, sc.d)
            val p = land.pic
            val area = (p[2] - p[0]) * (p[3] - p[1])
            val oldBand = sc.w * sc.w * 9f / 16f   // 1.2.1: a 16:9 band the screen's width
            assertTrue("${sc.name} turned $turn: the picture ($area) at least the old band ($oldBand)", area >= oldBand)
            // no empty band across the person's screen taller than about a tenth of it: 10.0 % at 1080x2400,
            // 11.2 % at 1080x2340, the same bands as the screen turned sideways with auto-rotate on (a 16:9
            // picture beside the column is limited by its width there)
            val gapAbove = p[1] - ins[1]
            val gapBelow = ph - ins[3] - p[3]
            assertTrue("${sc.name} turned $turn: no empty band ($gapAbove, $gapBelow of $ph)", gapAbove <= ph * 0.12f && gapBelow <= ph * 0.12f)
        }
    }

    // ---- #491 kept sideways, phone upright: the readouts at full size ----

    @Test
    fun keptSidewaysWithThePhoneUprightTheReadoutsAreARowAtFullSize() {
        // the screen is landscape (rotation 1 = 90 degrees) and the phone upright: the controls turn -90
        val turn = GlyphTurn.target(0, 90, screenFollows = false).toInt()
        assertEquals(-90, turn)
        assertFalse("laid out upright for the person", ControlRules.personLandscape(true, turn))
        val d = 2.625f
        val u = ControlRules.uprightLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 1080f, 2400f - 64 * d, 9f / 16f, false, d)
        assertTrue("a row of readouts 54 dp tall", u.read[3] - u.read[1] >= 50 * d)
        assertTrue("seven readouts at least 50 dp wide each", (u.read[2] - u.read[0]) / 7 >= 50 * d)
    }

    // ---- #492 nothing on the upright picture ----

    @Test
    fun theUprightPictureHasNothingOnIt() {
        for (sc in upright) for (lay in listOf(ControlRules.PreviewLayout.FIT, ControlRules.PreviewLayout.BARS))
            for (ratio in listOf(9f / 16f, 3f / 4f)) for (open in listOf(false, true)) {
                val t = sc.top
                val b = sc.h - sc.bottom - 64 * sc.d
                val u = ControlRules.uprightLayout(lay, 0f, t, sc.w, b, ratio, open, sc.d)
                val name = "${sc.name} $lay ${if (ratio < 0.7f) "9:16" else "3:4"}${if (open) " panel open" else ""}"
                for ((what, r) in listOf("top bar" to u.top, "readouts" to u.read, "tools" to u.tools, "record row" to u.row))
                    assertFalse("$name: the $what clear of the picture", overlaps(r, u.pic))
                if (open) assertFalse("$name: the panel clear of the picture", overlaps(u.panel, u.pic))
                assertTrue("$name: inside the screen", u.pic[1] >= t && u.pic[3] <= b && u.row[3] <= b + 0.01f)
                assertEquals("$name: the picture's shape", ratio, (u.pic[2] - u.pic[0]) / (u.pic[3] - u.pic[1]), 0.01f)
            }
        // fill: the whole area, the rows over it (on their backing)
        val f = ControlRules.uprightLayout(ControlRules.PreviewLayout.FILL, 0f, 84f, 1080f, 2200f, 9f / 16f, false, 2.625f)
        assertEquals(84f, f.pic[1])
        assertEquals(2200f, f.pic[3])
    }

    // ---- #493 upright Photo: no empty third ----

    @Test
    fun theUprightPhotoLeavesNoEmptyBand() {
        for (sc in upright.take(2)) for (ratio in listOf(3f / 4f, 9f / 16f)) {
            val t = sc.top
            val b = sc.h - sc.bottom - 64 * sc.d
            val u = ControlRules.uprightLayout(ControlRules.PreviewLayout.FIT, 0f, t, sc.w, b, ratio, false, sc.d)
            val above = u.pic[1] - u.read[3]
            val below = u.tools[1] - u.pic[3]
            assertTrue("${sc.name} $ratio: no band over a tenth of the screen ($above, $below of ${sc.h})",
                    above <= sc.h * 0.1f && below <= sc.h * 0.1f)
            // the person's photo: under the shutter's row the bottom third was empty
            val under = b - u.row[3]
            assertTrue("${sc.name} $ratio: nothing left empty under the record row ($under)", under <= sc.h * 0.1f)
        }
    }

    // ---- #486 / #487 messages sideways ----

    @Test
    fun aMessageStaysInsideTheTopStrip() {
        for ((w, h, d) in listOf(Triple(2560f, 1600f, 2f), Triple(1920f, 1200f, 1.5f))) {
            val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.BARS, 0f, 0f, w, h, 16f / 9f, d)
            assertFalse("a tablet takes the strips", land.side)
            // with a panel open (1.3.0, #504: without one it lies in the room under the bottom strip)
            val t = ControlRules.landscapeToast(land, land.info[3], d, panelOpen = true)
            val lines = t[3].toInt()
            assertTrue(lines >= 1)
            val bottom = t[1] + (ControlRules.TOAST_PAD_DP + lines * ControlRules.TOAST_LINE_DP) * d
            assertTrue("$w x $h: $lines line(s) end at $bottom, inside the strip (${land.info[3]})", bottom <= land.info[3])
            assertTrue("clear of the picture", bottom <= land.pic[1])
        }
    }

    @Test
    fun aMessageClearsAnOpenPanelInTheColumn() {
        val d = 2.625f
        val land = ControlRules.landscapeLayout(ControlRules.PreviewLayout.FIT, 0f, 0f, 2400f, 1080f, 16f / 9f, d)
        assertTrue(land.side)
        val tcBottom = ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)[1]
        val panel = ControlRules.landscapePanel(land, tcBottom, d)
        val t = ControlRules.landscapeToast(land, tcBottom, d, panelOpen = true)
        val bottom = t[1] + (ControlRules.TOAST_PAD_DP + t[3] * ControlRules.TOAST_LINE_DP) * d
        assertTrue("the message ($bottom) above the panel (${panel[1]})", bottom <= panel[1])
        // with no panel open, under the timecode as before
        assertEquals(tcBottom + 8 * d, ControlRules.landscapeToast(land, tcBottom, d)[1])
    }

    // ---- #476 Reset re-checks a picture being taken ----

    @Test
    fun resetWaitsForAPictureStartedWhileItsDialogWasOpen() {
        assertFalse(SettingsScreen.resetAllowedNow(recording = false, capturing = true))
        assertFalse(SettingsScreen.resetAllowedNow(recording = true, capturing = false))
        assertTrue(SettingsScreen.resetAllowedNow(recording = false, capturing = false))
    }

    // ---- #477 a WebM take's meter after its sound stops ----

    @Test
    fun theTakeMeterFallsWhenTheSoundStops() {
        val bal = AudioMeter.Ballistics(true)
        // loud, with the sound on
        repeat(10) { AudioMeter.takeReading(bal, doubleArrayOf(0.8, 0.5, 40.0, 1.0), 40.0) }
        var last = AudioMeter.takeReading(bal, doubleArrayOf(0.8, 0.5, 40.0, 1.0), 40.0)!!
        // the microphone stops: every poll brings no sound, and the meter falls
        repeat(60) {
            val db = AudioMeter.takeReading(bal, doubleArrayOf(0.0, 0.0, 0.0, 0.0), 40.0)
            assertNotNull("a poll after the sound stopped is shown (it froze, #477)", db)
            // the ballistics' floor is -90 dB (a level just above it reads a little lower)
            assertTrue("falling", maxOf(db!!, -90f) <= maxOf(last, -90f) + 1e-3f)
            last = db
        }
        assertTrue("near the floor after 2.4 s ($last)", last < -40f)
        // with the sound still on, a poll before new sound is still skipped (#472)
        assertEquals(null, AudioMeter.takeReading(bal, doubleArrayOf(0.0, 0.0, 0.0, 1.0), 40.0))
    }

    // ---- #475 HLG to Rec.709: a roll-off, and the gamut kept ----

    private fun unOetf(v: Double) = if (v < 0.081) v / 4.5 else ((v + 0.099) / 1.099).pow(1 / 0.45)

    @Test
    fun hlgHighlightsRollOffInsteadOfClipping() {
        var last = -1.0
        var lastStep = -1.0
        var c = 0.70
        while (c <= 1.0001) {
            val v = Transfer.hlgTo709(c, c, c)[1]
            assertTrue("HLG $c: still rising ($v after $last)", v > last)
            if (lastStep > 0) {
                val step = v - last
                assertTrue("HLG $c: a smooth slope (step $step after $lastStep)", step > lastStep * 0.5 && step < lastStep * 1.6)
            }
            if (last >= 0) lastStep = v - last
            last = v
            c += 0.02
        }
        val peak = Transfer.hlgTo709(1.0, 1.0, 1.0)[1]
        assertTrue("the HLG peak under SDR white ($peak)", peak < 0.995 && peak > 0.95)
        val ref = Transfer.hlgTo709(0.75, 0.75, 0.75)[1]
        assertTrue("reference white near 90-95 % ($ref)", ref in 0.88..0.95)
        // the knee itself: the same slope either side
        val k = Transfer.KNEE
        assertEquals(1.0, (Transfer.shoulder(k + 1e-6) - Transfer.shoulder(k)) / 1e-6, 1e-3)
    }

    @Test
    fun hlgColoursOutsideRec709KeepTheirLuminance() {
        val m = Transfer.BT2020_TO_709
        for (hlg in listOf(doubleArrayOf(0.2, 0.7, 0.2), doubleArrayOf(0.75, 0.0, 0.0), doubleArrayOf(0.1, 0.3, 0.7))) {
            val l = DoubleArray(3) { Transfer.hlgToLinear(hlg[it]) * ColourPlan.HLG_SCALE }
            val o = DoubleArray(3) { i -> m[i * 3] * l[0] + m[i * 3 + 1] * l[1] + m[i * 3 + 2] * l[2] }
            assertTrue("this colour lies outside Rec.709", o.any { it < 0.0 || it > 1.0 })
            val want = Transfer.shoulder(Gamut.luma(o[0], o[1], o[2])).coerceIn(0.0, 1.0)
            val out = Transfer.hlgTo709(hlg[0], hlg[1], hlg[2]).map { unOetf(it) }
            assertEquals("HLG ${hlg.toList()}: the luminance kept (clipping each channel changed it)", want, Gamut.luma(out[0], out[1], out[2]), 2e-3)
        }
    }

    @Test
    fun theGpuRollsOffAndFitsTheGamutToo() {
        val src = ColourShader.fragment(false, ColourPlan.Convert.HLG_TO_709, false, Lut.Interp.TETRAHEDRAL)
        assertTrue(src.contains("float shoulder(float y)"))
        assertTrue(src.contains("o *= shoulder(y) / y; o = fitGamut(o);"))
        // 1.1.8 clamped each channel right before the OETF
        assertFalse("no clip per channel before the OETF", src.contains("), 0.0, 1.0); return vec3(oetf709"))
    }
}
