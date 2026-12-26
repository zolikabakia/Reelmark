package app.reelmark.camera

import java.util.Locale

/** The meter's chain from the sound to the screen (1.3.0, #499): for each reading, when its newest sample was
 *  captured (the microphone's own clock), when it was read off the microphone, when the meter was set to it and
 *  when the next frame was drawn with it (System.nanoTime; -1 where a stage isn't known: MediaRecorder gives no
 *  capture time). Averages and the longest of each stage, summed up every [everyNs]. Pure; unit-tested. */
class MeterChain(private val what: String, private val everyNs: Long = 5_000_000_000L) {
    private val sum = LongArray(4)
    private val max = LongArray(4)
    private val cnt = IntArray(4)
    private var since = -1L
    private var readings = 0

    /** One reading; the summary line when one is due, else null. */
    fun note(capturedNs: Long, readNs: Long, shownNs: Long, drawnNs: Long, nowNs: Long = drawnNs): String? {
        add(0, capturedNs, readNs)   // the microphone to the read
        add(1, if (readNs >= 0) readNs else capturedNs, shownNs)   // the read to the meter
        add(2, shownNs, drawnNs)     // the meter to the screen
        add(3, capturedNs, drawnNs)  // the whole chain
        readings++
        if (since < 0) since = nowNs
        if (nowNs - since < everyNs) return null
        val line = summary()
        since = nowNs
        sum.fill(0)
        max.fill(0)
        cnt.fill(0)
        readings = 0
        return line
    }

    private fun add(i: Int, from: Long, to: Long) {
        if (from < 0 || to < 0 || to < from) return
        val d = to - from
        sum[i] += d
        cnt[i]++
        if (d > max[i]) max[i] = d
    }

    private fun ms(i: Int, avg: Boolean): String = if (cnt[i] == 0) "?" else
        String.format(Locale.US, "%.0f", (if (avg) sum[i] / cnt[i] else max[i]) / 1e6)

    /** The chain so far: "take meter chain (#499, VP9): sound to screen 38 ms on average, the longest 61 ms
     *  (read after 12, on the meter after 20, drawn after 6; 120 readings)". */
    fun summary(): String {
        val total = if (cnt[3] > 0) "sound to screen ${ms(3, true)} ms on average, the longest ${ms(3, false)} ms"
        else "sound to screen not measurable (no capture time)"
        return "take meter chain (#499, $what): $total (read after ${ms(0, true)}, on the meter after ${ms(1, true)}, " +
                "drawn after ${ms(2, true)}; $readings readings)"
    }

    companion object {
        /** Whether the meter's own reader still hears the microphone during an MP4 take (1.3.0, #499): it reported a
         *  level above silence (Android gives a silenced reader exact zeros, -90 dB) within [liveMs], or the take
         *  is still in its first [graceMs]. Pure; unit-tested. */
        fun tapLive(nowMs: Long, lastHeardMs: Long, startedMs: Long, liveMs: Long = 1500, graceMs: Long = 800): Boolean =
                nowMs - startedMs < graceMs || (lastHeardMs >= 0 && nowMs - lastHeardMs <= liveMs)

        /** MediaRecorder.AudioSource's low-latency sources (Android's own values). */
        const val VOICE_PERFORMANCE = 10
        const val UNPROCESSED = 9
        const val VOICE_RECOGNITION = 6

        /** The sources the meter's own reader tries in turn (1.4.3, #551): live performance (Android 10+: the capture
         *  path that keeps the delay least), unprocessed, voice recognition (no noise or echo processing), then the
         *  recording's own ([recording]). The tuned camera microphone the recording uses by default handed its sound
         *  over ~165 ms after capture on the test phone. Pure; unit-tested. */
        fun meterSources(recording: Int, sdk: Int, external: Boolean = false): IntArray =
                if (external || recording !in BUILT_IN_SOURCES) intArrayOf(recording)   // (1.4.9, #597) the recording's own
                else (listOfNotNull(if (sdk >= 29) VOICE_PERFORMANCE else null, UNPROCESSED, VOICE_RECOGNITION) + recording).distinct().toIntArray()

        /** The recording sources that mean the built-in microphone (1.4.9, #597): the camera microphone, the microphone and
         *  the default. Only for these does the meter read a low-latency source instead: a voice-call source (the
         *  Bluetooth headset's route) or a chosen external device decides where the sound comes from, so the meter reads
         *  the recording's own source there (1.4.3-1.4.8 read the built-in microphone while the clip recorded the headset). */
        val BUILT_IN_SOURCES = setOf(CAMCORDER, MIC, DEFAULT)
        const val CAMCORDER = 5
        const val MIC = 1
        const val DEFAULT = 0

        /** The first of [candidates] that [opens] (1.4.9, #598): the meter's reader and the source check both pick their
         *  source by this, from the same list, so the offset the check keeps is the one the meter looks up. Null when none
         *  opens. Pure; unit-tested. */
        fun pickSource(candidates: IntArray, opens: (Int) -> Boolean): Int? = candidates.firstOrNull(opens)

        /** The meter reader's buffer (1.4.3, #551): the smallest the phone allows ([min]), so no backlog can build in it
         *  (1.4.2 asked for at least 40 ms). Pure; unit-tested. */
        fun meterBufferBytes(min: Int): Int = min

        /** Whether the meter shows its own reader's levels (1.4.3, #551): always but while a take's meter is on and the
         *  reader is silenced; so at the stop press it falls straight to the live, idle level (1.4.2 waited for the clip
         *  to be finished, about a second, holding the take's last level). Pure; unit-tested. */
        fun readerShows(takeMeterOn: Boolean, readerHeard: Boolean): Boolean = !takeMeterOn || readerHeard

        /** Whether a take level waiting to be shown is shown (1.4.4, #564): only while the take's meter is on, so a level
         *  posted just before the stop never lands after the meter has fallen to idle (recording is still true while the
         *  take stops). Pure; unit-tested. */
        fun takeLevelShows(recording: Boolean, takeMeterOn: Boolean, readerShowing: Boolean): Boolean =
                recording && takeMeterOn && !readerShowing

        /** A meter level (dBFS) moved by the meter source's offset from the recording's ([offsetDb], 1.4.4, #565: the
         *  meter reads a low-latency source, which can hear louder or quieter than the recording's); silence stays
         *  silence and nothing goes past full scale. Pure; unit-tested. */
        fun calibrated(db: Float, offsetDb: Float): Float = if (db <= -89.9f) db else (db + offsetDb).coerceIn(-90f, 0f)

        /** The offset that makes the meter source read as the recording's source (1.4.4, #565), from the two read side by
         *  side: their rms levels [meterDb] and [recordingDb]; null when either heard too little to compare (below
         *  [MIN_COMPARE_DB]) or the difference is beyond what a source's processing does (24 dB). Pure; unit-tested. */
        fun sourceOffset(meterDb: Float, recordingDb: Float): Float? {
            if (meterDb < MIN_COMPARE_DB || recordingDb < MIN_COMPARE_DB) return null
            val d = recordingDb - meterDb
            return if (kotlin.math.abs(d) > 24f) null else d
        }

        const val MIN_COMPARE_DB = -65f

        /** Where the offset of the meter source [meter] from the recording's [recording] is kept. */
        fun offsetKey(meter: Int, recording: Int): String = "meter_offset_${meter}_$recording"
    }
}
