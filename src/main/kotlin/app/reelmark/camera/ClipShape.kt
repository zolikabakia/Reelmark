package app.reelmark.camera

import kotlin.math.roundToInt

/** The shape of the clip and how large it is (the real-phone run, 2026-12-23). Held upright, the
 *  clip is vertical (9:16) and uses the whole upright frame; held sideways it is landscape (16:9);
 *  lying flat or not known yet, it follows the screen. A person who wants landscape clips while
 *  holding the phone upright (or always vertical clips) chooses that in Settings > Clip shape.
 *  The clip is never larger than the part of the camera picture it is cut from: no clip is a small
 *  crop blown up. Pure; unit-tested. */
object ClipShape {
    enum class Mode(val key: String, val title: String) {
        AUTO("auto", "Follow how the phone is held"),
        LANDSCAPE("landscape", "Always landscape (16:9)"),
        VERTICAL("vertical", "Always vertical (9:16)");

        companion object {
            fun of(key: String?): Mode = entries.firstOrNull { it.key == key } ?: AUTO
        }
    }

    /** Whether the phone is held upright: from the motion sensor ([deviceDeg] 0/90/180/270), or
     *  when it lies flat or hasn't reported (-1), from the screen ([screenLandscape]). */
    fun heldUpright(deviceDeg: Int, screenLandscape: Boolean): Boolean =
            if (deviceDeg < 0) !screenLandscape else deviceDeg % 180 == 0

    /** Whether the clip is vertical (9:16). */
    fun vertical(mode: Mode, deviceDeg: Int, screenLandscape: Boolean): Boolean = when (mode) {
        Mode.VERTICAL -> true
        Mode.LANDSCAPE -> false
        Mode.AUTO -> heldUpright(deviceDeg, screenLandscape)
    }

    /** The clip's size, width x height. [wantLong]: the long side the chosen resolution asks for
     *  (1920 for 1080p, 3840 for 4K); [streamW] x [streamH]: the camera stream the clip is cut
     *  from (in any orientation); [upright]: the phone held upright, so the picture stands on the
     *  stream's short side. The clip takes the largest 16:9 (or 9:16) part of the upright picture
     *  and is never larger than that part: smaller than wanted rather than scaled up. Sides are
     *  even, as encoders need. With no stream known yet, the size wanted. */
    fun size(wantLong: Int, streamW: Int, streamH: Int, upright: Boolean, vertical: Boolean, ratio: Double = 16.0 / 9): Pair<Int, Int> {
        // the frame's shape (1.3.1, #494: a custom ratio; 16:9 by default), long side over short
        val wantShort = even((wantLong / ratio).toFloat())
        val wantW = if (vertical) wantShort else even(wantLong.toFloat())
        val wantH = if (vertical) even(wantLong.toFloat()) else wantShort
        if (streamW <= 0 || streamH <= 0) return wantW to wantH
        val long = maxOf(streamW, streamH).toFloat()
        val short = minOf(streamW, streamH).toFloat()
        val pw = if (upright) short else long   // the picture as the phone is held
        val ph = if (upright) long else short
        val aspect = wantW / wantH.toFloat()
        val cw = minOf(pw, ph * aspect)            // the largest part of that shape
        if (cw >= wantW) return wantW to wantH
        val scale = cw / wantW
        return evenDown(wantW * scale) to evenDown(wantH * scale)
    }

    /** How much of the picture's width and height, as the phone is held, the clip shows (1 = all
     *  of it), whatever its pixel size (0.5.1: run 2's log said '25% of the stream' for a 1080p
     *  clip of the whole 4K frame, scaled down, which read as a crop). */
    fun fieldOfView(clipW: Int, clipH: Int, streamW: Int, streamH: Int, upright: Boolean): Pair<Float, Float> {
        if (streamW <= 0 || streamH <= 0 || clipW <= 0 || clipH <= 0) return 1f to 1f
        val long = maxOf(streamW, streamH).toFloat()
        val short = minOf(streamW, streamH).toFloat()
        val pw = if (upright) short else long
        val ph = if (upright) long else short
        val ca = clipW / clipH.toFloat()
        val pa = pw / ph
        return if (ca >= pa) 1f to (pa / ca).coerceAtMost(1f) else (ca / pa).coerceAtMost(1f) to 1f
    }

    /** The log's words for a clip: the field of view, then the scale. */
    fun describe(clipW: Int, clipH: Int, streamW: Int, streamH: Int, upright: Boolean): String {
        val (fw, fh) = fieldOfView(clipW, clipH, streamW, streamH, upright)
        fun pct(f: Float) = "${(f * 100).roundToInt()}%"
        val view = if (fw >= 0.995f && fh >= 0.995f) "the whole picture" else "${pct(fw)} of the width and ${pct(fh)} of the height"
        // the clip's pixels over the region of the picture it shows
        val pw = if (upright) minOf(streamW, streamH) else maxOf(streamW, streamH)
        val scale = clipW / maxOf(1f, pw * fw)
        return "$view of the ${streamW}x$streamH stream" + if (scale < 0.995f) ", scaled to ${pct(scale)}" else ""
    }

    /** The device's turn (clockwise degrees, as the motion sensor gives it) a display rotation
     *  (0-3) stands for. */
    fun deviceDegFor(rotation: Int): Int = (360 - 90 * (rotation and 3)) % 360

    /** How the phone counts as held for the clip (1.2.2, #488): a test's ([testDeg]) first, then the
     *  motion sensor ([sensorDeg]), whatever keeps the screen still (the system's auto-rotate off or
     *  the rotate button), so a take is upright as the phone is held and both give the same screen;
     *  the rotate button's choice ([rotateTo] 0-3, -1 = follow the phone) only while the sensor
     *  doesn't know (the phone lying flat since the screen opened). 0.5.1 put the button first: kept
     *  upright with the phone sideways, the clip was vertical with the scene on its side. */
    fun effectiveDeg(rotateTo: Int, testDeg: Int, sensorDeg: Int): Int = when {
        testDeg >= 0 -> testDeg
        sensorDeg >= 0 -> sensorDeg
        rotateTo in 0..3 -> deviceDegFor(rotateTo)
        else -> sensorDeg
    }

    /** The rotate button's next choice: follow the phone (-1), upright (0), landscape (1),
     *  landscape the other way (3), and back to following the phone. */
    /** How the phone counts as held for the clip with the recording direction lock [lock] (1.4.0, #536: display rotation
     *  0 upright, 1 sideways with the phone's top to the left, 3 with its top to the right; -1 off): the locked
     *  direction, whatever the phone does, else [effective] (how it is held). The controls still turn with the phone. */
    fun lockedDeg(lock: Int, effective: Int): Int = if (lock == 0 || lock == 1 || lock == 3) deviceDegFor(lock) else effective

    /** The lock's choices for Settings: value, title. */
    val LOCKS = listOf(-1 to "Follow the phone", 0 to "Always upright (vertical clip)", 1 to "Always sideways, top to the left",
            3 to "Always sideways, top to the right")

    fun lockTitle(lock: Int): String = LOCKS.firstOrNull { it.first == lock }?.second ?: LOCKS[0].second

    /** The lock's mark on the picture: empty when off. */
    fun lockShort(lock: Int): String = when (lock) {
        0 -> "LOCKED UPRIGHT"
        1, 3 -> "LOCKED SIDEWAYS"
        else -> ""
    }

    fun nextRotate(now: Int): Int = when (now) {
        -1 -> 0
        0 -> 1
        1 -> 3
        else -> -1
    }

    /** The share of the picture's area the clip keeps (1 = the whole picture), for the log. */
    fun share(clipW: Int, clipH: Int, streamW: Int, streamH: Int): Float =
            if (streamW <= 0 || streamH <= 0) 1f else clipW.toFloat() * clipH / (streamW.toFloat() * streamH)

    private fun even(v: Float) = maxOf(2, (v / 2f).roundToInt() * 2)

    /** Rounded down to even: a clip cut smaller is never even half a pixel larger than its part. */
    private fun evenDown(v: Float) = maxOf(2, kotlin.math.floor(v / 2f + 1e-4f).toInt() * 2)
}
