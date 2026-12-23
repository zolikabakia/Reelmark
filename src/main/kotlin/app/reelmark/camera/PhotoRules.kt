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
        A239("2.39:1", "2.39:1", 239, 100);

        val ratio get() = long.toDouble() / short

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
    fun crop(w: Int, h: Int, aspect: Aspect): IntArray {
        val landscape = w >= h
        val long = if (landscape) w else h
        val short = if (landscape) h else w
        var cl = long
        var cs = (long / aspect.ratio).roundToInt()
        if (cs > short) {
            cs = short
            cl = (short * aspect.ratio).roundToInt()
        }
        cl = minOf(long, cl) and 1.inv()
        cs = minOf(short, cs) and 1.inv()
        val cw = if (landscape) cl else cs
        val ch = if (landscape) cs else cl
        return intArrayOf((w - cw) / 2, (h - ch) / 2, cw, ch)
    }

    /** Whether a w x h picture must be cropped to be [aspect]: more than 1 % off its shape, the
     *  same tolerance [pictureSize] uses (cameras' "4:3" is often 4080x3072, 1.328). */
    fun needsCrop(w: Int, h: Int, aspect: Aspect): Boolean {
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
