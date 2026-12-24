package app.reelmark.camera

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1.1.7: the re-fix of #454 (#461), through the call site's rule (TouchRules.tapIsUpper, what
 *  CineActivity calls with the camera view's and previewHost's Geom). Checked to fail with the fix
 *  reverted (build/r30_revert.py; its output in build/r30_revert.txt). */
class Release117Test {

    // a 1080 x 608 picture box (previewHost) upright, holding the camera view 1080 x 1920 centred
    // (top -656). As at the call site, the view's own turn and mirror are 0 and 1: Flip and the
    // front lens's mirror are set on the host (SettingsScreen.applyPreviewTransform)
    private val view = TouchRules.Geom(1080f, 1920f, 0f, -656f, 0f, 1f)

    private fun host(rotation: Float, scaleX: Float) = TouchRules.Geom(1080f, 608f, 0f, 0f, rotation, scaleX)

    // Android hands the view a tap already undone through the host's transform: with the host turned
    // 180 a tap at box y 92 (near the top of the screen) arrives at host y 608 - 92 = 516, view y
    // 516 + 656 = 1172 (on the emulator: 1863 for a top tap with Flip on, 1016 with it off)

    @Test
    fun flipOnTheHostKeepsThePersonsTop() {
        assertTrue("Flip off, a top tap (view y 748): upper", TouchRules.tapIsUpper(540f, 748f, view, host(0f, 1f), 0f))
        assertTrue("Flip on, a top tap (arrives at view y 1172): upper", TouchRules.tapIsUpper(540f, 1172f, view, host(180f, 1f), 0f))
        assertFalse("Flip on, a bottom tap (arrives at view y 748): lower", TouchRules.tapIsUpper(540f, 748f, view, host(180f, 1f), 0f))
    }

    @Test
    fun theHostsMirrorKeepsThePersonsSide() {
        // labels turned 90 (the person's top at the screen's right), the front lens shown unmirrored
        // (the host's scaleX -1): a tap at box x 900 arrives at view x 180
        assertTrue("screen right, mirrored host: upper", TouchRules.tapIsUpper(180f, 960f, view, host(0f, -1f), 90f))
        assertFalse("screen left, mirrored host: lower", TouchRules.tapIsUpper(900f, 960f, view, host(0f, -1f), 90f))
        // Flip and the mirror together: a tap at box (300, 92) arrives at view (300, 1172)
        assertTrue("Flip and mirror, a top tap: upper", TouchRules.tapIsUpper(300f, 1172f, view, host(180f, -1f), 0f))
    }
}
