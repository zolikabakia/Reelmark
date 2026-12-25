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
    }
}
