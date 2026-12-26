package app.reelmark.camera

import net.sourceforge.opencamera.cameracontroller.ReelmarkBurstClock
import net.sourceforge.opencamera.cameracontroller.ReelmarkBurstStop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.4.9: the code review of 1.4.3-1.4.8 (#596-#601; #602 in build/r52_dry.txt). Each logic test and wiring check was
 *  checked to fail with its fix reverted (build/r52_revert.py, output in build/r52_revert.txt). */
class Release149Test {

    private fun read(path: String) = File(path).readText()

    // ---- #596 a release during the autofocus still stops the burst ----

    @Test
    fun aStopBetweenThePressAndTakePictureSurvives() {
        val s = ReelmarkBurstStop()
        s.begin()               // the press begins (PhotoMode.startHoldBurst)
        s.stop()                // released while Preview is still focusing
        // takePicture runs after the focus and no longer clears it
        assertFalse("the burst doesn't run", ReelmarkBurstClock.startRunning(s.asked()))
        s.begin()               // the next press
        assertTrue("a new press's burst runs", ReelmarkBurstClock.startRunning(s.asked()))
    }

    @Test
    fun thePressClearsTheStopBeforeTakingThePicture() {
        val pm = read("src/main/kotlin/app/reelmark/camera/PhotoMode.kt")
        val start = pm.substring(pm.indexOf("private fun startHoldBurst()")).substringBefore("\n    }")
        val begin = start.indexOf("reelmarkBeginBurstPress()")
        assertTrue("startHoldBurst begins the press (#596)", begin >= 0)
        assertTrue("before takeOne", begin < start.indexOf("takeOne(continuous = true)"))
        val cc = read("src/main/java/net/sourceforge/opencamera/cameracontroller/CameraController2.java")
        val take = cc.substring(cc.indexOf("public void takePicture(final PictureCallback picture, final ErrorCallback error) {")).substringBefore("\n    }")
        assertFalse("takePicture (after the autofocus) leaves the stop alone", take.contains("reelmark_burst_stop"))
    }

    // ---- #597 the recording's own source where it decides the route ----

    @Test
    fun theMeterReadsALowLatencySourceOnlyForTheBuiltInMicrophone() {
        val low = listOf(MeterChain.VOICE_PERFORMANCE, MeterChain.UNPROCESSED, MeterChain.VOICE_RECOGNITION)
        assertEquals("camera microphone", low + 5, MeterChain.meterSources(5, 33).toList())
        assertEquals("microphone", low + 1, MeterChain.meterSources(1, 33).toList())
        assertEquals("default", low + 0, MeterChain.meterSources(0, 33).toList())
        assertEquals("voice call (the headset's route): its own", listOf(7), MeterChain.meterSources(7, 33).toList())
        assertEquals("unprocessed: its own", listOf(9), MeterChain.meterSources(9, 33).toList())
        assertEquals("a chosen external device: the recording's own", listOf(5), MeterChain.meterSources(5, 33, external = true).toList())
    }

    // ---- #598 one rule picks the source for the meter and the check ----

    @Test
    fun theMeterAndTheCheckPickTheSameSource() {
        val list = MeterChain.meterSources(5, 33)
        val opens = { s: Int -> s != MeterChain.VOICE_PERFORMANCE }   // the first won't open
        assertEquals(MeterChain.UNPROCESSED, MeterChain.pickSource(list, opens))
        assertEquals(null, MeterChain.pickSource(list) { false })
        val am = read("src/main/kotlin/app/reelmark/camera/AudioMeter.kt")
        val check = am.substring(am.indexOf("fun compareSources(")).substringBefore("/** The rms of [n] samples")
        val open = am.substring(am.indexOf("private fun openAudioRecord(")).substringBefore("return object : Mic")
        assertTrue("the source check picks as the meter does",
                check.contains("MeterChain.pickSource(MeterChain.meterSources(recSource, android.os.Build.VERSION.SDK_INT, external))"))
        assertTrue("with the meter's buffer", check.contains("openRecord(s, cfg, MeterChain.meterBufferBytes(min), device)"))
        assertTrue("the meter picks by the same rule",
                open.contains("MeterChain.pickSource(MeterChain.meterSources(source, android.os.Build.VERSION.SDK_INT, external))"))
        assertTrue("with the same buffer", open.contains("openRecord(cand, cfg, MeterChain.meterBufferBytes(min), device)"))
    }

    // ---- #599 the check waits for the meter's reader to close ----

    @Test
    fun theSourceCheckWaitsForTheMetersReader() {
        val ca = read("src/main/kotlin/app/reelmark/camera/CineActivity.kt")
        val body = ca.substring(ca.indexOf("private fun meterSourceCheck()")).substringBefore("\n    }\n")
        val join = body.indexOf("audio.stopAndJoin(")
        assertTrue("it waits (#599)", join >= 0)
        assertTrue("before reading the sources", join < body.indexOf("AudioMeter.compareSources("))
    }

    // ---- #600 / #601 ----

    @Test
    fun theChipsShortFormAndTheBurstCountAreKeptRight() {
        val ca = read("src/main/kotlin/app/reelmark/camera/CineActivity.kt")
        val top = ca.substring(ca.indexOf("private fun layoutAll(")).substringBefore("turnNow = Math.round(glyphTarget)")
        assertTrue("the chip's short form reset at the top of every layout (#600)", top.contains("storage.setNarrow(false)"))
        val pm = read("src/main/kotlin/app/reelmark/camera/PhotoMode.kt")
        val branch = pm.substring(pm.indexOf("            holdTaken++\n")).substringBefore("if (holdTaken >= max) stopHoldBurst()")
        assertTrue("each burst picture redraws the shutter's count (#601)", branch.contains("a.ui.post { a.refreshShutter() }"))
    }
}
