package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** #154-#157: which formats a phone can produce (and why not), and what a lens offers. */
class FormatsCapsTest {
    private val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304)
    private val hevc = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1), 4096, 2304)
    private val hevc10 = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304)
    private val av1 = Formats.Encoder(Formats.MIME_AV1, intArrayOf(1), 1920, 1080)

    private fun video(enc: List<Formats.Encoder>, sdk: Int = 35, w: Int = 1920, h: Int = 1080, hlg: Boolean = false,
                      fps: Int = 30, hlgSurface: Boolean = true, tenBitSurfaces: Boolean = true) =
            Formats.videoCodecs(enc, sdk, w, h, fps, hlg, hlgSurface, tenBitSurfaces).associateBy { it.key }

    @Test
    fun onlyTheEncodersThePhoneHasAreOffered() {
        val v = video(listOf(avc, hevc))
        assertTrue(v.getValue("h264").available)
        assertTrue(v.getValue("hevc").available)
        assertFalse(v.getValue("hevc10").available)
        assertTrue(v.getValue("hevc10").why.contains("10-bit"))
        assertFalse(v.getValue("av1").available)
        assertTrue(v.getValue("av1").why.contains("no AV1 encoder"))
    }

    @Test
    fun tenBitNeedsMain10AndHdrNeedsTheLensAndAndroid13() {
        assertTrue(video(listOf(avc, hevc10)).getValue("hevc10").available)
        assertFalse(video(listOf(avc, hevc10)).getValue("hlg").available)               // lens has no HLG
        assertTrue(video(listOf(avc, hevc10), hlg = true).getValue("hlg").available)
        assertTrue(video(listOf(avc, hevc10), sdk = 32, hlg = true).getValue("hlg").why.contains("Android 13"))
    }

    @Test
    fun av1NeedsTheSizeAndAndroid13() {
        assertTrue(video(listOf(av1)).getValue("av1").available)
        assertTrue(video(listOf(av1), w = 3840, h = 2160).getValue("av1").why.contains("3840x2160"))
        assertFalse(video(listOf(av1), sdk = 32).getValue("av1").available)
        // a portrait clip needs an encoder whose own ranges take it (Android widens them for one
        // that can swap width and height): never checked the other way round (#188)
        assertFalse(video(listOf(av1), w = 1080, h = 1920).getValue("av1").available)
        val av1Swaps = Formats.Encoder(Formats.MIME_AV1, intArrayOf(1), 1920, 1920)
        assertTrue(video(listOf(av1Swaps), w = 1080, h = 1920).getValue("av1").available)
    }

    @Test
    fun aVerticalClipIsCheckedInItsOwnOrientation() {   // #188
        // takes 3840x2160 at up to 60 fps, and 2160x3840 not at all
        val rates = { w: Int, h: Int -> if (w == 3840 && h == 2160) 60.0 else if (w <= 3840 && h <= 2160) 120.0 else 0.0 }
        val avc4k = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 3840, 2160, rates)
        val hevc4k = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1), 3840, 2160, rates)
        val enc = listOf(avc4k, hevc4k)
        val upright = video(enc, w = 2160, h = 3840)
        assertFalse(upright.getValue("hevc").available)
        assertFalse(upright.getValue("h264").available)   // H.264 is checked too
        assertNull(Formats.choose(Formats.VideoCodec.HEVC, enc, 35, 2160, 3840, 30, false, true))   // nothing takes it: refused
        assertEquals(Formats.VideoCodec.HEVC, Formats.choose(Formats.VideoCodec.HEVC, enc, 35, 3840, 2160, 30, false, true))
        assertTrue(Formats.why(Formats.VideoCodec.H264, enc, 35, 2160, 3840, 30, false, true, true).contains("2160x3840"))
    }

    @Test
    fun tenBitCodecsNeedTenBitSurfaces() {   // #187
        val v = video(listOf(avc, hevc10), hlg = true, tenBitSurfaces = false)
        assertFalse(v.getValue("hevc10").available)
        assertFalse(v.getValue("hlg").available)
        assertTrue(v.getValue("hevc10").why.contains("10-bit surfaces"))
        assertTrue(v.getValue("hevc").available)
        // no 10-bit surfaces: HEVC 8-bit where the HEVC encoder takes Main (0.4.0, A2), not H.264
        assertEquals(Formats.VideoCodec.HEVC, Formats.choose(Formats.VideoCodec.HEVC10, listOf(avc, hevc10), 35, 1920, 1080, 30, false, true, false))
        assertEquals(Formats.VideoCodec.HEVC, Formats.choose(Formats.VideoCodec.HDR_HLG, listOf(avc, hevc10), 35, 1920, 1080, 30, true, true, false))
        // with them: offered
        assertEquals(Formats.VideoCodec.HEVC10, Formats.choose(Formats.VideoCodec.HEVC10, listOf(avc, hevc10), 35, 1920, 1080, 30, false, true, true))
    }

    @Test
    fun rawIsTheLensOwn() {   // #195
        val lens = LensCaps(capabilities = intArrayOf(0, 3), rawSizes = listOf(intArrayOf(4000, 3000)))
        val logical = LensCaps(capabilities = intArrayOf(0))
        assertTrue(LensCaps.combine(lens, logical).raw)
        assertFalse(LensCaps.combine(logical, LensCaps(capabilities = intArrayOf(0, 3), rawSizes = listOf(intArrayOf(4000, 3000)))).raw)
    }

    @Test
    fun movAndPcmAreShownButExplained() {
        val c = Formats.containers().associateBy { it.key }
        assertTrue(c.getValue("mp4").available)
        assertFalse(c.getValue("mov").available)
        assertTrue(c.getValue("mov").why.isNotEmpty())
        assertFalse(Formats.audioFormats().first { it.key == "pcm" }.available)
    }

    @Test
    fun stillsFollowTheEncodersTheLensAndTheLibrary() {
        fun s(enc: List<Formats.Encoder>, sdk: Int = 35, raw: Boolean = false, jxl: Boolean = true) =
                Formats.stills(enc, sdk, raw, jxl).associateBy { it.key }
        val plain = s(listOf(avc))
        assertTrue(plain.getValue("jpeg").available && plain.getValue("png").available && plain.getValue("webp").available)
        assertFalse(plain.getValue("heic").available)
        assertFalse(plain.getValue("avif").available)
        assertFalse(plain.getValue("dng").available)
        assertTrue(s(listOf(hevc)).getValue("heic").available)
        assertTrue(s(listOf(av1)).getValue("avif").available)
        assertTrue(s(listOf(av1), sdk = 33).getValue("avif").why.contains("Android 14"))
        assertTrue(s(listOf(avc), raw = true).getValue("dng").available)
        assertFalse(s(listOf(avc), jxl = false).getValue("jxl").available)
    }

    @Test
    fun bitrateChoices() {
        assertEquals(12_345, Formats.bitrate("auto", 12_345))
        assertEquals(50_000_000, Formats.bitrate("50", 1))
    }

    // ---- lens capabilities ----

    private val caps = LensCaps(
            hardwareLevel = 1,
            capabilities = intArrayOf(0, 1, 3, 9),
            highSpeed = listOf(intArrayOf(1920, 1080, 30, 120), intArrayOf(1920, 1080, 120, 120), intArrayOf(1280, 720, 240, 240)),
            noiseModes = intArrayOf(0, 1, 2),
            videoStabModes = intArrayOf(0, 1, 2),
            tonemapModes = intArrayOf(0, 1, 2),
            maxCurvePoints = 64,
            dynamicRange = longArrayOf(1, 2),
            rawSizes = listOf(intArrayOf(4000, 3000)),
            flash = true,
            zoomRange = floatArrayOf(0.6f, 10f),
    )

    @Test
    fun capabilitiesDecideWhatIsOffered() {
        assertTrue(caps.raw)
        assertFalse(LensCaps(capabilities = intArrayOf(3)).raw)   // RAW listed but no RAW size
        assertTrue(caps.curve)
        assertFalse(LensCaps(tonemapModes = intArrayOf(0), maxCurvePoints = 16).curve)
        assertTrue(caps.hlg10)
        assertEquals(listOf(120, 240), caps.highSpeedFps())   // 30-120 isn't a fixed rate
    }

    @Test
    fun modeChoicesComeFromTheLens() {
        val nr = caps.choices(LensCaps.Kind.NOISE)
        assertEquals(listOf("", "0", "1", "2"), nr.map { it.first })
        assertEquals("High quality", nr.last().second)
        assertTrue(caps.choices(LensCaps.Kind.EDGE).isEmpty())   // not listed: no row choices
        // tone-curve quality offers only fast / high quality (curves are the colour pipeline's)
        assertEquals(listOf("", "1", "2"), caps.choices(LensCaps.Kind.TONEMAP).map { it.first })
        assertEquals("Preview stabilisation", LensCaps.modeName(LensCaps.Kind.VIDEO_STAB, 2))
    }

    // ---- review cycle 5 ----

    /** An HEVC Main10 encoder that does 4K at 30 fps only (1080p up to 120). */
    private val hevc10Slow4k = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304) { w, h ->
        if (w.toLong() * h > 1920L * 1080) 30.0 else 120.0
    }

    @Test
    fun theEncoderCheckKnowsTheFrameRate() {   // #169
        val k30 = video(listOf(avc, hevc10Slow4k), w = 3840, h = 2160, fps = 30)
        assertTrue(k30.getValue("hevc10").available)
        val k60 = video(listOf(avc, hevc10Slow4k), w = 3840, h = 2160, fps = 60)
        assertFalse(k60.getValue("hevc10").available)
        assertEquals("the encoder doesn't take 3840x2160 at 60 fps", k60.getValue("hevc10").why)
        assertTrue(video(listOf(avc, hevc10Slow4k), fps = 60).getValue("hevc10").available)   // 1080p60 is fine
        // and the recorder falls back to H.264 for what isn't offered, not a failing prepare
        assertEquals(Formats.VideoCodec.H264, Formats.choose(Formats.VideoCodec.HEVC10, listOf(avc, hevc10Slow4k), 35, 3840, 2160, 60, false, true))
        assertEquals(Formats.VideoCodec.HEVC10, Formats.choose(Formats.VideoCodec.HEVC10, listOf(avc, hevc10Slow4k), 35, 3840, 2160, 30, false, true))
        assertEquals(Formats.VideoCodec.H264, Formats.choose(Formats.VideoCodec.AV1, listOf(avc), 35, 1920, 1080, 30, false, true))
    }

    @Test
    fun hlgNeedsAGpuThatCanTagIt() {   // #164
        assertTrue(video(listOf(avc, hevc10), hlg = true).getValue("hlg").available)
        val v = video(listOf(avc, hevc10), hlg = true, hlgSurface = false).getValue("hlg")
        assertFalse(v.available)
        assertTrue(v.why.contains("HLG"))
        assertEquals(Formats.VideoCodec.HEVC, Formats.choose(Formats.VideoCodec.HDR_HLG, listOf(avc, hevc10), 35, 1920, 1080, 30, true, false))   // (A2)
    }

    @Test
    fun aBitDepthChangeNeedsANewPipeline() {   // #161: codec choice, preset and Reset use this one rule
        assertFalse(Formats.needsNewPipeline("h264", false))
        assertFalse(Formats.needsNewPipeline("hevc", false))
        assertTrue(Formats.needsNewPipeline("hevc10", false))
        assertTrue(Formats.needsNewPipeline("hlg", false))
        assertTrue(Formats.needsNewPipeline("hevc", true))    // Reset from 10-bit
        assertFalse(Formats.needsNewPipeline("hlg", true))
    }

    @Test
    fun timeLeftUsesTheChosenBitrateAndTheProxy() {   // #170
        val free = 100L * 1000 * 1000 * 1000   // 100 GB
        assertEquals(free * 8 / 200_192_000L, Formats.secondsLeft(free, 200_000_000, 192_000, false))
        // the proxy counted twice: pieces, then the file written out after the stop (#241)
        assertEquals(free * 8 / (200_192_000L + 2 * 25_000_000L), Formats.secondsLeft(free, 200_000_000, 192_000, true))
        // a 200 Mbit/s take on a 17 Mbit/s profile: about 12x less time than the profile says
        assertTrue(Formats.secondsLeft(free, 17_000_000, 0, false) / Formats.secondsLeft(free, 200_000_000, 0, false) >= 11)
        assertEquals(1_000_000, Formats.proxyBitrate(2_000_000))
    }

    @Test
    fun everyOfferedFrameRateSurvivesTheClampAndTheFallback() {   // #162
        // a lens that lists 120 and 240 among its ranges (#196: the old test's ranges had none,
        // so it couldn't fail)
        val ranges = arrayOf(intArrayOf(15, 30), intArrayOf(30, 30), intArrayOf(60, 60), intArrayOf(120, 120), intArrayOf(240, 240))
        val offered = LensCatalog.offeredFps(ranges) { true }
        assertEquals(listOf(24, 25, 30, 60), offered)
        assertFalse(120 in offered || 240 in offered)   // high speed isn't offered (no pipeline in it yet)
        val lensOwn = LensCatalog.fpsChoices(ranges, LensCatalog.FPS_CANDIDATES)
        for (f in offered) {
            assertEquals(f, LensCatalog.closestFps(offered, f))   // the ruler's clamp keeps it
            assertEquals(f, LensCatalog.closestFps(lensOwn, f))   // and so does the cold-start clamp
        }
        // a stored 120 comes back as the lens's highest normal rate, not 30
        assertEquals(60, LensCatalog.closestFps(offered, 120))
        // a rate that can't carry the pipeline falls back to the next one the lens has
        assertEquals(30, LensCatalog.fallbackFps(offered, 60))
        assertEquals(25, LensCatalog.fallbackFps(offered, 30))
        assertEquals(24, LensCatalog.fallbackFps(offered, 24))   // nothing lower: no change
        assertEquals(listOf(30), LensCatalog.offeredFps(ranges) { false })   // never empty
    }

    @Test
    fun aMultiLensPhoneAsksOnlyForWhatTheLogicalCameraTakes() {   // #168
        val tele = LensCaps(tonemapModes = intArrayOf(0, 1, 2), maxCurvePoints = 64, dynamicRange = longArrayOf(1, 2),
                noiseModes = intArrayOf(0, 1, 2), oisModes = intArrayOf(0, 1), isoRange = intArrayOf(50, 3200),
                focalLengths = floatArrayOf(9f), rawSizes = listOf(intArrayOf(4000, 3000)), capabilities = intArrayOf(0, 3))
        val logical = LensCaps(tonemapModes = intArrayOf(1, 2), maxCurvePoints = 0, dynamicRange = longArrayOf(1),
                noiseModes = intArrayOf(0, 1), oisModes = intArrayOf(0), isoRange = intArrayOf(100, 1600), flash = true,
                aeLock = true, capabilities = intArrayOf(0, 3), fpsRanges = listOf(intArrayOf(30, 30)))
        val c = LensCaps.combine(tele, logical)
        assertFalse(c.curve)          // the lens takes a curve, the camera requests go to doesn't
        assertFalse(c.hlg10)
        assertEquals(listOf(0, 1), c.noiseModes.toList())
        assertEquals(listOf(0), c.oisModes.toList())
        assertTrue(c.flash && c.aeLock)
        assertEquals(listOf(50, 3200), c.isoRange?.toList())   // optics stay the lens's own
        assertEquals(9f, c.focalLengths[0])
        assertTrue(c.raw)
        // and the reverse: the logical camera lists curve and HLG, the lens doesn't
        val r = LensCaps.combine(logical, tele)
        assertFalse(r.curve)
        assertFalse(r.hlg10)
        // both list them: offered
        assertTrue(LensCaps.combine(tele, tele).curve && LensCaps.combine(tele, tele).hlg10)
    }

    @Test
    fun theLicenceTextsShippedInTheApkAreThere() {   // #172: what copyLicences copies exists
        val names = Licences.ALL.map { it.name }
        for (n in listOf("libjxl", "Highway", "Brotli", "skcms", "Kotlin standard library", "Reelmark and Open Camera"))
            assertTrue(n, n in names)
        for (e in Licences.ALL) {
            val f = java.io.File(e.source)
            assertTrue(e.source, f.isFile && f.length() > 500)
        }
        assertTrue(java.io.File("third_party/libjxl/PATENTS").readText().contains("patent"))
        // what the build really packages (#196): copyLicences' output (the APK's assets/licences/)
        // holds exactly the texts the page lists, each a copy of its source
        val packaged = java.io.File("build/generated/licence-assets/licences")
        assertEquals(Licences.ALL.map { it.asset }.toSortedSet(), packaged.list().orEmpty().toSortedSet())
        for (e in Licences.ALL)
            assertEquals(e.asset, java.io.File(e.source).readText(), java.io.File(packaged, e.asset).readText())
        assertTrue(java.io.File(Licences.ALL.first { it.name == "Kotlin standard library" }.source).readText().contains("Apache License"))
        // shown as paragraphs that wrap to the screen: no 80-column breaks inside a sentence
        val p = Licences.paragraphs(java.io.File("third_party/libjxl/LICENSE").readText())
        assertTrue(p.contains("Redistribution and use in source and binary forms, with or without modification, are permitted"))
        assertTrue(p.contains("\n1. Redistributions of source code must retain the above copyright notice, this list of conditions"))
        assertFalse(Licences.paragraphs(java.io.File("third_party/libjxl/third_party/skcms/LICENSE").readText()).contains("//"))
    }

    @Test
    fun cameraInfoDescribesTheLens() {
        val d = caps.describe().toMap()
        assertEquals("Full", d["Hardware level"])
        assertTrue(d.getValue("Capabilities").contains("RAW"))
        assertTrue(d.getValue("High speed (slow motion)").contains("1280x720 @ 240"))
        assertEquals("HLG 10-bit", d["10-bit / HDR output"])
        assertTrue(d.getValue("Zoom").contains("0.6x to 10.0x"))
        assertEquals("none", LensCaps.EMPTY.describe().toMap()["RAW"])
    }
}
