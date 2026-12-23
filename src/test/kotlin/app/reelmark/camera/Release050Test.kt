package app.reelmark.camera

import app.reelmark.camera.rec.FramePipeline
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** 0.5.0: the Photo mode (#273) and what 0.4.0 left open. */
class Release050Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- the picture size and shape ----

    @Test
    fun picturesAreTheLargestOfTheirShapeElseCropped() {
        val sizes = listOf(intArrayOf(4080, 3072), intArrayOf(4080, 2296), intArrayOf(3072, 3072), intArrayOf(1920, 1080))
        // a size of the shape asked for: the largest of them, never a crop
        assertArrayEquals(intArrayOf(4080, 3072), PhotoRules.pictureSize(sizes, PhotoRules.Aspect.A4_3))
        assertArrayEquals(intArrayOf(4080, 2296), PhotoRules.pictureSize(sizes, PhotoRules.Aspect.A16_9))
        assertArrayEquals(intArrayOf(3072, 3072), PhotoRules.pictureSize(sizes, PhotoRules.Aspect.A1_1))
        // no 3:2 or 2.39:1 picture: the one that keeps the most pixels once cropped
        assertArrayEquals(intArrayOf(4080, 3072), PhotoRules.pictureSize(sizes, PhotoRules.Aspect.A3_2))
        assertArrayEquals(intArrayOf(4080, 2296), PhotoRules.pictureSize(sizes, PhotoRules.Aspect.A239))
        assertNull(PhotoRules.pictureSize(emptyList(), PhotoRules.Aspect.A4_3))
        // the crops: centred, the picture's own way round, even sides, never larger
        assertArrayEquals(intArrayOf(0, 176, 4080, 2720), PhotoRules.crop(4080, 3072, PhotoRules.Aspect.A3_2))
        assertArrayEquals(intArrayOf(176, 0, 2720, 4080), PhotoRules.crop(3072, 4080, PhotoRules.Aspect.A3_2))
        val c = PhotoRules.crop(4080, 2296, PhotoRules.Aspect.A239)
        assertEquals(4080, c[2])
        assertEquals(1706, c[3])
        assertTrue(PhotoRules.needsCrop(4080, 3072, PhotoRules.Aspect.A16_9))
        assertFalse(PhotoRules.needsCrop(4080, 3072, PhotoRules.Aspect.A4_3))
        assertFalse(PhotoRules.needsCrop(4080, 2296, PhotoRules.Aspect.A16_9))   // 2295 would be exact: within the rounding
    }

    // ---- bracketing and HDR ----

    @Test
    fun bracketsTakeExactlyTheFramesAskedFor() {
        // odd counts: as many darker as lighter
        assertArrayEquals(intArrayOf(1, 1), PhotoRules.bracketSplit(3))
        assertArrayEquals(intArrayOf(2, 2), PhotoRules.bracketSplit(5))
        assertArrayEquals(intArrayOf(3, 3), PhotoRules.bracketSplit(7))
        // even counts (HDR 4 and 6): one darker frame more, not a frame more than asked (the
        // engine took n/2 on each side, 5 frames for 4)
        assertArrayEquals(intArrayOf(2, 1), PhotoRules.bracketSplit(4))
        assertArrayEquals(intArrayOf(3, 2), PhotoRules.bracketSplit(6))
        for (n in 3..7) assertEquals(n, PhotoRules.bracketEvs(n, 1.0).size)
        assertArrayEquals(doubleArrayOf(-2.0, -1.0, 0.0, 1.0), PhotoRules.bracketEvs(4, 1.0), 1e-9)
        assertArrayEquals(doubleArrayOf(-1.4, -0.7, 0.0, 0.7, 1.4), PhotoRules.bracketEvs(5, 0.7), 1e-9)
        // the engine spreads 'stops' over the darker half: 2 frames 1 EV apart -> 2 stops
        assertEquals(2.0, PhotoRules.engineStops(5, 1.0), 1e-9)
        assertEquals(2.0, PhotoRules.engineStops(4, 1.0), 1e-9)
        assertEquals(1_000_000L, PhotoRules.exposureFor(500_000, 1.0, 100_000, 10_000_000))
        assertEquals(10_000_000L, PhotoRules.exposureFor(8_000_000, 2.0, 100_000, 10_000_000))   // within the lens
    }

    @Test
    fun exposureFusionTakesEachPartFromTheFrameExposedBestThere() {
        // large enough for the weight grid (16 px) and its blur (two cells each way)
        val w = 256
        val h = 128
        fun frame(v: (Int, Int) -> Int) = IntArray(w * h) { i -> val g = v(i % w, i / w).coerceIn(0, 255); (0xFF shl 24) or (g shl 16) or (g shl 8) or g }
        // a little texture, so detail counts as it does in a real picture
        fun tex(x: Int, y: Int) = ((x * 7 + y * 3) % 5) * 3
        // the left half is well exposed in A (dark elsewhere), the right half in B (bright elsewhere)
        val a = frame { x, y -> if (x < w / 2) 110 + tex(x, y) else 8 }
        val b = frame { x, y -> if (x < w / 2) 250 else 110 + tex(x, y) }
        val out = ExposureFusion.fuse(listOf(a, b), w, h) ?: error("no result")
        fun grey(x: Int, y: Int) = out[y * w + x] and 0xFF
        // well inside each half the fused picture is the well exposed frame, not the average
        // (an equal blend would give about 180 on the left and 60 on the right)
        assertTrue("left ${grey(16, 64)}", abs(grey(16, 64) - (110 + tex(16, 64))) < 12)
        assertTrue("right ${grey(240, 64)}", abs(grey(240, 64) - (110 + tex(240, 64))) < 12)
        // three frames: the well exposed middle one wins over a dark and a blown one
        val dark = frame { _, _ -> 10 }
        val mid = frame { x, y -> 100 + tex(x, y) }
        val blown = frame { _, _ -> 250 }
        val f3 = ExposureFusion.fuse(listOf(dark, mid, blown), w, h) ?: error("no result")
        val g = f3[64 * w + 128] and 0xFF
        assertTrue("fused $g", abs(g - (100 + tex(128, 64))) < 8 && abs(g - 120) > 10)
        // frames of different sizes are refused
        assertNull(ExposureFusion.fuse(listOf(a, IntArray(10)), w, h))
    }

    @Test
    fun exposureFusionLeavesNoHaloAroundAHighContrastObject() {
        // a plain wall with a black-and-white checkerboard in the middle, bracketed -1, 0, +1 EV:
        // the single-band blend made the wall next to the board brighter than the rest (the
        // emulator's test scene, 2026-12-23)
        val n = 256
        fun scene(x: Int, y: Int): Float {
            val inBoard = x in 96 until 160 && y in 96 until 160
            return if (!inBoard) 0.35f else if (((x / 8) + (y / 8)) % 2 == 0) 0.08f else 0.9f
        }
        fun exposure(e: Float) = IntArray(n * n) { i ->
            val g = (minOf(1f, scene(i % n, i / n) * e) * 255).toInt()
            (0xFF shl 24) or (g shl 16) or (g shl 8) or g
        }
        val out = ExposureFusion.fuse(listOf(exposure(0.5f), exposure(1f), exposure(2f)), n, n) ?: error("no result")
        fun grey(x: Int, y: Int) = out[y * n + x] and 0xFF
        val near = grey(128, 86)   // 10 px above the board
        val far = grey(128, 12)
        assertTrue("wall near the board $near, far from it $far", abs(near - far) <= 6)
    }

    // ---- the DNG ----

    private fun u16(b: ByteArray, o: Int) = (b[o].toInt() and 0xFF) or ((b[o + 1].toInt() and 0xFF) shl 8)
    private fun u32(b: ByteArray, o: Int) = ByteBuffer.wrap(b, o, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL

    /** The IFD as tag -> (type, count, value or offset). */
    private fun ifd(b: ByteArray): Map<Int, Triple<Int, Long, Long>> {
        val off = u32(b, 4).toInt()
        val n = u16(b, off)
        val m = LinkedHashMap<Int, Triple<Int, Long, Long>>()
        for (i in 0 until n) {
            val e = off + 2 + i * 12
            m[u16(b, e)] = Triple(u16(b, e + 2), u32(b, e + 4), u32(b, e + 8))
        }
        return m
    }

    @Test
    fun theDngCarriesTheCamerasLevelsMatricesAndOrientation() {
        val meta = DngWriter.Meta(width = 8, height = 4, cfa = 3, black = floatArrayOf(64f, 64.5f, 63.5f, 64f), white = 1023,
                colorMatrix1 = doubleArrayOf(0.9, -0.3, -0.1, -0.4, 1.2, 0.2, -0.1, 0.2, 0.6),
                asShotNeutral = doubleArrayOf(0.5, 1.0, 0.6), orientation = 6, crop = intArrayOf(0, 1, 8, 2),
                exposureNs = 10_000_000, iso = 400)
        val head = DngWriter.header(meta)
        assertEquals('I'.code.toByte(), head[0])
        assertEquals(42, u16(head, 2))
        val tags = ifd(head)
        // ascending, as TIFF needs
        assertEquals(tags.keys.sorted(), tags.keys.toList())
        // the pixels start right after the header, one strip of width x height x 2 bytes
        assertEquals(head.size.toLong(), tags.getValue(273).third)
        assertEquals(8L * 4 * 2, tags.getValue(279).third)
        assertEquals(32803L, tags.getValue(262).third and 0xFFFF)   // colour filter array
        // BGGR as DNG writes it: blue green / green red
        assertEquals(0x00010102L, tags.getValue(33422).third)
        assertEquals(6L, tags.getValue(274).third and 0xFFFF)
        assertEquals(1023L, tags.getValue(50717).third)
        // the black levels, as rationals in hundredths
        val bl = tags.getValue(50714)
        assertEquals(4L, bl.second)
        val blo = bl.third.toInt()
        assertEquals(6450L, u32(head, blo + 8))
        assertEquals(100L, u32(head, blo + 12))
        // the camera's matrix, not sRGB's
        val cm = tags.getValue(50721).third.toInt()
        assertEquals(9000L, u32(head, cm))
        assertEquals(10000L, u32(head, cm + 4))
        assertEquals((-3000L) and 0xFFFFFFFFL, u32(head, cm + 8))
        // the shape's crop, the neutral point and the exposure
        assertTrue(50719 in tags && 50720 in tags && 50728 in tags && 33434 in tags && 34855 in tags)
        // a camera that gives no matrix still gets one (DNG readers need ColorMatrix1)
        val plain = ifd(DngWriter.header(DngWriter.Meta(width = 4, height = 2, cfa = 0, black = FloatArray(4), white = 4095)))
        assertTrue(50721 in plain && 50706 in plain && 50708 in plain)
        assertFalse(50719 in plain)
        // the rows follow the header unchanged
        val out = java.io.ByteArrayOutputStream()
        DngWriter.write(out, meta) { y, dst -> dst.fill(y.toByte()) }
        val all = out.toByteArray()
        assertEquals(head.size + 64, all.size)
        assertEquals(3.toByte(), all[all.size - 1])
    }

    @Test
    fun dngOrientationFollowsTheTurnAndTheMirror() {
        assertEquals(1, DngWriter.orientationFor(0, false))
        assertEquals(6, DngWriter.orientationFor(90, false))
        assertEquals(3, DngWriter.orientationFor(180, false))
        assertEquals(8, DngWriter.orientationFor(270, false))
        assertEquals(2, DngWriter.orientationFor(0, true))
        assertEquals(7, DngWriter.orientationFor(90, true))
        assertEquals(6, DngWriter.orientationFor(-270, false))
        assertArrayEquals(byteArrayOf(0, 1, 1, 2), DngWriter.cfaPattern(0))
        assertArrayEquals(byteArrayOf(1, 0, 2, 1), DngWriter.cfaPattern(1))
    }

    // ---- Photo and Video ----

    @Test
    fun photoAndVideoKeepTheirOwnSettings() {
        assertEquals(ModeSettings.Mode.VIDEO, ModeSettings.current())
        Prefs.edit().putBoolean(Prefs.ISO_AUTO, false).putInt(Prefs.ISO, 800).putLong(Prefs.EXPOSURE_NS, 20_000_000L)
                .putBoolean(Prefs.T_PEAK, true).apply()
        assertTrue(ModeSettings.switchTo(ModeSettings.Mode.PHOTO))
        assertEquals("photo", Prefs.str(Prefs.CAPTURE_MODE))
        // the first visit starts from the defaults, not Video's manual values
        assertTrue(Prefs.bool(Prefs.ISO_AUTO))
        assertEquals(400, Prefs.integer(Prefs.ISO))
        assertFalse(Prefs.bool(Prefs.T_PEAK))
        Prefs.edit().putBoolean(Prefs.ISO_AUTO, false).putInt(Prefs.ISO, 100).putLong(Prefs.EXPOSURE_NS, 2_000_000_000L).apply()
        assertTrue(ModeSettings.switchTo(ModeSettings.Mode.VIDEO))
        assertEquals(800, Prefs.integer(Prefs.ISO))
        assertFalse(Prefs.bool(Prefs.ISO_AUTO))
        assertEquals(20_000_000L, Prefs.lng(Prefs.EXPOSURE_NS))
        assertTrue(Prefs.bool(Prefs.T_PEAK))
        assertTrue(ModeSettings.switchTo(ModeSettings.Mode.PHOTO))
        assertEquals(100, Prefs.integer(Prefs.ISO))
        assertEquals(2_000_000_000L, Prefs.lng(Prefs.EXPOSURE_NS))   // a 2 s photo shutter survives the trip
        assertFalse(ModeSettings.switchTo(ModeSettings.Mode.PHOTO))   // already there
        // the settings only one mode has stay as they are
        Prefs.put(Prefs.FPS, 60)
        ModeSettings.switchTo(ModeSettings.Mode.VIDEO)
        assertEquals(60, Prefs.integer(Prefs.FPS))
    }

    @Test
    fun aFocusDistanceOfZeroSurvivesTheModeSwitch() {
        // infinity (0 dioptres) went through JSON as the integer 0 and came back as an int: the
        // next read as a float crashed the app at the camera's start (emulator, 2026-12-23)
        Prefs.edit().putBoolean(Prefs.FOCUS_AUTO, false).putFloat(Prefs.FOCUS_DIST, 0f).putInt(Prefs.EV, 0).apply()
        ModeSettings.switchTo(ModeSettings.Mode.PHOTO)
        ModeSettings.switchTo(ModeSettings.Mode.VIDEO)
        assertEquals(0f, Prefs.flt(Prefs.FOCUS_DIST), 0f)   // throws ClassCastException without the fix
        assertEquals(0, Prefs.integer(Prefs.EV))
        assertFalse(Prefs.bool(Prefs.FOCUS_AUTO))
        // a value an earlier build stored with the wrong type is repaired
        Prefs.edit().putInt(Prefs.FOCUS_DIST, 2).putInt(Prefs.EXPOSURE_NS, 5).apply()
        ModeSettings.repairTypes()
        assertEquals(2f, Prefs.flt(Prefs.FOCUS_DIST), 0f)
        assertEquals(5L, Prefs.lng(Prefs.EXPOSURE_NS))
    }

    @Test
    fun theTabBarHasPhotoAndVideo() {
        assertEquals(CineActivity.TAB_CAMERA, CineActivity.barTab(0))
        assertEquals(CineActivity.TAB_CAMERA, CineActivity.barTab(1))
        assertEquals(CineActivity.TAB_MEDIA, CineActivity.barTab(2))
        assertEquals(CineActivity.TAB_SETTINGS, CineActivity.barTab(3))
        assertEquals(ModeSettings.Mode.PHOTO, CineActivity.barMode(0))
        assertEquals(ModeSettings.Mode.VIDEO, CineActivity.barMode(1))
        assertNull(CineActivity.barMode(2))
        assertEquals(0, CineActivity.tabBar(CineActivity.TAB_CAMERA, true))
        assertEquals(1, CineActivity.tabBar(CineActivity.TAB_CAMERA, false))
        assertEquals(2, CineActivity.tabBar(CineActivity.TAB_MEDIA, true))
        assertEquals(3, CineActivity.tabBar(CineActivity.TAB_SETTINGS, false))
    }

    @Test
    fun eachModeHasItsOwnTools() {
        val photo = CineActivity.toolOrderFor(photo = true, landscape = false).toList()
        val video = CineActivity.toolOrderFor(photo = false, landscape = false).toList()
        for (t in listOf(CineActivity.T_DRIVE, CineActivity.T_FORMAT, CineActivity.T_TIMER, CineActivity.T_EV, CineActivity.T_FOCUS))
            assertTrue("photo has $t", t in photo)
        for (t in listOf(CineActivity.T_SLATE, CineActivity.T_LUT, CineActivity.T_STILL)) {
            assertFalse("photo hasn't $t", t in photo)
            assertTrue("video has $t", t in video)
        }
        assertFalse(CineActivity.T_DRIVE in video)
        // sideways, the shutter takes the same two middle slots as the record button (B7)
        val pl = CineActivity.toolOrderFor(photo = true, landscape = true)
        val vl = CineActivity.toolOrderFor(photo = false, landscape = true)
        assertEquals(vl.size, pl.size)
        assertEquals(vl.indices.filter { vl[it] == -1 }, pl.indices.filter { pl[it] == -1 })
    }

    @Test
    fun photoPresetsShipWithTheirModeAndComeOnceOnUpgrade() {
        for (n in listOf("Night photo", "Landscape RAW", "Portrait")) {
            assertEquals(n, ModeSettings.Mode.PHOTO, Presets.modeOf(ShippedPresets.json(n)))
        }
        assertEquals(ModeSettings.Mode.VIDEO, Presets.modeOf(ShippedPresets.json("Cinema 24p log")))
        assertNull(Presets.modeOf(JSONObject().put(Prefs.FPS, 24)))   // saved before 0.5.0
        // an upgrade from 0.4.0 (video set added) adds the photo presets only: a video preset the
        // person deleted stays deleted
        val all = JSONObject()
        val added = ShippedPresets.addMissing(all, after = 1)
        assertEquals(ShippedPresets.ALL.count { it.value[Prefs.CAPTURE_MODE] == "photo" }, added)
        assertFalse(all.has("Cinema 24p log"))
        assertTrue(all.has("Landscape RAW"))
        // Restore brings back everything
        assertEquals(ShippedPresets.ALL.size - added, ShippedPresets.addMissing(all))
        // loading a preset puts back its values, but not the mode (ModeSettings switches it)
        Presets.apply(ShippedPresets.json("Landscape RAW"))
        assertEquals("raw_jpeg", Prefs.str(Prefs.PHOTO_FORMAT))
        assertEquals("3:2", Prefs.str(Prefs.PHOTO_ASPECT))
        assertEquals("video", Prefs.str(Prefs.CAPTURE_MODE))
        // the migration on a 0.4.0 install adds the photo set once
        val p = FakePrefs()
        Prefs.useForTests(p)
        Prefs.edit().putInt(Prefs.SHIPPED_PRESETS, 1).putString(Prefs.PRESETS, JSONObject().put("mine", JSONObject()).toString()).apply()
        Prefs.migrate()
        val after = JSONObject(Prefs.str(Prefs.PRESETS))
        assertTrue(after.has("Night photo") && after.has("mine") && !after.has("Vlog 30p"))
        assertEquals(ShippedPresets.LATEST, Prefs.integer(Prefs.SHIPPED_PRESETS))
    }

    @Test
    fun tenBitAndHlgGoStraightFromTheCameraWhereTheGpuCant() {   // #261
        val hevc10 = app.reelmark.camera.rec.Formats.VideoCodec.HEVC10
        val hlg = app.reelmark.camera.rec.Formats.VideoCodec.HDR_HLG
        val h264 = app.reelmark.camera.rec.Formats.VideoCodec.H264
        // the test phone: no 10-bit EGL config, the HLG tag listed
        assertTrue(TakeKind.direct(false, false, hevc10, noLook = true, allowed = true, gpuTenBit = false, gpuHlg = true))
        assertTrue(TakeKind.direct(false, false, hlg, noLook = true, allowed = true, gpuTenBit = false, gpuHlg = true))
        // a GPU that records them keeps the pipeline (proxy, stills, looks)
        assertFalse(TakeKind.direct(false, false, hevc10, true, true, gpuTenBit = true, gpuHlg = true))
        assertFalse(TakeKind.direct(false, false, hlg, true, true, gpuTenBit = true, gpuHlg = true))
        assertTrue(TakeKind.direct(false, false, hlg, true, true, gpuTenBit = true, gpuHlg = false))
        // a look needs the pipeline; the setting can turn the direct path off; 8-bit codecs never
        assertFalse(TakeKind.direct(false, false, hevc10, noLook = false, allowed = true, gpuTenBit = false, gpuHlg = false))
        assertFalse(TakeKind.direct(false, false, hevc10, true, allowed = false, gpuTenBit = false, gpuHlg = false))
        assertFalse(TakeKind.direct(false, false, h264, true, true, false, false))
        // slow motion always (a high-speed session has room for the encoder only), never in Photo
        assertTrue(TakeKind.direct(false, highSpeed = true, codec = h264, noLook = false, allowed = false, gpuTenBit = true, gpuHlg = true))
        assertFalse(TakeKind.direct(true, true, hevc10, true, true, false, false))
        assertTrue(TakeKind.direct(false, false, h264, true, true, true, true, forTest = true))
    }

    @Test
    fun slowMotionAndTimelapseRates() {   // #162, timelapse video
        // 240 fps played at 30: 8x slower, no sound
        val (cap, play) = TakeKind.rates(240, highSpeed = true, playFps = 30, lapseS = 0.0)
        assertEquals(240.0, cap, 0.0)
        assertEquals(30, play)
        assertEquals(8.0, TakeKind.speed(cap, play), 1e-9)
        assertFalse(TakeKind.withSound(cap, play))
        // at its own rate, for an editor: sound kept
        assertEquals(120.0 to 120, TakeKind.rates(120, true, 0, 0.0))
        assertTrue(TakeKind.withSound(120.0, 120))
        // a frame every 0.5 s played at 24: 12x faster (6 s of take, 0.5 s of clip on the emulator)
        val (lc, lp) = TakeKind.rates(24, false, 30, 0.5)
        assertEquals(2.0, lc, 1e-9)
        assertEquals(24, lp)
        assertEquals(1.0 / 12, TakeKind.speed(lc, lp), 1e-9)
        assertFalse(TakeKind.withSound(lc, lp))
        // normal takes
        assertEquals(24.0 to 24, TakeKind.rates(24, false, 30, 0.0))
        assertEquals(listOf(120, 240), TakeKind.highSpeedRates(listOf(240, 60, 120, 120), 60))
    }

    @Test
    fun exposureModesFollowWhatIsSetByHand() {   // A / P / M / C1 / C2
        assertEquals(ControlRules.CamMode.A, ControlRules.mode(true, true, true, true, 0))
        // a manual ISO or shutter is manual exposure
        assertEquals(ControlRules.CamMode.M, ControlRules.mode(isoAuto = false, shutterAuto = true, wbAuto = true, focusAuto = true, ev = 0))
        assertEquals(ControlRules.CamMode.M, ControlRules.mode(true, false, true, true, 0))
        // auto exposure with focus, white balance or compensation set: program
        assertEquals(ControlRules.CamMode.P, ControlRules.mode(true, true, true, focusAuto = false, ev = 0))
        assertEquals(ControlRules.CamMode.P, ControlRules.mode(true, true, wbAuto = false, focusAuto = true, ev = 0))
        assertEquals(ControlRules.CamMode.P, ControlRules.mode(true, true, true, true, ev = 2))
        // a custom slot in use shows as itself
        assertEquals(ControlRules.CamMode.C2, ControlRules.mode(false, false, true, true, 0, ControlRules.CamMode.C2))
        assertEquals(ControlRules.CamMode.C1, ControlRules.CamMode.of("c1"))
    }

    @Test
    fun volumeKeysBackTwiceAndTheClipsSizeLine() {
        assertEquals(ControlRules.Volume.SHUTTER, ControlRules.volumeFromOld(true))
        assertEquals(ControlRules.Volume.SYSTEM, ControlRules.volumeFromOld(false))
        // the old 'Volume keys start and stop recording' setting carries over
        Prefs.put(Prefs.VOLUME_RECORD, true)
        Prefs.migrate()
        assertEquals("shutter", Prefs.str(Prefs.VOLUME_ACTION))
        // ISO steps from wherever the camera is
        val stops = intArrayOf(100, 200, 400, 800)
        assertEquals(800, ControlRules.step(stops, 400, 1))
        assertEquals(200, ControlRules.step(stops, 330, -1))
        assertEquals(800, ControlRules.step(stops, 800, 1))   // stays inside
        // back twice within two seconds
        assertFalse(ControlRules.backLeaves(0, 5000))
        assertTrue(ControlRules.backLeaves(4000, 5500))
        assertFalse(ControlRules.backLeaves(1000, 3500))
        // 100 Mbit/s with 192 kbit/s sound: 751 MB a minute, 45 GB an hour
        assertEquals("100 Mb/s · 751 MB/min · 45 GB/h", ControlRules.sizeLine(100_000_000, 192_000))
        assertEquals("2.5 Mb/s · 19 MB/min · 1.1 GB/h", ControlRules.sizeLine(2_500_000, 0))
        // the bitrate from the picture: 4K30 HEVC about 22 Mbit/s, never below 2 or above 200
        assertEquals(22_394_880, ControlRules.bppBitrate(3840, 2160, 30, app.reelmark.camera.rec.Formats.VideoCodec.HEVC))
        assertEquals(2_000_000, ControlRules.bppBitrate(320, 240, 15, app.reelmark.camera.rec.Formats.VideoCodec.AV1))
        assertEquals(200_000_000, ControlRules.bppBitrate(7680, 4320, 120, app.reelmark.camera.rec.Formats.VideoCodec.H264))
    }

    @Test
    fun theNewTapAndLongPressActions() {
        val t = TouchRules.Tap.EXPOSURE
        assertEquals(TouchRules.Act.EV_UP, TouchRules.tap(true, t, locked = false, upperHalf = true))
        assertEquals(TouchRules.Act.EV_DOWN, TouchRules.tap(true, t, false, upperHalf = false))
        assertEquals(TouchRules.Act.SHUTTER, TouchRules.tap(true, TouchRules.Tap.SHUTTER, false))
        assertEquals(TouchRules.Act.HIDE_UI, TouchRules.tap(true, TouchRules.Tap.HIDE_UI, false))
        assertEquals(TouchRules.Act.UNLOCK, TouchRules.tap(true, TouchRules.Tap.SHUTTER, locked = true))   // a lock is released first
        assertEquals(TouchRules.Act.NOTHING, TouchRules.tap(false, TouchRules.Tap.SHUTTER, false))
        assertEquals(TouchRules.Act.RESET, TouchRules.hold(true, TouchRules.Hold.RESET, false))
        assertEquals(TouchRules.Act.FOCUS, TouchRules.hold(true, TouchRules.Hold.FOCUS, false))
        assertEquals(TouchRules.Act.SHUTTER, TouchRules.hold(true, TouchRules.Hold.SHUTTER, false))
        assertEquals(TouchRules.Act.HIDE_UI, TouchRules.hold(true, TouchRules.Hold.HIDE_UI, false))
        // half a stop: 2 steps of 1/3 EV (rounded), 1 step of 1/2
        assertEquals(2, TouchRules.halfStopSteps(1f / 3))
        assertEquals(1, TouchRules.halfStopSteps(0.5f))
        assertEquals(250, TouchRules.HOLD_MS.first())
        assertEquals(1500, TouchRules.HOLD_MS.last())
    }

    @Test
    fun timerIntervalAndLongExposureRules() {
        assertEquals("3", PhotoRules.countdownText(2001))
        assertEquals("1", PhotoRules.countdownText(1000))
        assertEquals("1", PhotoRules.countdownText(0))
        assertTrue(PhotoRules.intervalGoesOn(9, 10))
        assertFalse(PhotoRules.intervalGoesOn(10, 10))
        assertTrue(PhotoRules.intervalGoesOn(1000, 0))   // until stopped
        assertEquals(5, PhotoRules.next(PhotoRules.TIMERS, 2))
        assertEquals(0, PhotoRules.next(PhotoRules.TIMERS, 10))
        // the long exposure kinds are the pipeline's stack kinds, in order
        assertEquals(FramePipeline.STACK_LIGHT, PhotoRules.LongKind.LIGHT.ordinal)
        assertEquals(FramePipeline.STACK_WATER, PhotoRules.LongKind.WATER.ordinal)
        assertEquals(FramePipeline.STACK_BULB, PhotoRules.LongKind.BULB.ordinal)
        assertEquals("Take HDR of 5 exposures, JPEG, after 2 s", PhotoRules.describe(PhotoRules.Drive.HDR, PhotoRules.Format.JPEG, 2, 5))
        // the formats: RAW ones come from the RAW stream, the rest are processed
        assertTrue(PhotoRules.Format.RAW.raw && !PhotoRules.Format.RAW.processed)
        assertTrue(PhotoRules.Format.RAW_JPEG.raw && PhotoRules.Format.RAW_JPEG.processed)
        assertFalse(PhotoRules.Format.HEIC.raw)
    }
}
