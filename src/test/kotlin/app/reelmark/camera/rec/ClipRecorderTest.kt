package app.reelmark.camera.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.math.abs

/** #36: proxy sizes must be multiples of 16 (encoders refuse others, e.g. 528x938). */
class ClipRecorderTest {
    @Test
    fun proxySizeIsMultipleOf16ForVerticalClips() {
        val s = ClipRecorder.Spec(width = 1080, height = 1920)
        assertEquals(0, ClipRecorder.proxyW(s) % 16)
        assertEquals(0, ClipRecorder.proxyH(s) % 16)
    }

    @Test
    fun proxySizeIsMultipleOf16ForCommonSizes() {
        for ((cw, ch) in listOf(1280 to 720, 720 to 1280, 1920 to 1080, 3840 to 2160, 2160 to 3840, 640 to 360)) {
            val s = ClipRecorder.Spec(width = cw, height = ch)
            val w = ClipRecorder.proxyW(s)
            val h = ClipRecorder.proxyH(s)
            assertEquals("${cw}x$ch", 0, w % 16)
            assertEquals("${cw}x$ch", 0, h % 16)
            // about half size, same shape within one 16-pixel step
            assertTrue(w <= cw / 2 && w > cw / 2 - 16)
            assertTrue(abs(h - w * ch.toDouble() / cw) <= 16)
        }
    }

    /** #82: the parts of a long take are "name", "name_p2", "name_p3"... */
    @Test
    fun partsAreNumberedAfterTheFirst() {
        assertEquals("RM_1", ClipRecorder.partName("RM_1", 1))
        assertEquals("RM_1_p2", ClipRecorder.partName("RM_1", 2))
        assertEquals("RM_1_p12", ClipRecorder.partName("RM_1", 12))
    }

    /** #107: each part's sound starts where the parts before it end in full (their durations
     *  added up), not one microsecond after the previous part's last sound sample. With the
     *  emulator's roll run (parts of 1771, 1728, 1792 ms, last AAC sample ~21 ms before each
     *  part's end) the old way drifted ~21 ms per roll-over. */
    @Test
    fun partsStartAfterTheFullDurationBeforeThem() {
        val s = ClipRecorder.partStarts(longArrayOf(1_771_000, 1_728_000, 1_792_000))
        assertEquals(0L, s[0])
        assertEquals(1_771_000L, s[1])
        assertEquals(3_499_000L, s[2])
        // an unreadable part (-1) doesn't pull the later ones back
        assertEquals(1_000_000L, ClipRecorder.partStarts(longArrayOf(1_000_000, -1, 2_000_000))[2])
    }

    /** #108: a later part's proxy starts at the proxy's last key frame at or before the part. */
    @Test
    fun proxyPartStartsAtTheKeyFrameBefore() {
        val keys = listOf(0L, 1_000_000L, 2_000_000L, 3_000_000L)
        assertEquals(1_000_000L, ClipRecorder.lastAtOrBefore(keys, 1_771_000))
        assertEquals(3_000_000L, ClipRecorder.lastAtOrBefore(keys, 3_000_000))
        assertEquals(Long.MIN_VALUE, ClipRecorder.lastAtOrBefore(keys, -5))
    }

    /** A new empty file in [dir], last changed [ageMs] ago. */
    private fun file(dir: File, name: String, now: Long, ageMs: Long = 0) = File(dir, name).also {
        assertTrue(it.createNewFile())
        if (ageMs > 0)
            assertTrue(it.setLastModified(now - ageMs))
    }

    /** #148: the sweep runs once per process: a second recorder (a rebuilt screen) deletes
     *  nothing, so a long take another recorder is finishing keeps its older pieces. */
    @Test
    fun secondSweepDeletesNothing() {
        ClipRecorder.resetSweepForTests()
        val dir = Files.createTempDirectory("rmsweep").toFile()
        val now = System.currentTimeMillis()
        val stale = ClipRecorder.STALE_TEMP_MS + 60_000
        file(dir, "RM_next_1_proxy.mp4", now, stale)
        assertEquals(1, ClipRecorder.sweepOnce(listOf(dir), now))
        val b = file(dir, "RM_next_2_proxy.mp4", now, stale)   // a long take's old piece
        assertEquals(0, ClipRecorder.sweepOnce(listOf(dir), now))
        assertTrue(b.exists())
        dir.deleteRecursively()
    }

    /** #138: the recorder's 30 s check uses the same rule as the live fixes: 300 m apart with
     *  500 m uncertainty is not a move (the old flat 100 m said it was). */
    @Test
    fun wobbleIsNotAMove() {
        assertFalse(ClipRecorder.movedFar(300f, 500f))
        assertTrue(ClipRecorder.movedFar(300f, 10f))
        assertFalse(ClipRecorder.movedFar(90f, 0f))
    }

    /** #134: the fragment shader samples with a high-precision texture coordinate when the GPU
     *  offers it (half precision loses detail at 3840 wide). Fails with the old mediump-only
     *  shader. */
    @Test
    fun shaderUsesHighPrecisionCoordinates() {
        val fs = FramePipeline.FRAGMENT_SHADER
        assertTrue(fs.contains("#ifdef GL_FRAGMENT_PRECISION_HIGH"))
        assertTrue(fs.contains("varying highp vec2 v;"))
        assertTrue("the extension line comes first", fs.startsWith("#extension GL_OES_EGL_image_external"))
    }

    /** #96: the prepared clip is rebuilt only when the allowed size moved by more than 10 %. */
    @Test
    fun limitChangeNeedsMoreThanTenPercent() {
        assertFalse(ClipRecorder.limitChanged(1_000_000_000L, 1_050_000_000L))
        assertTrue(ClipRecorder.limitChanged(1_000_000_000L, 1_200_000_000L))
        assertTrue(ClipRecorder.limitChanged(1_000_000_000L, 300_000L))
    }

    /** #75: proxy temp files left by a killed run are deleted at start; recent ones (a take
     *  still finishing) and other files are kept. */
    @Test
    fun staleProxyTempsAreDeleted() {
        val dir = Files.createTempDirectory("rmcache").toFile()
        val now = System.currentTimeMillis()
        val stale = ClipRecorder.STALE_TEMP_MS + 60_000
        val old = file(dir, "RM_next_1_proxy.mp4", now, stale)
        val fresh = file(dir, "RM_next_2_proxy.mp4", now)
        val other = file(dir, "thumb.jpg", now, stale)
        assertEquals(1, ClipRecorder.deleteStaleTemps(dir, now))
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        assertTrue(other.exists())
        dir.deleteRecursively()
    }
}
