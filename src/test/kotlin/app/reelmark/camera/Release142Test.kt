package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.4.2: the small items from the validation of 1.4.1 (#546-#550). The unit-testable one (#549) was checked to fail
 *  with its fix reverted (build/r44_revert.py, output in build/r44_revert.txt); #546 is checked on the emulator
 *  (build/r44_form.py, its revert in build/r44_form_revert.txt), the others in screenshots. */
class Release142Test {

    // ---- #549 the clock pill's words shrink before they are cut ----

    @Test
    fun theClockPillShrinksItsWordsInANarrowRoom() {
        val pad = 20f
        // the clock 50 wide, the battery 40, on one line 110
        val roomy = LayoutRules.pillFit(110f, 50f, 40f, pad, 300f)
        assertEquals("one line, full size", 1f, roomy.third, 0f)
        // too narrow even stacked (70): stacked and the words made smaller, to fit exactly
        val narrow = LayoutRules.pillFit(110f, 50f, 40f, pad, 60f)
        assertEquals(2, narrow.second)
        assertEquals(0.8f, narrow.third, 0.001f)
        assertTrue("the smaller words fit the room", 50f * narrow.third + pad <= 60f + 0.01f)
        // narrower still: never below the smallest size (only then cut, with an ellipsis)
        val tiny = LayoutRules.pillFit(110f, 50f, 40f, pad, 40f)
        assertEquals(LayoutRules.MIN_PILL_SCALE, tiny.third, 0f)
        assertTrue(tiny.first <= 40f)
    }
}
