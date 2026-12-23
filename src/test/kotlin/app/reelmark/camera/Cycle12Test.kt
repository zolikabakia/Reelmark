package app.reelmark.camera

import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.ui.BarTouch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.atomic.AtomicInteger
import kotlin.random.Random

/** Review cycle 12: the main back lens by default (#240), room for the proxy when the storage is
 *  nearly full (#241), tests wait for a reopened camera (#243), bars act on the item the finger
 *  went down on (#245), the proxy flag changed atomically (#246). */
class Cycle12Test {
    private fun lens(mm: Int, role: String = "", front: Boolean = false) = LensCatalog.Lens().apply {
        equivMm = mm
        this.role = role
        this.front = front
    }

    @Test
    fun aFreshInstallOpensTheMainBackLens() {   // #240
        // listed as LensCatalog sorts them: back lenses widest first, then front
        val uw = lens(13, "UW")
        val w = lens(24, "W")
        val t = lens(77, "T")
        val f = lens(25, front = true)
        assertSame(w, LensCatalog.mainBack(listOf(uw, w, t, f)))
        // two lenses in the W range: the one nearest 26 mm
        val w35 = lens(35, "W")
        assertSame(w, LensCatalog.mainBack(listOf(uw, w, w35, t)))
        // no roles set: the back lens nearest 26 mm
        val a = lens(13)
        val b = lens(27)
        val c = lens(70)
        assertSame(b, LensCatalog.mainBack(listOf(a, b, c)))
        // a lone back lens (the emulator's 14 mm): that one
        val lone = lens(14)
        assertSame(lone, LensCatalog.mainBack(listOf(lone, f)))
        // no back lens: the first lens
        assertSame(f, LensCatalog.mainBack(listOf(f)))
        assertNull(LensCatalog.mainBack(emptyList()))
    }

    @Test
    fun theProxyPiecesKeepTheirRoomOnTheStorage() {   // #241
        val mb = 1_000_000L
        // 400 MB free with 470 MB of proxy pieces to write out after the stop: stop now
        assertTrue(ClipRecorder.storageFull(400 * mb, 470 * mb))
        // without a proxy, 400 MB free is above the 200 MB reserve
        assertFalse(ClipRecorder.storageFull(400 * mb, 0))
        // enough for the reserve and the pieces
        assertFalse(ClipRecorder.storageFull(700 * mb, 470 * mb))
        assertTrue(ClipRecorder.storageFull(199 * mb, 0))
    }

    @Test
    fun aTestWaitsWhileTheCameraIsReopened() {   // #243
        assertFalse(TestGate.canStart(rebuilding = false, codecWaiting = false, pipelineOk = true, pipelineFailed = false, cameraOpen = false))
        assertTrue(TestGate.canStart(rebuilding = false, codecWaiting = false, pipelineOk = true, pipelineFailed = false, cameraOpen = true))
    }

    @Test
    fun barsActOnlyOnALiftOnTheSameItemInside() {   // #245
        assertEquals(2, BarTouch.itemOnLift(downItem = 2, upItem = 2, inside = true))
        // slid to the neighbour: nothing
        assertEquals(BarTouch.NONE, BarTouch.itemOnLift(downItem = 2, upItem = 3, inside = true))
        // lifted off the bar (over the preview): nothing, though the clamped item would match
        assertEquals(BarTouch.NONE, BarTouch.itemOnLift(downItem = 2, upItem = 2, inside = false))
        // down outside any item (or a cancelled gesture): nothing
        assertEquals(BarTouch.NONE, BarTouch.itemOnLift(downItem = BarTouch.NONE, upItem = 1, inside = true))
    }

    @Test
    fun theProxyFlagFollowsTheNewestRequestInBothOrders() {   // #246
        // a slot without a proxy finishes, then Proxy is turned on: nothing to go by
        val a = ProxyFlag()
        a.request(false)
        a.publish(slotProxy = false, hasProxy = false)
        assertEquals(false, a.current)
        a.request(true)
        assertNull(a.current)
        // Proxy turned on first, then the older slot (without one) finishes: still nothing
        val b = ProxyFlag()
        b.request(false)
        b.request(true)
        b.publish(slotProxy = false, hasProxy = false)
        assertNull(b.current)
        // the newer slot finishes: its proxy
        b.publish(slotProxy = true, hasProxy = true)
        assertEquals(true, b.current)
        // no slot
        b.publish(slotProxy = null, hasProxy = false)
        assertNull(b.current)
    }

    @Test
    fun theProxyFlagNeverDiffersFromTheNewestRequestUnderRaces() {   // #246, two threads
        val flag = ProxyFlag()
        val rounds = 100_000
        val wanted = AtomicInteger(0)   // the newest request, 0/1, written only by the requester
        val bad = AtomicInteger(0)
        val start = CyclicBarrier(2)
        val requester = Thread {
            val r = Random(1)
            start.await()
            repeat(rounds) {
                val p = r.nextBoolean()
                flag.request(p)
                wanted.set(if (p) 1 else 0)
            }
        }
        val builder = Thread {
            val r = Random(2)
            start.await()
            repeat(rounds) {
                val p = r.nextBoolean()
                flag.publish(slotProxy = p, hasProxy = p)
            }
        }
        requester.start()
        builder.start()
        requester.join()
        builder.join()
        // once both are done, the flag is the newest request's choice or nothing
        val v = flag.current
        if (v != null && v != (wanted.get() == 1)) bad.incrementAndGet()
        assertEquals(0, bad.get())
        // and at every moment: a published flag always matches the request made last
        val checks = ProxyFlag()
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        val pub = Thread {
            val r = Random(3)
            while (!stop.get()) {
                val p = r.nextBoolean()
                checks.publish(p, p)
            }
        }
        pub.start()
        val r = Random(4)
        repeat(rounds) {
            val p = r.nextBoolean()
            checks.request(p)
            val now = checks.current
            // the publisher may have finished a slot since, for this request or an older one:
            // the flag is this request's choice or nothing, never the other choice
            if (now != null && now != p) bad.incrementAndGet()
        }
        stop.set(true)
        pub.join()
        assertEquals(0, bad.get())
    }
}
