package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 1.4.10: the validation of 1.4.9 (#603). The wiring check was checked to fail with the fix reverted
 *  (build/r53_revert.py, output in build/r53_revert.txt). */
class Release1410Test {

    private fun read(path: String) = File(path).readText()

    @Test
    fun theSourceCheckRoutesBothReadersToTheChosenMicrophone() {
        val am = read("src/main/kotlin/app/reelmark/camera/AudioMeter.kt")
        // the one open-and-route step: every reader it opens is routed to the device given
        val helper = am.substring(am.indexOf("private fun openRecord(")).substringBefore("\n        }\n")
        assertTrue("openRecord takes the device", helper.contains("device: AudioDeviceInfo?"))
        assertTrue("and routes to it", helper.contains("setPreferredDevice(device)"))
        // every reader is opened through it, with the device: the meter's and both of the check's
        val check = am.substring(am.indexOf("fun compareSources(")).substringBefore("/** The rms of [n] samples")
        val meter = am.substring(am.indexOf("private fun openAudioRecord(")).substringBefore("return object : Mic")
        assertTrue("the check takes the chosen device", check.contains("fun compareSources(recSource: Int, ms: Long, device: AudioDeviceInfo?)"))
        val routed = "cfg, MeterChain.meterBufferBytes(min), device)"
        assertEquals("both check readers routed", 2, check.split(routed).size - 1)
        assertEquals("the meter's reader routed", 1, meter.split(routed).size - 1)
        assertEquals("every reader opened through openRecord", check.split("openRecord(").size - 1, check.split(routed).size - 1)
        assertEquals("no reader opened another way", 0, Regex("(?<![A-Za-z])AudioRecord\\(").findAll(check + meter).count())
        // the activity gives the check the chosen microphone, as the meter and the recorder have it
        val ca = read("src/main/kotlin/app/reelmark/camera/CineActivity.kt")
        val body = ca.substring(ca.indexOf("private fun meterSourceCheck()")).substringBefore("\n    }\n")
        assertTrue("the chosen microphone", body.contains("val mic = Microphones.chosen(this)"))
        assertTrue("passed to the check", body.contains("AudioMeter.compareSources(rec, 3000, mic)"))
    }
}
