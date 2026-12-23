package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where a clip's position comes from: the GPS receiver only (#112), the most accurate recent fix,
 *  and no rebuild for fixes wobbling around one place (#128). */
class LocationRulesTest {
    /** #112: of all enabled providers only "gps" is used: "network" and "fused" ask an online
     *  service. Fails with the old loop over every provider but "passive". */
    @Test
    fun onlyTheGpsReceiverIsUsed() {
        assertEquals(listOf("gps"), CineAppInterface.providersToUse(listOf("passive", "network", "fused", "gps")))
        assertTrue(CineAppInterface.providersToUse(listOf("passive", "network", "fused")).isEmpty())
    }

    /** #128: the most accurate of the recent fixes wins; a fix older than 2 minutes is not used. */
    @Test
    fun mostAccurateRecentFixWins() {
        assertEquals(1, CineAppInterface.pickFix(longArrayOf(1_000, 5_000), floatArrayOf(900f, 8f)))
        assertEquals(0, CineAppInterface.pickFix(longArrayOf(1_000, 3 * 86_400_000L), floatArrayOf(50f, 5f)))
        assertEquals(-1, CineAppInterface.pickFix(longArrayOf(-1, 600_000), floatArrayOf(0f, 5f)))
    }

    /** #141: while moving, a fresh 15 m fix beats a 5 m one from 110 s ago (the old rule took
     *  the sharper, older one: kilometres off when driving); a much sharper old fix still wins
     *  when the fresh one is more than twice as uncertain. */
    @Test
    fun freshFixBeatsAnOldSharperOne() {
        assertEquals(1, CineAppInterface.pickFix(longArrayOf(110_000, 1_000), floatArrayOf(5f, 15f)))
        assertEquals(0, CineAppInterface.pickFix(longArrayOf(110_000, 1_000), floatArrayOf(5f, 400f)))
    }

    /** #128: 300 m apart with 500 m uncertainty is not a move; 300 m with 10 m is. */
    @Test
    fun wobblingFixesAreNotAMove() {
        assertFalse(CineAppInterface.movedEnough(300f, 500f))
        assertTrue(CineAppInterface.movedEnough(300f, 10f))
        assertFalse(CineAppInterface.movedEnough(80f, 5f))
    }
}
