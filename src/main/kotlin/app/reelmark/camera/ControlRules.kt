package app.reelmark.camera

import app.reelmark.camera.rec.Formats
import java.util.Locale
import kotlin.math.roundToInt

/** 0.5.0's control rules from the person's own camera apps, in Reelmark's own words (plain
 *  Kotlin, unit-tested): the exposure modes A / P / M with two custom slots, what the volume keys
 *  do, back twice to leave, the clip's size line, and the bitrate worked out from the picture. */
object ControlRules {
    /** How much of the exposure the camera decides. */
    enum class CamMode(val key: String, val title: String) {
        A("a", "Auto: the camera decides exposure, white balance and focus"),
        P("p", "Program: auto exposure, the rest as you set it"),
        M("m", "Manual exposure: your ISO and shutter"),
        C1("c1", "Custom 1"),
        C2("c2", "Custom 2");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key }
        }
    }

    /** The settings a custom slot keeps. */
    val SLOT_KEYS = listOf(Prefs.ISO_AUTO, Prefs.ISO, Prefs.SHUTTER_AUTO, Prefs.EXPOSURE_NS, Prefs.WB_AUTO, Prefs.WB_K,
            Prefs.FOCUS_AUTO, Prefs.FOCUS_DIST, Prefs.EV)

    /** The mode the settings amount to: a manual ISO or shutter is M; auto exposure with
     *  anything else set by hand (white balance, focus, compensation) is P; all automatic is A.
     *  A custom slot in use and unchanged shows as that slot. */
    fun mode(isoAuto: Boolean, shutterAuto: Boolean, wbAuto: Boolean, focusAuto: Boolean, ev: Int, slot: CamMode? = null): CamMode = when {
        slot == CamMode.C1 || slot == CamMode.C2 -> slot
        !isoAuto || !shutterAuto -> CamMode.M
        !wbAuto || !focusAuto || ev != 0 -> CamMode.P
        else -> CamMode.A
    }

    /** What the volume keys do (up +1, down -1). */
    enum class Volume(val key: String, val title: String) {
        OFF("off", "Nothing (the keys are ignored)"),
        SYSTEM("system", "The phone's volume"),
        SHUTTER("shutter", "Record / take a picture"),
        ZOOM("zoom", "Zoom"),
        EXPOSURE("exposure", "Exposure compensation"),
        ISO("iso", "ISO"),
        FOCUS("focus", "Focus distance");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: SYSTEM
        }
    }

    /** The volume setting from before 0.5.0's choice: 'Volume keys start and stop recording'. */
    fun volumeFromOld(recordOn: Boolean) = if (recordOn) Volume.SHUTTER else Volume.SYSTEM

    /** One step of [steps] from [now] in direction [dir] (+1 / -1), staying inside. */
    fun step(steps: IntArray, now: Int, dir: Int): Int {
        if (steps.isEmpty()) return now
        val i = steps.indices.minByOrNull { kotlin.math.abs(steps[it] - now) } ?: 0
        return steps[(i + dir).coerceIn(0, steps.size - 1)]
    }

    /** The back gesture leaves the app only when given twice within [WINDOW_MS]. */
    const val WINDOW_MS = 2000L

    fun backLeaves(lastBackMs: Long, nowMs: Long) = lastBackMs > 0 && nowMs - lastBackMs <= WINDOW_MS

    /** The clip's size line: "100 Mb/s · 750 MB/min · 45 GB/h" (video and sound). */
    fun sizeLine(videoBps: Int, audioBps: Int): String {
        val bps = videoBps.toLong() + maxOf(0, audioBps)
        val mbPerMin = bps * 60 / 8 / 1_000_000.0
        val gbPerHour = bps * 3600 / 8 / 1_000_000_000.0
        val mbps = videoBps / 1_000_000.0
        return String.format(Locale.US, "%s Mb/s · %s MB/min · %s GB/h",
                if (mbps >= 10) mbps.roundToInt().toString() else String.format(Locale.US, "%.1f", mbps),
                mbPerMin.roundToInt().toString(),
                if (gbPerHour >= 10) gbPerHour.roundToInt().toString() else String.format(Locale.US, "%.1f", gbPerHour))
    }

    /** Bits a pixel each codec needs for a clean picture of ordinary detail. */
    fun bitsPerPixel(codec: Formats.VideoCodec): Double = when (codec) {
        Formats.VideoCodec.H264 -> 0.14
        Formats.VideoCodec.HEVC -> 0.09
        Formats.VideoCodec.HEVC10, Formats.VideoCodec.HDR_HLG -> 0.11
        Formats.VideoCodec.AV1 -> 0.07
        Formats.VideoCodec.VP9 -> 0.09   // about HEVC's efficiency (#299)
    }

    /** The bitrate from the picture: width x height x frames a second x bits a pixel, within
     *  2-200 Mbit/s ("Auto from the picture"). */
    fun bppBitrate(w: Int, h: Int, fps: Int, codec: Formats.VideoCodec): Int =
            (w.toDouble() * h * fps * bitsPerPixel(codec)).coerceIn(2_000_000.0, 200_000_000.0).toInt()

    /** Whether a saved custom slot's values equal the live ones (#342): numbers compare as numbers,
     *  so a focus distance of 0.0, which JSON reads back as 0, still matches. Pure; unit-tested. */
    fun slotMatches(saved: org.json.JSONObject, now: org.json.JSONObject, keys: List<String>): Boolean = keys.all { k ->
        val a = saved.opt(k)
        val b = now.opt(k)
        if (a is Number && b is Number) kotlin.math.abs(a.toDouble() - b.toDouble()) < 1e-6 else a?.toString() == b?.toString()
    }

    /** The side insets to lay out with (#345): a mirrored (left-handed) layout is flipped after it
     *  is worked out, so the real left inset is kept clear on its right. Pure; unit-tested. */
    fun layoutInsets(left: Int, right: Int, mirrored: Boolean): Pair<Int, Int> = if (mirrored) right to left else left to right

    /** Preview layouts (1.1.0, #300). */
    enum class PreviewLayout(val key: String, val title: String) {
        FIT("fit", "Full screen (the whole frame, the controls over it)"),
        BARS("bars", "Between the bars (the readouts above the picture, the tools below)"),
        FILL("fill", "Full screen, surroundings dimmed (the picture fills the screen)");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: FIT
        }
    }

    /** The picture box (left, top, right, bottom) in the area [l]..[r] x [t]..[b] for [layout] and
     *  a frame of [ratio] (width / height): FIT, the largest box of the frame's shape, at the top
     *  ([topAligned]) or centred; BARS, the same between the top bar's bottom [barTop] and the
     *  bottom bar's top [barBottom]; FILL, the whole area (the camera picture fills it, and what
     *  lies outside the recorded frame is dimmed). Pure; unit-tested. */
    fun previewBox(layout: PreviewLayout, l: Float, t: Float, r: Float, b: Float, ratio: Float, barTop: Float, barBottom: Float,
                   topAligned: Boolean): FloatArray {
        if (layout == PreviewLayout.FILL) return floatArrayOf(l, t, r, b)
        val top = if (layout == PreviewLayout.BARS) maxOf(t, barTop) else t
        val bottom = if (layout == PreviewLayout.BARS) minOf(b, barBottom) else b
        val aw = r - l
        val ah = maxOf(1f, bottom - top)
        var w = aw
        var h = w / ratio
        if (h > ah) {
            h = ah
            w = h * ratio
        }
        val x = l + (aw - w) / 2
        val y = if (topAligned && layout == PreviewLayout.FIT) top else top + (ah - h) / 2
        return floatArrayOf(x, y, x + w, y + h)
    }

    /** Sideways between the bars (1.1.2, #407): where the two round buttons go. The bottom strip
     *  holds the histogram (from [vl], [sideW] wide), the storage card ([sw] wide, centred on [cx])
     *  and the meters; [gap] is the room on each side of the card, [sideRoom] the room beside the
     *  picture. Returns mode (0: both in the left gap, 1: a column beside the picture, 2: one in
     *  each gap, the battery giving way), the buttons' size, and the left button's and the right
     *  button's x in the strip (unused in mode 1): never over the storage card or the histogram. */
    fun barsRoundButtons(vl: Float, sideW: Float, cx: Float, sw: Float, gap: Float, sideRoom: Float, bs: Float, d: Float): FloatArray {
        val gapL = vl + 12 * d + sideW            // the left gap starts after the histogram
        val cardL = cx - sw / 2 - 6 * d            // and ends before the card
        val cardR = cx + sw / 2 + 6 * d
        val minS = 28 * d
        fun pair(s: Float): FloatArray {
            val x = gapL + maxOf(0f, (cardL - gapL - 2 * s - 8 * d) / 2)
            return floatArrayOf(0f, s, x, x + s + 8 * d)
        }
        return when {
            cardL - gapL >= 2 * bs + 8 * d -> pair(bs)
            sideRoom >= bs + 12 * d -> floatArrayOf(1f, bs, 0f, 0f)
            cardL - gapL >= 2 * minS + 8 * d -> pair((cardL - gapL - 8 * d) / 2)
            else -> {
                // one each side of the card, as big as the gaps allow
                val s = minOf(bs, maxOf(minS, minOf(cardL - gapL, gap)))
                floatArrayOf(2f, s, gapL + maxOf(0f, (cardL - gapL - s) / 2), cardR + maxOf(0f, (gap - s) / 2))
            }
        }
    }

    /** A list's side padding on a screen [widthPx] wide (1.1.2, #414): [basePx] as on a phone, more
     *  on a tablet, so the list is never wider than [maxPx] and reads as a column, not a stretch. */
    fun readingPad(widthPx: Int, basePx: Int, maxPx: Int): Int = maxOf(basePx, (widthPx - maxPx) / 2)

    /** Upright with a landscape clip (1.1.2, #412): the height left over in [available] after the
     *  picture ([pictureH]), the controls ([controlsH]), an open panel ([panelRoom], 0 when closed)
     *  and the storage card ([storageRoom]) is spread over three gaps (above the picture, below it,
     *  above the storage card), so no single blank band is left; 0 when nothing is left over. */
    fun uprightGap(available: Float, pictureH: Float, controlsH: Float, panelRoom: Float, storageRoom: Float): Float =
            maxOf(0f, (available - pictureH - controlsH - panelRoom - storageRoom) / 3f)

    /** Sideways (#363): the tab bar from [right] - [railW] to [right] (the edge of the usable
     *  area), and the background strip from [right] to the screen's edge [w]: left, right of the
     *  tabs, then of the strip. Pure; unit-tested. */
    fun tabsRect(right: Float, railW: Float, w: Float): FloatArray = floatArrayOf(right - railW, right, right, w)

    /** Where [x] of a layout [w] wide lands after the left-handed flip. */
    fun mirrorX(x: Float, w: Float, mirrored: Boolean): Float = if (mirrored) w - x else x

    /** The pause button's right edge sideways (#339): beside the record button ([defaultRight]),
     *  or left of the panel column ([panelLeft]..[panelRight]) when an open panel would cover it.
     *  Pure; unit-tested. */
    fun pauseRight(defaultRight: Float, size: Float, panelLeft: Float, panelRight: Float, panelOpen: Boolean, gap: Float): Float =
            if (panelOpen && defaultRight > panelLeft && defaultRight - size < panelRight) panelLeft - gap else defaultRight
}
