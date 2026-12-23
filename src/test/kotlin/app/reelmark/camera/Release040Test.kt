package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.4.0: what the first real-phone run (test phone, 2026-12-23) found, and the person's requests. */
class Release040Test {
    @Test
    fun uprightGivesAVerticalClipOfTheWholeFrame() {   // the run's highest finding, and the crop
        // held upright (or lying flat with the screen upright): a vertical clip
        assertTrue(ClipShape.vertical(ClipShape.Mode.AUTO, 0, screenLandscape = false))
        assertTrue(ClipShape.vertical(ClipShape.Mode.AUTO, 180, screenLandscape = true))
        assertTrue(ClipShape.vertical(ClipShape.Mode.AUTO, -1, screenLandscape = false))   // flat: the screen
        // held sideways: landscape
        assertFalse(ClipShape.vertical(ClipShape.Mode.AUTO, 90, screenLandscape = false))
        assertFalse(ClipShape.vertical(ClipShape.Mode.AUTO, -1, screenLandscape = true))
        // the settings that keep one shape
        assertFalse(ClipShape.vertical(ClipShape.Mode.LANDSCAPE, 0, false))
        assertTrue(ClipShape.vertical(ClipShape.Mode.VERTICAL, 90, true))
        assertEquals(ClipShape.Mode.AUTO, ClipShape.Mode.of("anything else"))

        // the test phone: a 1920x1080 stream, 1080p wanted, held upright: the whole frame, 1080x1920
        assertEquals(1080 to 1920, ClipShape.size(1920, 1920, 1080, upright = true, vertical = true))
        // held sideways: the whole frame, 1920x1080
        assertEquals(1920 to 1080, ClipShape.size(1920, 1920, 1080, upright = false, vertical = false))
        // 4K the same way
        assertEquals(2160 to 3840, ClipShape.size(3840, 3840, 2160, upright = true, vertical = true))
        // landscape wanted while upright (the setting): the 16:9 part of the upright frame,
        // 1080x608, recorded at that size, never blown up to 1920x1080 as 0.3.0 did
        val (w, h) = ClipShape.size(1920, 1920, 1080, upright = true, vertical = false)
        assertTrue(w <= 1080 && h <= 608)
        assertEquals(1080 to 606, w to h)
        // a 4:3 stream (this emulator's 1280x960) upright, 720p wanted: 720x1280, the whole height
        assertEquals(720 to 1280, ClipShape.size(1280, 1280, 960, upright = true, vertical = true))
        // nothing is ever larger than the picture it is cut from
        for (want in intArrayOf(1280, 1920, 3840)) for (up in listOf(true, false)) for (v in listOf(true, false)) {
            val (cw, ch) = ClipShape.size(want, 1920, 1080, up, v)
            val pw = if (up) 1080 else 1920
            val ph = if (up) 1920 else 1080
            assertTrue("$want $up $v: ${cw}x$ch", cw <= pw && ch <= ph)
        }
    }

    @Test
    fun tenBitWithoutTenBitSurfacesFallsBackToHevc() {   // A2: the test phone recorded H.264 instead
        val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304) { _, _ -> 60.0 }
        val hevc = Formats.Encoder(Formats.MIME_HEVC,
                intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304) { _, _ -> 60.0 }

        // no 10-bit GL surfaces (tenBitAvailable false): HEVC 8-bit, not H.264
        assertEquals(Formats.VideoCodec.HEVC, Formats.recorded(Formats.VideoCodec.HEVC10, listOf(avc, hevc), 35, 1920, 1080, 30, false, false, false))
        assertEquals(Formats.VideoCodec.HEVC, Formats.recorded(Formats.VideoCodec.HDR_HLG, listOf(avc, hevc), 35, 1920, 1080, 30, true, true, false))
        // no HEVC encoder at all: H.264
        assertEquals(Formats.VideoCodec.H264, Formats.recorded(Formats.VideoCodec.HEVC10, listOf(avc), 35, 1920, 1080, 30, false, false, false))
        // the recorder's own list on an 8-bit pipeline says the same
        assertEquals(listOf(Formats.VideoCodec.HEVC10, Formats.VideoCodec.HEVC, Formats.VideoCodec.H264), Formats.fallbacks(Formats.VideoCodec.HEVC10, false))
    }

    @Test
    fun anOldVerticalSettingBecomesTheClipShape() {   // 0.4.0's migration
        val fp = FakePrefs()
        Prefs.useForTests(fp)
        fp.edit().putBoolean(Prefs.VERTICAL, true).apply()
        Prefs.migrate()
        assertEquals("vertical", Prefs.str(Prefs.CLIP_SHAPE))
        val fp2 = FakePrefs()
        Prefs.useForTests(fp2)
        fp2.edit().putBoolean(Prefs.VERTICAL, false).apply()
        Prefs.migrate()
        assertEquals("auto", Prefs.str(Prefs.CLIP_SHAPE))
        // a fresh install: following the phone
        Prefs.useForTests(FakePrefs())
        assertEquals("auto", Prefs.str(Prefs.CLIP_SHAPE))
    }

    @Test
    fun theFrameRateDoesntJumpBackWhileTheCameraReopens() {   // B6
        val seen = listOf(24, 25, 30, 60)
        // reopening for 60 fps: the camera is closed for a moment, the lens is the same
        assertEquals(seen, ControlPanel.fpsWhileReopening(seen, sameLens = true, open = false, now = listOf(24, 25, 30)))
        // open again: its own list
        assertEquals(listOf(24, 30), ControlPanel.fpsWhileReopening(seen, sameLens = true, open = true, now = listOf(24, 30)))
        // another lens: not the old lens's list
        assertEquals(listOf(24, 30), ControlPanel.fpsWhileReopening(seen, sameLens = false, open = false, now = listOf(24, 30)))
    }

    @Test
    fun theLandscapeRecordButtonFitsItsTwoSlots() {   // B7
        assertEquals(2, CineActivity.landscapeRecordSlots())
        val dp = 2.625f   // a 1080x2340 phone at 420 dpi, sideways: about 395 dp of rail
        val rail = 395 * dp
        val slot = rail / 10
        val rb = CineActivity.landscapeRecordSize(rail, dp)
        assertTrue("$rb > ${2 * slot}", rb <= 2 * slot)
        // on a tall screen it keeps its full size
        assertEquals(70 * 4f, CineActivity.landscapeRecordSize(2000 * 4f, 4f), 0.01f)
    }

    @Test
    fun theOrientationLockKeepsTheOrientationChosen() {   // B8
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, SettingsScreen.lockedOrientation(0))
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, SettingsScreen.lockedOrientation(1))
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT, SettingsScreen.lockedOrientation(2))
        assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE, SettingsScreen.lockedOrientation(3))
    }

    @Test
    fun backClosesPanelsThenLeavesMediaAndSettingsThenTheApp() {   // B9
        assertEquals(CineActivity.BackStep.CLOSE_SLATE, CineActivity.backStep(true, false, false, true))
        assertEquals(CineActivity.BackStep.CLOSE_SETTINGS_PAGE, CineActivity.backStep(false, true, true, false))
        assertEquals(CineActivity.BackStep.TO_CAMERA, CineActivity.backStep(false, false, true, true))
        assertEquals(CineActivity.BackStep.CLOSE_PANEL, CineActivity.backStep(false, false, false, true))
        assertEquals(CineActivity.BackStep.LEAVE, CineActivity.backStep(false, false, false, false))
    }

    @Test
    fun tapAndLongPressDoWhatTheSettingsSay() {   // B11
        val t = TouchRules
        assertEquals(TouchRules.Act.FOCUS, t.tap(true, TouchRules.Tap.FOCUS_EXPOSURE, locked = false))
        assertEquals(TouchRules.Act.FOCUS, t.tap(true, TouchRules.Tap.FOCUS, locked = false))
        assertEquals(TouchRules.Act.NOTHING, t.tap(true, TouchRules.Tap.OFF, locked = false))
        assertEquals(TouchRules.Act.NOTHING, t.tap(false, TouchRules.Tap.FOCUS, locked = false))   // touch on the picture off
        assertEquals(TouchRules.Act.UNLOCK, t.tap(true, TouchRules.Tap.FOCUS, locked = true))       // a tap releases the lock
        assertEquals(TouchRules.Act.LOCK, t.hold(true, TouchRules.Hold.LOCK, locked = false))
        assertEquals(TouchRules.Act.UNLOCK, t.hold(true, TouchRules.Hold.LOCK, locked = true))
        assertEquals(TouchRules.Act.NOTHING, t.hold(true, TouchRules.Hold.OFF, locked = false))
        assertEquals(TouchRules.Act.NOTHING, t.hold(false, TouchRules.Hold.LOCK, locked = false))
        // the defaults: focus and exposure on a tap, AE/AF lock on a long press
        assertEquals(TouchRules.Tap.FOCUS_EXPOSURE, TouchRules.Tap.of(null))
        assertEquals(TouchRules.Hold.LOCK, TouchRules.Hold.of(null))
    }

    @Test
    fun theLevelReadsRollAndTiltAsTheScreenIsTurned() {   // B12
        // upright and level: gravity straight down the screen
        assertEquals(0f, Level.roll(0f, 9.8f, 0), 0.01f)
        assertTrue(Level.isLevel(Level.roll(0.1f, 9.8f, 0)))
        // turned 10 degrees clockwise
        val g = 9.8f
        val a = Math.toRadians(10.0)
        assertEquals(10f, Level.roll((g * Math.sin(a)).toFloat(), (g * Math.cos(a)).toFloat(), 0), 0.01f)
        // the screen in landscape, phone level: gravity along the phone's x axis
        assertEquals(0f, Level.roll(9.8f, 0f, 1), 0.01f)
        assertEquals(0f, Level.roll(-9.8f, 0f, 3), 0.01f)
        // tilt: upright 0, lying flat about 90 (and then the roll means nothing)
        assertEquals(0f, Level.tilt(0f, 9.8f, 0f), 0.01f)
        assertTrue(Level.flat(Level.tilt(0f, 0.2f, 9.8f)))
        assertEquals(Level.Style.HORIZON, Level.Style.of(null))
    }

    @Test
    fun resolutionsAreNamedAndStillsQueue() {   // A3, A4
        assertEquals("4K", ControlPanel.resolutionName(3840, 2160))
        assertEquals("1080p", ControlPanel.resolutionName(1920, 1080))
        assertEquals("720p", ControlPanel.resolutionName(1280, 720))
        // stills: three may wait to be encoded, a fourth is refused (a HEIC takes 5 s on the test phone)
        assertTrue(Stills.queueAccepts(0))
        assertTrue(Stills.queueAccepts(2))
        assertFalse(Stills.queueAccepts(3))
    }

    @Test
    fun theLookOfTheScreenIsChosen() {   // B13
        // dark text on light accents, white on dark ones
        assertEquals(0xFF1B1408.toInt(), Look.inkOn(0xFFFFB43A.toInt()))   // amber
        assertEquals(0xFFFFFFFF.toInt(), Look.inkOn(0xFF5B8CFF.toInt()))   // blue
        // the overlay's opacity
        assertEquals(0xB2, (Look.scrim(70) ushr 24) and 0xFF)
        assertEquals(0xFF, (Look.scrim(100) ushr 24) and 0xFF)
        assertEquals(0x33, (Look.scrim(5) ushr 24) and 0xFF)   // never fully clear
        // the readouts shown
        assertEquals(7, CineActivity.readoutsShown("all").size)
        assertEquals(setOf(CineActivity.C_SHUTTER, CineActivity.C_ISO, CineActivity.C_WB), CineActivity.readoutsShown("exposure"))
        assertEquals(3, CineActivity.readoutsShown("minimal").size)
    }

    @Test
    fun atLeastTwelveLooksAllOfThemSound() {   // D
        val looks = app.reelmark.camera.colour.Looks.ALL
        assertTrue("${looks.size} looks", looks.size >= 12)
        assertEquals(looks.size, looks.map { it.id }.toSet().size)
        val o = DoubleArray(3)
        for (l in looks) {
            // every look keeps black below white, stays in range, and keeps grey grey unless tinted
            app.reelmark.camera.colour.Looks.apply(l, 0.0, 0.0, 0.0, o)
            val black = o.average()
            app.reelmark.camera.colour.Looks.apply(l, 1.0, 1.0, 1.0, o)
            val white = o.average()
            assertTrue("${l.id}: $black < $white", black < white)
            for (v in o) assertTrue("${l.id}: $v", v in -1e-9..1.0 + 1e-9)
        }
        // the four looks of 0.3.x are exactly as they were: no warmth, tint or lift
        for (id in listOf("rm709", "rmsoft", "rmrich", "rmmono")) {
            val l = app.reelmark.camera.colour.Looks.find(id)!!
            assertTrue(l.warmth == 0.0 && l.shadows == null && l.highlights == null && l.lift == 0.0)
        }
        // a faded look lifts its blacks
        app.reelmark.camera.colour.Looks.apply(app.reelmark.camera.colour.Looks.find("rmfade")!!, 0.0, 0.0, 0.0, o)
        assertTrue(o[0] >= 0.08 - 1e-9)
    }

    @Test
    fun pictureStylesAndShippedPresets() {   // D
        val keys = PictureStyle.ALL.map { it.key }
        for (k in listOf("standard", "neutral", "vivid", "portrait", "landscape", "mono", "flat", "rmlog", "hlg"))
            assertTrue(k, k in keys)
        // every style's look exists
        for (s in PictureStyle.ALL)
            assertTrue(s.lut, app.reelmark.camera.colour.Looks.find(s.lut.removePrefix("b:")) != null)
        assertEquals("hlg", PictureStyle.settings(PictureStyle.of("hlg")!!)[Prefs.CODEC])
        // shipped presets: added once to a fresh install's presets; a deleted one stays deleted
        // until restored; the person's own are never touched
        val fp = FakePrefs()
        Prefs.useForTests(fp)
        fp.edit().putString(Prefs.PRESETS, "{\"Mine\":{\"fps\":25}}").apply()
        Prefs.migrate()
        val all = org.json.JSONObject(Prefs.str(Prefs.PRESETS))
        assertTrue(all.has("Mine"))
        for (n in ShippedPresets.ALL.keys) assertTrue(n, all.has(n))
        all.remove("Sports 60p")
        fp.edit().putString(Prefs.PRESETS, all.toString()).apply()
        Prefs.migrate()   // a later start: not added again
        assertFalse(org.json.JSONObject(Prefs.str(Prefs.PRESETS)).has("Sports 60p"))
        val back = org.json.JSONObject(Prefs.str(Prefs.PRESETS))
        assertEquals(1, ShippedPresets.addMissing(back))
        assertTrue(back.has("Sports 60p") && back.has("Mine"))
        // a shipped preset loads like any: only its own settings change
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.ISO, 800)
        Presets.apply(ShippedPresets.json("Cinema 24p log"))
        assertEquals(24, Prefs.integer(Prefs.FPS))
        assertEquals("log", Prefs.str(Prefs.COLOUR_MODE))
        assertTrue(Prefs.bool(Prefs.PROXY))
        assertEquals(800, Prefs.integer(Prefs.ISO))
    }

    @Test
    fun looksComeAPageAtATime() {   // D: 18 looks would make one row unreadable
        val ids = (1..18).map { "b:$it" }
        assertEquals(listOf("b:1", "b:2", "b:3", "b:4", ControlPanel.LUT_NEXT), ControlPanel.lutPageIds(ids, 0))
        assertEquals(listOf(ControlPanel.LUT_PREV, "b:5", "b:6", "b:7", "b:8", ControlPanel.LUT_NEXT), ControlPanel.lutPageIds(ids, 1))
        assertEquals(listOf(ControlPanel.LUT_PREV, "b:17", "b:18"), ControlPanel.lutPageIds(ids, 4))
        assertEquals(listOf("b:1", "b:2"), ControlPanel.lutPageIds(listOf("b:1", "b:2"), 0))   // one page: no arrows
    }
}
