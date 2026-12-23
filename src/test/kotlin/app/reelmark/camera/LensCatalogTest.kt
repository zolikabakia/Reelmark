package app.reelmark.camera

import android.hardware.camera2.CameraMetadata
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The lens catalogue's pure rules: frame rates (#39), lens correction (#47, #48), listing (#53). */
class LensCatalogTest {
    private fun sizes(vararg wh: Int) = Array(wh.size / 2) { intArrayOf(wh[2 * it], wh[2 * it + 1]) }

    private fun Array<IntArray>.name(i: Int) = "${this[i][0]}x${this[i][1]}"

    @Test
    fun a30fpsLensOffersNo48To60() {
        assertEquals(listOf(24, 25, 30), LensCatalog.fpsChoices(arrayOf(intArrayOf(15, 30)), RATES))
    }

    @Test
    fun fixedRangesOfferOnlyThoseRates() {
        assertEquals(listOf(30, 60), LensCatalog.fpsChoices(arrayOf(intArrayOf(30, 30), intArrayOf(60, 60)), RATES))
    }

    @Test
    fun unknownRangesOfferUpTo30() {
        assertEquals(listOf(24, 25, 30), LensCatalog.fpsChoices(null, RATES))
    }

    @Test
    fun closestFpsFallsBackDown() {
        val r = listOf(24, 25, 30)
        assertEquals(30, LensCatalog.closestFps(r, 60))
        assertEquals(25, LensCatalog.closestFps(r, 25))
        assertEquals(24, LensCatalog.closestFps(listOf(24, 30), 20))
    }

    @Test
    fun correctionNeedsBothTheLensAndTheLogicalCamera() {
        val both = intArrayOf(CameraMetadata.DISTORTION_CORRECTION_MODE_OFF, CameraMetadata.DISTORTION_CORRECTION_MODE_FAST)
        val offOnly = intArrayOf(CameraMetadata.DISTORTION_CORRECTION_MODE_OFF)
        assertTrue(LensCatalog.offersCorrection(both, both))
        assertFalse(LensCatalog.offersCorrection(both, offOnly))   // physical yes, logical no
        assertFalse(LensCatalog.offersCorrection(both, null))
        assertFalse(LensCatalog.offersCorrection(offOnly, both))
    }

    @Test
    fun liveRequestUsesFastCorrection() {
        assertEquals(CameraMetadata.DISTORTION_CORRECTION_MODE_FAST, LensCatalog.correctionMode(true, true))
        assertEquals(CameraMetadata.DISTORTION_CORRECTION_MODE_OFF, LensCatalog.correctionMode(true, false))
        assertEquals(-1, LensCatalog.correctionMode(false, true))
    }

    @Test
    fun physicalLensesListedAsOwnIdsAreHidden() {
        val phys = mapOf("0" to setOf("2", "3"), "1" to emptySet(), "2" to emptySet())   // 0: a logical camera; 2 also on its own
        val hidden = LensCatalog.hiddenIds(listOf("0", "1", "2"), phys)
        assertTrue("2" in hidden)
        assertFalse("0" in hidden)
        assertFalse("1" in hidden)
    }

    /** #53 (rewritten for #94): one camera that fails to answer hides nothing else. Fails if the
     *  cameras are read in one go (the first failure ends the listing). */
    @Test
    fun unreadableCameraHidesNothingElse() {
        val lensesOf = mapOf("0" to emptySet(), "2" to setOf("3", "4"), "3" to emptySet(), "5" to emptySet<String>())   // 2: multi-lens; 3 also on its own
        val src = object : LensCatalog.Source<String> {
            override fun read(id: String): String {
                if (id == "1")
                    throw IllegalArgumentException("camera 1 is busy")
                return "camera $id"
            }

            override fun physicalIds(c: String) = lensesOf[c.substring(7)]
        }
        val failed = ArrayList<String>()
        val listed = LensCatalog.listable(arrayOf("0", "1", "2", "3", "5"), src, HashMap(), failed)
        assertEquals(listOf("0", "2", "5"), listed.keys.toList())
        assertEquals(listOf("1"), failed)
    }

    /** #103: on LEGACY hardware the pipeline stream stays within 1080p; elsewhere up to 1440 high. */
    @Test
    fun legacyCapsThePipelineStream() {
        val s = sizes(1920, 1440, 1440, 1080, 1920, 1080, 640, 480, 3840, 2160)
        val sensor = 4 / 3.0
        assertEquals("1920x1440", s.name(LensCatalog.pickStream(s, sensor, LensCatalog.streamLimit(false))))
        assertEquals("1440x1080", s.name(LensCatalog.pickStream(s, sensor, LensCatalog.streamLimit(true))))
    }

    /** #113: a 4K clip on a non-LEGACY camera gets a stream at least 3840 wide (here 3840x2880 of
     *  a 4:3 sensor); 1080p clips keep the light 1920x1440 stream; LEGACY stays at 1080p. Fails
     *  with the old fixed 1920 cap. */
    @Test
    fun fourKClipsGetAFourKStream() {
        val s = sizes(4000, 3000, 3840, 2880, 3840, 2160, 1920, 1440, 1920, 1080, 1280, 960)
        val k = LensCatalog.pickStream(s, 4 / 3.0, LensCatalog.streamLimitFor(false, 3840))
        assertTrue("got " + s[k][0], s[k][0] >= 3840)
        assertEquals("3840x2880", s.name(k))
        assertEquals("1920x1440", s.name(LensCatalog.pickStream(s, 4 / 3.0, LensCatalog.streamLimitFor(false, 1920))))
        val lg = LensCatalog.pickStream(s, 4 / 3.0, LensCatalog.streamLimitFor(true, 3840))
        assertTrue(s[lg][0] <= 1920 && s[lg][1] <= 1080)
    }

    /** #133: a 4K clip on a camera whose largest recording size is 3840x2160 gets a stream
     *  within that box (2880x2160 of a 4:3 sensor), not the unguaranteed 3840x2880. Fails with
     *  the uncapped limit. */
    @Test
    fun fourKStreamStaysWithinTheRecordingSize() {
        val s = sizes(3840, 2880, 2880, 2160, 3840, 2160, 1920, 1440)
        val max = LensCatalog.streamLimitFor(false, 3840, intArrayOf(3840, 2160))
        assertEquals("2880x2160", s.name(LensCatalog.pickStream(s, 4 / 3.0, max)))
        // 1080p clips keep the light default whatever the camera records
        assertEquals(1920, LensCatalog.streamLimitFor(false, 1920, intArrayOf(3840, 2160))[0])
    }

    /** #133: a stream size whose shortest frame time is too long for the frame rate is skipped. */
    @Test
    fun streamMustKeepUpWithTheFrameRate() {
        val s = sizes(3840, 2880, 2880, 2160, 1920, 1440)
        val minFrame = longArrayOf(66_666_666L /* 15 fps */, 33_333_333L /* 30 fps */, 16_666_666L)
        val max = LensCatalog.streamLimitFor(false, 3840)
        assertEquals("2880x2160", s.name(LensCatalog.pickStream(s, 4 / 3.0, max, minFrame, 24)))
        assertEquals("1920x1440", s.name(LensCatalog.pickStream(s, 4 / 3.0, max, minFrame, 60)))
        assertTrue(LensCatalog.fastEnough(0, 60))   // unknown: not ruled out
    }

    /** #113: whether a stream can fill a clip: a 16:9 3840 clip from an upright 3840x2880 stream
     *  yes; from 1920x1440 no; a landscape 4K clip from a portrait-held (upright 2880x3840)
     *  stream no (its width is 2880). */
    @Test
    fun streamFillsTheClipOrNot() {
        assertTrue(LensCatalog.fills(3840, 2880, 3840, 2160))
        assertFalse(LensCatalog.fills(1920, 1440, 3840, 2160))
        assertFalse(LensCatalog.fills(2880, 3840, 3840, 2160))
        val c = LensCatalog.cropFor(1440, 1920, 1920, 1080)
        assertEquals("1440x810", "${c[0]}x${c[1]}")
    }

    @Test
    fun streamFallsBackToTheLargestThatFits() {
        val s = sizes(1280, 720, 1920, 1080, 3840, 2160)
        assertEquals("1920x1080", s.name(LensCatalog.pickStream(s, 4 / 3.0, LensCatalog.streamLimit(true))))   // no 4:3 size
        assertEquals(-1, LensCatalog.pickStream(sizes(3840, 2160), 16 / 9.0, LensCatalog.streamLimit(true)))
    }

    private companion object {
        val RATES = intArrayOf(24, 25, 30, 48, 50, 60)
    }
}
