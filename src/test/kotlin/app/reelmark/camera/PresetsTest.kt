package app.reelmark.camera

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** #46: a preset holds every setting, defaults included; #29: reset keeps presets. */
class PresetsTest {
    private fun lens(fps: IntArray, isoMin: Int, isoMax: Int, expMax: Long) = LensCatalog.Lens().apply {
        fpsRanges = arrayOf(fps)
        this.isoMin = isoMin
        this.isoMax = isoMax
        expMin = 100_000L
        this.expMax = expMax
    }

    @Test
    fun defaultsAreSavedAndRestored() {
        Prefs.useForTests(FakePrefs())
        val day = Presets.snapshot()          // fresh: codec is the default hevc
        Prefs.put(Prefs.CODEC, "h264")
        Prefs.put(Prefs.FPS, 30)
        Prefs.put(Prefs.SHUTTER_AUTO, false)
        Prefs.put(Prefs.EXPOSURE_NS, 1_000_000L)
        Presets.apply(day)
        assertEquals("hevc", Prefs.str(Prefs.CODEC))
        assertEquals(24, Prefs.integer(Prefs.FPS))
        assertTrue(Prefs.bool(Prefs.SHUTTER_AUTO))
        assertEquals(1_000_000_000L / 48, Prefs.lng(Prefs.EXPOSURE_NS))
    }

    @Test
    fun valuesKeepTheirTypes() {
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.EXPOSURE_NS, 5_000_000L)   // fits in an int: must still come back as a long
        val p = JSONObject(Presets.snapshot().toString())   // as saved and read back
        Prefs.put(Prefs.EXPOSURE_NS, 1L)
        Presets.apply(p)
        assertEquals(5_000_000L, Prefs.lng(Prefs.EXPOSURE_NS))
    }

    @Test
    fun resetKeepsPresetsAndOnboarding() {
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.PRESETS, "{\"Day\":{}}")
        Prefs.put(Prefs.ONBOARDED, true)
        Prefs.put(Prefs.CODEC, "h264")
        Prefs.reset()
        assertEquals("{\"Day\":{}}", Prefs.str(Prefs.PRESETS))
        assertTrue(Prefs.bool(Prefs.ONBOARDED))
        assertEquals("hevc", Prefs.str(Prefs.CODEC))
        // clip notes surviving a reset: ClipNotesTest.notesMoveOutOfTheSettingsAndSurviveAReset
    }

    /** #238: Reset keeps the slate: reel, scene, take, interior/day and the names. */
    @Test
    fun resetKeepsTheSlate() {
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.S_REEL, 3)
        Prefs.put(Prefs.S_SCENE, 12)
        Prefs.put(Prefs.S_TAKE, 7)
        Prefs.put(Prefs.S_INTERIOR, false)
        Prefs.put(Prefs.S_DAY, false)
        Prefs.put(Prefs.S_PROJECT, "X")
        Prefs.put(Prefs.S_DIRECTOR, "D")
        Prefs.put(Prefs.S_CAMERA, "B")
        Prefs.put(Prefs.S_OPERATOR, "O")
        Prefs.put(Prefs.CODEC, "h264")
        Prefs.reset()
        assertEquals(3, Prefs.integer(Prefs.S_REEL))
        assertEquals(12, Prefs.integer(Prefs.S_SCENE))
        assertEquals(7, Prefs.integer(Prefs.S_TAKE))
        assertEquals(false, Prefs.bool(Prefs.S_INTERIOR))
        assertEquals(false, Prefs.bool(Prefs.S_DAY))
        assertEquals("X", Prefs.str(Prefs.S_PROJECT))
        assertEquals("D", Prefs.str(Prefs.S_DIRECTOR))
        assertEquals("B", Prefs.str(Prefs.S_CAMERA))
        assertEquals("O", Prefs.str(Prefs.S_OPERATOR))
        // the settings themselves still go back to their defaults
        assertEquals("hevc", Prefs.str(Prefs.CODEC))
    }

    /** #122: Reset keeps what Android said about permissions (onboarding's 'blocked' flags). */
    @Test
    fun resetKeepsPermissionBlockedFlags() {
        val fp = FakePrefs()
        Prefs.useForTests(fp)
        fp.edit().putBoolean("blocked_android.permission.CAMERA", true).apply()
        Prefs.reset()
        assertTrue(fp.getBoolean("blocked_android.permission.CAMERA", false))
    }

    /** #80 (and #39): a preset saved on a 60 fps lens, loaded while a 15-30 fps lens is in use,
     *  is brought within the lens: 30 fps, and ISO / shutter in range. */
    @Test
    fun presetIsClampedToTheLens() {
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.FPS, 60)
        Prefs.put(Prefs.ISO, 3200)
        Prefs.put(Prefs.EXPOSURE_NS, 1_000_000_000L / 25)
        val p = Presets.snapshot()
        Prefs.put(Prefs.FPS, 24)
        Presets.apply(p)
        assertTrue("frame rate changed", LensLimits.clampToLens(lens(intArrayOf(15, 30), 100, 1600, 200_000_000L)))
        assertEquals(30, Prefs.integer(Prefs.FPS))
        assertEquals(1600, Prefs.integer(Prefs.ISO))
        assertEquals("no longer than one frame at 30 fps", 1_000_000_000L / 30, Prefs.lng(Prefs.EXPOSURE_NS))
    }

    /** #126: a lens whose exposure ranges include 60 fps but that has no 60 fps video profile:
     *  the stored rate follows the ruler's list (here 24, 25, 30), not the lens's ranges alone. */
    @Test
    fun frameRateFollowsTheRulersList() {
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.FPS, 60)
        assertTrue(LensLimits.clampToLens(lens(intArrayOf(15, 60), 50, 800, 100_000_000L), listOf(24, 25, 30)))
        assertEquals(30, Prefs.integer(Prefs.FPS))
    }

    /** #56: after a switch from ISO 1600 to a lens that tops out at 800, the STORED ISO is 800. */
    @Test
    fun storedIsoIsClampedOnALensSwitch() {
        Prefs.useForTests(FakePrefs())
        Prefs.put(Prefs.ISO, 1600)
        assertFalse("24 fps is fine here", LensLimits.clampToLens(lens(intArrayOf(15, 30), 50, 800, 100_000_000L)))
        assertEquals(800, Prefs.integer(Prefs.ISO))
    }
}
