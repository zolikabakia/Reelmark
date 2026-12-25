package app.reelmark.camera

import app.reelmark.camera.rec.WebmTiming
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** 1.3.3: the fixes from the validation of 1.3.2 (#513-#516). Each test was checked to fail with its fix reverted
 *  (build/r39_revert.py, output in build/r39_revert.txt). */
class Release133Test {

    // ---- #513 the VP9 sound reader never waits ----

    @Test
    fun aSlowEncoderNeverHoldsUpTheMicrophoneReader() {
        val q = LinkedBlockingQueue<Long>(WebmTiming.SOUND_QUEUE_BLOCKS)
        var dropped = 0
        // 5 s of 10 ms blocks read while the encoder takes none
        val reader = Thread { for (i in 0 until 500) dropped += WebmTiming.offerDropOldest(q, i * 480L) }
        reader.isDaemon = true
        reader.start()
        reader.join(2000)
        val stuck = reader.isAlive
        reader.interrupt()
        assertFalse("the reader read all 500 blocks with none taken (1.3.2's waited once 100 were queued)", stuck)
        assertEquals("the oldest went", 400, dropped)
        assertEquals("the newest second kept", 100, q.size)
        assertEquals(400 * 480L, q.peek())
    }

    @Test
    fun theSoundTimelineStaysRightWhenBlocksAreDropped() {
        val q = LinkedBlockingQueue<Long>(WebmTiming.SOUND_QUEUE_BLOCKS)
        val gaps = WebmTiming.SoundGaps()
        var encoded = 0L   // frames on the sound's timeline: blocks encoded and silence for the dropped ones
        fun encode(first: Long) {
            val gap = gaps.before(first, 480)
            encoded += gap
            assertEquals("each block lands at its own time", first, encoded)
            encoded += 480
        }
        // an encoder taking one block for every three read
        for (i in 0 until 1000) {
            WebmTiming.offerDropOldest(q, i * 480L)
            if (i % 3 == 0) q.poll()?.let { encode(it) }
        }
        WebmTiming.drainForEnd(q).forEach { encode(it) }
        assertTrue("blocks were dropped", gaps.missing > 0)
        assertEquals("the sound as long as the microphone's 10 s", 1000 * 480L, encoded)
    }

    @Test
    fun noBlockIsLostAtTheStop() {
        val q = LinkedBlockingQueue<Int>(WebmTiming.SOUND_QUEUE_BLOCKS)
        val reading = AtomicBoolean(true)
        val offered = AtomicInteger(0)
        val reader = Thread {
            var i = 0
            while (reading.get()) {
                WebmTiming.offerDropOldest(q, i++)
                Thread.sleep(1)
            }
            WebmTiming.offerDropOldest(q, i++)   // the read under way when the take stopped
            offered.set(i)
        }
        reader.start()
        Thread.sleep(30)
        val rest = WebmTiming.finishSound({
            reading.set(false)
            reader.join(1000)
        }, q)
        assertEquals("the last block read is in, before the end of stream", offered.get() - 1, rest.last())
        assertEquals("every block read, in order", (0 until offered.get()).toList(), rest)
        assertTrue("nothing queued after the end", q.isEmpty())
    }

    // ---- #514 a held burst ends on an error or the camera closing ----

    @Test
    fun aFailedOrClosedBurstLeavesTheNextPressOrdinary() {
        val h = PhotoRules.HoldNames()
        // released while its last picture was being taken, which then failed
        h.start()
        h.next("RM_1", 2)
        h.release(inFlight = true)
        assertTrue(h.burstPicture)
        assertTrue("a burst was running", h.clear())
        assertFalse("the next press isn't the burst's", h.burstPicture)
        assertNull("nor named as its", h.name)
        // still held when the camera closed
        h.start()
        h.next("RM_2", 5)
        assertTrue(h.clear())
        assertFalse(h.active)
        assertNull(h.name)
        assertFalse("nothing left to end", h.clear())
    }

    // ---- #515 a press keeps its zoom and aspect ----

    @Test
    fun aQueuedSaveKeepsThePressTimeZoom() {
        try {
            DigitalZoom.set(2f)
            val shape = PhotoRules.PressShape.now(PhotoRules.Aspect.A4_3, PhotoRules.Format.JPEG, PhotoRules.Drive.SINGLE)
            // the save runs later on the photo thread
            val queued = { PhotoSaver.zoomFor(PhotoSaver.Kind.FUSED, shape.zoom) }
            DigitalZoom.set(1f)
            assertEquals("cropped by the zoom of its press, not of now", 2f, queued(), 1e-4f)
            assertEquals(PhotoRules.Aspect.A4_3, shape.aspect)
            assertEquals("a DNG still whole", 1f, PhotoSaver.zoomFor(PhotoSaver.Kind.DNG, shape.zoom), 1e-4f)
        } finally {
            DigitalZoom.reset()
        }
    }

    // ---- #516 a tap is told from a swipe on the screen ----

    @Test
    fun aSwipeIsNotATapWhenZoomed() {
        val w = 1000f
        val h = 2000f
        val tol = 80f
        // 100 px on the screen at 4x: 25 px on the whole frame, which 1.3.2 took for a tap
        assertNull(DigitalZoom.tapPoint(500f, 1000f, 600f, 1000f, w, h, 4f, tol))
        assertNull(DigitalZoom.tapPoint(100f, 100f, 100f, 320f, w, h, 4f, tol))
        assertNull("as when unzoomed", DigitalZoom.tapPoint(500f, 1000f, 600f, 1000f, w, h, 1f, tol))
        // a tap: only its end is mapped
        val p = DigitalZoom.tapPoint(700f, 1400f, 720f, 1410f, w, h, 4f, tol)
        assertNotNull(p)
        assertArrayEquals(floatArrayOf(500f + 220f / 4, 1000f + 410f / 4), p, 1e-3f)
    }
}
