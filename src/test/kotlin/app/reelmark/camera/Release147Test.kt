package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.4.7: the validation of 1.4.6 (#591-#594). Each logic test and wiring check was checked to fail with its fix reverted
 *  (build/r50_revert.py, output in build/r50_revert.txt). */
class Release147Test {

    // ---- #591 a refusal waits only for a busy camera ----

    @Test
    fun aRefusalWaitsOnlyWhenTheCameraIsBusy() {
        val s = PhotoRules.RefuseStep.entries
        assertEquals(listOf(s[0], s[1], PhotoRules.RefuseStep.WAIT_FOR_LAST_CAPTURE, PhotoRules.RefuseStep.END_HOLD),
                PhotoRules.refuseSteps(cameraBusy = true))
        val idle = PhotoRules.refuseSteps(cameraBusy = false)
        assertFalse("turned away or no camera: nothing to wait for", PhotoRules.RefuseStep.WAIT_FOR_LAST_CAPTURE in idle)
        assertTrue("the shutter freed at once", PhotoRules.RefuseStep.FREE_SHUTTER in idle)
        assertEquals("the camera's burst still stopped first", PhotoRules.RefuseStep.STOP_CAMERA_BURST, idle.first())
        val did = mutableListOf<String>()
        PhotoRules.runRefusal(object : PhotoRules.RefuseOps {
            override fun stopCameraBurst() { did += "stop" }
            override fun clearBurstFlag() { did += "clear" }
            override fun waitForLastCapture() { did += "wait" }
            override fun freeShutter() { did += "free" }
            override fun endHold() { did += "end" }
        }, cameraBusy = false)
        assertEquals(listOf("stop", "clear", "free", "end"), did)
    }

    // ---- #592 an error or the camera closing ends a refusal's wait ----

    @Test
    fun aCancelledRefusalLeavesTheNextPressAlone() {
        val g = PhotoRules.RefusalGate()
        g.refused(0L, 3000L)
        g.cancel()
        assertFalse("a new press's picture is kept", g.latePicture(100L))
        assertFalse("its completion is its own", g.completion(200L))
        assertFalse("no stale timeout", g.timedOut(5000L))
    }

    // ---- the wiring: PhotoMode and the engine ----

    private fun read(path: String) = File(path).readText()

    @Test
    fun theRefusalAndTheEngineAreWiredIn() {
        val pm = read("src/main/kotlin/app/reelmark/camera/PhotoMode.kt")
        val refuse = pm.substring(pm.indexOf("private fun refuseHoldBurst"), pm.indexOf("private val refusal = "))
        assertTrue("the steps chosen by whether the camera is busy (#591)", refuse.contains("}, cameraBusy())"))
        assertTrue("the shutter freed in its step", refuse.contains("override fun freeShutter()"))
        // (1.4.8, #595) its body really frees it: the state back to IDLE and the press forgotten
        val free = refuse.substring(refuse.indexOf("override fun freeShutter() {")).substringBefore("\n            }")
        assertTrue("freeShutter sets the state to IDLE", free.contains("state = State.IDLE"))
        assertTrue("freeShutter calls presses.done()", free.contains("presses.done()"))
        for (h in listOf("fun onCameraClosed() = a.ui.post {", "fun onError() = a.ui.post {")) {
            val body = pm.substring(pm.indexOf(h)).substringBefore("\n    fun ")
            assertTrue("$h cancels the refusal's wait (#592)", body.contains("refusal.cancel()"))
            assertTrue("$h removes its timeout (#592)", body.contains("a.ui.removeCallbacks(refusalTimeout)"))
        }
        val cc = read("src/main/java/net/sourceforge/opencamera/cameracontroller/CameraController2.java")
        assertTrue("the burst starts only if no stop was asked (#584, #593)",
                cc.contains("continuous_burst_in_progress = ReelmarkBurstClock.startRunning(reelmark_burst_stop.asked());"))
        // (1.4.9, #596) the stop is cleared where the press begins, not in takePicture (which runs after the autofocus)
        val take = cc.substring(cc.indexOf("public void takePicture(final PictureCallback picture, final ErrorCallback error) {")).substringBefore("\n    }")
        assertFalse("takePicture leaves the stop alone (#596)", take.contains("reelmark_burst_stop"))
        val begin = cc.substring(cc.indexOf("public void reelmarkBeginBurstPress() {")).substringBefore("\n    }")
        assertTrue("the press's begin clears it", begin.contains("reelmark_burst_stop.begin();"))
        val stop = cc.substring(cc.indexOf("public void stopContinuousBurst() {")).substringBefore("\n    }")
        assertTrue("the stop is remembered", stop.contains("reelmark_burst_stop.stop();"))
    }
}
