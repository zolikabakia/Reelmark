package app.reelmark.camera

import app.reelmark.camera.rec.ClipRecorder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review cycle 11: a test waits for the recording pipeline (#235), the proxy flag only for the
 *  newest request (#236), onboarding rows fit the screen (#237), a clip's proxy name (#239). The
 *  slate kept by a reset (#238) is in PresetsTest. */
class Cycle11Test {
    @Test
    fun aTestWaitsForThePipelineAndTheCodecDecision() {   // #235, #227
        // the camera set up before the GL pipeline: the test waits (its session will be rebuilt)
        assertFalse(TestGate.canStart(rebuilding = false, codecWaiting = false, pipelineOk = false, pipelineFailed = false))
        // ready: it starts
        assertTrue(TestGate.canStart(rebuilding = false, codecWaiting = false, pipelineOk = true, pipelineFailed = false))
        // a failed pipeline doesn't hold it: the test reports the failure (fail_gl)
        assertTrue(TestGate.canStart(rebuilding = false, codecWaiting = false, pipelineOk = false, pipelineFailed = true))
        // and as before: not while the screen is rebuilt or the codec decision waits
        assertFalse(TestGate.canStart(rebuilding = true, codecWaiting = false, pipelineOk = true, pipelineFailed = false))
        assertFalse(TestGate.canStart(rebuilding = false, codecWaiting = true, pipelineOk = true, pipelineFailed = false))
    }

    @Test
    fun theProxyFlagIsPublishedOnlyForTheNewestRequest() {   // #236
        // a slot built with Proxy off finishes while Proxy is already on: nothing is published
        assertNull(TakeProxy.published(slotProxy = false, hasProxy = false, wantedProxy = true))
        // so the press goes by the setting
        assertTrue(TakeProxy.atPress(TakeProxy.published(false, false, true), setting = true))
        // the newest request's slot: what it has (a proxy dropped while preparing included)
        assertEquals(true, TakeProxy.published(slotProxy = true, hasProxy = true, wantedProxy = true))
        assertEquals(false, TakeProxy.published(slotProxy = true, hasProxy = false, wantedProxy = true))
        assertEquals(false, TakeProxy.published(slotProxy = false, hasProxy = false, wantedProxy = false))
        // Proxy turned off while a slot with one finishes: nothing either
        assertNull(TakeProxy.published(slotProxy = true, hasProxy = true, wantedProxy = false))
        // no request known: the slot stands
        assertEquals(true, TakeProxy.published(slotProxy = true, hasProxy = true, wantedProxy = null))
    }

    @Test
    fun onboardingRowsFitTheScreenAfterItTurns() {   // #237
        val pad = 77   // 28 dp at 2.75
        val max = 1320 // 480 dp
        // started sideways on a 1080x2340 phone: the wide limit
        assertEquals(1320, OnboardingScreen.rowWidth(2340, pad, max))
        // turned upright: the row fits the 1080 px screen with its padding
        assertEquals(1080 - 2 * pad, OnboardingScreen.rowWidth(1080, pad, max))
        assertTrue(OnboardingScreen.rowWidth(1080, pad, max) + 2 * pad <= 1080)
        // never negative
        assertEquals(0, OnboardingScreen.rowWidth(100, pad, max))
    }

    @Test
    fun aClipsProxyIsFoundByItsExactName() {   // #239
        assertEquals("RM_20261223_101500_proxy.mp4", ClipRecorder.proxyNameOf("RM_20261223_101500.mp4"))
        // a later part of a long take has its own proxy; part 1's name doesn't match it
        assertEquals("RM_20261223_101500_p2_proxy.mp4", ClipRecorder.proxyNameOf("RM_20261223_101500_p2.mp4"))
        assertEquals("A001_S12_T07_101500_proxy.mp4", ClipRecorder.proxyNameOf("A001_S12_T07_101500.mp4"))
    }
}
