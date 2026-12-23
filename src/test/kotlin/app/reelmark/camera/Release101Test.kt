package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 1.0.1: the fix round after review cycle 16 (#367-#370). */
class Release101Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    @Test
    fun rawFramesAreCappedByTheFreeHeap() {
        // a 16 MP lens: 32 MB a frame; a 256 MB heap with 40 MB used and a 64 MB margin holds 4
        val frame = 4624L * 3472 * 2
        val mb = 1L shl 20
        val heap = RawRules.heapFrames(256 * mb, 40 * mb, frame)
        assertTrue("$heap frames", heap in 1 until 7)
        val cap = RawRules.rawCap(RawRules.maxRawImages(4624L * 3472), 0, heap)
        assertEquals(heap, cap)
        // so a RAW + JPEG bracket of 7 saves JPEG with the note instead of running the heap out
        val e = RawRules.effectiveFormat(PhotoRules.Format.RAW_JPEG, true, PhotoRules.Drive.BRACKET, 7, cap)
        assertEquals(PhotoRules.Format.JPEG, e.format)
        assertTrue(e.note!!.contains("at most $cap"))
        // and quick single presses stop at the cap
        assertFalse(RawRules.pressFits(cap, 1, RawRules.rawCap(8, cap, 0)))
        // a small (emulator-size) RAW frame: the reader's size is the limit
        assertEquals(8, RawRules.rawCap(8, 0, RawRules.heapFrames(256 * mb, 40 * mb, 1280L * 960 * 2)))
        assertEquals(0, RawRules.heapFrames(64 * mb, 40 * mb, frame))
    }

    @Test
    fun aCopyThatRunsOutOfMemoryClosesTheRest() {
        val closed = ArrayList<Int>()
        var failedN = 0
        var failure: Throwable? = null
        val out = RawRules.copyEach(listOf(1, 2, 3, 4, 5), { if (it == 3) throw OutOfMemoryError("test") else it * 10 }, { closed += it }) { t, n ->
            failure = t
            failedN = n
        }
        assertEquals(listOf(10, 20), out)            // the two copied
        assertEquals(listOf(3, 4, 5), closed)        // the failing one and the rest closed
        assertEquals(3, failedN)
        assertTrue(failure is OutOfMemoryError)
        // all copied: nothing closed here, nothing failed
        closed.clear()
        assertEquals(listOf(2, 4), RawRules.copyEach(listOf(1, 2), { it * 2 }, { closed += it }))
        assertTrue(closed.isEmpty())
    }

    @Test
    fun thePressOnTheDirectRouteAndItsNote() {
        // #370
        assertEquals(TakeKind.DirectPress.START, TakeKind.directPress(prepared = true, inSession = true, building = false, failure = null))
        assertEquals(TakeKind.DirectPress.WAIT_AND_REBUILD, TakeKind.directPress(true, false, false, null))
        assertEquals(TakeKind.DirectPress.WAIT_AND_REBUILD, TakeKind.directPress(false, false, true, null))   // #368: a rebuild under way
        assertEquals(TakeKind.DirectPress.REPREPARE, TakeKind.directPress(false, false, false, null))
        assertEquals(TakeKind.DirectPress.FAILED, TakeKind.directPress(false, false, false, "no file"))
        // #369: one note, with the Clip shape sentence when Clip shape isn't Auto
        assertTrue(TakeKind.directNote(false, shapeAuto = false).contains("not Clip shape"))
        assertTrue(TakeKind.directNote(false, shapeAuto = false).startsWith("10-bit straight from the camera"))
        assertFalse(TakeKind.directNote(true, shapeAuto = true).contains("Clip shape"))
        assertTrue(TakeKind.directNote(true, shapeAuto = true).startsWith("Slow motion"))
    }
}
