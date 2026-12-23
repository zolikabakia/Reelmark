package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review cycle 8: the bit depth follows the codec really recorded (#204), HLG10 only for a
 *  clip that can really be HLG (#205), a tap back cancels a waiting tap (#207), the camera-error
 *  recovery (#208, #209), taps made during a set-up (#210). */
class Cycle8Test {
    /** AVC takes 4K at 60 fps; the HEVC Main 10 encoder stops at 30 fps at 4K. */
    private val avc = Formats.Encoder(Formats.MIME_AVC, intArrayOf(1, 2, 8), 4096, 2304) { _, _ -> 60.0 }
    private val hevc10 = Formats.Encoder(Formats.MIME_HEVC, intArrayOf(1, Formats.HEVC_MAIN10), 4096, 2304) { w, h ->
        if (w.toLong() * h > 1920L * 1080) 30.0 else 120.0
    }

    @Test
    fun aRateTheTenBitEncoderCantTakeRecordsH264WithTheReason() {   // #204
        val enc = listOf(avc, hevc10)
        // what will really be recorded: H.264, so the screen sets up 8-bit surfaces for it
        val real = Formats.recorded(Formats.VideoCodec.HEVC10, enc, 35, 3840, 2160, 60, false, true, tenBitAvailable = true)
        assertEquals(Formats.VideoCodec.H264, real)
        assertFalse(real!!.tenBit)
        // and the message names HEVC 10-bit's real limit, not the GPU's surfaces
        val why = Formats.why(Formats.VideoCodec.HEVC10, enc, 35, 3840, 2160, 60, false, true, true)
        assertEquals("the encoder doesn't take 3840x2160 at 60 fps", why)
        // at 30 fps it is HEVC 10-bit on 10-bit surfaces
        assertEquals(Formats.VideoCodec.HEVC10, Formats.recorded(Formats.VideoCodec.HEVC10, enc, 35, 3840, 2160, 30, false, true, true))
    }

    @Test
    fun hlgIsOnlyRecordedWhereItCanBe() {   // #205: the camera is asked for HLG10 only then
        val enc = listOf(avc, hevc10)
        assertEquals(Formats.VideoCodec.HDR_HLG, Formats.recorded(Formats.VideoCodec.HDR_HLG, enc, 35, 1920, 1080, 30, true, true, true))
        // the emulator's front lenses: HLG10 listed, but no HLG surface tag
        assertNotEquals(Formats.VideoCodec.HDR_HLG, Formats.recorded(Formats.VideoCodec.HDR_HLG, enc, 35, 1920, 1080, 30, true, false, true))
        // no 10-bit surfaces, or no HLG recording profile: not HLG either
        assertNotEquals(Formats.VideoCodec.HDR_HLG, Formats.recorded(Formats.VideoCodec.HDR_HLG, enc, 35, 1920, 1080, 30, true, true, false))
        assertNotEquals(Formats.VideoCodec.HDR_HLG, Formats.recorded(Formats.VideoCodec.HDR_HLG, enc, 35, 1920, 1080, 30, false, true, true))
    }

    @Test
    fun aTapBackToTheOpeningLensCancelsTheWaitingTap() {   // #207
        val t = LensTaps<String>()
        assertEquals(LensTaps.Action.OPEN_NOW, t.select("B2", "B1", opening = false, recording = false))
        assertEquals(LensTaps.Action.WAIT, t.select("F1", "B2", opening = true, recording = false))   // B2 opening
        assertEquals(LensTaps.Action.NOTHING, t.select("B2", "B2", opening = true, recording = false)) // back to B2
        assertNull(t.settled("B2"))   // B2 stays: the last tap was B2
        // during a take nothing changes
        assertEquals(LensTaps.Action.NOTHING, t.select("F1", "B2", opening = false, recording = true))
    }

    @Test
    fun aTapMadeDuringTheSetUpIsOpenedJustAfter() {   // #210, the order below Android 14
        val t = LensTaps<String>()
        // the record test's lens (or the self-test's first switch) chosen inside onCameraSetup,
        // which the engine still counts as opening: it waits ...
        assertEquals(LensTaps.Action.WAIT, t.select("F1", "B1", opening = true, recording = false))
        // ... and the look just after the set-up (posted) opens it
        assertEquals("F1", t.settled("B1"))
        // chosen from a posted call instead, the camera is open: it opens at once
        assertEquals(LensTaps.Action.OPEN_NOW, LensTaps<String>().select("F1", "B1", opening = false, recording = false))
    }

    @Test
    fun theCameraIsReopenedTwiceThenGivenUp() {   // #208
        val r = CameraRecovery()
        r.setUp(0)
        assertEquals(CameraRecovery.Step.REOPEN, r.failed(1000, false))
        r.setUp(2000)
        assertEquals(CameraRecovery.Step.REOPEN, r.failed(3000, false))
        r.setUp(4000)
        assertEquals(CameraRecovery.Step.GIVE_UP, r.failed(5000, false))
        assertEquals(CameraRecovery.Step.GIVE_UP, r.failed(6000, false))
        // a camera that has run well for 5 s starts a new count
        val ok = CameraRecovery()
        ok.setUp(0); ok.failed(1000, false); ok.setUp(2000); ok.failed(3000, false)
        ok.setUp(10_000)
        assertEquals(CameraRecovery.Step.REOPEN, ok.failed(16_000, false))
        // the person asking again tries afresh
        r.reset()
        assertEquals(CameraRecovery.Step.REOPEN, r.failed(7000, false))
    }

    @Test
    fun aLargerStreamFallsBackFirst() {   // #208 with #133
        val r = CameraRecovery()
        r.setUp(0)
        assertEquals(CameraRecovery.Step.STANDARD_STREAM, r.failed(1000, largerStreamToDrop = true))
        assertEquals(0, r.tries)
        assertEquals(CameraRecovery.Step.REOPEN, r.failed(2000, false))
    }

    @Test
    fun aReopenThatCantOpenTheCameraCountsAsATry() {   // #209: no set-up between the failures
        val r = CameraRecovery()
        r.setUp(0)
        assertEquals(CameraRecovery.Step.REOPEN, r.failed(1000, false))   // the camera error
        assertEquals(CameraRecovery.Step.REOPEN, r.failed(2500, false))   // the reopen couldn't open it: try 2
        assertEquals(CameraRecovery.Step.GIVE_UP, r.failed(4000, false))  // again: the final message
        assertTrue(r.tries == 2)
    }
}
