package app.reelmark.camera.ui

import kotlin.math.abs
import kotlin.math.roundToInt

/** The rules of the analysis copy behind focus assist and false colour (1.1.1). Plain Kotlin,
 *  unit-tested. */
object AnalysisRules {
    /** Whether the camera screen's own work runs (1.1.8, #468): focus assist and false colour copies
     *  while [toolOn], and the level, only with the camera tab shown ([cameraTab]) and the app in
     *  front ([resumed]); behind Media and Settings they stop (the copies read a hidden picture,
     *  the gravity sensor sent 120 events a second). Pure; unit-tested. */
    fun runs(toolOn: Boolean, cameraTab: Boolean, resumed: Boolean): Boolean = toolOn && cameraTab && resumed

    /** Whether a view transform turns the content a quarter (90 or 270 degrees): its skew terms
     *  outweigh its scale terms ([m] = android.graphics.Matrix values, MSCALE_X 0, MSKEW_X 1,
     *  MSKEW_Y 3, MSCALE_Y 4). TextureView.getBitmap gives the content without that transform,
     *  so a turned view's copy has its axes swapped against the screen (#382). */
    fun quarterTurn(m: FloatArray): Boolean = abs(m[1]) + abs(m[3]) > abs(m[0]) + abs(m[4])

    /** The copy's size (#383): the content's own shape as it shows on screen, the long side [long]
     *  pixels, so a copy pixel is square on screen and the edge filter treats both directions alike.
     *  [shownW] x [shownH] is the picture as shown (the view's rect through its transform); with a
     *  [quarter] turn the content's width shows as the screen's height. */
    fun copySize(shownW: Float, shownH: Float, quarter: Boolean, long: Int): IntArray {
        val cw = if (quarter) shownH else shownW
        val ch = if (quarter) shownW else shownH
        if (cw <= 0f || ch <= 0f) return intArrayOf(long, long * 9 / 16)
        return if (cw >= ch) intArrayOf(long, maxOf(16, (long * ch / cw).roundToInt()))
        else intArrayOf(maxOf(16, (long * cw / ch).roundToInt()), long)
    }

    /** The copy loop's generations (#385): a start while one runs is ignored; a stop ends every
     *  copy started before it, whether it is queued, running or about to post itself again. */
    class Loop {
        @Volatile var running = false
            private set
        @Volatile private var generation = 0

        /** Starts a loop: its generation, or null when one is running already. */
        @Synchronized
        fun start(): Int? {
            if (running) return null
            running = true
            return ++generation
        }

        @Synchronized
        fun stop() {
            running = false
            generation++
        }

        /** Whether the loop of generation [g] may go on (copy, publish, post itself again). */
        fun current(g: Int): Boolean = running && g == generation

        /** Runs [publish] only while generation [g] is current, under the same lock as [stop], so a
         *  stop can't fall between the check and the write (1.1.2, #406); true when it ran. */
        @Synchronized
        fun publish(g: Int, publish: () -> Unit): Boolean {
            if (!current(g)) return false
            publish()
            return true
        }
    }

    /** A reused pixel buffer for this thread (#396): the analysis filter runs on the engine's
     *  analysis thread and on Reelmark's, so each keeps its own. */
    private val buffers = ThreadLocal<IntArray>()

    fun pixelBuffer(n: Int): IntArray {
        val b = buffers.get()
        if (b != null && b.size == n) return b
        return IntArray(n).also { buffers.set(it) }
    }
}
