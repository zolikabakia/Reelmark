package app.reelmark.camera

import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.ColourProfile
import app.reelmark.camera.colour.LogStrength
import app.reelmark.camera.colour.RmLog
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.PeakFilter
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/** 1.1.0: the feature requests #297-#302. */
class Release110Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- #302 photos in Media ----

    private fun f(id: Long, name: String, mime: String, added: Long, size: Long = 1000) =
            MediaItems.PhotoFile(id, name, mime, added, size, 4000, 3000)

    @Test
    fun aRawAndJpegPairIsOneShotWithBothFiles() {
        val shots = MediaItems.group(listOf(
                f(1, "RM_0001.dng", "image/x-adobe-dng", 100, 24_000_000),
                f(2, "RM_0001.jpg", "image/jpeg", 100, 3_000_000),
                f(3, "RM_0002.heic", "image/heif", 200)))
        assertEquals(2, shots.size)
        assertEquals("newest first", "RM_0002", shots[0].base)
        val pair = shots[1]
        assertEquals(2, pair.files.size)
        assertEquals("the JPEG is shown and opened, not the DNG", "RM_0001.jpg", pair.main.name)
        assertEquals("RAW + JPEG", pair.label)
        assertEquals(27_000_000L, pair.size)
        assertEquals("HEIC", shots[0].label)
    }

    @Test
    fun theFilterShowsClipsOrPhotos() {
        assertTrue(MediaItems.shows(MediaItems.Filter.ALL, false, photo = true, good = false))
        assertTrue(MediaItems.shows(MediaItems.Filter.ALL, false, photo = false, good = false))
        assertFalse(MediaItems.shows(MediaItems.Filter.CLIPS, false, photo = true, good = false))
        assertTrue(MediaItems.shows(MediaItems.Filter.PHOTOS, false, photo = true, good = false))
        assertFalse(MediaItems.shows(MediaItems.Filter.PHOTOS, false, photo = false, good = true))
        assertFalse("good takes are clips", MediaItems.shows(MediaItems.Filter.ALL, true, photo = true, good = true))
        assertEquals("video/*", MediaItems.shareType(0, 2))
        assertEquals("image/*", MediaItems.shareType(2, 0))
        assertEquals("*/*", MediaItems.shareType(1, 1))
        assertTrue("photo keys never meet clip ids", MediaItems.photoKey(0) < 0)
    }

    // ---- #298 focus peaking ----

    private fun picture(w: Int, h: Int, noise: Int, edge: Boolean, seed: Long = 7): IntArray {
        val r = java.util.Random(seed)
        return IntArray(w * h) { i ->
            val x = i % w
            val base = if (edge && x >= w / 2) 200 else 60
            (base + (if (noise > 0) r.nextInt(2 * noise + 1) - noise else 0)).coerceIn(0, 255)
        }
    }

    @Test
    fun peakingIgnoresSensorNoiseButFindsAnEdge() {
        val w = 160
        val h = 90
        val k = PeakFilter.Work(w, h)
        val out = ByteArray(w * h)
        val noiseOnly = PeakFilter.edges(picture(w, h, 12, false), w, h, 5, out, k)
        val withEdge = PeakFilter.edges(picture(w, h, 12, true), w, h, 5, out, k)
        // noise alone: at most a stray few in a thousand; the edge: its column marked down the frame
        assertTrue("noise marked $noiseOnly", noiseOnly < w * h / 200)
        assertTrue("edge marked $withEdge", withEdge > h)
        var onEdge = 0
        for (y in 2 until h - 2) for (x in w / 2 - 3..w / 2 + 2) if (out[y * w + x] == 1.toByte()) { onEdge++; break }
        assertTrue("rows with the edge marked: $onEdge", onEdge > (h - 4) * 3 / 4)
    }

    @Test
    fun aLoneBrightPixelIsNoiseNotAnEdge() {
        val w = 160
        val h = 90
        // a flat grey picture with a few single hot pixels, far apart
        val pic = IntArray(w * h) { 100 }
        for (y in 10 until h - 10 step 20) for (x in 10 until w - 10 step 20) pic[y * w + x] = 112
        val out = ByteArray(w * h)
        assertEquals(0, PeakFilter.edges(pic, w, h, 5, out, PeakFilter.Work(w, h)))
    }

    @Test
    fun peakingSensitivityLoosensTheThreshold() {
        val (m1, t1) = PeakFilter.params(1)
        val (m10, t10) = PeakFilter.params(10)
        assertTrue(m1 > m10 && t1 > t10)
        val w = 160
        val h = 90
        val pic = picture(w, h, 30, true, 3)
        val k = PeakFilter.Work(w, h)
        val out = ByteArray(w * h)
        assertTrue(PeakFilter.edges(pic, w, h, 10, out, k) >= PeakFilter.edges(pic, w, h, 1, out, k))
        assertEquals(255, PeakFilter.luma(0xFFFFFFFF.toInt()))
        assertEquals(0, PeakFilter.luma(0xFF000000.toInt()))
    }

    // ---- #301 colour profiles ----

    @Test
    fun logStrengthsKeepWhiteAndBlackAndChangeTheRange() {
        for (s in LogStrength.entries) {
            assertEquals(RmLog.WHITE, s.encode(1.0), 1e-9)
            assertEquals(RmLog.BLACK, s.encode(0.0), 1e-9)
            for (x in listOf(0.001, 0.01, 0.18, 0.5)) assertEquals(x, s.decode(s.encode(x)), 1e-9)
            // the toe joins smoothly at the cut
            assertEquals(s.encode(s.cut - 1e-9), s.encode(s.cut + 1e-9), 1e-6)
        }
        assertTrue(LogStrength.LOW.stops < LogStrength.NORMAL.stops && LogStrength.NORMAL.stops < LogStrength.STRONG.stops)
        assertEquals(RmLog.encode(0.18), LogStrength.NORMAL.encode(0.18), 1e-12)
        // another strength's code read as RM Log's code: the same light
        val y = LogStrength.STRONG.encode(0.18)
        assertEquals(RmLog.encode(0.18), LogStrength.STRONG.toRmLog(y), 1e-9)
    }

    @Test
    fun theViewLutGetsRmLogWhateverTheStrength() {
        val t = ColourPlan.lutInputTable(ColourPlan.Convert.NONE, LogStrength.LOW)
        val code = LogStrength.LOW.encode(0.18)
        val i = (code * 255).toInt()
        assertEquals(RmLog.encode(LogStrength.LOW.decode(i / 255.0)), (t?.get(i) ?: 0f).toDouble(), 1e-4)
        assertNull("RM Log itself needs no table", ColourPlan.lutInputTable(ColourPlan.Convert.NONE, LogStrength.NORMAL))
        val curve = LogStrength.STRONG.cameraCurve(64)
        assertEquals(128, curve.size)
        for (j in 1 until 64) assertTrue(curve[2 * j] >= curve[2 * j - 2])
    }

    @Test
    fun profilesSetTheCurveAndReadBack() {
        val log = ColourProfile.settings(ColourProfile.P.LOG_STRONG, "none", "")
        assertEquals("log", log["colour_mode"])
        assertEquals("strong", log["log_strength"])
        assertEquals("the view LUT shows log as normal", "b:rm709", log["lut"])
        assertNull("a chosen look stays", ColourProfile.settings(ColourProfile.P.LOG, "none", "u:mine")["lut"])
        val flat = ColourProfile.settings(ColourProfile.P.FLAT, "log", "")
        assertEquals("flat", flat["color"])
        assertEquals("none", flat["colour_mode"])
        assertNull("a look in the clip stays under Standard", ColourProfile.settings(ColourProfile.P.STANDARD, "look", "")["colour_mode"])
        assertEquals(ColourProfile.P.LOG_LOW, ColourProfile.current("log", "rec709", "low"))
        assertEquals(ColourProfile.P.FLAT, ColourProfile.current("none", "flat", "normal"))
        assertEquals(ColourProfile.P.STANDARD, ColourProfile.current("look", "rec709", "strong"))
        assertEquals("RM Log strong", ColourPlan(ColourPlan.Mode.LOG, null, app.reelmark.camera.colour.Lut.Interp.entries.first(), false,
                ColourPlan.Source.CURVE, strength = LogStrength.STRONG).logName)
    }

    // ---- #299 fractional rates and VP9 ----

    @Test
    fun fractionalRatesAndTheirLabels() {
        assertEquals(41_708_333L, TakeKind.fractionalPace(24, true))
        assertEquals(33_366_666L, TakeKind.fractionalPace(30, true))
        assertEquals(0L, TakeKind.fractionalPace(24, false))
        assertEquals(0L, TakeKind.fractionalPace(25, true))
        assertEquals("23.976", TakeKind.rateLabel(24, true))
        assertEquals("29.97", TakeKind.rateLabel(30, true))
        assertEquals("59.94", TakeKind.rateLabel(60, true))
        assertEquals("25", TakeKind.rateLabel(25, true))
        assertEquals("24", TakeKind.rateLabel(24, false))
    }

    /** Runs the pipeline's pacing over [seconds] of a camera at [fps]: (frames kept, the last stamp,
     *  the last camera time, the largest step between stamps, the smallest). */
    private fun pace(fps: Int, seconds: Int, jitterNs: Long): LongArray {
        val pace = TakeKind.fractionalPace(fps, true)
        val r = java.util.Random(1)
        var due = -1L
        var stamp = -1L
        var kept = 0L
        var maxStep = 0L
        var minStep = Long.MAX_VALUE
        var ts = 0L
        val n = fps.toLong() * seconds
        for (k in 0 until n) {
            ts = 1_000_000_000L * k / fps + (if (jitterNs > 0) r.nextLong() % jitterNs else 0)
            due = TakeKind.lapseKeep(due, ts, pace, pace / 2) ?: continue
            val next = TakeKind.paceStamp(stamp, ts, pace)
            if (stamp >= 0) {
                maxStep = maxOf(maxStep, next - stamp)
                minStep = minOf(minStep, next - stamp)
            }
            stamp = next
            kept++
        }
        return longArrayOf(kept, stamp, ts, maxStep, minStep)
    }

    @Test
    fun pacingKeepsOneFrameIn1001AndStaysInStepWithTheSound() {
        for (fps in listOf(24, 30)) {
            val (kept, last, camera, maxStep, minStep) = pace(fps, 1001, 2_000_000)
            val whole = fps * 1001L
            // 1000 of every 1001 frames, stamped exactly the fractional interval apart
            assertEquals("fps $fps kept", (whole - fps).toDouble(), kept.toDouble(), 2.0)
            assertEquals(TakeKind.fractionalPace(fps, true), maxStep)
            assertEquals(TakeKind.fractionalPace(fps, true), minStep)
            // after 1001 s the picture is within a frame of real time (the sound's clock)
            assertTrue("fps $fps drift ${camera - last} ns", abs(camera - last) < TakeKind.fractionalPace(fps, true))
        }
        // a pause: the stamp takes the real time up again, still on the grid
        val p = 41_708_333L
        val after = TakeKind.paceStamp(1_000_000_000L, 10_000_000_000L, p)
        assertEquals(0L, (after - 1_000_000_000L) % p)
        assertTrue(abs(after - 10_000_000_000L) < p)
    }

    @Test
    fun aCameraSlowerThanThePaceStaysOnTheGridAndInStep() {
        // the emulator: asked for 24 fps, its camera gives 16 (62.5 ms); 23.976 must not drift
        val pace = TakeKind.fractionalPace(24, true)
        var due = -1L
        var stamp = -1L
        var first = -1L
        for (k in 0 until 16 * 60) {
            val ts = 62_500_000L * k + 3_000_000_000L
            due = TakeKind.lapseKeep(due, ts, pace, pace / 2) ?: continue
            val next = TakeKind.paceStamp(stamp, ts, pace)
            if (first < 0) first = next
            if (stamp >= 0) assertTrue("a step of ${next - stamp}", next - stamp == pace || next - stamp == 2 * pace)
            assertEquals("on the grid", 0L, (next - first) % pace)
            assertTrue("frame $k: ${(ts - next) / 1e6} ms from real time", abs(ts - next) < pace)
            stamp = next
        }
    }

    @Test
    fun webmTimingStartsAtTheFirstPictureAndLeavesPausesOut() {
        val none = WebmTiming.Pauses()
        assertNull("sound before the first picture", WebmTiming.place(500, false, -1, none))
        assertEquals(0L, WebmTiming.place(1000, true, -1, none))
        assertEquals(500L, WebmTiming.place(1500, false, 1000, none))
        // 1.1.1 (#388): pauses are time ranges; a 3000 µs pause from 1500 to 4500
        val p = WebmTiming.Pauses().apply { pause(1500); resume(4500) }
        assertNull(WebmTiming.place(2000, true, 1000, p))
        assertEquals(1000L, WebmTiming.place(5000, true, 1000, p))
    }

    @Test
    fun vp9IsGreyedWithTheReasonWithoutAnEncoder() {
        val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304) { _, _ -> 60.0 }
        val vp9 = Formats.Encoder(Formats.MIME_VP9, intArrayOf(1), 4096, 2304) { _, _ -> 60.0 }
        val without = Formats.videoCodecs(listOf(avc), 34, 1920, 1080, 30, false).first { it.key == "vp9" }
        assertFalse(without.available)
        assertEquals("this phone has no VP9 encoder", without.why)
        assertTrue(Formats.videoCodecs(listOf(avc, vp9), 34, 1920, 1080, 30, false).first { it.key == "vp9" }.available)
        val direct = Formats.directCodecs(listOf(avc, vp9), 34, 1920, 1080, 30, false, false).first { it.key == "vp9" }
        assertFalse("a direct take has no GPU pipeline to write WebM from", direct.available)
        assertTrue(Formats.VideoCodec.VP9.webm)
        assertFalse(Formats.VideoCodec.HEVC.webm)
    }

    // ---- #300 preview layouts and the retro style ----

    @Test
    fun previewLayoutsPlaceThePicture() {
        val fit = ControlRules.previewBox(ControlRules.PreviewLayout.FIT, 0f, 0f, 1080f, 2340f, 9f / 16f, 200f, 1900f, true)
        assertArrayEquals(floatArrayOf(0f, 0f, 1080f, 1920f), fit, 0.5f)
        val bars = ControlRules.previewBox(ControlRules.PreviewLayout.BARS, 0f, 0f, 1080f, 2340f, 9f / 16f, 200f, 1900f, true)
        // between the bars: 1700 high, so 956 wide, centred
        assertEquals(200f, bars[1], 0.5f)
        assertEquals(1900f, bars[3], 0.5f)
        assertEquals(1080f / 2, (bars[0] + bars[2]) / 2, 0.5f)
        val fill = ControlRules.previewBox(ControlRules.PreviewLayout.FILL, 0f, 0f, 1080f, 2340f, 9f / 16f, 200f, 1900f, true)
        assertArrayEquals(floatArrayOf(0f, 0f, 1080f, 2340f), fill, 0f)
        assertEquals(ControlRules.PreviewLayout.FIT, ControlRules.PreviewLayout.of("nonsense"))
        assertEquals(1f, Look.styleScale(false), 0f)
        assertTrue(Look.styleScale(true) < 1f)
    }

    // ---- #297 track mode ----

    @Test
    fun trackRowsMatchTheVideoFrames() {
        val first = 5_000_000_000L
        // a sample 1 s into the clip with 0.5 s paused before it
        val t = TrackRules.clipTime(first + 1_500_000_000L, first, 500_000_000L)
        assertEquals(1.0, t, 1e-9)
        assertEquals(24L, TrackRules.frameAt(t, 24, false))
        assertEquals("23.976: frame 23 still", 23L, TrackRules.frameAt(t, 24, true))
        assertEquals(-1L, TrackRules.frameAt(-0.01, 24, false))
        assertEquals(0L, TrackRules.frameAt(0.0, 24, false))
        // frame k of a paced 23.976 clip starts at k x 1001/24000 s
        for (k in listOf(1L, 1000L, 864_000L)) {   // up to ten hours in
            val start = TakeKind.fractionalPace(24, true) * k / 1e9
            assertEquals(k, TrackRules.frameAt(start, 24, true))
            assertEquals(k - 1, TrackRules.frameAt(start - 0.001, 24, true))
        }
        val q = TrackRules.quaternion(floatArrayOf(0f, 0f, 0.6f))
        assertEquals(0.8f, q[0], 1e-6f)
        val row = TrackRules.row(t, 24, q, floatArrayOf(0.1f, 0f, -0.2f))
        assertEquals(TrackRules.HEADER.split(',').size, row.split(',').size)
        assertTrue(row.startsWith("1.000000,24,0.800000,"))
        assertTrue(TrackRules.applies(0.0, 24))
        assertFalse("timelapse", TrackRules.applies(1.0, 24))
        assertFalse("slow motion", TrackRules.applies(120.0, 30))
    }

    @Test
    fun lensIntrinsicsInTheClipsPixels() {
        // a 4 mm lens on a 6.4 x 4.8 mm sensor, 4000 x 3000 array, a 16:9 clip of the full width
        // (1.1.1: a 4:3 stream of the whole array, the clip 100 % x 75 % of it, not turned)
        val i = TrackRules.Intrinsics(4f, 6.4f, 4.8f, 4000, 3000, 4000, 3000, 1.0, 1280, 960, 1920, 1080, 1.0, 0.75,
                0, false, 0, false, null, floatArrayOf(0.1f, -0.05f, 0f, 0f, 0f))
        val d = TrackRules.derive(i)
        // fx = 4 / 6.4 x 4000 = 2500 array px, x 1920/4000 = 1200 clip px
        assertEquals(1200.0, d[0], 1e-3)
        assertEquals(1200.0, d[1], 1e-3)
        assertEquals(960.0, d[2], 1e-6)
        assertEquals(540.0, d[3], 1e-6)
        assertEquals(Math.toDegrees(2 * kotlin.math.atan(1920 / 2400.0)), d[4], 1e-4)
        // the camera's own calibration wins, its principal point moved into the crop
        val c = TrackRules.derive(TrackRules.Intrinsics(4f, 6.4f, 4.8f, 4000, 3000, 4000, 3000, 1.0, 1280, 960, 1920, 1080, 1.0, 0.75,
                0, false, 0, false, floatArrayOf(2480f, 2490f, 2010f, 1495f, 0f), null))
        assertEquals(2480 * 0.48, c[0], 1e-3)
        assertEquals((1495 - 375) * 0.48, c[3], 1e-3)
        val json = TrackRules.json(i, "Back \"wide\"", 24, true)
        assertTrue(json.contains("\"fps\": 23.9760"))
        assertTrue(json, json.contains("\"fx_px\": 1200.0000"))
        assertTrue(json.contains("\"distortion\": [0.100000,-0.050000,0.000000,0.000000,0.000000]"))
        assertTrue(json.contains("\"camera_calibration\": null"))
        assertTrue(json.contains("Back 'wide'"))
    }
}
