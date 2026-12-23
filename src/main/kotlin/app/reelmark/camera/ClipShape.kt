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
    fun size(wantLong: Int, streamW: Int, streamH: Int, upright: Boolean, vertical: Boolean): Pair<Int, Int> {
        val wantShort = even(wantLong * 9f / 16f)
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

    /** The share of the picture's area the clip keeps (1 = the whole picture), for the log. */
    fun share(clipW: Int, clipH: Int, streamW: Int, streamH: Int): Float =
            if (streamW <= 0 || streamH <= 0) 1f else clipW.toFloat() * clipH / (streamW.toFloat() * streamH)

    private fun even(v: Float) = maxOf(2, (v / 2f).roundToInt() * 2)

    /** Rounded down to even: a clip cut smaller is never even half a pixel larger than its part. */
    private fun evenDown(v: Float) = maxOf(2, kotlin.math.floor(v / 2f + 1e-4f).toInt() * 2)
}
