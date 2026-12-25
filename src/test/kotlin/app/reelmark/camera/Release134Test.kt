package app.reelmark.camera

import app.reelmark.camera.rec.WebmTiming
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

/** 1.3.4: the fixes from the validation of 1.3.3 (#517-#520). The sound tests run WebmTiming.SoundPath, the code the
 *  WebM encoder thread runs for each block, against a fake encoder. Each test was checked to fail with its fix
 *  reverted (build/r40_revert.py, output in build/r40_revert.txt). */
class Release134Test {

    /** An encoder that takes at most [cap] shorts a call and refuses the calls [refuse] picks; what it took, in order. */
    private class FakeEncoder(private val cap: Int, private val refuse: (Int) -> Boolean) {
        val stream = ArrayList<Short>()
        var calls = 0
        var refusals = 0
        val enc: (ShortArray, Int, Int) -> Int = { buf, off, n ->
            val call = calls++
            if (refuse(call)) {
                refusals++
                0
            } else {
                val m = minOf(n, cap)
                for (k in 0 until m) stream.add(buf[off + k])
                m
            }
        }
    }

    /** The sample the microphone gave at frame [f] (never 0, which is silence). */
    private fun mark(f: Long): Short = ((f % 30000) + 1).toShort()

    private val rate = 48000
    private val per = 480   // a 10 ms block

    // ---- #517 every microphone frame keeps its place ----

    @Test
    fun aRefusingEncoderNeverMovesTheSound() {
        val path = WebmTiming.SoundPath(1, rate) { false }
        // refuses now and then, and twice for a while; takes 300 samples at most, so a block goes in in parts
        val fake = FakeEncoder(300) { it in 100..105 || it in 400..420 || it % 7 == 3 }
        val dropped = (40..59).toSet() + setOf(150, 151, 260)   // blocks the reader dropped
        for (b in 0 until 300) {
            if (b in dropped) continue
            val first = b * per.toLong()
            path.block(ShortArray(per) { mark(first + it) }, per, first, first * 1_000_000 / rate, fake.enc)
        }
        path.end(fake.enc)
        assertTrue("the encoder refused", fake.refusals > 20)
        assertEquals("the sound as long as the microphone's 3 s", 300 * per, fake.stream.size)
        fake.stream.forEachIndexed { p, v ->
            if (v != 0.toShort()) assertEquals("frame $p in its own place", mark(p.toLong()), v)
        }
        assertTrue("the dropped blocks and the refused sound went in as silence", path.feed.filledFrames > dropped.size * per)
        assertEquals("nothing left owed", 0L, path.feed.owedFrames)
        assertTrue("most of the sound itself went in", fake.stream.count { it != 0.toShort() } > 250 * per)
    }

    @Test
    fun nothingGoesInAheadOfWhatIsOwed() {
        val path = WebmTiming.SoundPath(1, rate) { false }
        // block 0 goes in (two calls of at most 300); block 1 is refused three times, and so is the silence owed for it
        // when block 2 comes; the encoder then takes everything again
        val fake = FakeEncoder(300) { it in 2..7 }
        for (b in 0 until 4) {
            val first = b * per.toLong()
            path.block(ShortArray(per) { mark(first + it) }, per, first, first * 1_000_000 / rate, fake.enc)
        }
        path.end(fake.enc)
        assertEquals(4 * per, fake.stream.size)
        fake.stream.forEachIndexed { p, v ->
            if (v != 0.toShort()) assertEquals("frame $p in its own place: block 2 waits for the silence owed before it", mark(p.toLong()), v)
        }
        assertEquals("blocks 1 and 2 went in as silence", 2L * per, path.feed.filledFrames)
    }

    @Test
    fun aPauseAndADropInStereoKeepTheTimeline() {
        // paused from 1.0 s to 1.5 s (blocks 100-149)
        val path = WebmTiming.SoundPath(2, rate) { it in 1_000_000L until 1_500_000L }
        val fake = FakeEncoder(300) { it % 5 == 1 }
        val dropped = (120..124).toSet() + (200..204).toSet()   // one gap inside the pause, one after it
        for (b in 0 until 300) {
            if (b in dropped) continue
            val first = b * per.toLong()
            path.block(ShortArray(per * 2) { mark(first + it / 2) }, per * 2, first, first * 1_000_000 / rate, fake.enc)
        }
        path.end(fake.enc)
        assertEquals("the pause left out, the gap after it filled", (300 - 50) * per * 2, fake.stream.size)
        for (k in fake.stream.indices) {
            val v = fake.stream[k]
            if (v == 0.toShort()) continue
            val fr = k / 2L
            val mic = if (fr < 100 * per) fr else fr + 50 * per   // after the pause, 0.5 s later on the microphone
            assertEquals("sample $k in its place", mark(mic), v)
        }
    }

    // ---- #518 the stop waits as long as the sound's work needs ----

    @Test
    fun theStopWaitsForAFullQueueAndNotForAHungThread() {
        val backlog = AtomicInteger(WebmTiming.SOUND_QUEUE_BLOCKS)
        // a lagging encoder: 35 ms a block, 3.5 s for a full queue (1.3.3 waited 3 s)
        val worker = Thread {
            while (backlog.get() > 0) {
                Thread.sleep(35)
                backlog.decrementAndGet()
            }
        }
        worker.isDaemon = true
        worker.start()
        assertTrue("the stop waited for the whole queue", WebmTiming.joinSound(worker, { backlog.get() }))
        assertEquals(0, backlog.get())
        // stuck with nothing left to do: the wait ends at its base
        val hung = Thread { Thread.sleep(5000) }
        hung.isDaemon = true
        hung.start()
        val t0 = System.nanoTime()
        assertFalse(WebmTiming.joinSound(hung, { 0 }, baseMs = 200))
        assertTrue("not lengthened for no work", (System.nanoTime() - t0) / 1_000_000 < 1500)
        hung.interrupt()
    }

    // ---- #519 the shutter redrawn when a burst ends ----

    @Test
    fun theShutterIsRedrawnWheneverABurstIsEnded() {
        val h = PhotoRules.HoldNames()
        var refreshed = 0
        var stopped = 0
        h.start()
        h.next("RM_1", 3)
        assertTrue(PhotoRules.endHold(h, { stopped++ }, { refreshed++ }))
        assertEquals("the timer stopped", 1, stopped)
        assertEquals("the shutter redrawn", 1, refreshed)
        assertFalse(h.burstPicture)
        // the camera closed between shots, nothing to end any more: still redrawn
        assertFalse(PhotoRules.endHold(h, { stopped++ }, { refreshed++ }))
        assertEquals(2, refreshed)
    }

    // ---- #520 a press keeps its format and drive, and is forgotten after its pictures ----

    @Test
    fun aPressKeepsItsFormatAndDriveUntilItsPicturesAreIn() {
        try {
            DigitalZoom.set(2f)
            val m = PhotoRules.PressMemory()
            m.press(PhotoRules.PressShape.now(PhotoRules.Aspect.A4_3, PhotoRules.Format.JPEG, PhotoRules.Drive.HDR))
            // the zoom, format and drive change before the pictures come
            DigitalZoom.set(1f)
            val now = { PhotoRules.PressShape.now(PhotoRules.Aspect.A16_9, PhotoRules.Format.HEIC, PhotoRules.Drive.BURST) }
            val sh = m.current(now)
            assertEquals("the press's format", PhotoRules.Format.JPEG, sh.format)
            assertEquals("the press's drive", PhotoRules.Drive.HDR, sh.drive)
            assertEquals(2f, sh.zoom, 1e-4f)
            assertEquals(PhotoRules.Format.JPEG, PhotoRules.jpegFormat(sh, burstPicture = false, burstFormat = PhotoRules.Format.HEIC))
            assertEquals("a held burst's own", PhotoRules.Format.HEIC, PhotoRules.jpegFormat(sh, burstPicture = true, burstFormat = PhotoRules.Format.HEIC))
            // its pictures are in: a picture with no press takes what is set now
            m.done()
            val after = m.current(now)
            assertEquals(PhotoRules.Format.HEIC, after.format)
            assertEquals(PhotoRules.Aspect.A16_9, after.aspect)
            assertEquals(1f, after.zoom, 1e-4f)
        } finally {
            DigitalZoom.reset()
        }
    }
}
