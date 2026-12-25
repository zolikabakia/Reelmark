package app.reelmark.camera

import app.reelmark.camera.rec.WebmTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.3.5: the last low items from the validation of 1.3.4 (#521-#523). The sound tests run WebmTiming.SoundPath, the
 *  code the WebM encoder thread runs, against a fake encoder that, like a MediaCodec, turns input away while its output
 *  is full; the stop test runs WebmTiming.joinSound, which the writer's stop() calls. Each test was checked to fail with
 *  its fix reverted (build/r41_revert.py, output in build/r41_revert.txt). */
class Release135Test {

    /** Takes at most [cap] shorts a call and refuses input once [outLimit] inputs wait in its output, until drained;
     *  [stalled] refuses everything (an encoder slower than real time). What it took, in order. */
    private class OutputBoundEncoder(private val cap: Int, private val outLimit: Int) {
        val stream = ArrayList<Short>()
        var waiting = 0
        var refusals = 0
        var stalled = false
        val seen = ArrayList<Int>()   // what the stop's wait would read at each call
        var watch: (() -> Int)? = null
        val enc: (ShortArray, Int, Int) -> Int = { buf, off, n ->
            watch?.let { seen.add(it()) }
            if (stalled || waiting >= outLimit) {
                refusals++
                0
            } else {
                val m = minOf(n, cap)
                for (k in 0 until m) stream.add(buf[off + k])
                waiting++
                m
            }
        }
        val drain: () -> Unit = { waiting = 0 }
    }

    private fun mark(f: Long): Short = ((f % 30000) + 1).toShort()

    private val rate = 48000
    private val per = 480

    private fun feedBlock(path: WebmTiming.SoundPath, b: Int, fake: OutputBoundEncoder) {
        val first = b * per.toLong()
        path.block(ShortArray(per) { mark(first + it) }, per, first, first * 1_000_000 / rate, fake.enc)
    }

    // ---- #521 the encoder's output taken while feeding ----

    @Test
    fun theSoundGoesInWhenTheEncodersOutputIsTaken() {
        val fake = OutputBoundEncoder(cap = 160, outLimit = 2)   // a block takes three calls; the output holds two
        val path = WebmTiming.SoundPath(1, rate, drain = fake.drain) { false }
        for (b in 0 until 50) feedBlock(path, b, fake)
        path.end(fake.enc)
        assertEquals("all the sound", 50 * per, fake.stream.size)
        fake.stream.forEachIndexed { p, v -> assertEquals("frame $p is the microphone's", mark(p.toLong()), v) }
        assertEquals("none of it turned to silence", 0L, path.feed.filledFrames)
    }

    @Test
    fun aLongSilenceNeverFillsTheEncodersOutput() {
        val fake = OutputBoundEncoder(cap = Int.MAX_VALUE, outLimit = 2)
        val path = WebmTiming.SoundPath(1, rate, drain = fake.drain) { false }
        feedBlock(path, 0, fake)
        feedBlock(path, 101, fake)   // a second dropped by the reader: 50 chunks of silence first
        path.end(fake.enc)
        assertEquals(102 * per, fake.stream.size)
        assertEquals("the gap as silence", 100L * per, path.feed.filledFrames)
        assertEquals("the output taken between the chunks: never refused", 0, fake.refusals)
        assertEquals(mark(101L * per), fake.stream[101 * per])
    }

    // ---- #522 a stretch of sound gone in as silence is logged; #521 the final settle drains too ----

    @Test
    fun aSlowEncodersSilentStretchIsLoggedAndTheEndStillGoesIn() {
        val fake = OutputBoundEncoder(cap = Int.MAX_VALUE, outLimit = 2)
        val notes = ArrayList<String>()
        val path = WebmTiming.SoundPath(1, rate, drain = fake.drain, note = { notes.add(it) }) { false }
        fake.watch = { path.owedChunks() }
        for (b in 0 until 50) feedBlock(path, b, fake)
        fake.stalled = true   // slower than real time for half a second: those blocks go in as silence
        for (b in 50 until 100) feedBlock(path, b, fake)
        fake.stalled = false
        fake.seen.clear()
        path.end(fake.enc)
        assertEquals("the end goes in after the stall", 100 * per, fake.stream.size)
        assertEquals(0L, path.feed.owedFrames)
        assertEquals(2, notes.size)
        assertTrue(notes[0], notes[0].contains("goes in as silence from 500 ms (#522)"))
        assertTrue(notes[1], notes[1].contains("caught up at 1000 ms: from 500 ms, 500 ms went in as silence, 500 ms of it the microphone's sound (#522)"))
        // the stop's wait sees the last settle's work shrink (#523)
        assertTrue("work left read as the settle goes: ${fake.seen}", fake.seen.first() >= 24 && fake.seen.last() <= 1)
    }

    // ---- #523 the stop's wait ends when the sound thread makes no progress ----

    @Test
    fun noProgressForThreeSecondsEndsTheStopsWait() {
        val stuck = Thread { Thread.sleep(20_000) }
        stuck.isDaemon = true
        stuck.start()
        val t0 = System.nanoTime()
        // a full queue that never shrinks: 1.3.4 waited 3 s + 100 x 50 ms, lengthened again and again up to 30 s
        assertFalse(WebmTiming.joinSound(stuck, { WebmTiming.SOUND_QUEUE_BLOCKS }))
        val ms = (System.nanoTime() - t0) / 1_000_000
        stuck.interrupt()
        assertTrue("ended after 3 s without progress, not $ms ms", ms in 2900..4500)
    }
}
