package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** #44: a failing read ends the meter's loop instead of spinning. */
class AudioMeterTest {
    @Test(timeout = 2000)
    fun deadObjectErrorEndsTheLoop() {
        val blocks = AudioMeter.loop({ _, _, _ -> -6 /* ERROR_DEAD_OBJECT */ }, 2, true, AudioMeter.Run()) { _, _ -> }
        assertEquals(0, blocks)
    }

    @Test(timeout = 2000)
    fun stopFlagEndsTheLoop() {
        val run = AudioMeter.Run()
        var reads = 0
        val blocks = AudioMeter.loop({ _, _, len ->
            if (++reads == 30) run.running = false
            len
        }, 1, false, run) { _, _ -> }
        assertEquals(30, blocks)
    }

    @Test(timeout = 2000)
    fun levelsAreReported() {
        val run = AudioMeter.Run()
        var last = -999f
        var reads = 0
        AudioMeter.loop({ buf, _, len ->
            buf.fill(16384, 0, len)   // -6 dBFS
            if (++reads == 9) run.running = false
            len
        }, 2, false, run) { l, _ -> last = l }
        assertTrue("got $last", abs(last + 6.02f) < 0.1f)
    }

    /** A fake microphone that records who released it and can block in open and read. */
    private class FakeMic : AudioMeter.Mic {
        @Volatile var releasedBy: Thread? = null
        @Volatile var started = false
        @Volatile var stopped = false
        val released = CountDownLatch(1)
        private val unblock = CountDownLatch(1)

        override fun start() {
            started = true
        }

        override fun read(buf: ShortArray, off: Int, len: Int): Int {
            try {
                unblock.await()   // a read that blocks until stop()
            } catch (_: InterruptedException) {
                return -1
            }
            return if (stopped) 0 else len
        }

        override fun stop() {
            stopped = true
            unblock.countDown()
        }

        override fun release() {
            releasedBy = Thread.currentThread()
            released.countDown()
        }
    }

    private fun meter(factory: AudioMeter.MicFactory, out: AudioMeter.Levels = AudioMeter.Levels { _, _ -> }) =
            AudioMeter(out, factory, null)

    /** #84: stop() while the microphone is still opening: it is released, by the meter's own
     *  thread, and stop() doesn't wait for the opening to finish. */
    @Test(timeout = 5000)
    fun stopDuringOpenReleasesOnTheMeterThread() {
        val mic = FakeMic()
        val opening = CountDownLatch(1)
        val finishOpen = CountDownLatch(1)
        val m = meter({ _, _, _ ->
            opening.countDown()
            try {
                finishOpen.await()
            } catch (_: InterruptedException) {
                // test ends
            }
            mic
        })
        val run = m.start(1, true, 0, null)
        opening.await()
        val t0 = System.nanoTime()
        m.stop()                              // while open() is still running
        val stopMs = (System.nanoTime() - t0) / 1_000_000
        finishOpen.countDown()
        assertTrue("released", mic.released.await(2, TimeUnit.SECONDS))
        assertEquals("released by the meter's thread", run.thread, mic.releasedBy)
        assertFalse("never started after the stop", mic.started)
        assertTrue("stop() returned in $stopMs ms", stopMs < 50)
    }

    /** #120: a microphone that can't be opened ends the run: the meter isn't 'running', a new
     *  start makes a new run, and the levels fall to silence. Fails if the dead run stays set. */
    @Test(timeout = 5000)
    fun failedOpenEndsTheRun() {
        var last = 0f
        val m = meter({ _, _, _ -> null }) { l, _ -> last = l }
        val first = m.start(1, true, 0, null)
        first.thread?.join(2000)
        assertFalse("not running any more", m.isRunning)
        assertEquals(-90f, last, 0.01f)
        val second = m.start(1, true, 0, null)
        assertNotSame("a new run", first, second)
        second.thread?.join(2000)
    }

    /** #120: a microphone that dies mid-run (read error) ends the run the same way. */
    @Test(timeout = 5000)
    fun deadMicEndsTheRun() {
        val dead = object : AudioMeter.Mic {
            override fun start() = Unit
            override fun read(buf: ShortArray, off: Int, len: Int) = -6
            override fun stop() = Unit
            override fun release() = Unit
        }
        val m = meter({ _, _, _ -> dead })
        m.start(1, true, 0, null).thread?.join(2000)
        assertFalse(m.isRunning)
    }

    /** #84: stop() while a read is blocked returns at once (no join on the caller's thread) and
     *  the meter's thread, not the caller, releases the microphone. */
    @Test(timeout = 5000)
    fun stopDuringReadDoesNotWaitAndReleasesOnTheMeterThread() {
        val mic = FakeMic()
        val m = meter({ _, _, _ -> mic })
        val run = m.start(1, true, 0, null)
        while (!mic.started)
            Thread.sleep(2)
        val t0 = System.nanoTime()
        m.stop()
        val stopMs = (System.nanoTime() - t0) / 1_000_000
        assertTrue("released", mic.released.await(2, TimeUnit.SECONDS))
        assertEquals(run.thread, mic.releasedBy)
        assertNotSame("not released by the caller", Thread.currentThread(), mic.releasedBy)
        assertTrue("stop() returned in $stopMs ms", stopMs < 50)
    }
}
