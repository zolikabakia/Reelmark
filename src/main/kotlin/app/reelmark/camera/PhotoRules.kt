package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/** The photo mode's rules (#273), plain Kotlin and unit-tested: what a press of the shutter does
 *  (the drive), which file formats are written, the picture's shape, the camera picture size to
 *  ask for and how much of it to keep, and the exposures of a bracket. */
object PhotoRules {
    /** What one press of the shutter takes. */
    enum class Drive(val key: String, val title: String, val short: String) {
        SINGLE("single", "Single picture", "Single"),
        BURST("burst", "Burst", "Burst"),
        BRACKET("bracket", "Exposure bracketing", "Bracket"),
        HDR("hdr", "HDR (exposures fused)", "HDR"),
        INTERVAL("interval", "Interval pictures", "Interval"),
        LONG("long", "Long exposure", "Long");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: SINGLE
        }
    }

    /** The files a picture is saved as. RAW is the camera's RAW stream written as DNG. */
    enum class Format(val key: String, val title: String, val short: String, val raw: Boolean, val still: Formats.Still?) {
        JPEG("jpeg", "JPEG", "JPEG", false, Formats.Still.JPEG),
        RAW("raw", "RAW (DNG)", "RAW", true, null),
        RAW_JPEG("raw_jpeg", "RAW + JPEG", "RAW+J", true, Formats.Still.JPEG),
        HEIC("heic", "HEIF / HEIC", "HEIC", false, Formats.Still.HEIC),
        AVIF("avif", "AVIF", "AVIF", false, Formats.Still.AVIF),
        PNG("png", "PNG", "PNG", false, Formats.Still.PNG),
        WEBP("webp", "WebP", "WebP", false, Formats.Still.WEBP),
        JXL("jxl", "JPEG XL", "JXL", false, Formats.Still.JXL);

        /** Whether a processed picture (anything but the DNG) is saved. */
        val processed get() = still != null

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: JPEG
        }
    }

    /** The picture's shape, long side over short side. */
    enum class Aspect(val key: String, val title: String, val long: Int, val short: Int) {
        A4_3("4:3", "4:3", 4, 3),
        A16_9("16:9", "16:9", 16, 9),
        A1_1("1:1", "1:1", 1, 1),
        A3_2("3:2", "3:2", 3, 2),
        A239("2.39:1", "2.39:1", 239, 100),
        CUSTOM("custom", "Custom", 0, 0);   // the ratio typed (1.3.1, #494), cropped on saving

        val ratio get() = if (short == 0) customRatio else long.toDouble() / short

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: A4_3
        }
    }

    /** How a long exposure stacks the frames (the pipeline's STACK_* kinds, in this order). */
    enum class LongKind(val key: String, val title: String, val short: String) {
        LIGHT("light", "Light trails and stars (brightest pixel)", "Light"),
        WATER("water", "Water and crowds (average)", "Water"),
        BULB("bulb", "Bulb (light adds up)", "Bulb");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: LIGHT
        }
    }

    /** Self-timer choices, seconds (0 = off). */
    val TIMERS = intArrayOf(0, 2, 5, 10)
    val BURST_COUNTS = intArrayOf(5, 10, 20, 30)

    /** The custom photo shape's ratio, long side over short (1.3.1, #494): set from Settings by the photo mode. */
    @Volatile var customRatio = 1.25

    // ---- holding the shutter (1.3.1, #496) ----

    /** What holding the shutter does, after its first picture. */
    enum class HoldAction(val key: String, val title: String) {
        BURST("burst", "A burst until released"),
        LOCK("lock", "Lock focus and exposure"),
        NOTHING("nothing", "Nothing more");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: BURST
        }
    }

    /** The format of a held burst's pictures: the photo format, or a faster one. A RAW photo format keeps its DNGs,
     *  which the RAW rules pace (#355, #367). */
    enum class HoldFormat(val key: String, val title: String, val format: Format?) {
        SAME("same", "As the photo format", null),
        JPEG("jpeg", "JPEG", Format.JPEG),
        HEIC("heic", "HEIF / HEIC", Format.HEIC);

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: JPEG
        }
    }

    /** A held burst's rate (pictures a second, at most) and length (pictures, at most). */
    val HOLD_RATES = intArrayOf(2, 3, 5, 10, 15)

    /** A held burst's capture interval for [rate] pictures a second (1.4.3, #557: the camera's continuous burst repeats a
     *  capture this often), 50-1000 ms. Pure; unit-tested. */
    fun burstIntervalMs(rate: Int): Int = (1000 / rate.coerceAtLeast(1)).coerceIn(50, 1000)

    /** The rate a held burst reached: [n] pictures in [ms]. */
    fun burstRate(n: Int, ms: Long): Double = if (ms <= 0) 0.0 else n * 1000.0 / ms

    /** Whether a held burst uses the camera's continuous burst (1.4.3, #557: one press after another reached about 3 a
     *  second on the test phone): processed pictures only, the RAW rules pace a RAW burst. Pure; unit-tested. */
    fun continuousBurst(raw: Boolean, single: Boolean): Boolean = single && !raw

    /** Whether a held burst's continuous capture was refused (1.4.4, #571): it was asked for ([burstOn]) and no picture
     *  has come, and either the camera isn't taking a picture 300 ms on ([takingPhoto]: the press was turned away) or
     *  3 s have passed. Pure; unit-tested. */
    fun burstRefused(burstOn: Boolean, arrived: Int, takingPhoto: Boolean, sinceMs: Long, exposureMs: Long = 0): Boolean =
            burstOn && arrived == 0 && ((!takingPhoto && sinceMs >= 300) || sinceMs >= burstStartLimitMs(exposureMs))

    /** How long a held burst's first picture may take (1.4.5, #575): 3 s and twice the exposure time [exposureMs], so a long
     *  shutter isn't taken for a refusal. Pure; unit-tested. */
    fun burstStartLimitMs(exposureMs: Long): Long = 3000L + 2 * exposureMs.coerceAtLeast(0)

    /** A refused held burst's steps, in this order (1.4.6, #587): the camera's burst stopped first (endHold stops it only
     *  while the burst's flag is on, #575), then the flag cleared, then the shutter kept busy until the camera's last
     *  capture has completed (#585), then the hold ended. */
    enum class RefuseStep { STOP_CAMERA_BURST, CLEAR_BURST_FLAG, WAIT_FOR_LAST_CAPTURE, FREE_SHUTTER, END_HOLD }

    val REFUSE_STEPS = listOf(RefuseStep.STOP_CAMERA_BURST, RefuseStep.CLEAR_BURST_FLAG, RefuseStep.WAIT_FOR_LAST_CAPTURE, RefuseStep.END_HOLD)

    /** A refusal's steps for a camera that is [cameraBusy] (taking a picture, or its burst running) or not (1.4.7, #591):
     *  only a busy camera has a last capture to wait for; a press the camera turned away, or no camera, brings no picture
     *  and no completion, so the shutter is freed at once (1.4.6 kept it busy for 3 s and more). Pure; unit-tested. */
    fun refuseSteps(cameraBusy: Boolean): List<RefuseStep> =
            if (cameraBusy) REFUSE_STEPS
            else listOf(RefuseStep.STOP_CAMERA_BURST, RefuseStep.CLEAR_BURST_FLAG, RefuseStep.FREE_SHUTTER, RefuseStep.END_HOLD)

    /** What each step does (PhotoMode's, or a test's recorder). */
    interface RefuseOps {
        fun stopCameraBurst()
        fun clearBurstFlag()
        fun waitForLastCapture()
        fun endHold()

        /** The shutter free again at once (1.4.7, #591; abstract since 1.4.8, #595: an empty default left a shutter that
         *  was never freed unnoticed). */
        fun freeShutter()
    }

    /** Runs a refusal's steps in [REFUSE_STEPS]' order (1.4.6, #587: PhotoMode's sequence, which the tests can now see).
     *  Unit-tested. */
    fun runRefusal(ops: RefuseOps, cameraBusy: Boolean = true) {
        for (s in refuseSteps(cameraBusy)) when (s) {
            RefuseStep.STOP_CAMERA_BURST -> ops.stopCameraBurst()
            RefuseStep.CLEAR_BURST_FLAG -> ops.clearBurstFlag()
            RefuseStep.WAIT_FOR_LAST_CAPTURE -> ops.waitForLastCapture()
            RefuseStep.FREE_SHUTTER -> ops.freeShutter()
            RefuseStep.END_HOLD -> ops.endHold()
        }
    }

    /** After a refusal (1.4.6, #584, #585): the camera still takes one last capture after the stop, and a burst that started
     *  late (after a precapture or focus) may bring pictures. Until that capture's completion, or [limitMs], the shutter
     *  stays busy, a picture that comes is the refused burst's (dropped, and the camera's burst stopped again), and the
     *  completion is the refused burst's (it frees the shutter; 1.4.5 saved the picture as an ordinary photo, and the
     *  completion could end a new press). Unit-tested. */
    class RefusalGate {
        @Volatile private var pending = false
        @Volatile private var untilMs = 0L

        fun refused(nowMs: Long, limitMs: Long) {
            pending = true
            untilMs = nowMs + limitMs
        }

        fun busy(nowMs: Long): Boolean = pending && nowMs < untilMs

        /** A picture now: whether it is the refused burst's. */
        fun latePicture(nowMs: Long): Boolean = busy(nowMs)

        /** A completion now: whether it is the refused burst's (it ends the wait). */
        fun completion(nowMs: Long): Boolean {
            val mine = busy(nowMs)
            if (mine) pending = false
            return mine
        }

        /** The wait is given up (1.4.7, #592: an error or the camera closing inside it left it pending, so a new press's
         *  picture could be dropped, its completion taken for the refused one's, or the stale timeout end it). */
        fun cancel() {
            pending = false
        }

        /** The wait is over without a completion: whether it was still pending (the shutter is freed then). */
        fun timedOut(nowMs: Long): Boolean {
            val was = pending && nowMs >= untilMs
            if (was) pending = false
            return was
        }
    }

    /** The most pictures of a held burst waiting to be saved (1.4.3, #557): the camera's next capture waits above it,
     *  so a slow save (a crop or HEIC) lowers the rate instead of filling the memory. */
    const val HOLD_QUEUE_MAX = 12

    /** Whether [more] pictures may join [pending] ones waiting to be saved. Pure; unit-tested. */
    fun holdQueueAccepts(pending: Int, more: Int): Boolean = pending + more <= HOLD_QUEUE_MAX

    /** The rate a continuous burst reached (1.4.3, #557): [arrived] pictures, the first at [firstMs] and the last at
     *  [lastMs] (pictures a second between them; 0 for fewer than 2). Pure; unit-tested. */
    fun reachedRate(arrived: Int, firstMs: Long, lastMs: Long): Double = if (arrived < 2) 0.0 else burstRate(arrived - 1, lastMs - firstMs)
    val HOLD_MAXES = intArrayOf(10, 20, 50, 100)

    /** How long the shutter is held before a press becomes a hold (ms). */
    const val HOLD_AFTER_MS = 350L

    /** The timelapse choice after [now] in [choices] (1.4.1, #539: the frame-rate popover's one timelapse chip steps
     *  through them, back to off after the last). Pure; unit-tested. */
    fun nextLapse(now: Double, choices: List<Double>): Double {
        val i = choices.indexOfFirst { kotlin.math.abs(it - now) < 0.01 }
        return choices[(i + 1).mod(choices.size)]
    }

    /** What the shutter shows in Photo (1.4.0, #534): ready (a white disc), busy (a still being taken or saved, however
     *  long its shutter speed: a ring that runs), counting (the self-timer's count), or stop (what a press ends: a held
     *  burst, interval pictures, the Long exposure drive's stack; the count or time when there is one, else the square).
     *  1.3.x showed the stop square while a still was taken. (1.4.1, #545: a single picture with a long shutter speed is
     *  busy, not stop.) */
    enum class ShutterLook { READY, BUSY, COUNTING, STOP }

    internal fun shutterLook(state: PhotoMode.State, holdActive: Boolean): ShutterLook = when {
        holdActive -> ShutterLook.STOP
        state == PhotoMode.State.IDLE -> ShutterLook.READY
        state == PhotoMode.State.CAPTURING || state == PhotoMode.State.SAVING -> ShutterLook.BUSY
        state == PhotoMode.State.COUNTDOWN -> ShutterLook.COUNTING
        else -> ShutterLook.STOP
    }

    /** Whether a held burst takes its next picture now: still held, under its most ([taken] of [max]), the shutter
     *  free, the RAW rules letting one more in ([rawFits]), and at least 1/[rate] s since the last. Pure; unit-tested. */
    fun holdShotDue(held: Boolean, taken: Int, max: Int, shutterFree: Boolean, rawFits: Boolean, sinceLastMs: Long, rate: Int): Boolean =
            held && taken < max && shutterFree && rawFits && sinceLastMs >= 1000L / rate.coerceAtLeast(1)

    /** A held burst's names across its release (1.3.2, #509): while held, each picture gets the burst's name (and so
     *  its format and a quiet save); released with a picture still being taken, that picture keeps them until it is
     *  done (1.3.1 cleared them at the release, so the last picture came out in the photo format, with a message).
     *  Unit-tested. */
    class HoldNames {
        @Volatile var active = false
            private set
        @Volatile var name: String? = null
            private set
        private var closing = false

        fun start() {
            active = true
            closing = false
        }

        /** The name of the burst's picture [i] of [base], for the press about to be made. */
        fun next(base: String, i: Int): String = burstName(base, i).also { name = it }

        /** Released: a picture still being taken ([inFlight]) keeps the burst's name until [pictureDone]. */
        fun release(inFlight: Boolean) {
            active = false
            if (inFlight) closing = true
            else {
                name = null
                closing = false
            }
        }

        /** A press's pictures are all in. */
        fun pictureDone() {
            if (closing) {
                name = null
                closing = false
            }
        }

        /** Whether a picture arriving now belongs to the burst. */
        val burstPicture: Boolean get() = active || name != null

        /** A picture failed or the camera closed (1.3.3, #514): the burst ends there, and the next press is an ordinary
         *  one (no error or close calls [pictureDone], so 1.3.2 kept the burst's name and format for it). Whether a
         *  burst was running. */
        fun clear(): Boolean {
            val was = burstPicture
            active = false
            name = null
            closing = false
            return was
        }
    }

    /** A press's shape (1.3.3, #515): Reelmark's zoom and the aspect as they were at the press, kept for its saves,
     *  which run later on the photo thread (an HDR fusion takes seconds) and so read neither then. Unit-tested. */
    data class PressShape(val zoom: Float, val aspect: Aspect, val format: Format, val drive: Drive) {
        companion object {
            /** The zoom now, [aspect], and the [format] and [drive] (1.3.4, #520), taken at once. */
            fun now(aspect: Aspect, format: Format, drive: Drive): PressShape = PressShape(DigitalZoom.factor, aspect, format, drive)
        }
    }

    /** The press whose pictures are coming (1.3.4, #520): its shape from the press until all its pictures are in (or
     *  it failed, or the camera closed), then none, so a picture with no press of its own takes what is set when it
     *  comes, not the last press's. Unit-tested. */
    class PressMemory {
        @Volatile private var shape: PressShape? = null

        fun press(s: PressShape) {
            shape = s
        }

        /** The press's shape, or [now] when no press is waiting for pictures. */
        fun current(now: () -> PressShape): PressShape = shape ?: now()

        fun done() {
            shape = null
        }
    }

    /** The format a JPEG arriving is saved in (1.3.4, #520): a held burst's own (chosen when the hold began), else its
     *  press's. Pure; unit-tested. */
    fun jpegFormat(press: PressShape, burstPicture: Boolean, burstFormat: Format): Format = if (burstPicture) burstFormat else press.format

    /** A held burst ends on an error or the camera closing (1.3.3, #514): its timer stopped, its names cleared and the
     *  shutter redrawn every time (1.3.4, #519: a close between shots returned before the redraw, so the shutter kept
     *  showing the burst). Whether a burst was running. Unit-tested. */
    fun endHold(hold: HoldNames, stopTimer: () -> Unit, refreshShutter: () -> Unit): Boolean {
        stopTimer()
        val was = hold.clear()
        refreshShutter()
        return was
    }

    /** A burst's picture [i] (1-based) of the burst named [base]: one tile in Media (MediaItems.groupBase). Pure. */
    fun burstName(base: String, i: Int): String = String.format(java.util.Locale.US, "%s_B%02d", base, i)
    val BRACKET_COUNTS = intArrayOf(3, 5, 7)
    val HDR_COUNTS = intArrayOf(3, 4, 5, 6)
    /** Bracket steps in EV between neighbouring frames. */
    val BRACKET_STEPS = doubleArrayOf(0.7, 1.0, 1.3, 2.0)
    val INTERVALS_S = intArrayOf(2, 5, 10, 30, 60)
    val INTERVAL_COUNTS = intArrayOf(10, 30, 100, 0)   // 0 = until stopped
    /** Long exposures, seconds (0 = until the shutter is pressed again). */
    val LONG_SECONDS = intArrayOf(5, 10, 30, 60, 0)

    /** The largest camera picture size of [aspect] (within 1 %), else the largest picture of
     *  all, which is then cropped to the shape. Sizes as [w, h] pairs; null for none. */
    fun pictureSize(sizes: List<IntArray>, aspect: Aspect): IntArray? {
        fun ratio(s: IntArray) = maxOf(s[0], s[1]).toDouble() / maxOf(1, minOf(s[0], s[1]))
        fun area(s: IntArray) = s[0].toLong() * s[1]
        val exact = sizes.filter { abs(ratio(it) / aspect.ratio - 1) < 0.01 }.maxByOrNull(::area)
        if (exact != null) return exact
        // no picture of that shape: the one that keeps the most pixels once cropped to it, and of
        // those the one that wastes least (the closest shape)
        return sizes.sortedWith(compareByDescending<IntArray> { s -> crop(s[0], s[1], aspect).let { it[2].toLong() * it[3] } }
                .thenBy(::area)).firstOrNull()
    }

    /** The centred part of a w x h picture with [aspect]'s shape, the picture's own way round
     *  (a portrait picture gets a portrait crop): [left, top, width, height], even sides. */
    fun crop(w: Int, h: Int, aspect: Aspect, zoom: Float = 1f): IntArray = crop(w, h, aspect.ratio, zoom)

    /** As above for a shape of [ratio] (long side over short), and Reelmark's own zoom (1.3.0, #498): the
     *  centred 1/[zoom] of that crop. Pure; unit-tested. */
    fun crop(w: Int, h: Int, ratio: Double, zoom: Float = 1f): IntArray {
        val landscape = w >= h
        val long = if (landscape) w else h
        val short = if (landscape) h else w
        var cl = long
        var cs = (long / ratio).roundToInt()
        if (cs > short) {
            cs = short
            cl = (short * ratio).roundToInt()
        }
        if (zoom > 1.001f) {
            cl = (cl / zoom).roundToInt()
            cs = (cs / zoom).roundToInt()
        }
        cl = minOf(long, cl) and 1.inv()
        cs = minOf(short, cs) and 1.inv()
        val cw = if (landscape) cl else cs
        val ch = if (landscape) cs else cl
        return intArrayOf((w - cw) / 2, (h - ch) / 2, cw, ch)
    }

    /** Whether a w x h picture must be cropped to be [aspect]: more than 1 % off its shape, the
     *  same tolerance [pictureSize] uses (cameras' "4:3" is often 4080x3072, 1.328). */
    fun needsCrop(w: Int, h: Int, aspect: Aspect, zoom: Float = 1f): Boolean {
        if (zoom > 1.001f) return true   // Reelmark's own zoom (#498)
        val r = maxOf(w, h).toDouble() / maxOf(1, minOf(w, h))
        return abs(r / aspect.ratio - 1) >= 0.01
    }

    /** A bracket's frames: how many are darker and lighter than the metered one. Darker frames
     *  come first when the count is even: they keep the highlights, which HDR needs most. */
    fun bracketSplit(n: Int): IntArray {
        val frames = n.coerceIn(3, 7)
        val dark = frames / 2
        return intArrayOf(dark, frames - 1 - dark)
    }

    /** The exposure offsets (EV) of a bracket of [n] frames [step] EV apart, darkest first. */
    fun bracketEvs(n: Int, step: Double): DoubleArray {
        val (dark, light) = bracketSplit(n).let { it[0] to it[1] }
        return DoubleArray(dark + 1 + light) { (it - dark) * step }
    }

    /** The engine's bracket setting for [n] frames [step] EV apart: its 'stops' are the largest
     *  offset of the bigger half (it spreads them evenly over that half). */
    fun engineStops(n: Int, step: Double): Double = bracketSplit(n)[0] * step

    /** A frame's exposure time for an EV offset from the metered [baseNs], within the lens. */
    fun exposureFor(baseNs: Long, ev: Double, minNs: Long, maxNs: Long): Long =
            (baseNs * 2.0.pow(ev)).toLong().coerceIn(minNs, maxNs)

    /** The self-timer's countdown text at [remainingMs] (3, 2, 1 ...). */
    fun countdownText(remainingMs: Long): String = ((remainingMs + 999) / 1000).coerceAtLeast(1).toString()

    /** The next of [choices] after [now] (wrapping), for cycling a setting with one tap. */
    fun next(choices: IntArray, now: Int): Int {
        val i = choices.indexOf(now)
        return choices[(i + 1) % choices.size]
    }

    /** What the shutter button says it will do, for TalkBack and the drive readout. */
    fun describe(drive: Drive, format: Format, timerS: Int, n: Int): String {
        val what = when (drive) {
            Drive.SINGLE -> "picture"
            Drive.BURST -> "burst of $n"
            Drive.BRACKET -> "bracket of $n"
            Drive.HDR -> "HDR of $n exposures"
            Drive.INTERVAL -> if (n > 0) "$n interval pictures" else "interval pictures"
            Drive.LONG -> "long exposure"
        }
        return "Take $what, ${format.title}" + if (timerS > 0) ", after $timerS s" else ""
    }

    /** Interval pictures: whether another is due after [taken] of [count] (0 = until stopped). */
    fun intervalGoesOn(taken: Int, count: Int) = count <= 0 || taken < count
}

/** RAW in the Photo mode (0.5.3, review cycle 14). Pure; unit-tested. */
object RawRules {
    /** RAW frames the camera may hold open at once (#329): the engine's RAW reader held 2, and a
     *  bracket keeps every RAW frame open until the last arrives, so the third crashed the app. The
     *  reader is sized from the lens's largest RAW picture ([rawPixels], 16-bit) within [budget]
     *  bytes of buffers: 2 to 8. */
    fun maxRawImages(rawPixels: Long, budget: Long = 256L shl 20): Int =
            if (rawPixels <= 0) 2 else (budget / (rawPixels * 2)).toInt().coerceIn(2, 8)

    /** What a press really saves, and why when it isn't what was chosen. */
    data class Effective(val format: PhotoRules.Format, val note: String?)

    /** The format a press saves (#329, #330): [chosen] where the lens gives RAW ([lensRaw]) and the
     *  drive's pictures in a row ([count]) fit the RAW reader ([maxRaw]); a lens without RAW, or a
     *  burst or bracket longer than that, saves JPEG with a note; an HDR is fused from the JPEGs,
     *  so it asks for no RAW stream. */
    fun effectiveFormat(chosen: PhotoRules.Format, lensRaw: Boolean, drive: PhotoRules.Drive, count: Int, maxRaw: Int): Effective = when {
        !chosen.raw -> Effective(chosen, null)
        !lensRaw -> Effective(PhotoRules.Format.JPEG, "This lens gives no RAW: saving JPEG")
        drive == PhotoRules.Drive.HDR -> Effective(PhotoRules.Format.JPEG, null)
        (drive == PhotoRules.Drive.BURST || drive == PhotoRules.Drive.BRACKET) && count > maxRaw ->
            Effective(PhotoRules.Format.JPEG, "RAW takes at most $maxRaw pictures in a row here: saving JPEG")
        else -> Effective(chosen, null)
    }

    /** Whether a press that takes [perPress] RAW frames may start while [held] RAW frames are
     *  still waiting to be written (#355): together they must fit the RAW budget ([maxRaw], the
     *  frames' memory), or quick presses overfilled it. Pure; unit-tested. */
    fun pressFits(held: Int, perPress: Int, maxRaw: Int): Boolean = perPress <= 0 || held + perPress <= maxRaw

    /** RAW frames the free Java heap holds (#367: the copies of #354 live in the Java heap, which
     *  is about 256 MB, so a full-size bracket of 7 ran it out): what is left of [maxMemory] after
     *  [used] and a [margin] for everything else, in frames of [frameBytes]. Pure; unit-tested. */
    fun heapFrames(maxMemory: Long, used: Long, frameBytes: Long, margin: Long = 64L shl 20): Int =
            if (frameBytes <= 0) Int.MAX_VALUE else ((maxMemory - used - margin) / frameBytes).toInt().coerceAtLeast(0)

    /** The RAW frames a press may count on (#367): the RAW reader's size ([maxRaw]), and no more
     *  than the frames already held ([held], in [used] already) plus what the free heap takes. */
    fun rawCap(maxRaw: Int, held: Int, heapFrames: Int): Int = minOf(maxRaw, held + heapFrames)

    /** Copies [items] one at a time (#367); when a copy fails (OutOfMemoryError included) the
     *  rest, the failing one too, are closed and [failed] hears why; the copies made are returned.
     *  Pure; unit-tested. */
    fun <T, R> copyEach(items: List<T>, copy: (T) -> R, close: (T) -> Unit, failed: (Throwable, Int) -> Unit = { _, _ -> }): List<R> {
        val out = ArrayList<R>(items.size)
        var i = 0
        try {
            while (i < items.size) {
                out += copy(items[i])
                i++
            }
        } catch (t: Throwable) {
            for (j in i until items.size) try { close(items[j]) } catch (_: Throwable) { /* already closed */ }
            failed(t, items.size - i)
        }
        return out
    }

    /** A RAW frame's rows copied out of the camera's buffer (#354): [rows] rows of [rowBytes] from
     *  [src] laid out [rowStride] apart (padding dropped), into a buffer of their own, so the
     *  camera's Image can be closed at once. Pure; unit-tested. */
    fun copyRows(src: java.nio.ByteBuffer, rowStride: Int, rowBytes: Int, rows: Int, direct: Boolean = true): java.nio.ByteBuffer {
        val dst = if (direct) java.nio.ByteBuffer.allocateDirect(rowBytes * rows) else java.nio.ByteBuffer.allocate(rowBytes * rows)
        val s = src.duplicate()
        for (y in 0 until rows) {
            s.limit(minOf(s.capacity(), y * rowStride + rowBytes))
            s.position(y * rowStride)
            dst.put(s)
        }
        dst.flip()
        return dst
    }

    /** Why [f] can't be chosen as the Photo format here ("" if it can, #338): RAW without a RAW lens,
     *  or a still format this phone can't write ([stillWhy], from Formats.stills). */
    fun formatWhy(f: PhotoRules.Format, lensRaw: Boolean, stillWhy: (String) -> String): String = when {
        f.raw && !lensRaw -> "this lens gives no RAW"
        else -> f.still?.takeIf { it != Formats.Still.JPEG }?.let { stillWhy(it.key) } ?: ""
    }

    /** The Photo format choices, each greyed with its reason where this phone or lens can't
     *  write it (#338): the same rule for Settings and the Format chips. [stills]: Formats.stills
     *  for this phone (with StillSpeed's figures). */
    fun photoFormatOptions(lensRaw: Boolean, stills: List<Formats.Option>): List<Formats.Option> {
        val by = stills.associateBy { it.key }
        return PhotoRules.Format.entries.map { f ->
            val why = formatWhy(f, lensRaw) { k -> by[k]?.takeIf { !it.available }?.why ?: "" }
            Formats.Option(f.key, f.title, why.isEmpty(), why)
        }
    }
}

/** How an HDR picture is fused (0.5.2, real-phone run 3: a 16 MP 4-frame HDR hadn't finished
 *  after 60 s). Pure; unit-tested. */
object HdrRules {
    /** Rows decoded at once per band: the frames' band pixels together stay near [budget] bytes
     *  (a region decode skips down from the top each time, so fewer, larger bands cost less). */
    fun bandRows(w: Int, frames: Int, budget: Long = 32L shl 20): Int =
            (budget / (maxOf(1, w).toLong() * 4 * maxOf(1, frames))).toInt().coerceIn(64, 1024)

    /** Threads to fuse rows on: the cores less one for the screen, 1 to 6. */
    fun threads(cores: Int): Int = (cores - 1).coerceIn(1, 6)
}
