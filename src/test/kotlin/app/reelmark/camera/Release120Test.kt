package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.2.0 (#479): the camera screen held sideways. Each test was checked to fail with its rule reverted
 *  (build/r33_revert.py; its output in build/r33_revert.txt). */
class Release120Test {
    private val fit = ControlRules.PreviewLayout.FIT
    private val bars = ControlRules.PreviewLayout.BARS
    private val fill = ControlRules.PreviewLayout.FILL
    private val wide = 16f / 9f

    private fun area(p: FloatArray) = (p[2] - p[0]) * (p[3] - p[1])

    // a phone, 1080 x 2400 at 420 dpi, turned: 2400 x 1080 px
    private val pd = 2.625f
    private fun phone(layout: ControlRules.PreviewLayout) = ControlRules.landscapeLayout(layout, 0f, 0f, 2400f, 1080f, wide, pd)

    // a tablet, 1600 x 2560 at 320 dpi, turned: 2560 x 1600 px
    private val td = 2f
    private fun tablet(layout: ControlRules.PreviewLayout) = ControlRules.landscapeLayout(layout, 0f, 0f, 2560f, 1600f, wide, td)

    @Test
    fun aPhoneKeepsTheReadoutsInALeftColumnAndCentresTheBiggestPicture() {
        val l = phone(fit)
        assertTrue("a wide phone: the left column", l.side)
        val p = l.pic
        assertEquals("the clip's shape", wide, (p[2] - p[0]) / (p[3] - p[1]), 0.01f)
        val gap = ControlRules.LAND_GAP_DP * pd
        assertTrue("clear of the column", p[0] >= l.info[2] + gap - 0.5f)
        assertTrue("clear of the controls", p[2] <= l.ctrl[0] - gap + 0.5f)
        assertEquals("centred across", p[0] - (l.info[2] + gap), (l.ctrl[0] - gap) - p[2], 0.5f)
        assertEquals("centred down", p[1], 1080f - p[3], 0.5f)
        assertTrue("bigger than with strips", area(p) > area(phone(bars).pic))
    }

    @Test
    fun aTabletKeepsTheReadoutsInStripsThatMeetThePicture() {
        val l = tablet(fit)
        assertFalse("16:10: strips leave the bigger picture", l.side)
        assertEquals("the top strip ends at the picture", l.pic[1], l.info[3], 0.01f)
        assertEquals("the bottom strip starts at it", l.pic[3], l.info2[1], 0.01f)
        assertEquals("aligned to its edges", l.pic[0], l.info[0], 0.01f)
        assertEquals(l.pic[2], l.info2[2], 0.01f)
        assertTrue("clear of the controls", l.pic[2] <= l.ctrl[0])
    }

    @Test
    fun betweenTheBarsTakesTheStrips() {
        assertFalse(phone(bars).side)
    }

    @Test
    fun fillTakesTheWholeAreaLeftOfTheControls() {
        val l = phone(fill)
        assertEquals(0f, l.pic[0], 0f)
        assertEquals(0f, l.pic[1], 0f)
        assertEquals("up to the control column", l.ctrl[0], l.pic[2], 0f)
        assertEquals(1080f, l.pic[3], 0f)
        assertTrue("the column lies over it", l.info[0] >= l.pic[0] && l.info[2] <= l.pic[2])
    }

    @Test
    fun oneSlimControlColumnAtTheRight() {
        val l = phone(fit)
        assertEquals("the tabs at the far edge", 2400f, l.tabs[2], 0f)
        assertEquals("the column meets them", l.tabs[0], l.ctrl[2], 0f)
        assertTrue("together under 15 % of the width (two columns took 18 %)", (2400f - l.ctrl[0]) / 2400f < 0.15f)
    }

    @Test
    fun theLeftColumnsRowsSitOnAGrid() {
        val r = ControlRules.landscapeInfoRows(0f, 380 * pd, pd)
        val gaps = (1 until 6).map { r[it * 2] - r[it * 2 - 1] }
        for (g in gaps) assertEquals("equal gaps", gaps[0], g, 0.01f)
        assertTrue("inside the column", r[11] <= 380 * pd + 0.01f)
        val tall = ControlRules.landscapeInfoRows(0f, 760 * td, td)
        assertTrue("on a tall column the gaps stay small", tall[2] - tall[1] <= 14 * td + 0.01f)
    }

    @Test
    fun theReadoutsGridFillsRowByRow() {
        val g = ControlRules.gridCell(6, 7, 2, 160f, 152f)
        assertEquals(0f, g[0], 0f)
        assertEquals(114f, g[1], 0.01f)
        assertEquals(80f, g[2], 0.01f)
        assertEquals(152f, g[3], 0.01f)
        val second = ControlRules.gridCell(1, 7, 2, 160f, 152f)
        assertEquals("the second cell beside the first", 80f, second[0], 0.01f)
        assertEquals(0f, second[1], 0f)
    }

    // ---- #480 the level's horizon stays the world's through every turn ----

    private fun screenOf(s: Float, deg: Float, flip: Boolean, mirror: Boolean) =
            Level.onScreenAngle(-Level.drawRoll(s, deg, flip, mirror), deg, flip, mirror)

    @Test
    fun theHorizonStaysLevelWithTheWorldMidTurn() {
        val s = 37f
        for (deg in listOf(0f, -15f, -45f, -75f, -90f, 30f, 90f, 180f))
            assertEquals("turn $deg: the line lies on the horizon, direction kept", Level.wrap180(-s), screenOf(s, deg, false, false), 0.01f)
    }

    @Test
    fun flipAndTheMirrorDontTurnTheHorizonTheWrongWay() {
        val s = 23f
        for (flip in listOf(false, true)) for (mirror in listOf(false, true)) for (deg in listOf(0f, -45f, -90f))
            assertEquals("flip $flip, mirror $mirror, turn $deg", Level.wrap180(-s), screenOf(s, deg, flip, mirror), 0.01f)
    }

    @Test
    fun levelIsJudgedOnTheLineEitherWayRound() {
        assertTrue(Level.isLevel(Level.wrap90(90f + -90f)))
        assertTrue("a half turn is the same line", Level.isLevel(Level.wrap90(90f + 90f)))
        assertFalse(Level.isLevel(Level.wrap90(30f)))
    }

    @Test
    fun theGravityFilterStartsAtItsFirstReadingAndNeverSwingsAQuarter() {
        val g = Level.Gravity()
        val a = Math.toRadians(50.0)
        g.add((9.81 * Math.sin(a)).toFloat(), (9.81 * Math.cos(a)).toFloat(), 0f)
        assertEquals("known at once", (9.81 * Math.sin(a)).toFloat(), g.x, 0.001f)
        val r0 = Level.roll(g.x, g.y, 0)
        val r1 = Level.roll(g.x, g.y, 1)
        assertEquals("the screen turning moves the roll a quarter, nothing in between", 90f, Level.wrap180(r0 - r1), 0.01f)
    }
}
