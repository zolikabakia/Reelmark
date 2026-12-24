package app.reelmark.camera

import app.reelmark.camera.colour.ColourProfile
import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.AnalysisRules
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.io.Writer
import kotlin.math.abs

/** 1.1.1: the fixes from the validation of 1.1.0 (review cycle 17, #375-#396). */
class Release111Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- track mode (#375-#381) ----

    @Test
    fun aDirectTakeHasItsOwnTimeZero() {
        val c = TrackRules.TakeClock()
        c.start(1_000)
        assertEquals("a pipeline take waits for its first frame", 0L, c.zero(0, false))
        assertEquals(5_000L, c.zero(5_000, false))
        // the next take straight from the camera: its own start, not 0 and not the last take's
        c.start(9_000_000)
        assertEquals(9_000_000L, c.zero(0, true))
        c.pause(9_500_000)
        c.resume(9_700_000)
        assertEquals(200_000L, c.pausedTotalNs)
        c.start(20_000_000)
        assertEquals("a new take starts with no pauses", 0L, c.pausedTotalNs)
    }

    /** A 4 mm lens on a 6.4 x 4.8 mm, 4000 x 3000 sensor. */
    private fun lens(streamW: Int, streamH: Int, clipW: Int, clipH: Int, zoom: Double = 1.0, shareW: Double = 1.0, shareH: Double = 1.0,
                     turn1: Int = 0, mirror1: Boolean = false, turn2: Int = 0, mirror2: Boolean = false,
                     calib: FloatArray? = null, dist: FloatArray? = null) =
            TrackRules.Intrinsics(4f, 6.4f, 4.8f, 4000, 3000, 4000, 3000, zoom, streamW, streamH, clipW, clipH, shareW, shareH,
                    turn1, mirror1, turn2, mirror2, calib, dist, turn1, mirror1)

    @Test
    fun aWideStreamIsACropNotASqueezeAndZoomCounts() {
        // a 16:9 stream of a 4:3 array is its centred 4000 x 2250 crop: square pixels (#376)
        val d = TrackRules.derive(lens(1920, 1080, 1920, 1080))
        assertEquals(1200.0, d[0], 1e-3)
        assertEquals("fx == fy", d[0], d[1], 1e-3)
        assertEquals(960.0, d[2], 1e-6)
        assertEquals(540.0, d[3], 1e-6)
        // zoom 2x: half the array, twice the focal length in pixels
        val z = TrackRules.derive(lens(1920, 1080, 1920, 1080, zoom = 2.0))
        assertEquals(2400.0, z[0], 1e-3)
        assertEquals(2400.0, z[1], 1e-3)
        // a take straight from the camera turned upright by its tag: the same lens turned
        val v = TrackRules.derive(lens(1920, 1080, 1080, 1920, turn1 = 90))
        assertEquals(1200.0, v[0], 1e-3)
        assertEquals(1200.0, v[1], 1e-3)
        assertEquals(540.0, v[2], 1e-6)
        assertEquals(960.0, v[3], 1e-6)
    }

    @Test
    fun theCalibrationsPrincipalPointTurnsWithTheClip() {
        // an off-centre principal point (2100, 1400) in the 4000 x 3000 array, the whole 4:3 stream
        val calib = floatArrayOf(2500f, 2500f, 2100f, 1400f, 0f)
        val dist = floatArrayOf(0.1f, 0.01f, 0f, 0.01f, 0.02f)
        fun at(turn1: Int, mirror1: Boolean = false, turn2: Int = 0, mirror2: Boolean = false): DoubleArray {
            val q = (turn1 + turn2) % 180 == 90
            return TrackRules.derive(lens(4000, 3000, if (q) 3000 else 4000, if (q) 4000 else 3000,
                    turn1 = turn1, mirror1 = mirror1, turn2 = turn2, mirror2 = mirror2, calib = calib, dist = dist))
        }
        val r0 = at(0)
        assertEquals(2100.0, r0[2], 1e-6); assertEquals(1400.0, r0[3], 1e-6)
        val r90 = at(90)   // turned, not mirrored: (height - cy, cx)
        assertEquals(1600.0, r90[2], 1e-6); assertEquals(2100.0, r90[3], 1e-6)
        assertEquals(0.02, r90[5], 1e-6); assertEquals(-0.01, r90[6], 1e-6)
        val r180 = at(180)
        assertEquals(1900.0, r180[2], 1e-6); assertEquals(1600.0, r180[3], 1e-6)
        assertEquals(-0.01, r180[5], 1e-6); assertEquals(-0.02, r180[6], 1e-6)
        val r270 = at(270)
        assertEquals(1400.0, r270[2], 1e-6); assertEquals(1900.0, r270[3], 1e-6)
        // a mirror: x from the other side, p2 the other way
        val m = at(0, mirror2 = true)
        assertEquals(1900.0, m[2], 1e-6); assertEquals(1400.0, m[3], 1e-6)
        assertEquals(-0.02, m[6], 1e-6)
        // the front camera: turned 270 by the camera and mirrored
        val f = at(270, mirror1 = true)
        assertEquals(1600.0, f[2], 1e-6); assertEquals(1900.0, f[3], 1e-6)
        // the same turn split between the camera and the take gives the same clip
        val split = at(90, turn2 = 180)
        assertEquals(r270[2], split[2], 1e-6); assertEquals(r270[3], split[3], 1e-6)
    }

    @Test
    fun aFailingWriteEndsTheTrackWithoutAnException() {
        var calls = 0
        val bad = object : Writer() {
            override fun write(c: CharArray, off: Int, len: Int) {
                if (++calls > 2) throw IOException("No space left on device")
            }
            override fun flush() = Unit
            override fun close() = Unit
        }
        val w = TrackRules.TrackWriter(bad)
        assertTrue(w.line("t_s,frame"))
        assertFalse("the write that fails", w.line("0.1,2"))
        assertTrue(w.failed)
        assertTrue(w.failure?.contains("No space") == true)
        assertFalse("nothing more once failed", w.line("0.2,4"))
    }

    @Test
    fun trackFilesBelongToTheTakeAsSaved() {
        assertEquals("RM_1", TrackRules.Names.takeOf("RM_1.mp4"))
        assertEquals("a later part's take", "RM_1", TrackRules.Names.takeOf("RM_1_p2.mp4"))
        assertEquals("a clip Android renamed", "RM_1 (1)", TrackRules.Names.takeOf("RM_1 (1).mp4"))
        assertEquals("RM_1 (1)_track.csv", TrackRules.Names.csv(TrackRules.Names.takeOf("RM_1 (1).mp4")))
        // a two-part take: its track goes with its last part only
        assertFalse(TrackRules.Names.deleteWith("RM_1", listOf("RM_1_p2.mp4", "RM_2.mp4")))
        assertTrue(TrackRules.Names.deleteWith("RM_1", listOf("RM_2.mp4", "RM_1 (1).mp4")))
    }

    @Test
    fun everyCaptureHasItsOwnName() {
        val names = (1..1000).map { CineAppInterface.clipName() }
        assertEquals(1000, names.toSet().size)
        assertTrue(names[0], names[0].matches(Regex("RM_\\d{8}_\\d{6}_\\d{3}(_\\d+)?")))
    }

    @Test
    fun filesOfOneNameFarApartInTimeAreTwoShots() {
        fun f(id: Long, name: String, mime: String, added: Long) = MediaItems.PhotoFile(id, name, mime, added, 1000, 4000, 3000)
        val shots = MediaItems.group(listOf(f(1, "X.jpg", "image/jpeg", 100), f(2, "X.dng", "image/x-adobe-dng", 160)))
        assertEquals(2, shots.size)
        val pair = MediaItems.group(listOf(f(1, "Y.jpg", "image/jpeg", 100), f(2, "Y.dng", "image/x-adobe-dng", 101)))
        assertEquals(1, pair.size)
        assertEquals("RAW + JPEG", pair[0].label)
    }

    @Test
    fun theLensFileSaysHowToTurnThePoses() {
        val json = TrackRules.json(lens(1920, 1080, 1080, 1920, turn1 = 90, mirror1 = false, turn2 = 0), "Back", 30, false)
        assertTrue(json, json.contains("\"sensor_orientation\": 90"))
        assertTrue(json.contains("\"lens_facing\": \"back\""))
        assertTrue(json.contains("\"clip_rotation_deg\": 90"))
        assertTrue(json.contains("\"clip_mirrored\": false"))
        assertTrue(json.contains("\"stream_width\": 1920"))
    }

    @Test
    fun posesTakeTheFrameReallyShowing() {
        val r = TrackRules.FrameRing(4)
        assertEquals(-1L, r.frameAt(100))
        for (t in longArrayOf(100, 200, 300, 400, 500, 600)) r.add(t)   // frames 0..5, the ring keeps 2..5
        assertEquals(3L, r.frameAt(450))
        assertEquals(5L, r.frameAt(10_000))
        assertEquals(2L, r.frameAt(300))
        assertEquals("before every frame remembered", -1L, r.frameAt(250))
    }

    // ---- the analysis copy (#382, #383, #385, #396) ----

    @Test
    fun aTurnedPreviewsCopyHasItsAxesSwapped() {
        // TextureView transforms: upright (scale only), and a landscape quarter turn
        assertFalse(AnalysisRules.quarterTurn(floatArrayOf(1.3f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)))
        assertTrue(AnalysisRules.quarterTurn(floatArrayOf(0f, -1.33f, 2160f, 0.75f, 0f, 0f, 0f, 0f, 1f)))
        // shown 3840 x 2160 through a quarter turn: the content is 9:16, so the copy is 270 x 480
        assertArrayEquals(intArrayOf(270, 480), AnalysisRules.copySize(3840f, 2160f, true, 480))
        assertArrayEquals(intArrayOf(480, 270), AnalysisRules.copySize(3840f, 2160f, false, 480))
    }

    @Test
    fun theCopyHasThePicturesShape() {
        // upright with a 9:16 picture: no longer squashed into 480 x 270 (#383)
        assertArrayEquals(intArrayOf(270, 480), AnalysisRules.copySize(1080f, 1920f, false, 480))
        assertArrayEquals(intArrayOf(480, 360), AnalysisRules.copySize(1440f, 1080f, false, 480))
        assertArrayEquals(intArrayOf(108, 192), AnalysisRules.copySize(1080f, 1920f, false, 192))
    }

    @Test
    fun aQuickOffAndOnLeavesOneCopyLoop() {
        val loop = AnalysisRules.Loop()
        val g1 = loop.start() ?: error("starts")
        assertNull("a second start while one runs", loop.start())
        loop.stop()
        val g2 = loop.start() ?: error("starts again")
        assertFalse("the first loop's copy, still running, stops and publishes nothing", loop.current(g1))
        assertTrue(loop.current(g2))
        loop.stop()
        assertFalse(loop.current(g2))
    }

    @Test
    fun theFilterReusesItsBuffer() {
        val a = AnalysisRules.pixelBuffer(480 * 270)
        assertSame(a, AnalysisRules.pixelBuffer(480 * 270))
        assertNotEquals(a.size, AnalysisRules.pixelBuffer(192 * 108).size)
    }

    // ---- colour (#386) ----

    @Test
    fun stylesAndProfilesAgreeWithTheLogSettings() {
        Prefs.put(Prefs.LOG_STRENGTH, "strong")
        val rmlog = PictureStyle.settings(PictureStyle.of("rmlog") ?: error("style"))
        assertEquals("the RM Log style is RM Log itself", "normal", rmlog[Prefs.LOG_STRENGTH])
        assertNull(PictureStyle.settings(PictureStyle.of("vivid") ?: error("style"))[Prefs.LOG_STRENGTH])
        assertEquals("Flat records no look", "none", ColourProfile.settings(ColourProfile.P.FLAT, "look", "b:rmvivid")["colour_mode"])
        assertFalse("with a look the camera isn't asked for its flat curve", ColourProfile.cameraFlat(true, "flat"))
        assertTrue(ColourProfile.cameraFlat(false, "flat"))
        assertNotEquals("under HLG nothing is log", ColourProfile.P.LOG, ColourProfile.shown("log", true, "rec709", "normal"))
        assertEquals(ColourProfile.P.LOG, ColourProfile.shown("log", false, "rec709", "normal"))
        assertEquals(ColourProfile.P.STANDARD, ColourProfile.current("look", "flat", "normal"))
    }

    // ---- WebM (#388-#393) ----

    @Test
    fun aFrameDrawnInAPauseIsLeftOutWhenItComesLater() {
        val p = WebmTiming.Pauses()
        p.pause(10_000)
        // handed out after the resume, but drawn during the pause: left out
        p.resume(20_000)
        assertNull(WebmTiming.place(15_000, true, 1_000, p))
        // drawn just before the pause, handed out during it: kept, before the pause's time
        assertEquals(8_000L, WebmTiming.place(9_000, true, 1_000, p))
        // after the resume: the pause's 10 ms left out, after the last frame before it
        assertEquals(9_000L, WebmTiming.place(20_000, true, 1_000, p))
        // the sound after the pause: its own timeline has the pause's samples left out (25 ms of
        // microphone time is 15 ms of sound time), and lands where the picture of that moment does
        assertEquals(WebmTiming.place(25_000, true, 1_000, p), WebmTiming.placeSound(15_000, 1_000, p))
        assertNull("sound before the first picture", WebmTiming.placeSound(500, 1_000, p))
        assertNull(WebmTiming.placeSound(5_000, -1, p))
        assertEquals("never back in time", 9_001L, WebmTiming.monotonic(8_500, 9_000))
        assertEquals(9_500L, WebmTiming.monotonic(9_500, 9_000))
    }

    @Test
    fun aMicrophoneThatNeverDeliversCostsTheSoundNotTheTake() {
        assertEquals(WebmTiming.Start.WAIT, WebmTiming.muxerStart(-1, true, -1, 10_000_000))
        assertEquals(WebmTiming.Start.WAIT, WebmTiming.muxerStart(0, true, -1, 500_000))
        assertEquals(WebmTiming.Start.VIDEO_ONLY, WebmTiming.muxerStart(0, true, -1, WebmTiming.WAIT_US))
        assertEquals(WebmTiming.Start.WITH_SOUND, WebmTiming.muxerStart(0, true, 1, 0))
        assertEquals(WebmTiming.Start.VIDEO_ONLY, WebmTiming.muxerStart(0, false, -1, 0))
    }

    @Test
    fun theSoundGoesOnThePicturesClock() {
        // the camera stamps on the boot clock (100 s ahead of monotonic): sound moved onto it
        assertEquals(100_000_100L, WebmTiming.clockOffset(150_000_000, 50_000_000, 150_000_100))
        assertEquals(0L, WebmTiming.clockOffset(50_000_010, 50_000_000, 150_000_000))
    }

    @Test
    fun aWebmTakeStopsBeforeTheStorageIsFull() {
        assertFalse(WebmTiming.overLimit(10_000_000, 100_000_000))
        assertTrue(WebmTiming.overLimit(98_500_000, 100_000_000))
        assertTrue(WebmTiming.overLimit(4_000_000_000, 4_000_000_000))
    }

    // ---- fractional rates (#394) ----

    @Test
    fun afterAStallKeepingAndStampingStayOnOneGrid() {
        val pace = TakeKind.fractionalPace(24, true)
        val rnd = java.util.Random(5)
        var due = -1L
        var stamp = -1L
        var gapSeen = false
        var multi = 0
        var worst = 0L
        var t = 0L
        for (k in 0 until 3000) {
            t += 41_666_667L
            if (k == 1500) t += (2.3 * 41_666_667).toLong()   // the camera stalls for 2.3 frames
            val ts = t + (rnd.nextLong() % 2_000_000L)
            val r = TakeKind.paceFrame(due, stamp, ts, pace) ?: continue
            if (stamp >= 0 && r[1] - stamp > pace) { multi++; gapSeen = gapSeen || k >= 1500 }
            due = r[0]
            stamp = r[1]
            if (k > 1510) worst = maxOf(worst, abs(ts - stamp))
        }
        assertTrue(gapSeen)
        assertEquals("one multi-step, at the stall", 1, multi)
        assertTrue("within half a frame of real time (and the jitter of two frames): ${worst / 1e6} ms", worst < pace / 2 + 4_000_000L)
    }

    // ---- photos (#395) ----

    @Test
    fun mediaAsksForPhotosToo() {
        val p33 = OnboardingScreen.perms(2, 33)
        assertTrue(p33.contains(android.Manifest.permission.READ_MEDIA_IMAGES))
        assertTrue(p33.contains(android.Manifest.permission.READ_MEDIA_VIDEO))
        assertTrue(OnboardingScreen.perms(2, 34).contains(android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
        assertEquals(android.Manifest.permission.READ_MEDIA_VIDEO, OnboardingScreen.needed(2, 33))
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue(manifest.contains("android.permission.READ_MEDIA_IMAGES"))
    }
}
