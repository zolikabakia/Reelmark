package app.reelmark.camera

import android.Manifest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** #132: the Location row counts as allowed only with precise location, the one GPS tagging can
 *  use; 'Approximate' alone leaves it open, and a tap asks for both again (Android then offers
 *  the upgrade). Fails with the old check of the approximate permission. */
class OnboardingRulesTest {
    @Test
    fun locationNeedsPrecise() {
        assertEquals(Manifest.permission.ACCESS_FINE_LOCATION, OnboardingScreen.needed(3, 35))
        assertArrayEquals(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                OnboardingScreen.perms(3, 35))
    }

    @Test
    fun otherRowsCheckTheirOwnPermission() {
        assertEquals(Manifest.permission.CAMERA, OnboardingScreen.needed(0, 35))
        assertEquals(Manifest.permission.RECORD_AUDIO, OnboardingScreen.needed(1, 35))
        assertEquals(Manifest.permission.READ_MEDIA_VIDEO, OnboardingScreen.needed(2, 35))
        assertEquals(Manifest.permission.READ_EXTERNAL_STORAGE, OnboardingScreen.needed(2, 30))
    }
}
