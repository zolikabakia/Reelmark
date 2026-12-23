package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 0.5.3: the fix round after review cycle 14 (#329-#353). */
class Release053Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- #329, #330: RAW in the Photo mode ----

    @Test
    fun rawGroupsFitTheRawReaderOrSaveJpeg() {
        // the RAW reader is sized from the lens's RAW picture: 16 MP RAW16 is 32 MB a frame
        assertEquals(8, RawRules.maxRawImages(4000L * 3000))      // 24 MB: 10, capped at 8
        assertEquals(5, RawRules.maxRawImages(5000L * 5000))      // 50 MB: 5
        assertEquals(2, RawRules.maxRawImages(0))                  // not known: the engine's 2
        assertEquals(2, RawRules.maxRawImages(20000L * 20000))    // huge: never below 2
        val J = PhotoRules.Format.JPEG
        val R = PhotoRules.Format.RAW
        val RJ = PhotoRules.Format.RAW_JPEG
        // a bracket of 7 RAW + JPEG with room for 5: JPEG, said why (it crashed at the third frame)
        val e = RawRules.effectiveFormat(RJ, true, PhotoRules.Drive.BRACKET, 7, 5)
        assertEquals(J, e.format)
        assertTrue(e.note!!.contains("at most 5"))
        assertEquals(RJ, RawRules.effectiveFormat(RJ, true, PhotoRules.Drive.BRACKET, 3, 5).format)
        assertEquals(J, RawRules.effectiveFormat(R, true, PhotoRules.Drive.BURST, 10, 8).format)
        assertEquals(R, RawRules.effectiveFormat(R, true, PhotoRules.Drive.BURST, 5, 8).format)
        // an HDR is fused from the JPEGs: no RAW stream, no note
        assertEquals(RawRules.Effective(J, null), RawRules.effectiveFormat(R, true, PhotoRules.Drive.HDR, 4, 8))
        // #330: RAW chosen, a lens without RAW: JPEG with a note, never nothing
        val noRaw = RawRules.effectiveFormat(R, false, PhotoRules.Drive.SINGLE, 1, 2)
        assertEquals(J, noRaw.format)
        assertTrue(noRaw.note!!.contains("no RAW"))
        assertEquals(J, RawRules.effectiveFormat(RJ, false, PhotoRules.Drive.SINGLE, 1, 2).format)
        // a format that isn't RAW is never changed
        assertEquals(RawRules.Effective(PhotoRules.Format.HEIC, null), RawRules.effectiveFormat(PhotoRules.Format.HEIC, false, PhotoRules.Drive.BURST, 30, 2))
    }

    // ---- #338: Settings' Photo format offers only what can be written ----

    @Test
    fun thePhotoFormatListGreysOutWhatCantBeWritten() {
        val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1), 4096, 2304)
        val hevc = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1), 4096, 2304)
        // Android 13, no AV1 encoder, no libjxl, a lens without RAW
        val stills = Formats.stills(listOf(avc, hevc), 33, false, false)
        val opts = RawRules.photoFormatOptions(false, stills).associateBy { it.key }
        assertTrue(opts.getValue("jpeg").available)
        assertTrue(opts.getValue("heic").available)
        assertFalse(opts.getValue("avif").available)
        assertTrue(opts.getValue("avif").why.isNotEmpty())
        assertFalse(opts.getValue("jxl").available)
        assertFalse(opts.getValue("raw").available)
        assertEquals("this lens gives no RAW", opts.getValue("raw_jpeg").why)
        // a RAW lens: RAW offered
        assertTrue(RawRules.photoFormatOptions(true, stills).first { it.key == "raw" }.available)
    }

    // ---- #331, #332: the direct take's surface isn't left behind ----

    @Test
    fun onlyThePipelineOrAPreparedDirectTakeKeepsTheExtraSurface() {
        assertTrue(TakeKind.keepsExtraSurface(isPipeline = true, isOwnDirect = false, directPrepared = false, videoSession = true))
        assertTrue(TakeKind.keepsExtraSurface(isPipeline = false, isOwnDirect = true, directPrepared = true, videoSession = true))
        // the Photo session: nothing (#331: it carried the released encoder surface)
        assertFalse(TakeKind.keepsExtraSurface(isPipeline = false, isOwnDirect = true, directPrepared = true, videoSession = false))
        assertFalse(TakeKind.keepsExtraSurface(isPipeline = true, isOwnDirect = false, directPrepared = false, videoSession = false))
        // a direct surface whose take was released, or another screen's (#332)
        assertFalse(TakeKind.keepsExtraSurface(isPipeline = false, isOwnDirect = true, directPrepared = false, videoSession = true))
        assertFalse(TakeKind.keepsExtraSurface(isPipeline = false, isOwnDirect = false, directPrepared = true, videoSession = true))
    }

    // ---- #333, #334, #335, #346: the rest of the direct route ----

    @Test
    fun directTakesFollowTheirTagAndRate() {
        // #333: a direct take is the camera's landscape frame, vertical by its tag
        assertTrue(TakeKind.playsVertical(1920, 1080, direct = true, rotation = 90))
        assertTrue(TakeKind.playsVertical(1920, 1080, direct = true, rotation = 270))
        assertFalse(TakeKind.playsVertical(1920, 1080, direct = true, rotation = 0))
        assertTrue(TakeKind.playsVertical(1080, 1920, direct = false, rotation = 0))
        assertFalse(TakeKind.playsVertical(1920, 1080, direct = false, rotation = 90))
        // #334: turned to the other landscape side, it is prepared again; not while it records
        assertTrue(TakeKind.directNeedsPrepare(0, 180, recording = false))
        assertTrue(TakeKind.directNeedsPrepare(90, 270, recording = false))
        assertFalse(TakeKind.directNeedsPrepare(90, 90, recording = false))
        assertFalse(TakeKind.directNeedsPrepare(90, 450, recording = false))
        assertFalse(TakeKind.directNeedsPrepare(0, 180, recording = true))
        // #335: no stills while direct, nor while the pipeline gets no frames
        assertEquals("No stills with takes straight from the camera", TakeKind.stillRefusal(direct = true, sessionFeedsPipeline = true))
        assertTrue(TakeKind.stillRefusal(direct = false, sessionFeedsPipeline = false) != null)
        assertNull(TakeKind.stillRefusal(direct = false, sessionFeedsPipeline = true))
        // #346: slow motion's encoder runs at 240, not the 30 it plays at
        assertEquals(240, TakeKind.encoderFps(30, 240.0))
        assertEquals(24, TakeKind.encoderFps(24, 2.0))   // a timelapse: its play rate
        val hevc120 = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1), 4096, 2304) { _, _ -> 120.0 }
        val avc120 = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1), 4096, 2304) { _, _ -> 120.0 }
        val enc = listOf(hevc120, avc120)
        assertNull(Formats.chooseDirect(Formats.VideoCodec.HEVC, enc, 34, 1920, 1080, TakeKind.encoderFps(30, 240.0), false, false))
        assertEquals(Formats.VideoCodec.HEVC, Formats.chooseDirect(Formats.VideoCodec.HEVC, enc, 34, 1920, 1080, TakeKind.encoderFps(30, 120.0), false, false))
    }

    // ---- #336: no lens change during a capture ----

    @Test
    fun aLensTapDuringACaptureChangesNothing() {
        val taps = LensTaps<String>()
        assertEquals(LensTaps.Action.NOTHING, taps.select("front", "back", opening = false, recording = false, capturing = true))
        assertNull(taps.waiting)
        assertEquals(LensTaps.Action.OPEN_NOW, taps.select("front", "back", opening = false, recording = false, capturing = false))
    }

    // ---- #337: the DNG carries the lens shading as gain maps ----

    @Test
    fun theDngCarriesTheLensShadingAsFourGainMaps() {
        // a 2x2 shading map: corners brighter by 2x, red and blue a little more
        val gains = FloatArray(2 * 2 * 4) { i -> 2f + (i % 4) * 0.1f }
        val s = DngWriter.Shading(2, 2, gains)
        // an active area of (8, 16)-(3008, 4016) in the stored picture: the maps cover it from its own
        // (0, 0), 3000 x 4000 (#358: they were given in stored-picture coordinates)
        val ops = DngWriter.opcodeList2(s, intArrayOf(8, 16, 3008, 4016), 4032, 3024, 0)
        val b = ByteBuffer.wrap(ops).order(ByteOrder.BIG_ENDIAN)
        assertEquals(4, b.int)                      // four opcodes
        for (ch in 0 until 4) {
            assertEquals(9, b.int)                  // GainMap
            assertEquals(0x01030000, b.int)
            assertEquals(1, b.int)                  // optional
            assertEquals(76 + 4 * 4, b.int)
            val top = b.int
            val left = b.int
            assertEquals(3000, b.int)
            assertEquals(4000, b.int)
            // RGGB: red at (0,0), green on red rows (0,1), green on blue rows (1,0), blue (1,1)
            assertEquals(intArrayOf(0, 0, 1, 1)[ch], top)
            assertEquals(intArrayOf(0, 1, 0, 1)[ch], left)
            assertEquals(0, b.int); assertEquals(1, b.int); assertEquals(2, b.int); assertEquals(2, b.int)
            assertEquals(2, b.int); assertEquals(2, b.int)
            assertEquals(1.0, b.double, 1e-9); assertEquals(1.0, b.double, 1e-9)
            assertEquals(0.0, b.double, 1e-9); assertEquals(0.0, b.double, 1e-9)
            assertEquals(1, b.int)
            for (p in 0 until 4) assertEquals(gains[p * 4 + ch], b.float, 1e-6f)
        }
        assertFalse(b.hasRemaining())
        // the header holds tag 51009 (OpcodeList2) only with a shading map
        val meta = DngWriter.Meta(width = 64, height = 48, cfa = 0, black = FloatArray(4), white = 1023, shading = s)
        assertTrue(hasTag(DngWriter.header(meta), 51009))
        assertFalse(hasTag(DngWriter.header(DngWriter.Meta(width = 64, height = 48, cfa = 0, black = FloatArray(4), white = 1023)), 51009))
    }

    /** Whether the TIFF's first IFD lists [tag] (little-endian). */
    private fun hasTag(h: ByteArray, tag: Int): Boolean {
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        val ifd = b.getInt(4)
        val n = b.getShort(ifd).toInt()
        return (0 until n).any { (b.getShort(ifd + 2 + it * 12).toInt() and 0xFFFF) == tag }
    }

    // ---- #339, #345: layout ----

    @Test
    fun thePauseButtonStaysClearOfAnOpenPanelAndInsetsSwapWhenMirrored() {
        // 2340x1080 sideways at 420 dpi (2.625 px a dp): the column starts at about colL, the panel
        // column ends 8 dp left of it
        val d = 2.625f
        val colL = 2340f - 120 * d - 92 * d
        val panelR = colL - 8 * d
        val panelL = panelR - 176 * d
        val bs = 40 * d
        val r = ControlRules.pauseRight(colL - 10 * d, bs, panelL, panelR, panelOpen = true, gap = 10 * d)
        assertTrue("pause right $r, panel $panelL..$panelR", r <= panelL || r - bs >= panelR)
        // closed: beside the record button as before
        assertEquals(colL - 10 * d, ControlRules.pauseRight(colL - 10 * d, bs, panelL, panelR, panelOpen = false, gap = 10 * d), 0f)
        // 3840x2160 too
        val d4 = 4f
        val colL4 = 3840f - 212 * d4
        val panelR4 = colL4 - 8 * d4
        val r4 = ControlRules.pauseRight(colL4 - 10 * d4, 40 * d4, panelR4 - 176 * d4, panelR4, true, 10 * d4)
        assertTrue(r4 <= panelR4 - 176 * d4)
        // #345: the navigation bar on the left (inset 120) with the layout mirrored: the rail, laid
        // out at the unmirrored right edge, lands at x >= 120
        val (l, rr) = ControlRules.layoutInsets(120, 0, mirrored = true)
        assertEquals(0, l)
        assertEquals(120, rr)
        val w = 2340f
        val railRight = w - rr
        assertTrue(ControlRules.mirrorX(railRight, w, mirrored = true) >= 120f)
        assertEquals(120 to 0, ControlRules.layoutInsets(120, 0, mirrored = false))
    }

    // ---- #340: HEIC/AVIF figures ----

    @Test
    fun aSlowStillDuringATakeLeavesPhotoHeicAvailable() {
        assertEquals(listOf(2, 3, 4), StillSpeed.push(listOf(1, 2, 3), 4))
        assertEquals(150, StillSpeed.best(listOf(900, 150, 6000)))
        assertEquals(0, StillSpeed.best(emptyList()))
        // 12-14 s a still during a take: greys HEIC out during takes only
        StillSpeed.store(Formats.Still.HEIC, 6300, recording = true)
        assertEquals(Formats.Still.HEIC, StillSpeed.usable(Formats.Still.HEIC, recording = false))
        assertEquals(Formats.Still.JPEG, StillSpeed.usable(Formats.Still.HEIC, recording = true))
        // one slow photo among fast ones doesn't grey it out
        StillSpeed.store(Formats.Still.HEIC, 200)
        StillSpeed.store(Formats.Still.HEIC, 5000)
        assertEquals(Formats.Still.HEIC, StillSpeed.usable(Formats.Still.HEIC))
        // three slow photos do
        repeat(3) { StillSpeed.store(Formats.Still.AVIF, 900) }
        assertEquals(Formats.Still.JPEG, StillSpeed.usable(Formats.Still.AVIF))
        assertFalse(Formats.stills(listOf(Formats.Encoder(Formats.MIME_AV1, intArrayOf(1), 4096, 2304)), 34, false, true,
                StillSpeed.map()).first { it.key == "avif" }.available)
    }

    // ---- #342, #343 ----

    @Test
    fun customSlotsMatchByNumberAndResetKeepsDeletedPresetsDeleted() {
        val now = JSONObject().put(Prefs.FOCUS_DIST, 0.0).put(Prefs.ISO, 200).put(Prefs.ISO_AUTO, true)
        val saved = JSONObject(now.toString())   // 0.0 reads back as 0
        val keys = listOf(Prefs.FOCUS_DIST, Prefs.ISO, Prefs.ISO_AUTO)
        assertTrue(ControlRules.slotMatches(saved, now, keys))
        assertTrue(ControlRules.slotMatches(JSONObject(JSONObject().put(Prefs.FOCUS_DIST, 2.0).toString()), JSONObject().put(Prefs.FOCUS_DIST, 2.0),
                listOf(Prefs.FOCUS_DIST)))
        assertFalse(ControlRules.slotMatches(saved, JSONObject(now.toString()).put(Prefs.ISO, 400), keys))
        // #343
        Prefs.migrate()
        val all = JSONObject(Prefs.str(Prefs.PRESETS))
        assertTrue(all.has("Sports 60p"))
        all.remove("Sports 60p")
        Prefs.put(Prefs.PRESETS, all.toString())
        Prefs.reset()
        Prefs.migrate()
        assertFalse(JSONObject(Prefs.str(Prefs.PRESETS)).has("Sports 60p"))
        assertTrue(Prefs.resetKeeps(Prefs.SHIPPED_PRESETS))
        assertTrue(Prefs.resetKeeps("still_ms_mp_heic_photo"))
        assertFalse(Prefs.resetKeeps(Prefs.ISO))
    }
}
