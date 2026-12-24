package app.reelmark.camera

import java.util.Locale

/** The rules of Media's own viewer (1.1.2, #408): plain Kotlin, unit-tested. */
object ViewerRules {
    /** A clip's frame length in ms from its frame count and length; 1000/30 when either is unknown. */
    fun frameMs(frameCount: Int, durationMs: Long): Double =
            if (frameCount > 1 && durationMs > 0) durationMs.toDouble() / frameCount else 1000.0 / 30

    /** Where one frame step from [posMs] lands ([dir] -1 back, +1 forward), within the clip. A step
     *  forward from just before a frame's start goes to that frame, never skips it. */
    fun stepTarget(posMs: Long, frameMs: Double, dir: Int, durationMs: Long): Long {
        val frame = Math.round(posMs / frameMs)
        val target = Math.round((frame + dir) * frameMs)
        return target.coerceIn(0L, maxOf(0L, durationMs - 1))
    }

    /** The clip time under [x] on a scrub bar from [left] to [right]. */
    fun scrubMs(x: Float, left: Float, right: Float, durationMs: Long): Long {
        if (right <= left || durationMs <= 0) return 0
        return (((x - left) / (right - left)).coerceIn(0f, 1f) * durationMs).toLong()
    }

    /** The scrub bar's position (0..1) for [posMs]. */
    fun fraction(posMs: Long, durationMs: Long): Float = if (durationMs <= 0) 0f else (posMs.toFloat() / durationMs).coerceIn(0f, 1f)

    /** A clip time as a timecode, HH:MM:SS:FF at [fps] frames a second. */
    fun timecode(ms: Long, fps: Double): String {
        val f = if (fps > 0) fps else 30.0
        val totalFrames = Math.floor(ms / 1000.0 * f + 1e-6).toLong()
        val rate = Math.round(f).coerceAtLeast(1)
        val ff = totalFrames % rate
        val s = totalFrames / rate
        return String.format(Locale.US, "%02d:%02d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60, ff)
    }

    /** The largest box of [cw] x [ch] centred in [w] x [h]: left, top, right, bottom. */
    fun fit(w: Float, h: Float, cw: Float, ch: Float): FloatArray {
        if (cw <= 0f || ch <= 0f || w <= 0f || h <= 0f) return floatArrayOf(0f, 0f, w, h)
        val s = minOf(w / cw, h / ch)
        val bw = cw * s
        val bh = ch * s
        return floatArrayOf((w - bw) / 2, (h - bh) / 2, (w + bw) / 2, (h + bh) / 2)
    }

    /** The photo's zoom kept between its fitted size and eight times the screen's pixels per picture
     *  pixel (or four times the fit for a small picture). */
    fun clampZoom(scale: Float, fit: Float): Float = scale.coerceIn(fit, maxOf(fit * 4f, 8f))

    /** How far a zoomed picture of [content] pixels across may move in a [view] wide window: it
     *  never leaves a gap at an edge, and a picture narrower than the window stays centred. */
    fun clampPan(offset: Float, content: Float, view: Float): Float =
            if (content <= view) (view - content) / 2 else offset.coerceIn(view - content, 0f)

    /** The files of a photo shot the viewer shows: the processed picture first (opened by default),
     *  and the DNG, when the shot has one; by display name and MIME type. */
    fun pair(names: List<String>, mimes: List<String>): Pair<Int, Int> {
        var processed = -1
        var raw = -1
        for (i in names.indices) {
            val dng = mimes.getOrNull(i).equals("image/x-adobe-dng", true) || names[i].endsWith(".dng", true)
            if (dng) { if (raw < 0) raw = i } else if (processed < 0) processed = i
        }
        return processed to raw
    }

    /** The 2x2 part (a, b, c, d: x' = a x + b y, y' = c x + d y) that shows a picture with EXIF
     *  orientation [o] upright, or null for none (1 = normal). 6 is a quarter turn clockwise, 8 one
     *  anticlockwise, 3 a half turn; 2, 4, 5 and 7 mirror. */
    fun exifMatrix(o: Int): FloatArray? = when (o) {
        2 -> floatArrayOf(-1f, 0f, 0f, 1f)
        3 -> floatArrayOf(-1f, 0f, 0f, -1f)
        4 -> floatArrayOf(1f, 0f, 0f, -1f)
        5 -> floatArrayOf(0f, 1f, 1f, 0f)
        6 -> floatArrayOf(0f, -1f, 1f, 0f)
        7 -> floatArrayOf(0f, -1f, -1f, 0f)
        8 -> floatArrayOf(0f, 1f, -1f, 0f)
        else -> null
    }

    // ---- 1.1.3 (#415, #416) ----

    /** The viewer's controls, as TalkBack lists them (#415). */
    enum class Control { BACK, OPEN_IN, PLAY, FRAME_BACK, FRAME_FORWARD, SOUND, PROXY, POSITION, PROCESSED, RAW }

    /** The controls a clip or a photo shows, in reading order. */
    fun controls(photo: Boolean, hasProxy: Boolean, hasProcessed: Boolean, hasRaw: Boolean): List<Control> =
            if (photo) listOfNotNull(Control.BACK, Control.OPEN_IN, Control.PROCESSED.takeIf { hasProcessed }, Control.RAW.takeIf { hasRaw })
            else listOfNotNull(Control.BACK, Control.OPEN_IN, Control.POSITION, Control.FRAME_BACK, Control.PLAY, Control.FRAME_FORWARD,
                    Control.SOUND, Control.PROXY.takeIf { hasProxy })

    /** What TalkBack says for [c]: its action and, where it has one, its state. */
    fun label(c: Control, playing: Boolean, muted: Boolean, showingProxy: Boolean, showingRaw: Boolean, processedName: String,
              position: String, length: String): String = when (c) {
        Control.BACK -> "Close the viewer"
        Control.OPEN_IN -> "Open in another app"
        Control.PLAY -> if (playing) "Pause" else "Play"
        Control.FRAME_BACK -> "One frame back"
        Control.FRAME_FORWARD -> "One frame forward"
        Control.SOUND -> if (muted) "Sound off" else "Sound on"
        Control.PROXY -> if (showingProxy) "Showing the proxy" else "Show the proxy"
        Control.POSITION -> "Position $position of $length"
        Control.PROCESSED -> if (!showingRaw) "Showing the $processedName" else "Show the $processedName"
        Control.RAW -> if (showingRaw) "Showing the RAW" else "Show the RAW"
    }

    /** A clip's playing state in the viewer (#416): set afresh for every clip opened, so the next
     *  clip never starts at the last one's place or steps by its frame length. */
    class ClipState {
        var wantedMs = -1L
        var durationMs = 0L
        var frameMs = DEFAULT_FRAME_MS
        var videoW = 16
        var videoH = 9
        var prepared = false
        var scrubbing = false

        fun reset() {
            wantedMs = -1L
            durationMs = 0L
            frameMs = DEFAULT_FRAME_MS
            videoW = 16
            videoH = 9
            prepared = false
            scrubbing = false
        }
    }

    const val DEFAULT_FRAME_MS = 1000.0 / 30

    /** A frame's length from a frame rate the file states (WebM has no frame count, #416). */
    fun frameMsFromRate(fps: Float): Double = if (fps > 1f && fps < 1000f) 1000.0 / fps else DEFAULT_FRAME_MS

    /** A frame's length from the first frames' times (µs, in order): the median step. */
    fun frameMsFromStamps(us: List<Long>): Double {
        val steps = us.zipWithNext { a, b -> b - a }.filter { it > 0 }.sorted()
        if (steps.isEmpty()) return DEFAULT_FRAME_MS
        return steps[steps.size / 2] / 1000.0
    }

    /** The decoder's sample size for a [w] x [h] picture (1.1.4, #420): its long side within
     *  [maxSide] and its pixels within [maxPixels] (a canvas draws at most 100 MB; 24 M pixels of
     *  ARGB is 96 MB), so a huge picture never runs the viewer out of memory. */
    fun sampleSize(w: Int, h: Int, maxSide: Int, maxPixels: Long): Int {
        if (w <= 0 || h <= 0) return 1
        val bySide = Math.ceil(maxOf(w, h) / maxSide.toDouble()).toInt()
        val byPixels = Math.ceil(Math.sqrt(w.toLong() * h / maxPixels.toDouble())).toInt()
        return maxOf(1, bySide, byPixels)
    }

    /** The most bytes a picture is decoded to (1.1.5, #446): under a canvas's 100 MB draw limit. */
    const val MAX_DECODE_BYTES = 96_000_000L

    /** The most bytes a bitmap may have to be drawn: a canvas refuses a bigger one ('too large
     *  bitmap'), thrown on the UI thread (#446). */
    const val MAX_DRAW_BYTES = 100L * 1024 * 1024

    /** The bytes per pixel a decode of [mime] is budgeted at (1.1.5, #446): 8 where the format can
     *  hold more than 8 bits per channel (a 16-bit PNG, a 10-bit HEIF or AVIF, a DNG), which the
     *  decoder gives as RGBA_F16 even in sRGB; 4 for JPEG, WebP, GIF and BMP. Pure; unit-tested. */
    fun decodeBytesPerPixel(mime: String?): Int = when (mime?.lowercase()) {
        "image/jpeg", "image/webp", "image/gif", "image/bmp" -> 4
        else -> 8
    }

    /** The most pixels a picture of [mime] is decoded to (#446). */
    fun maxDecodePixels(mime: String?): Long = MAX_DECODE_BYTES / decodeBytesPerPixel(mime)

    /** Whether a bitmap of [byteCount] bytes can be drawn (#446). */
    fun drawable(byteCount: Long): Boolean = byteCount in 1..MAX_DRAW_BYTES

    /** The scale that brings a bitmap of [byteCount] bytes within [MAX_DECODE_BYTES] (1 if it is). */
    fun shrinkScale(byteCount: Long): Double =
            if (byteCount <= MAX_DECODE_BYTES) 1.0 else Math.sqrt(MAX_DECODE_BYTES.toDouble() / byteCount) * 0.99

    /** The redraw loop goes on only while something moves (1.1.4, #419): playing or scrubbing. */
    fun keepTicking(playing: Boolean, scrubbing: Boolean): Boolean = playing || scrubbing

    /** The clip's slate data as lines for the viewer (empty when it has none). */
    fun slateLines(reel: Int, scene: Int, take: Int, interior: Boolean, day: Boolean, project: String, director: String,
                   camera: String, operator: String, good: Boolean, colour: String): List<String> = buildList {
        add(String.format(Locale.US, "Reel %d  Scene %d  Take %d  %s %s%s", reel, scene, take,
                if (interior) "INT" else "EXT", if (day) "DAY" else "NIGHT", if (good) "  ★ good take" else ""))
        val names = listOfNotNull(project.takeIf { it.isNotBlank() }, director.takeIf { it.isNotBlank() }?.let { "Dir $it" },
                operator.takeIf { it.isNotBlank() }?.let { "Op $it" }, camera.takeIf { it.isNotBlank() }?.let { "Cam $it" })
        if (names.isNotEmpty()) add(names.joinToString("  "))
        if (colour.isNotBlank()) add(colour)
    }
}
