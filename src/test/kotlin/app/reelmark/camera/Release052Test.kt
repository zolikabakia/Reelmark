package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** 0.5.2: what real-phone run 3 (2026-12-23, the test phone, 0.5.0) found. */
class Release052Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    private val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304) { _, _ -> 120.0 }
    private val hevc10 = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304) { _, _ -> 120.0 }
    private val enc = listOf(avc, hevc10)

    // ---- 1. HEVC 10-bit straight from the camera: the camera is asked for 10 bits ----

    @Test
    fun aDirectTenBitTakeAsksTheCameraForItsRecommendedProfile() {
        val listed = longArrayOf(1L, TakeKind.RANGE_HLG10, TakeKind.RANGE_HDR10)
        // run 3: "dynamic range 0" for a 10-bit take; now the camera's recommended profile...
        assertEquals(TakeKind.RANGE_HDR10, TakeKind.directRange(Formats.VideoCodec.HEVC10, false, listed, TakeKind.RANGE_HDR10))
        // ...or the first 10-bit one it lists when it recommends none (or one Android's HEVC
        // encoder can't carry, such as a Dolby Vision profile)
        assertEquals(TakeKind.RANGE_HLG10, TakeKind.directRange(Formats.VideoCodec.HEVC10, false, listed, 0L))
        assertEquals(TakeKind.RANGE_HLG10, TakeKind.directRange(Formats.VideoCodec.HEVC10, false, listed, 64L))
        // nothing 10-bit listed, an 8-bit codec, or slow motion: none
        assertEquals(0L, TakeKind.directRange(Formats.VideoCodec.HEVC10, false, longArrayOf(1L), 0L))
        assertEquals(0L, TakeKind.directRange(Formats.VideoCodec.HEVC, false, listed, TakeKind.RANGE_HLG10))
        assertEquals(0L, TakeKind.directRange(Formats.VideoCodec.HEVC10, true, listed, TakeKind.RANGE_HLG10))
        assertTrue(TakeKind.tenBitCamera(listed))
        assertFalse(TakeKind.tenBitCamera(longArrayOf(1L)))
        // a lens with no 10-bit picture: a direct 10-bit take falls back to HEVC 8-bit and says
        // why in the camera's terms, not the GPU's
        assertEquals(Formats.VideoCodec.HEVC, Formats.chooseDirect(Formats.VideoCodec.HEVC10, enc, 34, 1920, 1080, 30, false, false))
        val why = Formats.whyDirect(Formats.VideoCodec.HEVC10, enc, 34, 1920, 1080, 30, false, false)
        assertTrue(why, why.contains("10-bit picture") && !why.contains("GPU"))
        assertEquals(Formats.VideoCodec.HEVC10, Formats.chooseDirect(Formats.VideoCodec.HEVC10, enc, 34, 1920, 1080, 30, false, true))
    }

    // ---- 2. HLG straight from the camera, without the GPU or the camera's HLG recording profile ----

    @Test
    fun hlgGoesStraightFromTheCameraWhereTheLensGivesHlg10() {
        // run 3: refused "(the GPU has no 10-bit surfaces)"; a direct take has no GPU in its way
        assertEquals(Formats.VideoCodec.HDR_HLG, Formats.chooseDirect(Formats.VideoCodec.HDR_HLG, enc, 34, 1920, 1080, 30, true, true))
        assertEquals(TakeKind.RANGE_HLG10, TakeKind.directRange(Formats.VideoCodec.HDR_HLG, false, longArrayOf(1L, 2L), 0L))
        // a lens without HLG10: HEVC 10-bit where its camera gives 10 bits, else HEVC
        assertEquals(Formats.VideoCodec.HEVC10, Formats.chooseDirect(Formats.VideoCodec.HDR_HLG, enc, 34, 1920, 1080, 30, false, true))
        assertEquals(Formats.VideoCodec.HEVC, Formats.chooseDirect(Formats.VideoCodec.HDR_HLG, enc, 34, 1920, 1080, 30, false, false))
        assertEquals("this lens offers no HLG output", Formats.whyDirect(Formats.VideoCodec.HDR_HLG, enc, 34, 1920, 1080, 30, false, true))
        // Settings offers it when the direct route can take it, saying how
        val pipeline = Formats.videoCodecs(enc, 34, 1920, 1080, 30, false, false, false)
        val shown = Formats.withDirect(pipeline, Formats.directCodecs(enc, 34, 1920, 1080, 30, true, true)).associateBy { it.key }
        assertTrue(shown.getValue("hlg").available)
        assertTrue(shown.getValue("hlg").why.contains("straight from the camera"))
        assertTrue(shown.getValue("hevc10").available)
        // direct takes off: the pipeline's list as it was
        assertFalse(Formats.withDirect(pipeline, null).first { it.key == "hlg" }.available)
    }

    // ---- 3. slow motion: a high-speed rate the lens lists isn't brought down at start ----

    @Test
    fun aHighSpeedRateSurvivesTheStartUpCheck() {
        // run 3's 240 fps became 60 before the camera opened (the lens's normal ranges only)
        assertEquals(240, LensLimits.fpsFor(240, null, listOf(120, 240)) { 60 })
        assertEquals(120, LensLimits.fpsFor(120, emptyList(), listOf(120, 240)) { 60 })
        // not listed as high speed: the closest normal rate, as before
        assertEquals(60, LensLimits.fpsFor(240, null, emptyList()) { 60 })
        // with the camera open the ruler's list decides (it holds the high-speed rates it offers)
        assertEquals(240, LensLimits.fpsFor(240, listOf(24, 30, 60, 120, 240), listOf(120, 240)) { 60 })
        assertEquals(60, LensLimits.fpsFor(240, listOf(24, 30, 60), listOf(120, 240)) { 60 })
        // the file: 240 captured, played at 30 (8x slower), or at its own rate
        assertEquals(240.0 to 30, TakeKind.rates(240, true, 30, 0.0))
        assertEquals(240.0 to 240, TakeKind.rates(240, true, 0, 0.0))
        // the recorder is given the capture rate, so it stretches the take
        assertEquals(240.0, TakeKind.recorderCaptureRate(240.0, 30), 1e-9)
    }

    // ---- 4. timelapse: one frame per interval, at the play rate ----

    @Test
    fun aTimelapseKeepsOneFrameAnInterval() {
        // run 3: 10 s at one frame a 0.5 s gave 235 frames in 0.82 s (every frame kept, squeezed)
        val interval = TakeKind.lapseIntervalNs(2.0, 24)
        assertEquals(500_000_000L, interval)
        // the recorder gets the pipeline's frames as they come: no time-lapse of its own
        assertEquals(24.0, TakeKind.recorderCaptureRate(2.0, 24), 1e-9)
        // a camera at about 30 fps (jittered) for 10 s
        var due = -1L
        val kept = ArrayList<Long>()
        var t = 0L
        var i = 0
        while (t < 10_000_000_000L) {
            TakeKind.lapseKeep(due, t, interval)?.let { due = it; kept += t }
            i++
            t = i * 33_333_333L + (if (i % 3 == 0) 4_000_000L else 0L)
        }
        assertEquals(20, kept.size)   // about 20 frames
        // spaced one interval apart, give or take a camera frame, never drifting
        for (k in 1 until kept.size) assertTrue("gap ${kept[k] - kept[k - 1]}", abs(kept[k] - kept[k - 1] - interval) < 40_000_000L)
        assertTrue(abs(kept.last() - 19 * interval) < 40_000_000L)
        // after a pause (a gap of several intervals) it starts again at once, from then
        assertEquals(30_000_000_000L + interval, TakeKind.lapseKeep(due, 30_000_000_000L, interval))
        // the 20 frames at 24 fps: 0.83 s of picture; not a timelapse: every frame
        assertEquals(0L, TakeKind.lapseIntervalNs(24.0, 24))
        assertEquals(0L, TakeKind.lapseIntervalNs(0.0, 24))
        // a timelapse never goes straight from the camera (its frames are picked by the pipeline)
        assertFalse(TakeKind.direct(false, false, Formats.VideoCodec.HEVC10, true, true, false, false, lapse = true))
        assertTrue(TakeKind.direct(false, false, Formats.VideoCodec.HEVC10, true, true, false, false, lapse = false))
        assertTrue(TakeKind.direct(false, true, Formats.VideoCodec.HEVC, false, true, false, false, lapse = false))
    }

    // ---- 5. HDR: the same picture, much faster ----

    /** The fusion before 0.5.2 (exp per channel, the grid interpolated per pixel), kept here to
     *  check the faster one gives the same picture. */
    private fun referenceRow(y: Int, rows: List<IntArray>, p: ExposureFusion.Plan): IntArray {
        fun well(c: Float) = exp(-((c - 0.5f) * (c - 0.5f)) / (2 * 0.2f * 0.2f))
        val fy = ((y + 0.5f) / p.step - 0.5f).coerceIn(0f, (p.sh - 1).toFloat())
        val y0 = fy.toInt()
        val y1 = minOf(y0 + 1, p.sh - 1)
        val ty = fy - y0
        fun up(g: FloatArray, x: Int, c: Int): Float {
            val f = ((x + 0.5f) / p.step - 0.5f).coerceIn(0f, (p.sw - 1).toFloat())
            val x0 = f.toInt()
            val x1 = minOf(x0 + 1, p.sw - 1)
            val tx = f - x0
            val a = g[(y0 * p.sw + x0) * 3 + c] * (1 - tx) + g[(y0 * p.sw + x1) * 3 + c] * tx
            val b = g[(y1 * p.sw + x0) * 3 + c] * (1 - tx) + g[(y1 * p.sw + x1) * 3 + c] * tx
            return a * (1 - ty) + b * ty
        }
        return IntArray(p.w) { x ->
            var den = 0f
            val d = FloatArray(3)
            for (k in rows.indices) {
                val v = rows[k][x]
                val px = floatArrayOf((v shr 16 and 0xFF) / 255f, (v shr 8 and 0xFF) / 255f, (v and 0xFF) / 255f)
                val mu = px.average().toFloat()
                val sd = sqrt(px.map { (it - mu) * (it - mu) }.sum() / 3)
                val fw = well(px[0]) * well(px[1]) * well(px[2]) * (sd + 0.05f) + 1e-6f
                for (c in 0..2) d[c] += fw * (px[c] - up(p.means[k], x, c))
                den += fw
            }
            fun ch(c: Int) = ((up(p.base, x, c) + d[c] / den) * 255f).roundToInt().coerceIn(0, 255)
            (0xFF shl 24) or (ch(0) shl 16) or (ch(1) shl 8) or ch(2)
        }
    }

    @Test
    fun theFasterHdrFusionGivesTheSamePicture() {
        val w = 200
        val h = 90
        fun frame(gain: Float) = IntArray(w * h) { i ->
            val x = i % w
            val y = i / w
            fun c(k: Float) = (255 * minOf(1f, (0.05f + 0.6f * x / w + 0.2f * ((x * 7 + y * 3) % 5) / 5f) * k * gain)).toInt()
            (0xFF shl 24) or (c(1f) shl 16) or (c(0.8f) shl 8) or c(0.6f)
        }
        val frames = listOf(frame(0.4f), frame(1f), frame(2.5f))
        val plan = ExposureFusion.plan(w, h, frames.map { f -> ExposureFusion.PixelAt { x, y -> f[y * w + x] } })
        val row = IntArray(w)
        var worst = 0
        for (y in 0 until h) {
            val rows = frames.map { it.copyOfRange(y * w, (y + 1) * w) }
            ExposureFusion.fuseRow(y, rows, plan, row)
            val ref = referenceRow(y, rows, plan)
            for (x in 0 until w) for (s in intArrayOf(0, 8, 16))
                worst = maxOf(worst, abs((row[x] shr s and 0xFF) - (ref[x] shr s and 0xFF)))
        }
        assertTrue("largest difference $worst", worst <= 1)   // rounding only
        // bands sized to a 32 MB budget: a 16 MP 4-frame HDR in about 8 bands, not 27 of 128 rows
        assertEquals(453, HdrRules.bandRows(4624, 4))
        assertEquals(1024, HdrRules.bandRows(640, 3))
        assertEquals(64, HdrRules.bandRows(100_000, 6))
        assertEquals(6, HdrRules.threads(8))
        assertEquals(1, HdrRules.threads(1))
    }

    // ---- 6. HEIC / AVIF: greyed out where too slow, with the reason ----

    @Test
    fun aStillFormatTooSlowHereIsGreyedOutWithTheReason() {
        // run 3: a 1080x1920 HEIC took 12-14 s during a take (about 6300 ms per MP)
        val slow = StillSpeed.msPerMp(13_000, 1080L * 1920, false)
        assertTrue(slow > Formats.SLOW_MS_PER_MP)
        val opts = Formats.stills(enc + Formats.Encoder(Formats.MIME_AV1, intArrayOf(1), 4096, 2304), 34, false, true,
                mapOf(Formats.Still.HEIC to slow, Formats.Still.AVIF to 150)).associateBy { it.key }
        assertFalse(opts.getValue("heic").available)
        assertTrue(opts.getValue("heic").why, opts.getValue("heic").why.startsWith("too slow on this phone"))
        assertTrue(opts.getValue("avif").available)   // fast enough
        // not measured yet: offered
        assertTrue(Formats.stills(enc, 34, false, true).first { it.key == "heic" }.available)
        // an encode stopped for slowness counts as too slow whatever it measured
        assertTrue(StillSpeed.msPerMp(100, 12_000_000L, true) > Formats.SLOW_MS_PER_MP)
        assertEquals(0, StillSpeed.msPerMp(100, 0, false))
        // a measured format saves JPEG instead, and only in this version of the app
        assertEquals(Formats.Still.HEIC, StillSpeed.usable(Formats.Still.HEIC))
        StillSpeed.store(Formats.Still.HEIC, slow)
        assertEquals(Formats.Still.JPEG, StillSpeed.usable(Formats.Still.HEIC))
        assertEquals(Formats.Still.AVIF, StillSpeed.usable(Formats.Still.AVIF))
        Prefs.put("still_speed_version", -1)
        assertEquals(Formats.Still.HEIC, StillSpeed.usable(Formats.Still.HEIC))
        assertNull(StillSpeed.map()[Formats.Still.HEIC])
    }
}
