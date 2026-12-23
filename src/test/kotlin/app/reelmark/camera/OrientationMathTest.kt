package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Test

/** #76: the quarter the phone is held in, with hysteresis and no skipped jumps. */
class OrientationMathTest {
    @Test
    fun keepsTheQuarterWithin55Degrees() {
        assertEquals(0, OrientationMath.next(0, 50))
        assertEquals(0, OrientationMath.next(0, 310))
        assertEquals(90, OrientationMath.next(90, 140))
    }

    @Test
    fun changesQuarterBeyond55Degrees() {
        assertEquals(90, OrientationMath.next(0, 60))
        assertEquals(270, OrientationMath.next(0, 300))
    }

    @Test
    fun flipBetweenLandscapeSidesIsTaken() {
        assertEquals(90, OrientationMath.next(270, 90))
        assertEquals(270, OrientationMath.next(90, 300))
        assertEquals(180, OrientationMath.next(0, 180))
    }

    @Test
    fun unknownTakesTheNearestQuarter() {
        assertEquals(0, OrientationMath.next(-1, 44))
        assertEquals(90, OrientationMath.next(-1, 46))
        assertEquals(0, OrientationMath.next(-1, 350))
    }
}
