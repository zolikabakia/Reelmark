package app.reelmark.camera

import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.LutLibrary
import app.reelmark.camera.colour.LutState
import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** Review cycle 7: lens taps while a camera opens (#197), 10-bit pipelines feed only 10-bit
 *  encoders (#199), a failed LUT is read again after an import (#200), JPEG XL stills during a
 *  take (#202). */
class Cycle7Test {
    @Test
    fun aLensTappedWhileACameraOpensWaitsAndOpensNext() {   // #197
        val t = LensTaps<String>()
        assertTrue(t.tap("B2", opening = false))     // nothing opening: opens now
        assertFalse(t.tap("F1", opening = true))     // B2 still opening: F1 waits, the app stays on B2
        assertEquals("F1", t.waiting)
        assertFalse(t.tap("F2", opening = true))     // the last tap wins
        assertEquals("F2", t.settled("B2"))          // B2 is set up: F2 opens next
        assertNull(t.settled("F2"))                  // nothing more waiting
        // a tap back to the lens that is opening anyway: nothing to do once it is set up
        t.tap("B2", opening = true)
        assertNull(t.settled("B2"))
    }

    private val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304)
    private val hevc10 = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304)

    @Test
    fun aTenBitPipelineFeedsOnlyTenBitEncoders() {   // #199
        // HLG not possible here (no HLG lens): on a 10-bit pipeline HEVC 10-bit, never H.264
        assertEquals(Formats.VideoCodec.HEVC10,
                Formats.choose(Formats.VideoCodec.HDR_HLG, listOf(avc, hevc10), 35, 1920, 1080, 30, false, true, true, pipelineTenBit = true))
        // nothing 10-bit takes it: refused, not an 8-bit encoder on 10-bit surfaces
        assertNull(Formats.choose(Formats.VideoCodec.HEVC10, listOf(avc), 35, 1920, 1080, 30, false, true, true, pipelineTenBit = true))
        // on an 8-bit pipeline the fallback is H.264 as before
        assertEquals(Formats.VideoCodec.H264, Formats.choose(Formats.VideoCodec.HEVC10, listOf(avc), 35, 1920, 1080, 30, false, true, false))
        assertEquals(listOf(Formats.VideoCodec.HDR_HLG, Formats.VideoCodec.HEVC10), Formats.fallbacks(Formats.VideoCodec.HDR_HLG, true))
        // (0.4.0, A2: on 8 bits an HEVC codec falls back to HEVC 8-bit before H.264)
        assertEquals(listOf(Formats.VideoCodec.HDR_HLG, Formats.VideoCodec.HEVC, Formats.VideoCodec.H264), Formats.fallbacks(Formats.VideoCodec.HDR_HLG, false))
        // the proxy: H.264 on 8 bits, HEVC 10-bit on 10 bits, none without a 10-bit encoder
        assertEquals(Formats.VideoCodec.H264, Formats.proxyCodec(listOf(avc, hevc10), 35, 480, 270, 30, false))
        assertEquals(Formats.VideoCodec.HEVC10, Formats.proxyCodec(listOf(avc, hevc10), 35, 480, 270, 30, true))
        assertNull(Formats.proxyCodec(listOf(avc), 35, 480, 270, 30, true))
    }

    @Test
    fun anImportedFileReplacesAFailedLoadOfItsName() {   // #200
        val s = LutState()
        s.want("f:Show.cube")
        s.result("f:Show.cube", null)                // a preset named a deleted Show.cube
        assertTrue(s.failed)
        assertFalse(s.needsLoad)
        // the colourist's Show.cube is imported: the import reports its id, which is forgotten
        val d = Files.createTempDirectory("rmluts7").toFile()
        try {
            val cube = "LUT_3D_SIZE 2\n" + (0 until 8).joinToString("") { "${it and 1} ${(it shr 1) and 1} ${(it shr 2) and 1}\n" }
            var imported: String? = null
            LutLibrary.importStream(d, "Show.cube", cube.byteInputStream()) { imported = it }
            assertEquals("f:Show.cube", imported)
            s.forget(imported!!)
        } finally {
            d.deleteRecursively()
        }
        assertTrue(s.needsLoad)
        assertFalse(s.failed)
        // and a re-tap of a LUT that failed is tried again
        val t = LutState()
        t.want("f:X.cube")
        t.result("f:X.cube", null)
        assertTrue(t.failedFor("f:X.cube"))
        assertFalse(t.failedFor("f:Y.cube"))
        t.result("f:X.cube", Lut.of("x", 2) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b })
        assertFalse(t.failedFor("f:X.cube"))
    }

    @Test
    fun aJpegXlDuringATakeIsMadeSmaller() {   // #202
        // 4K during a take: about 4.2 MP, the frame's shape, even sides
        val s = Stills.stillSize(Formats.Still.JXL, 3840, 2160, recording = true)
        assertTrue(s[0].toLong() * s[1] <= Stills.JXL_RECORDING_PIXELS)
        assertEquals(3840.0 / 2160, s[0].toDouble() / s[1], 0.01)
        assertEquals(0, s[0] % 2)
        assertEquals(0, s[1] % 2)
        // the full frame otherwise: not recording, another format, or small enough already
        assertArrayEquals(intArrayOf(3840, 2160), Stills.stillSize(Formats.Still.JXL, 3840, 2160, recording = false))
        assertArrayEquals(intArrayOf(3840, 2160), Stills.stillSize(Formats.Still.JPEG, 3840, 2160, recording = true))
        assertArrayEquals(intArrayOf(1280, 960), Stills.stillSize(Formats.Still.JXL, 1280, 960, recording = true))
    }
}
