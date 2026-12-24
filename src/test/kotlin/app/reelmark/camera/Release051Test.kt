package app.reelmark.camera

import app.reelmark.camera.rec.ClipRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** 0.5.1: the person's feedback from using 0.4.0 on the test phone, and real-phone run 2. */
class Release051Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    @Test
    fun aLockNeverSurvivesARestart() {   // run 2: one long press kept every later take dark
        Prefs.edit().putBoolean(Prefs.AEAF_LOCKED, true).putBoolean(Prefs.AEAF_BEFORE_FOCUS, true)
                .putBoolean(Prefs.FOCUS_AUTO, false).putBoolean(Prefs.AE_LOCK, true).putBoolean(Prefs.TORCH, true).apply()
        val cleared = StartRules.clearLocks()
        assertEquals(listOf("AE/AF lock", "AE lock", "torch"), cleared)
        assertTrue(Prefs.bool(Prefs.FOCUS_AUTO))      // autofocus as it was before the lock
        assertFalse(Prefs.bool(Prefs.AE_LOCK))
        assertFalse(Prefs.bool(Prefs.TORCH))
        assertFalse(Prefs.bool(Prefs.AEAF_LOCKED))
        // a manual focus set by hand before the lock stays manual
        Prefs.edit().putBoolean(Prefs.AEAF_LOCKED, true).putBoolean(Prefs.AEAF_BEFORE_FOCUS, false).putBoolean(Prefs.FOCUS_AUTO, false).apply()
        StartRules.clearLocks()
        assertFalse(Prefs.bool(Prefs.FOCUS_AUTO))
        assertTrue(StartRules.clearLocks().isEmpty())   // nothing left the second time
        // a manual exposure stays, but is said
        assertNull(StartRules.manualNote(true, true, 400, "1/50"))
        assertNotNull(StartRules.manualNote(false, false, 800, "1/1000"))
        assertTrue(StartRules.manualNote(true, false, 800, "1/1000")!!.contains("1/1000"))
    }

    @Test
    fun sidewaysClipsShowTheWholePicture() {   // run 2's '25% of the stream' read as a crop
        // a 1080p clip of a 4K stream held sideways: the whole picture, scaled to half
        assertEquals(1f to 1f, ClipShape.fieldOfView(1920, 1080, 3840, 2160, upright = false))
        assertEquals("the whole picture of the 3840x2160 stream, scaled to 50%", ClipShape.describe(1920, 1080, 3840, 2160, false))
        assertEquals("the whole picture of the 1920x1080 stream", ClipShape.describe(1920, 1080, 1920, 1080, false))
        // the size rule gives that whole picture for every stream held sideways
        for ((sw, sh) in listOf(3840 to 2160, 1920 to 1080, 4000 to 3000, 1280 to 960)) for (want in intArrayOf(1920, 3840)) {
            val (w, h) = ClipShape.size(want, sw, sh, upright = false, vertical = false)
            val (fw, _) = ClipShape.fieldOfView(w, h, sw, sh, false)
            assertTrue("$want of ${sw}x$sh: width $fw", fw > 0.99f)   // the sensor's whole width
        }
        // a 4:3 stream: the whole width, 75% of the height (16:9 out of 4:3)
        val (fw, fh) = ClipShape.fieldOfView(1280, 720, 1280, 960, false)
        assertEquals(1f, fw, 0.001f)
        assertEquals(0.75f, fh, 0.001f)
        // a landscape clip while upright (Settings > Clip shape > Always landscape) is the 16:9
        // part of the upright picture by its nature: the whole width, a third of the height
        val (uw, uh) = ClipShape.fieldOfView(2160, 1214, 3840, 2160, upright = true)
        assertEquals(1f, uw, 0.001f)
        assertEquals(0.316f, uh, 0.005f)
        assertTrue(ClipShape.describe(1920, 1080, 3840, 2160, true).startsWith("100% of the width and 32% of the height"))
    }

    @Test
    fun theRotateButtonTurnsTheScreenAndTheClip() {
        assertEquals(0, ClipShape.nextRotate(-1))
        assertEquals(1, ClipShape.nextRotate(0))
        assertEquals(3, ClipShape.nextRotate(1))
        assertEquals(-1, ClipShape.nextRotate(3))
        assertEquals(0, ClipShape.deviceDegFor(0))
        assertEquals(270, ClipShape.deviceDegFor(1))
        assertEquals(90, ClipShape.deviceDegFor(3))
        // 1.2.2 (#488): a test's first, then the motion sensor, whatever keeps the screen still; the
        // button's choice only while the sensor doesn't know (0.5.1 put the button first)
        assertEquals(0, ClipShape.effectiveDeg(rotateTo = 1, testDeg = -1, sensorDeg = 0))
        assertEquals(270, ClipShape.effectiveDeg(rotateTo = 1, testDeg = -1, sensorDeg = -1))
        assertEquals(90, ClipShape.effectiveDeg(-1, 90, 0))
        assertEquals(180, ClipShape.effectiveDeg(-1, -1, 180))
        // lying flat (the sensor not known): landscape by the button gives a landscape clip
        assertFalse(ClipShape.heldUpright(ClipShape.effectiveDeg(1, -1, -1), screenLandscape = true))
        assertFalse(ClipShape.vertical(ClipShape.Mode.AUTO, ClipShape.effectiveDeg(3, -1, -1), true))
        assertTrue(ClipShape.vertical(ClipShape.Mode.AUTO, ClipShape.effectiveDeg(0, -1, -1), false))
    }

    @Test
    fun aPausedTakeKeepsCountingFromWhereItStopped() {
        // started at 1 s, now 5 s, paused 1.5 s in all: 2.5 s recorded
        assertEquals(2500L, ClipRecorder.recordedMs(1000, 5000, 1500, -1))
        // paused at 4 s (after 1.5 s of earlier pauses): the time stands at 1.5 s whatever the clock
        assertEquals(1500L, ClipRecorder.recordedMs(1000, 9000, 1500, 4000))
        assertEquals(0L, ClipRecorder.recordedMs(1000, 500, 0, -1))
    }

    @Test
    fun aDoubleTapGoesBackToAutofocus() {
        assertEquals(TouchRules.Act.AUTOFOCUS, TouchRules.doubleTap(true, TouchRules.DoubleTap.AUTOFOCUS))
        assertEquals(TouchRules.Act.NOTHING, TouchRules.doubleTap(true, TouchRules.DoubleTap.OFF))
        assertEquals(TouchRules.Act.NOTHING, TouchRules.doubleTap(false, TouchRules.DoubleTap.AUTOFOCUS))
        assertEquals(TouchRules.DoubleTap.AUTOFOCUS, TouchRules.DoubleTap.of(null))
        assertEquals("autofocus", Prefs.str(Prefs.DOUBLE_TAP))
    }

    @Test
    fun eachModeHasItsOwnSettingsPanel() {
        assertEquals(SettingsScreen.Panel.VIDEO, SettingsScreen.panelOf("RECORDING"))
        assertEquals(SettingsScreen.Panel.VIDEO, SettingsScreen.panelOf("AUDIO"))
        assertEquals(SettingsScreen.Panel.VIDEO, SettingsScreen.panelOf("COLOUR"))
        assertEquals(SettingsScreen.Panel.PHOTO, SettingsScreen.panelOf("PHOTO"))
        assertEquals(SettingsScreen.Panel.SHARED, SettingsScreen.panelOf("SCREEN"))
        assertEquals(SettingsScreen.Panel.SHARED, SettingsScreen.panelOf("CAMERA"))
        assertEquals(SettingsScreen.Panel.SHARED, SettingsScreen.panelOf("ABOUT"))
    }

    @Test
    fun theDefaultsTheFeedbackAskedFor() {
        assertFalse(Prefs.bool(Prefs.BACK_TWICE))       // back works the first time
        assertFalse(Prefs.bool(Prefs.HIDE_NAV))         // the navigation bar stays: the back gesture isn't swallowed
        assertTrue(Prefs.bool(Prefs.HIDE_WHILE_REC))    // the controls step aside while recording
        assertTrue(Prefs.bool(Prefs.LEVEL_ON))          // the level shows, and its quick toggle turns it off
        assertEquals(-1, Prefs.integer(Prefs.ROTATE_TO))
        // the level's toggle is kept per mode like the other monitoring tools
        Prefs.put(Prefs.LEVEL_ON, false)
        ModeSettings.switchTo(ModeSettings.Mode.PHOTO)
        assertTrue(Prefs.bool(Prefs.LEVEL_ON))
        ModeSettings.switchTo(ModeSettings.Mode.VIDEO)
        assertFalse(Prefs.bool(Prefs.LEVEL_ON))
    }
}
